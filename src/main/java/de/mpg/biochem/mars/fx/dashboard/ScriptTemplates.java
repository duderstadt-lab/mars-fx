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

package de.mpg.biochem.mars.fx.dashboard;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.apache.commons.io.IOUtils;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * The scripts script widgets start with, the examples and the instructions for
 * AI agents. They contain names in double curly brackets, which are replaced
 * with something from the data of the user.
 *
 * @author Karl Duderstadt
 */
public final class ScriptTemplates {

	/** The number of rows of the table, offered next to the parameters. */
	public static final String TABLE_ROWS = "Table rows";

	/** What molecules can be grouped by. */
	public static final String NO_GROUPS = "Nothing";
	public static final String TAG = "Tag";
	public static final String METADATA = "Metadata";
	public static final String METADATA_TAGS = "Metadata tags";

	/** The group of molecules without a tag. */
	public static final String NO_TAG = "No tag";

	/** The data a script has. The folder has the scripts for it. */
	public enum Data {
			ARCHIVE("archive", List.of("Tracks",
				"Distribution", "ParameterByGroup", "Fractions", "Compare", "Survival",
				"Text"), List.of("JavaFX")),
			MOLECULE("molecule", List.of("Histogram"), List.of("JavaFX")),
			METADATA("metadata", List.of("Text"), List.of()),
			TABLE("table", List.of("Histogram"), List.of("JavaFX"));

		private final String folder;
		private final List<String> python;
		private final List<String> groovy;

		Data(final String folder, final List<String> python,
			final List<String> groovy)
		{
			this.folder = folder;
			this.python = python;
			this.groovy = groovy;
		}
	}

	private static final Map<String, String> LABELS = Map.ofEntries(Map.entry(
		"Start", "Start script"), Map.entry("Tracks", "Tracks"), Map.entry(
			"Distribution", "Distribution"), Map.entry("ParameterByGroup",
				"Compare groups"), Map.entry("Fractions", "Fractions"), Map.entry(
					"Compare", "Compare two values"), Map.entry("Survival",
						"Survival"), Map.entry("Text",
							"Text"), Map.entry("Histogram", "Histogram of a column"), Map
								.entry("JavaFX", "Interactive JavaFX chart"));

	private ScriptTemplates() {}

	/** The examples by the name shown to the user. The first is the start. */
	static Map<String, String> getExamples(final Data data,
		final WidgetLanguage language)
	{
		final Map<String, String> examples = new LinkedHashMap<>();
		examples.put(LABELS.get("Start"), "Start");
		for (final String name : language == WidgetLanguage.PYTHON ? data.python
			: data.groovy)
			examples.put(LABELS.get(name), name);
		return examples;
	}

	/** Values for examples that use the columns of a table. */
	public static Map<String, String> getColumnValues(final Collection<String> columns) {
		final String y = TrackColumns.getDefault(columns);
		final String time = TrackColumns.getTime(columns, y);
		final Map<String, String> values = new LinkedHashMap<>();
		values.put("column_x", quote(time == null ? y : time));
		values.put("column_y", quote(y));
		return values;
	}

	public static String get(final Data data, final WidgetLanguage language,
		final String name, final Map<String, String> values)
	{
		return fill(read(data.folder + "/" + name + (language == WidgetLanguage.PYTHON
			? ".py" : ".groovy")), values);
	}

	public static String getPythonValue(final String parameter) {
		return TABLE_ROWS.equals(parameter) ? "len(molecule.table)"
			: "molecule.parameters.get(" + quote(parameter) + ")";
	}

	/** Text as Python code. The same as in JSON. */
	public static String quote(final String text) {
		try {
			return new ObjectMapper().writeValueAsString(text);
		}
		catch (final JsonProcessingException e) {
			throw new IllegalArgumentException(e);
		}
	}

	/** The instructions for AI agents. */
	static String getInstructions(final Data data, final WidgetLanguage language,
		final Map<String, Collection<String>> dataNames, final String script,
		final String error)
	{
		final StringBuilder names = new StringBuilder();
		dataNames.forEach((kind, items) -> names.append("- ").append(kind).append(
			": ").append(items.isEmpty() ? "none" : String.join(", ", items.stream()
				.map(ScriptTemplates::quote).toList())).append("\n"));

		final Map<String, String> values = new LinkedHashMap<>();
		values.put("inputs", read(data.folder + "/Inputs" + (language ==
			WidgetLanguage.PYTHON ? "Python.md" : "Groovy.md")).strip());
		values.put("names", names.toString().strip());
		values.put("error", error == null ? "" :
			"\n## Error of the current script\n\n```\n" + error.strip() + "\n```\n");
		values.put("language", language == WidgetLanguage.PYTHON ? "python"
			: "groovy");
		// Last, because the script can contain curly brackets.
		values.put("script", script.strip());
		return fill(read(language == WidgetLanguage.PYTHON
			? "InstructionsPython.md" : "InstructionsGroovy.md"), values);
	}

	/** In one pass, so the values can contain anything. */
	private static String fill(final String template,
		final Map<String, String> values)
	{
		final StringBuilder text = new StringBuilder();
		int position = 0;
		while (true) {
			final int start = template.indexOf("{{", position);
			if (start < 0) break;
			final int end = template.indexOf("}}", start);
			final String value = end < 0 ? null : values.get(template.substring(
				start + 2, end));
			if (value == null) {
				text.append(template, position, start + 2);
				position = start + 2;
				continue;
			}
			text.append(template, position, start).append(value);
			position = end + 2;
		}
		return text.append(template.substring(position)).toString();
	}

	private static String read(final String file) {
		try (InputStream in = ScriptTemplates.class.getResourceAsStream(file)) {
			if (in == null) throw new IOException("Missing file " + file);
			return IOUtils.toString(in, StandardCharsets.UTF_8);
		}
		catch (final IOException e) {
			throw new UncheckedIOException(e);
		}
	}
}
