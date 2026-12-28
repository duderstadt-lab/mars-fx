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

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import de.mpg.biochem.mars.fx.dashboard.ScriptTemplates;
import de.mpg.biochem.mars.molecule.MoleculeArchive;

/**
 * Fills in the Python scripts of the charts, which are also the examples of the
 * script widget in the main dashboard.
 *
 * @author Karl Duderstadt
 */
final class ChartScripts {

	private ChartScripts() {}

	/**
	 * What all scripts have.
	 *
	 * @param tag Null for all molecules.
	 * @param region Null for whole tracks.
	 * @param groupBy An item of the menu for groups.
	 */
	static Map<String, String> getSettings(final String tag,
		final String region, final String groupBy)
	{
		final Map<String, String> values = new LinkedHashMap<>();
		values.put("tag", getText(tag));
		values.put("region", getText(region));
		values.put("group_settings", "");
		switch (groupBy) {
			case ScriptTemplates.NO_GROUPS:
				values.put("groups", "[\"All molecules\"]");
				break;
			case ScriptTemplates.TAG:
				values.put("groups", "[name for name in molecule.tags if name != tag] or [" +
					ScriptTemplates.quote(ScriptTemplates.NO_TAG) + "]");
				break;
			case ScriptTemplates.METADATA:
				values.put("groups", "[molecule.metadata_uid]");
				break;
			case ScriptTemplates.METADATA_TAGS:
				values.put("group_settings",
					"# The tags of the metadata records, without those all of them have\n" +
						getTags("metadata_tags",
							"{metadata.uid: set(metadata.tags) for metadata in archive.metadata}"));
				values.put("groups", getJoinedTags("metadata_tags",
					"molecule.metadata_uid"));
				break;
			default:
				values.put("groups", getParameterText(groupBy));
		}
		return values;
	}

	static Map<String, String> getFractionValues(final String category) {
		final Map<String, String> values = new LinkedHashMap<>();
		if (ScriptTemplates.TAG.equals(category)) {
			values.put("category_settings",
				"# The tags of the molecules, without those all of them have\n" + getTags(
					"molecule_tags",
					"{uid: set(archive.molecule_tags(uid)) - {tag} for uid in uids}"));
			values.put("categories", getJoinedTags("molecule_tags", "molecule.uid"));
		}
		else {
			values.put("category_settings", "");
			values.put("categories", getParameterText(category));
		}
		return values;
	}

	/** Values for the examples, the same as those of new charts. */
	static Map<String, String> getExampleValues(
		final MoleculeArchive<?, ?, ?, ?> archive, final String name)
	{
		final String column = ChartSource.getDefaultColumn(archive);
		final String region = ChartSource.getDefaultRegion(archive);
		final String show = ChartSource.getDefaultShow(archive, column);
		final boolean track = TrackValue.of(show) != null;
		final ChartSource source = ChartSource.of(archive, show, column);
		final Map<String, String> values = getSettings(null, region,
			"ParameterByGroup".equals(name) ? ChartSource.getDefaultGroups(archive)
				: "Fractions".equals(name) ? FractionsWidget.getDefaultGroups(archive)
					: ScriptTemplates.NO_GROUPS);
		switch (name) {
			case "Compare":
				putPairs(values, track ? ChartSource.of(archive, TrackValue.DURATION
					.getName(), column) : source, source);
				break;
			case "Fractions":
				values.putAll(getFractionValues(FractionsWidget.getDefaultCategory(
					archive)));
				break;
			case "Survival":
				final ChartSource time = track ? ChartSource.of(archive,
					TrackValue.DURATION.getName(), column) : source;
				putValues(values, time);
				putSurvival(values, time);
				break;
			case "Tracks":
				putTracks(values, source.time(), column, null, TracksWidget
					.getDefaultArrangement(source.shortColumn()));
				values.put("other_x", values.get("x"));
				values.put("other_start", "False");
				values.put("highlight", "\"average\"");
				break;
			default:
				putValues(values, source);
		}
		values.put("stat", "\"count\"");
		values.put("fraction", "True");
		// For the JavaFX example, which draws one table.
		final List<String> columns = archive.getNumberOfMolecules() == 0 ? List.of()
			: archive.get(archive.getMoleculeUIDs().get(0)).getTable()
				.getColumnHeadingList();
		values.putAll(ScriptTemplates.getColumnValues(columns));
		return values;
	}

	static void putValues(final Map<String, String> values,
		final ChartSource source)
	{
		values.put("settings", source.getPythonSettings("", null));
		values.put("values", source.getPythonValues(""));
		values.put("label", ScriptTemplates.quote(source.getLabel()));
	}

	/** Tracks that last until the end of the video have not ended. */
	static void putSurvival(final Map<String, String> values,
		final ChartSource source)
	{
		values.put("pairs", TrackValue.of(source.show()) == TrackValue.DURATION
			? "[\n        (track.x.max() - track.x.min(), not track.attrs[\"until_end\"])\n        for track in archive.tracks(molecule, time, column, region)\n        if len(track)\n    ]"
			: "[(value, True) for value in " + source.getPythonValues("") + "]");
	}

	static void putPairs(final Map<String, String> values, final ChartSource x,
		final ChartSource y)
	{
		values.put("settings", x.getPythonSettings("x_", null) + y
			.getPythonSettings("y_", null));
		values.put("pairs", ChartSource.getPythonPairs(x, y));
		values.put("x_label", ScriptTemplates.quote(x.getLabel()));
		values.put("y_label", ScriptTemplates.quote(y.getLabel()));
	}

	static void putTracks(final Map<String, String> values, final String x,
		final String y, final String other, final String arrangement)
	{
		values.put("x", ScriptTemplates.quote(x == null ? "" : x));
		values.put("y", ScriptTemplates.quote(y));
		values.put("other", getText(other));
		values.put("from_start", TracksWidget.MEASURED.equals(arrangement)
			? "False" : "True");
		values.put("same_direction", TracksWidget.SAME_DIRECTION.equals(
			arrangement) ? "True" : "False");
	}

	private static String getText(final String text) {
		return text == null ? "None" : ScriptTemplates.quote(text);
	}

	private static String getTags(final String name, final String tags) {
		return name + " = " + tags + "\nif len(" + name + ") > 1:\n    common = set.intersection(*" + name +
			".values())\n    " + name + " = {uid: tags - common for uid, tags in " +
			name + ".items()}\n";
	}

	private static String getJoinedTags(final String name, final String uid) {
		return "[\", \".join(sorted(" + name + "[" + uid + "])) or " +
			ScriptTemplates.quote(ScriptTemplates.NO_TAG) + "]";
	}

	/** An empty list if the molecule doesn't have the parameter. */
	private static String getParameterText(final String parameter) {
		return "[\n            f\"{value:.6g}\" if isinstance(value, float) else str(value)\n            for value in [molecule.parameters.get(" +
			ScriptTemplates.quote(parameter) +
			")]\n            if value is not None and value == value\n        ]";
	}
}
