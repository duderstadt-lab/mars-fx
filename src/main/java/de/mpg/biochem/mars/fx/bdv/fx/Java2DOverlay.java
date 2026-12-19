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

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferInt;
import java.util.Arrays;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import net.imglib2.realtransform.AffineTransform3D;

import de.mpg.biochem.mars.fx.bdv.MarsBdvOverlay;
import javafx.application.Platform;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.image.PixelFormat;
import javafx.scene.image.WritableImage;

/**
 * Shows a {@link MarsBdvOverlay}, which draws with Java2D, in a
 * {@link MarsViewerFX}. The overlays of some commands search the image for
 * peaks while they draw, so they are drawn into an image on a background
 * thread. Until a new image is ready the last one is shown, moved to the
 * current position.
 */
class Java2DOverlay implements ViewerOverlay {

	private static final class Drawing {

		ViewPosition view;
		int version;
		WritableImage image;
	}

	private final MarsBdvOverlay overlay;
	private final Runnable repaint;
	private final double pixelScale;
	private final ExecutorService executor = Executors.newSingleThreadExecutor(
		r -> {
			final Thread thread = new Thread(r, "Mars overlay");
			thread.setDaemon(true);
			return thread;
		});

	// Only used on the JavaFX thread.
	private Drawing shown;
	private Drawing requested;
	private boolean drawing = false;
	private int version = 0;

	/**
	 * @param overlay the overlay to show.
	 * @param pixelScale screen pixels per canvas pixel.
	 * @param repaint called on the JavaFX thread when a new image is ready.
	 */
	Java2DOverlay(final MarsBdvOverlay overlay, final double pixelScale,
		final Runnable repaint)
	{
		this.overlay = overlay;
		this.pixelScale = pixelScale;
		this.repaint = repaint;
	}

	/** Draws the overlay again even if the view has not changed. */
	void invalidate() {
		version++;
	}

	void dispose() {
		executor.shutdownNow();
	}

	@Override
	public void draw(final GraphicsContext gc, final ViewPosition view) {
		if (!isCurrent(requested, view)) {
			requested = new Drawing();
			requested.view = view;
			requested.version = version;
			drawRequested();
		}
		if (shown == null || shown.view.timepoint != view.timepoint) return;

		final AffineTransform3D move = new AffineTransform3D();
		move.set(view.transform);
		move.concatenate(shown.view.transform.inverse());
		gc.transform(move.get(0, 0), move.get(1, 0), move.get(0, 1), move.get(1,
			1), move.get(0, 3), move.get(1, 3));
		gc.drawImage(shown.image, 0, 0, shown.view.width, shown.view.height);
	}

	private boolean isCurrent(final Drawing d, final ViewPosition view) {
		return d != null && d.version == version && d.view.timepoint == view.timepoint &&
			d.view.width == view.width && d.view.height == view.height && Arrays
				.equals(d.view.transform.getRowPackedCopy(), view.transform
					.getRowPackedCopy());
	}

	/** Draws the latest request, skipping any that were replaced meanwhile. */
	private void drawRequested() {
		if (drawing || executor.isShutdown()) return;
		drawing = true;
		final Drawing d = requested;
		executor.submit(() -> {
			BufferedImage image = null;
			try {
				image = drawImage(d.view);
			}
			// Anything not caught here would vanish in the executor.
			catch (Throwable e) {
				e.printStackTrace();
			}
			final BufferedImage result = image;
			Platform.runLater(() -> {
				drawing = false;
				if (result != null) {
					final int w = result.getWidth();
					final int h = result.getHeight();
					d.image = new WritableImage(w, h);
					d.image.getPixelWriter().setPixels(0, 0, w, h, PixelFormat
						.getIntArgbPreInstance(), ((DataBufferInt) result.getRaster()
							.getDataBuffer()).getData(), 0, w);
					shown = d;
				}
				if (requested != d) drawRequested();
				repaint.run();
			});
		});
	}

	private BufferedImage drawImage(final ViewPosition view) {
		final BufferedImage image = new BufferedImage(Math.max(1, (int) Math.ceil(
			view.width * pixelScale)), Math.max(1, (int) Math.ceil(view.height *
				pixelScale)), BufferedImage.TYPE_INT_ARGB_PRE);
		final Graphics2D g = image.createGraphics();
		try {
			g.setRenderingHint(RenderingHints.KEY_ANTIALIASING,
				RenderingHints.VALUE_ANTIALIAS_ON);
			g.scale(image.getWidth() / view.width, image.getHeight() / view.height);
			overlay.draw(g, view.transform, view.timepoint);
		}
		finally {
			g.dispose();
		}
		return image;
	}
}
