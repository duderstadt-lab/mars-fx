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

import javafx.scene.Node;
import javafx.scene.control.ScrollBar;
import javafx.scene.control.TableRow;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;

/**
 * Helpers for tables.
 *
 * @author Karl Duderstadt
 */
public final class Tables {

	private Tables() {}

	/**
	 * Clears the selection when the user clicks below the last row. JavaFX
	 * ignores clicks on empty rows. A value that is being edited is entered
	 * first, like with the enter key.
	 */
	public static void deselectOnBackgroundClick(final TableView<?> table) {
		table.addEventFilter(MouseEvent.MOUSE_PRESSED, e -> {
			if (e.getButton() != MouseButton.PRIMARY || !isBackground(table, e
				.getTarget())) return;
			finishEditing(table);
			table.getSelectionModel().clearSelection();
		});
	}

	private static boolean isBackground(final TableView<?> table,
		final Object target)
	{
		if (!(target instanceof Node)) return false;
		for (Node node = (Node) target; node != null && node != table; node = node
			.getParent())
		{
			if (node instanceof TableRow) return ((TableRow<?>) node).isEmpty();
			if (node instanceof ScrollBar || node.getStyleClass().contains(
				"column-header-background")) return false;
		}
		return true;
	}

	private static void finishEditing(final TableView<?> table) {
		if (table.getEditingCell() == null) return;
		final Node focused = table.getScene().getFocusOwner();
		if (focused instanceof TextField && isInside(table, focused)) focused
			.fireEvent(new KeyEvent(KeyEvent.KEY_PRESSED, "", "", KeyCode.ENTER, false,
				false, false, false));
		if (table.getEditingCell() != null) table.edit(-1, null);
	}

	private static boolean isInside(final Node parent, final Node child) {
		for (Node node = child; node != null; node = node.getParent())
			if (node == parent) return true;
		return false;
	}
}
