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

import java.util.function.BooleanSupplier;

import mpicbg.spim.data.sequence.VoxelDimensions;
import net.imglib2.RandomAccessibleInterval;
import net.imglib2.RealRandomAccessible;
import net.imglib2.realtransform.AffineTransform3D;
import net.imglib2.type.mask.Masked;
import net.imglib2.type.numeric.RealType;
import net.imglib2.view.Views;

import bdv.viewer.Interpolation;
import bdv.viewer.Source;

/**
 * Adds bicubic interpolation to a source. BigDataViewer only knows nearest
 * neighbour and linear interpolation, so while bicubic is switched on it is
 * used in place of linear. Everything else is left to the wrapped source.
 *
 * @param <T> pixel type.
 */
class BicubicSource<T> implements Source<T> {

	private final Source<T> source;
	private final BooleanSupplier bicubic;

	/**
	 * @param source the source to wrap.
	 * @param bicubic whether to use bicubic in place of linear interpolation.
	 */
	BicubicSource(final Source<T> source, final BooleanSupplier bicubic) {
		this.source = source;
		this.bicubic = bicubic;
	}

	@SuppressWarnings({ "unchecked", "rawtypes" })
	@Override
	public RealRandomAccessible<T> getInterpolatedSource(final int t,
		final int level, final Interpolation method)
	{
		if (method == Interpolation.NLINEAR && bicubic.getAsBoolean() && source
			.getType() instanceof RealType) return Views.interpolate(Views
				.extendZero((RandomAccessibleInterval) source.getSource(t, level)),
				new BicubicInterpolatorFactory());
		return source.getInterpolatedSource(t, level, method);
	}

	@Override
	public boolean isPresent(final int t) {
		return source.isPresent(t);
	}

	@Override
	public RandomAccessibleInterval<T> getSource(final int t, final int level) {
		return source.getSource(t, level);
	}

	@Override
	public boolean doBoundingBoxCulling() {
		return source.doBoundingBoxCulling();
	}

	@Override
	public void getSourceTransform(final int t, final int level,
		final AffineTransform3D transform)
	{
		source.getSourceTransform(t, level, transform);
	}

	@Override
	public T getType() {
		return source.getType();
	}

	@Override
	public String getName() {
		return source.getName();
	}

	@Override
	public VoxelDimensions getVoxelDimensions() {
		return source.getVoxelDimensions();
	}

	@Override
	public int getNumMipmapLevels() {
		return source.getNumMipmapLevels();
	}

	@Override
	public RandomAccessibleInterval<? extends Masked<T>> getMaskedSource(
		final int t, final int level)
	{
		return source.getMaskedSource(t, level);
	}

	@Override
	public RealRandomAccessible<? extends Masked<T>> getInterpolatedMaskedSource(
		final int t, final int level, final Interpolation method)
	{
		return source.getInterpolatedMaskedSource(t, level, method);
	}
}
