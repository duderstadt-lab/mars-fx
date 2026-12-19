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
package de.mpg.biochem.mars.fx.bdv.fx;

import net.imglib2.Interval;
import net.imglib2.util.Intervals;

import javafx.scene.canvas.GraphicsContext;
import javafx.scene.paint.Color;

/**
 * A rectangle the user can move by dragging inside it and resize by dragging
 * its corners.
 */
class RegionBox implements ViewerOverlay, ViewerMouseTool {

	private static final double HANDLE = 4;

	private final Interval range;
	private final Runnable changed;
	private double x0, y0, x1, y1;

	// What is dragged: the box, or the corner at the cursor.
	private boolean moving;
	private boolean dragX0, dragY0;
	private double lastX, lastY;

	RegionBox(final Interval initial, final Interval range,
		final Runnable changed)
	{
		this.range = range;
		this.changed = changed;
		x0 = clampX(initial.realMin(0));
		y0 = clampY(initial.realMin(1));
		x1 = clampX(initial.realMax(0));
		y1 = clampY(initial.realMax(1));
		// The view showed nothing of the image: start with all of it.
		if (x1 - x0 < 1 || y1 - y0 < 1) {
			x0 = range.realMin(0);
			y0 = range.realMin(1);
			x1 = range.realMax(0);
			y1 = range.realMax(1);
		}
	}

	/** The region as a 3D interval with a single plane. */
	Interval getInterval() {
		return Intervals.createMinMax(Math.round(Math.min(x0, x1)), Math.round(Math
			.min(y0, y1)), 0, Math.round(Math.max(x0, x1)), Math.round(Math.max(y0,
				y1)), 0);
	}

	@Override
	public boolean pressed(final double x, final double y,
		final double tolerance)
	{
		final boolean nearX0 = Math.abs(x - x0) <= tolerance;
		final boolean nearX1 = Math.abs(x - x1) <= tolerance;
		final boolean nearY0 = Math.abs(y - y0) <= tolerance;
		final boolean nearY1 = Math.abs(y - y1) <= tolerance;
		lastX = x;
		lastY = y;
		if ((nearX0 || nearX1) && (nearY0 || nearY1)) {
			moving = false;
			dragX0 = nearX0 && !nearX1;
			dragY0 = nearY0 && !nearY1;
			return true;
		}
		moving = x > Math.min(x0, x1) && x < Math.max(x0, x1) && y > Math.min(y0,
			y1) && y < Math.max(y0, y1);
		return moving;
	}

	@Override
	public void dragged(final double x, final double y) {
		if (moving) {
			final double dx = clampMove(x - lastX, x0, x1, 0);
			final double dy = clampMove(y - lastY, y0, y1, 1);
			x0 += dx;
			x1 += dx;
			y0 += dy;
			y1 += dy;
			lastX += dx;
			lastY += dy;
		}
		else {
			if (dragX0) x0 = clampX(x);
			else x1 = clampX(x);
			if (dragY0) y0 = clampY(y);
			else y1 = clampY(y);
		}
		changed.run();
	}

	private double clampMove(final double d, final double a, final double b,
		final int dim)
	{
		return Math.max(range.realMin(dim) - Math.min(a, b), Math.min(range
			.realMax(dim) - Math.max(a, b), d));
	}

	private double clampX(final double x) {
		return Math.max(range.realMin(0), Math.min(range.realMax(0), x));
	}

	private double clampY(final double y) {
		return Math.max(range.realMin(1), Math.min(range.realMax(1), y));
	}

	@Override
	public void draw(final GraphicsContext gc, final ViewPosition view) {
		final double[] xs = { view.x(x0, y0), view.x(x1, y0), view.x(x1, y1), view
			.x(x0, y1) };
		final double[] ys = { view.y(x0, y0), view.y(x1, y0), view.y(x1, y1), view
			.y(x0, y1) };
		gc.setFill(Color.rgb(153, 68, 153, 0.3));
		gc.fillPolygon(xs, ys, 4);
		gc.setStroke(Color.WHITE);
		gc.setLineWidth(1.5);
		gc.strokePolygon(xs, ys, 4);
		gc.setFill(Color.WHITE);
		for (int i = 0; i < 4; i++)
			gc.fillRect(xs[i] - HANDLE, ys[i] - HANDLE, 2 * HANDLE, 2 * HANDLE);
	}
}
