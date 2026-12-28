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

import java.math.BigDecimal;
import java.math.MathContext;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.BiConsumer;
import java.util.function.Function;
import java.util.function.IntConsumer;

import org.scijava.table.DoubleColumn;

import de.mpg.biochem.mars.fx.dashboard.ScriptTemplates;
import de.mpg.biochem.mars.fx.dashboard.TrackColumns;
import de.mpg.biochem.mars.metadata.MarsMetadata;
import de.mpg.biochem.mars.molecule.Molecule;
import de.mpg.biochem.mars.molecule.MoleculeArchive;
import de.mpg.biochem.mars.table.MarsTable;
import de.mpg.biochem.mars.util.MarsRegion;

/**
 * Collects and calculates what the chart widgets show.
 *
 * @author Karl Duderstadt
 */
final class ChartData {

	private static final int CHUNK_SIZE = 200;

	private static final int MAX_BINS = 60;

	private static final int AVERAGE_BINS = 200;

	private ChartData() {}

	/** What a box plot shows of a group. */
	static record Box(double lowerWhisker, double lowerQuartile, double median,
		double upperQuartile, double upperWhisker, double[] outliers)
	{}

	/** The bins of a histogram. */
	static record Bins(double min, double width, int count) {}

	/** The points of a line. */
	static record Line(double[] x, double[] y) {}

	/**
	 * A track with the number of its last time point, which is NaN if it isn't
	 * known.
	 */
	static record Track(Line line, double lastFrame) {}

	/**
	 * Reads molecules, several at the same time, and passes the results on in the
	 * order of the UIDs.
	 *
	 * @param progress Receives the number of molecules read so far.
	 * @throws InterruptedException if the widget was stopped.
	 */
	static <T> void read(final MoleculeArchive<?, ?, ?, ?> archive,
		final Collection<String> uids, final Function<Molecule, T> function,
		final BiConsumer<String, T> results, final IntConsumer progress)
		throws InterruptedException
	{
		final List<String> list = new ArrayList<>(uids);
		for (int start = 0; start < list.size(); start += CHUNK_SIZE) {
			if (Thread.interrupted()) throw new InterruptedException();
			final List<String> chunk = list.subList(start, Math.min(start +
				CHUNK_SIZE, list.size()));
			final List<Object[]> values = chunk.parallelStream().map(uid -> {
				// Molecules can be deleted at any time.
				final Molecule molecule = archive.contains(uid) ? archive.get(uid)
					: null;
				return molecule == null ? null : new Object[] { uid, function.apply(
					molecule) };
			}).filter(Objects::nonNull).toList();
			for (final Object[] value : values) {
				@SuppressWarnings("unchecked")
				final T result = (T) value[1];
				results.accept((String) value[0], result);
			}
			progress.accept(start + chunk.size());
		}
	}

	/** The value of a parameter, NaN if it is missing or not a number. */
	static double getValue(final Molecule molecule, final String parameter) {
		return ScriptTemplates.TABLE_ROWS.equals(parameter) ? molecule.getTable()
			.getRowCount() : molecule.getParameter(parameter);
	}

	/** The groups of a molecule. A molecule with several tags has several. */
	static Collection<String> getGroups(
		final MoleculeArchive<?, ?, ?, ?> archive, final Molecule molecule,
		final String groupBy, final String filterTag,
		final Map<String, String> conditions)
	{
		switch (groupBy) {
			case ScriptTemplates.NO_GROUPS:
				return List.of("All molecules");
			case ScriptTemplates.TAG:
				final List<String> tags = new ArrayList<>(molecule.getTags());
				tags.remove(filterTag);
				return tags.isEmpty() ? List.of(ScriptTemplates.NO_TAG) : tags;
			case ScriptTemplates.METADATA:
				return List.of(String.valueOf(molecule.getMetadataUID()));
			case ScriptTemplates.METADATA_TAGS:
				return List.of(conditions.getOrDefault(molecule.getMetadataUID(),
					ScriptTemplates.NO_TAG));
			default:
				final String value = getText(molecule, groupBy);
				return value == null ? List.of() : List.of(value);
		}
	}

	/** The value of a parameter as text, or null if there is none. */
	static String getText(final Molecule molecule, final String parameter) {
		final Object value = molecule.getParameters().get(parameter);
		if (value instanceof Number) {
			final double number = ((Number) value).doubleValue();
			return !Double.isFinite(number) ? null : new BigDecimal(number).round(
				new MathContext(6)).stripTrailingZeros().toPlainString();
		}
		if (value instanceof Boolean) return (Boolean) value ? "True" : "False";
		return value == null || value.toString().isBlank() ? null : value.toString();
	}

	/**
	 * The tags of each record as one text. Without the tags all records have,
	 * because they don't tell them apart.
	 */
	static Map<String, String> joinTags(
		final Map<String, ? extends Collection<String>> tags)
	{
		Set<String> common = null;
		for (final Collection<String> record : tags.values()) {
			if (common == null) common = new HashSet<>(record);
			else common.retainAll(record);
		}
		final Map<String, String> joined = new HashMap<>();
		for (final Map.Entry<String, ? extends Collection<String>> entry : tags
			.entrySet())
		{
			final Set<String> rest = new TreeSet<>(entry.getValue());
			// Nothing to compare with a single record.
			if (tags.size() > 1) rest.removeAll(common);
			joined.put(entry.getKey(), rest.isEmpty() ? ScriptTemplates.NO_TAG
				: String.join(", ", rest));
		}
		return joined;
	}

	/** The groups with most values in the order of their names. */
	static <T> Map<String, List<T>> getLargest(final Map<String, List<T>> groups,
		final int count)
	{
		final Map<String, List<T>> largest = new LinkedHashMap<>();
		groups.entrySet().stream().sorted((a, b) -> b.getValue().size() - a
			.getValue().size()).limit(count).sorted(Map.Entry.comparingByKey(
				ChartData::compareNames)).forEach(entry -> largest.put(entry.getKey(),
					entry.getValue()));
		return largest;
	}

	/** Numbers by their value, then text, and molecules without a tag last. */
	static int compareNames(final String a, final String b) {
		final double x = getNumber(a);
		final double y = getNumber(b);
		return x != y ? Double.compare(x, y) : a.compareToIgnoreCase(b);
	}

	private static double getNumber(final String name) {
		if (name.equals(ScriptTemplates.NO_TAG)) return Double.POSITIVE_INFINITY;
		return name.matches("-?\\d+(\\.\\d+)?") ? Double.parseDouble(name)
			: Double.MAX_VALUE;
	}

	/** Bins that suit the values, with the rule of Freedman and Diaconis. */
	static Bins getBins(final double[] values) {
		final double[] sorted = values.clone();
		Arrays.sort(sorted);
		final double min = sorted[0];
		final double range = sorted[sorted.length - 1] - min;
		if (!(range > 0)) return new Bins(min - 0.5, 1, 1);
		final double width = 2 * (getQuantile(sorted, 0.75) - getQuantile(sorted,
			0.25)) / Math.cbrt(sorted.length);
		int count = width > 0 ? (int) Math.ceil(Math.min(MAX_BINS, range / width))
			: MAX_BINS;
		count = Math.max(count, Math.min(MAX_BINS, (int) Math.ceil(Math.log(
			sorted.length) / Math.log(2)) + 1));
		// Bins between whole numbers would be empty.
		if (range < count && Arrays.stream(sorted).allMatch(value -> value == Math
			.rint(value))) return new Bins(min - 0.5, 1, (int) range + 1);
		return new Bins(min, range / count, count);
	}

	static int[] count(final double[] values, final Bins bins) {
		final int[] counts = new int[bins.count()];
		for (final double value : values) {
			final int bin = (int) ((value - bins.min()) / bins.width());
			// The maximum belongs to the last bin.
			counts[Math.max(0, Math.min(bin, bins.count() - 1))]++;
		}
		return counts;
	}

	/** Whiskers reach to the last value within 1.5 times the box. */
	static Box getBox(final double[] values) {
		final double[] sorted = values.clone();
		Arrays.sort(sorted);
		final double q1 = getQuantile(sorted, 0.25);
		final double q3 = getQuantile(sorted, 0.75);
		final double min = q1 - 1.5 * (q3 - q1);
		final double max = q3 + 1.5 * (q3 - q1);
		final double[] inside = Arrays.stream(sorted).filter(value -> value >= min &&
			value <= max).toArray();
		return new Box(inside[0], q1, getQuantile(sorted, 0.5), q3,
			inside[inside.length - 1], Arrays.stream(sorted).filter(value -> value <
				min || value > max).toArray());
	}

	static double getQuantile(final double[] sorted, final double p) {
		final double position = p * (sorted.length - 1);
		final int index = (int) position;
		return index + 1 < sorted.length ? sorted[index] + (position - index) *
			(sorted[index + 1] - sorted[index]) : sorted[index];
	}

	/** Some of the items, evenly distributed. */
	static <T> List<T> getSample(final List<T> items, final int count) {
		if (items.size() <= count) return items;
		final List<T> sample = new ArrayList<>(count);
		for (int i = 0; i < count; i++)
			sample.add(items.get((int) ((long) i * items.size() / count)));
		return sample;
	}

	/**
	 * The tracks of a molecule: the rows with numbers in both columns. Tracks
	 * without such rows are empty, so the number of tracks doesn't change.
	 *
	 * @param x A column or an item of {@link TrackColumns#getColumns}.
	 * @param y The same.
	 * @param regionName Only rows in this region, or null for all rows. Molecules
	 *          without the region have no tracks.
	 */
	static List<Track> getTracks(final MoleculeArchive<?, ?, ?, ?> archive,
		final Molecule molecule, final String x, final String y,
		final String regionName)
	{
		MarsRegion region = null;
		if (regionName != null) {
			if (molecule.hasRegion(regionName)) region = molecule.getRegion(
				regionName);
			else {
				final MarsMetadata metadata = archive.getMetadata(molecule
					.getMetadataUID());
				if (metadata != null && metadata.hasRegion(regionName)) region = metadata
					.getRegion(regionName);
			}
			if (region == null) return List.of();
		}

		final MarsTable table = molecule.getTable();
		final List<String> columns = table.getColumnHeadingList();
		final List<Track> tracks = new ArrayList<>();
		for (final String number : TrackColumns.getNumbers(columns, y)) {
			final String yColumn = TrackColumns.withNumber(y, number);
			final String xColumn = TrackColumns.withNumber(x, number);
			if (!isNumeric(table, xColumn) || !isNumeric(table, yColumn)) continue;
			String regionColumn = null;
			if (region != null) {
				regionColumn = TrackColumns.getRegionColumn(columns, region.getColumn(),
					yColumn);
				if (regionColumn == null || !isNumeric(table, regionColumn)) continue;
			}
			final String frameColumn = TrackColumns.getFrame(columns, yColumn);

			final int rows = table.getRowCount();
			final double[] xs = new double[rows];
			final double[] ys = new double[rows];
			double lastFrame = Double.NaN;
			int count = 0;
			for (int row = 0; row < rows; row++) {
				if (region != null) {
					final double value = table.getValue(regionColumn, row);
					if (!(value >= region.getStart() && value <= region.getEnd()))
						continue;
				}
				xs[count] = table.getValue(xColumn, row);
				ys[count] = table.getValue(yColumn, row);
				if (!Double.isFinite(xs[count]) || !Double.isFinite(ys[count]))
					continue;
				count++;
				if (frameColumn != null && isNumeric(table, frameColumn)) {
					final double frame = table.getValue(frameColumn, row);
					if (!(frame <= lastFrame)) lastFrame = frame;
				}
			}
			tracks.add(new Track(new Line(Arrays.copyOf(xs, count), Arrays.copyOf(ys,
				count)), lastFrame));
		}
		return tracks;
	}

	private static boolean isNumeric(final MarsTable table, final String column) {
		return table.hasColumn(column) && table.get(column) instanceof DoubleColumn;
	}

	/**
	 * The fraction that remains after each time (Kaplan-Meier).
	 *
	 * @param times When each one ended or was last seen.
	 * @param ended False if it was still there when the video ended.
	 * @return The corners of the steps.
	 */
	static Line getSurvival(final double[] times, final boolean[] ended) {
		final Integer[] order = new Integer[times.length];
		Arrays.setAll(order, i -> i);
		Arrays.sort(order, Comparator.comparingDouble(i -> times[i]));
		final List<double[]> points = new ArrayList<>();
		double fraction = 1;
		points.add(new double[] { Math.min(0, times[order[0]]), 1 });
		for (int i = 0; i < order.length;) {
			final double time = times[order[i]];
			final int remaining = order.length - i;
			int count = 0;
			for (; i < order.length && times[order[i]] == time; i++)
				if (ended[order[i]]) count++;
			points.add(new double[] { time, fraction });
			if (count > 0) {
				fraction *= 1 - (double) count / remaining;
				points.add(new double[] { time, fraction });
			}
		}
		return new Line(points.stream().mapToDouble(point -> point[0]).toArray(),
			points.stream().mapToDouble(point -> point[1]).toArray());
	}

	/**
	 * Fewer points for drawing. Keeps the lowest and highest of each part, so
	 * peaks don't disappear.
	 */
	static Line reduce(final Line line, final int parts) {
		final int size = line.x().length;
		if (size <= 2 * parts) return line;
		final double[] x = new double[2 * parts];
		final double[] y = new double[2 * parts];
		for (int part = 0; part < parts; part++) {
			final int start = (int) ((long) part * size / parts);
			final int end = (int) ((long) (part + 1) * size / parts);
			int low = start;
			int high = start;
			for (int i = start; i < end; i++) {
				if (line.y()[i] < line.y()[low]) low = i;
				if (line.y()[i] > line.y()[high]) high = i;
			}
			final int first = Math.min(low, high);
			final int second = Math.max(low, high);
			x[2 * part] = line.x()[first];
			y[2 * part] = line.y()[first];
			x[2 * part + 1] = line.x()[second];
			y[2 * part + 1] = line.y()[second];
		}
		return new Line(x, y);
	}

	/**
	 * The average y for each x. Lines rarely have the same x if it is a measured
	 * time, so then it is the average in small ranges of x.
	 */
	static Line getAverage(final List<Line> lines) {
		final double min = lines.stream().flatMapToDouble(line -> Arrays.stream(line
			.x())).min().orElse(0);
		final double max = lines.stream().flatMapToDouble(line -> Arrays.stream(line
			.x())).max().orElse(0);
		final boolean whole = lines.stream().allMatch(line -> Arrays.stream(line
			.x()).allMatch(x -> x == Math.rint(x)));
		// Not more than the tracks have points, or each range has only a few.
		final int bins = (int) Math.max(50, Math.min(AVERAGE_BINS, lines.stream()
			.mapToInt(line -> line.x().length).average().orElse(0)));
		final double width = whole || max == min ? 1 : (max - min) / bins;

		final Map<Integer, double[]> sums = new TreeMap<>();
		for (final Line line : lines)
			for (int i = 0; i < line.x().length; i++) {
				final int bin = (int) Math.min((line.x()[i] - min) / width, whole
					? Integer.MAX_VALUE : bins - 1);
				final double[] sum = sums.computeIfAbsent(bin, key -> new double[3]);
				sum[0] += line.x()[i];
				sum[1] += line.y()[i];
				sum[2]++;
			}
		// A few long tracks at the end are not an average.
		final int fewest = Math.max(lines.size() < 10 ? 1 : 3, (int) Math.ceil(lines
			.size() / 5.0));
		final List<double[]> ends = lines.stream().filter(line -> line
			.x().length > 0).map(line -> new double[] { Arrays.stream(line.x()).min()
				.getAsDouble(), Arrays.stream(line.x()).max().getAsDouble() }).toList();
		final List<double[]> averages = sums.values().stream().map(
			sum -> new double[] { sum[0] / sum[2], sum[1] / sum[2] }).filter(
				average -> ends.stream().filter(end -> end[0] <= average[0] &&
					average[0] <= end[1]).count() >= fewest).toList();
		return new Line(averages.stream().mapToDouble(average -> average[0])
			.toArray(), averages.stream().mapToDouble(average -> average[1])
				.toArray());
	}
}
