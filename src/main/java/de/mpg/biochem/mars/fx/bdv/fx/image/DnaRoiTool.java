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

import java.awt.geom.Line2D;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.DoubleSupplier;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;

import de.mpg.biochem.mars.fx.bdv.DnaMolecule.DnaRoi;
import de.mpg.biochem.mars.fx.bdv.fx.ViewerMouseTool;
import de.mpg.biochem.mars.fx.bdv.fx.ViewerOverlay;
import de.mpg.biochem.mars.image.DNASegment;
import javafx.scene.Cursor;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.input.KeyCode;
import javafx.scene.paint.Color;

/**
 * Shows the DNAs of the ROI Manager as lines with a circle at each end. While
 * drawing, dragging on the image makes a new one, dragging a circle moves that
 * end and dragging a line moves all of it.
 */
class DnaRoiTool implements ViewerOverlay, ViewerMouseTool {

	/** Of the circles in thin lines, in pixels on screen. */
	private static final double RADIUS = 4;

	private enum Drag {
			NEW, FIRST, SECOND, ALL
	}

	private final BooleanSupplier ready;
	private final Supplier<List<DnaRoi>> rois;
	private final Predicate<DnaRoi> selected;
	private final Consumer<DnaRoi> select;
	private final Consumer<DnaRoi> add;
	private final Runnable remove;
	private final Runnable changed;
	private Function<DnaRoi, Color> color = roi -> Color.WHITE;
	private DoubleSupplier thickness = () -> 1;

	// What is dragged. A new DNA is not in the list until the mouse is released.
	private Drag drag;
	private DnaRoi dragged;
	private double pressX, pressY, lastX, lastY;
	private double tolerance;
	// False until the mouse moved further than in a click.
	private boolean moving;

	/**
	 * @param ready whether there is an image to draw on.
	 * @param rois the DNAs of the record shown.
	 * @param selected whether a DNA is selected.
	 * @param select selects only this DNA, or none if it is null.
	 * @param add adds a new DNA to the list.
	 * @param remove removes the selected DNAs.
	 * @param changed draws the overlay again.
	 */
	DnaRoiTool(final BooleanSupplier ready, final Supplier<List<DnaRoi>> rois,
		final Predicate<DnaRoi> selected, final Consumer<DnaRoi> select,
		final Consumer<DnaRoi> add, final Runnable remove, final Runnable changed)
	{
		this.ready = ready;
		this.rois = rois;
		this.selected = selected;
		this.select = select;
		this.add = add;
		this.remove = remove;
		this.changed = changed;
	}

	/**
	 * Sets how the DNAs are drawn.
	 *
	 * @param color the color of a DNA.
	 * @param thickness of the lines, in pixels on screen.
	 */
	void setStyle(final Function<DnaRoi, Color> color,
		final DoubleSupplier thickness)
	{
		this.color = color;
		this.thickness = thickness;
	}

	@Override
	public boolean keyPressed(final KeyCode key) {
		if (key != KeyCode.DELETE && key != KeyCode.BACK_SPACE) return false;
		remove.run();
		return true;
	}

	/** True if this DNA is being drawn. */
	boolean isNew(final DnaRoi roi) {
		return drag == Drag.NEW && dragged == roi;
	}

	/** Forgets what is being dragged. A new DNA is dropped. */
	void cancel() {
		drag = null;
		dragged = null;
	}

	@Override
	public boolean pressed(final double x, final double y,
		final double tolerance)
	{
		if (!ready.getAsBoolean()) return false;
		pressX = lastX = x;
		pressY = lastY = y;
		this.tolerance = tolerance;
		moving = false;
		if (findEnd(x, y, tolerance)) {
			select.accept(dragged);
			return true;
		}
		// Closer than for the ends, since DNAs can be next to each other.
		dragged = findLine(x, y, tolerance / 2);
		drag = Drag.ALL;
		if (dragged == null) {
			drag = Drag.NEW;
			dragged = new DnaRoi(new DNASegment(x, y, x, y), DnaRoi.Origin.DRAWN);
			select.accept(null);
		}
		else select.accept(dragged);
		return true;
	}

	@Override
	public void dragged(final double x, final double y) {
		if (drag == null) return;
		// A click on a DNA must not move it.
		if (!moving && Math.hypot(x - pressX, y - pressY) < tolerance / 2) return;
		moving = true;
		final DNASegment dna = dragged.getSegment();
		final double dx = x - lastX, dy = y - lastY;
		if (drag == Drag.FIRST || drag == Drag.ALL) {
			dna.setX1(dna.getX1() + dx);
			dna.setY1(dna.getY1() + dy);
		}
		if (drag != Drag.FIRST) {
			dna.setX2(dna.getX2() + dx);
			dna.setY2(dna.getY2() + dy);
		}
		lastX = x;
		lastY = y;
		if (drag != Drag.NEW) dragged.setEdited();
		changed.run();
	}

	@Override
	public void released(final double x, final double y) {
		if (drag == null) return;
		dragged(x, y);
		final DnaRoi roi = dragged;
		final DNASegment dna = roi.getSegment();
		// Otherwise it was only a click on the image.
		final boolean added = drag == Drag.NEW && Math.hypot(dna.getX2() - dna
			.getX1(), dna.getY2() - dna.getY1()) > tolerance;
		cancel();
		if (added) add.accept(roi);
		changed.run();
	}

	@Override
	public Cursor getCursor(final double x, final double y,
		final double tolerance)
	{
		if (!ready.getAsBoolean()) return null;
		for (DnaRoi roi : rois.get())
			if (Math.min(distanceToFirst(roi, x, y), distanceToSecond(roi, x,
				y)) <= tolerance) return Cursor.HAND;
		return findLine(x, y, tolerance / 2) == null ? Cursor.CROSSHAIR : Cursor.MOVE;
	}

	/** Sets what to drag to the nearest end, preferring selected DNAs. */
	private boolean findEnd(final double x, final double y,
		final double tolerance)
	{
		dragged = null;
		double nearest = Double.POSITIVE_INFINITY;
		for (DnaRoi roi : rois.get()) {
			final double first = distanceToFirst(roi, x, y);
			final double second = distanceToSecond(roi, x, y);
			final double distance = Math.min(first, second);
			if (distance > tolerance) continue;
			final double rank = selected.test(roi) ? distance - tolerance * 2
				: distance;
			if (rank >= nearest) continue;
			nearest = rank;
			dragged = roi;
			drag = first < second ? Drag.FIRST : Drag.SECOND;
		}
		return dragged != null;
	}

	/** The DNA nearest to a position, or null if none is near. */
	DnaRoi findLine(final double x, final double y, final double tolerance) {
		DnaRoi found = null;
		double nearest = tolerance;
		for (DnaRoi roi : rois.get()) {
			final DNASegment dna = roi.getSegment();
			final double distance = Line2D.ptSegDist(dna.getX1(), dna.getY1(), dna
				.getX2(), dna.getY2(), x, y);
			if (distance > nearest) continue;
			nearest = distance;
			found = roi;
		}
		return found;
	}

	private static double distanceToFirst(final DnaRoi roi, final double x,
		final double y)
	{
		return Math.hypot(roi.getSegment().getX1() - x, roi.getSegment().getY1() -
			y);
	}

	private static double distanceToSecond(final DnaRoi roi, final double x,
		final double y)
	{
		return Math.hypot(roi.getSegment().getX2() - x, roi.getSegment().getY2() -
			y);
	}

	@Override
	public void draw(final GraphicsContext gc, final ViewPosition view) {
		for (DnaRoi roi : rois.get())
			if (!selected.test(roi)) draw(gc, view, roi);
		// On top of the others.
		for (DnaRoi roi : rois.get())
			if (selected.test(roi)) draw(gc, view, roi);
		if (drag == Drag.NEW) draw(gc, view, dragged);
	}

	private void draw(final GraphicsContext gc, final ViewPosition view,
		final DnaRoi roi)
	{
		final DNASegment dna = roi.getSegment();
		final double x1 = view.x(dna.getX1(), dna.getY1());
		final double y1 = view.y(dna.getX1(), dna.getY1());
		final double x2 = view.x(dna.getX2(), dna.getY2());
		final double y2 = view.y(dna.getX2(), dna.getY2());
		final double width = thickness.getAsDouble();
		// Thick lines must not fill the circles.
		final double radius = RADIUS + width / 2;
		gc.setStroke(color.apply(roi));
		gc.setLineWidth(width);
		// Only between the circles, so that the ends of the DNA can be seen.
		final double length = Math.hypot(x2 - x1, y2 - y1);
		if (length > 2 * radius) {
			final double dx = (x2 - x1) / length * radius;
			final double dy = (y2 - y1) / length * radius;
			gc.strokeLine(x1 + dx, y1 + dy, x2 - dx, y2 - dy);
		}
		gc.strokeOval(x1 - radius, y1 - radius, 2 * radius, 2 * radius);
		gc.strokeOval(x2 - radius, y2 - radius, 2 * radius, 2 * radius);
	}
}
