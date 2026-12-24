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

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import net.imglib2.type.numeric.ARGBType;

import org.controlsfx.control.RangeSlider;
import org.controlsfx.control.SearchableComboBox;

import bdv.tools.brightness.ConverterSetup;
import bdv.util.Bounds;
import bdv.viewer.ConverterSetupBounds;
import bdv.viewer.SourceAndConverter;
import bdv.viewer.ViewerStateChange;
import de.mpg.biochem.mars.fx.bdv.ImageFilter;
import de.mpg.biochem.mars.fx.bdv.LutColorConverter;
import de.mpg.biochem.mars.fx.bdv.fx.MarsViewerFX.InterpolationMode;
import de.mpg.biochem.mars.fx.util.FijiLuts;
import de.mpg.biochem.mars.fx.util.ScrollPanes;
import javafx.application.Platform;
import javafx.beans.value.ChangeListener;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ColorPicker;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Separator;
import javafx.scene.control.Spinner;
import javafx.scene.control.SpinnerValueFactory;
import javafx.scene.control.TextField;
import javafx.scene.control.TitledPane;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.control.Tooltip;
import javafx.scene.image.ImageView;
import javafx.scene.image.PixelFormat;
import javafx.scene.image.WritableImage;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.util.StringConverter;

/**
 * Settings for a {@link MarsViewerFX}, in collapsible sections:
 * <ul>
 * <li>Sources: visibility and color of each source, the LUT and display range
 * of the selected source with its slider bounds, and auto contrast for it or
 * for all of them.</li>
 * <li>Display: interpolation, timepoint, full view and render options.</li>
 * <li>Processing: a filter for each source or for all of them.</li>
 * </ul>
 * The controls follow changes made elsewhere, for example with the viewer's
 * keyboard shortcuts.
 */
public class MarsViewerSidePanel extends BorderPane {

	private static final String NO_LUT = "None (use color)";

	private final MarsViewerFX viewer;
	private final List<TitledPane> sections = new ArrayList<>();
	private final VBox sectionsBox = new VBox();
	private final ScrollPane scrollPane = new ScrollPane(sectionsBox);

	// Sources
	private final VBox sourceRows = new VBox(2);
	private final List<SourceRow> rows = new ArrayList<>();
	private SourceAndConverter<?> selected;

	private final Label sourceTitle = new Label();
	private final SearchableComboBox<String> lutComboBox =
		new SearchableComboBox<>();
	private boolean syncingLut = false;
	private final RangeSlider rangeSlider = new RangeSlider(0, 65535, 0, 65535);
	private final TextField minField = numberField();
	private final TextField maxField = numberField();
	private final TextField lowBoundField = numberField();
	private final TextField highBoundField = numberField();
	private final VBox rangeEditor;
	private boolean syncingRange = false;

	// Processing
	private final VBox processingBox = new VBox(6);
	private final List<FilterRow> filterRows = new ArrayList<>();

	// Display
	private final ToggleButton noneButton = new ToggleButton("None");
	private final ToggleButton linearButton = new ToggleButton("Linear");
	private final ToggleButton bicubicButton = new ToggleButton("Bicubic");
	private final Spinner<Integer> timeSpinner = new Spinner<>();
	private CheckBox physicalPixels, renderStats;
	private final SpinnerValueFactory.IntegerSpinnerValueFactory timeFactory =
		new SpinnerValueFactory.IntegerSpinnerValueFactory(0, 0, 0);
	private boolean syncingDisplay = false;

	public MarsViewerSidePanel(final MarsViewerFX viewer) {
		this.viewer = viewer;

		rangeEditor = buildRangeEditor();

		final VBox sourcesBox = new VBox(6, sourceRows, new Separator(),
			rangeEditor);
		sourcesBox.setPadding(new Insets(4, 6, 6, 6));
		addSection("Sources", sourcesBox);
		processingBox.setPadding(new Insets(4, 6, 6, 6));
		addSection("Display", buildDisplaySection());
		// Closed, it is rarely needed.
		addSection("Processing", processingBox, false);

		ScrollPanes.disableCache(scrollPane);
		scrollPane.setFitToWidth(true);
		scrollPane.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
		setCenter(scrollPane);
		setMinWidth(220);
		setPrefWidth(300);

		viewer.state().changeListeners().add(this::viewerStateChanged);
		viewer.getConverterSetups().listeners().add(
			setup -> Platform.runLater(() -> setupChanged(setup)));
		viewer.addDisplayListener(() -> Platform.runLater(
			this::updateDisplayControls));
		viewer.addSliderBoundsListener(setup -> Platform.runLater(
			() -> setupChanged(setup)));
		viewer.addLutListener(soc -> Platform.runLater(() -> lutChanged(soc)));
		viewer.addFilterListener(soc -> Platform.runLater(
			this::updateFilterRows));

		rebuildSourceRows();
		updateDisplayControls();
	}

	/** The section titles and whether each is expanded. */
	public List<TitledPane> getSections() {
		return sections;
	}

	/** Adds an expandable section below the existing ones. */
	public void addSection(final String title, final Node content) {
		addSection(title, content, true);
	}

	private void addSection(final String title, final Node content,
		final boolean expanded)
	{
		final TitledPane pane = new TitledPane(title, content);
		pane.setAnimated(false);
		pane.setExpanded(expanded);
		sections.add(pane);
		sectionsBox.getChildren().add(pane);
	}

	/** Expands a section and scrolls to it if it can not be seen completely. */
	public void revealSection(final String title) {
		for (TitledPane section : sections) {
			if (!section.getText().equals(title)) continue;
			section.setExpanded(true);
			// Once its size is known.
			Platform.runLater(() -> {
				scrollPane.applyCss();
				scrollPane.layout();
				final double visible = scrollPane.getViewportBounds().getHeight();
				final double hidden = sectionsBox.getHeight() - visible;
				if (visible <= 0 || hidden <= 0) return;
				final double top = section.getBoundsInParent().getMinY();
				final double bottom = section.getBoundsInParent().getMaxY();
				double y = scrollPane.getVvalue() * hidden;
				y = Math.min(top, Math.max(y, bottom - visible));
				scrollPane.setVvalue(Math.min(1, y / hidden));
			});
		}
	}

	// ---------------------------------------------------------------------
	// Sources

	private void rebuildSourceRows() {
		rows.clear();
		sourceRows.getChildren().clear();

		final List<SourceAndConverter<?>> sources = viewer.state().getSources();
		// The viewer's current source, which the pixel value is read from.
		if (!sources.contains(selected)) selected = sources.contains(viewer
			.state().getCurrentSource()) ? viewer.state().getCurrentSource()
				: sources.isEmpty() ? null : sources.get(0);

		if (sources.isEmpty()) {
			final Label none = new Label("No sources");
			none.setStyle("-fx-opacity: 0.6;");
			sourceRows.getChildren().add(none);
		}
		for (SourceAndConverter<?> soc : sources) {
			final SourceRow row = new SourceRow(soc);
			rows.add(row);
			sourceRows.getChildren().add(row.box);
		}
		updateSelection();
		rebuildFilterRows(sources);
	}

	private void select(final SourceAndConverter<?> soc) {
		if (soc != null && viewer.state().containsSource(soc) && viewer.state()
			.getCurrentSource() != soc) viewer.state().setCurrentSource(soc);
		if (selected == soc) return;
		selected = soc;
		updateSelection();
	}

	private void updateSelection() {
		for (SourceRow row : rows)
			row.setSelected(row.soc == selected);
		updateLutEditor();
		updateRangeEditor();
	}

	private ConverterSetup selectedSetup() {
		return selected == null ? null : viewer.getConverterSetups()
			.getConverterSetup(selected);
	}

	private void setupChanged(final ConverterSetup setup) {
		for (SourceRow row : rows)
			if (viewer.getConverterSetups().getConverterSetup(row.soc) == setup)
				row.updateColor();
		if (setup == selectedSetup()) updateRangeEditor();
	}

	private void lutChanged(final SourceAndConverter<?> soc) {
		for (SourceRow row : rows)
			if (row.soc == soc) row.updateLut();
		if (soc == selected) updateLutEditor();
	}

	private void updateLutEditor() {
		final boolean supported = selected != null && viewer.supportsLut(selected);
		final String name = supported ? viewer.getLutName(selected) : null;
		syncingLut = true;
		try {
			lutComboBox.setDisable(!supported);
			lutComboBox.setValue(name == null ? NO_LUT : name);
		}
		finally {
			syncingLut = false;
		}
	}

	/**
	 * One source: visibility, color and name, with a preview of its LUT if it
	 * has one. Click to edit its LUT and range.
	 */
	private final class SourceRow {

		final SourceAndConverter<?> soc;
		final HBox box;
		final CheckBox visible = new CheckBox();
		final ColorPicker color = new ColorPicker();
		final ImageView lutPreview = new ImageView();
		boolean syncing = false;

		SourceRow(final SourceAndConverter<?> soc) {
			this.soc = soc;
			final ConverterSetup setup = viewer.getConverterSetups()
				.getConverterSetup(soc);

			visible.setTooltip(new Tooltip("Show source"));
			visible.setSelected(viewer.state().isSourceActive(soc));
			visible.selectedProperty().addListener((ob, o, n) -> {
				if (!syncing) viewer.state().setSourceActive(soc, n);
			});

			color.getStyleClass().add("button");
			color.setStyle("-fx-color-label-visible: false;");
			color.setTooltip(new Tooltip(
				"Color. Picking one replaces the source's LUT."));
			color.setDisable(setup == null || !setup.supportsColor());
			color.valueProperty().addListener((ob, o, n) -> {
				if (syncing || n == null || setup == null) return;
				setup.setColor(new ARGBType(ARGBType.rgba((int) Math.round(n
					.getRed() * 255), (int) Math.round(n.getGreen() * 255), (int) Math
						.round(n.getBlue() * 255), 255)));
				viewer.setLut(soc, null);
			});

			lutPreview.setFitWidth(48);
			lutPreview.setFitHeight(12);
			final Tooltip lutTooltip = new Tooltip();
			lutTooltip.setOnShowing(e -> lutTooltip.setText("LUT: " + viewer
				.getLutName(soc)));
			Tooltip.install(lutPreview, lutTooltip);

			final Label name = new Label(soc.getSpimSource().getName());
			name.setMaxWidth(Double.MAX_VALUE);
			HBox.setHgrow(name, Priority.ALWAYS);

			box = new HBox(6, visible, color, lutPreview, name);
			box.setAlignment(Pos.CENTER_LEFT);
			box.setPadding(new Insets(2, 4, 2, 4));
			box.addEventFilter(MouseEvent.MOUSE_PRESSED, e -> select(soc));

			updateColor();
			updateLut();
		}

		/** Shows the LUT next to the color, which is dimmed meanwhile. */
		void updateLut() {
			final LutColorConverter.Lut lut = viewer.getLut(soc);
			lutPreview.setVisible(lut != null);
			lutPreview.setManaged(lut != null);
			color.setOpacity(lut == null ? 1 : 0.4);
			if (lut == null) return;
			final int n = lut.colors.length;
			final WritableImage image = new WritableImage(n, 1);
			image.getPixelWriter().setPixels(0, 0, n, 1, PixelFormat
				.getIntArgbInstance(), lut.colors, 0, n);
			lutPreview.setImage(image);
		}

		void updateColor() {
			final ConverterSetup setup = viewer.getConverterSetups()
				.getConverterSetup(soc);
			if (setup == null) return;
			final int argb = setup.getColor().get();
			syncing = true;
			color.setValue(Color.rgb(ARGBType.red(argb), ARGBType.green(argb),
				ARGBType.blue(argb)));
			syncing = false;
		}

		void updateVisibility() {
			syncing = true;
			visible.setSelected(viewer.state().isSourceActive(soc));
			syncing = false;
		}

		void setSelected(final boolean isSelected) {
			box.setStyle(isSelected
				? "-fx-background-color: -fx-selection-bar-non-focused; -fx-background-radius: 3;"
				: "");
		}
	}

	private VBox buildRangeEditor() {
		sourceTitle.setStyle("-fx-font-weight: bold;");

		// Only existing LUTs can be picked. Typing filters the list.
		lutComboBox.getItems().add(NO_LUT);
		lutComboBox.getItems().addAll(FijiLuts.names());
		lutComboBox.setMaxWidth(Double.MAX_VALUE);
		lutComboBox.setMinWidth(60);
		lutComboBox.setTooltip(new Tooltip(
			"Show the source with one of Fiji's lookup tables instead of a color"));
		lutComboBox.valueProperty().addListener((ob, o, n) -> {
			if (syncingLut || selected == null || n == null || n.isEmpty()) return;
			viewer.setLut(selected, NO_LUT.equals(n) ? null : n);
		});
		HBox.setHgrow(lutComboBox, Priority.ALWAYS);
		final Label lutLabel = new Label("LUT");
		lutLabel.setMinWidth(Region.USE_PREF_SIZE);
		final HBox lutBox = new HBox(6, lutLabel, lutComboBox);
		lutBox.setAlignment(Pos.CENTER_LEFT);

		rangeSlider.setMaxWidth(Double.MAX_VALUE);
		final ChangeListener<Number> sliderListener = (ob, o, n) -> {
			if (syncingRange) return;
			final ConverterSetup setup = selectedSetup();
			if (setup == null) return;
			setup.setDisplayRange(rangeSlider.getLowValue(), rangeSlider
				.getHighValue());
		};
		rangeSlider.lowValueProperty().addListener(sliderListener);
		rangeSlider.highValueProperty().addListener(sliderListener);

		minField.setOnAction(e -> applyRangeFields());
		maxField.setOnAction(e -> applyRangeFields());
		commitOnFocusLost(minField, this::applyRangeFields);
		commitOnFocusLost(maxField, this::applyRangeFields);
		lowBoundField.setOnAction(e -> applyBoundFields());
		highBoundField.setOnAction(e -> applyBoundFields());
		commitOnFocusLost(lowBoundField, this::applyBoundFields);
		commitOnFocusLost(highBoundField, this::applyBoundFields);

		final Button auto = new Button("Auto");
		auto.setTooltip(new Tooltip(
			"Set the range from the histogram of this source (0.1% saturated at each end)"));
		auto.setOnAction(e -> autoContrastSelected());

		final Button autoAll = new Button("Auto all");
		autoAll.setTooltip(new Tooltip(
			"Set the contrast range of every source from its own histogram at the current timepoint (0.1% saturated at each end)"));
		autoAll.setOnAction(e -> viewer.autoContrastAll());

		final Button full = new Button("Full");
		full.setTooltip(new Tooltip("Set the range to the slider bounds"));
		full.setOnAction(e -> {
			final ConverterSetup setup = selectedSetup();
			if (setup == null) return;
			final Bounds b = bounds().getBounds(setup);
			setup.setDisplayRange(b.getMinBound(), b.getMaxBound());
		});

		final GridPane grid = new GridPane();
		grid.setHgap(6);
		grid.setVgap(4);
		final ColumnConstraints labels = new ColumnConstraints();
		labels.setMinWidth(Region.USE_PREF_SIZE);
		final ColumnConstraints left = new ColumnConstraints();
		left.setHgrow(Priority.ALWAYS);
		final ColumnConstraints middle = new ColumnConstraints();
		middle.setMinWidth(Region.USE_PREF_SIZE);
		final ColumnConstraints right = new ColumnConstraints();
		right.setHgrow(Priority.ALWAYS);
		grid.getColumnConstraints().addAll(labels, left, middle, right);

		grid.add(new Label("Min"), 0, 0);
		grid.add(minField, 1, 0);
		grid.add(new Label("Max"), 2, 0);
		grid.add(maxField, 3, 0);

		final Label boundsLabel = new Label("Slider");
		boundsLabel.setTooltip(new Tooltip("Lowest and highest value of the slider"));
		grid.add(boundsLabel, 0, 1);
		grid.add(lowBoundField, 1, 1);
		grid.add(new Label("to"), 2, 1);
		grid.add(highBoundField, 3, 1);

		final HBox buttons = new HBox(6, auto, autoAll, full);
		buttons.setAlignment(Pos.CENTER_RIGHT);

		return new VBox(6, sourceTitle, lutBox, rangeSlider, grid, buttons);
	}

	private void updateRangeEditor() {
		final ConverterSetup setup = selectedSetup();
		rangeEditor.setDisable(setup == null);
		if (setup == null) {
			sourceTitle.setText("No source selected");
			return;
		}
		sourceTitle.setText(selected.getSpimSource().getName());

		final Bounds b = bounds().getBounds(setup);
		final double low = Math.min(b.getMinBound(), setup.getDisplayRangeMin());
		final double high = Math.max(Math.max(b.getMaxBound(), setup
			.getDisplayRangeMax()), low + 1e-9);

		syncingRange = true;
		try {
			// Widen first so the values are never clamped on the way.
			rangeSlider.setMin(Math.min(low, rangeSlider.getMin()));
			rangeSlider.setMax(Math.max(high, rangeSlider.getMax()));
			setSliderValues(setup.getDisplayRangeMin(), setup.getDisplayRangeMax());
			rangeSlider.setMin(low);
			rangeSlider.setMax(high);
			setSliderValues(setup.getDisplayRangeMin(), setup.getDisplayRangeMax());

			setIfNotEditing(minField, setup.getDisplayRangeMin());
			setIfNotEditing(maxField, setup.getDisplayRangeMax());
			setIfNotEditing(lowBoundField, low);
			setIfNotEditing(highBoundField, high);
		}
		finally {
			syncingRange = false;
		}
	}

	private void setSliderValues(final double low, final double high) {
		if (low > rangeSlider.getHighValue()) {
			rangeSlider.setHighValue(high);
			rangeSlider.setLowValue(low);
		}
		else {
			rangeSlider.setLowValue(low);
			rangeSlider.setHighValue(high);
		}
	}

	private void applyRangeFields() {
		if (syncingRange) return;
		final ConverterSetup setup = selectedSetup();
		if (setup == null) return;
		final double min = parse(minField, setup.getDisplayRangeMin());
		final double max = parse(maxField, setup.getDisplayRangeMax());
		if (max <= min) {
			updateRangeEditor();
			return;
		}
		// Typed values outside the slider widen it, as in BigDataViewer.
		final Bounds b = bounds().getBounds(setup);
		if (min < b.getMinBound() || max > b.getMaxBound()) viewer
			.setSliderBounds(setup, new Bounds(Math.min(min, b.getMinBound()), Math.max(max, b
				.getMaxBound())));
		setup.setDisplayRange(min, max);
		updateRangeEditor();
	}

	private void applyBoundFields() {
		if (syncingRange) return;
		final ConverterSetup setup = selectedSetup();
		if (setup == null) return;
		final Bounds b = bounds().getBounds(setup);
		final double low = parse(lowBoundField, b.getMinBound());
		final double high = parse(highBoundField, b.getMaxBound());
		if (high <= low) {
			updateRangeEditor();
			return;
		}
		viewer.setSliderBounds(setup, new Bounds(low, high));
		// Keep the display range inside the new bounds.
		final double min = Math.max(low, Math.min(high, setup
			.getDisplayRangeMin()));
		final double max = Math.max(min, Math.min(high, setup
			.getDisplayRangeMax()));
		if (min != setup.getDisplayRangeMin() || max != setup.getDisplayRangeMax())
			setup.setDisplayRange(min, max);
		updateRangeEditor();
	}

	private void autoContrastSelected() {
		if (selected != null) viewer.autoContrast(selected);
	}

	private ConverterSetupBounds bounds() {
		return viewer.getConverterSetups().getBounds();
	}

	// ---------------------------------------------------------------------
	// Processing

	private void rebuildFilterRows(final List<SourceAndConverter<?>> sources) {
		filterRows.clear();
		processingBox.getChildren().clear();
		final List<SourceAndConverter<?>> supported = new ArrayList<>();
		for (SourceAndConverter<?> soc : sources)
			if (viewer.supportsFilter(soc)) supported.add(soc);

		if (supported.size() > 1) filterRows.add(new FilterRow("All sources",
			supported));
		for (SourceAndConverter<?> soc : supported)
			filterRows.add(new FilterRow(soc.getSpimSource().getName(), Collections
				.singletonList(soc)));
		for (FilterRow row : filterRows)
			processingBox.getChildren().add(row.box);

		final Label note = new Label(supported.isEmpty() ? "No sources"
			: "Only changes what is shown. Use Auto under Sources to adjust the range to the filtered image.");
		note.setWrapText(true);
		note.setStyle("-fx-opacity: 0.6; -fx-font-size: 0.9em;");
		processingBox.getChildren().add(note);
		updateFilterRows();
	}

	private void updateFilterRows() {
		filterRows.forEach(FilterRow::update);
	}

	/** The filter of one source or of all of them. */
	private final class FilterRow {

		final List<SourceAndConverter<?>> sources;
		final VBox box;
		final ComboBox<ImageFilter.Type> type = new ComboBox<>();
		final SpinnerValueFactory.DoubleSpinnerValueFactory size =
			new SpinnerValueFactory.DoubleSpinnerValueFactory(0.1,
				ImageFilter.MAX_SIZE, ImageFilter.DEFAULT_SIZE, 0.5);
		final Spinner<Double> sizeSpinner = new Spinner<>(size);
		boolean syncing = false;

		FilterRow(final String name, final List<SourceAndConverter<?>> sources) {
			this.sources = sources;
			type.getItems().addAll(ImageFilter.Type.values());
			type.setMaxWidth(Double.MAX_VALUE);
			HBox.setHgrow(type, Priority.ALWAYS);
			type.valueProperty().addListener((ob, o, n) -> {
				if (!syncing && n != null) apply();
			});

			size.setConverter(new StringConverter<Double>() {

				@Override
				public String toString(final Double value) {
					if (value == null) return "";
					return value == Math.rint(value) ? String.valueOf(value.longValue())
						: String.valueOf(Math.round(value * 1000) / 1000.0);
				}

				@Override
				public Double fromString(final String text) {
					try {
						final double value = Double.parseDouble(text.trim().replace(',',
							'.'));
						if (value > 0) return value;
					}
					catch (NumberFormatException e) {
						// Keep the previous value.
					}
					return size.getValue();
				}
			});
			sizeSpinner.setEditable(true);
			sizeSpinner.setPrefWidth(90);
			sizeSpinner.setMinWidth(80);
			sizeSpinner.setTooltip(new Tooltip(
				"Sigma of the Gaussian filter, or the radius of the median and top-hat filters, in pixels of the image"));
			size.valueProperty().addListener((ob, o, n) -> {
				if (!syncing && n != null && type.getValue() != null) apply();
			});

			box = new VBox(2, new Label(name), new HBox(6, type, sizeSpinner));
		}

		private void apply() {
			// Less than one pixel only makes sense for the Gaussian.
			final double min = type.getValue() == ImageFilter.Type.GAUSSIAN ? 0.1 : 1;
			final ImageFilter filter = new ImageFilter(type.getValue(), Math.max(min,
				size.getValue()));
			for (SourceAndConverter<?> soc : sources)
				viewer.setFilter(soc, filter);
			// The listener only runs if a filter changed.
			update();
		}

		/** Shows nothing for all sources if their filters are different. */
		void update() {
			final ImageFilter filter = viewer.getFilter(sources.get(0));
			final boolean same = sources.stream().allMatch(soc -> viewer.getFilter(
				soc).equals(filter));
			syncing = true;
			try {
				type.setValue(same ? filter.type : null);
				// Whole pixels, except for the Gaussian.
				final boolean gaussian = filter.type == ImageFilter.Type.GAUSSIAN;
				size.setMin(gaussian ? 0.1 : 1);
				size.setAmountToStepBy(gaussian ? 0.5 : 1);
				if (same) size.setValue(filter.size);
				sizeSpinner.setDisable(!same || filter.type == ImageFilter.Type.NONE);
			}
			finally {
				syncing = false;
			}
		}
	}

	// ---------------------------------------------------------------------
	// Display

	private Node buildDisplaySection() {
		final ToggleGroup interpolationGroup = new ToggleGroup();
		noneButton.setToggleGroup(interpolationGroup);
		linearButton.setToggleGroup(interpolationGroup);
		bicubicButton.setToggleGroup(interpolationGroup);
		noneButton.setTooltip(new Tooltip(
			"Show the pixels as they are (nearest neighbor). Press I to switch."));
		linearButton.setTooltip(new Tooltip(
			"BigDataViewer's linear interpolation along X, Y and Z (trilinear). Images with a single plane have nothing to blend in Z. Press I to switch."));
		bicubicButton.setTooltip(new Tooltip(
			"Smooth interpolation from 4 x 4 pixels. Press I to switch."));
		interpolationGroup.selectedToggleProperty().addListener((ob, o, n) -> {
			if (n == null) {
				o.setSelected(true);
				return;
			}
			if (syncingDisplay) return;
			viewer.setInterpolationMode(n == bicubicButton
				? InterpolationMode.BICUBIC : n == linearButton
					? InterpolationMode.LINEAR : InterpolationMode.NONE);
		});
		final HBox interpolationBox = new HBox(noneButton, linearButton,
			bicubicButton);

		timeSpinner.setValueFactory(timeFactory);
		timeSpinner.setEditable(true);
		timeSpinner.setPrefWidth(110);
		timeSpinner.setTooltip(new Tooltip("Timepoint (right and left arrow keys, with shift 10 at a time)"));
		timeFactory.valueProperty().addListener((ob, o, n) -> {
			if (syncingDisplay || n == null) return;
			viewer.state().setCurrentTimepoint(n);
		});
		commitOnFocusLost(timeSpinner.getEditor(), timeSpinner::commitValue);

		final Button fullView = new Button("Full view");
		fullView.setTooltip(new Tooltip("Show the whole image"));
		fullView.setOnAction(e -> viewer.setFullView());

		physicalPixels = new CheckBox("Render at screen resolution");
		physicalPixels.setTooltip(new Tooltip(
			"On HiDPI screens, render every physical pixel. Sharper, but about four times slower."));
		physicalPixels.setSelected(viewer.isRenderAtPhysicalPixels());
		physicalPixels.selectedProperty().addListener((ob, o, n) -> viewer
			.setRenderAtPhysicalPixels(n));

		renderStats = new CheckBox("Show render timing");
		renderStats.setSelected(viewer.isShowRenderStats());
		renderStats.selectedProperty().addListener((ob, o, n) -> viewer
			.setShowRenderStats(n));

		final GridPane grid = new GridPane();
		grid.setHgap(8);
		grid.setVgap(6);
		grid.setPadding(new Insets(4, 6, 6, 6));
		final ColumnConstraints labels = new ColumnConstraints();
		labels.setMinWidth(Region.USE_PREF_SIZE);
		grid.getColumnConstraints().add(labels);
		grid.add(new Label("Interpolation"), 0, 0);
		grid.add(interpolationBox, 1, 0);
		grid.add(new Label("Timepoint"), 0, 1);
		grid.add(timeSpinner, 1, 1);
		grid.add(fullView, 0, 2, 2, 1);
		grid.add(physicalPixels, 0, 3, 2, 1);
		grid.add(renderStats, 0, 4, 2, 1);
		return grid;
	}

	private void updateDisplayControls() {
		syncingDisplay = true;
		try {
			final InterpolationMode mode = viewer.getInterpolationMode();
			(mode == InterpolationMode.BICUBIC ? bicubicButton
				: mode == InterpolationMode.LINEAR ? linearButton : noneButton)
					.setSelected(true);
			timeFactory.setMax(Math.max(0, viewer.state().getNumTimepoints() - 1));
			timeFactory.setValue(viewer.state().getCurrentTimepoint());
			// Not yet made the first time.
			if (physicalPixels != null) physicalPixels.setSelected(viewer
				.isRenderAtPhysicalPixels());
			if (renderStats != null) renderStats.setSelected(viewer
				.isShowRenderStats());
		}
		finally {
			syncingDisplay = false;
		}
	}

	// ---------------------------------------------------------------------

	private void viewerStateChanged(final ViewerStateChange change) {
		switch (change) {
			case NUM_SOURCES_CHANGED:
				Platform.runLater(this::rebuildSourceRows);
				break;
			case CURRENT_SOURCE_CHANGED:
				Platform.runLater(() -> select(viewer.state().getCurrentSource()));
				break;
			case VISIBILITY_CHANGED:
				Platform.runLater(() -> rows.forEach(SourceRow::updateVisibility));
				break;
			case INTERPOLATION_CHANGED:
			case CURRENT_TIMEPOINT_CHANGED:
			case NUM_TIMEPOINTS_CHANGED:
				Platform.runLater(this::updateDisplayControls);
				break;
			default:
				break;
		}
	}

	private static TextField numberField() {
		final TextField field = new TextField();
		field.setPrefColumnCount(6);
		field.setMinWidth(50);
		return field;
	}

	private static void commitOnFocusLost(final TextField field,
		final Runnable commit)
	{
		field.focusedProperty().addListener((ob, o, focused) -> {
			if (!focused) commit.run();
		});
	}

	private static void setIfNotEditing(final TextField field,
		final double value)
	{
		if (!field.isFocused()) field.setText(format(value));
	}

	private static double parse(final TextField field, final double fallback) {
		try {
			return Double.parseDouble(field.getText().trim());
		}
		catch (NumberFormatException e) {
			return fallback;
		}
	}

	static String format(final double value) {
		if (value == Math.rint(value) && Math.abs(value) < 1e15) return String
			.valueOf((long) value);
		return String.format("%.4g", value);
	}
}
