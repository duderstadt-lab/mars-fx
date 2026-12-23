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

import net.imglib2.Interval;
import net.imglib2.RandomAccessibleInterval;
import net.imglib2.histogram.DiscreteFrequencyDistribution;
import net.imglib2.histogram.Histogram1d;
import net.imglib2.histogram.Real1dBinMapper;
import net.imglib2.realtransform.AffineTransform3D;
import net.imglib2.type.numeric.integer.UnsignedByteType;
import net.imglib2.type.numeric.integer.UnsignedShortType;
import net.imglib2.type.volatiles.VolatileUnsignedShortType;
import net.imglib2.util.LinAlgHelpers;
import net.imglib2.view.Views;

import bdv.util.Affine3DHelpers;
import bdv.util.Bounds;
import bdv.viewer.Source;
import bdv.viewer.SourceAndConverter;
import bdv.viewer.ViewerState;

/**
 * The view and display range a viewer starts with.
 */
public final class ViewerSetup {

	private ViewerSetup() {}

	/**
	 * Get a "good" initial viewer transform. The viewer transform is chosen such
	 * that for the first source,
	 * <ul>
	 * <li>the XY plane is aligned with the screen plane, at z = 0
	 * <li>centered and scaled such that the full <em>dim_x</em> by <em>dim_y</em>
	 * is visible.
	 * </ul>
	 *
	 * @param viewerWidth width of the viewer display
	 * @param viewerHeight height of the viewer display
	 * @param zoomedIn True if zoomed in.
	 * @param state the {@link ViewerState} containing at least one source.
	 * @return proposed initial viewer transform.
	 */
	public static AffineTransform3D initTransform(final int viewerWidth,
		final int viewerHeight, final boolean zoomedIn, final ViewerState state)
	{
		final AffineTransform3D viewerTransform = new AffineTransform3D();
		final double cX = viewerWidth / 2.0;
		final double cY = viewerHeight / 2.0;

		final SourceAndConverter<?> current = state.getCurrentSource();
		if (current == null) return viewerTransform;
		final Source<?> source = current.getSpimSource();
		final int timepoint = state.getCurrentTimepoint();
		if (!source.isPresent(timepoint)) return viewerTransform;

		final AffineTransform3D sourceTransform = new AffineTransform3D();
		source.getSourceTransform(timepoint, 0, sourceTransform);

		final Interval sourceInterval = source.getSource(timepoint, 0);
		final double sX0 = sourceInterval.min(0);
		final double sX1 = sourceInterval.max(0);
		final double sY0 = sourceInterval.min(1);
		final double sY1 = sourceInterval.max(1);
		// final double sZ0 = sourceInterval.min( 2 );
		// final double sZ1 = sourceInterval.max( 2 );
		final double sX = (sX0 + sX1 + 1) / 2;
		final double sY = (sY0 + sY1 + 1) / 2;
		final double sZ = 0;// ( sZ0 + sZ1 + 1 ) / 2;

		final double[][] m = new double[3][4];

		// rotation
		final double[] qSource = new double[4];
		final double[] qViewer = new double[4];
		Affine3DHelpers.extractApproximateRotationAffine(sourceTransform, qSource,
			2);
		LinAlgHelpers.quaternionInvert(qSource, qViewer);
		LinAlgHelpers.quaternionToR(qViewer, m);

		// translation
		final double[] centerSource = new double[] { sX, sY, sZ };
		final double[] centerGlobal = new double[3];
		final double[] translation = new double[3];
		sourceTransform.apply(centerSource, centerGlobal);
		LinAlgHelpers.quaternionApply(qViewer, centerGlobal, translation);
		LinAlgHelpers.scale(translation, -1, translation);
		LinAlgHelpers.setCol(3, translation, m);

		viewerTransform.set(m);

		// scale
		final double[] pSource = new double[] { sX1 + 0.5, sY1 + 0.5, sZ };
		final double[] pGlobal = new double[3];
		final double[] pScreen = new double[3];
		sourceTransform.apply(pSource, pGlobal);
		viewerTransform.apply(pGlobal, pScreen);
		final double scaleX = cX / pScreen[0];
		final double scaleY = cY / pScreen[1];
		final double scale;
		if (zoomedIn) scale = Math.max(scaleX, scaleY);
		else scale = Math.min(scaleX, scaleY);
		viewerTransform.scale(scale);

		// window center offset
		viewerTransform.set(viewerTransform.get(0, 3) + cX, 0, 3);
		viewerTransform.set(viewerTransform.get(1, 3) + cY, 1, 3);
		return viewerTransform;
	}
	/**
	 * @param source the source.
	 * @param timepoint time point.
	 * @param cumulativeMinCutoff fraction of pixels that are allowed to be
	 *          saturated at the lower end of the range.
	 * @param cumulativeMaxCutoff fraction of pixels that are allowed to be
	 *          saturated at the upper end of the range.
	 * @return The bounds.
	 */
	public static Bounds estimateSourceRange(final Source<?> source,
		final int timepoint, final double cumulativeMinCutoff,
		final double cumulativeMaxCutoff)
	{
		final Object type = source.getType();

		if ((type instanceof UnsignedShortType ||
			type instanceof VolatileUnsignedShortType) && source.isPresent(timepoint))
		{
			@SuppressWarnings("unchecked")
			final RandomAccessibleInterval<UnsignedShortType> img =
				(RandomAccessibleInterval<UnsignedShortType>) source.getSource(
					timepoint, source.getNumMipmapLevels() - 1);
			return estimateRange(Views.hyperSlice(img, 2, middlePlane(img)),
				cumulativeMinCutoff, cumulativeMaxCutoff);
		}
		else if (type instanceof UnsignedByteType) return new Bounds(0, 255);
		else {
			return new Bounds(0, 65535);
		}
	}

	/** The plane of an image the range is estimated from. */
	public static long middlePlane(final RandomAccessibleInterval<?> img) {
		return (img.min(2) + img.max(2) + 1) / 2;
	}

	/**
	 * @param plane the pixels.
	 * @param cumulativeMinCutoff fraction of pixels that are allowed to be
	 *          saturated at the lower end of the range.
	 * @param cumulativeMaxCutoff fraction of pixels that are allowed to be
	 *          saturated at the upper end of the range.
	 * @return The bounds.
	 */
	public static Bounds estimateRange(
		final RandomAccessibleInterval<UnsignedShortType> plane,
		final double cumulativeMinCutoff, final double cumulativeMaxCutoff)
	{
		final int numBins = 6535;
		final Histogram1d<?> histogram = new Histogram1d<>(plane,
			new Real1dBinMapper<>(0, 65535, numBins, false));
		final DiscreteFrequencyDistribution dfd = histogram.dfd();
		final long[] bin = new long[] { 0 };
		double cumulative = 0;
		int i = 0;
		for (; i < numBins && cumulative < cumulativeMinCutoff; ++i) {
			bin[0] = i;
			cumulative += dfd.relativeFrequency(bin);
		}
		final int min = i * 65535 / numBins;
		for (; i < numBins && cumulative < cumulativeMaxCutoff; ++i) {
			bin[0] = i;
			cumulative += dfd.relativeFrequency(bin);
		}
		final int max = i * 65535 / numBins;
		return new Bounds(min, max);
	}
}
