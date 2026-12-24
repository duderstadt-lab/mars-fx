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

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.DoublePredicate;
import java.util.function.Supplier;

import org.scijava.command.DynamicCommand;

import de.mpg.biochem.mars.fx.bdv.fx.ViewerOverlay;
import de.mpg.biochem.mars.fx.dialogs.CommandHost;
import de.mpg.biochem.mars.fx.dialogs.CommandPanel;
import de.mpg.biochem.mars.fx.molecule.AbstractMoleculeArchiveFxFrame;
import de.mpg.biochem.mars.molecule.Molecule;
import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ColorPicker;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.input.KeyCode;
import javafx.scene.paint.Color;

/**
 * An expandable section in the side panel of the Image tab. Archive windows can
 * add their own with
 * {@link AbstractMoleculeArchiveFxFrame#createImageSections(MarsImagePane)}.
 * Values of controls made with {@link #checkBox}, {@link #numberField},
 * {@link #colorPicker} and {@link #choice} are saved with the archive window.
 * All methods must be called on the JavaFX thread.
 */
public abstract class ImageSection {

	protected final MarsImagePane pane;
	private final String title;
	private final Map<String, Supplier<String>> getters = new LinkedHashMap<>();
	private final Map<String, Consumer<String>> setters = new LinkedHashMap<>();
	private boolean restoring = false;
	// The settings when they were last changed or restored.
	private Map<String, String> last;

	protected ImageSection(final MarsImagePane pane, final String title) {
		this.pane = pane;
		this.title = title;
	}

	String getTitle() {
		return title;
	}

	protected abstract Node getNode();

	/** Called when the record, the molecule or its contents changed. */
	protected void recordChanged() {}

	/** Called once the section is set up, to start showing its overlay. */
	protected void install() {}

	protected void dispose() {}

	/**
	 * Where the view is centered when a molecule is selected, if its location is
	 * not in the table or parameters. Null if this section does not know.
	 * Also used for its label, on a background thread, so it must not use any
	 * controls.
	 */
	protected double[] getPosition(final Molecule molecule) {
		return null;
	}

	/**
	 * Where to put the label of a molecule in each timepoint, if this section
	 * draws something that changes over time. Null if it does not. Used on a
	 * background thread, so it must not use any controls.
	 */
	protected Map<Integer, double[]> getLabelPositions(final Molecule molecule) {
		return null;
	}

	/** The color the molecules are drawn in, for their labels, or null. */
	protected Color getLineColor() {
		return null;
	}

	/** Buttons to show in the Tools section, next to those of Mars. */
	protected List<Node> getTools() {
		return Collections.emptyList();
	}

	/**
	 * What a click on something this section draws does, or null if nothing is at
	 * that position on the canvas. Used before looking for molecules there.
	 */
	protected Runnable findClick(final ViewerOverlay.ViewPosition view,
		final double x, final double y)
	{
		return null;
	}

	/**
	 * Called for keys pressed on the image, unless the drawing tool used them.
	 * Returns true to use the key.
	 */
	protected boolean keyPressed(final KeyCode key) {
		return false;
	}

	/**
	 * A button that opens the panel of a command that works on the record shown.
	 *
	 * @param command makes the command.
	 * @param configure gives it the archive and this pane, before it is
	 *          initialized.
	 */
	protected <C extends DynamicCommand> Button commandButton(final String text,
		final String tooltip, final Supplier<C> command,
		final Consumer<C> configure)
	{
		return commandButton(text, tooltip, pane, command, configure);
	}

	/**
	 * Like {@link #commandButton}, for a command that works on the selected
	 * molecule. It can only be used while one of the record shown is selected.
	 */
	protected <C extends DynamicCommand> Button moleculeCommandButton(
		final String text, final String tooltip, final Supplier<C> command,
		final Consumer<C> configure)
	{
		final Button button = commandButton(text, tooltip, pane.getMoleculeHost(),
			command, configure);
		button.disableProperty().bind(pane.moleculeSelectedProperty().not());
		return button;
	}

	private <C extends DynamicCommand> Button commandButton(final String text,
		final String tooltip, final CommandHost host, final Supplier<C> command,
		final Consumer<C> configure)
	{
		final Button button = new Button(text);
		button.setTooltip(new Tooltip(tooltip));
		button.setMaxWidth(Double.MAX_VALUE);
		button.setOnAction(e -> CommandPanel.open(button.getScene().getWindow(),
			host, text, pane, pane.getContext(), command, configure));
		return button;
	}

	/**
	 * A button that is on while the user draws on the image. Switches off the one
	 * of any other tool.
	 */
	protected ToggleButton drawingButton(final String text,
		final String tooltip)
	{
		final ToggleButton button = new ToggleButton(text);
		button.setTooltip(new Tooltip(tooltip));
		button.setToggleGroup(pane.getDrawingTools());
		return button;
	}

	/** Called after saved settings are restored. */
	protected void settingsRestored() {}

	// ---------------------------------------------------------------------
	// Settings saved with the archive window

	final Map<String, String> getSettings() {
		final Map<String, String> settings = new LinkedHashMap<>();
		getters.forEach((name, getter) -> {
			final String value = getter.get();
			if (value != null) settings.put(name, value);
		});
		return settings;
	}

	final void setSettings(final Map<String, String> settings) {
		if (settings == null) {
			last = getSettings();
			return;
		}
		restoring = true;
		try {
			// In the order they were added, since some depend on earlier ones.
			setters.forEach((name, setter) -> {
				final String value = settings.get(name);
				if (value != null) setter.accept(value);
			});
		}
		finally {
			restoring = false;
		}
		last = getSettings();
		settingsRestored();
	}

	private Runnable unlessRestoring(final Runnable changed) {
		return () -> {
			if (restoring) return;
			changed.run();
			edited();
		};
	}

	/** Tells the pane which settings the user changed. */
	private void edited() {
		final Map<String, String> now = getSettings();
		final Map<String, String> changed = new LinkedHashMap<>();
		now.forEach((name, value) -> {
			if (last == null || !value.equals(last.get(name))) changed.put(name,
				value);
		});
		last = now;
		if (!changed.isEmpty()) pane.sectionEdited(getTitle(), changed);
	}

	protected CheckBox checkBox(final String name, final String text,
		final boolean selected, final Runnable onChange)
	{
		final CheckBox checkBox = new CheckBox(text);
		checkBox.setSelected(selected);
		final Runnable changed = unlessRestoring(onChange);
		checkBox.selectedProperty().addListener((ob, o, n) -> changed.run());
		getters.put(name, () -> String.valueOf(checkBox.isSelected()));
		setters.put(name, value -> checkBox.setSelected(Boolean.parseBoolean(
			value)));
		return checkBox;
	}

	/**
	 * Reads a setting that is no longer saved, from archives saved before it was
	 * replaced. Must be added before the controls that replace it.
	 */
	protected void oldSetting(final String name, final Consumer<String> setter) {
		setters.put(name, setter);
	}

	/** A field for a positive number. Anything else is undone. */
	protected TextField numberField(final String name, final double value,
		final Runnable onChange)
	{
		return numberField(name, value, n -> n > 0, onChange);
	}

	/** A field for a number that is {@code valid}. Anything else is undone. */
	protected TextField numberField(final String name, final double value,
		final DoublePredicate valid, final Runnable onChange)
	{
		final TextField field = new TextField(format(value));
		field.setPrefColumnCount(5);
		field.setMinWidth(50);
		field.setUserData(value);
		final Runnable changed = unlessRestoring(onChange);
		final Runnable commit = () -> {
			final double previous = number(field);
			try {
				final double next = Double.parseDouble(field.getText().trim());
				if (!Double.isInfinite(next) && valid.test(next)) field.setUserData(next);
			}
			catch (NumberFormatException e) {
				// Keep the previous value.
			}
			field.setText(format(number(field)));
			if (number(field) != previous) changed.run();
		};
		field.setOnAction(e -> commit.run());
		field.focusedProperty().addListener((ob, o, focused) -> {
			if (!focused) commit.run();
		});
		getters.put(name, () -> String.valueOf(number(field)));
		setters.put(name, text -> {
			field.setText(text);
			commit.run();
		});
		return field;
	}

	/** The current value of a {@link #numberField}. */
	protected static double number(final TextField field) {
		return (Double) field.getUserData();
	}

	private static String format(final double value) {
		return value == Math.rint(value) && value < 1e9 ? String.valueOf(
			(long) value) : String.valueOf(value);
	}

	protected ColorPicker colorPicker(final String name, final Color color,
		final Runnable onChange)
	{
		final ColorPicker picker = new ColorPicker(color);
		picker.getStyleClass().add("button");
		picker.setStyle("-fx-color-label-visible: false;");
		final Runnable changed = unlessRestoring(onChange);
		picker.valueProperty().addListener((ob, o, n) -> changed.run());
		getters.put(name, () -> picker.getValue().toString());
		setters.put(name, value -> {
			try {
				picker.setValue(Color.web(value));
			}
			catch (IllegalArgumentException e) {
				// Keep the default.
			}
		});
		return picker;
	}

	protected void choice(final String name, final ComboBox<String> comboBox,
		final Runnable onChange)
	{
		comboBox.setMaxWidth(Double.MAX_VALUE);
		comboBox.setMinWidth(60);
		final Runnable changed = unlessRestoring(onChange);
		comboBox.valueProperty().addListener((ob, o, n) -> changed.run());
		getters.put(name, comboBox::getValue);
		setters.put(name, value -> {
			if (comboBox.getItems().contains(value)) comboBox.setValue(value);
		});
	}

	// ---------------------------------------------------------------------
	// Layout

	protected static GridPane grid() {
		final GridPane grid = new GridPane();
		grid.setHgap(8);
		grid.setVgap(6);
		grid.setPadding(new Insets(6));
		final ColumnConstraints labels = new ColumnConstraints();
		labels.setMinWidth(Region.USE_PREF_SIZE);
		final ColumnConstraints controls = new ColumnConstraints();
		controls.setHgrow(Priority.ALWAYS);
		grid.getColumnConstraints().addAll(labels, controls);
		return grid;
	}

	protected static void row(final GridPane grid, final String label,
		final Node control)
	{
		grid.addRow(grid.getRowCount(), new Label(label), control);
	}

	protected static void wideRow(final GridPane grid, final Node control) {
		grid.add(control, 0, grid.getRowCount(), 2, 1);
	}
}
