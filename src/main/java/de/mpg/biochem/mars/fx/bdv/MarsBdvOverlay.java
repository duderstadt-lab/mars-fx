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

/** An overlay that a command shows in a {@link MarsBdvView}. */
public abstract class MarsBdvOverlay {

	private static final Color DEFAULT_COLOR = new Color(255, 204, 0);

	private AffineTransform3D viewerTransform;
	private int timePointIndex;

	/**
	 * Draws the overlay.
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
		draw(g);
	}

	/** Draws with the transform and timepoint of this overlay. */
	protected abstract void draw(Graphics2D g);

	protected int getTimePointIndex() {
		return timePointIndex;
	}

	/** Sets {@code transform} to that from global to viewer coordinates. */
	protected void getCurrentTransform2D(final AffineTransform2D transform) {
		final AffineTransform3D t = viewerTransform;
		transform.set(t.get(0, 0), t.get(0, 1), t.get(0, 3), t.get(1, 0), t.get(1,
			1), t.get(1, 3));
	}

	protected Color getColor() {
		return DEFAULT_COLOR;
	}
}
