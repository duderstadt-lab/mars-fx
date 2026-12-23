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

package de.mpg.biochem.mars.fx.molecule.moleculesTab.kymograph;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleSupplier;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import org.controlsfx.control.RangeSlider;
import org.controlsfx.control.SearchableComboBox;
import org.scijava.Context;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import de.mpg.biochem.mars.fx.event.AddDocumentEvent;
import de.mpg.biochem.mars.fx.dialogs.RoverErrorDialog;
import de.mpg.biochem.mars.fx.event.FigureChangedEvent;
import de.mpg.biochem.mars.fx.event.RunMoleculeArchiveTaskEvent;
import de.mpg.biochem.mars.fx.molecule.moleculesTab.kymograph.KymographSettings.ChannelSettings;
import de.mpg.biochem.mars.fx.molecule.moleculesTab.kymograph.KymographSettings.Filter;
import de.mpg.biochem.mars.fx.molecule.moleculesTab.kymograph.KymographSettings.FrameReduction;
import de.mpg.biochem.mars.fx.molecule.moleculesTab.kymograph.KymographSettings.Mode;
import de.mpg.biochem.mars.fx.util.ProgressIndicators;
import de.mpg.biochem.mars.metadata.MarsMetadata;
import de.mpg.biochem.mars.molecule.Molecule;
import de.mpg.biochem.mars.molecule.MoleculeArchive;
import de.mpg.biochem.mars.molecule.MoleculeArchiveWindow;
import de.mpg.biochem.mars.util.MarsFigure;
import de.mpg.biochem.mars.fx.util.FijiLuts;
import javafx.animation.PauseTransition;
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
import javafx.scene.control.MenuButton;
import javafx.scene.control.MenuItem;
import javafx.scene.control.ProgressIndicator;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Spinner;
import javafx.scene.control.SpinnerValueFactory;
import javafx.scene.control.SplitPane;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.control.TitledPane;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.ToggleGroup;
import javafx.scene.control.Tooltip;
import javafx.scene.image.Image;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.ColumnConstraints;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.stage.FileChooser;
import javafx.util.Duration;
import javafx.util.StringConverter;

/**
 * Center pane tab for creating kymographs and montages of the selected
 * molecule. Settings are edited on the left and the figure is shown in the
 * center. Figures are generated in the background by running the script made
 * by the {@link KymographScriptBuilder} and are stored in the molecule record
 * together with the settings used, so they are shown again when the molecule
 * is selected.
 * <p>
 * Only one figure is generated at a time. Every generation is tied to the
 * molecule it was started for. If the selection changes, Generate is pressed
 * again or the archive is locked, the result of the running generation is
 * discarded.
 */
public class KymographPane {

	private static final ObjectMapper MAPPER = new ObjectMapper();
	private static final DateTimeFormatter CREATED_FORMAT = DateTimeFormatter
		.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneId.systemDefault());

	private static File lastExportDirectory;

	private final Context context;
	private final KymographScriptRunner runner;

	private final SplitPane rootPane;
	private final VBox sectionsBox;
	private final StackPane figurePane;
	private final FigureView figureView;
	private final Label placeholderLabel;
	private final TextArea errorArea;
	private final VBox busyBox;
	private final Label busyLabel;
	private final Label statusLabel;
	private final Button generateButton;
	private final MenuButton exportButton;
	private final Button addToCommentsButton;
	private final Button batchButton;
	private final CheckBox autoGenerateCheckBox;
	private final CheckBox keepSettingsCheckBox;

	private MoleculeArchive<?, ?, ?, ?> archive;
	private KymographArchiveType archiveType;
	private Molecule molecule;
	private KymographSettings settings = new KymographSettings();

	// Bumped whenever a running generation should be discarded.
	private long generation = 0;
	// Live updates while a display range slider is dragged, one at a time.
	private long liveGeneration = 0;
	private boolean liveRendering = false;
	private boolean liveRenderPending = false;
	private Thread worker;
	private boolean busy = false;
	private final PauseTransition autoGenerateDelay = new PauseTransition(
		Duration.millis(300));

	// Pushes settings into the controls. Listeners ignore changes while pushing.
	private final List<Runnable> pushers = new ArrayList<>();
	private boolean pushing = false;
	private final List<Runnable> visibilityUpdaters = new ArrayList<>();
	private final List<Section> sections = new ArrayList<>();

	/** How pixels are added when the image is enlarged. */
	private enum Interpolation {
			NONE, LINEAR, BICUBIC
	}

	/** How the time points of a montage are arranged. */
	private enum Arrangement {
			SINGLE_ROW, SINGLE_COLUMN, GRID
	}

	// Columns used when switching the montage to a grid.
	private int gridColumns = 5;
	// The factor used when interpolation is turned on.
	private double interpolationFactor = 2;

	private static final double SPINNER_WIDTH = 76;
	private static final double COMBO_WIDTH = 116;

	private RangeSlider frameSlider;
	private Spinner<Integer> frameMinSpinner;
	private Spinner<Integer> frameMaxSpinner;
	private boolean syncingFrames = false;
	private int numberOfFrames = 1;
	private ComboBox<Integer> filterChannelComboBox;
	private VBox channelsBox;
	// Recently built images by the source part of their script, so a figure can
	// be formatted again without reading the source.
	private static final int SOURCE_IMAGE_CACHE_SIZE = 5;
	private final Map<String, Object> sourceImages = new LinkedHashMap<String, Object>(
		16, 0.75f, true)
	{

		@Override
		protected boolean removeEldestEntry(Map.Entry<String, Object> eldest) {
			return size() > SOURCE_IMAGE_CACHE_SIZE;
		}
	};
	private TextField xAxisLabelField;

	public KymographPane(final Context context) {
		this.context = context;
		this.runner = new KymographScriptRunner(context);

		// Left side settings
		sectionsBox = new VBox();
		buildSections();

		ScrollPane settingsScrollPane = new ScrollPane(sectionsBox);
		settingsScrollPane.setFitToWidth(true);
		settingsScrollPane.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);

		autoGenerateCheckBox = new CheckBox("Auto-generate on select");
		autoGenerateCheckBox.setTooltip(new Tooltip(
			"Generate a figure when a molecule without one is selected."));

		keepSettingsCheckBox = new CheckBox("Keep settings when switching molecules");
		keepSettingsCheckBox.setTooltip(new Tooltip(
			"When on, the current settings stay when another molecule is selected.\nWhen off, the settings stored with that molecule's figure are loaded."));

		generateButton = new Button("Generate");
		generateButton.setDefaultButton(true);
		generateButton.setMaxWidth(Double.MAX_VALUE);
		generateButton.setOnAction(e -> {
			if (busy) cancel();
			else generate();
		});

		MenuItem exportPNG = new MenuItem("PNG...");
		exportPNG.setOnAction(e -> exportPNG());
		MenuItem exportSVG = new MenuItem("SVG...");
		exportSVG.setOnAction(e -> exportSVG());
		exportButton = new MenuButton("Export", null, exportPNG, exportSVG);
		exportButton.setMaxWidth(Double.MAX_VALUE);

		addToCommentsButton = new Button("Add to Comments");
		addToCommentsButton.setTooltip(new Tooltip(
			"Add the script for the current settings to a new Comments document."));
		addToCommentsButton.setMaxWidth(Double.MAX_VALUE);
		addToCommentsButton.setOnAction(e -> addToComments());

		batchButton = new Button("Batch...");
		batchButton.setTooltip(new Tooltip(
			"Generate figures for many molecules. The archive is locked while they are generated."));
		batchButton.setOnAction(e -> showBatchDialog());

		HBox buttonRow = new HBox(5, exportButton, addToCommentsButton,
			batchButton);
		HBox.setHgrow(exportButton, Priority.ALWAYS);
		HBox.setHgrow(addToCommentsButton, Priority.ALWAYS);

		VBox actionsBox = new VBox(6, autoGenerateCheckBox, keepSettingsCheckBox,
			generateButton, buttonRow);
		actionsBox.setPadding(new Insets(8));
		autoGenerateCheckBox.setAlignment(Pos.CENTER_LEFT);

		BorderPane settingsPane = new BorderPane();
		settingsPane.setCenter(settingsScrollPane);
		settingsPane.setBottom(actionsBox);
		settingsPane.setMinWidth(260);
		settingsPane.setPrefWidth(330);

		// Center figure
		figureView = new FigureView();

		ToggleButton fitButton = new ToggleButton("Fit");
		fitButton.setTooltip(new Tooltip("Fit the figure to the window."));
		ToggleButton actualSizeButton = new ToggleButton("1:1");
		actualSizeButton.setTooltip(new Tooltip("Show the figure at actual size."));
		// Neither is selected after zooming. Clicking the selected one keeps it.
		Runnable updateButtons = () -> {
			fitButton.setSelected(figureView.fittedProperty().get());
			actualSizeButton.setSelected(figureView.actualSizeProperty().get());
		};
		figureView.fittedProperty().addListener((ob, o, n) -> updateButtons.run());
		figureView.actualSizeProperty().addListener((ob, o, n) -> updateButtons
			.run());
		fitButton.setOnAction(e -> {
			figureView.fit();
			updateButtons.run();
		});
		actualSizeButton.setOnAction(e -> {
			figureView.showActualSize();
			updateButtons.run();
		});
		updateButtons.run();

		placeholderLabel = new Label();
		placeholderLabel.setWrapText(true);
		placeholderLabel.setStyle("-fx-text-fill: gray; -fx-font-size: 1.2em;");

		errorArea = new TextArea();
		errorArea.setEditable(false);
		errorArea.setWrapText(true);
		errorArea.setStyle("-fx-text-fill: #c62828; -fx-font-family: monospace;");

		ProgressIndicator progressIndicator = new ProgressIndicator();
		progressIndicator.setMaxSize(60, 60);
		// Otherwise the theme draws a box behind the spinner.
		ProgressIndicators.makeTransparent(progressIndicator);
		busyLabel = new Label();
		busyLabel.setWrapText(true);
		Button cancelButton = new Button("Cancel");
		cancelButton.setOnAction(e -> cancel());
		busyBox = new VBox(12, progressIndicator, busyLabel, cancelButton);
		busyBox.setAlignment(Pos.CENTER);
		busyBox.setMaxSize(Double.MAX_VALUE, Double.MAX_VALUE);
		busyBox.setStyle("-fx-background-color: rgba(127, 127, 127, 0.25);");
		busyBox.setVisible(false);

		figurePane = new StackPane(figureView, placeholderLabel, errorArea,
			busyBox);

		statusLabel = new Label();
		statusLabel.setStyle("-fx-text-fill: gray;");
		HBox.setHgrow(statusLabel, Priority.ALWAYS);
		statusLabel.setMaxWidth(Double.MAX_VALUE);
		HBox statusBar = new HBox(6, statusLabel, fitButton, actualSizeButton);
		statusBar.setAlignment(Pos.CENTER_LEFT);
		statusBar.setPadding(new Insets(4, 8, 4, 8));

		BorderPane centerPane = new BorderPane();
		centerPane.setCenter(figurePane);
		centerPane.setBottom(statusBar);

		rootPane = new SplitPane(settingsPane, centerPane);
		rootPane.setDividerPositions(0.25);
		SplitPane.setResizableWithParent(settingsPane, Boolean.FALSE);

		autoGenerateDelay.setOnFinished(e -> generate());

		pushSettings();
		showFigure(null);
	}

	public Node getNode() {
		return rootPane;
	}

	// ---------------------------------------------------------------------
	// Archive and selection

	/**
	 * Set the archive. Returns false if the archive type is not supported or
	 * mars-kymograph is not installed, in which case the tab should not be
	 * shown.
	 *
	 * @param archive The archive or null.
	 * @return True if figures can be created for this archive.
	 */
	public boolean setArchive(MoleculeArchive<?, ?, ?, ?> archive) {
		cancel();
		this.archive = archive;
		this.molecule = null;
		sourceImages.clear();
		KymographArchiveType type = KymographArchiveType.of(archive);
		archiveType = (type != null && type.isAvailable()) ? type : null;
		if (archiveType != null && !archiveType.supportsKymograph())
			settings.mode = Mode.MONTAGE;
		pushSettings();
		showFigure(null);
		return archiveType != null;
	}

	public String getTabName() {
		return (archiveType == null || archiveType.supportsKymograph())
			? "Kymograph" : "Montage";
	}

	/**
	 * Called whenever the molecule selection changes. Any running generation is
	 * discarded. The figure is shown by {@link #refresh()} once the tab is
	 * visible.
	 *
	 * @param molecule The selected molecule or null.
	 */
	public void setMolecule(Molecule molecule) {
		autoGenerateDelay.stop();
		if (busy) cancel();
		this.molecule = molecule;
	}

	/**
	 * Show the stored figure for the current molecule, loading its settings,
	 * or generate one if auto-generate is on.
	 */
	public void refresh() {
		if (archiveType == null) return;
		updateMoleculeInfo();
		MarsFigure figure = getFigure();
		if (figure != null && !keepSettingsCheckBox.isSelected()) {
			KymographSettings stored = KymographSettings.fromJson(figure
				.getSettings());
			if (!archiveType.supportsKymograph()) stored.mode = Mode.MONTAGE;
			settings = stored;
			updateMoleculeInfo();
		}
		else showPixelRangesOf(figure);
		pushSettings();
		showFigure(figure);
		if (figure == null && molecule != null && autoGenerateCheckBox
			.isSelected()) autoGenerateDelay.playFromStart();
	}

	/**
	 * Called when the archive is locked for a command or script. A running
	 * generation is discarded so it can't write into the archive while a
	 * command is running.
	 */
	public void onArchiveLocked() {
		autoGenerateDelay.stop();
		if (busy) cancel();
	}

	/**
	 * Use the pixel ranges of the figure, or none without a figure, so the
	 * settings kept from another record don't come with its pixel ranges.
	 */
	private void showPixelRangesOf(MarsFigure figure) {
		KymographSettings stored = figure == null ? null : KymographSettings
			.fromJson(figure.getSettings());
		for (ChannelSettings channel : settings.channels) {
			ChannelSettings from = stored == null ? null : stored.channels.stream()
				.filter(c -> c.channel == channel.channel).findFirst().orElse(null);
			channel.pixelMin = from == null ? null : from.pixelMin;
			channel.pixelMax = from == null ? null : from.pixelMax;
		}
	}

	private MarsFigure getFigure() {
		if (molecule == null) return null;
		return molecule.getFigure();
	}

	/**
	 * Update the channel and frame controls for the metadata of the current
	 * molecule.
	 */
	private void updateMoleculeInfo() {
		if (archive == null || molecule == null) return;
		MarsMetadata metadata = archive.getMetadata(molecule.getMetadataUID());
		if (metadata == null) return;
		settings.setNumberOfChannels(numberOfChannels(metadata));
		numberOfFrames = Math.max(1, metadata.getImage(0).getSizeT());
	}

	/**
	 * Figures are made from the N5 sources of the metadata, one channel per
	 * source.
	 */
	private static int numberOfChannels(MarsMetadata metadata) {
		int channels = (int) metadata.getBdvSources().stream().filter(s -> s
			.isN5()).count();
		return channels > 0 ? channels : Math.max(1, metadata.getImage(0)
			.getSizeC());
	}

	// ---------------------------------------------------------------------
	// Generation

	public void generate() {
		autoGenerateDelay.stop();
		if (archive == null || archiveType == null || molecule == null) return;
		if (busy) cancel();
		// A live update finishing later would show an older range.
		liveGeneration++;

		final String UID = molecule.getUID();
		final KymographSettings jobSettings = settings.copy();
		final long job = ++generation;
		KymographScriptBuilder builder = new KymographScriptBuilder(jobSettings,
			archiveType, UID).forMolecule(molecule).reportDisplayRanges(true);
		if (builder.getLocationError() != null) {
			showError(builder.getLocationError());
			return;
		}
		// Format the image from last time if the source settings are the same.
		final String sourceKey = builder.sourceKey();
		final Object sourceImage = sourceImages.get(sourceKey);
		final String script = sourceImage != null ? builder.useSourceImage(true)
			.build() : builder.outputSourceImage(true).build();
		final MoleculeArchive<?, ?, ?, ?> jobArchive = archive;

		// Formatting a cached image is quick, so skip the overlay to avoid a flash.
		setBusy(true, "Generating " + figureType(jobSettings) + " for " + UID +
			"...", sourceImage == null);
		worker = new Thread(() -> {
			KymographScriptRunner.Result result;
			try {
				result = runner.run(jobArchive, script, sourceImage);
			}
			catch (InterruptedException e) {
				return;
			}
			catch (Exception e) {
				result = new KymographScriptRunner.Result(null, null, e.toString());
			}
			final KymographScriptRunner.Result finalResult = result;
			Platform.runLater(() -> finish(job, UID, sourceKey, jobSettings,
				finalResult));
		}, "Mars kymograph " + UID);
		worker.setDaemon(true);
		worker.start();
	}

	private void finish(long job, String UID, String sourceKey,
		KymographSettings jobSettings, KymographScriptRunner.Result result)
	{
		// The selection changed or the generation was cancelled.
		if (job != generation) return;
		setBusy(false, null);
		worker = null;

		if (!result.isSuccess()) {
			showError(result.getError());
			return;
		}

		// Keep the display ranges that were calculated so they can be adjusted.
		if (result.getSourceImage() != null) sourceImages.put(sourceKey, result
			.getSourceImage());
		applyDisplayRanges(jobSettings, result);
		boolean rangesChanged = applyDisplayRanges(settings, result);
		// While the same image is formatted again, the controls are left alone
		// rather than rebuilt under the mouse.
		if (result.getSourceImage() != null || rangesChanged) pushSettings();

		if (molecule == null || !molecule.getUID().equals(UID)) return;

		// Stored on the selected record, which is saved like any other edit.
		MarsFigure figure = new MarsFigure(figureType(jobSettings), jobSettings
			.toJson(), result.getImage());
		figure.setGenerator(generatorName());
		molecule.setFigure(figure);
		rootPane.fireEvent(new FigureChangedEvent(figure));
		showFigure(figure);
	}

	/**
	 * @return Whether an automatic range or a pixel range is different now.
	 */
	private static boolean applyDisplayRanges(KymographSettings s,
		KymographScriptRunner.Result result)
	{
		boolean changed = false;
		for (Map.Entry<Integer, double[]> range : result.getDisplayRanges()
			.entrySet())
		{
			ChannelSettings channel = s.getChannel(range.getKey());
			if (channel.autoDisplayRange) {
				changed |= channel.displayRangeMin != range.getValue()[0] ||
					channel.displayRangeMax != range.getValue()[1];
				channel.displayRangeMin = range.getValue()[0];
				channel.displayRangeMax = range.getValue()[1];
			}
		}
		// Kept with the settings so the slider matches the figure they belong to.
		for (Map.Entry<Integer, double[]> range : result.getPixelRanges()
			.entrySet())
		{
			ChannelSettings channel = s.getChannel(range.getKey());
			changed |= !Double.valueOf(range.getValue()[0]).equals(channel.pixelMin) ||
				!Double.valueOf(range.getValue()[1]).equals(channel.pixelMax);
			channel.pixelMin = range.getValue()[0];
			channel.pixelMax = range.getValue()[1];
		}
		return changed;
	}

	// ---------------------------------------------------------------------
	// Batch

	/**
	 * Ask which molecules to generate figures for and generate them while the
	 * archive is locked.
	 */
	public void showBatchDialog() {
		if (archive == null || archiveType == null) {
			new RoverErrorDialog(rootPane.getScene().getWindow(),
				"Figures are not available for this archive. Kymographs and montages need mars-kymograph and a DNA, single-molecule or transverse flow archive.")
					.show();
			return;
		}
		GenerateFiguresDialog dialog = new GenerateFiguresDialog(rootPane
			.getScene().getWindow(), archive.properties().getTagSet(), getTabName()
				.toLowerCase());
		dialog.showAndWait().ifPresent(this::generateBatch);
	}

	@SuppressWarnings({ "unchecked", "rawtypes" })
	private void generateBatch(GenerateFiguresDialog.Options options) {
		final KymographSettings current = settings.copy();
		final MoleculeArchive<?, ?, ?, ?> batchArchive = archive;
		final KymographArchiveType type = archiveType;

		Runnable task = () -> {
			MoleculeArchiveWindow window = batchArchive.getWindow();
			List<String> UIDs = batchArchive.getMoleculeUIDs().stream().filter(
				UID -> options.getTags().isEmpty() || options.getTags().stream()
					.anyMatch(tag -> batchArchive.moleculeHasTag(UID, tag))).collect(
						Collectors.toList());

			int generated = 0;
			int skipped = 0;
			List<String> failed = new ArrayList<>();
			for (int i = 0; i < UIDs.size(); i++) {
				String UID = UIDs.get(i);
				if (window != null) {
					window.updateLockMessage("Generating " + (i + 1) + " / " + UIDs
						.size() + "...");
					window.setProgress((double) i / UIDs.size());
				}

				Molecule batchMolecule = batchArchive.get(UID);
				MarsFigure existing = batchMolecule.getFigure();
				if (existing != null && !options.overwrite()) {
					skipped++;
					continue;
				}

				KymographSettings s = (options.useStoredSettings() &&
					existing != null) ? KymographSettings.fromJson(existing
						.getSettings()) : current.copy();
				if (!type.supportsKymograph()) s.mode = Mode.MONTAGE;
				MarsMetadata metadata = batchArchive.getMetadata(batchMolecule
					.getMetadataUID());
				if (metadata != null) s.setNumberOfChannels(numberOfChannels(
					metadata));

				final KymographScriptBuilder builder = new KymographScriptBuilder(s,
					type, UID).forMolecule(batchMolecule).reportDisplayRanges(true);
				if (builder.getLocationError() != null) {
					failed.add(UID);
					if (window != null) window.logln(builder.getLocationError());
					continue;
				}
				KymographScriptRunner.Result result;
				try {
					result = runner.run(batchArchive, builder.build());
				}
				catch (InterruptedException e) {
					break;
				}
				catch (Exception e) {
					result = new KymographScriptRunner.Result(null, null, e.toString());
				}

				if (!result.isSuccess()) {
					failed.add(UID);
					if (window != null) window.logln("Could not generate a figure for " +
						UID + ": " + result.getError());
					continue;
				}
				applyDisplayRanges(s, result);
				MarsFigure figure = new MarsFigure(s.mode == Mode.KYMOGRAPH && type.supportsKymograph() ? "kymograph"
						: "montage", s.toJson(), result.getImage());
				figure.setGenerator(generatorName());
				batchMolecule.setFigure(figure);
				((MoleculeArchive) batchArchive).put(batchMolecule);
				generated++;
			}

			if (window != null) window.logln("Generated " + generated +
				" figures" + (skipped > 0 ? ", skipped " + skipped +
					" molecules that already had one" : "") + (failed.isEmpty() ? "."
						: ", " + failed.size() + " failed: " + String.join(", ",
							failed)));
			Platform.runLater(() -> rootPane.fireEvent(new FigureChangedEvent(
				null)));
		};

		rootPane.fireEvent(new RunMoleculeArchiveTaskEvent((MoleculeArchive) batchArchive,
			task, "Generating " + getTabName().toLowerCase() + "s..."));
	}

	public void cancel() {
		generation++;
		liveGeneration++;
		if (worker != null) worker.interrupt();
		worker = null;
		if (busy) {
			setBusy(false, null);
			showFigure(getFigure());
		}
	}

	private void setBusy(boolean busy, String message) {
		setBusy(busy, message, true);
	}

	private void setBusy(boolean busy, String message, boolean showOverlay) {
		this.busy = busy;
		busyBox.setVisible(busy && showOverlay);
		// Keep the busy message clear of the placeholder or error text behind it.
		if (busy) errorArea.setVisible(false);
		placeholderLabel.setVisible(!busy && figureView.getImage() == null &&
			!errorArea.isVisible());
		busyLabel.setText(message);
		generateButton.setText(busy ? "Cancel" : "Generate");
		exportButton.setDisable(busy || getFigure() == null);
	}

	private String figureType(KymographSettings s) {
		return (s.mode == Mode.KYMOGRAPH && archiveType.supportsKymograph())
			? "kymograph" : "montage";
	}

	private static String generatorName() {
		String version = null;
		try {
			version = Class.forName(KymographArchiveType.KYMOGRAPH_PACKAGE +
				".ImageFormatter").getPackage().getImplementationVersion();
		}
		catch (ClassNotFoundException | LinkageError e) {
			// Leave the version out.
		}
		return "mars-kymograph" + (version != null ? " " + version : "");
	}

	// ---------------------------------------------------------------------
	// Display

	private void showFigure(MarsFigure figure) {
		errorArea.setVisible(false);
		Image image = figure != null ? decode(figure.getImage()) : null;
		figureView.setImage(image);
		figureView.setVisible(image != null);
		placeholderLabel.setVisible(image == null);
		if (archiveType == null) placeholderLabel.setText(
			"Figures are not available for this archive.");
		else if (molecule == null) placeholderLabel.setText("Select a " +
			archiveType.getRecordName() + " to create a " + getTabName()
				.toLowerCase() + ".");
		else placeholderLabel.setText("No " + getTabName().toLowerCase() +
			" has been generated for this " + archiveType.getRecordName() +
			" yet. Press Generate.");

		if (figure != null) statusLabel.setText(figure.getType() + " · " +
			(figure.getCreated() != null ? CREATED_FORMAT.format(figure
				.getCreated()) : "") + (image != null ? " · " + (int) image
					.getWidth() + " x " + (int) image.getHeight() + " px" : ""));
		else statusLabel.setText("");

		exportButton.setDisable(busy || figure == null);
		generateButton.setDisable(archiveType == null || molecule == null);
		batchButton.setDisable(archiveType == null);
		addToCommentsButton.setDisable(archiveType == null || molecule == null);
	}

	private void showError(String error) {
		figureView.setVisible(false);
		placeholderLabel.setVisible(false);
		errorArea.setText("The figure could not be generated.\n\n" + error);
		errorArea.setVisible(true);
	}

	private static Image decode(String dataURI) {
		byte[] bytes = decodeBytes(dataURI);
		if (bytes == null) return null;
		Image image = new Image(new ByteArrayInputStream(bytes));
		return image.isError() ? null : image;
	}

	private static byte[] decodeBytes(String dataURI) {
		if (dataURI == null || dataURI.isEmpty()) return null;
		int comma = dataURI.indexOf(',');
		try {
			return Base64.getDecoder().decode(comma >= 0 ? dataURI.substring(comma +
				1) : dataURI);
		}
		catch (IllegalArgumentException e) {
			return null;
		}
	}

	// ---------------------------------------------------------------------
	// Export and scripts

	private File chooseFile(String extension, String description) {
		MarsFigure figure = getFigure();
		if (figure == null) return null;
		FileChooser fileChooser = new FileChooser();
		fileChooser.setTitle("Export " + figure.getType());
		if (lastExportDirectory != null && lastExportDirectory.exists())
			fileChooser.setInitialDirectory(lastExportDirectory);
		fileChooser.setInitialFileName(molecule.getUID() + "_" + figure.getType() +
			"." + extension);
		fileChooser.getExtensionFilters().add(new FileChooser.ExtensionFilter(
			description, "*." + extension));
		File file = fileChooser.showSaveDialog(rootPane.getScene().getWindow());
		if (file != null) lastExportDirectory = file.getParentFile();
		return file;
	}

	private void exportPNG() {
		MarsFigure figure = getFigure();
		File file = chooseFile("png", "PNG image");
		if (file == null) return;
		try {
			Files.write(file.toPath(), decodeBytes(figure.getImage()));
		}
		catch (IOException e) {
			showError("Could not write " + file.getAbsolutePath() + "\n" + e
				.getMessage());
		}
	}

	/**
	 * SVG files are created by generating the figure again with the settings
	 * stored with it.
	 */
	private void exportSVG() {
		MarsFigure figure = getFigure();
		File file = chooseFile("svg", "SVG vector image");
		if (file == null) return;
		if (busy) cancel();

		final long job = ++generation;
		final String script = new KymographScriptBuilder(KymographSettings
			.fromJson(figure.getSettings()), archiveType, molecule.getUID())
				.forMolecule(molecule).saveAsSVG(file.getAbsolutePath()).build();
		final MoleculeArchive<?, ?, ?, ?> jobArchive = archive;
		setBusy(true, "Exporting " + file.getName() + "...");
		worker = new Thread(() -> {
			KymographScriptRunner.Result result;
			try {
				result = runner.run(jobArchive, script);
			}
			catch (InterruptedException e) {
				return;
			}
			catch (Exception e) {
				result = new KymographScriptRunner.Result(null, null, e.toString());
			}
			final KymographScriptRunner.Result finalResult = result;
			Platform.runLater(() -> {
				if (job != generation) return;
				setBusy(false, null);
				worker = null;
				if (!finalResult.isSuccess()) showError(finalResult.getError());
			});
		}, "Mars kymograph export");
		worker.setDaemon(true);
		worker.start();
	}

	private void addToComments() {
		if (molecule == null || archiveType == null) return;
		String markdown = "# " + getTabName() + " " + molecule.getUID() + "\n\n" +
			new KymographScriptBuilder(settings, archiveType, molecule.getUID())
				.forMolecule(molecule).buildFencedCodeBlock();
		rootPane.fireEvent(new AddDocumentEvent(getTabName() + " " + molecule
			.getUID(), markdown));
	}

	// ---------------------------------------------------------------------
	// State saved in the rover file

	public String getState() {
		ObjectNode state = MAPPER.createObjectNode();
		try {
			state.set("settings", MAPPER.readTree(settings.toJson()));
		}
		catch (IOException e) {
			// Settings are always valid json.
		}
		state.put("autoGenerate", autoGenerateCheckBox.isSelected());
		state.put("keepSettings", keepSettingsCheckBox.isSelected());
		ObjectNode expanded = state.putObject("expandedSections");
		for (Section section : sections)
			expanded.put(section.titledPane.getText(), section.titledPane
				.isExpanded());
		return state.toString();
	}

	public void setState(String json) {
		try {
			JsonNode state = MAPPER.readTree(json);
			if (state.has("settings")) settings = KymographSettings.fromJson(state
				.get("settings").toString());
			if (state.has("autoGenerate")) autoGenerateCheckBox.setSelected(state
				.get("autoGenerate").asBoolean());
			if (state.has("keepSettings")) keepSettingsCheckBox.setSelected(state.get(
				"keepSettings").asBoolean());
			JsonNode expanded = state.get("expandedSections");
			if (expanded != null) for (Section section : sections)
				if (expanded.has(section.titledPane.getText())) section.titledPane
					.setExpanded(expanded.get(section.titledPane.getText()).asBoolean());
			pushSettings();
		}
		catch (IOException e) {
			// Keep the defaults.
		}
	}

	// ---------------------------------------------------------------------
	// Settings controls

	private void pushSettings() {
		pushing = true;
		try {
			if (archiveType != null && !archiveType.supportsKymograph())
				settings.mode = Mode.MONTAGE;
			pushers.forEach(Runnable::run);
			rebuildChannels();
			updateFrameSlider();
			visibilityUpdaters.forEach(Runnable::run);
		}
		finally {
			pushing = false;
		}
	}

	private boolean isKymograph() {
		return settings.mode == Mode.KYMOGRAPH && (archiveType == null ||
			archiveType.supportsKymograph());
	}

	private boolean supportsOutlines() {
		return KymographScriptBuilder.supportsOutlines(archiveType);
	}

	private boolean isSingleMolecule() {
		return archiveType == KymographArchiveType.SINGLE_MOLECULE;
	}

	private void buildSections() {
		// Figure
		Section figure = new Section("Figure", true);
		ToggleGroup modeGroup = new ToggleGroup();
		ToggleButton kymographButton = new ToggleButton("Kymograph");
		ToggleButton montageButton = new ToggleButton("Montage");
		kymographButton.setToggleGroup(modeGroup);
		montageButton.setToggleGroup(modeGroup);
		modeGroup.selectedToggleProperty().addListener((ob, o, n) -> {
			if (n == null) {
				o.setSelected(true);
				return;
			}
			if (pushing) return;
			settings.mode = n == kymographButton ? Mode.KYMOGRAPH : Mode.MONTAGE;
			visibilityUpdaters.forEach(Runnable::run);
		});
		pushers.add(() -> (settings.mode == Mode.KYMOGRAPH ? kymographButton
			: montageButton).setSelected(true));
		HBox modeBox = new HBox(kymographButton, montageButton);
		figure.add("Type", modeBox, () -> archiveType == null || archiveType
			.supportsKymograph());

		TextField titleField = new TextField();
		titleField.setPromptText("Molecule UID");
		titleField.textProperty().addListener((ob, o, n) -> {
			if (!pushing) settings.title = n.isEmpty() ? null : n;
		});
		pushers.add(() -> titleField.setText(settings.title == null ? ""
			: settings.title));
		figure.add("Title", titleField);

		// Source
		Section source = new Section("Source", true);
		source.add("Projection width", row(intField(1, 1000,
			() -> settings.projectionWidth, v -> settings.projectionWidth = v),
			pixels()), this::isKymograph);
		source.add("Border", row(new Label("W"), intField(0, 1000,
			() -> settings.borderWidth, v -> settings.borderWidth = v), new Label(
				"H"), intField(0, 1000, () -> settings.borderHeight,
					v -> settings.borderHeight = v), pixels()), () -> !isKymograph() &&
						!isSingleMolecule());
		source.add("Spot radius", row(intField(1, 1000, () -> settings.spotRadius,
			v -> settings.spotRadius = v), pixels()), this::isSingleMolecule);
		ComboBox<String> xLocation = locationField("X",
			() -> settings.xLocationSource, v -> settings.xLocationSource = v);
		ComboBox<String> yLocation = locationField("Y",
			() -> settings.yLocationSource, v -> settings.yLocationSource = v);
		source.add("Location", row(new Label("X"), xLocation, new Label("Y"),
			yLocation), this::isSingleMolecule);
		source.add("", checkBox("From parameters",
			() -> settings.locationFromParameters,
			v -> settings.locationFromParameters = v), this::isSingleMolecule);

		// Time points
		Section frames = new Section("Time points", true);
		frameSlider = new RangeSlider(0, 1, 0, 1);
		// Not snapping to ticks, so every time point can be reached.
		frameSlider.setSnapToTicks(false);
		frameSlider.setBlockIncrement(1);
		frameSlider.setMaxWidth(Double.MAX_VALUE);
		frameMinSpinner = new Spinner<>(0, 1, 0);
		frameMaxSpinner = new Spinner<>(0, 1, 1);
		for (Spinner<Integer> spinner : List.of(frameMinSpinner, frameMaxSpinner)) {
			spinner.setEditable(true);
			compact(spinner);
			commitOnFocusLost(spinner);
		}
		frameMinSpinner.setTooltip(new Tooltip("First time point"));
		frameMaxSpinner.setTooltip(new Tooltip("Last time point"));
		ChangeListener<Number> frameListener = (ob, o, n) -> {
			if (syncingFrames) return;
			setFrameRange((int) Math.round(frameSlider.getLowValue()), (int) Math
				.round(frameSlider.getHighValue()));
		};
		frameSlider.lowValueProperty().addListener(frameListener);
		frameSlider.highValueProperty().addListener(frameListener);
		ChangeListener<Integer> spinnerListener = (ob, o, n) -> {
			if (syncingFrames || n == null) return;
			setFrameRange(frameMinSpinner.getValue(), frameMaxSpinner.getValue());
		};
		frameMinSpinner.valueProperty().addListener(spinnerListener);
		frameMaxSpinner.valueProperty().addListener(spinnerListener);
		frames.add("Range", frameSlider);
		frames.add("", row(new Label("from"), frameMinSpinner, new Label("to"),
			frameMaxSpinner));
		Label reductionBy = new Label("by");
		Spinner<Integer> reductionFactor = intField(1, 10000,
			() -> settings.frameReductionFactor,
			v -> settings.frameReductionFactor = v);
		reductionFactor.setTooltip(new Tooltip(
			"Number of time points to skip, average or sum."));
		showWhen(() -> settings.frameReduction != FrameReduction.NONE, reductionBy,
			reductionFactor);
		frames.add("Reduction", row(enumField(FrameReduction.values(),
			() -> settings.frameReduction, v -> settings.frameReduction = v),
			reductionBy, reductionFactor));

		// Processing
		Section processing = new Section("Processing", false);
		Label filterSizeLabel = new Label("size");
		Spinner<Double> filterSize = doubleField(0.1, 1000, 0.5,
			() -> settings.filterSize, v -> settings.filterSize = v);
		showWhen(() -> settings.filter != Filter.NONE, filterSizeLabel, filterSize);
		processing.add("Filter", row(enumField(Filter.values(),
			() -> settings.filter, v -> settings.filter = v), filterSizeLabel,
			filterSize));
		filterChannelComboBox = new ComboBox<>();
		filterChannelComboBox.setPrefWidth(COMBO_WIDTH);
		filterChannelComboBox.setMaxWidth(Region.USE_PREF_SIZE);
		filterChannelComboBox.setConverter(new StringConverter<Integer>() {

			@Override
			public String toString(Integer c) {
				return c == null || c == 0 ? "All" : String.valueOf(c);
			}

			@Override
			public Integer fromString(String string) {
				return null;
			}
		});
		filterChannelComboBox.valueProperty().addListener((ob, o, n) -> {
			if (!pushing && n != null) settings.filterChannel = n;
		});
		processing.add("Filter channel", filterChannelComboBox,
			() -> !isKymograph() && settings.filter != Filter.NONE);
		ComboBox<Interpolation> interpolation = enumField(
			KymographScriptBuilder.SUPPORTS_BICUBIC ? Interpolation.values()
				: new Interpolation[] { Interpolation.NONE, Interpolation.LINEAR },
			() -> settings.interpolation <= 1 ? Interpolation.NONE
				: settings.bicubicInterpolation ? Interpolation.BICUBIC
					: Interpolation.LINEAR, v -> {
						settings.interpolation = v == Interpolation.NONE ? 1
							: interpolationFactor;
						settings.bicubicInterpolation = v == Interpolation.BICUBIC;
					});
		interpolation.setTooltip(new Tooltip(
			"How pixels are added in between when the image is enlarged. Bicubic is smoother than linear."));
		Label factorLabel = new Label("factor");
		Spinner<Double> factor = doubleField(1.5, 20, 0.5, () -> {
			if (settings.interpolation > 1) interpolationFactor =
				settings.interpolation;
			return interpolationFactor;
		}, v -> {
			interpolationFactor = v;
			if (settings.interpolation > 1) settings.interpolation = v;
		});
		showWhen(() -> settings.interpolation > 1, factorLabel, factor);
		processing.add("Interpolation", row(interpolation, factorLabel, factor));

		// Layout
		Section layout = new Section("Layout", false);
		ComboBox<Arrangement> arrangement = enumField(Arrangement.values(),
			() -> settings.columns > 0 ? Arrangement.GRID : settings.horizontalLayout
				? Arrangement.SINGLE_ROW : Arrangement.SINGLE_COLUMN, v -> {
					settings.horizontalLayout = v != Arrangement.SINGLE_COLUMN;
					settings.columns = v == Arrangement.GRID ? gridColumns : -1;
				});
		arrangement.setTooltip(new Tooltip(
			"How the time points of the montage are arranged."));
		Label columnsLabel = new Label("columns");
		Spinner<Integer> columns = intField(1, 10000, () -> settings.columns > 0
			? settings.columns : gridColumns, v -> {
				gridColumns = v;
				if (settings.columns > 0) settings.columns = v;
			});
		showWhen(() -> settings.columns > 0, columnsLabel, columns);
		layout.add("Arrange", row(arrangement, columnsLabel, columns),
			() -> !isKymograph());
		layout.add("Spacing", row(intField(0, 1000, () -> settings.spacing,
			v -> settings.spacing = v), pixels()), () -> !isKymograph());
		ComboBox<KymographSettings.Orientation> orientation = enumField(
			KymographSettings.Orientation.values(), () -> settings.orientation,
			v -> settings.orientation = v);
		orientation.setTooltip(new Tooltip(
			"Horizontal keeps time running left to right. The vertical options rotate the figure by 90 degrees to the left or right."));
		layout.add("Orientation", orientation);
		CheckBox horizontalReflection = checkBox("Horizontal",
			() -> settings.horizontalReflection,
			v -> settings.horizontalReflection = v);
		showWhen(() -> !isKymograph(), horizontalReflection);
		layout.add("Reflect", row(checkBox("Vertical",
			() -> settings.verticalReflection, v -> settings.verticalReflection = v),
			horizontalReflection));

		// Channels
		Section channels = new Section("Channels", true);
		channelsBox = new VBox(4);
		channels.addFull(channelsBox);

		// Axes
		Section axes = new Section("Axes", false);
		axes.add("", checkBox("Show x axis", () -> settings.showXAxis,
			v -> settings.showXAxis = v));
		xAxisLabelField = textField(() -> settings.xAxisLabel,
			v -> settings.xAxisLabel = v);
		axes.add("X label", xAxisLabelField, () -> settings.showXAxis);
		axes.add("", checkBox("Automatic range from time",
			() -> settings.autoXAxisRange, v -> settings.autoXAxisRange = v),
			() -> settings.showXAxis);
		axes.add("Time unit", enumField(KymographSettings.TimeUnit.values(),
			() -> settings.timeUnit, v -> {
				// Follow the unit if the label is still one of the defaults.
				if (timeLabel(settings.timeUnit).equals(settings.xAxisLabel)) {
					settings.xAxisLabel = timeLabel(v);
					xAxisLabelField.setText(settings.xAxisLabel);
				}
				settings.timeUnit = v;
			}),
			() -> settings.showXAxis && settings.autoXAxisRange);
		axes.add("X range", row(doubleField(-1e9, 1e9, 1, () -> settings.xAxisMin,
			v -> settings.xAxisMin = v), new Label("to"), doubleField(-1e9, 1e9, 1,
				() -> settings.xAxisMax, v -> settings.xAxisMax = v)),
			() -> settings.showXAxis && !settings.autoXAxisRange);
		axes.add("X step", stepAndPrecision(() -> settings.xStepSize,
			v -> settings.xStepSize = v, () -> settings.xAxisPrecision,
			v -> settings.xAxisPrecision = v), () -> settings.showXAxis);

		axes.add("", checkBox("Show y axis", () -> settings.showYAxis,
			v -> settings.showYAxis = v));
		axes.add("Y label", textField(() -> settings.yAxisLabel,
			v -> settings.yAxisLabel = v), () -> settings.showYAxis);
		CheckBox autoYRange = checkBox("Automatic range in image pixels",
			() -> settings.autoYAxisRange, v -> settings.autoYAxisRange = v);
		autoYRange.setTooltip(new Tooltip(
			"Label the y axis from 0 to the height of the region in image pixels.\nTurn off to enter your own range, for example in kb or µm."));
		axes.add("", autoYRange, () -> settings.showYAxis);
		axes.add("Y range", row(doubleField(-1e9, 1e9, 1, () -> settings.yAxisMin,
			v -> settings.yAxisMin = v), new Label("to"), doubleField(-1e9, 1e9, 1,
				() -> settings.yAxisMax, v -> settings.yAxisMax = v)),
			() -> settings.showYAxis && !settings.autoYAxisRange);
		axes.add("Y step", stepAndPrecision(() -> settings.yStepSize,
			v -> settings.yStepSize = v, () -> settings.yAxisPrecision,
			v -> settings.yAxisPrecision = v), () -> settings.showYAxis);

		// Style
		Section style = new Section("Style", false);
		Spinner<Integer> resolution = intField(1, 50, () -> settings.rescale,
			v -> settings.rescale = v);
		resolution.setTooltip(new Tooltip(
			"Output pixels per image pixel. Higher values give a larger, sharper image with the same layout."));
		style.add("Resolution", row(resolution, new Label("x")));
		style.add("", row(checkBox("Dark theme", () -> settings.darkTheme,
			v -> settings.darkTheme = v), checkBox("Stack channels",
				() -> settings.channelStack, v -> settings.channelStack = v)));
		style.add("Stack spacing", row(intField(0, 1000,
			() -> settings.channelStackSpacing,
			v -> settings.channelStackSpacing = v), pixels()),
			() -> settings.channelStack);
		style.add("Font size", row(new Label("Axis"), intField(4, 200,
			() -> settings.axisFontSize, v -> settings.axisFontSize = v), new Label(
				"Label"), intField(4, 200, () -> settings.labelFontSize,
					v -> settings.labelFontSize = v)));
		style.add("", row(new Label("Title"), intField(4, 200,
			() -> settings.titleFontSize, v -> settings.titleFontSize = v)));
		style.add("Axis line", row(doubleField(0.25, 50, 0.25,
			() -> settings.axisLineWidth, v -> settings.axisLineWidth = v),
			pixels()));
		style.add("Ticks", row(new Label("Length"), intField(0, 100,
			() -> settings.tickLength, v -> settings.tickLength = v), new Label(
				"Width"), doubleField(0.25, 50, 0.25, () -> settings.tickLineWidth,
					v -> settings.tickLineWidth = v)));
		style.add("Outlines", row(outlineCheckBox(), outlineColorPicker()),
			this::supportsOutlines);
		style.add("", row(new Label("Width"), doubleField(0.25, 50, 0.25,
			() -> settings.outlineLineWidth, v -> {
				settings.outlineLineWidth = v;
				updateFigureQuickly();
			}), pixels()), this::supportsOutlines);

		for (Section section : sections)
			sectionsBox.getChildren().add(section.titledPane);
	}

	private HBox stepAndPrecision(DoubleSupplier stepGetter,
		DoubleConsumer stepSetter, IntSupplier precisionGetter,
		IntConsumer precisionSetter)
	{
		Spinner<Double> step = doubleField(0, 1e9, 1, stepGetter, stepSetter);
		step.setTooltip(new Tooltip("Distance between ticks. 0 chooses it automatically."));
		Spinner<Integer> precision = intField(0, 10, precisionGetter,
			precisionSetter);
		precision.setTooltip(new Tooltip("Number of decimals in the tick labels."));
		return row(step, new Label("decimals"), precision);
	}

	private static String timeLabel(KymographSettings.TimeUnit unit) {
		switch (unit) {
			case MINUTES:
				return "Time (min)";
			case FRAMES:
				return "T";
			default:
				return "Time (s)";
		}
	}

	private void updateFrameSlider() {
		int max = Math.max(1, numberOfFrames - 1);
		frameSlider.setMax(max);
		frameSlider.setMajorTickUnit(Math.max(1, max / 10.0));
		((SpinnerValueFactory.IntegerSpinnerValueFactory) frameMinSpinner
			.getValueFactory()).setMax(max);
		((SpinnerValueFactory.IntegerSpinnerValueFactory) frameMaxSpinner
			.getValueFactory()).setMax(max);
		int low = Math.max(0, Math.min(settings.minT, max));
		int high = settings.maxT < 0 ? max : Math.min(settings.maxT, max);
		setFrameRange(low, high);
	}

	/**
	 * Set the time point range on the slider, the spinners and, unless the
	 * settings are being pushed into the controls, the settings.
	 */
	private void setFrameRange(int low, int high) {
		int max = Math.max(1, numberOfFrames - 1);
		low = Math.max(0, Math.min(low, max));
		high = Math.max(low, Math.min(high, max));
		syncingFrames = true;
		try {
			// Order the updates so the low value never exceeds the high value.
			if (low > frameSlider.getHighValue()) {
				frameSlider.setHighValue(high);
				frameSlider.setLowValue(low);
			}
			else {
				frameSlider.setLowValue(low);
				frameSlider.setHighValue(high);
			}
			frameMinSpinner.getValueFactory().setValue(low);
			frameMaxSpinner.getValueFactory().setValue(high);
		}
		finally {
			syncingFrames = false;
		}
		if (pushing) return;
		settings.minT = low;
		settings.maxT = high >= max ? -1 : high;
	}

	private void rebuildChannels() {
		channelsBox.getChildren().clear();
		Integer filterChannel = settings.filterChannel;
		filterChannelComboBox.getItems().clear();
		filterChannelComboBox.getItems().add(0);

		List<String> luts = FijiLuts.names();

		for (ChannelSettings channel : settings.channels) {
			filterChannelComboBox.getItems().add(channel.channel);

			CheckBox visible = new CheckBox("C" + channel.channel);
			visible.setMinWidth(Region.USE_PREF_SIZE);
			visible.setTooltip(new Tooltip("Show channel " + channel.channel));
			visible.setSelected(channel.visible);
			visible.selectedProperty().addListener((ob, o, n) -> channel.visible = n);

			// Only existing LUTs can be picked. Typing filters the list.
			SearchableComboBox<String> lut = new SearchableComboBox<>();
			lut.getItems().addAll(luts);
			if (channel.lut != null && !lut.getItems().contains(channel.lut)) lut
				.getItems().add(channel.lut);
			lut.setValue(channel.lut);
			lut.setPrefWidth(COMBO_WIDTH);
			lut.setMinWidth(60);
			lut.valueProperty().addListener((ob, o, n) -> {
				if (n != null && !n.isEmpty()) channel.lut = n;
			});

			CheckBox auto = new CheckBox("Auto");
			auto.setMinWidth(Region.USE_PREF_SIZE);
			auto.setSelected(channel.autoDisplayRange);
			auto.setTooltip(new Tooltip(
				"Calculate the display range automatically."));

			// The range used last time, shown while the range is automatic.
			Label autoRange = new Label(KymographScriptBuilder.number(
				channel.displayRangeMin) + " - " + KymographScriptBuilder.number(
					channel.displayRangeMax));
			autoRange.setStyle("-fx-opacity: 0.6;");
			autoRange.setTooltip(new Tooltip("Display range used last time"));

			TextField min = numberTextField(channel.displayRangeMin,
				v -> channel.displayRangeMin = v);
			TextField max = numberTextField(channel.displayRangeMax,
				v -> channel.displayRangeMax = v);
			Button full = new Button("Full");
			full.setTooltip(new Tooltip(
				"Set the range to the lowest and highest pixel value"));
			VBox range = new VBox(2, displayRangeSlider(channel, min, max, full), row(
				new Label("Min"), min, new Label("Max"), max, full));
			range.setPadding(new Insets(0, 0, 2, 24));

			Runnable updateAuto = () -> {
				boolean isAuto = channel.autoDisplayRange;
				autoRange.setVisible(isAuto && channel.displayRangeMax > channel.displayRangeMin &&
					!(channel.displayRangeMin == 0 && channel.displayRangeMax == 1));
				range.setVisible(!isAuto);
				range.setManaged(!isAuto);
			};
			updateAuto.run();
			auto.selectedProperty().addListener((ob, o, n) -> {
				channel.autoDisplayRange = n;
				updateAuto.run();
				// Like the slider and the fields of the range.
				updateFigureQuickly();
			});

			channelsBox.getChildren().add(new VBox(2, row(visible, lut, auto,
				autoRange), range));
		}
		filterChannelComboBox.setValue(filterChannelComboBox.getItems().contains(
			filterChannel) ? filterChannel : 0);
	}

	private CheckBox outlineCheckBox() {
		CheckBox show = checkBox("Show", () -> settings.showOutlines,
			v -> settings.showOutlines = v);
		show.setTooltip(new Tooltip("Draw the object's outline on each time point"));
		show.selectedProperty().addListener((ob, o, n) -> {
			if (!pushing) updateFigureQuickly();
		});
		return show;
	}

	private ColorPicker outlineColorPicker() {
		ColorPicker picker = new ColorPicker(Color.web(settings.outlineColor));
		picker.getStyleClass().add("button");
		picker.setPrefWidth(COMBO_WIDTH);
		picker.valueProperty().addListener((ob, o, n) -> {
			if (pushing || n == null) return;
			settings.outlineColor = String.format("#%02x%02x%02x", Math.round(n
				.getRed() * 255), Math.round(n.getGreen() * 255), Math.round(n
					.getBlue() * 255));
			updateFigureQuickly();
		});
		pushers.add(() -> picker.setValue(Color.web(settings.outlineColor)));
		return picker;
	}

	/**
	 * A slider for the display range of a channel, kept in sync with the min and
	 * max fields. It spans the pixel values of the last figure, or the 16-bit
	 * range before a figure was generated, and the ends are labeled. Values
	 * outside that range can be typed into the fields and widen the slider. The
	 * button sets the range of the pixel values.
	 */
	private Node displayRangeSlider(ChannelSettings channel, TextField minField,
		TextField maxField, Button fullButton)
	{
		boolean known = channel.pixelMin != null && channel.pixelMax != null;
		double low = known ? channel.pixelMin : 0;
		double high = known ? Math.max(channel.pixelMax, low + 1) : 65535;
		// Whole numbers for integer images, otherwise a thousandth of the range.
		boolean integers = low == Math.rint(low) && high == Math.rint(high) &&
			high - low >= 10;
		double step = integers ? 1 : (high - low) / 1000;

		RangeSlider slider = new RangeSlider(low, high, low, high);
		slider.setSnapToTicks(false);
		slider.setMaxWidth(Double.MAX_VALUE);
		HBox.setHgrow(slider, Priority.ALWAYS);

		Tooltip ends = new Tooltip((known
			? "Lowest and highest pixel value in the last figure"
			: "16-bit range, until a figure is generated") +
			". Type a value outside this range to widen the slider.");
		Label lowLabel = new Label();
		Label highLabel = new Label();
		for (Label label : List.of(lowLabel, highLabel)) {
			label.setStyle("-fx-opacity: 0.6;");
			label.setMinWidth(Region.USE_PREF_SIZE);
			label.setTooltip(ends);
		}

		boolean[] syncing = { false };
		Runnable fieldsToSlider = () -> {
			double from = channel.displayRangeMin;
			double to = Math.max(from, channel.displayRangeMax);
			double start = Math.min(low, from);
			double end = Math.max(high, to);
			// Widen first so the values are never clamped on the way.
			slider.setMin(Math.min(start, slider.getMin()));
			slider.setMax(Math.max(end, slider.getMax()));
			// Order the updates so the low value never exceeds the high value.
			if (from > slider.getHighValue()) {
				slider.setHighValue(to);
				slider.setLowValue(from);
			}
			else {
				slider.setLowValue(from);
				slider.setHighValue(to);
			}
			slider.setMin(start);
			slider.setMax(end);
			lowLabel.setText(KymographScriptBuilder.number(roundTo(start, step)));
			highLabel.setText(KymographScriptBuilder.number(roundTo(end, step)));
		};
		fieldsToSlider.run();

		ChangeListener<Number> sliderListener = (ob, o, n) -> {
			if (syncing[0]) return;
			syncing[0] = true;
			try {
				minField.setText(KymographScriptBuilder.number(roundTo(slider
					.getLowValue(), step)));
				maxField.setText(KymographScriptBuilder.number(roundTo(slider
					.getHighValue(), step)));
			}
			finally {
				syncing[0] = false;
			}
			if (slider.isLowValueChanging() || slider.isHighValueChanging())
				renderLive();
		};
		slider.lowValueProperty().addListener(sliderListener);
		slider.highValueProperty().addListener(sliderListener);

		ChangeListener<String> fieldListener = (ob, o, n) -> {
			if (syncing[0]) return;
			syncing[0] = true;
			try {
				fieldsToSlider.run();
			}
			finally {
				syncing[0] = false;
			}
		};
		minField.textProperty().addListener(fieldListener);
		maxField.textProperty().addListener(fieldListener);

		// Update the figure when a thumb is let go, or Enter is pressed in a field.
		ChangeListener<Boolean> released = (ob, o, changing) -> {
			if (!changing) updateFigureQuickly();
		};
		slider.lowValueChangingProperty().addListener(released);
		slider.highValueChangingProperty().addListener(released);
		minField.setOnAction(e -> updateFigureQuickly());
		maxField.setOnAction(e -> updateFigureQuickly());
		fullButton.setOnAction(e -> {
			minField.setText(KymographScriptBuilder.number(roundTo(low, step)));
			maxField.setText(KymographScriptBuilder.number(roundTo(high, step)));
			updateFigureQuickly();
		});

		HBox box = new HBox(6, lowLabel, slider, highLabel);
		box.setAlignment(Pos.CENTER_LEFT);
		return box;
	}

	/**
	 * Generate the figure again if the image from the source is still cached,
	 * so only the formatting runs.
	 */
	private void updateFigureQuickly() {
		if (archive == null || archiveType == null || molecule == null) return;
		if (sourceImages.containsKey(new KymographScriptBuilder(settings,
			archiveType, molecule.getUID()).forMolecule(molecule).sourceKey()))
			generate();
	}

	/**
	 * Show the figure with the current settings while a slider is dragged,
	 * formatted from the cached image without storing it. Only one update runs
	 * at a time and the latest settings are used for the next one.
	 */
	private void renderLive() {
		if (archive == null || archiveType == null || molecule == null || busy)
			return;
		if (liveRendering) {
			liveRenderPending = true;
			return;
		}
		final String UID = molecule.getUID();
		KymographScriptBuilder builder = new KymographScriptBuilder(settings
			.copy(), archiveType, UID).forMolecule(molecule);
		final Object sourceImage = sourceImages.get(builder.sourceKey());
		if (sourceImage == null) return;
		final String script = builder.useSourceImage(true).build();
		final MoleculeArchive<?, ?, ?, ?> jobArchive = archive;
		final long job = liveGeneration;
		liveRendering = true;
		Thread thread = new Thread(() -> {
			KymographScriptRunner.Result result;
			try {
				result = runner.run(jobArchive, script, sourceImage);
			}
			catch (Exception e) {
				result = null;
			}
			final KymographScriptRunner.Result finalResult = result;
			Platform.runLater(() -> {
				liveRendering = false;
				if (job != liveGeneration) return;
				if (finalResult != null && finalResult.isSuccess() && molecule != null &&
					molecule.getUID().equals(UID))
				{
					Image image = decode(finalResult.getImage());
					if (image != null) figureView.setImage(image);
				}
				if (liveRenderPending) {
					liveRenderPending = false;
					renderLive();
				}
			});
		}, "Mars kymograph live " + UID);
		thread.setDaemon(true);
		thread.start();
	}

	private static double roundTo(double value, double step) {
		if (step >= 1) return Math.round(value / step) * step;
		// Keep three significant digits of the step to avoid long decimals.
		double scale = Math.pow(10, 2 - Math.floor(Math.log10(step)));
		return Math.round(value * scale) / scale;
	}

	// ---------------------------------------------------------------------
	// Control helpers

	private Spinner<Integer> intField(int min, int max, IntSupplier getter,
		IntConsumer setter)
	{
		Spinner<Integer> spinner = new Spinner<>(min, max, Math.max(min, Math.min(
			max, getter.getAsInt())));
		spinner.setEditable(true);
		compact(spinner);
		commitOnFocusLost(spinner);
		spinner.valueProperty().addListener((ob, o, n) -> {
			if (!pushing && n != null) setter.accept(n);
		});
		pushers.add(() -> spinner.getValueFactory().setValue(Math.max(min, Math
			.min(max, getter.getAsInt()))));
		return spinner;
	}

	private Spinner<Double> doubleField(double min, double max, double step,
		DoubleSupplier getter, DoubleConsumer setter)
	{
		SpinnerValueFactory.DoubleSpinnerValueFactory factory =
			new SpinnerValueFactory.DoubleSpinnerValueFactory(min, max, getter
				.getAsDouble(), step);
		factory.setConverter(new StringConverter<Double>() {

			@Override
			public String toString(Double value) {
				return value == null ? "" : KymographScriptBuilder.number(value);
			}

			@Override
			public Double fromString(String string) {
				try {
					return Double.parseDouble(string.trim());
				}
				catch (NumberFormatException e) {
					return factory.getValue();
				}
			}
		});
		Spinner<Double> spinner = new Spinner<>(factory);
		spinner.setEditable(true);
		compact(spinner);
		commitOnFocusLost(spinner);
		spinner.valueProperty().addListener((ob, o, n) -> {
			if (!pushing && n != null) setter.accept(n);
		});
		pushers.add(() -> factory.setValue(getter.getAsDouble()));
		return spinner;
	}

	private static void compact(Spinner<?> spinner) {
		spinner.getEditor().setPrefColumnCount(3);
		spinner.setPrefWidth(SPINNER_WIDTH);
		spinner.setMinWidth(SPINNER_WIDTH);
		spinner.setMaxWidth(Region.USE_PREF_SIZE);
	}

	/**
	 * Controls in a single row, for related settings that belong together.
	 */
	private static HBox row(Node... nodes) {
		HBox row = new HBox(6, nodes);
		row.setAlignment(Pos.CENTER_LEFT);
		for (Node node : nodes)
			if (node instanceof Label) ((Label) node).setMinWidth(
				Region.USE_PREF_SIZE);
		return row;
	}

	/** A unit label for pixel values. */
	private static Label pixels() {
		Label label = new Label("px");
		label.setTooltip(new Tooltip("pixels"));
		return label;
	}

	/**
	 * Show the nodes only while the condition holds.
	 */
	private void showWhen(Supplier<Boolean> condition, Node... nodes) {
		visibilityUpdaters.add(() -> {
			boolean show = condition.get();
			for (Node node : nodes) {
				node.setVisible(show);
				node.setManaged(show);
			}
		});
	}

	private static <T> void commitOnFocusLost(Spinner<T> spinner) {
		spinner.focusedProperty().addListener((ob, o, focused) -> {
			if (!focused) {
				try {
					spinner.getValueFactory().setValue(spinner.getValueFactory()
						.getConverter().fromString(spinner.getEditor().getText()));
				}
				catch (RuntimeException e) {
					spinner.getEditor().setText(spinner.getValueFactory().getConverter()
						.toString(spinner.getValue()));
				}
			}
		});
	}

	private TextField textField(Supplier<String> getter,
		Consumer<String> setter)
	{
		TextField field = new TextField();
		field.textProperty().addListener((ob, o, n) -> {
			if (!pushing) setter.accept(n);
		});
		pushers.add(() -> field.setText(getter.get() == null ? "" : getter.get()));
		return field;
	}

	/**
	 * A choice of the columns of the molecules, or their parameters if the
	 * location is taken from parameters. A name of earlier settings that differs
	 * only in upper and lower case, like x for X, is shown as the existing one.
	 *
	 * @param column the column chosen if the name is not a column, for example
	 *          after the location was taken from parameters.
	 */
	private ComboBox<String> locationField(String column, Supplier<String> getter,
		Consumer<String> setter)
	{
		SearchableComboBox<String> field = new SearchableComboBox<>();
		field.setPrefWidth(90);
		field.setMinWidth(60);
		final boolean[] updating = { false };
		field.valueProperty().addListener((ob, o, n) -> {
			if (!pushing && !updating[0] && n != null) setter.accept(n);
		});
		final Runnable update = () -> {
			updating[0] = true;
			try {
				final List<String> names = locationNames();
				final String name = getter.get();
				String shown = find(name, names);
				if (shown == null && !settings.locationFromParameters) shown = find(
					column, names);
				if (!field.getItems().equals(names)) {
					// The searchable list fails if its value leaves the items.
					field.setValue(null);
					field.getItems().setAll(names);
				}
				field.setValue(shown);
				field.setPromptText(names.isEmpty() ? (settings.locationFromParameters
					? "No parameters" : "No columns") : null);
				// Used from now on.
				if (shown != null && !shown.equals(name)) setter.accept(shown);
			}
			finally {
				updating[0] = false;
			}
		};
		pushers.add(update);
		// When From parameters is turned on or off.
		visibilityUpdaters.add(update);
		return field;
	}

	/** The name, or one that differs only in upper and lower case, or null. */
	private static String find(String name, List<String> names) {
		if (name == null) return null;
		return names.contains(name) ? name : names.stream().filter(
			name::equalsIgnoreCase).findFirst().orElse(null);
	}

	/** Columns, or parameters, of the molecules of the archive, sorted. */
	private List<String> locationNames() {
		final java.util.TreeSet<String> names = new java.util.TreeSet<>(
			String.CASE_INSENSITIVE_ORDER);
		if (archive != null) names.addAll(settings.locationFromParameters
			? archive.properties().getParameterSet() : archive.properties()
				.getColumnSet());
		// Those of a molecule not yet in the properties, before the archive is
		// saved.
		if (molecule != null) {
			if (settings.locationFromParameters) names.addAll(molecule
				.getParameters().keySet());
			else if (molecule.getTable() != null) names.addAll(molecule.getTable()
				.getColumnHeadingList());
		}
		return new ArrayList<>(names);
	}

	private TextField numberTextField(double value, DoubleConsumer setter) {
		TextField field = new TextField(KymographScriptBuilder.number(value));
		field.setPrefColumnCount(5);
		field.textProperty().addListener((ob, o, n) -> {
			try {
				setter.accept(Double.parseDouble(n.trim()));
			}
			catch (NumberFormatException e) {
				// Keep the last valid value.
			}
		});
		return field;
	}

	private CheckBox checkBox(String text, Supplier<Boolean> getter,
		Consumer<Boolean> setter)
	{
		CheckBox checkBox = new CheckBox(text);
		checkBox.selectedProperty().addListener((ob, o, n) -> {
			if (pushing) return;
			setter.accept(n);
			visibilityUpdaters.forEach(Runnable::run);
		});
		pushers.add(() -> checkBox.setSelected(getter.get()));
		return checkBox;
	}

	private <E extends Enum<E>> ComboBox<E> enumField(E[] values,
		Supplier<E> getter, Consumer<E> setter)
	{
		ComboBox<E> comboBox = new ComboBox<>();
		comboBox.getItems().addAll(values);
		comboBox.setPrefWidth(COMBO_WIDTH);
		comboBox.setMinWidth(COMBO_WIDTH);
		comboBox.setMaxWidth(Region.USE_PREF_SIZE);
		comboBox.setConverter(new StringConverter<E>() {

			@Override
			public String toString(E value) {
				if (value == null) return "";
				// Time points are called T throughout Mars.
				if (value == KymographSettings.TimeUnit.FRAMES) return "T";
				String name = value.name().replace('_', ' ').toLowerCase();
				return Character.toUpperCase(name.charAt(0)) + name.substring(1);
			}

			@Override
			public E fromString(String string) {
				return null;
			}
		});
		comboBox.valueProperty().addListener((ob, o, n) -> {
			if (pushing || n == null) return;
			setter.accept(n);
			visibilityUpdaters.forEach(Runnable::run);
		});
		pushers.add(() -> comboBox.setValue(getter.get()));
		return comboBox;
	}

	/**
	 * A collapsible section with a two column grid of labeled controls.
	 */
	private class Section {

		private final TitledPane titledPane;
		private final GridPane grid;
		private int row = 0;

		Section(String title, boolean expanded) {
			grid = new GridPane();
			grid.setHgap(8);
			grid.setVgap(4);
			grid.setPadding(new Insets(4, 6, 6, 6));
			ColumnConstraints labels = new ColumnConstraints();
			labels.setMinWidth(Region.USE_PREF_SIZE);
			ColumnConstraints controls = new ColumnConstraints();
			controls.setHgrow(Priority.ALWAYS);
			controls.setFillWidth(true);
			grid.getColumnConstraints().addAll(labels, controls);
			titledPane = new TitledPane(title, grid);
			titledPane.setAnimated(false);
			titledPane.setExpanded(expanded);
			sections.add(this);
		}

		void add(String label, Node control) {
			add(label, control, null);
		}

		void add(String label, Node control, Supplier<Boolean> visible) {
			Label labelNode = new Label(label);
			labelNode.setMinWidth(Region.USE_PREF_SIZE);
			grid.add(labelNode, 0, row);
			grid.add(control, 1, row);
			row++;
			if (visible != null) visibilityUpdaters.add(() -> {
				boolean show = visible.get();
				for (Node node : new Node[] { labelNode, control }) {
					node.setVisible(show);
					node.setManaged(show);
				}
			});
		}

		void addFull(Node node) {
			grid.add(node, 0, row, 2, 1);
			row++;
		}

		void setVisible(boolean visible) {
			titledPane.setVisible(visible);
			titledPane.setManaged(visible);
		}
	}
}
