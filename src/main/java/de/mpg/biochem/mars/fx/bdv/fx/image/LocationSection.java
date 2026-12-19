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

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.controlsfx.control.SearchableComboBox;

import de.mpg.biochem.mars.molecule.Molecule;
import de.mpg.biochem.mars.table.MarsTable;
import javafx.scene.Node;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ColorPicker;
import javafx.scene.control.ComboBox;
import javafx.scene.control.TextField;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.GridPane;
import javafx.scene.paint.Color;

/**
 * Where molecules are: which columns or parameters hold the position, what is
 * drawn there and how far to zoom in on a molecule when it is selected. The
 * counterpart of the Location card.
 */
class LocationSection extends MoleculeOverlaySection<LocationSection.Location> {

	private static final String TABLE = "Table";
	private static final String PARAMETERS = "Parameters";
	private static final String DNA = "DNA ends";

	static final class Location {

		String uid;
		double x, y;
		// X and Y of the track in order, if it is drawn.
		double[] trackX, trackY;
		// Position by timepoint, if the circle follows the molecule.
		Map<Integer, double[]> positions;
		Color rainbow;
	}

	private final GridPane grid = grid();
	private final ComboBox<String> source = new ComboBox<>();
	private final ComboBox<String> tColumn = new SearchableComboBox<>();
	private final ComboBox<String> xColumn = new SearchableComboBox<>();
	private final ComboBox<String> yColumn = new SearchableComboBox<>();
	private final CheckBox circle, label, track, follow, all, rainbow;
	private final TextField radius, magnification;
	private final ColorPicker color;
	private boolean updatingColumns = false;

	/**
	 * @param showCircle true to circle the selected molecule from the start.
	 */
	LocationSection(final MarsImagePane pane, final boolean showCircle) {
		super(pane, "Location");
		final boolean perMolecule = pane.isMoleculeView();

		source.getItems().addAll(TABLE, PARAMETERS);
		if (pane.getArchive().isDna()) {
			source.getItems().add(0, DNA);
			source.setTooltip(new Tooltip(
				"DNA ends: halfway between the top and bottom of the DNA. Track and Follow use the T, X and Y columns."));
		}
		source.setValue(detectSource());
		// First, and while settings are restored too, so that the names of the
		// columns or parameters are there when one is chosen.
		source.valueProperty().addListener((ob, o, n) -> updateColumns());
		choice("position", source, this::positionChanged);
		updateColumns();
		choice("t", tColumn, () -> {
			if (!updatingColumns) refresh();
		});
		final Runnable columnChosen = () -> {
			if (!updatingColumns) positionChanged();
		};
		choice("x", xColumn, columnChosen);
		choice("y", yColumn, columnChosen);

		circle = checkBox("circle", "Circle", showCircle, this::refresh);
		label = checkBox("label", "Label", false, this::refresh);
		track = checkBox("track", "Track", false, this::refresh);
		follow = checkBox("follow", "Follow", false, this::refresh);
		follow.setTooltip(new Tooltip(
			"Draw the circle at the position in the timepoint shown instead of the mean position"));
		all = checkBox("all", "All molecules", false, this::refresh);
		all.setTooltip(new Tooltip("Show all molecules of this record"));
		rainbow = checkBox("rainbow", "Rainbow", false, this::refresh);
		rainbow.setTooltip(new Tooltip("A different colour for each molecule"));
		color = colorPicker("color", MarsImagePane.OVERLAY_COLOR, this::repaint);
		radius = numberField("radius", 5, this::repaint);
		magnification = numberField("zoom", 10, pane::centerOnMolecule);
		magnification.setTooltip(new Tooltip(
			"Zoom for a selected molecule, relative to the full view"));

		row(grid, "Source", source);
		row(grid, "T", tColumn);
		row(grid, "X", xColumn);
		row(grid, "Y", yColumn);
		grid.addRow(grid.getRowCount(), circle, label);
		grid.addRow(grid.getRowCount(), track, follow);
		if (perMolecule) grid.addRow(grid.getRowCount(), all, rainbow);
		else wideRow(grid, rainbow);
		row(grid, "Colour", color);
		row(grid, "Radius", radius);
		if (perMolecule) {
			row(grid, "Scale factor", magnification);
			final Button center = new Button("Centre on molecule");
			center.setOnAction(e -> pane.centerOnMolecule());
			wideRow(grid, center);
		}
	}

	@Override
	Node getNode() {
		return grid;
	}

	/**
	 * Where positions are found in this kind of archive: between the ends of the
	 * DNA for DNA molecules, otherwise in the X and Y columns. X and Y parameters
	 * are used if there are no such columns.
	 */
	private String detectSource() {
		if (pane.getArchive().isDna()) return DNA;
		return !hasXY(true) && hasXY(false) ? PARAMETERS : TABLE;
	}

	private boolean hasXY(final boolean columns) {
		final Collection<String> names = pane.getArchive().getNames(columns);
		return find(names, "X") != null && find(names, "Y") != null;
	}

	/** The name itself, or else in lower case as in older archives, or null. */
	private static String find(final Collection<String> names,
		final String name)
	{
		if (names.contains(name)) return name;
		final String lower = name.toLowerCase(Locale.ROOT);
		return names.contains(lower) ? lower : null;
	}

	private void updateColumns() {
		final List<String> names = pane.getArchive().getNames(!PARAMETERS.equals(
			source.getValue())).stream().sorted().collect(Collectors.toList());
		updatingColumns = true;
		try {
			setNames(tColumn, names, "T");
			setNames(xColumn, names, "X");
			setNames(yColumn, names, "Y");
		}
		finally {
			updatingColumns = false;
		}
	}

	private static void setNames(final ComboBox<String> comboBox,
		final List<String> names, final String initial)
	{
		if (comboBox.getItems().equals(names)) return;
		final String value = comboBox.getValue();
		// A SearchableComboBox looks up the value in its filtered list, which is
		// out of date while the names change, so there must be no value then.
		comboBox.setValue(null);
		comboBox.getItems().setAll(names);
		comboBox.setValue(names.contains(value) ? value : find(names, initial));
	}

	@Override
	void recordChanged() {
		// Commands can add columns and parameters.
		updateColumns();
		super.recordChanged();
	}

	private void positionChanged() {
		refresh();
		pane.centerOnMolecule();
	}

	double getMagnification() {
		return number(magnification);
	}

	/** Mean position of a molecule, or null if it has none. */
	double[] getPosition(final Molecule molecule) {
		return position(molecule, source.getValue(), xColumn.getValue(), yColumn
			.getValue());
	}

	private static double[] position(final Molecule molecule,
		final String source, final String xName, final String yName)
	{
		if (DNA.equals(source)) {
			final double[] center = DnaSection.getCenter(molecule);
			// The columns are used for molecules without the ends of the DNA.
			if (center != null) return center;
		}
		if (xName == null || yName == null) return null;
		final double x, y;
		if (!PARAMETERS.equals(source)) {
			final MarsTable t = molecule.getTable();
			if (!t.hasColumn(xName) || !t.hasColumn(yName)) return null;
			x = t.mean(xName);
			y = t.mean(yName);
		}
		else {
			if (!molecule.hasParameter(xName) || !molecule.hasParameter(yName))
				return null;
			x = molecule.getParameter(xName);
			y = molecule.getParameter(yName);
		}
		return Double.isNaN(x) || Double.isNaN(y) ? null : new double[] { x, y };
	}

	@Override
	protected boolean isShown() {
		return circle.isSelected() || label.isSelected() || track.isSelected();
	}

	@Override
	protected boolean isAllShown() {
		return !pane.isMoleculeView() || all.isSelected();
	}

	@Override
	protected Function<Molecule, Location> describer() {
		final String from = source.getValue();
		final boolean table = !PARAMETERS.equals(from);
		final String t = tColumn.getValue();
		final String x = xColumn.getValue();
		final String y = yColumn.getValue();
		final boolean withTrack = table && track.isSelected();
		final boolean withPositions = table && t != null && follow.isSelected();
		return molecule -> {
			final double[] position = position(molecule, from, x, y);
			if (position == null) return null;
			final Location location = new Location();
			location.uid = molecule.getUID();
			location.x = position[0];
			location.y = position[1];
			// Always the same colour for the same molecule.
			location.rainbow = Color.hsb(Math.floorMod(location.uid.hashCode() *
				31L, 360), 0.85, 1);
			final MarsTable rows = molecule.getTable();
			final boolean hasXY = x != null && y != null && rows.hasColumn(x) && rows
				.hasColumn(y);
			if (withTrack && hasXY) {
				location.trackX = rows.getColumnAsDoubles(x);
				location.trackY = rows.getColumnAsDoubles(y);
			}
			if (withPositions && hasXY && rows.hasColumn(t)) {
				location.positions = new HashMap<>();
				for (int row = 0; row < rows.getRowCount(); row++)
					location.positions.putIfAbsent((int) rows.getValue(t, row),
						new double[] { rows.getValue(x, row), rows.getValue(y, row) });
			}
			return location;
		};
	}

	@Override
	protected void prepare(final GraphicsContext gc, final ViewPosition view) {
		gc.setLineWidth(2);
		gc.setStroke(color.getValue());
		gc.setFill(color.getValue());
	}

	@Override
	protected void draw(final GraphicsContext gc, final ViewPosition view,
		final Location item)
	{
		if (rainbow.isSelected()) {
			gc.setStroke(item.rainbow);
			gc.setFill(item.rainbow);
		}
		final double r = number(radius) * view.scale();

		if (track.isSelected() && item.trackX != null) {
			gc.beginPath();
			boolean started = false;
			for (int i = 0; i < item.trackX.length; i++) {
				final double x = item.trackX[i];
				final double y = item.trackY[i];
				if (Double.isNaN(x) || Double.isNaN(y)) continue;
				if (started) gc.lineTo(view.x(x, y), view.y(x, y));
				else gc.moveTo(view.x(x, y), view.y(x, y));
				started = true;
			}
			gc.stroke();
		}

		final double vx = view.x(item.x, item.y);
		final double vy = view.y(item.x, item.y);
		if (label.isSelected() && isVisible(vx, vy, r, view)) gc.fillText(item.uid
			.substring(0, Math.min(6, item.uid.length())), vx + r + 5, vy);

		if (!circle.isSelected()) return;
		if (item.positions == null) strokeCircle(gc, view, vx, vy, r);
		else {
			final double[] position = item.positions.get(view.timepoint);
			if (position != null && !Double.isNaN(position[0]) && !Double.isNaN(
				position[1])) strokeCircle(gc, view, view.x(position[0], position[1]),
					view.y(position[0], position[1]), r);
		}
	}

	private static void strokeCircle(final GraphicsContext gc,
		final ViewPosition view, final double x, final double y, final double r)
	{
		if (isVisible(x, y, r, view)) gc.strokeOval(x - r, y - r, 2 * r, 2 * r);
	}

	private static boolean isVisible(final double x, final double y,
		final double r, final ViewPosition view)
	{
		return x + r >= 0 && y + r >= 0 && x - r <= view.width && y - r <= view.height;
	}
}
