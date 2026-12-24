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

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.function.Supplier;

import org.scijava.Context;
import org.scijava.ItemVisibility;
import org.scijava.command.DynamicCommand;
import org.scijava.command.Interactive;
import org.scijava.log.LogService;
import org.scijava.module.Module;
import org.scijava.module.ModuleItem;
import org.scijava.module.ModuleService;
import org.scijava.util.Types;
import org.scijava.widget.ChoiceWidget;
import org.scijava.widget.NumberWidget;

import org.kordamp.ikonli.material.Material;

import de.mpg.biochem.mars.fx.util.ActionUtils;
import de.mpg.biochem.mars.fx.util.ScrollPanes;
import javafx.application.Platform;
import javafx.beans.binding.Bindings;
import javafx.beans.binding.BooleanBinding;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.geometry.HPos;
import javafx.geometry.Insets;
import javafx.geometry.Orientation;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.RadioButton;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Slider;
import javafx.scene.control.Spinner;
import javafx.scene.control.SpinnerValueFactory;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleGroup;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.stage.Window;
import javafx.util.StringConverter;

/**
 * Shows the inputs of a command in a panel of a {@link CommandHost}, in place of
 * the Swing dialog that SciJava makes. The {@code groupLabel} and {@code group:}
 * styles, which make tabs in the Mars Swing dialogs, make outlined groups next to
 * each other.
 *
 * <p>An {@link Interactive} command stays open and works through the callbacks
 * of its buttons. Its preview is updated with every change and removed with
 * {@link Module#cancel()} when it is closed. Any other command runs once
 * when the user confirms. Nothing of the command runs on the JavaFX thread.
 */
public final class CommandPanel {

	// Rows in a group before another column is started.
	private static final int MAX_ROWS = 4;
	private static final double CONTROL_WIDTH = 80, TEXT_WIDTH = 110;

	// Only used on the JavaFX thread.
	private static final List<CommandPanel> OPEN = new ArrayList<>();

	private final Object view;
	private final DynamicCommand command;
	private final Window owner;
	private final CommandHost host;
	private final ExecutorService worker;

	// Show the values of the command in the controls.
	private final List<Runnable> updaters = new ArrayList<>();
	private boolean updating = false;
	private final AtomicInteger lastChange = new AtomicInteger();
	private volatile boolean closed = false;
	// True while the values are updated after a button was pressed.
	private boolean pressed;
	private final BooleanProperty busy = new SimpleBooleanProperty(false);

	private final BooleanProperty selecting = new SimpleBooleanProperty(false);

	// When the buttons and the preview can not be used.
	private final BooleanBinding unavailable;

	private final VBox content = new VBox(4);
	private final HBox bar = new HBox(8);
	private final Button collapse = new Button();
	private final FlowPane groups = new FlowPane(6, 10);
	private final ScrollPane settings = new SettingsPane(groups);
	// The label (or null) and the control of each row.
	private final Map<String, List<Node[]>> rows = new LinkedHashMap<>();
	private String lastGroup = "Settings";

	/**
	 * Opens the panel of a command, or shows its settings again if it is already
	 * open for the same view. Returns at once.
	 *
	 * @param owner owner of the windows with error messages.
	 * @param host shows the panel.
	 * @param title title of the panel.
	 * @param view what the command works on.
	 * @param context the context for the command.
	 * @param supplier makes the command.
	 * @param configure called before the command is initialized.
	 */
	public static <C extends DynamicCommand> void open(final Window owner,
		final CommandHost host, final String title, final Object view,
		final Context context, final Supplier<C> supplier,
		final Consumer<C> configure)
	{
		final Thread thread = new Thread(() -> {
			final C command = supplier.get();
			command.setContext(context);
			try {
				configure.accept(command);
				command.initialize();
				context.service(ModuleService.class).loadInputs(command);
			}
			catch (Exception e) {
				log(context, e);
				Platform.runLater(() -> showError(owner, e));
				return;
			}
			Platform.runLater(() -> {
				for (CommandPanel panel : OPEN)
					if (panel.view == view && panel.command.getClass() == command
						.getClass())
					{
						panel.setCollapsed(false);
						return;
					}
				new CommandPanel(owner, host, title, view, command).show();
			});
		}, "Mars command setup");
		thread.setDaemon(true);
		thread.start();
	}

	/**
	 * Shows the current values of a command in its panel, if it has one. For
	 * commands that change their own inputs. May be called from any thread.
	 */
	public static void refresh(final Module command) {
		Platform.runLater(() -> {
			for (CommandPanel panel : OPEN)
				if (panel.command == command) panel.update();
		});
	}

	/**
	 * Turns the buttons and the preview in the panel of a command off while the
	 * user selects a region for it. May be called from any thread.
	 */
	public static void setSelecting(final Module command,
		final boolean selecting)
	{
		Platform.runLater(() -> {
			for (CommandPanel panel : OPEN)
				if (panel.command == command) panel.selecting.set(selecting);
		});
	}

	/**
	 * Tells the commands with a panel for this view that it shows another record.
	 * Must be called on the JavaFX thread.
	 */
	public static void recordChanged(final Object view) {
		tell(view, ImageCommand::recordChanged);
	}

	/**
	 * Tells the commands with a panel for this view that another molecule of the
	 * same record is selected. Must be called on the JavaFX thread.
	 */
	public static void moleculeChanged(final Object view) {
		tell(view, ImageCommand::moleculeChanged);
	}

	private static void tell(final Object view,
		final Consumer<ImageCommand> change)
	{
		for (CommandPanel panel : OPEN)
			if (panel.view == view && panel.command instanceof ImageCommand)
				panel.worker.submit(() -> panel.runSafely(() -> {
					if (panel.closed) return;
					change.accept((ImageCommand) panel.command);
					Platform.runLater(panel::update);
				}));
	}

	private CommandPanel(final Window owner, final CommandHost host,
		final String title, final Object view, final DynamicCommand command)
	{
		this.owner = owner;
		this.host = host;
		this.view = view;
		this.command = command;
		worker = Executors.newSingleThreadExecutor(r -> {
			final Thread thread = new Thread(r, title);
			thread.setDaemon(true);
			return thread;
		});
		unavailable = busy.or(selecting).or(Bindings.not(host.readyProperty()));

		final Label name = new Label(title);
		name.setStyle("-fx-font-weight: bold;");
		collapse.setGraphic(ActionUtils.icon(Material.EXPAND_MORE, "1.1em"));
		collapse.setTooltip(new Tooltip("Hide or show the settings"));
		collapse.setOnAction(e -> setCollapsed(settings.isVisible()));
		final Region space = new Region();
		HBox.setHgrow(space, Priority.ALWAYS);
		bar.setAlignment(Pos.CENTER_LEFT);
		bar.getChildren().addAll(name, collapse, space);

		final List<Node> actions = new ArrayList<>();
		for (ModuleItem<?> item : command.getInfo().inputs())
			addItem(item, actions);
		addButtons(actions);
		rows.forEach((group, nodes) -> groups.getChildren().add(new GroupBox(group,
			createGrid(nodes))));
		update();

		settings.disableProperty().bind(Bindings.not(host.readyProperty()));
		VBox.setVgrow(settings, Priority.ALWAYS);
		content.setPadding(new Insets(4, 8, 4, 8));
		content.getChildren().addAll(bar, settings);
	}

	/** Scrolls if there is not enough room for all rows of groups. */
	private static class SettingsPane extends ScrollPane {

		private final FlowPane groups;

		SettingsPane(final FlowPane groups) {
			super(groups);
			this.groups = groups;
			groups.setPadding(new Insets(2));
			ScrollPanes.disableCache(this);
			setFitToWidth(true);
			setMinHeight(0);
			setStyle("-fx-background-color: transparent; -fx-padding: 0;");
		}

		@Override
		public Orientation getContentBias() {
			return Orientation.HORIZONTAL;
		}

		@Override
		protected double computePrefHeight(final double width) {
			return groups.prefHeight(width < 0 ? getWidth() : width) + 2;
		}
	}

	private void show() {
		OPEN.add(this);
		host.showPanel(content, this::closed);
		if (!closed && command instanceof RegionCommand) worker.submit(
			() -> runSafely(() -> {
				final RegionCommand regionCommand = (RegionCommand) command;
				if (!regionCommand.isRegionSelected()) regionCommand.selectRegion();
			}));
	}

	private void closed() {
		if (closed) return;
		closed = true;
		OPEN.remove(this);
		// After anything that is still running, which may add the preview again.
		worker.execute(() -> {
			// Also without using them, for when it is opened again.
			if (isInteractive()) command.context().service(ModuleService.class)
				.saveInputs(command);
			command.cancel();
		});
		worker.shutdown();
	}

	private boolean isInteractive() {
		return command instanceof Interactive;
	}

	/** Leaves only the bar with the buttons. */
	private void setCollapsed(final boolean collapsed) {
		if (settings.isVisible() != collapsed) return;
		settings.setVisible(!collapsed);
		settings.setManaged(!collapsed);
		content.setMaxHeight(collapsed ? Region.USE_PREF_SIZE
			: Region.USE_COMPUTED_SIZE);
		collapse.setGraphic(ActionUtils.icon(collapsed ? Material.EXPAND_LESS
			: Material.EXPAND_MORE, "1.1em"));
		host.fitPanel(content);
	}

	private void addButtons(final List<Node> actions) {
		final Button close = new Button(isInteractive() ? "Close" : "Cancel");
		close.setOnAction(e -> host.closePanel(content));
		if (!isInteractive()) {
			final Button run = new Button("OK");
			run.disableProperty().bind(unavailable);
			run.setOnAction(e -> {
				worker.submit(() -> runSafely(command::run));
				host.closePanel(content);
			});
			actions.add(run);
		}
		bar.getChildren().addAll(actions);
		bar.getChildren().add(close);
	}

	// ---------------------------------------------------------------------
	// Running the command

	private interface Action {

		void run() throws Exception;
	}

	private void runSafely(final Action action) {
		try {
			action.run();
		}
		catch (Throwable e) {
			log(command.context(), e);
			// It may have been moved to another window.
			Platform.runLater(() -> showError(content.getScene() == null ? owner
				: content.getScene().getWindow(), e));
		}
	}

	/**
	 * Commands throw an {@link IllegalStateException} to tell the user what is
	 * missing. The error window shows that, so it is no error for the console.
	 */
	private static void log(final Context context, final Throwable error) {
		final LogService log = context.service(LogService.class);
		if (isExplanation(getCause(error))) log.debug(error);
		else log.error(error);
	}

	private static void showError(final Window owner, final Throwable error) {
		final Throwable cause = getCause(error);
		new RoverErrorDialog(owner, isExplanation(cause) ? cause.getMessage()
			: "The command did not finish normally: " + cause).show();
	}

	private static boolean isExplanation(final Throwable cause) {
		return cause instanceof IllegalStateException && cause
			.getMessage() != null;
	}

	private static Throwable getCause(final Throwable error) {
		Throwable cause = error;
		while (cause.getCause() != null)
			cause = cause.getCause();
		return cause;
	}

	/** Called when the user changed a value. */
	private void set(final ModuleItem<?> item, final Object value) {
		if (updating || value == null || value.equals(item.getValue(command)))
			return;
		command.setInput(item.getName(), value);
		final int change = lastChange.incrementAndGet();
		worker.submit(() -> runSafely(() -> {
			if (closed) return;
			item.callback(command);
			Platform.runLater(this::update);
			// Only for the last of several quick changes.
			if (isInteractive() && change == lastChange.get()) command.preview();
		}));
	}

	private void press(final ModuleItem<?> item) {
		busy.set(true);
		worker.submit(() -> {
			runSafely(() -> item.callback(command));
			Platform.runLater(() -> {
				busy.set(false);
				pressed = true;
				try {
					update();
				}
				finally {
					pressed = false;
				}
			});
		});
	}

	private void update() {
		updating = true;
		try {
			updaters.forEach(Runnable::run);
		}
		finally {
			updating = false;
		}
	}

	// ---------------------------------------------------------------------
	// Controls

	private void addItem(final ModuleItem<?> item, final List<Node> actions) {
		final String style = item.getWidgetStyle() == null ? "" : item
			.getWidgetStyle();
		final Class<?> type = Types.box(item.getType());

		if (item.getVisibility() == ItemVisibility.MESSAGE) {
			final String text = String.valueOf(item.getValue(command));
			if (style.contains("groupLabel")) lastGroup = text;
			// Images are too high for a panel.
			else if (!style.startsWith("image")) addRow(style, null, message(item));
			return;
		}

		if (org.scijava.widget.Button.class.isAssignableFrom(type)) {
			final Button button = new Button(getLabel(item));
			button.disableProperty().bind(unavailable);
			button.setOnAction(e -> press(item));
			addTooltip(item, button);
			if (style.contains("group:")) addRow(style, null, button);
			else actions.add(button);
			return;
		}

		final Region control;
		if (type == Boolean.class) control = checkBox(item);
		else if (Number.class.isAssignableFrom(type)) control = number(item, type,
			style);
		else if (type == String.class) control = item.getChoices() != null && !item
			.getChoices().isEmpty() ? choice(item, style) : text(item);
		else return; // Services and the like.
		addTooltip(item, control);

		// Only the preview has this visibility. It belongs to all groups.
		if (item.getVisibility() == ItemVisibility.INVISIBLE &&
			control instanceof CheckBox)
		{
			((CheckBox) control).setText(getLabel(item));
			control.disableProperty().bind(selecting.or(Bindings.not(host
				.readyProperty())));
			bar.getChildren().add(control);
		}
		else addRow(style, getLabel(item), control);
	}

	private static String getLabel(final ModuleItem<?> item) {
		final String label = item.getLabel();
		if (label != null && !label.trim().isEmpty()) return label.trim();
		final String name = item.getName();
		return Character.toUpperCase(name.charAt(0)) + name.substring(1);
	}

	private static void addTooltip(final ModuleItem<?> item,
		final Region control)
	{
		final String description = item.getDescription();
		if (description != null && !description.isEmpty()) Tooltip.install(control,
			new Tooltip(description));
	}

	private String getGroup(final String style) {
		for (String part : style.split(","))
			if (part.trim().startsWith("group:")) return part.trim().substring(
				"group:".length()).trim();
		return lastGroup;
	}

	/** Fills a column with up to {@link #MAX_ROWS} rows, then the next one. */
	private static GridPane createGrid(final List<Node[]> rows) {
		final GridPane grid = new GridPane();
		grid.setHgap(8);
		grid.setVgap(11);
		for (int i = 0; i < rows.size(); i++) {
			final Node label = rows.get(i)[0], control = rows.get(i)[1];
			final int column = 2 * (i / MAX_ROWS), row = i % MAX_ROWS;
			final Insets margin = new Insets(0, 0, 0, column == 0 ? 0 : 18);
			if (label == null) {
				grid.add(control, column, row, 2, 1);
				GridPane.setMargin(control, margin);
			}
			else {
				grid.add(label, column, row);
				GridPane.setMargin(label, margin);
				GridPane.setHalignment(label, HPos.RIGHT);
				grid.add(control, column + 1, row);
			}
		}
		return grid;
	}

	private void addRow(final String style, final String label,
		final Node control)
	{
		final Label name = label == null ? null : new Label(label);
		if (name != null) {
			name.setLabelFor(control);
			name.setMinWidth(Region.USE_PREF_SIZE);
		}
		rows.computeIfAbsent(getGroup(style), k -> new ArrayList<>()).add(
			new Node[] { name, control });
	}

	private Node message(final ModuleItem<?> item) {
		final Label label = new Label();
		label.setWrapText(true);
		label.setPrefWidth(200);
		label.setMinHeight(Region.USE_PREF_SIZE);
		updaters.add(() -> {
			final Object value = item.getValue(command);
			final String text = value == null ? "" : value.toString();
			label.setText(text);
			label.setVisible(!text.isEmpty());
			label.setManaged(!text.isEmpty());
		});
		return label;
	}

	private CheckBox checkBox(final ModuleItem<?> item) {
		final CheckBox checkBox = new CheckBox();
		checkBox.selectedProperty().addListener((ob, o, n) -> set(item, n));
		updaters.add(() -> checkBox.setSelected(Boolean.TRUE.equals(item.getValue(
			command))));
		return checkBox;
	}

	private TextField text(final ModuleItem<?> item) {
		final TextField field = new TextField();
		field.setPrefWidth(TEXT_WIDTH);
		field.setPromptText(item.getDescription());
		field.textProperty().addListener((ob, o, n) -> set(item, n));
		updaters.add(() -> {
			final Object value = item.getValue(command);
			final String text = value == null ? "" : value.toString();
			// Setting the same text would move the cursor.
			if (!text.equals(field.getText())) field.setText(text);
		});
		return field;
	}

	private Region choice(final ModuleItem<?> item, final String style) {
		final List<String> choices = new ArrayList<>();
		for (Object choice : item.getChoices())
			choices.add(choice.toString());
		if (!choices.contains(item.getValue(command))) command.setInput(item
			.getName(), choices.get(0));

		if (style.startsWith(ChoiceWidget.RADIO_BUTTON_HORIZONTAL_STYLE) || style
			.startsWith(ChoiceWidget.RADIO_BUTTON_VERTICAL_STYLE))
		{
			final ToggleGroup group = new ToggleGroup();
			final Pane box = style.startsWith(
				ChoiceWidget.RADIO_BUTTON_VERTICAL_STYLE) ? new VBox(6) : new HBox(12);
			for (String choice : choices) {
				final RadioButton button = new RadioButton(choice);
				button.setToggleGroup(group);
				button.selectedProperty().addListener((ob, o, n) -> {
					if (n) set(item, choice);
				});
				updaters.add(() -> {
					if (choice.equals(item.getValue(command))) button.setSelected(true);
				});
				box.getChildren().add(button);
			}
			return box;
		}

		final ComboBox<String> comboBox = new ComboBox<>();
		comboBox.getItems().addAll(choices);
		comboBox.setPrefWidth(TEXT_WIDTH);
		comboBox.valueProperty().addListener((ob, o, n) -> set(item, n));
		updaters.add(() -> {
			// The command may have changed the choices.
			final List<String> current = new ArrayList<>();
			for (Object choice : command.getInfo().getInput(item.getName())
				.getChoices())
				current.add(choice.toString());
			if (!current.equals(comboBox.getItems())) comboBox.getItems().setAll(
				current);
			comboBox.setValue((String) item.getValue(command));
		});
		return comboBox;
	}

	private Region number(final ModuleItem<?> item, final Class<?> type,
		final String style)
	{
		final boolean whole = type != Double.class && type != Float.class;
		final double limit = type == Integer.class ? Integer.MAX_VALUE : 1e15;
		final double min = toDouble(item.getMinimumValue(), -limit);
		final double max = toDouble(item.getMaximumValue(), limit);
		final double step = toDouble(item.getStepSize(), 1);

		final SpinnerValueFactory.DoubleSpinnerValueFactory factory =
			new SpinnerValueFactory.DoubleSpinnerValueFactory(min, max, Math.max(min,
				0), step);
		factory.setConverter(new StringConverter<Double>() {

			@Override
			public String toString(final Double value) {
				if (value == null) return "";
				return value == Math.rint(value) && Math.abs(value) <= 1e15 ? String
					.valueOf(value.longValue()) : String.valueOf(Math.round(value *
						1e6) / 1e6);
			}

			@Override
			public Double fromString(final String text) {
				try {
					final double value = Double.parseDouble(text.trim().replace(',',
						'.'));
					if (!Double.isNaN(value) && !Double.isInfinite(value)) return Math
						.max(min, Math.min(max, whole ? Math.rint(value) : value));
				}
				catch (NumberFormatException e) {
					// Keep the previous value.
				}
				return factory.getValue();
			}
		});
		final Spinner<Double> spinner = new Spinner<>(factory);
		spinner.setEditable(true);
		spinner.setPrefWidth(CONTROL_WIDTH);
		spinner.setMinWidth(CONTROL_WIDTH);
		// Typed text counts as soon as it is a number, not only after Enter.
		spinner.getEditor().textProperty().addListener((ob, o, n) -> {
			if (updating) return;
			try {
				final double value = Double.parseDouble(n.trim().replace(',', '.'));
				if (value >= min && value <= max && (!whole || value == Math.rint(
					value))) set(item, toType(value, type));
			}
			catch (NumberFormatException e) {
				// Not finished.
			}
		});
		spinner.focusedProperty().addListener((ob, o, focused) -> {
			if (!focused) commit(spinner);
		});
		factory.valueProperty().addListener((ob, o, n) -> {
			if (n != null) set(item, toType(n, type));
		});
		updaters.add(() -> {
			final double value = toDouble(item.getValue(command), 0);
			// Not while the user is typing, unless a button may have changed it.
			if (!pressed && spinner.getEditor().isFocused() && factory
				.getValue() != null) return;
			factory.setValue(value);
			// The text typed last may not be the value of the factory yet.
			if (pressed) spinner.getEditor().setText(factory.getConverter().toString(
				factory.getValue()));
		});
		if (!style.contains(NumberWidget.SLIDER_STYLE)) return spinner;

		final Slider slider = new Slider(min, max, min);
		slider.setBlockIncrement(step);
		slider.valueProperty().addListener((ob, o, n) -> {
			if (updating) return;
			factory.setValue(Math.round(n.doubleValue() / step) * step);
		});
		updaters.add(() -> {
			if (!slider.isValueChanging()) slider.setValue(toDouble(item.getValue(
				command), min));
		});
		slider.setPrefWidth(55);
		final HBox box = new HBox(6, slider, spinner);
		box.setAlignment(Pos.CENTER_LEFT);
		return box;
	}

	/** Uses the typed text, or shows the previous value if it is no number. */
	static void commit(final Spinner<Double> spinner) {
		final SpinnerValueFactory<Double> factory = spinner.getValueFactory();
		final Double value = factory.getConverter().fromString(spinner.getEditor()
			.getText());
		factory.setValue(value);
		spinner.getEditor().setText(factory.getConverter().toString(value));
	}

	private static double toDouble(final Object value, final double missing) {
		return value instanceof Number ? ((Number) value).doubleValue() : missing;
	}

	private static Object toType(final double value, final Class<?> type) {
		if (type == Integer.class) return (int) Math.rint(value);
		if (type == Long.class) return (long) Math.rint(value);
		if (type == Float.class) return (float) value;
		return value;
	}
}
