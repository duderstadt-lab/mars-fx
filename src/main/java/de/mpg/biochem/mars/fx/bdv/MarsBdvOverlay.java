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
package de.mpg.biochem.mars.fx.bdv;

import java.awt.Color;
import java.awt.Graphics2D;

import net.imglib2.realtransform.AffineTransform2D;
import net.imglib2.realtransform.AffineTransform3D;
import net.imglib2.type.numeric.ARGBType;

import bdv.util.BdvOverlay;

/**
 * An overlay that can be shown in any {@link MarsBdvView}. In a BigDataViewer
 * window it is a normal {@link BdvOverlay}. Other viewers call
 * {@link #draw(Graphics2D, AffineTransform3D, int)} with the transform and
 * timepoint, which a {@link BdvOverlay} otherwise gets from the window.
 */
public abstract class MarsBdvOverlay extends BdvOverlay {

	private static final Color DEFAULT_COLOR = new Color(255, 204, 0);

	private AffineTransform3D viewerTransform;
	private int timePointIndex;

	/**
	 * Draws the overlay outside of a BigDataViewer window.
	 *
	 * @param g where to draw.
	 * @param transform from global coordinates to the coordinates of {@code g}.
	 * @param t the timepoint shown.
	 */
	public synchronized void draw(final Graphics2D g,
		final AffineTransform3D transform, final int t)
	{
		viewerTransform = transform;
		timePointIndex = t;
		try {
			draw(g);
		}
		finally {
			viewerTransform = null;
		}
	}

	protected int getTimePointIndex() {
		return viewerTransform == null ? info.getTimePointIndex() : timePointIndex;
	}

	@Override
	protected void getCurrentTransform2D(final AffineTransform2D transform) {
		if (viewerTransform == null) super.getCurrentTransform2D(transform);
		else {
			final AffineTransform3D t = viewerTransform;
			transform.set(t.get(0, 0), t.get(0, 1), t.get(0, 3), t.get(1, 0), t.get(
				1, 1), t.get(1, 3));
		}
	}

	/** The colour set in the BigDataViewer window, or a default. */
	protected Color getColor() {
		if (viewerTransform != null) return DEFAULT_COLOR;
		int alpha = (int) info.getDisplayRangeMax();
		if (alpha > 255 || alpha < 0) alpha = 255;
		final int argb = info.getColor().get();
		return new Color(ARGBType.red(argb), ARGBType.green(argb), ARGBType.blue(
			argb), alpha);
	}
}
