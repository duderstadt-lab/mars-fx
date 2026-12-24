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

import java.util.ArrayList;
import java.util.List;

import de.mpg.biochem.mars.fx.util.FijiLuts;
import javafx.scene.paint.Color;

/** Gives each molecule or DNA a color from a lookup table. */
final class LutColors {

	/** The choice that stands for no lookup table. */
	static final String SINGLE_COLOR = "Single color";

	// The LUT used last and its bright colors, or null.
	private String lutName;
	private Color[] lut;

	/**
	 * The color for a UID, or null if a single color is chosen. Always the same
	 * for the same UID.
	 */
	Color get(final String name, final String uid) {
		final Color[] colors = getLut(name);
		return colors == null ? null : colors[Math.floorMod(uid.hashCode() * 31L,
			colors.length)];
	}

	/** The bright colors of a LUT, or null for a single color. */
	private Color[] getLut(final String name) {
		if (name == null || SINGLE_COLOR.equals(name)) return null;
		if (!name.equals(lutName)) {
			lutName = name;
			lut = null;
			final int[] argb = FijiLuts.load(name);
			if (argb != null) {
				final List<Color> bright = new ArrayList<>();
				for (int c : argb) {
					final Color rgb = Color.rgb((c >> 16) & 0xff, (c >> 8) & 0xff, c &
						0xff);
					// Dark ones are hard to see on the image.
					if (rgb.getBrightness() >= 0.35) bright.add(rgb);
				}
				if (!bright.isEmpty()) lut = bright.toArray(new Color[0]);
			}
		}
		return lut;
	}
}
