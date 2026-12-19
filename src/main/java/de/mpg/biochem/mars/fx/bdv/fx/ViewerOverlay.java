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

import net.imglib2.realtransform.AffineTransform3D;

import javafx.scene.canvas.GraphicsContext;

/** Something drawn over the image of a {@link MarsViewerFX}. */
@FunctionalInterface
public interface ViewerOverlay {

	/**
	 * Draws the overlay. Called on the JavaFX thread every time the image
	 * changes, so anything slow must be prepared beforehand.
	 */
	void draw(GraphicsContext gc, ViewPosition view);

	/** The part of the image shown on screen. */
	final class ViewPosition {

		/** From global (image) to canvas coordinates. */
		public final AffineTransform3D transform;
		public final int timepoint;
		public final double width, height;

		public ViewPosition(final AffineTransform3D transform,
			final int timepoint, final double width, final double height)
		{
			this.transform = transform;
			this.timepoint = timepoint;
			this.width = width;
			this.height = height;
		}

		/** Canvas X of the global position (x, y). */
		public double x(final double x, final double y) {
			return transform.get(0, 0) * x + transform.get(0, 1) * y + transform
				.get(0, 3);
		}

		/** Canvas Y of the global position (x, y). */
		public double y(final double x, final double y) {
			return transform.get(1, 0) * x + transform.get(1, 1) * y + transform
				.get(1, 3);
		}

		/** Canvas pixels per global unit. */
		public double scale() {
			return Math.hypot(transform.get(0, 0), transform.get(1, 0));
		}
	}
}
