`#@ MoleculeArchive archive`: the archive.

- `for molecule in archive:` goes through all molecules. `len(archive)` is their number and `archive[uid]` is one of them.
- These are fast, because they don't read the molecules: `archive.molecule_uids()`, `archive.molecule_tags(uid)`, `archive.molecule_has_tag(uid, "name")` and `archive.molecule_metadata_uid(uid)`
- `for metadata in archive.metadata:` goes through all metadata records and `archive.get_metadata(uid)` is one of them. They have `uid`, `tags`, `parameters`, `regions`, `notes`, `microscope` and `source_directory`. Their tags often tell which experiment or condition it is.
- `archive.tracks(molecule, x, y, region=None)` is a list of the tracks of a molecule. Each is a pandas DataFrame with the columns `x` and `y`, without missing values, and can be empty. `x` and `y` are names of columns.
  - A table can have several tracks. The columns of a track start with the same text and one of them is the time, for example `MCM_1_Time_(s)` and `MCM_1_Position_on_DNA`. With `*` in place of the number, for example `MCM_*_Time_(s)` and `MCM_*_Position_on_DNA`, the list has all numbered tracks.
  - With the name of a region, only the part in the region is used. The list is empty if the molecule doesn't have the region.
  - `track.attrs["until_end"]` is True if the track lasts until the end of the video.
- DNA molecules can have either end up, so positions on DNA increase for some molecules and decrease for others.
