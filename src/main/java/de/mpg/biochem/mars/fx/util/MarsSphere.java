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

package de.mpg.biochem.mars.fx.util;

/**
 * Draws Mars as a sphere lit from the left, with a large part in the shade. What
 * does not change while it turns is calculated once.
 */
class MarsSphere {

	// How far the axis leans to the right.
	private static final double TILT = Math.toRadians(25.2);

	// A little gray over the surface, as the map alone is a very bright red.
	private static final double GRAY = 100;
	private static final double GRAY_PART = 0.28;

	// The middle of the lit part, in radii from the middle of the sphere. It is
	// round, so that the shade curves around the planet.
	private static final double LIT_X = -0.72;
	private static final double LIT_Y = -0.10;

	// The distances from there at which the shade begins and is complete.
	private static final double SHADE_BEGIN = 0.68;
	private static final double SHADE_END = 1.24;

	// The atmosphere: a pale haze along the lit edge and a thin line that fades
	// away on the dark side.
	private static final int HAZE = 0xffe6dc;
	private static final int LINE = 0xd08468;
	private static final double HAZE_WIDTH = 0.2;
	private static final double LINE_WIDTH = 0.025;

	// Where the line is brightest: at the upper left.
	private static final double LINE_X = Math.cos(Math.toRadians(215));
	private static final double LINE_Y = Math.sin(Math.toRadians(215));

	private final int size;
	private final int[] map;
	private final int mapWidth;

	// For each pixel: the row of the map, the column, the brightness and how much
	// of the pixel is covered.
	private final int[] row;
	private final float[] column;
	private final float[] light;
	private final float[] cover;

	// How much of the haze and of the line is seen.
	private final float[] haze;
	private final float[] line;

	/**
	 * @param map the colors of the surface, twice as wide as high.
	 * @param mapWidth the width of the map.
	 * @param size the width and height of the drawing in pixels.
	 * @param night the brightness of the side in the shade, from 0 to 1.
	 */
	MarsSphere(final int[] map, final int mapWidth, final int size,
		final double night)
	{
		this.size = size;
		// About one pixel of the map for each one drawn. Small ones would flicker
		// with more.
		this.mapWidth = Math.min(mapWidth, (int) Math.ceil(Math.PI * size / 2) *
			2);
		this.map = smoothPoles(shrink(map, mapWidth, this.mapWidth),
			this.mapWidth);
		final int mapHeight = this.mapWidth / 2;

		row = new int[size * size];
		column = new float[size * size];
		light = new float[size * size];
		cover = new float[size * size];
		haze = new float[size * size];
		line = new float[size * size];

		final double radius = size / 2.0 - 0.5;
		for (int py = 0; py < size; py++) {
			for (int px = 0; px < size; px++) {
				final int i = py * size + px;
				double x = (px + 0.5 - size / 2.0) / radius;
				double y = (py + 0.5 - size / 2.0) / radius;
				final double distance = Math.hypot(x, y);
				cover[i] = (float) clamp((1 - distance) * radius + 0.5);
				if (cover[i] == 0) continue;
				if (distance > 0.999) {
					x *= 0.999 / distance;
					y *= 0.999 / distance;
				}
				final double z = Math.sqrt(1 - x * x - y * y);

				// Without the atmosphere, the edge is darker than the middle.
				final double t = clamp((SHADE_END - Math.hypot(x - LIT_X, y -
					LIT_Y)) / (SHADE_END - SHADE_BEGIN));
				final double day = t * t * (3 - 2 * t);
				light[i] = (float) ((night + (0.96 - night) * day) * (0.6 + 0.4 *
					Math.sqrt(z)));

				final double inside = Math.max(0, 1 - distance);
				final double near = clamp(1 - inside / HAZE_WIDTH);
				haze[i] = (float) (0.42 * near * near * day);
				// At least one pixel wide.
				final double lineWidth = Math.max(LINE_WIDTH, 1 / radius);
				final double toLight = clamp((x * LINE_X + y * LINE_Y + 0.8) / 1.6);
				line[i] = (float) (clamp(1.5 - inside / lineWidth) * (0.05 + 0.65 *
					Math.pow(toLight, 2.4)));

				final double along = x * Math.cos(TILT) + y * Math.sin(TILT);
				final double down = y * Math.cos(TILT) - x * Math.sin(TILT);
				// Upward and downward, the map is not compressed toward the poles. The
				// ice would otherwise be too narrow to be seen at the edge.
				row[i] = (int) Math.max(0, Math.min(mapHeight - 1, (down + 1) / 2 *
					mapHeight));
				column[i] = (float) ((Math.atan2(along, z) / (2 * Math.PI) +
					0.5) * this.mapWidth);
			}
		}
	}

	/**
	 * @param turn how far it has turned, 1 for once around.
	 * @param pixels where to draw, as ARGB multiplied by alpha.
	 */
	void draw(final double turn, final int[] pixels) {
		final double shift = (1 - (turn - Math.floor(turn))) * mapWidth;
		for (int i = 0; i < size * size; i++) {
			if (cover[i] == 0) {
				pixels[i] = 0;
				continue;
			}
			final double c = column[i] + shift;
			final int left = (int) c;
			final double part = c - left;
			final int a = map[row[i] * mapWidth + left % mapWidth];
			final int b = map[row[i] * mapWidth + (left + 1) % mapWidth];
			int argb = Math.round(255 * cover[i]) << 24;
			for (int bits = 16; bits >= 0; bits -= 8) {
				final double color = (a >> bits & 255) * (1 - part) + (b >> bits &
					255) * part;
				double lit = (color * (1 - GRAY_PART) + GRAY * GRAY_PART) *
					light[i];
				lit += ((HAZE >> bits & 255) - lit) * haze[i];
				lit += ((LINE >> bits & 255) - lit) * line[i];
				argb |= (int) (lit * cover[i]) << bits;
			}
			pixels[i] = argb;
		}
	}

	/** Averages the pixels, so that no detail is skipped. */
	private static int[] shrink(final int[] from, final int fromWidth,
		final int width)
	{
		final int height = width / 2;
		final int fromHeight = fromWidth / 2;
		final int[] to = new int[width * height];
		for (int y = 0; y < height; y++) {
			final int top = y * fromHeight / height;
			final int bottom = Math.max(top + 1, (y + 1) * fromHeight / height);
			for (int x = 0; x < width; x++) {
				final int left = x * fromWidth / width;
				final int right = Math.max(left + 1, (x + 1) * fromWidth / width);
				long r = 0, g = 0, b = 0;
				for (int v = top; v < bottom; v++) {
					for (int u = left; u < right; u++) {
						final int color = from[v * fromWidth + u];
						r += color >> 16 & 255;
						g += color >> 8 & 255;
						b += color & 255;
					}
				}
				final int n = (bottom - top) * (right - left);
				to[y * width + x] = (int) (r / n) << 16 | (int) (g / n) << 8 |
					(int) (b / n);
			}
		}
		return to;
	}

	/**
	 * Averages along the rows near the poles, where many pixels of the map fall
	 * on one of the drawing. Otherwise the ice has spikes.
	 */
	private static int[] smoothPoles(final int[] from, final int width) {
		final int height = width / 2;
		final int[] to = new int[from.length];
		for (int y = 0; y < height; y++) {
			final double around = Math.sin(Math.PI * (y + 0.5) / height);
			final int reach = (int) Math.min(width / 16, (1 / around - 1) / 2);
			for (int x = 0; x < width; x++) {
				int r = 0, g = 0, b = 0;
				for (int d = -reach; d <= reach; d++) {
					final int color = from[y * width + (x + d + width) % width];
					r += color >> 16 & 255;
					g += color >> 8 & 255;
					b += color & 255;
				}
				final int n = 2 * reach + 1;
				to[y * width + x] = r / n << 16 | g / n << 8 | b / n;
			}
		}
		return to;
	}

	private static double clamp(final double value) {
		return Math.max(0, Math.min(1, value));
	}
}
