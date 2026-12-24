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
package de.mpg.biochem.mars.fx.bdv.fx.image;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.controlsfx.control.SearchableComboBox;

import de.mpg.biochem.mars.image.DNASegment;
import de.mpg.biochem.mars.molecule.Molecule;
import de.mpg.biochem.mars.table.MarsTable;
import javafx.geometry.Bounds;
import javafx.scene.Node;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.Separator;
import javafx.scene.control.TextField;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.GridPane;
import javafx.scene.paint.Color;
import javafx.scene.text.Text;

/**
 * The Location section for DNA archives: a line along each DNA, from its
 * parameters, and the tracks on it, from the columns of its table.
 */
class DnaLocationSection extends
	AbstractLocationSection<DnaLocationSection.Dna>
{

	private static final String ALL_SOURCES = "All sources";

	// Which columns tracks are drawn from.
	private static final String AUTOMATIC = "Automatic", ORIGINAL = "Original",
			CORRECTED = "Corrected";
	private static final String DRIFT_CORRECTED = "_drift_corr";

	// The source, the number of the track on the DNA and the X column.
	private static final Pattern TRACK_X = Pattern.compile("(.+)_(\\d+)_X");

	static final class Dna {

		String uid;
		// Null if the molecule has no parameters with its ends.
		DNASegment segment;
		// Empty unless they are drawn.
		List<Track> tracks = new ArrayList<>();
	}

	private static final class Track {

		// Its source and number.
		final String name;
		final double[] x, y;
		final Map<Integer, double[]> positions = new HashMap<>();

		/** @param suffix of the names of the X and Y columns. */
		Track(final MarsTable table, final String name, final String suffix) {
			this.name = name;
			x = table.getColumnAsDoubles(name + "_X" + suffix);
			y = table.getColumnAsDoubles(name + "_Y" + suffix);
			if (!table.hasColumn(name + "_T")) return;
			final double[] t = table.getColumnAsDoubles(name + "_T");
			// Shorter tracks are filled up with NaN.
			for (int i = 0; i < t.length; i++)
				if (!Double.isNaN(t[i] + x[i] + y[i])) positions.putIfAbsent(
					(int) t[i], new double[] { x[i], y[i] });
		}
	}

	private final GridPane grid = grid();
	private final CheckBox showDna, showLabel, showTracks;
	private final TextField thickness, radius;
	private final ComboBox<String> source = new SearchableComboBox<>();
	private final ComboBox<String> drift = new ComboBox<>();
	private final ColorChoice trackColors;
	private boolean updatingSources = false;

	DnaLocationSection(final MarsImagePane pane) {
		super(pane,
			"Show all DNAs of this record. They are always shown while none is selected.",
			"One color, or a color for each DNA from a lookup table. glasbey gives the most distinct colors.");
		showDna = checkBox("showDna", "Show", true, this::refresh);
		showDna.setTooltip(new Tooltip("Draw a line along each DNA"));
		showLabel = checkBox("showLabel", "Labels", true, this::refresh);
		showLabel.setTooltip(new Tooltip(
			"Write the start of the UID next to each DNA"));
		thickness = numberField("thickness", 2, this::repaint);

		showTracks = checkBox("showTracks", "Show", false, this::refresh);
		showTracks.setTooltip(new Tooltip(
			"Draw the path of each track on the DNAs and a circle where it is in the timepoint shown"));
		updateSources();
		source.setTooltip(new Tooltip(
			"Whose tracks to draw, from the names of the table columns"));
		choice("source", source, () -> {
			if (!updatingSources) refresh();
		});
		drift.getItems().addAll(AUTOMATIC, ORIGINAL, CORRECTED);
		drift.setValue(AUTOMATIC);
		drift.setMaxWidth(Double.MAX_VALUE);
		drift.setTooltip(new Tooltip(
			"Automatic: the X_drift_corr and Y_drift_corr columns if the image is drift corrected and the track has them, otherwise X and Y.\nOriginal: always X and Y.\nCorrected: only tracks with the drift corrected columns."));
		choice("drift", drift, this::refresh);
		trackColors = new ColorChoice(this, "trackColors", "trackColor",
			Color.MAGENTA, "One color, or a color for each track from a lookup table",
			this::repaint);
		radius = numberField("trackRadius", 3, this::repaint);

		wideRow(grid, heading("DNA"));
		grid.addRow(grid.getRowCount(), showDna, showLabel);
		wideRow(grid, all);
		row(grid, "Color", colors.getNode());
		row(grid, "Thickness", thickness);
		row(grid, "Scale factor", magnification);
		wideRow(grid, centerButton("Center on DNA"));
		wideRow(grid, new Separator());
		wideRow(grid, heading("Tracks"));
		wideRow(grid, showTracks);
		row(grid, "Source", source);
		row(grid, "Drift", drift);
		row(grid, "Color", trackColors.getNode());
		row(grid, "Radius", radius);
	}

	private static Label heading(final String text) {
		final Label label = new Label(text);
		label.setStyle("-fx-font-weight: bold;");
		return label;
	}

	/**
	 * Renames settings of earlier versions: those of the Location section that all
	 * archives had, where Show was for the labels, and those of the DNA section,
	 * which this one replaced.
	 */
	static void updateSettings(final Map<String, Map<String, String>> settings) {
		final Map<String, String> dna = settings.remove("DNA");
		if (dna != null) settings.computeIfAbsent(TITLE,
			k -> new LinkedHashMap<>());
		final Map<String, String> location = settings.get(TITLE);
		if (location == null) return;
		rename(location, "show", "showLabel");
		rename(location, "track", "showTracks");
		if (dna == null) return;
		rename(dna, "show", "showDna");
		location.putAll(dna);
	}

	private static void rename(final Map<String, String> settings,
		final String name, final String newName)
	{
		final String value = settings.remove(name);
		if (value != null) settings.putIfAbsent(newName, value);
	}

	@Override
	protected Node getNode() {
		return grid;
	}

	/** The sources that have tracks. */
	static List<String> findSources(final Collection<String> columns) {
		return new ArrayList<>(columns.stream().map(TRACK_X::matcher).filter(
			Matcher::matches).map(m -> m.group(1)).collect(Collectors.toCollection(
				TreeSet::new)));
	}

	private void updateSources() {
		final List<String> names = findSources(pane.getArchive().getNames(true));
		names.add(0, ALL_SOURCES);
		updatingSources = true;
		try {
			setNames(source, names, ALL_SOURCES);
		}
		finally {
			updatingSources = false;
		}
	}

	@Override
	protected void recordChanged() {
		// Commands can add tracks.
		updateSources();
		super.recordChanged();
	}

	@Override
	void showMolecules() {
		updateSources();
		if (!isShown()) showDna.setSelected(true);
		super.showMolecules();
	}

	// ---------------------------------------------------------------------
	// Overlay

	/** The middle of the DNA, or else of its tracks, or null. */
	@Override
	protected double[] getPosition(final Molecule molecule) {
		final DNASegment dna = getSegment(molecule);
		if (dna != null) return new double[] { (dna.getX1() + dna.getX2()) / 2, (dna
			.getY1() + dna.getY2()) / 2 };
		for (String name : findTracks(molecule.getTable(), ALL_SOURCES)) {
			final String suffix = findSuffix(molecule.getTable(), name, drift
				.getValue(), pane.isDriftCorrected());
			if (suffix == null) continue;
			final double x = molecule.getTable().mean(name + "_X" + suffix);
			final double y = molecule.getTable().mean(name + "_Y" + suffix);
			if (!Double.isNaN(x + y)) return new double[] { x, y };
		}
		return null;
	}

	/** The DNA of a molecule, or null if it has none. */
	private static DNASegment getSegment(final Molecule molecule) {
		final DNASegment segment = new DNASegment(parameter(molecule,
			"Dna_Top_X1"), parameter(molecule, "Dna_Top_Y1"), parameter(molecule,
				"Dna_Bottom_X2"), parameter(molecule, "Dna_Bottom_Y2"));
		return Double.isNaN(segment.getX1() + segment.getY1() + segment.getX2() +
			segment.getY2()) ? null : segment;
	}

	private static double parameter(final Molecule molecule,
		final String name)
	{
		return molecule.hasParameter(name) ? molecule.getParameter(name)
			: Double.NaN;
	}

	/** Names of the tracks of a source, as the columns start. */
	private static List<String> findTracks(final MarsTable table,
		final String source)
	{
		final List<String> names = new ArrayList<>();
		for (String column : table.getColumnHeadingList()) {
			final Matcher m = TRACK_X.matcher(column);
			if (!m.matches() || !ALL_SOURCES.equals(source) && !m.group(1).equals(
				source)) continue;
			final String name = m.group(1) + "_" + m.group(2);
			if (table.hasColumn(name + "_Y")) names.add(name);
		}
		return names;
	}

	/**
	 * What the names of the X and Y columns to use for a track end with, or null
	 * if it has none.
	 *
	 * @param drift the choice of the user.
	 * @param imageCorrected if the image shown is drift corrected.
	 */
	private static String findSuffix(final MarsTable table, final String track,
		final String drift, final boolean imageCorrected)
	{
		final boolean corrected = table.hasColumn(track + "_X" +
			DRIFT_CORRECTED) && table.hasColumn(track + "_Y" + DRIFT_CORRECTED);
		if (CORRECTED.equals(drift)) return corrected ? DRIFT_CORRECTED : null;
		return corrected && imageCorrected && !ORIGINAL.equals(drift)
			? DRIFT_CORRECTED : "";
	}

	@Override
	protected boolean isShown() {
		return showDna.isSelected() || showLabel.isSelected() || showTracks
			.isSelected();
	}

	@Override
	protected Function<Molecule, Dna> describer() {
		final String tracks = showTracks.isSelected() ? source.getValue() : null;
		final String driftChoice = drift.getValue();
		final boolean imageCorrected = pane.isDriftCorrected();
		return molecule -> {
			final Dna dna = new Dna();
			dna.uid = molecule.getUID();
			dna.segment = getSegment(molecule);
			final MarsTable table = molecule.getTable();
			if (tracks != null) for (String name : findTracks(table, tracks)) {
				final String suffix = findSuffix(table, name, driftChoice,
					imageCorrected);
				if (suffix != null) dna.tracks.add(new Track(table, name, suffix));
			}
			return dna.segment == null && dna.tracks.isEmpty() ? null : dna;
		};
	}

	@Override
	protected void prepare(final GraphicsContext gc, final ViewPosition view) {}

	@Override
	protected void draw(final GraphicsContext gc, final ViewPosition view,
		final Dna item)
	{
		final Color color = colors.get(item.uid);
		final DNASegment dna = item.segment;
		if (showDna.isSelected() && dna != null) {
			gc.setStroke(color);
			gc.setLineWidth(number(thickness));
			gc.strokeLine(view.x(dna.getX1(), dna.getY1()), view.y(dna.getX1(), dna
				.getY1()), view.x(dna.getX2(), dna.getY2()), view.y(dna.getX2(), dna
					.getY2()));
		}
		final double r = number(radius) * view.scale();
		for (Track track : item.tracks) {
			gc.setStroke(trackColors.get(item.uid + "_" + track.name));
			gc.setLineWidth(1.5);
			strokePath(gc, view, track);
			final double[] p = track.positions.get(view.timepoint);
			if (p != null) gc.strokeOval(view.x(p[0], p[1]) - r, view.y(p[0],
				p[1]) - r, 2 * r, 2 * r);
		}
		final double[] start = labelStart(view, item);
		if (start != null) {
			gc.setFill(color);
			gc.fillText(MarsImagePane.shortUID(item.uid), start[0], start[1]);
		}
	}

	private static void strokePath(final GraphicsContext gc,
		final ViewPosition view, final Track track)
	{
		gc.beginPath();
		boolean started = false;
		for (int i = 0; i < track.x.length; i++) {
			final double x = track.x[i], y = track.y[i];
			if (Double.isNaN(x + y)) continue;
			if (started) gc.lineTo(view.x(x, y), view.y(x, y));
			else gc.moveTo(view.x(x, y), view.y(x, y));
			started = true;
		}
		gc.stroke();
	}

	/** Beside the middle of the DNA, or null if there is no label in view. */
	private double[] labelStart(final ViewPosition view, final Dna item) {
		final DNASegment dna = item.segment;
		if (!showLabel.isSelected() || dna == null) return null;
		final double centerX = (dna.getX1() + dna.getX2()) / 2;
		final double centerY = (dna.getY1() + dna.getY2()) / 2;
		final double x = view.x(centerX, centerY), y = view.y(centerX, centerY);
		return x >= 0 && y >= 0 && x <= view.width && y <= view.height
			? new double[] { x + 8, y } : null;
	}

	/** The label, the line and the circles of tracks can be clicked. */
	@Override
	protected double distance(final ViewPosition view, final Dna item,
		final double x, final double y)
	{
		final double[] start = labelStart(view, item);
		// Measuring the text is slow, so only if the mouse is at its height.
		if (start != null && Math.abs(y - start[1]) < 30 && x >= start[0]) {
			final Bounds text = new Text(MarsImagePane.shortUID(item.uid))
				.getLayoutBounds();
			// Before any lines there.
			if (text.contains(x - start[0], y - start[1])) return Math.abs(y -
				start[1] - text.getCenterY()) / 1000;
		}
		double distance = Double.POSITIVE_INFINITY;
		final DNASegment dna = item.segment;
		if (showDna.isSelected() && dna != null) distance = ifNear(distanceToLine(
			x, y, view.x(dna.getX1(), dna.getY1()), view.y(dna.getX1(), dna
				.getY1()), view.x(dna.getX2(), dna.getY2()), view.y(dna.getX2(), dna
					.getY2())), number(thickness));
		for (Track track : item.tracks) {
			final double[] p = track.positions.get(view.timepoint);
			if (p != null) distance = Math.min(distance, ifNear(Math.hypot(x - view
				.x(p[0], p[1]), y - view.y(p[0], p[1])), 2 * number(radius) * view
					.scale()));
		}
		return distance;
	}
}
