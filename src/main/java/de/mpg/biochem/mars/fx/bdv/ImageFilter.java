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

import java.util.Arrays;

import net.imglib2.Cursor;
import net.imglib2.RandomAccess;
import net.imglib2.RandomAccessible;
import net.imglib2.RandomAccessibleInterval;
import net.imglib2.algorithm.gauss3.Gauss3;
import net.imglib2.parallel.Parallelization;
import net.imglib2.type.numeric.RealType;
import net.imglib2.view.Views;

/**
 * A filter for the images shown in the JavaFX viewer. The filters and the way
 * sizes and image borders are treated are those of the kymograph and montage
 * builders of mars-kymograph, so the result is the same. Immutable.
 */
public final class ImageFilter {

	/** The filters, in the order of the kymograph settings. */
	public enum Type {
			NONE("None"), MEDIAN("Median"), GAUSSIAN("Gaussian"), TOPHAT("Top-hat");

		private final String label;

		Type(final String label) {
			this.label = label;
		}

		@Override
		public String toString() {
			return label;
		}
	}

	public static final double DEFAULT_SIZE = 2;
	/** Larger filters are too slow for a live image. */
	public static final double MAX_SIZE = 100;
	public static final ImageFilter NONE = new ImageFilter(Type.NONE,
		DEFAULT_SIZE);

	public final Type type;
	/** Sigma of the Gaussian filter, otherwise the radius of a square. */
	public final double size;

	public ImageFilter(final Type type, final double size) {
		this.type = type;
		this.size = size > 0 ? Math.min(size, MAX_SIZE) : DEFAULT_SIZE;
	}

	/** Whether the filter changes an image. */
	public boolean isActive() {
		return type == Type.GAUSSIAN || type != Type.NONE && (int) size > 0;
	}

	/** The same filter for an image scaled down by a factor. */
	public ImageFilter scaled(final double factor) {
		return new ImageFilter(type, size / factor);
	}

	@Override
	public boolean equals(final Object o) {
		return o instanceof ImageFilter && ((ImageFilter) o).type == type &&
			((ImageFilter) o).size == size;
	}

	@Override
	public int hashCode() {
		return type.hashCode() * 31 + Double.hashCode(size);
	}

	/**
	 * Filters a part of a plane. Pixels around it are read too, so the result
	 * does not depend on how a plane is divided.
	 *
	 * @param plane the whole plane, with two dimensions.
	 * @param output the part to calculate, at its position in the plane.
	 */
	public <T extends RealType<T>> void apply(
		final RandomAccessibleInterval<T> plane,
		final RandomAccessibleInterval<T> output)
	{
		final RandomAccessible<T> input = Views.extendMirrorSingle(plane);
		if (!isActive()) {
			final double[] pixels = read(input, output, 0);
			write(pixels, output);
		}
		else if (type == Type.GAUSSIAN) Parallelization.runSingleThreaded(
			() -> Gauss3.gauss(size, input, output));
		else {
			final int radius = (int) size;
			final int width = (int) output.dimension(0);
			final int height = (int) output.dimension(1);
			if (type == Type.MEDIAN) write(median(read(input, output, radius),
				width, height, radius), output);
			else {
				// Opening: the maximum of the minimum.
				final double[] opening = extremum(extremum(read(input, output, 2 *
					radius), width + 2 * radius, height + 2 * radius, radius, false),
					width, height, radius, true);
				final double[] pixels = read(input, output, 0);
				for (int i = 0; i < pixels.length; i++)
					pixels[i] = Math.max(0, pixels[i] - opening[i]);
				write(pixels, output);
			}
		}
	}

	private static <T extends RealType<T>> double[] read(
		final RandomAccessible<T> input, final RandomAccessibleInterval<T> area,
		final int border)
	{
		final int width = (int) area.dimension(0) + 2 * border;
		final int height = (int) area.dimension(1) + 2 * border;
		final double[] pixels = new double[width * height];
		final RandomAccess<T> access = input.randomAccess();
		for (int y = 0, i = 0; y < height; y++) {
			access.setPosition(area.min(0) - border, 0);
			access.setPosition(area.min(1) - border + y, 1);
			for (int x = 0; x < width; x++, i++) {
				pixels[i] = access.get().getRealDouble();
				access.fwd(0);
			}
		}
		return pixels;
	}

	private static <T extends RealType<T>> void write(final double[] pixels,
		final RandomAccessibleInterval<T> output)
	{
		final int width = (int) output.dimension(0);
		final Cursor<T> cursor = Views.iterable(output).localizingCursor();
		while (cursor.hasNext()) {
			cursor.fwd();
			cursor.get().setReal(pixels[(int) (cursor.getLongPosition(1) - output.min(
				1)) * width + (int) (cursor.getLongPosition(0) - output.min(0))]);
		}
	}

	/**
	 * Median in a square that slides along each row. Counts the ranks of the
	 * pixels inside, in single ranks and in blocks of them, so the time per pixel
	 * only grows with the radius and not with its square.
	 *
	 * @param input pixels with a border of {@code radius} around them.
	 * @param width width of the result.
	 * @param height height of the result.
	 */
	private static double[] median(final double[] input, final int width,
		final int height, final int radius)
	{
		final int inputWidth = width + 2 * radius;
		final int size = 2 * radius + 1;

		final double[] values = input.clone();
		Arrays.sort(values);
		int n = 0;
		for (double value : values)
			if (n == 0 || Double.compare(value, values[n - 1]) != 0) values[n++] =
				value;
		final int[] ranks = new int[input.length];
		for (int i = 0; i < ranks.length; i++)
			ranks[i] = Arrays.binarySearch(values, 0, n, input[i]);

		final int shift = (33 - Integer.numberOfLeadingZeros(n)) / 2;
		final int[] counts = new int[n];
		final int[] blocks = new int[(n >> shift) + 1];
		final int middle = size * size / 2;

		final double[] output = new double[width * height];
		for (int y = 0, i = 0; y < height; y++) {
			Arrays.fill(counts, 0);
			Arrays.fill(blocks, 0);
			for (int x = 0; x < width + size - 1; x++) {
				for (int row = y; row < y + size; row++) {
					final int added = ranks[row * inputWidth + x];
					counts[added]++;
					blocks[added >> shift]++;
					if (x >= size) {
						final int removed = ranks[row * inputWidth + x - size];
						counts[removed]--;
						blocks[removed >> shift]--;
					}
				}
				if (x < size - 1) continue;

				int below = 0;
				int block = 0;
				while (below + blocks[block] <= middle)
					below += blocks[block++];
				int rank = block << shift;
				while (below + counts[rank] <= middle)
					below += counts[rank++];
				output[i++] = values[rank];
			}
		}
		return output;
	}

	/**
	 * Smallest or largest value in a square around each pixel.
	 *
	 * @param input pixels with a border of {@code radius} around them.
	 * @param width width of the result.
	 * @param height height of the result.
	 */
	private static double[] extremum(final double[] input, final int width,
		final int height, final int radius, final boolean max)
	{
		// Along the rows, then along the columns.
		final int inputHeight = height + 2 * radius;
		final double[] rows = new double[width * inputHeight];
		for (int y = 0; y < inputHeight; y++)
			extremum(input, y * (width + 2 * radius), 1, rows, y * width, 1, width,
				radius, max);
		final double[] output = new double[width * height];
		for (int x = 0; x < width; x++)
			extremum(rows, x, width, output, x, width, height, radius, max);
		return output;
	}

	// The algorithm of van Herk: any window is the end of one block and the
	// start of the next, so three comparisons per pixel are enough.
	private static void extremum(final double[] in, final int inOffset,
		final int inStep, final double[] out, final int outOffset,
		final int outStep, final int n, final int radius, final boolean max)
	{
		final int size = 2 * radius + 1;
		final int length = n + size - 1;
		final double[] fromStart = new double[length];
		final double[] toEnd = new double[length];
		for (int i = 0; i < length; i++) {
			final double value = in[inOffset + i * inStep];
			fromStart[i] = i % size == 0 ? value : pick(fromStart[i - 1], value, max);
		}
		for (int i = length - 1; i >= 0; i--) {
			final double value = in[inOffset + i * inStep];
			toEnd[i] = i == length - 1 || i % size == size - 1 ? value : pick(toEnd[i +
				1], value, max);
		}
		for (int i = 0; i < n; i++)
			out[outOffset + i * outStep] = pick(toEnd[i], fromStart[i + size - 1],
				max);
	}

	private static double pick(final double a, final double b,
		final boolean max)
	{
		return max ? Math.max(a, b) : Math.min(a, b);
	}
}
