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

import javafx.scene.Parent;

/** Helpers for {@link javafx.scene.control.ProgressIndicator}s. */
public final class ProgressIndicators {

	// The boxes are parts of the skin, which inline styles can't reach. The
	// spaces are encoded because this is a data URI.
	private static final String TRANSPARENT_CSS = "data:text/css," +
		".progress-indicator%20{%20-fx-background-color:%20transparent;%20}" +
		".progress-indicator%20>%20.determinate-indicator%20>%20.indicator," +
		".progress-indicator%20>%20.spinner%20{%20-fx-background-color:%20transparent;%20-fx-border-color:%20transparent;%20}" +
		".progress-indicator%20.percentage%20{%20visibility:%20hidden;%20}";

	private ProgressIndicators() {}

	/**
	 * Removes the box the theme draws behind a spinner, so that it blends into
	 * whatever is behind it.
	 *
	 * @param node a progress indicator, or a parent of some.
	 */
	public static void makeTransparent(final Parent node) {
		node.getStylesheets().add(TRANSPARENT_CSS);
	}
}
