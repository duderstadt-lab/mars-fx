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

import java.net.URL;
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
import de.mpg.biochem.mars.fx.util.MarsThemeManager;
import javafx.application.Platform;
import javafx.beans.binding.Bindings;
import javafx.beans.binding.BooleanBinding;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.geometry.HPos;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.geometry.Rectangle2D;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.RadioButton;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Slider;
import javafx.scene.control.Spinner;
import javafx.scene.control.SpinnerValueFactory;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleGroup;
import javafx.scene.control.Tooltip;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.stage.Screen;
import javafx.stage.Stage;
import javafx.stage.Window;
import javafx.util.StringConverter;

/**
 * Shows the inputs of a command in a JavaFX window, or in a panel of a
 * {@link CommandHost}, in place of the Swing dialog that SciJava makes. The {@code group:} and {@code groupLabel} styles
 * make tabs, as in the Mars Swing dialogs.
 *
 * <p>An {@link Interactive} command stays open and works through the callbacks
 * of its buttons. Its preview is updated with every change and removed with
 * {@link Module#cancel()} when it is closed. Any other command runs once
 * when the user confirms. Nothing of the command runs on the JavaFX thread.
 */
public final class CommandDialog {

	private static final double PANEL_WIDTH = 450;

	// Only used on the JavaFX thread.
	private static final List<CommandDialog> OPEN = new ArrayList<>();

	private final Object view;
	private final DynamicCommand command;
	private final Window owner;
	// One of them is null.
	private final Stage stage;
	private final CommandHost host;
	private final ExecutorService worker;

	// Show the values of the command in the controls.
	private final List<Runnable> updaters = new ArrayList<>();
	private boolean updating = false;
	private final AtomicInteger lastChange = new AtomicInteger();
	private volatile boolean closed = false;
	private final BooleanProperty busy = new SimpleBooleanProperty(false);

	private final BooleanProperty selecting = new SimpleBooleanProperty(false);

	// When the buttons and the preview can not be used.
	private final BooleanBinding unavailable;

	private final VBox content = new VBox(10);
	private final Map<String, GridPane> tabs = new LinkedHashMap<>();
	private TabPane tabPane;
	private GridPane mainGrid;
	private final HBox bottomBar = new HBox(8);
	private final Button collapse = new Button();

	/**
	 * Opens the window of a command, or brings it to the front if it is already
	 * open for the same view. Returns at once.
	 *
	 * @param owner the window stays above this one and closes with it. Null for
	 *          a window on its own.
	 * @param view what the command works on.
	 * @param context the context for the command.
	 * @param supplier makes the command.
	 * @param configure called before the command is initialized.
	 */
	public static <C extends DynamicCommand> void open(final Window owner,
		final Object view, final Context context, final Supplier<C> supplier,
		final Consumer<C> configure)
	{
		open(owner, null, view, context, supplier, configure);
	}

	/**
	 * Same as {@link #open(Window, Object, Context, Supplier, Consumer)}, in a
	 * panel.
	 *
	 * @param owner owner of the windows with error messages.
	 * @param host shows the panel. Null for a window.
	 */
	public static <C extends DynamicCommand> void open(final Window owner,
		final CommandHost host, final Object view, final Context context,
		final Supplier<C> supplier, final Consumer<C> configure)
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
				context.service(LogService.class).error(e);
				Platform.runLater(() -> showError(owner, e));
				return;
			}
			Platform.runLater(() -> {
				for (CommandDialog dialog : OPEN)
					if (dialog.view == view && dialog.command.getClass() == command
						.getClass())
					{
						dialog.toFront();
						return;
					}
				new CommandDialog(owner, host, view, command).show();
			});
		}, "Mars command setup");
		thread.setDaemon(true);
		thread.start();
	}

	/**
	 * Shows the current values of a command in its window, if it has one. For
	 * commands that change their own inputs. May be called from any thread.
	 */
	public static void refresh(final Module command) {
		Platform.runLater(() -> {
			for (CommandDialog dialog : OPEN)
				if (dialog.command == command) dialog.update();
		});
	}

	/**
	 * Turns the buttons and the preview in the window of a command off while the
	 * user selects a region for it. May be called from any thread.
	 */
	public static void setSelecting(final Module command,
		final boolean selecting)
	{
		Platform.runLater(() -> {
			for (CommandDialog dialog : OPEN)
				if (dialog.command == command) dialog.selecting.set(selecting);
		});
	}

	/**
	 * Tells the commands with a panel for this view that it shows another record.
	 * Must be called on the JavaFX thread.
	 */
	public static void recordChanged(final Object view) {
		for (CommandDialog dialog : OPEN)
			if (dialog.view == view && dialog.host != null &&
				dialog.command instanceof RegionCommand) dialog.worker.submit(
					() -> dialog.runSafely(() -> {
						if (dialog.closed) return;
						((RegionCommand) dialog.command).recordChanged();
						Platform.runLater(dialog::update);
					}));
	}

	private CommandDialog(final Window owner, final CommandHost host,
		final Object view, final DynamicCommand command)
	{
		this.owner = owner;
		this.host = host;
		this.view = view;
		this.command = command;
		final String title = command.getInfo().getTitle();
		worker = Executors.newSingleThreadExecutor(r -> {
			final Thread thread = new Thread(r, title);
			thread.setDaemon(true);
			return thread;
		});

		unavailable = host == null ? busy.or(selecting) : busy.or(selecting).or(
			Bindings.not(host.readyProperty()));

		bottomBar.setAlignment(Pos.CENTER_LEFT);
		if (host != null) addPanelTitle(title);
		final List<Node> actions = new ArrayList<>();
		for (ModuleItem<?> item : command.getInfo().inputs())
			addItem(item, actions);
		addButtons(actions);
		update();

		if (host != null) {
			stage = null;
			content.setSpacing(4);
			content.setPadding(new Insets(4, 8, 4, 8));
			content.getChildren().add(0, bottomBar);
			if (tabPane != null) {
				VBox.setVgrow(tabPane, Priority.ALWAYS);
				tabPane.disableProperty().bind(Bindings.not(host.readyProperty()));
			}
			return;
		}

		content.setPadding(new Insets(10));
		content.getChildren().add(bottomBar);
		if (tabPane != null) VBox.setVgrow(tabPane, Priority.ALWAYS);

		final Scene scene = new Scene(content);
		MarsThemeManager.applyTheme(scene);
		stage = new Stage();
		if (owner != null) stage.initOwner(owner);
		stage.setTitle(title);
		stage.setScene(scene);
		// Also when the owner is closed.
		stage.setOnHidden(e -> closed());
	}

	private void toFront() {
		if (stage != null) {
			stage.setIconified(false);
			stage.toFront();
			stage.requestFocus();
		}
		else setCollapsed(false);
	}

	private void close() {
		if (stage != null) stage.close();
		else host.closePanel(content);
	}

	private Window getWindow() {
		return stage != null && !closed ? stage : owner;
	}

	private void show() {
		OPEN.add(this);
		if (stage == null) {
			host.showPanel(content, this::closed);
			if (closed) return;
		}
		else {
			stage.show();
			stage.setMinWidth(stage.getWidth());
			stage.setMinHeight(stage.getHeight());
		}
		if (command instanceof RegionCommand) {
			if (stage != null) moveAside();
			worker.submit(() -> runSafely(() -> ((RegionCommand) command)
				.selectRegion()));
		}
	}

	/** Moves the window to the right of its owner, where it hides less of it. */
	private void moveAside() {
		if (owner == null) return;
		final List<Screen> screens = Screen.getScreensForRectangle(owner.getX() +
			owner.getWidth() / 2, owner.getY() + owner.getHeight() / 2, 1, 1);
		final Rectangle2D screen = (screens.isEmpty() ? Screen.getPrimary()
			: screens.get(0)).getVisualBounds();
		stage.setX(Math.max(screen.getMinX(), Math.min(owner.getX() + owner
			.getWidth(), screen.getMaxX() - stage.getWidth())));
	}

	private void closed() {
		if (closed) return;
		closed = true;
		OPEN.remove(this);
		// After anything that is still running, which may add the preview again.
		worker.execute(command::cancel);
		worker.shutdown();
	}

	private boolean isInteractive() {
		return command instanceof Interactive;
	}

	private static Region createSpace() {
		final Region space = new Region();
		HBox.setHgrow(space, Priority.ALWAYS);
		return space;
	}

	private void addPanelTitle(final String title) {
		final Label label = new Label(title);
		label.setStyle("-fx-font-weight: bold;");
		collapse.setGraphic(ActionUtils.icon(Material.EXPAND_MORE, "1.1em"));
		collapse.setTooltip(new Tooltip("Hide or show the settings"));
		collapse.setOnAction(e -> setCollapsed(tabPane != null && tabPane
			.isVisible()));
		bottomBar.getChildren().addAll(label, collapse, createSpace());
	}

	/** Leaves only the bar with the buttons of a panel. */
	private void setCollapsed(final boolean collapsed) {
		if (tabPane == null || tabPane.isVisible() != collapsed) return;
		tabPane.setVisible(!collapsed);
		tabPane.setManaged(!collapsed);
		content.setMaxHeight(collapsed ? Region.USE_PREF_SIZE
			: Region.USE_COMPUTED_SIZE);
		collapse.setGraphic(ActionUtils.icon(collapsed ? Material.EXPAND_LESS
			: Material.EXPAND_MORE, "1.1em"));
		host.fitPanel(content);
	}

	private void addButtons(final List<Node> actions) {
		if (host == null) bottomBar.getChildren().add(createSpace());

		final Button close = new Button(isInteractive() ? "Close" : "Cancel");
		close.setCancelButton(host == null);
		close.setOnAction(e -> close());
		if (!isInteractive()) {
			final Button run = new Button("OK");
			run.setDefaultButton(true);
			run.setOnAction(e -> {
				worker.submit(() -> runSafely(command::run));
				close();
			});
			actions.add(run);
		}
		bottomBar.getChildren().addAll(actions);
		bottomBar.getChildren().add(close);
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
			command.context().service(LogService.class).error(e);
			Platform.runLater(() -> showError(getWindow(), e));
		}
	}

	private static void showError(final Window owner, final Throwable error) {
		Throwable cause = error;
		while (cause.getCause() != null)
			cause = cause.getCause();
		final String message = cause.getMessage();
		new RoverErrorDialog(owner, cause instanceof IllegalStateException &&
			message != null ? message : "The command did not finish normally: " +
				cause).show();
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
				update();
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
			if (style.contains("groupLabel")) {
				getTab(text);
				return;
			}
			final boolean image = style.startsWith("image");
			// Too high for a panel.
			if (image && host != null) return;
			final Node node = image ? image(text) : message(item);
			if (node != null) addRow(style, null, node);
			return;
		}

		if (org.scijava.widget.Button.class.isAssignableFrom(type)) {
			final Button button = new Button(getLabel(item));
			button.disableProperty().bind(unavailable);
			button.setOnAction(e -> press(item));
			addTooltip(item, button);
			if (tabPane != null && !getGroup(style).isEmpty()) addRow(style, null,
				button);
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

		// Only the preview has this visibility. It belongs to all tabs.
		if (item.getVisibility() == ItemVisibility.INVISIBLE &&
			control instanceof CheckBox)
		{
			((CheckBox) control).setText(getLabel(item));
			control.disableProperty().bind(host == null ? selecting : selecting.or(
				Bindings.not(host.readyProperty())));
			bottomBar.getChildren().add(control);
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

	private static String getGroup(final String style) {
		for (String part : style.split(","))
			if (part.trim().startsWith("group:")) return part.trim().substring(
				"group:".length()).trim();
		return "";
	}

	private GridPane getTab(final String name) {
		if (tabPane == null) {
			tabPane = new TabPane();
			tabPane.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
			content.getChildren().add(tabPane);
		}
		return tabs.computeIfAbsent(name, k -> {
			final GridPane grid = createGrid();
			grid.setPadding(new Insets(12));
			tabPane.getTabs().add(new Tab(name, host == null ? grid : scroll(grid)));
			return grid;
		});
	}

	/** Keeps the settings as narrow as in a window, in the center of a panel. */
	private static ScrollPane scroll(final GridPane grid) {
		grid.setMaxWidth(PANEL_WIDTH);
		final ScrollPane scrollPane = new ScrollPane(new StackPane(grid));
		scrollPane.setFitToWidth(true);
		scrollPane.setStyle(
			"-fx-background-color: transparent; -fx-background: transparent;");
		return scrollPane;
	}

	private static GridPane createGrid() {
		final GridPane grid = new GridPane();
		grid.setHgap(10);
		grid.setVgap(8);
		final ColumnConstraints labels = new ColumnConstraints();
		labels.setMinWidth(Region.USE_PREF_SIZE);
		labels.setHalignment(HPos.RIGHT);
		final ColumnConstraints controls = new ColumnConstraints();
		controls.setHgrow(Priority.ALWAYS);
		controls.setMinWidth(200);
		grid.getColumnConstraints().addAll(labels, controls);
		return grid;
	}

	private void addRow(final String style, final String label,
		final Node control)
	{
		final String group = getGroup(style);
		final GridPane grid;
		if (tabPane != null && !group.isEmpty()) grid = getTab(group);
		else {
			if (mainGrid == null) {
				mainGrid = createGrid();
				content.getChildren().add(mainGrid);
			}
			grid = mainGrid;
		}
		final int row = grid.getRowCount();
		if (label == null) {
			grid.add(control, 0, row, 2, 1);
			GridPane.setHalignment(control, HPos.CENTER);
		}
		else {
			final Label name = new Label(label);
			name.setLabelFor(control);
			grid.add(name, 0, row);
			grid.add(control, 1, row);
		}
	}

	private Node message(final ModuleItem<?> item) {
		final Label label = new Label();
		label.setWrapText(true);
		updaters.add(() -> {
			final Object value = item.getValue(command);
			final String text = value == null ? "" : value.toString();
			label.setText(text);
			label.setVisible(!text.isEmpty());
			label.setManaged(!text.isEmpty());
		});
		return label;
	}

	private static Node image(final String name) {
		// In mars-core, at twice the size it is shown.
		final URL url = Module.class.getClassLoader().getResource("2x/" + name);
		final URL resource = url != null ? url : CommandDialog.class.getResource(
			"/2x/" + name);
		if (resource == null) return null;
		final Image image = new Image(resource.toExternalForm());
		final ImageView view = new ImageView(image);
		view.setPreserveRatio(true);
		view.setFitWidth(image.getWidth() / 2);
		return view;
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
			final HBox box = new HBox(12);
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
		comboBox.setMaxWidth(Double.MAX_VALUE);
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
		spinner.setMaxWidth(Double.MAX_VALUE);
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
			// Not while the user is typing.
			if (!spinner.getEditor().isFocused() || factory
				.getValue() == null) factory.setValue(value);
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
		spinner.setPrefWidth(90);
		spinner.setMinWidth(80);
		HBox.setHgrow(slider, Priority.ALWAYS);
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
