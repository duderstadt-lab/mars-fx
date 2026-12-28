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

package de.mpg.biochem.mars.fx.molecule.dashboardTab;

import static org.kordamp.ikonli.fontawesome.FontAwesome.COG;
import static org.kordamp.ikonli.fontawesome.FontAwesome.INFO_CIRCLE;
import static org.kordamp.ikonli.octicons.Octicons.CODE_16;

import java.math.BigDecimal;
import java.math.MathContext;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.function.Supplier;

import org.controlsfx.control.PopOver;

import de.mpg.biochem.mars.fx.dashboard.AbstractDashboard;
import de.mpg.biochem.mars.fx.dashboard.AbstractDashboardWidget;
import de.mpg.biochem.mars.fx.dashboard.ScriptTemplates;
import de.mpg.biochem.mars.fx.dashboard.WidgetLanguage;
import de.mpg.biochem.mars.fx.event.AddDocumentEvent;
import de.mpg.biochem.mars.fx.event.DashboardChangedEvent;
import de.mpg.biochem.mars.fx.plot.tools.MarsNumericAxis;
import de.mpg.biochem.mars.fx.util.ActionUtils;
import de.mpg.biochem.mars.metadata.MarsMetadata;
import de.mpg.biochem.mars.molecule.Molecule;
import de.mpg.biochem.mars.molecule.MoleculeArchive;
import de.mpg.biochem.mars.molecule.MoleculeArchiveIndex;
import de.mpg.biochem.mars.molecule.MoleculeArchiveProperties;
import io.fair_acc.chartfx.XYChart;
import io.fair_acc.chartfx.axes.AxisLabelOverlapPolicy;
import io.fair_acc.chartfx.axes.spi.CategoryAxis;
import io.fair_acc.chartfx.axes.spi.DefaultNumericAxis;
import io.fair_acc.chartfx.renderer.ErrorStyle;
import io.fair_acc.chartfx.renderer.LineStyle;
import io.fair_acc.chartfx.renderer.Renderer;
import io.fair_acc.chartfx.renderer.spi.ErrorDataSetRenderer;
import io.fair_acc.dataset.DataSet;
import javafx.application.Platform;
import javafx.beans.binding.Bindings;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonBase;
import javafx.scene.control.ComboBox;
import javafx.scene.control.ContentDisplay;
import javafx.scene.control.Label;
import javafx.scene.control.MenuButton;
import javafx.scene.control.MenuItem;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.AnchorPane;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.util.StringConverter;

/**
 * A chart of an archive that needs no script. The settings select what it
 * shows and an info panel explains it. The same chart can be opened as Python script.
 *
 * @author Karl Duderstadt
 */
public abstract class AbstractChartWidget extends AbstractDashboardWidget
	implements MoleculeArchiveDashboardWidget
{

	/** More groups can't be told apart. */
	protected static final int MAX_GROUPS = 10;

	protected static final String[] COLORS = { "#4e79a7", "#f28e2b", "#59a14f",
		"#e15759", "#b07aa1", "#76b7b2", "#edc948", "#ff9da7", "#9c755f",
		"#8f8f8f" };

	private static final double SETTINGS_WIDTH = 330;

	private static final String ALL_MOLECULES = "All molecules";
	private static final String WHOLE_TRACKS = "Whole tracks";

	/** Reads the menus and the archive and returns what shows the result. */
	protected interface Result {

		/** Called on the JavaFX thread. */
		void show();
	}

	/** One of the menus in the settings. */
	protected final class Choice {

		private final ComboBox<String> box = new ComboBox<>();
		private final Supplier<List<String>> options;
		private volatile String value;

		private Choice(final Supplier<List<String>> options,
			final Function<List<String>, String> initial)
		{
			this.options = options;
			final List<String> items = archive == null ? List.of() : options.get();
			box.getItems().setAll(items);
			set(items.isEmpty() ? "" : initial.apply(items));
			box.setMaxWidth(Double.MAX_VALUE);
			box.setPrefWidth(SETTINGS_WIDTH);
			// The names of columns are often longer than the menu.
			final Tooltip tooltip = new Tooltip();
			tooltip.textProperty().bind(box.valueProperty());
			box.setTooltip(tooltip);
			// Parameters and tags can be added at any time.
			box.setOnShowing(e -> update());
			box.valueProperty().addListener((observable, oldValue, newValue) -> {
				if (updating || newValue == null || newValue.equals(value)) return;
				value = newValue;
				rerun();
			});
		}

		String get() {
			return value;
		}

		/** Also a name the archive doesn't have, for example of a rover file. */
		private void set(final String newValue) {
			updating = true;
			if (!box.getItems().contains(newValue)) box.getItems().add(newValue);
			value = newValue;
			box.setValue(newValue);
			updating = false;
		}

		private void update() {
			if (archive == null) return;
			final List<String> items = options.get();
			if (!items.contains(value)) items.add(value);
			if (items.equals(box.getItems())) return;
			updating = true;
			box.getItems().setAll(items);
			box.setValue(value);
			updating = false;
		}
	}

	protected MoleculeArchive<Molecule, MarsMetadata, MoleculeArchiveProperties<Molecule, MarsMetadata>, MoleculeArchiveIndex<Molecule, MarsMetadata>> archive;

	protected XYChart chart;
	private final Map<String, Choice> choices = new LinkedHashMap<>();
	private final VBox menus = new VBox(12);
	private final PopOver settings = new PopOver();
	private final PopOver info = new PopOver();
	private final Label descriptionLabel = new Label();
	private final Label messageLabel = new Label();
	private final Label noteLabel = new Label();
	private boolean updating;
	private Choice tag;
	private Choice region;

	@Override
	public void initialize() {
		super.initialize();

		messageLabel.setWrapText(true);
		messageLabel.setPadding(new Insets(10));
		messageLabel.setMouseTransparent(true);
		noteLabel.setPadding(new Insets(0, 10, 5, 10));
		noteLabel.setWrapText(true);
		noteLabel.setMinHeight(Region.USE_PREF_SIZE);
		noteLabel.setVisible(false);
		noteLabel.managedProperty().bind(noteLabel.visibleProperty());

		chart = createChart();
		chart.setAnimated(false);
		chart.setLegendVisible(false);
		// A hidden legend with many tracks makes the chart higher than the widget.
		final Node legend = chart.getLegend().getNode();
		legend.managedProperty().bind(legend.visibleProperty());
		chart.getGridRenderer().getHorizontalMajorGrid().setVisible(false);
		chart.getGridRenderer().getVerticalMajorGrid().setVisible(false);
		// Prevents the tools panel of the chart from opening.
		chart.getPlotArea().setTriggerDistance(0);
		chart.setPrefSize(100, 100);
		chart.setPadding(new Insets(5, 15, 5, 5));
		showMessage("Click the refresh button to show the chart.");

		menus.setPadding(new Insets(10, 15, 15, 15));
		addMenus();
		// Fits on the screen of a laptop.
		final ScrollPane scrollPane = new ScrollPane(menus);
		scrollPane.setFitToWidth(true);
		scrollPane.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
		scrollPane.setMaxHeight(560);
		scrollPane.setStyle("-fx-background-color: transparent;");
		setUp(settings, scrollPane);
		setUp(info, createInfo());

		final Button infoButton = new Button("", ActionUtils.icon(INFO_CIRCLE,
			"1.0em"));
		infoButton.getStyleClass().add("flat-button");
		infoButton.setTooltip(new Tooltip("What this chart shows"));
		infoButton.setOnAction(e -> toggle(info, infoButton));

		final Button settingsButton = new Button("Settings", ActionUtils.icon(COG,
			"1.0em"));
		settingsButton.getStyleClass().add("flat-button");
		settingsButton.setTooltip(new Tooltip("Select what the chart shows"));
		settingsButton.setOnAction(e -> toggle(settings, settingsButton));
		final MenuItem editItem = new MenuItem("Edit as Python script");
		editItem.setOnAction(e -> {
			if (parent instanceof AbstractDashboard && archive != null)
				((AbstractDashboard<?>) parent).addScriptWidget(getScript());
		});
		final MenuItem commentsItem = new MenuItem("Copy to comments");
		commentsItem.setOnAction(e -> {
			if (archive != null) rootPane.fireEvent(new AddDocumentEvent(getLabel(),
				getComment()));
		});
		final MenuButton scriptButton = new MenuButton("Code", ActionUtils.icon(
			CODE_16, "1.0em"), editItem, commentsItem);
		scriptButton.getStyleClass().add("flat-button");
		scriptButton.setTooltip(new Tooltip(
			"The Python script that makes this chart"));
		final HBox buttons = new HBox(2, infoButton, settingsButton,
			scriptButton);
		// Only the icons if the user makes the widget narrow.
		for (final ButtonBase button : List.of(settingsButton, scriptButton))
			button.contentDisplayProperty().bind(Bindings.when(rootPane.widthProperty()
				.lessThan(400).and(rootPane.widthProperty().greaterThan(0))).then(
					ContentDisplay.GRAPHIC_ONLY).otherwise(ContentDisplay.LEFT));
		buttons.setAlignment(Pos.CENTER_RIGHT);
		AnchorPane.setTopAnchor(buttons, 2.0);
		// Next to the refresh button.
		AnchorPane.setRightAnchor(buttons, 30.0);
		rootPane.getChildren().add(buttons);

		final BorderPane pane = new BorderPane();
		pane.setCenter(new StackPane(chart, messageLabel));
		pane.setBottom(noteLabel);
		setContent(getIcon(), pane);
		getContentTab().setText(getLabel());
		updateDescription();

		rootPane.setMinSize(420, 420);
		rootPane.setMaxSize(420, 420);
	}

	protected abstract XYChart createChart();

	/** Adds the menus with {@link #addMenu}. */
	protected abstract void addMenus();

	/**
	 * Collects the data of the chart.
	 *
	 * @throws InterruptedException if the user stopped it.
	 */
	protected abstract Result calculate() throws InterruptedException;

	/** The name of the script for this chart in the folder archive. */
	protected abstract String getScriptName();

	/** The values for the script. */
	protected abstract Map<String, String> getScriptValues();

	/** A document for the comments with the chart as code block. */
	String getComment() {
		// Names of columns can have characters that mean something in Markdown.
		final String description = getFullDescription().replaceAll(
			"([\\\\`*_<>\\[\\]#])", "\\\\$1");
		return "# " + getLabel() + "\n\n" + description +
			"\n\n```python-image-widget\n" + getScript().stripTrailing() +
			"\n```\n";
	}

	String getScript() {
		return ScriptTemplates.get(ScriptTemplates.Data.ARCHIVE,
			WidgetLanguage.PYTHON, getScriptName(), getScriptValues());
	}

	private void setUp(final PopOver popOver, final Node content) {
		popOver.setTitle(getLabel());
		popOver.setHeaderAlwaysVisible(true);
		popOver.setAutoHide(true);
		popOver.setDetachable(false);
		popOver.setCloseButtonEnabled(false);
		popOver.setContentNode(content);
	}

	private static void toggle(final PopOver popOver, final Button button) {
		if (popOver.isShowing()) popOver.hide();
		else popOver.show(button);
	}

	private Node createInfo() {
		final Label title = new Label("With the current settings");
		title.setStyle("-fx-font-weight: bold;");
		final VBox box = new VBox(8, new Label(getInfo()), title, descriptionLabel);
		box.setPadding(new Insets(10, 15, 15, 15));
		for (final Node node : box.getChildren()) {
			final Label label = (Label) node;
			label.setWrapText(true);
			label.setMaxWidth(SETTINGS_WIDTH);
			label.setMinHeight(Region.USE_PREF_SIZE);
		}
		return box;
	}

	/** Explains this type of chart: how to read it and what it is good for. */
	protected abstract String getInfo();

	/** Explains in a few sentences what the chart shows with these settings. */
	protected abstract String getDescription();

	private void updateDescription() {
		if (archive != null) descriptionLabel.setText(getFullDescription());
	}

	private String getFullDescription() {
		final StringBuilder text = new StringBuilder(getDescription());
		if (getRegion() != null) text.append(" Only the region ").append(getRegion())
			.append(".");
		if (getTag() != null) text.append(" Only molecules with the tag ").append(
			getTag()).append(".");
		return text.toString();
	}

	/**
	 * Adds a menu to the settings.
	 *
	 * @param name Name in archives and rover files.
	 * @param label Text above the menu.
	 * @param options The items.
	 * @param initial Selects one of the items for a new widget.
	 * @param help Explains the selected item.
	 */
	protected Choice addMenu(final String name, final String label,
		final Supplier<List<String>> options,
		final Function<List<String>, String> initial,
		final Function<String, String> help)
	{
		final Choice choice = new Choice(options, initial);
		choices.put(name, choice);
		final Label title = new Label(label);
		title.setStyle("-fx-font-weight: bold;");
		final Label text = new Label();
		text.setWrapText(true);
		text.setMaxWidth(SETTINGS_WIDTH);
		text.setMinHeight(Region.USE_PREF_SIZE);
		text.setOpacity(0.75);
		text.textProperty().bind(Bindings.createStringBinding(() -> choice.box
			.getValue() == null ? "" : help.apply(choice.box.getValue()), choice.box
				.valueProperty()));
		final VBox group = new VBox(3, title, choice.box, text);
		// Settings that don't apply are left out.
		group.visibleProperty().bind(choice.box.disableProperty().not());
		group.managedProperty().bind(group.visibleProperty());
		menus.getChildren().add(group);
		return choice;
	}

	protected Choice addGroupMenu(final String label,
		final Function<List<String>, String> initial)
	{
		return addMenu("groupBy", label, () -> {
			final List<String> items = new ArrayList<>(List.of(
				ScriptTemplates.NO_GROUPS, ScriptTemplates.TAG,
				ScriptTemplates.METADATA, ScriptTemplates.METADATA_TAGS));
			items.addAll(getParameters());
			return items;
		}, initial, item -> switch (item) {
			case ScriptTemplates.NO_GROUPS -> "All molecules together.";
			case ScriptTemplates.TAG -> "One group for each tag of the molecules.";
			case ScriptTemplates.METADATA -> "One group for each metadata record.";
			case ScriptTemplates.METADATA_TAGS -> "Metadata records with the same tags are one group, for example a condition.";
			default -> "One group for each value of this parameter.";
		});
	}

	/** A menu for a number and one for the column it is calculated from. */
	protected final class SourceMenus {

		private final Choice show;
		private final Choice column;

		/**
		 * @param name Name in archives and rover files.
		 * @param label Text in front of the menus.
		 * @param initial Null for what suits the column.
		 */
		protected SourceMenus(final String name, final String label,
			final TrackValue initial)
		{
			final String first = archive == null ? "" : ChartSource.getDefaultColumn(
				archive);
			show = addMenu(name, label, () -> {
				final List<String> items = new ArrayList<>();
				for (final TrackValue value : TrackValue.values())
					items.add(value.getName());
				items.addAll(getParameters());
				items.add(ScriptTemplates.TABLE_ROWS);
				return items;
			}, items -> {
				final String suited = ChartSource.getDefaultShow(archive, first);
				return initial == null || TrackValue.of(suited) == null ? suited
					: initial.getName();
			}, item -> {
				final TrackValue value = TrackValue.of(item);
				return value != null ? value.getHelp() : ScriptTemplates.TABLE_ROWS
					.equals(item) ? "The number of rows in the table of each molecule."
						: "A parameter of the molecules.";
			});
			column = addMenu(name + "Column", label + ": column",
				() -> getColumns(), items -> first, AbstractChartWidget::getColumnHelp);
			column.box.disableProperty().bind(Bindings.createBooleanBinding(
				() -> TrackValue.of(show.box.getValue()) == null, show.box
					.valueProperty()));
		}

		ChartSource get() {
			return ChartSource.of(archive, show.get(), column.get());
		}
	}

	/** The menus that select molecules and the part of their tracks. */
	protected void addFilterMenus() {
		addFilterMenus(true);
	}

	protected void addFilterMenus(final boolean tracks) {
		tag = addMenu("tag", "Molecules", () -> {
			final List<String> tags = new ArrayList<>(new TreeSet<>(archive
				.properties().getTagSet()));
			tags.add(0, ALL_MOLECULES);
			return tags;
		}, tags -> ALL_MOLECULES, item -> ALL_MOLECULES.equals(item)
			? "Select a tag to show only the molecules that have it."
			: "Only molecules with this tag.");
		if (tracks) region = addMenu("region", "Region", () -> {
			final List<String> regions = ChartSource.getRegions(archive);
			regions.add(0, WHOLE_TRACKS);
			return regions;
		}, regions -> {
			final String name = ChartSource.getDefaultRegion(archive);
			return name == null ? WHOLE_TRACKS : name;
		}, item -> WHOLE_TRACKS.equals(item)
			? "Select a region to use only that part of the tracks."
			: "Only the part of the tracks in this region. Molecules without it are left out.");
	}

	/** Explains names such as MCM_*_X. */
	protected static String getColumnHelp(final String column) {
		return column.contains("*")
			? "The star stands for the numbers of the tracks. All of them are used."
			: "A column of the molecule tables.";
	}

	/** The groups as sentence. */
	protected static String getGroupText(final String groupBy,
		final String shape)
	{
		return switch (groupBy) {
			case ScriptTemplates.NO_GROUPS -> "";
			case ScriptTemplates.TAG -> " One " + shape + " for each tag.";
			case ScriptTemplates.METADATA -> " One " + shape +
				" for each metadata record.";
			case ScriptTemplates.METADATA_TAGS -> " One " + shape +
				" for the metadata records with the same tags.";
			default -> " One " + shape + " for each value of " + groupBy + ".";
		};
	}

	/** Null for all molecules. */
	protected String getTag() {
		return ALL_MOLECULES.equals(tag.get()) ? null : tag.get();
	}

	/** Null for whole tracks. */
	protected String getRegion() {
		return region == null || WHOLE_TRACKS.equals(region.get())
			? null : region.get();
	}

	/** The molecules with the tag, from the index of the archive. */
	protected List<String> getUIDs() {
		final String name = getTag();
		return archive.getMoleculeUIDs().stream().filter(uid -> name == null ||
			archive.moleculeHasTag(uid, name)).toList();
	}

	/** The numbers of all molecules by group. */
	protected static final class Values {

		final Map<String, List<double[]>> groups = new LinkedHashMap<>();
		/** Of tracks or molecules. */
		int count;
		int molecules;
		/** Without numbers. */
		int missing;

		/** The groups to show. */
		Map<String, List<double[]>> getLargest() {
			return ChartData.getLargest(groups, MAX_GROUPS);
		}

		String getNote() {
			final StringBuilder note = new StringBuilder();
			note.append(count).append(count == 1 ? " value" : " values");
			if (count != molecules) note.append(" of ").append(molecules).append(
				molecules == 1 ? " molecule" : " molecules");
			if (missing > 0) note.append(", ").append(missing).append(missing == 1
				? " molecule" : " molecules").append(" without");
			if (groups.size() > MAX_GROUPS) note.append(", ").append(MAX_GROUPS)
				.append(" largest of ").append(groups.size()).append(" groups");
			return note.toString();
		}
	}

	/**
	 * Reads the molecules.
	 *
	 * @param groupBy An item of the menu for groups.
	 * @param function The numbers of a molecule, for example one array for each
	 *          track. Those with NaN are left out.
	 */
	protected Values collect(final String groupBy,
		final Function<Molecule, List<double[]>> function)
		throws InterruptedException
	{
		final Values values = new Values();
		final List<String> uids = getUIDs();
		final String tagName = getTag();
		final Map<String, String> conditions = ScriptTemplates.METADATA_TAGS.equals(
			groupBy) ? ChartSource.getConditions(archive) : Map.of();
		ChartData.read(archive, uids, molecule -> {
			final List<double[]> numbers = function.apply(molecule).stream().filter(
				array -> Arrays.stream(array).allMatch(Double::isFinite)).toList();
			return Map.entry(numbers, numbers.isEmpty() ? List.<String> of()
				: ChartData.getGroups(archive, molecule, groupBy, tagName, conditions));
		}, (uid, entry) -> {
			if (entry.getValue().isEmpty()) {
				values.missing++;
				return;
			}
			values.molecules++;
			values.count += entry.getKey().size();
			for (final String group : entry.getValue())
				values.groups.computeIfAbsent(group, key -> new ArrayList<>()).addAll(
					entry.getKey());
		}, molecules -> showProgress(molecules, uids.size()));
		return values;
	}

	/** Why a chart is empty. */
	protected Result createMessage(final ChartSource... sources) {
		if (getUIDs().isEmpty()) return () -> showMessage("No molecule has the tag " +
			getTag() + ".");
		final StringBuilder names = new StringBuilder();
		boolean track = false;
		for (final ChartSource source : sources) {
			track |= source.isTrack();
			final String name = source.isTrack() ? source.column() : source.show();
			if (names.indexOf(name) < 0) names.append(names.length() > 0 ? " and "
				: "").append(name);
			if (source.isTrack() && source.time() == null) return () -> showMessage(
				"There is no time column for " + name + ".");
		}
		final String place = track && getRegion() != null ? " in the region " +
			getRegion() : "";
		return () -> showMessage("No molecule has enough numbers for " + names +
			place + ".");
	}

	/** The definitions all scripts need, for the top of the script. */
	protected Map<String, String> getScriptSettings(final String groupBy) {
		return ChartScripts.getSettings(getTag(), getRegion(), groupBy);
	}

	/** The names of the parameters. */
	protected List<String> getParameters() {
		return new ArrayList<>(new TreeSet<>(archive.properties()
			.getParameterSet()));
	}

	protected List<String> getColumns() {
		return ChartSource.getColumns(archive);
	}

	/** A number for a note. */
	protected static String format(final double value) {
		final double size = Math.abs(value);
		return size != 0 && (size < 0.001 || size >= 1e7) ? String.format(Locale.US,
			"%.3g", value) : new BigDecimal(value).round(new MathContext(size >= 1000
				? 5 : 3)).stripTrailingZeros().toPlainString();
	}

	@Override
	public void run() {
		if (archive == null) return;
		if (archive.getNumberOfMolecules() == 0) {
			Platform.runLater(() -> showMessage("The archive has no molecules."));
			return;
		}
		Platform.runLater(this::updateDescription);
		final Result result;
		try {
			result = calculate();
		}
		catch (final InterruptedException e) {
			// Stopped or started again with other settings.
			return;
		}
		catch (final RuntimeException e) {
			Platform.runLater(() -> showMessage("The chart could not be made: " + e));
			throw e;
		}
		if (Thread.currentThread().isInterrupted()) return;
		Platform.runLater(() -> {
			showMessage("");
			setNote("");
			result.show();
			Platform.runLater(chart::layoutChildren);
		});
	}

	/** After the user changed a menu. */
	protected void rerun() {
		if (parent == null) return;
		parent.getNode().fireEvent(new DashboardChangedEvent());
		if (isRunning()) parent.stopWidget(this);
		parent.runWidget(this);
	}

	/** Shows how far reading the molecules is, if it takes longer. */
	protected void showProgress(final int molecules, final int total) {
		if (molecules % 1000 == 0 && molecules < total) Platform.runLater(
			() -> setNote("Reading molecules: " + molecules + " of " + total));
	}

	/** Shows a message instead of a chart. */
	protected void showMessage(final String message) {
		messageLabel.setText(message);
		chart.setVisible(message.isEmpty());
	}

	/** Shows a line below the chart. */
	protected void setNote(final String note) {
		noteLabel.setText(note);
		noteLabel.setVisible(!note.isEmpty());
	}

	protected static MarsNumericAxis createAxis() {
		final MarsNumericAxis axis = new MarsNumericAxis("");
		axis.setMinorTickCount(0);
		axis.setAutoRanging(true);
		axis.setAutoRangeRounding(false);
		// Without this 15000 is 1.50E4.
		axis.setTickLabelFormatter(new StringConverter<>() {

			@Override
			public String toString(final Number number) {
				final double value = number.doubleValue();
				final double size = Math.abs(value);
				return size != 0 && (size < 0.0001 || size >= 1e9) ? String.format(
					Locale.US, "%.3g", value) : new BigDecimal(value).round(
						new MathContext(9)).stripTrailingZeros().toPlainString();
			}

			@Override
			public Number fromString(final String text) {
				return Double.valueOf(text);
			}
		});
		return axis;
	}

	protected static CategoryAxis createCategoryAxis() {
		final CategoryAxis axis = new CategoryAxis("");
		axis.setUnit(null);
		axis.setAutoRangePadding(0.2);
		axis.setOverlapPolicy(AxisLabelOverlapPolicy.SHIFT_ALT);
		return axis;
	}

	protected static XYChart createChart(final DefaultNumericAxis xAxis,
		final DefaultNumericAxis yAxis, final Renderer... renderers)
	{
		final XYChart chart = new XYChart(xAxis, yAxis);
		chart.getRenderers().setAll(renderers);
		return chart;
	}

	protected static ErrorDataSetRenderer createRenderer(
		final LineStyle lineStyle)
	{
		final ErrorDataSetRenderer renderer = new ErrorDataSetRenderer();
		renderer.setPolyLineStyle(lineStyle);
		renderer.setErrorStyle(ErrorStyle.NONE);
		renderer.setDrawMarker(false);
		// The points of a track or a scatter plot can have any order.
		renderer.setAssumeSortedData(false);
		// Loses points at the end otherwise.
		renderer.pointReductionProperty().set(false);
		return renderer;
	}

	protected void setData(final Renderer renderer,
		final List<? extends DataSet> dataSets)
	{
		renderer.getDatasets().setAll(dataSets);
	}

	/**
	 * Names for the categories with the number of values. There can't be a single
	 * one.
	 */
	protected static List<String> getCategories(
		final Map<String, ? extends Collection<?>> groups)
	{
		final List<String> categories = new ArrayList<>();
		groups.forEach((name, values) -> categories.add((name.length() > 14 ? name
			.substring(0, 12) + "\u2026" : name) + " (" + values.size() + ")"));
		if (categories.size() == 1) categories.add("");
		return categories;
	}

	@Override
	protected void createIOMaps() {
		super.createIOMaps();
		choices.forEach((name, choice) -> setJsonField(name,
			jGenerator -> jGenerator.writeStringField(name, choice.get()),
			jParser -> choice.set(jParser.getText())));
	}

	@Override
	public boolean isRunWhenAdded() {
		return true;
	}

	@Override
	public void setArchive(
		MoleculeArchive<Molecule, MarsMetadata, MoleculeArchiveProperties<Molecule, MarsMetadata>, MoleculeArchiveIndex<Molecule, MarsMetadata>> archive)
	{
		this.archive = archive;
	}

	@Override
	public
		MoleculeArchive<Molecule, MarsMetadata, MoleculeArchiveProperties<Molecule, MarsMetadata>, MoleculeArchiveIndex<Molecule, MarsMetadata>>
		getArchive()
	{
		return archive;
	}

	protected static Node createIcon(final String styleClass) {
		final Region icon = new Region();
		icon.getStyleClass().add(styleClass);
		return icon;
	}
}
