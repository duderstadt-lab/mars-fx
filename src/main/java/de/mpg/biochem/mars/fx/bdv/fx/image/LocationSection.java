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

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.controlsfx.control.SearchableComboBox;

import de.mpg.biochem.mars.molecule.Molecule;
import de.mpg.biochem.mars.table.MarsTable;
import javafx.geometry.Bounds;
import javafx.scene.Node;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.TextField;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.GridPane;
import javafx.scene.paint.Color;
import javafx.scene.text.Text;

/**
 * Where molecules are: a circle and a label on each, its track, the colors of
 * the molecules and how far to zoom in on a molecule when it is selected.
 * Molecules drawn by another section, like objects and arches, only get
 * a label, in the color of what that section draws. The position of those
 * comes from that section, of the others from the X and Y columns.
 */
class LocationSection extends
	AbstractLocationSection<LocationSection.Location>
{

	static final class Location {

		String uid;
		double x, y;
		// X and Y of the track in order, if it is drawn.
		double[] trackX, trackY;
		// Position by timepoint, if the circle follows the molecule.
		Map<Integer, double[]> positions;
		// Where the label goes by timepoint, if it is not next to the circle.
		Map<Integer, double[]> labels;
		// The section that draws the molecule, or null.
		ImageSection shape;

		/** The start of the UID. */
		String getLabel() {
			return MarsImagePane.shortUID(uid);
		}
	}

	private final GridPane grid = grid();
	private final ComboBox<String> tColumn = new SearchableComboBox<>();
	private final ComboBox<String> xColumn = new SearchableComboBox<>();
	private final ComboBox<String> yColumn = new SearchableComboBox<>();
	private final CheckBox show, track;
	private final TextField radius;
	private boolean updatingColumns = false;

	LocationSection(final MarsImagePane pane) {
		super(pane,
			"Show all molecules of this record, also with their objects, arches and other shapes. They are always shown while none is selected.",
			"One color, or a color for each molecule from a lookup table. glasbey gives the most distinct colors. Objects and arches get the same color.");

		updateColumns();
		choice("t", tColumn, () -> {
			if (!updatingColumns) refresh();
		});
		final Runnable columnChosen = () -> {
			if (!updatingColumns) positionChanged();
		};
		choice("x", xColumn, columnChosen);
		choice("y", yColumn, columnChosen);

		show = checkBox("show", "Show", true, this::refresh);
		show.setTooltip(new Tooltip(
			"Circle and label each molecule where it is in the timepoint shown. Objects and arches only get a label."));
		track = checkBox("track", "Track", false, this::refresh);
		track.setTooltip(new Tooltip(
			"Draw the path of each molecule from the X and Y columns"));
		radius = numberField("radius", 5, this::repaint);

		row(grid, "T", tColumn);
		row(grid, "X", xColumn);
		row(grid, "Y", yColumn);
		grid.addRow(grid.getRowCount(), show, track);
		wideRow(grid, all);
		row(grid, "Color", colors.getNode());
		row(grid, "Radius", radius);
		row(grid, "Scale factor", magnification);
		wideRow(grid, centerButton("Center on molecule"));
	}

	@Override
	protected void addOldSettings() {
		// Before Show and Color replaced them.
		oldSetting("circle", value -> setShown(Boolean.parseBoolean(value)));
		oldSetting("label", value -> {
			if (Boolean.parseBoolean(value)) setShown(true);
		});
		oldSetting("rainbow", value -> colors.chooseTable(Boolean.parseBoolean(
			value) ? "Spectrum" : LutColors.SINGLE_COLOR));
	}

	@Override
	protected Node getNode() {
		return grid;
	}

	private void updateColumns() {
		final List<String> names = pane.getArchive().getNames(true).stream()
			.sorted().collect(Collectors.toList());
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

	@Override
	protected void recordChanged() {
		// Commands can add columns.
		updateColumns();
		super.recordChanged();
	}

	private void setShown(final boolean shown) {
		show.setSelected(shown);
	}

	@Override
	void showMolecules() {
		updateColumns();
		final boolean anyShown = pane.getSections().stream().anyMatch(
			s -> s != this && s instanceof MoleculeOverlaySection &&
				((MoleculeOverlaySection<?>) s).isShown());
		if (!anyShown) show.setSelected(true);
		super.showMolecules();
	}

	private void positionChanged() {
		refresh();
		pane.centerOnMolecule();
	}

	/** Mean position of a molecule in the X and Y columns, or null. */
	@Override
	protected double[] getPosition(final Molecule molecule) {
		return position(molecule, xColumn.getValue(), yColumn.getValue());
	}

	private static double[] position(final Molecule molecule, final String xName,
		final String yName)
	{
		if (xName == null || yName == null) return null;
		final MarsTable t = molecule.getTable();
		if (!t.hasColumn(xName) || !t.hasColumn(yName)) return null;
		final double x = t.mean(xName), y = t.mean(yName);
		return Double.isNaN(x) || Double.isNaN(y) ? null : new double[] { x, y };
	}

	@Override
	protected boolean isShown() {
		return show.isSelected() || track.isSelected();
	}

	@Override
	protected Function<Molecule, Location> describer() {
		final String t = tColumn.getValue();
		final String x = xColumn.getValue();
		final String y = yColumn.getValue();
		final boolean withTrack = track.isSelected();
		final boolean withPositions = t != null && show.isSelected();
		final boolean withLabel = show.isSelected();
		final List<ImageSection> others = pane.getSections();
		others.remove(this);
		return molecule -> {
			final Location location = new Location();
			location.uid = molecule.getUID();
			double[] position = null;
			for (ImageSection section : others) {
				if (position != null) break;
				position = section.getPosition(molecule);
				final Map<Integer, double[]> labels = section.getLabelPositions(
					molecule);
				if (position != null || labels != null && !labels.isEmpty())
					location.shape = section;
				if (withLabel && labels != null && !labels.isEmpty())
					location.labels = labels;
			}
			// Of a shape without one, the mean of its label positions.
			if (position == null && location.labels != null) position = mean(
				location.labels);
			if (position == null) position = position(molecule, x, y);
			if (position == null) return null;
			location.x = position[0];
			location.y = position[1];
			final MarsTable rows = molecule.getTable();
			final boolean hasXY = x != null && y != null && rows.hasColumn(x) && rows
				.hasColumn(y);
			if (withTrack && hasXY) {
				location.trackX = rows.getColumnAsDoubles(x);
				location.trackY = rows.getColumnAsDoubles(y);
			}
			if (withPositions && location.shape == null && hasXY && rows.hasColumn(
				t))
			{
				location.positions = new HashMap<>();
				for (int row = 0; row < rows.getRowCount(); row++)
					location.positions.putIfAbsent((int) rows.getValue(t, row),
						new double[] { rows.getValue(x, row), rows.getValue(y, row) });
			}
			return location;
		};
	}

	private static double[] mean(final Map<Integer, double[]> positions) {
		double x = 0, y = 0;
		for (double[] p : positions.values()) {
			x += p[0];
			y += p[1];
		}
		return new double[] { x / positions.size(), y / positions.size() };
	}

	@Override
	protected void prepare(final GraphicsContext gc, final ViewPosition view) {
		gc.setLineWidth(2);
	}

	@Override
	protected void draw(final GraphicsContext gc, final ViewPosition view,
		final Location item)
	{
		final Color own = getColor(item.uid);
		final Color shapeColor = isShape(item) ? item.shape.getLineColor() : null;
		final Color c = own != null ? own : shapeColor != null ? shapeColor
			: colors.getSingle();
		gc.setStroke(c);
		gc.setFill(c);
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

		final double[] start = labelStart(view, item, r);
		if (start != null) gc.fillText(item.getLabel(), start[0], start[1]);
		final double[] center = circleCenter(view, item);
		if (center != null && isVisible(center[0], center[1], r, view)) gc
			.strokeOval(center[0] - r, center[1] - r, 2 * r, 2 * r);
	}

	/** True if another section draws the molecule, so it gets no circle. */
	private static boolean isShape(final Location item) {
		return item.shape != null;
	}

	/** Where the label starts on the canvas, or null if there is none. */
	private double[] labelStart(final ViewPosition view, final Location item,
		final double r)
	{
		if (!show.isSelected()) return null;
		if (isShape(item)) {
			if (item.labels != null) {
				final double[] position = item.labels.get(view.timepoint);
				return position == null ? null : new double[] { view.x(position[0],
					position[1]) + 5, view.y(position[0], position[1]) };
			}
			// Beside the middle of the DNA or arch.
			final double x = view.x(item.x, item.y), y = view.y(item.x, item.y);
			return isVisible(x, y, 0, view) ? new double[] { x + 8, y } : null;
		}
		// Next to the circle.
		final double[] center = circleCenter(view, item);
		return center != null && isVisible(center[0], center[1], r, view)
			? new double[] { center[0] + r + 5, center[1] } : null;
	}

	/** The center of the circle on the canvas, or null if there is none. */
	private double[] circleCenter(final ViewPosition view, final Location item) {
		if (!show.isSelected() || isShape(item)) return null;
		final double[] position = item.positions == null ? new double[] { item.x,
			item.y } : item.positions.get(view.timepoint);
		return position == null || Double.isNaN(position[0] + position[1]) ? null
			: new double[] { view.x(position[0], position[1]), view.y(position[0],
				position[1]) };
	}

	/** The label and the circle can be clicked, the label first. */
	@Override
	protected double distance(final ViewPosition view, final Location item,
		final double x, final double y)
	{
		final double r = number(radius) * view.scale();
		final double[] start = labelStart(view, item, r);
		// Measuring the text is slow, so only if the mouse is at its height.
		if (start != null && Math.abs(y - start[1]) < 30 && x >= start[0]) {
			final Bounds text = new Text(item.getLabel()).getLayoutBounds();
			if (text.contains(x - start[0], y - start[1])) return Math.abs(y -
				start[1] - text.getCenterY()) / 1000;
		}
		final double[] center = circleCenter(view, item);
		if (center == null) return Double.POSITIVE_INFINITY;
		final double distance = Math.hypot(x - center[0], y - center[1]);
		return distance <= r + CLICK_TOLERANCE ? distance
			: Double.POSITIVE_INFINITY;
	}

	private static boolean isVisible(final double x, final double y,
		final double r, final ViewPosition view)
	{
		return x + r >= 0 && y + r >= 0 && x - r <= view.width && y - r <= view.height;
	}
}
