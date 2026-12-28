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

package de.mpg.biochem.mars.fx.plot;

import javafx.scene.control.TextField;

/**
 * A text field for the thickness of a line. Text that isn't a thickness is
 * replaced by the last one that was.
 *
 * @author Karl Duderstadt
 */
class StrokeField extends TextField {

	private String stroke;

	StrokeField(final String stroke) {
		super(stroke);
		this.stroke = stroke;
		setPrefColumnCount(5);
		// Already while typing, as the plot can update at any time.
		textProperty().addListener((ob, o, text) -> {
			if (isStroke(text)) this.stroke = text.trim();
		});
		setOnAction(e -> setText(this.stroke));
		focusedProperty().addListener((ob, o, focused) -> {
			if (!focused) setText(this.stroke);
		});
	}

	/** Always a number. Zero hides the line. */
	String getStroke() {
		return stroke;
	}

	void setStroke(final String text) {
		setText(text);
		setText(stroke);
	}

	private static boolean isStroke(final String text) {
		if (text == null) return false;
		try {
			final double value = Double.parseDouble(text.trim());
			return value >= 0 && !Double.isInfinite(value);
		}
		catch (final NumberFormatException e) {
			return false;
		}
	}
}
