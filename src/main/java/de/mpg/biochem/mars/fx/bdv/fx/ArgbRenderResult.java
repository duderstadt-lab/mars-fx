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
import net.imglib2.RandomAccessibleInterval;
import net.imglib2.img.array.ArrayImgs;
import net.imglib2.img.basictypeaccess.array.IntArray;
import net.imglib2.realtransform.AffineTransform3D;
import net.imglib2.type.numeric.ARGBType;

import bdv.viewer.render.RenderResult;

/**
 * A {@link RenderResult} backed by a plain {@code int[]} of ARGB pixels, the
 * toolkit-independent counterpart of BDV's {@code BufferedImageRenderResult}.
 * The renderer writes into {@link #getTargetImage()}; the JavaFX viewer copies
 * the pixels into the image on screen.
 * <p>
 * {@link #patch} and {@link #copyTo} synchronize on this result so the
 * renderer never patches a result while the viewer copies it.
 */
public class ArgbRenderResult implements RenderResult {

	private final AffineTransform3D viewerTransform = new AffineTransform3D();

	private int width;
	private int height;
	private int[] data = new int[0];
	private RandomAccessibleInterval<ARGBType> targetImage;
	private double scaleFactor;

	@Override
	public synchronized void init(final int width, final int height) {
		if (this.width == width && this.height == height && targetImage != null)
			return;

		this.width = width;
		this.height = height;
		if (data.length < width * height) data = new int[width * height];
		targetImage = ArrayImgs.argbs(new IntArray(data), width, height);
	}

	@Override
	public RandomAccessibleInterval<ARGBType> getTargetImage() {
		return targetImage;
	}

	@Override
	public AffineTransform3D getViewerTransform() {
		return viewerTransform;
	}

	@Override
	public double getScaleFactor() {
		return scaleFactor;
	}

	@Override
	public void setScaleFactor(final double scaleFactor) {
		this.scaleFactor = scaleFactor;
	}

	@Override
	public void setUpdated() {
		// The viewer copies the current result after every paint, so there is
		// nothing to flag here.
	}

	public int getWidth() {
		return width;
	}

	public int getHeight() {
		return height;
	}

	/**
	 * Copies {@code patch} into the {@code interval} of this result. Same
	 * mapping as {@code BufferedImageRenderResult.patch}: a patch pixel (x, y)
	 * lands at (s * x + ox, s * y + oy) with s the ratio of the scale factors,
	 * using nearest-neighbour sampling.
	 */
	@Override
	public void patch(final RenderResult patch, final Interval interval,
		final double ox, final double oy)
	{
		final ArgbRenderResult src = (ArgbRenderResult) patch;
		synchronized (this) {
			synchronized (src) {
				final double s = scaleFactor / src.getScaleFactor();
				final int x0 = (int) Math.max(0, interval.min(0));
				final int y0 = (int) Math.max(0, interval.min(1));
				final int x1 = (int) Math.min(width - 1, interval.max(0));
				final int y1 = (int) Math.min(height - 1, interval.max(1));

				for (int y = y0; y <= y1; ++y) {
					final int sy = (int) Math.floor((y + 0.5 - oy) / s);
					if (sy < 0 || sy >= src.height) continue;
					final int srcRow = sy * src.width;
					final int row = y * width;
					for (int x = x0; x <= x1; ++x) {
						final int sx = (int) Math.floor((x + 0.5 - ox) / s);
						if (sx < 0 || sx >= src.width) continue;
						data[row + x] = src.data[srcRow + sx];
					}
				}
			}
		}
	}

	/**
	 * Copies the pixels into {@code target} (at least width * height long) as
	 * premultiplied ARGB, the format JavaFX images use. BDV's renderer writes
	 * non-premultiplied ARGB, which AWT draws over the viewer's black
	 * background; premultiplying gives the same result in JavaFX.
	 */
	public synchronized void copyTo(final int[] target) {
		final int n = width * height;
		for (int i = 0; i < n; ++i) {
			final int v = data[i];
			final int a = v >>> 24;
			if (a == 0xff) target[i] = v;
			else if (a == 0) target[i] = 0;
			else {
				final int r = ((v >> 16) & 0xff) * a / 0xff;
				final int g = ((v >> 8) & 0xff) * a / 0xff;
				final int b = (v & 0xff) * a / 0xff;
				target[i] = (a << 24) | (r << 16) | (g << 8) | b;
			}
		}
	}
}
