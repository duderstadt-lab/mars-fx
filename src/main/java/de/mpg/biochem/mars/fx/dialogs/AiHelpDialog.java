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

package de.mpg.biochem.mars.fx.dialogs;

import javafx.scene.control.ButtonBar.ButtonData;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.TextArea;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.stage.Modality;
import javafx.stage.Window;

/**
 * Shows the instructions for an AI agent that writes a script, so the user sees
 * what is copied and can change it.
 *
 * @author Karl Duderstadt
 */
public class AiHelpDialog extends Dialog<ButtonType> {

	public AiHelpDialog(final Window owner, final String instructions) {
		initModality(Modality.WINDOW_MODAL);
		initOwner(owner);
		setTitle("Help for AI agents");
		setResizable(true);

		final Label label = new Label(
			"Copy this text into the AI assistant you use and describe the chart you " +
				"want at the end. Then paste the script you get into the widget.\n\n" +
				"The text has your script and the names of your parameters, columns and " +
				"tags, but not your measurements. Mars doesn't send it anywhere. You can " +
				"remove anything you don't want to share.");
		label.setWrapText(true);

		final TextArea text = new TextArea(instructions);
		text.setWrapText(true);
		text.setPrefSize(640, 420);
		VBox.setVgrow(text, Priority.ALWAYS);

		getDialogPane().setContent(new VBox(10, label, text));
		getDialogPane().setPrefWidth(680);
		final ButtonType copy = new ButtonType("Copy", ButtonData.OK_DONE);
		getDialogPane().getButtonTypes().setAll(copy, ButtonType.CANCEL);

		setResultConverter(button -> {
			if (button == copy) {
				final ClipboardContent content = new ClipboardContent();
				content.putString(text.getText());
				Clipboard.getSystemClipboard().setContent(content);
			}
			return button;
		});
	}
}
