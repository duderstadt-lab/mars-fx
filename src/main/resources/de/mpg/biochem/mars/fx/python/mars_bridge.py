"""Runs the Python scripts of Mars in the Appose worker process.

PythonService sends this file as the init script of the worker, so all names
without a leading underscore can be used by the tasks. Mars only calls
run_mars_script. The script gets marspylib objects. Their records are requested
from Mars when the script uses them, so they are current, and only the data the
script reads is copied.
"""

import matplotlib

matplotlib.use("Agg")

import functools as _functools
import os as _os
import re as _re
import struct as _struct
import sys as _sys
import time as _time
import traceback as _traceback
from collections import OrderedDict as _OrderedDict

import matplotlib.pyplot as _plt
import numpy as _np
import pandas as _pd

import marspylib.yama.io.object_archive as _object_archive
import marspylib.yama.io.transverseflow as _transverseflow
from marspylib.yama.io.metadata import read_metadata as _read_metadata
from marspylib.yama.io.molecule import read_molecule as _read_molecule
from marspylib.yama.io.properties import read_properties as _read_properties
from marspylib.yama.io.table import read_table as _read_table
from marspylib.yama.model import (
    ARCHIVE_TO_MOLECULE_TYPE as _ARCHIVE_TO_MOLECULE_TYPE,
    DEFAULT_ARCHIVE_TYPE as _DEFAULT_ARCHIVE_TYPE,
    Archive as _Archive,
    MarsRecord as _MarsRecord,
)
from marspylib.yama.smile.reader import SmileReader as _SmileReader
from marspylib.yama.smile.reader import SmileToken as _SmileToken
from marspylib.yama.smile.vint import read_positive_vint as _read_positive_vint

# Strings longer than this can't be read by the JSON parser of Mars.
_MAX_TABLE_ROWS = 10_000
_MAX_STRING_LENGTH = 20_000_000

# Parsed records are kept until their data exceeds this number of bytes.
_CACHE_BYTES = 200_000_000

_MAX_READ_AHEAD = 256


# -- reading records ----------------------------------------------------------


class _Reader(_SmileReader):
    """Also reads the raw binary values Mars sends to skip the slow 7 bit
    encoding of the yama format."""

    def _read_value_token(self):
        pos = self._pos
        if pos < len(self._data) and self._data[pos] == 0xFD:
            length, pos = _read_positive_vint(self._data, pos + 1)
            self._current_binary = self._data[pos : pos + length]
            self._pos = pos + length
            return _SmileToken.VALUE_BINARY
        return super()._read_value_token()


_SHIFTS = _np.arange(63, -1, -7, dtype=_np.uint64)


def _read_double_array(reader):
    """Reads an array of doubles as a block instead of one by one, which
    matters for outlines with millions of points."""
    data = reader._data
    pos = reader._pos
    values = []
    window = 256
    while True:
        # A double is the type byte 0x29 followed by 10 bytes with 7 bits each.
        count = min(window, (len(data) - pos) // 11)
        if count == 0:
            break
        block = _np.frombuffer(data, _np.uint8, count * 11, pos).reshape(count, 11)
        other = _np.flatnonzero(block[:, 0] != 0x29)
        found = int(other[0]) if len(other) else count
        bits = (block[:found, 1:].astype(_np.uint64) << _SHIFTS).sum(
            axis=1, dtype=_np.uint64
        )
        values.extend(bits.view(_np.float64).tolist())
        pos += found * 11
        if found < count:
            break
        window *= 4
    reader._pos = pos

    # The end of the array, and all other kinds of numbers.
    while True:
        token = reader.next_token()
        if token == _SmileToken.END_ARRAY:
            return values
        if token == _SmileToken.VALUE_INT:
            values.append(float(reader.get_int()))
        elif token == _SmileToken.VALUE_STRING:
            values.append(float(reader.get_text()))
        else:
            values.append(reader.get_double())


_object_archive._read_double_array = _read_double_array
_transverseflow._read_double_array = _read_double_array


def _open_record(data):
    reader = _Reader(data)
    reader.next_token()
    return reader


def _known_archive_type(archive_type):
    if archive_type in _ARCHIVE_TO_MOLECULE_TYPE:
        return archive_type
    return _DEFAULT_ARCHIVE_TYPE


def _archive_type_of(molecule_type):
    for archive_type, name in _ARCHIVE_TO_MOLECULE_TYPE.items():
        if name == molecule_type:
            return archive_type
    return _DEFAULT_ARCHIVE_TYPE


# -- records requested from Mars ----------------------------------------------


class _Mars:
    """Requests data from Mars. Mars answers with a file, which holds the
    length and the bytes of each record. Mars may answer with fewer records
    than requested, but always with the first one."""

    def __init__(self, task, directory):
        self._task = task
        self._directory = directory
        self._count = 0

    def request(self, kind, names):
        self._count += 1
        path = _os.path.join(self._directory, str(self._count))
        self._task.update(
            message="mars:get",
            info={"id": self._count, "kind": kind, "names": names},
        )
        wait = 0.0002
        while not _os.path.exists(path):
            _time.sleep(wait)
            wait = min(wait * 1.5, 0.02)
        with open(path, "rb") as file:
            data = file.read()
        _os.remove(path)

        records = []
        pos = 0
        while pos < len(data):
            (length,) = _struct.unpack_from(">q", data, pos)
            pos += 8
            if length < 0:
                records.append(None)
                continue
            records.append(data[pos : pos + length])
            pos += length
        return records

    def one(self, kind, name=""):
        return self.request(kind, [name])[0]


class _Records:
    """The molecules or metadata of an archive by UID, with the methods
    marspylib.yama.Archive expects. Reads ahead when records are used in
    order. Changes stay in Python."""

    def __init__(self, mars, kind, index, read):
        self._mars = mars
        self._kind = kind
        self._read = read
        self._index = {entry[0]: entry for entry in index}
        self._order = None
        self._last = -2
        self._run = 0
        self._received = {}
        self._cache = _OrderedDict()
        self._cache_bytes = 0
        self._changed = {}

    def _positions(self):
        if self._order is None:
            uids = list(self._index)
            self._order = (uids, {uid: i for i, uid in enumerate(uids)})
        return self._order

    def __getitem__(self, uid):
        if uid in self._changed:
            return self._changed[uid]
        if uid not in self._index:
            raise KeyError(uid)
        uids, positions = self._positions()
        position = positions[uid]
        self._run = self._run + 1 if position == self._last + 1 else 0
        self._last = position
        if uid in self._cache:
            self._cache.move_to_end(uid)
            return self._cache[uid][0]

        if uid not in self._received:
            ahead = min(_MAX_READ_AHEAD, 2**self._run)
            names = [uid] + [
                name
                for name in uids[position + 1 : position + ahead]
                if name not in self._cache and name not in self._changed
            ]
            self._received = dict(
                zip(names, self._mars.request(self._kind, names))
            )
        data = self._received.pop(uid)
        if data is None:
            raise KeyError(uid)

        record = self._read(_open_record(data))
        self._cache[uid] = (record, len(data))
        self._cache_bytes += len(data)
        while self._cache_bytes > _CACHE_BYTES and len(self._cache) > 1:
            self._cache_bytes -= self._cache.popitem(last=False)[1][1]
        return record

    def __setitem__(self, uid, record):
        if uid not in self._index:
            self._index[uid] = [uid]
            self._order = None
        self._changed[uid] = record

    def __delitem__(self, uid):
        del self._index[uid]
        self._order = None
        self._changed.pop(uid, None)
        self._received.pop(uid, None)
        if uid in self._cache:
            self._cache_bytes -= self._cache.pop(uid)[1]

    def __contains__(self, uid):
        return uid in self._index

    def __len__(self):
        return len(self._index)

    def __iter__(self):
        return iter(list(self._index))

    def keys(self):
        return list(self._index)

    uids = keys

    def values(self):
        for _, record in self.items():
            yield record

    def items(self):
        for uid in list(self._index):
            try:
                record = self[uid]
            except KeyError:
                continue  # deleted in Mars while the script runs
            yield uid, record

    def get(self, uid, default=None):
        try:
            return self[uid]
        except KeyError:
            return default

    def _from_index(self, uid, position, name):
        if uid in self._changed:
            return getattr(self._changed[uid], name)
        if uid in self._cache:
            return getattr(self._cache[uid][0], name)
        return self._index[uid][position]

    def tags_for(self, uid):
        return list(self._from_index(uid, 1, "tags"))

    def channel_for(self, uid):
        return self._from_index(uid, 2, "channel")

    def image_for(self, uid):
        return self._from_index(uid, 3, "image")

    def metadata_uid_for(self, uid):
        return self._from_index(uid, 4, "metadata_uid")


_ARCHIVE_HINTS = {
    "get": "archive[uid]",
    "molecules": "for molecule in archive",
    "getMoleculeUIDs": "archive.molecule_uids()",
    "getNumberOfMolecules": "len(archive)",
    "getMetadata": "archive.get_metadata(uid)",
    "getMetadataUIDs": "archive.metadata_uids()",
    "moleculeHasTag": "archive.molecule_has_tag(uid, tag)",
    "metadataHasTag": "archive.metadata_has_tag(uid, tag)",
    "getMetadataUIDforMolecule": "archive.molecule_metadata_uid(uid)",
}

_RECORD_HINTS = {
    "getUID": "uid",
    "getTable": "table, a pandas DataFrame",
    "getParameter": "parameters[name]",
    "getParameters": "parameters",
    "hasParameter": "name in parameters",
    "getTags": "tags",
    "hasTag": "has_tag(tag)",
    "getMetadataUID": "metadata_uid",
    "getChannel": "channel",
    "getImage": "image",
    "getNotes": "notes",
    "getRegion": "get_region(name)",
    "getPosition": "get_position(name)",
    "getSegmentsTable": "segment_tables[(x_column, y_column, region)]",
    "hasSegmentsTable": "(x_column, y_column, region) in segment_tables",
}


# -- tracks in tables ---------------------------------------------------------

# The same rules as in the class TrackColumns of mars-fx.
_TIME_COLUMNS = ("Time_(s)", "Time (s)", "Time", "T", "slice")


def _time_start(column):
    """Where the name of the time starts, or None if it isn't a time."""
    for name in _TIME_COLUMNS:
        if column == name:
            return 0
        if column.endswith("_" + name):
            return len(column) - len(name)
    return None


def _track_prefix(columns, column):
    """What all columns of the track start with."""
    prefixes = [name[: _time_start(name)] for name in columns if _time_start(name)]
    return max(
        (p for p in prefixes if column.startswith(p) or column + "_" == p),
        key=len,
        default="",
    )


def _track_numbers(columns, item):
    if "*" not in item:
        return [""] if item in columns else []
    start, end = item.split("*", 1)
    numbers = [
        name[len(start) : len(name) - len(end)]
        for name in columns
        if len(name) > len(start) + len(end)
        and name.startswith(start)
        and name.endswith(end)
    ]
    return sorted((n for n in numbers if _re.fullmatch("[0-9]{1,9}", n)), key=int)


def _region_column(columns, region_column, prefix):
    start = _time_start(region_column)
    if start is not None and prefix + region_column[start:] in columns:
        return prefix + region_column[start:]
    return region_column if region_column in columns else None


def _video_length(metadata):
    if metadata is None or not metadata.images:
        return 0
    return metadata.images[0].get("sizeT") or 0


def _missing_attribute(hints):
    def __getattr__(self, name):
        kind = type(self).__name__.lstrip("_")
        message = f"'{kind}' object has no attribute '{name}'"
        if name in hints:
            message += (
                f". Python scripts use marspylib instead of the Java methods: "
                f"{hints[name]}"
            )
        # Without the suggestions of Python, which include private names.
        raise AttributeError(message, name=name, obj=object())

    return __getattr__


_MarsRecord.__getattr__ = _missing_attribute(_RECORD_HINTS)


class _MarsArchive(_Archive):
    """A marspylib Archive with the records of the archive open in Mars."""

    __getattr__ = _missing_attribute(_ARCHIVE_HINTS)

    def __init__(self, mars, archive_type):
        self._mars = mars
        self._type = _known_archive_type(archive_type)

    @property
    def archive_type(self):
        return self._type

    @_functools.cached_property
    def properties(self):
        properties = _read_properties(_open_record(self._mars.one("properties")))
        properties.archive_type = self._type
        return properties

    def tracks(self, molecule, x, y, region=None):
        """The tracks of a molecule as DataFrames with the columns x and y.

        x and y are names of columns, with * for the number of numbered tracks.
        Only rows with both values are used and, if there is a region, only
        those in it. A track can be empty."""
        metadata = self.get_metadata(molecule.metadata_uid)
        limits = None
        if region is not None:
            limits = molecule.regions.get(region)
            if limits is None and metadata is not None:
                limits = metadata.regions.get(region)
            if limits is None:
                return []
        table = molecule.table
        columns = list(table.columns)
        numeric = {c for c in columns if table[c].dtype.kind in "fiu"}
        length = _video_length(metadata)
        tracks = []
        for number in _track_numbers(columns, y):
            x_column = x.replace("*", number) if number else x
            y_column = y.replace("*", number) if number else y
            if x_column not in numeric or y_column not in numeric:
                continue
            prefix = _track_prefix(columns, y_column)
            rows = table[x_column].notna() & table[y_column].notna()
            if limits is not None:
                column = _region_column(columns, limits.column, prefix)
                if column not in numeric:
                    continue
                rows &= table[column].between(limits.start, limits.end)
            track = _pd.DataFrame(
                {"x": table[x_column][rows], "y": table[y_column][rows]}
            ).reset_index(drop=True)
            frame = next((c for c in (prefix + "T", "T") if c in numeric), None)
            track.attrs["until_end"] = bool(
                frame and length and table[frame][rows].max() >= length - 1
            )
            tracks.append(track)
        return tracks

    def _index(self, kind):
        import json

        return json.loads(self._mars.one("index", kind))

    @_functools.cached_property
    def _molecules(self):
        return _Records(
            self._mars,
            "molecule",
            self._index("molecule"),
            lambda reader: _read_molecule(reader, self._type),
        )

    @_functools.cached_property
    def _metadata(self):
        return _Records(
            self._mars, "metadata", self._index("metadata"), _read_metadata
        )

    _source_path = None


def _input_value(mars, entry):
    kind = entry["kind"]
    if kind == "value":
        return entry["value"]
    if kind == "archive":
        return _MarsArchive(mars, entry["type"])
    reader = _open_record(mars.one("input", entry["name"]))
    if kind == "molecule":
        return _read_molecule(reader, _archive_type_of(entry["type"]))
    if kind == "metadata":
        return _read_metadata(reader)
    return _read_table(reader)


# -- running scripts ----------------------------------------------------------


class _Output:
    """Sends what a script prints to the log in Mars. The worker uses the real
    standard output to talk to Mars."""

    encoding = "utf-8"
    errors = "replace"

    def __init__(self):
        self.task = None
        self._line = ""

    def write(self, text):
        self._line += str(text)
        *lines, self._line = self._line.split("\n")
        if lines and self.task is not None:
            self.task.update(message="mars:log", info={"text": "\n".join(lines)})
        return len(text)

    def flush(self):
        pass

    def finish(self):
        if self._line:
            self.write("\n")
        self.task = None

    def isatty(self):
        return False

    def writable(self):
        return True


_output = _Output()


def _redirect_output(task):
    if _sys.stdout is _output:
        return
    # The worker sends its messages with print.
    type(task)._respond.__globals__["print"] = _functools.partial(
        print, file=_sys.stdout
    )
    _sys.stdout = _output
    _sys.stderr = _output


def _plain_table(name, table):
    """Converts a DataFrame, with the index as first columns if it has names or
    isn't just the numbers of the rows."""
    if not isinstance(table.index, _pd.RangeIndex) or table.index.name:
        table = table.reset_index()
    if len(table) > _MAX_TABLE_ROWS:
        print(f"Only the first {_MAX_TABLE_ROWS} of {len(table)} rows are shown.")
        table = table.head(_MAX_TABLE_ROWS)

    def cell(value):
        if isinstance(value, _np.generic):
            value = value.item()
        if isinstance(value, float) and value != value:
            return None
        if value is None or isinstance(value, (bool, int, float)):
            return value
        return str(value)

    return {
        "columns": [str(column) for column in table.columns],
        "rows": [
            [cell(value) for value in row]
            for row in table.itertuples(index=False, name=None)
        ],
    }


def _plain(name, value):
    """Converts an output to a value Mars can receive."""
    if isinstance(value, _pd.DataFrame):
        return _plain_table(name, value)
    if hasattr(value, "tolist"):
        value = value.tolist()
    if isinstance(value, (list, tuple)):
        return [_plain(name, item) for item in value]
    if value is None or isinstance(value, (bool, int, float)):
        return value
    if not isinstance(value, str):
        raise TypeError(
            f"The output {name} is a {type(value).__name__}, but Mars can only "
            "receive text, numbers, tables and lists. Use "
            "mars.figure_to_imgsrc(fig) to turn a figure into an image."
        )
    if len(value) > _MAX_STRING_LENGTH:
        raise ValueError(
            f"The output {name} has {len(value)} characters, but the limit is "
            f"{_MAX_STRING_LENGTH}. Use a smaller figure or a lower resolution."
        )
    return value


def run_mars_script(task, source, inputs, outputs, directory):
    """Returns the outputs, or the error with the lines of the script."""
    _redirect_output(task)
    _output.task = task

    # Themes and figures of the script that ran before.
    matplotlib.rcdefaults()
    _plt.close("all")

    try:
        mars = _Mars(task, directory)
        names = {"__name__": "__main__", "task": task}
        for entry in inputs:
            names[entry["name"]] = _input_value(mars, entry)
        # Python doesn't keep the source of code that isn't in a file.
        import linecache

        lines = source.splitlines(keepends=True)
        linecache.cache["<script>"] = (len(source), None, lines, "<script>")
        exec(compile(source, "<script>", "exec"), names)
        return {
            "outputs": {
                name: _plain(name, names[name])
                for name in outputs
                if names.get(name) is not None
            }
        }
    except BaseException as error:
        # Without the lines of this file, which mean nothing to the user.
        report = _traceback.TracebackException.from_exception(error)
        report.stack = _traceback.StackSummary.from_list(
            [frame for frame in report.stack if frame.filename != "<string>"]
        )
        return {"error": "".join(report.format())}
    finally:
        _output.finish()
        _plt.close("all")
