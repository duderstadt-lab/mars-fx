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

import java.util.Collection;
import java.util.List;
import java.util.Locale;

import de.mpg.biochem.mars.molecule.Molecule;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.TextField;
import javafx.scene.control.Tooltip;
import javafx.scene.paint.Color;

/**
 * The Location section, which every archive has: which molecules are shown, their
 * colors and how far to zoom in on a molecule when it is selected. The other
 * sections with overlays use these settings too.
 */
abstract class AbstractLocationSection<T> extends MoleculeOverlaySection<T> {

	static final String TITLE = "Location";

	// Distinct colors, the first made for dark backgrounds. Installed with Fiji,
	// shown with spaces in the menu.
	private static final String[] DEFAULT_LUTS = { "glasbey on dark",
		"glasbey_on_dark", "glasbey" };

	protected final CheckBox all;
	protected final ColorChoice colors;
	protected final TextField magnification;

	AbstractLocationSection(final MarsImagePane pane, final String allTooltip,
		final String colorTooltip)
	{
		super(pane, TITLE);
		addOldSettings();
		all = checkBox("all", "All molecules", false, pane::refreshOverlays);
		all.setTooltip(new Tooltip(allTooltip));
		colors = new ColorChoice(this, "colors", "color",
			MarsImagePane.OVERLAY_COLOR, colorTooltip, this::colorsChanged,
			DEFAULT_LUTS);
		magnification = numberField("zoom", 10, pane::centerOnMolecule);
		magnification.setTooltip(new Tooltip(
			"Zoom for a selected molecule, relative to the full view"));
	}

	/**
	 * Adds settings of earlier versions, before those that replace them. Called
	 * before any controls are made.
	 */
	protected void addOldSettings() {}

	/** Position of a molecule, or null. */
	@Override
	protected abstract double[] getPosition(Molecule molecule);

	/**
	 * Shows the molecules of the record, for example after they were added.
	 * Overridden to make sure that anything is shown.
	 */
	void showMolecules() {
		if (all.isSelected()) pane.refreshOverlays();
		else selectAll();
	}

	final boolean isAllSelected() {
		return all.isSelected();
	}

	final void selectAll() {
		all.setSelected(true);
	}

	final double getMagnification() {
		return number(magnification);
	}

	/**
	 * The color of a molecule from the LUT chosen, or null for a single color.
	 * Always the same for the same molecule.
	 */
	final Color getColor(final String uid) {
		return colors.getFromTable(uid);
	}

	/** The other sections show all molecules too. */
	@Override
	protected void settingsRestored() {
		pane.refreshOverlays();
	}

	/** The other sections draw with the colors too. */
	private void colorsChanged() {
		refresh();
		pane.getViewer().repaintOverlays();
	}

	protected final Button centerButton(final String text) {
		final Button center = new Button(text);
		center.disableProperty().bind(pane.moleculeSelectedProperty().not());
		center.setOnAction(e -> pane.centerOnMolecule());
		return center;
	}

	/** Changes the names to choose from and keeps the one chosen if possible. */
	protected static void setNames(final ComboBox<String> comboBox,
		final List<String> names, final String initial)
	{
		if (comboBox.getItems().equals(names)) return;
		final String value = comboBox.getValue();
		// A SearchableComboBox looks up the value in its filtered list, which is
		// out of date while the names change, so there must be no value then.
		comboBox.setValue(null);
		comboBox.getItems().setAll(names);
		comboBox.setValue(names.contains(value) ? value : find(names, initial));
	}

	/** The name itself, or else in lower case as in older archives, or null. */
	private static String find(final Collection<String> names,
		final String name)
	{
		if (names.contains(name)) return name;
		final String lower = name.toLowerCase(Locale.ROOT);
		return names.contains(lower) ? lower : null;
	}
}
