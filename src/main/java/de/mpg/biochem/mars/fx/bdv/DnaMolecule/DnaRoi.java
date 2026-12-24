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

package de.mpg.biochem.mars.fx.bdv.DnaMolecule;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

import de.mpg.biochem.mars.image.DNASegment;
import de.mpg.biochem.mars.util.MarsMath;

/**
 * A DNA in the ROI Manager of the Image tab, which is not yet a molecule of the
 * archive. Its UID becomes the one of the molecule.
 */
public final class DnaRoi {

	/** How DNAs were made, for the log and the tag of their molecules. */
	public static final class Origin {

		/** DNAs drawn by hand. */
		public static final Origin DRAWN = new Origin("Bdv Drawn DNA",
			null, Collections.emptyMap());

		final String title;
		final String tag;
		final Map<String, String> parameters;

		/**
		 * @param title title of the entry in the log of the metadata record.
		 * @param tag added to the molecules, or null for none.
		 * @param parameters settings to log.
		 */
		public Origin(final String title, final String tag,
			final Map<String, String> parameters)
		{
			this.title = title;
			this.tag = tag;
			this.parameters = new LinkedHashMap<>(parameters);
		}
	}

	private final String uid = MarsMath.getUUID58();
	private final DNASegment segment;
	private final Origin origin;
	private boolean edited = false;

	public DnaRoi(final DNASegment segment, final Origin origin) {
		this.segment = segment;
		this.origin = origin;
	}

	public String getUID() {
		return uid;
	}

	/** Its ends, in global (image) coordinates. */
	public DNASegment getSegment() {
		return segment;
	}

	public Origin getOrigin() {
		return origin;
	}

	/** True if the user moved it. */
	public boolean isEdited() {
		return edited;
	}

	public void setEdited() {
		edited = true;
	}

	/** True if both ends are at the same positions. */
	public boolean isAt(final DNASegment other) {
		return segment.getX1() == other.getX1() && segment.getY1() == other
			.getY1() && segment.getX2() == other.getX2() && segment.getY2() == other
				.getY2();
	}
}
