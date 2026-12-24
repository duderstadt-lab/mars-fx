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
package de.mpg.biochem.mars.fx.bdv.fx.image;

import org.controlsfx.control.SearchableComboBox;

import de.mpg.biochem.mars.fx.util.FijiLuts;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.ColorPicker;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.paint.Color;

/**
 * Controls to choose one color, or a lookup table that gives everything its own
 * color.
 */
final class ColorChoice {

	private final ComboBox<String> tables = new SearchableComboBox<>();
	private final ColorPicker color;
	private final HBox box;
	private final LutColors lutColors = new LutColors();

	/**
	 * @param section saves the settings.
	 * @param tableName name of the setting with the lookup table.
	 * @param colorName name of the setting with the color.
	 * @param initial the color to start with.
	 * @param tooltip explains the choices.
	 * @param changed called when the user chooses something else, never while
	 *          this is made.
	 * @param initialTables the first of these lookup tables that is installed is
	 *          chosen at the start, or a single color if none is.
	 */
	ColorChoice(final ImageSection section, final String tableName,
		final String colorName, final Color initial, final String tooltip,
		final Runnable changed, final String... initialTables)
	{
		tables.getItems().add(LutColors.SINGLE_COLOR);
		tables.getItems().addAll(FijiLuts.names());
		tables.setValue(LutColors.SINGLE_COLOR);
		tables.setTooltip(new Tooltip(tooltip));
		// Before anything listens, as the section is not complete yet.
		chooseTable(initialTables);
		section.choice(tableName, tables, changed);
		color = section.colorPicker(colorName, initial, changed);
		color.disableProperty().bind(tables.valueProperty().isNotEqualTo(
			LutColors.SINGLE_COLOR));
		// Not as wide as the longest LUT name, so the color button fits.
		tables.setPrefWidth(80);
		color.setMinWidth(Region.USE_PREF_SIZE);
		HBox.setHgrow(tables, Priority.ALWAYS);
		box = new HBox(6, tables, color);
		box.setAlignment(Pos.CENTER_LEFT);
	}

	Node getNode() {
		return box;
	}

	/** Chooses the first of these lookup tables that is installed, if any. */
	void chooseTable(final String... names) {
		for (String name : names)
			if (tables.getItems().contains(name)) {
				tables.setValue(name);
				return;
			}
	}

	/** The color for a UID or name, always the same for the same one. */
	Color get(final String uid) {
		final Color own = getFromTable(uid);
		return own == null ? color.getValue() : own;
	}

	/** Like {@link #get}, but null if a single color is chosen. */
	Color getFromTable(final String uid) {
		return lutColors.get(tables.getValue(), uid);
	}

	/** The single color. */
	Color getSingle() {
		return color.getValue();
	}
}
