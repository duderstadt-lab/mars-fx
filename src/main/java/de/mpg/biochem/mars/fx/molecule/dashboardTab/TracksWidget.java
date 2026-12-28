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
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

import org.scijava.plugin.Plugin;
import org.scijava.plugin.SciJavaPlugin;

import de.mpg.biochem.mars.fx.dashboard.ScriptTemplates;
import de.mpg.biochem.mars.fx.dashboard.TrackColumns;
import de.mpg.biochem.mars.fx.plot.tools.MarsNumericAxis;
import de.mpg.biochem.mars.molecule.Molecule;
import io.fair_acc.chartfx.XYChart;
import io.fair_acc.chartfx.renderer.LineStyle;
import io.fair_acc.chartfx.renderer.spi.ErrorDataSetRenderer;
import io.fair_acc.dataset.spi.DefaultErrorDataSet;
import io.fair_acc.dataset.utils.DataSetStyleBuilder;
import javafx.scene.Node;
import net.imagej.ops.Initializable;

/**
 * The tracks of many molecules on top of each other, with their average.
 *
 * @author Karl Duderstadt
 */
@Plugin(type = MoleculeArchiveDashboardWidget.class, name = "TracksWidget")
public class TracksWidget extends AbstractChartWidget implements SciJavaPlugin,
	Initializable
{

	/** How the tracks are placed. */
	static final String MEASURED = "As measured";
	static final String FROM_START = "From their start";
	static final String SAME_DIRECTION = "From their start, same direction";

	private static final String TIME = "Time";
	private static final String NOTHING = "Nothing";
	private static final String AVERAGE = "Average";
	private static final String LONGEST = "Longest track";

	/** More can't be told apart and would be slow. */
	private static final int MAX_TRACKS = 200;

	/** Two points for each part of a track are enough for the width of a chart. */
	private static final int TRACK_PARTS = 400;

	private MarsNumericAxis xAxis;
	private MarsNumericAxis yAxis;
	private ErrorDataSetRenderer renderer;
	private Choice y;
	private Choice other;
	private Choice x;
	private Choice arrangement;
	private Choice highlight;

	/** The tracks of a molecule for both columns, already placed. */
	private record Tracks(List<ChartData.Line> main,
		List<ChartData.Line> other)
	{}

	@Override
	protected XYChart createChart() {
		xAxis = createAxis();
		yAxis = createAxis();
		renderer = createRenderer(LineStyle.NORMAL);
		return createChart(xAxis, yAxis, renderer);
	}

	@Override
	protected void addMenus() {
		y = addMenu("y", "Column", this::getColumns, columns -> ChartSource
			.getDefaultColumn(archive), AbstractChartWidget::getColumnHelp);
		other = addMenu("other", "Second column", () -> {
			final List<String> columns = getColumns();
			columns.remove(y.get());
			// Those that fit on the same axis are first.
			columns.sort(Comparator.comparing(column -> !TrackColumns.isSameKind(
				column, y.get())));
			columns.add(0, NOTHING);
			return columns;
		}, columns -> NOTHING, item -> NOTHING.equals(item)
			? "Select a column to show it in orange, for example another protein."
			: "Shown in orange.");
		x = addMenu("x", "X axis", () -> {
			final List<String> columns = getColumns();
			columns.add(0, TIME);
			return columns;
		}, columns -> TIME, item -> TIME.equals(item)
			? "The time that belongs to the column." : getColumnHelp(item));
		arrangement = addMenu("arrangement", "Start of the tracks", () -> new ArrayList<>(List.of(
			MEASURED, FROM_START, SAME_DIRECTION)), items -> getDefaultArrangement(
				TrackColumns.getShortName(getColumns(), y.get())), item -> switch (item) {
					case FROM_START -> "All tracks start at 0.";
					case SAME_DIRECTION -> "All tracks start at 0, and those that go down are turned over so that all go up.";
					default -> "The values as they are in the tables.";
				});
		highlight = addMenu("highlight", "Thick line", () -> new ArrayList<>(List.of(
			AVERAGE, LONGEST, NOTHING)), items -> AVERAGE, item -> switch (item) {
				case AVERAGE -> "The average of the tracks, where at least a fifth of them are still there.";
				case LONGEST -> "The track that lasts longest.";
				default -> "No thick line.";
			});
		addFilterMenus();
	}

	/** DNA molecules can have either end up, so positions go both ways. */
	static String getDefaultArrangement(final String shortColumn) {
		return shortColumn.startsWith("Position_on") ? SAME_DIRECTION : MEASURED;
	}

	private String getX(final String column) {
		return TIME.equals(x.get()) ? TrackColumns.getTime(getColumns(), column) : x
			.get();
	}

	@Override
	protected String getInfo() {
		return "Shows how a value changes over time, for example the position of a polymerase on DNA. Each thin line is one track." +
			"\n\n" +
			"The thick line shows what the tracks have in common. Tracks can start together at 0, so that molecules that started at different times or places can be compared." +
			"\n\n" +
			"Good for a first look at all molecules and for finding unusual ones.";
	}

	@Override
	protected String getDescription() {
		final StringBuilder text = new StringBuilder("Each thin line is the ");
		text.append(TrackColumns.getShortName(getColumns(), y.get())).append(
			" of one track");
		if (TIME.equals(x.get())) text.append(" over time");
		text.append(".");
		if (AVERAGE.equals(highlight.get())) text.append(
			" The thick line is the average.");
		else if (LONGEST.equals(highlight.get())) text.append(
			" The thick line is the longest track.");
		if (!MEASURED.equals(arrangement.get())) text.append(
			" All start at 0").append(SAME_DIRECTION.equals(arrangement.get())
				? " and those that go down are turned to go up." : ".");
		return text.toString();
	}

	@Override
	protected Result calculate() throws InterruptedException {
		final String yName = y.get();
		final String xName = getX(yName);
		final String otherName = NOTHING.equals(other.get()) ? null : other.get();
		final String otherX = otherName == null ? null : getX(otherName);
		final String place = arrangement.get();
		final String highlighted = highlight.get();
		final String regionName = getRegion();
		final List<String> matching = getUIDs();
		if (xName == null) return createMessage(ChartSource.of(archive,
			TrackValue.MEAN.getName(), yName));
		final List<String> sample = ChartData.getSample(matching, MAX_TRACKS);

		final List<ChartData.Line> lines = new ArrayList<>();
		final List<ChartData.Line> otherLines = new ArrayList<>();
		final int[] longest = { -1, -1 };
		final int[] molecules = { 0 };
		ChartData.read(archive, sample, molecule -> getTracks(molecule, xName,
			yName, otherX, otherName, place, regionName), (uid, tracks) -> {
				if (tracks.main().isEmpty()) return;
				molecules[0]++;
				for (final ChartData.Line line : tracks.main()) {
					if (longest[0] < 0 || TrackValue.DURATION.calculate(
						line) > TrackValue.DURATION.calculate(lines.get(longest[0])))
					{
						longest[0] = lines.size();
						longest[1] = tracks.other().isEmpty() ? -1 : otherLines.size();
					}
					lines.add(line);
				}
				otherLines.addAll(tracks.other());
			}, count -> {});
		if (lines.isEmpty()) return createMessage(ChartSource.of(archive,
			TrackValue.MEAN.getName(), yName));

		final List<DefaultErrorDataSet> dataSets = new ArrayList<>();
		final boolean faint = !NOTHING.equals(highlighted);
		addTracks(dataSets, lines, yName, COLORS[0], faint);
		addTracks(dataSets, otherLines, otherName, COLORS[1], faint);
		// Last, so they are on top.
		if (AVERAGE.equals(highlighted)) {
			dataSets.add(createDataSet(yName, ChartData.getAverage(lines), COLORS[0],
				2.5));
			if (!otherLines.isEmpty()) dataSets.add(createDataSet(otherName, ChartData
				.getAverage(otherLines), COLORS[1], 2.5));
		}
		else if (LONGEST.equals(highlighted)) {
			dataSets.add(createDataSet(yName, lines.get(longest[0]), COLORS[0], 2.5));
			if (longest[1] >= 0) dataSets.add(createDataSet(otherName, otherLines.get(
				longest[1]), COLORS[1], 2.5));
		}

		final StringBuilder note = new StringBuilder();
		note.append(lines.size() + otherLines.size()).append(" tracks of ").append(
			molecules[0]);
		if (molecules[0] < matching.size()) note.append(" of ").append(matching
			.size());
		note.append(" molecules");
		if (otherName != null) note.append(". Orange: ").append(otherName);
		final boolean fromStart = !MEASURED.equals(place);
		return () -> {
			xAxis.setName((TIME.equals(x.get()) ? TrackColumns.getShortName(
				getColumns(), xName) : xName) + (fromStart ? " from start" : ""));
			yAxis.setName((otherName == null ? yName : TrackColumns.getShortName(
				getColumns(), yName)) + (fromStart ? " from start" : ""));
			setData(renderer, dataSets);
			setNote(note.toString());
		};
	}

	/** Reads and places the tracks of a molecule. */
	private Tracks getTracks(final Molecule molecule, final String xName,
		final String yName, final String otherX, final String otherName,
		final String place, final String regionName)
	{
		final List<ChartData.Line> main = getLines(molecule, xName, yName,
			regionName);
		// The other tracks are only of use together with the main one.
		final List<ChartData.Line> others = otherX == null || main.isEmpty() ? List
			.of() : getLines(molecule, otherX, otherName, regionName);
		if (MEASURED.equals(place) || main.isEmpty()) return new Tracks(main,
			others);

		final List<ChartData.Line> placed = new ArrayList<>();
		for (final ChartData.Line line : main)
			placed.add(place(line, line, line, place));
		// Keeps where they are relative to the main track.
		final List<ChartData.Line> placedOthers = new ArrayList<>();
		for (final ChartData.Line line : others)
			placedOthers.add(place(line, main.get(0), TrackColumns.isSameKind(yName,
				otherName) ? main.get(0) : line, place));
		return new Tracks(placed, placedOthers);
	}

	private List<ChartData.Line> getLines(final Molecule molecule,
		final String xName, final String yName, final String regionName)
	{
		return ChartData.getTracks(archive, molecule, xName, yName, regionName)
			.stream().map(ChartData.Track::line).filter(line -> line.x().length > 0)
			.toList();
	}

	/**
	 * Moves a track.
	 *
	 * @param xStart The track whose start becomes x = 0.
	 * @param yStart The track whose start becomes y = 0 and whose direction becomes
	 *          up.
	 */
	private static ChartData.Line place(final ChartData.Line line,
		final ChartData.Line xStart, final ChartData.Line yStart,
		final String place)
	{
		final double x0 = xStart.x()[TrackValue.getFirst(xStart)];
		final double y0 = TrackValue.getStart(yStart);
		final double direction = SAME_DIRECTION.equals(place) && TrackValue
			.getSlope(yStart) < 0 ? -1 : 1;
		return new ChartData.Line(Arrays.stream(line.x()).map(value -> value - x0)
			.toArray(), Arrays.stream(line.y()).map(value -> direction * (value - y0))
				.toArray());
	}

	private static void addTracks(final List<DefaultErrorDataSet> dataSets,
		final List<ChartData.Line> lines, final String name, final String color,
		final boolean faint)
	{
		for (final ChartData.Line line : lines)
			dataSets.add(createDataSet(name, line, color + (faint ? "40" : "90"), 1));
	}

	private static DefaultErrorDataSet createDataSet(final String name,
		final ChartData.Line line, final String color, final double width)
	{
		final ChartData.Line reduced = ChartData.reduce(line, TRACK_PARTS);
		final DefaultErrorDataSet dataSet = new DefaultErrorDataSet(name);
		for (int i = 0; i < reduced.x().length; i++)
			dataSet.add(reduced.x()[i], reduced.y()[i]);
		dataSet.setStyle(DataSetStyleBuilder.newInstance().setDatasetColor(color)
			.setLineWidth(width).build());
		return dataSet;
	}

	@Override
	protected String getScriptName() {
		return "Tracks";
	}

	@Override
	protected Map<String, String> getScriptValues() {
		final Map<String, String> values = getScriptSettings(
			ScriptTemplates.NO_GROUPS);
		final String otherName = NOTHING.equals(other.get()) ? null : other.get();
		ChartScripts.putTracks(values, getX(y.get()), y.get(), otherName,
			arrangement.get());
		values.put("other_x", ScriptTemplates.quote(String.valueOf(getX(
			otherName == null ? y.get() : otherName))));
		values.put("other_start", otherName == null || TrackColumns.isSameKind(y
			.get(), otherName) ? "False" : "True");
		values.put("highlight", ScriptTemplates.quote(AVERAGE.equals(highlight
			.get()) ? "average" : LONGEST.equals(highlight.get()) ? "longest"
				: "nothing"));
		return values;
	}

	@Override
	public Node getIcon() {
		return createIcon("xychartIcon");
	}

	@Override
	public String getName() {
		return "TracksWidget";
	}

	@Override
	public String getLabel() {
		return "Tracks";
	}
}
