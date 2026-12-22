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

package de.mpg.biochem.mars.fx.molecule;

import de.mpg.biochem.mars.fx.bdv.fx.image.MarsImagePane;
import de.mpg.biochem.mars.fx.molecule.metadataTab.MetadataSubPane;
import de.mpg.biochem.mars.metadata.MarsMetadata;

public interface MarsMetadataTab<C extends MetadataSubPane, O extends MetadataSubPane>
	extends MoleculeArchiveTab
{

	public void saveCurrentRecord();

	public void showProperties();

	public void hideProperties();

	public MarsMetadata getSelectedMetadata();
	

	/**
	 * Selects a record. Clears the search if it hides the record.
	 *
	 * @return false if there is no such record.
	 */
	public default boolean setSelectedMetadata(final String UID) {
		return false;
	}

	/**
	 * Sets the image to show in the Image tab. It is shared with the Molecules
	 * tab, so it is only here after {@link #showImage}.
	 */
	public default void setImagePane(final MarsImagePane imagePane) {}

	/** The image shown in the Image tab, or null if there is no such tab. */
	public default MarsImagePane getImagePane() {
		return null;
	}

	/**
	 * Moves the image to the Image tab, if that is open, and shows the selected
	 * record. Called when the user opens this tab.
	 */
	public default void showImage() {}
}
