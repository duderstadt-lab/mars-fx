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

import net.imglib2.RandomAccess;
import net.imglib2.RandomAccessible;
import net.imglib2.RealInterval;
import net.imglib2.RealPoint;
import net.imglib2.RealRandomAccess;
import net.imglib2.Volatile;
import net.imglib2.interpolation.InterpolatorFactory;
import net.imglib2.type.numeric.RealType;

/**
 * Bicubic (Catmull-Rom) interpolation in X and Y, using the 4 x 4 nearest
 * pixels of the nearest plane. The result passes through the pixel values and
 * is clamped to the range of the type, since it can overshoot at sharp edges.
 * For volatile types it is only valid once all pixels used are loaded.
 *
 * @param <T> pixel type.
 */
class BicubicInterpolatorFactory<T extends RealType<T>> implements
	InterpolatorFactory<T, RandomAccessible<T>>
{

	@Override
	public RealRandomAccess<T> create(final RandomAccessible<T> source) {
		return new BicubicInterpolator<>(source.randomAccess());
	}

	@Override
	public RealRandomAccess<T> create(final RandomAccessible<T> source,
		final RealInterval interval)
	{
		return create(source);
	}

	private static final class BicubicInterpolator<T extends RealType<T>> extends
		RealPoint implements RealRandomAccess<T>
	{

		private final RandomAccess<T> pixel;
		private final T result;
		private final double minValue;
		private final double maxValue;

		// Pixels read last, reused while the position stays between the same
		// pixels, as for most screen pixels when zoomed in.
		private final double[] values = new double[16];
		private final long[] cell;
		private final long[] lastCell;
		private boolean cached = false;

		private final double[] wx = new double[4];
		private final double[] wy = new double[4];

		BicubicInterpolator(final RandomAccess<T> pixel) {
			super(pixel.numDimensions());
			this.pixel = pixel;
			result = pixel.getType().createVariable();
			minValue = result.getMinValue();
			maxValue = result.getMaxValue();
			cell = new long[n];
			lastCell = new long[n];
		}

		@Override
		public T get() {
			cell[0] = (long) Math.floor(position[0]);
			cell[1] = (long) Math.floor(position[1]);
			for (int d = 2; d < n; d++)
				cell[d] = Math.round(position[d]);

			boolean valid = true;
			if (!cached || !sameCell()) valid = readPixels();

			weights(position[0] - cell[0], wx);
			weights(position[1] - cell[1], wy);
			double sum = 0;
			for (int y = 0, i = 0; y < 4; y++, i += 4)
				sum += wy[y] * (wx[0] * values[i] + wx[1] * values[i + 1] + wx[2] *
					values[i + 2] + wx[3] * values[i + 3]);

			result.setReal(Math.max(minValue, Math.min(maxValue, sum)));
			if (result instanceof Volatile) ((Volatile<?>) result).setValid(valid);
			return result;
		}

		private boolean sameCell() {
			for (int d = 0; d < n; d++)
				if (cell[d] != lastCell[d]) return false;
			return true;
		}

		/** Reads the 4 x 4 pixels. Returns false if some aren't loaded yet. */
		private boolean readPixels() {
			boolean valid = true;
			for (int d = 2; d < n; d++)
				pixel.setPosition(cell[d], d);
			for (int y = 0, i = 0; y < 4; y++) {
				pixel.setPosition(cell[1] - 1 + y, 1);
				pixel.setPosition(cell[0] - 1, 0);
				for (int x = 0; x < 4; x++, i++) {
					final T value = pixel.get();
					if (value instanceof Volatile && !((Volatile<?>) value).isValid())
						valid = false;
					values[i] = value.getRealDouble();
					pixel.fwd(0);
				}
			}
			System.arraycopy(cell, 0, lastCell, 0, n);
			cached = valid;
			return valid;
		}

		/** Catmull-Rom weights of the pixels at -1, 0, 1 and 2. */
		private static void weights(final double t, final double[] w) {
			final double t2 = t * t;
			final double t3 = t2 * t;
			w[0] = -0.5 * t3 + t2 - 0.5 * t;
			w[1] = 1.5 * t3 - 2.5 * t2 + 1;
			w[2] = -1.5 * t3 + 2 * t2 + 0.5 * t;
			w[3] = 0.5 * t3 - 0.5 * t2;
		}

		@Override
		public T getType() {
			return result;
		}

		@Override
		public RealRandomAccess<T> copy() {
			final BicubicInterpolator<T> copy = new BicubicInterpolator<>(pixel
				.copy());
			copy.setPosition(this);
			return copy;
		}
	}
}
