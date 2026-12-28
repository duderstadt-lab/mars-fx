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

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Finds the tracks in tables from the names of the columns, whatever the names
 * of the channels and proteins are. A table can have several tracks, for example
 * those of a DNA molecule archive. Then all columns of a track start with the
 * same text, such as "MCM_1_", and one of them is the time. Other columns belong
 * to the time column without such a text.
 * <p>
 * Tracks that only differ in their number, such as MCM_1_X and MCM_2_X, are one
 * item: MCM_*_X.
 * <p>
 * The method tracks in mars_bridge.py follows the same rules.
 *
 * @author Karl Duderstadt
 */
public final class TrackColumns {

	/** Stands for the number of a track. */
	public static final String ANY = "*";

	/** Names of time columns. Seconds are first, because they are preferred. */
	private static final List<String> TIME = List.of("Time_(s)", "Time (s)",
		"Time", "T", "slice");

	/** What is usually of interest, for the first choice of a new chart. */
	private static final List<String> PREFERRED = List.of("Position_on_DNA",
		"Position_on_Branch", "Leading_(kb)", "E", "Area", "X", "x", "Intensity");

	private static final Pattern NUMBERED = Pattern.compile("(.*_)(\\d+)_");

	private TrackColumns() {}

	/** All columns, sorted, with one item for those of numbered tracks. */
	public static List<String> getColumns(final Collection<String> columns) {
		final Set<String> prefixes = getPrefixes(columns);
		final Map<String, Set<String>> numbers = new HashMap<>();
		for (final String prefix : prefixes) {
			final Matcher matcher = NUMBERED.matcher(prefix);
			if (matcher.matches()) numbers.computeIfAbsent(matcher.group(1),
				key -> new HashSet<>()).add(matcher.group(2));
		}
		final Set<String> items = new TreeSet<>();
		for (final String column : columns) {
			final String prefix = getPrefix(prefixes, column);
			final Matcher matcher = NUMBERED.matcher(prefix);
			if (matcher.matches() && column.length() > prefix.length() && numbers.get(
				matcher.group(1)).size() > 1) items.add(matcher.group(1) + ANY + "_" +
					column.substring(prefix.length()));
			else items.add(column);
		}
		return new ArrayList<>(items);
	}

	/** The time of the track a column belongs to, or null. */
	public static String getTime(final Collection<String> columns,
		final String column)
	{
		final String prefix = getPrefix(getPrefixes(columns), column);
		for (final String start : prefix.isEmpty() ? List.of("") : List.of(prefix,
			""))
			for (final String name : TIME)
				if (columns.contains(start + name)) return start + name;
		return null;
	}

	/** The column that is most likely of interest, or an empty text. */
	public static String getDefault(final Collection<String> columns) {
		final Set<String> prefixes = getPrefixes(columns);
		final Comparator<String> order = Comparator.comparingInt(column -> {
			final int index = PREFERRED.indexOf(column.substring(getPrefix(prefixes,
				column).length() > column.length() ? 0 : getPrefix(prefixes, column)
					.length()));
			return index < 0 ? PREFERRED.size() + (isTime(column) ? 1 : 0) : index;
		});
		return columns.stream().min(order.thenComparing(Comparator.naturalOrder()))
			.orElse("");
	}

	/** The name of a column without the part all columns of its track have. */
	public static String getShortName(final Collection<String> columns,
		final String column)
	{
		final String prefix = getPrefix(getPrefixes(columns), column);
		return column.length() > prefix.length() ? column.substring(prefix
			.length()) : column;
	}

	/** Whether both have the same last word, for example a unit. */
	public static boolean isSameKind(final String column, final String other) {
		return column.substring(column.lastIndexOf('_') + 1).equals(other.substring(
			other.lastIndexOf('_') + 1));
	}

	/**
	 * The columns of a table that an item stands for by the number of the track.
	 * The number is an empty text if the item isn't for numbered tracks.
	 */
	public static List<String> getNumbers(final Collection<String> columns,
		final String item)
	{
		final int star = item.indexOf(ANY);
		if (star < 0) return columns.contains(item) ? List.of("") : List.of();
		final String start = item.substring(0, star);
		final String end = item.substring(star + 1);
		return columns.stream().filter(column -> column.length() > start.length() +
			end.length() && column.startsWith(start) && column.endsWith(end)).map(
				column -> column.substring(start.length(), column.length() - end
					.length())).filter(number -> number.matches("\\d{1,9}")).sorted(
						Comparator.comparingInt(Integer::parseInt)).toList();
	}

	public static String withNumber(final String item, final String number) {
		return number.isEmpty() ? item : item.replace(ANY, number);
	}

	/**
	 * The column in which a region is looked up for a track. Regions are usually
	 * added to the time of one track and then apply to all tracks of the
	 * molecule.
	 *
	 * @return null if the region is for something else.
	 */
	public static String getRegionColumn(final Collection<String> columns,
		final String regionColumn, final String trackColumn)
	{
		if (isTime(regionColumn)) {
			final String prefix = getPrefix(getPrefixes(columns), trackColumn);
			final String name = prefix + regionColumn.substring(getTimeStart(
				regionColumn));
			if (columns.contains(name)) return name;
		}
		return columns.contains(regionColumn) ? regionColumn : null;
	}

	/** The number of the time point of a track, or null. */
	public static String getFrame(final Collection<String> columns,
		final String trackColumn)
	{
		final String prefix = getPrefix(getPrefixes(columns), trackColumn);
		return columns.contains(prefix + "T") ? prefix + "T" : columns.contains(
			"T") ? "T" : null;
	}

	private static boolean isTime(final String column) {
		return getTimeStart(column) >= 0;
	}

	/** Where the name of the time starts, or -1 if it isn't a time. */
	private static int getTimeStart(final String column) {
		for (final String name : TIME) {
			if (column.equals(name)) return 0;
			if (column.endsWith("_" + name)) return column.length() - name.length();
		}
		return -1;
	}

	/** What the columns of a track start with, for all tracks. */
	private static Set<String> getPrefixes(final Collection<String> columns) {
		final Set<String> prefixes = new HashSet<>();
		for (final String column : columns) {
			final int start = getTimeStart(column);
			if (start > 0) prefixes.add(column.substring(0, start));
		}
		return prefixes;
	}

	private static String getPrefix(final Set<String> prefixes,
		final String column)
	{
		// The intensity of an integrated peak is only the name of the peak.
		return prefixes.stream().filter(prefix -> column.startsWith(prefix) ||
			(column + "_").equals(prefix)).max(Comparator.comparingInt(
				String::length)).orElse("");
	}
}
