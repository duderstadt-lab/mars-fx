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

import javafx.scene.control.Spinner;
import javafx.scene.control.SpinnerValueFactory;
import javafx.util.StringConverter;

/** Spinner for whole numbers that accepts any text typed without errors. */
public final class IntegerSpinner {

	private IntegerSpinner() {}

	/** Numbers typed are limited to the range, other text is ignored. */
	public static Spinner<Integer> create(final int min, final int max,
		final long value)
	{
		final SpinnerValueFactory.IntegerSpinnerValueFactory factory =
			new SpinnerValueFactory.IntegerSpinnerValueFactory(min, max, (int) Math
				.max(min, Math.min(max, value)));
		factory.setConverter(new StringConverter<Integer>() {

			@Override
			public String toString(final Integer number) {
				return number == null ? "" : number.toString();
			}

			@Override
			public Integer fromString(final String text) {
				try {
					return Math.max(min, Math.min(max, Integer.parseInt(text.trim())));
				}
				catch (NumberFormatException e) {
					return factory.getValue();
				}
			}
		});
		final Spinner<Integer> spinner = new Spinner<>(factory);
		spinner.setEditable(true);
		spinner.setPrefWidth(100);
		spinner.focusedProperty().addListener((ob, o, focused) -> {
			if (!focused) commit(spinner);
		});
		return spinner;
	}

	/** Uses what was typed. */
	public static void commit(final Spinner<Integer> spinner) {
		final SpinnerValueFactory<Integer> factory = spinner.getValueFactory();
		factory.setValue(factory.getConverter().fromString(spinner.getEditor()
			.getText()));
		spinner.getEditor().setText(factory.getConverter().toString(factory
			.getValue()));
	}
}
