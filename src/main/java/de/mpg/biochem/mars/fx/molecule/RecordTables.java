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

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.scijava.util.PlatformUtils;

import javafx.event.Event;
import javafx.event.EventHandler;
import javafx.scene.control.SelectionMode;
import javafx.scene.control.TableView;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;

/** What the lists of molecules and metadata records have in common. */
final class RecordTables {

	private RecordTables() {}

	/**
	 * Lets the user select several records, with option or command click, shift
	 * click and command A, and delete them with the delete or backspace key.
	 */
	static void setUp(final TableView<?> table, final Runnable deleteSelected) {
		table.getSelectionModel().setSelectionMode(SelectionMode.MULTIPLE);

		// Option click does the same as command click. Rows already selected react
		// when the button is released.
		final EventHandler<MouseEvent> optionClick = e -> {
			if (e.getButton() != MouseButton.PRIMARY || !e.isAltDown() || e
				.isShortcutDown() || e.isShiftDown()) return;
			e.consume();
			Event.fireEvent(e.getTarget(), withShortcutKey(e));
		};
		table.addEventFilter(MouseEvent.MOUSE_PRESSED, optionClick);
		table.addEventFilter(MouseEvent.MOUSE_RELEASED, optionClick);

		table.addEventHandler(KeyEvent.KEY_PRESSED, e -> {
			if (e.getCode() != KeyCode.DELETE && e.getCode() != KeyCode.BACK_SPACE)
				return;
			e.consume();
			deleteSelected.run();
		});
	}

	private static MouseEvent withShortcutKey(final MouseEvent e) {
		final boolean mac = PlatformUtils.isMac();
		return new MouseEvent(e.getSource(), e.getTarget(), e.getEventType(), e
			.getSceneX(), e.getSceneY(), e.getScreenX(), e.getScreenY(), e.getButton(), e
				.getClickCount(), false, !mac, false, mac, e.isPrimaryButtonDown(), e
					.isMiddleButtonDown(), e.isSecondaryButtonDown(), e
						.isSynthesized(), e.isPopupTrigger(), e.isStillSincePress(), e
							.getPickResult());
	}

	/** The rows selected. */
	static <R> List<R> getSelected(final TableView<R> table) {
		return table.getSelectionModel().getSelectedItems().stream().filter(
			row -> row != null).collect(Collectors.toCollection(ArrayList::new));
	}

	/** Selects the rows with these UIDs, and no others. */
	static <R> void select(final TableView<R> table, final Set<String> uids,
		final Function<R, String> uid)
	{
		final List<R> rows = table.getItems();
		final int[] indices = new int[rows.size()];
		int count = 0;
		for (int i = 0; i < rows.size(); i++)
			if (uids.contains(uid.apply(rows.get(i)))) indices[count++] = i;

		table.getSelectionModel().clearSelection();
		if (count > 0) table.getSelectionModel().selectIndices(indices[0], Arrays
			.copyOfRange(indices, 1, count));
	}

	/**
	 * The record to select once these are deleted: the one below the first of
	 * them, or the last one above it. Null if none is left in the list.
	 */
	static <R> String findNext(final TableView<R> table, final Set<String> deleted,
		final Function<R, String> uid)
	{
		String above = null;
		boolean found = false;
		for (final R row : table.getItems()) {
			final String rowUID = uid.apply(row);
			if (deleted.contains(rowUID)) found = true;
			else if (found) return rowUID;
			else above = rowUID;
		}
		return above;
	}
}
