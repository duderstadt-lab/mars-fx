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

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.DoubleConsumer;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import net.imglib2.Interval;
import net.imglib2.RandomAccess;
import net.imglib2.RealRandomAccessible;
import net.imglib2.realtransform.AffineTransform3D;
import net.imglib2.realtransform.RealViews;
import net.imglib2.type.numeric.RealType;
import net.imglib2.type.numeric.integer.UnsignedByteType;
import net.imglib2.type.numeric.integer.UnsignedShortType;
import net.imglib2.util.Intervals;
import net.imglib2.view.Views;

import bdv.viewer.Interpolation;
import bdv.viewer.Source;
import ij.CompositeImage;
import ij.ImagePlus;
import ij.ImageStack;
import ij.plugin.ContrastEnhancer;
import ij.process.ByteProcessor;
import ij.process.FloatProcessor;
import ij.process.ImageProcessor;
import ij.process.LUT;
import ij.process.ShortProcessor;
import de.mpg.biochem.mars.fx.bdv.BlockLoader;
import de.mpg.biochem.mars.fx.bdv.commands.BdvSourceIntervals;

/**
 * Copies a region of sources to an ImageJ image, one channel for each source.
 * As the export of the BigDataViewer window does, it has the pixel size of the
 * viewer's coordinates, with the transforms and drift correction of the sources
 * applied.
 */
final class ImageExport {

	/** A source and how its channel is displayed. */
	static final class Channel {

		final Source<?> source;
		final LUT lut;
		final double min;
		final double max;

		/** Use NaN as {@code min} for a range from the exported pixels. */
		Channel(final Source<?> source, final LUT lut, final double min,
			final double max)
		{
			this.source = source;
			this.lut = lut;
			this.min = min;
			this.max = max;
		}
	}

	private ImageExport() {}

	/** Bytes per pixel that hold the values of all sources. */
	static int getBytesPerPixel(final List<? extends Source<?>> sources) {
		int bytes = 1;
		for (Source<?> source : sources) {
			final Object type = source.getType();
			bytes = Math.max(bytes, type instanceof UnsignedByteType ? 1
				: type instanceof UnsignedShortType ? 2 : 4);
		}
		return bytes;
	}

	/**
	 * @param channels the sources, which must load their pixels when read.
	 * @param region the region in global coordinates, with its last pixels.
	 * @param firstT first timepoint.
	 * @param lastT last timepoint.
	 * @param progress called with the part that is finished, from any thread.
	 */
	static ImagePlus create(final String title, final List<Channel> channels,
		final Interval region, final int firstT, final int lastT,
		final DoubleConsumer progress)
	{
		final int numC = channels.size();
		final int numT = lastT - firstT + 1;
		final int width = (int) region.dimension(0);
		final int height = (int) region.dimension(1);
		final int bytes = getBytesPerPixel(channels.stream().map(
			channel -> channel.source).collect(Collectors
				.toList()));

		final ImageProcessor[] planes = new ImageProcessor[numC * numT];
		final AtomicInteger finished = new AtomicInteger();
		IntStream.range(0, planes.length).parallel().forEach(i -> {
			planes[i] = read(channels.get(i % numC).source, firstT + i / numC,
				region, width, height, bytes);
			progress.accept((double) finished.incrementAndGet() / planes.length);
		});

		final ImageStack stack = new ImageStack(width, height);
		for (int i = 0; i < planes.length; i++)
			stack.addSlice(channels.get(i % numC).source.getName() + " T=" + (firstT +
				i / numC), planes[i]);
		final ImagePlus imp = new ImagePlus(title, stack);
		imp.setDimensions(numC, 1, numT);
		imp.setOpenAsHyperStack(true);
		return numC > 1 ? composite(imp, channels) : single(imp, channels.get(0));
	}

	private static ImagePlus single(final ImagePlus imp, final Channel channel) {
		imp.setLut(channel.lut);
		if (Double.isNaN(channel.min)) new ContrastEnhancer().stretchHistogram(imp,
			0.35);
		else imp.setDisplayRange(channel.min, channel.max);
		return imp;
	}

	private static ImagePlus composite(final ImagePlus imp,
		final List<Channel> channels)
	{
		final CompositeImage composite = new CompositeImage(imp,
			CompositeImage.COMPOSITE);
		for (int c = 0; c < channels.size(); c++) {
			final Channel channel = channels.get(c);
			final LUT lut = (LUT) channel.lut.clone();
			if (Double.isNaN(channel.min)) {
				final ImagePlus plane = new ImagePlus("", imp.getStack().getProcessor(c +
					1).duplicate());
				new ContrastEnhancer().stretchHistogram(plane, 0.35);
				lut.min = plane.getDisplayRangeMin();
				lut.max = plane.getDisplayRangeMax();
			}
			else {
				lut.min = channel.min;
				lut.max = channel.max;
			}
			composite.setChannelLut(lut, c + 1);
		}
		composite.setC(1);
		return composite;
	}

	@SuppressWarnings("unchecked")
	private static <T extends RealType<T>> ImageProcessor read(
		final Source<?> source, final int t, final Interval region,
		final int width, final int height, final int bytes)
	{
		final Source<T> typed = (Source<T>) source;
		final RealRandomAccessible<T> image = typed.getInterpolatedSource(t, 0,
			Interpolation.NLINEAR);
		final AffineTransform3D transform = new AffineTransform3D();
		typed.getSourceTransform(t, 0, transform);
		// With the neighbors for the interpolation.
		BlockLoader.load(source, t, BdvSourceIntervals.globalToSource(Intervals
			.expand(region, 1), transform, source.getSource(t, 0)));
		final RandomAccess<T> access = Views.raster(RealViews.affine(image,
			transform)).randomAccess();

		final ImageProcessor plane = bytes == 1 ? new ByteProcessor(width, height)
			: bytes == 2 ? new ShortProcessor(width, height) : new FloatProcessor(
				width, height);
		for (int y = 0, i = 0; y < height; y++) {
			access.setPosition(new long[] { region.min(0), region.min(1) + y, 0 });
			for (int x = 0; x < width; x++, i++) {
				plane.setf(i, access.get().getRealFloat());
				access.fwd(0);
			}
		}
		return plane;
	}
}
