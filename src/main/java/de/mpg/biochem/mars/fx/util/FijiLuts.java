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

import java.awt.image.IndexColorModel;
import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import ij.IJ;
import ij.plugin.LutLoader;

/**
 * The lookup tables available in Fiji: ImageJ's built in ones and those
 * installed in the luts folder.
 */
public final class FijiLuts {

	// In the order of Image > Lookup Tables.
	private static final String[] BUILT_IN = { "Fire", "Grays", "Ice",
		"Spectrum", "3-3-2 RGB", "Red", "Green", "Blue", "Cyan", "Magenta",
		"Yellow", "Red/Green" };

	private FijiLuts() {}

	/** Names of all LUTs, as listed in Image > Lookup Tables. */
	public static List<String> names() {
		final Set<String> names = new LinkedHashSet<>(List.of(BUILT_IN));
		try {
			final String[] installed = IJ.getLuts();
			if (installed != null && installed.length > 0) names.addAll(List.of(
				installed));
			else names.addAll(listFolder());
		}
		catch (Throwable e) {
			// ImageJ is not initialized, use the built in LUTs.
		}
		return new ArrayList<>(names);
	}

	/** The LUT files in Fiji's luts folder, if ImageJ has not listed them. */
	private static List<String> listFolder() {
		final List<String> names = new ArrayList<>();
		final String directory = IJ.getDir("luts");
		final String[] files = directory == null ? null : new File(directory)
			.list();
		if (files == null) return names;
		Arrays.sort(files, String.CASE_INSENSITIVE_ORDER);
		// As the menu shows them.
		for (String file : files)
			if (file.endsWith(".lut")) names.add(file.substring(0, file.length() - 4)
				.replace('_', ' '));
		return names;
	}

	/**
	 * Loads a LUT as opaque ARGB colors, from the lowest to the highest value.
	 *
	 * @param name a LUT name from {@link #names()}.
	 * @return the colors, or null if there is no LUT with this name.
	 */
	public static int[] load(final String name) {
		if (name == null || name.isEmpty()) return null;
		IndexColorModel model = LutLoader.getLut(name);
		if (model == null) model = loadByMenuName(name);
		if (model == null) return null;
		final int[] colors = new int[model.getMapSize()];
		model.getRGBs(colors);
		for (int i = 0; i < colors.length; i++)
			colors[i] |= 0xff000000;
		return colors;
	}

	/**
	 * The menu shows underscores in file names as spaces. ImageJ's loader only
	 * finds a file again if it has no spaces at all or no underscores at all, so
	 * look for names that mix them, like "JDM_Ink Cyan.lut".
	 */
	private static IndexColorModel loadByMenuName(final String name) {
		final String directory = IJ.getDir("luts");
		if (directory == null) return null;
		final String[] files = new File(directory).list();
		if (files == null) return null;
		for (String file : files) {
			if (!file.endsWith(".lut")) continue;
			final String baseName = file.substring(0, file.length() - 4);
			if (baseName.replace('_', ' ').equals(name)) return LutLoader.getLut(
				baseName);
		}
		return null;
	}
}
