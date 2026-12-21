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

import java.util.List;
import java.util.concurrent.CompletableFuture;

import net.imglib2.Interval;

import bdv.viewer.Source;
import de.mpg.biochem.mars.molecule.Molecule;

/**
 * What the commands opened from a viewer need from it. Implemented by the
 * viewer in the Image tabs.
 */
public interface MarsBdvView {

	/** UID of the metadata record shown. */
	String getMetadataUID();

	/** Names of the sources of the record shown. */
	List<String> getSourceNames();

	/** The fully loaded (not volatile) source with this name. */
	Source<?> getSource(String name);

	/** Dimensions of the source with this name, time last, or null. */
	long[] getSourceDimensions(String name);

	/** The region in view, in global (image) coordinates. */
	Interval currentViewImageCoordinates();

	/** The selected molecule, or null. */
	Molecule getSelectedMolecule();

	/** Shows an overlay until {@link #removeOverlay} is called. */
	void showOverlay(MarsBdvOverlay overlay, String name);

	void removeOverlay(MarsBdvOverlay overlay);

	/** Draws the overlays again, for example after their settings changed. */
	void repaintOverlays();

	/**
	 * Shows where the molecules of the record are, for example after a command
	 * added them. May be called from any thread.
	 */
	default void showMoleculeLocations() {}

	/**
	 * Lets the user select a region with a box over the image. Returns at once
	 * and may be called from any thread.
	 *
	 * @param initial the region to start with, in global coordinates.
	 * @param range the selection is kept inside this region.
	 * @param offerWhole whether there is a button to select all of it as the
	 *          whole image.
	 * @return completes with the region, or null if the user cancels. Complete it
	 *         with null to remove the box.
	 */
	CompletableFuture<Interval> selectRegion(Interval initial, Interval range,
		boolean offerWhole);
}
