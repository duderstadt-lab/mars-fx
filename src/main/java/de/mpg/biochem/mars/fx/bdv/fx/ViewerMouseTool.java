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

import javafx.scene.Cursor;
import javafx.scene.input.KeyCode;

/**
 * Receives the left mouse button and mouse movements of a {@link MarsViewerFX}
 * before its own navigation. Positions are global (image) coordinates. Methods
 * return true to use the event, so the viewer does not pan.
 */
public interface ViewerMouseTool {

	/** {@code tolerance} is the size of a few screen pixels, for hit tests. */
	boolean pressed(double x, double y, double tolerance);

	/** Only called after {@link #pressed} returned true. */
	default void dragged(final double x, final double y) {}

	/**
	 * Called when the button is released. Only called after {@link #pressed}
	 * returned true.
	 */
	default void released(final double x, final double y) {}

	/** Called for keys pressed on the image. Returns true to use the key. */
	default boolean keyPressed(final KeyCode key) {
		return false;
	}

	/** The cursor at a position, or null for the default one. */
	default Cursor getCursor(final double x, final double y,
		final double tolerance)
	{
		return null;
	}

	/** Called when the mouse moves without a button pressed. */
	default void moved(final double x, final double y) {}
}
