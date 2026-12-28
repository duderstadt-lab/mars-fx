/*-
 * #%L
 * JavaFX GUI for processing single-molecule TIRF and FMT data in the Structure and Dynamics of Molecular Machines research group.
 * %%
 * Copyright (C) 2018 - 2026 Karl Duderstadt
 * %%
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions are met:
 * 
 * 1. Redistributions of source code must retain the above copyright notice,
 *    this list of conditions and the following disclaimer.
 * 2. Redistributions in binary form must reproduce the above copyright notice,
 *    this list of conditions and the following disclaimer in the documentation
 *    and/or other materials provided with the distribution.
 * 
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS"
 * AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE
 * IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE
 * ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT HOLDERS OR CONTRIBUTORS BE
 * LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR
 * CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF
 * SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS
 * INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN
 * CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE)
 * ARISING IN ANY WAY OUT OF THE USE OF THIS SOFTWARE, EVEN IF ADVISED OF THE
 * POSSIBILITY OF SUCH DAMAGE.
 * #L%
 */

package de.mpg.biochem.mars.fx.molecule.dashboardTab;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

import de.mpg.biochem.mars.fx.dashboard.ScriptTemplates;
import de.mpg.biochem.mars.fx.dashboard.TrackColumns;
import de.mpg.biochem.mars.metadata.MarsMetadata;
import de.mpg.biochem.mars.molecule.Molecule;
import de.mpg.biochem.mars.molecule.MoleculeArchive;

/**
 * Where a chart gets its numbers from: a parameter, or a number calculated from
 * a column of the tables. Also suggests what a new chart shows and writes the
 * Python code for the same numbers.
 *
 * @param show Name of a parameter, TABLE_ROWS or the name of a TrackValue.
 * @param column An item of {@link TrackColumns#getColumns}.
 * @param time The time for the column, or null if there is none.
 * @param shortColumn The column for labels.
 * @author Karl Duderstadt
 */
record ChartSource(String show, String column, String time,
	String shortColumn)
{

	/** Enough to see what most molecules have. */
	private static final int SAMPLE = 20;

	static ChartSource of(final MoleculeArchive<?, ?, ?, ?> archive,
		final String show, final String column)
	{
		final List<String> columns = getColumns(archive);
		return new ChartSource(show, column, TrackColumns.getTime(columns, column),
			TrackColumns.getShortName(columns, column));
	}

	boolean isTrack() {
		return TrackValue.of(show) != null;
	}

	String getLabel() {
		final TrackValue value = TrackValue.of(show);
		return value == null ? show : value.getLabel(shortColumn, time);
	}

	/** What has the numbers. */
	String getUnits() {
		return isTrack() ? "tracks" : "molecules";
	}

	/** The number in the middle of a sentence. */
	String getText() {
		final TrackValue value = TrackValue.of(show);
		if (value == null) return ScriptTemplates.TABLE_ROWS.equals(show)
			? "number of table rows" : show;
		final String text = value.getLabel(shortColumn, null).replaceFirst(
			" \\([^)]*\\)$", "").replace(", either direction", "");
		return text.substring(0, 1).toLowerCase() + text.substring(1);
	}

	/** One number for each track or the parameter. Can contain NaN. */
	List<Double> getValues(final MoleculeArchive<?, ?, ?, ?> archive,
		final Molecule molecule, final String region)
	{
		final TrackValue value = TrackValue.of(show);
		if (value == null) return List.of(ChartData.getValue(molecule, show));
		if (time == null) return List.of();
		return ChartData.getTracks(archive, molecule, time, column, region).stream()
			.map(track -> value.calculate(track.line())).toList();
	}

	/** Pairs of numbers of the same track. A parameter is the same for all. */
	static List<double[]> getPairs(final MoleculeArchive<?, ?, ?, ?> archive,
		final Molecule molecule, final ChartSource x, final ChartSource y,
		final String region)
	{
		final List<Double> xs = x.getValues(archive, molecule, region);
		final List<Double> ys = y.getValues(archive, molecule, region);
		if (xs.isEmpty() || ys.isEmpty()) return List.of();
		final int count = !x.isTrack() ? ys.size() : !y.isTrack() ? xs.size() : Math
			.min(xs.size(), ys.size());
		final List<double[]> pairs = new ArrayList<>();
		for (int i = 0; i < count; i++)
			pairs.add(new double[] { xs.get(x.isTrack() ? i : 0), ys.get(y.isTrack()
				? i : 0) });
		return pairs;
	}

	// -- what a new chart shows --

	static List<String> getColumns(final MoleculeArchive<?, ?, ?, ?> archive) {
		return TrackColumns.getColumns(archive.properties().getColumnSet());
	}

	static List<String> getRegions(final MoleculeArchive<?, ?, ?, ?> archive) {
		final TreeSet<String> regions = new TreeSet<>(archive.properties()
			.getRegionSet());
		// They can also be added to metadata records, usually to all of them.
		for (final String uid : ChartData.getSample(new ArrayList<>(archive
			.getMetadataUIDs()), SAMPLE))
		{
			final MarsMetadata metadata = archive.getMetadata(uid);
			if (metadata != null) regions.addAll(metadata.getRegionNames());
		}
		return new ArrayList<>(regions);
	}

	private static List<Molecule> getSample(
		final MoleculeArchive<?, ?, ?, ?> archive)
	{
		final List<Molecule> sample = new ArrayList<>();
		for (final String uid : ChartData.getSample(new ArrayList<>(archive
			.getMoleculeUIDs()), SAMPLE))
		{
			final Molecule molecule = archive.get(uid);
			if (molecule != null) sample.add(molecule);
		}
		return sample;
	}

	/**
	 * A position, area or intensity. If several tracks have it, the one with
	 * regions, because the user worked with it.
	 */
	static String getDefaultColumn(final MoleculeArchive<?, ?, ?, ?> archive) {
		final List<String> columns = getColumns(archive);
		final String first = TrackColumns.getDefault(columns);
		final String name = TrackColumns.getShortName(columns, first);
		final List<String> candidates = columns.stream().filter(
			column -> TrackColumns.getShortName(columns, column).equals(name)).toList();
		if (candidates.size() < 2) return first;
		final Map<String, Integer> counts = new LinkedHashMap<>();
		for (final Molecule molecule : getSample(archive)) {
			final Collection<String> tableColumns = molecule.getTable()
				.getColumnHeadingList();
			for (final String candidate : candidates)
				for (final String number : TrackColumns.getNumbers(tableColumns,
					candidate))
				{
					final String column = TrackColumns.withNumber(candidate, number);
					final String start = column.substring(0, column.length() - name
						.length());
					if (molecule.getRegionNames().stream().anyMatch(region -> molecule
						.getRegion(region).getColumn().startsWith(start))) counts.merge(
							candidate, 1, Integer::sum);
				}
		}
		return candidates.stream().max(Comparator.comparingInt((
			String candidate) -> counts.getOrDefault(candidate, 0)).thenComparing(
				Comparator.reverseOrder())).get();
	}

	/** The region most molecules have, or null. */
	static String getDefaultRegion(final MoleculeArchive<?, ?, ?, ?> archive) {
		final List<Molecule> sample = getSample(archive);
		final Map<String, Integer> counts = new LinkedHashMap<>();
		for (final Molecule molecule : sample)
			for (final String region : molecule.getRegionNames())
				counts.merge(region, 1, Integer::sum);
		return counts.entrySet().stream().filter(entry -> entry.getValue() * 2 >
			sample.size()).max(Map.Entry.comparingByValue()).map(Map.Entry::getKey)
			.orElse(null);
	}

	/** The rate for a position on DNA and otherwise the mean. */
	static String getDefaultShow(final MoleculeArchive<?, ?, ?, ?> archive,
		final String column)
	{
		final ChartSource source = of(archive, "", column);
		if (source.time == null) return ScriptTemplates.TABLE_ROWS;
		return (source.shortColumn.startsWith("Position_on") ? TrackValue.SPEED
			: TrackValue.MEAN).getName();
	}

	/** What tells the metadata records apart, or nothing for a single one. */
	static String getDefaultGroups(final MoleculeArchive<?, ?, ?, ?> archive) {
		if (archive.getNumberOfMetadatas() < 2) return ScriptTemplates.TAG;
		final long names = getConditions(archive).values().stream().distinct()
			.count();
		return names > 1 ? ScriptTemplates.METADATA_TAGS : ScriptTemplates.METADATA;
	}

	/** The tags of the metadata records by their UID. */
	static Map<String, String> getConditions(
		final MoleculeArchive<?, ?, ?, ?> archive)
	{
		final Map<String, Collection<String>> tags = new LinkedHashMap<>();
		for (final String uid : archive.getMetadataUIDs()) {
			final MarsMetadata metadata = archive.getMetadata(uid);
			if (metadata != null) tags.put(uid, metadata.getTags());
		}
		return ChartData.joinTags(tags);
	}

	// -- Python --

	/** Definitions for the top of a script. */
	String getPythonSettings(final String start, final String region) {
		return isTrack() ? start + "time = " + ScriptTemplates.quote(time == null
			? "" : time) + "\n" + start + "column = " + ScriptTemplates.quote(column) +
			"\n" : "";
	}

	/** A list with the values of a molecule. */
	String getPythonValues(final String start) {
		final TrackValue value = TrackValue.of(show);
		return value == null ? "[" + ScriptTemplates.getPythonValue(show) + "]"
			: "[" + getPythonNumber("track") + " for track in " + getPythonTracks(
				start) + "]";
	}

	private String getPythonNumber(final String name) {
		final TrackValue value = TrackValue.of(show);
		if (value == null) return ScriptTemplates.getPythonValue(show);
		return value.getPython().replace("track.", name + ".") + " if len(" + name +
			") >= " + value.getPoints() + " else None";
	}

	private static String getPythonTracks(final String start) {
		return "archive.tracks(molecule, " + start + "time, " + start +
			"column, region)";
	}

	static String getPythonPairs(final ChartSource x, final ChartSource y) {
		final String pair = "(" + x.getPythonNumber("track" + (x.isTrack() && y
			.isTrack() ? "_x" : "")) + ", " + y.getPythonNumber("track" + (x
				.isTrack() && y.isTrack() ? "_y" : "")) + ")";
		if (x.isTrack() && y.isTrack()) return "[\n        " + pair +
			"\n        for track_x, track_y in zip(" + getPythonTracks("x_") + ", " +
			getPythonTracks("y_") + ")\n    ]";
		if (!x.isTrack() && !y.isTrack()) return "[" + pair + "]";
		return "[\n        " + pair + "\n        for track in " + getPythonTracks(x
			.isTrack() ? "x_" : "y_") + "\n    ]";
	}
}
