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

import net.imglib2.display.RealARGBColorConverter;
import net.imglib2.type.numeric.ARGBType;
import net.imglib2.type.numeric.RealType;

/**
 * A BigDataViewer colour converter that can also use a lookup table. Without a
 * LUT, conversion is left to the wrapped BDV converter, so the result is
 * identical to BigDataViewer's. With a LUT, the display range is mapped onto
 * the LUT's colours. The colour is kept while a LUT is used.
 *
 * @param <R> pixel type.
 */
public class LutColorConverter<R extends RealType<?>> implements
	RealARGBColorConverter<R>
{

	/** A named LUT: opaque ARGB colours from the lowest to the highest value. */
	public static final class Lut {

		public final String name;
		public final int[] colors;

		public Lut(final String name, final int[] colors) {
			if (colors.length == 0) throw new IllegalArgumentException(
				"Empty LUT: " + name);
			this.name = name;
			this.colors = colors;
		}
	}

	private final RealARGBColorConverter<R> colorConverter;

	private Lut lut;
	private double min;
	private double scale;

	public LutColorConverter(final RealARGBColorConverter<R> colorConverter) {
		this.colorConverter = colorConverter;
		updateScale();
	}

	/** The LUT, or null if the colour is used. */
	public Lut getLut() {
		return lut;
	}

	/** Uses a LUT, or the colour if {@code lut} is null. */
	public void setLut(final Lut lut) {
		this.lut = lut;
		updateScale();
	}

	private void updateScale() {
		min = colorConverter.getMin();
		final double range = colorConverter.getMax() - min;
		scale = lut == null ? 0 : (lut.colors.length - 1) / Math.max(range,
			Double.MIN_NORMAL);
	}

	@Override
	public void convert(final R input, final ARGBType output) {
		final Lut currentLut = lut;
		if (currentLut == null) {
			colorConverter.convert(input, output);
			return;
		}
		final int[] colors = currentLut.colors;
		// The cast turns NaN into 0 and saturates values outside the int range.
		final int i = (int) ((input.getRealDouble() - min) * scale + 0.5);
		output.set(colors[Math.max(0, Math.min(colors.length - 1, i))]);
	}

	@Override
	public double getMin() {
		return colorConverter.getMin();
	}

	@Override
	public double getMax() {
		return colorConverter.getMax();
	}

	@Override
	public void setMin(final double min) {
		colorConverter.setMin(min);
		updateScale();
	}

	@Override
	public void setMax(final double max) {
		colorConverter.setMax(max);
		updateScale();
	}

	@Override
	public ARGBType getColor() {
		return colorConverter.getColor();
	}

	@Override
	public void setColor(final ARGBType color) {
		colorConverter.setColor(color);
	}

	@Override
	public boolean supportsColor() {
		return colorConverter.supportsColor();
	}
}
