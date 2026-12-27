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

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import net.imglib2.Interval;
import org.kordamp.ikonli.material.Material;
import org.scijava.Context;

import bdv.tools.brightness.ConverterSetup;
import bdv.util.Bounds;
import bdv.viewer.Source;
import bdv.viewer.SourceAndConverter;
import bdv.viewer.ViewerStateChange;
import de.mpg.biochem.mars.fx.bdv.MarsBdvOverlay;
import de.mpg.biochem.mars.fx.bdv.MarsBdvSources;
import de.mpg.biochem.mars.fx.bdv.MarsBdvView;
import de.mpg.biochem.mars.fx.bdv.SourceDisplaySettings;
import de.mpg.biochem.mars.fx.bdv.SourceException;
import de.mpg.biochem.mars.fx.bdv.fx.MarsViewerFX.InterpolationMode;
import de.mpg.biochem.mars.fx.bdv.fx.MarsViewerFX.View;
import de.mpg.biochem.mars.fx.bdv.fx.MarsViewerFX;
import de.mpg.biochem.mars.fx.bdv.fx.MarsViewerFXPane;
import de.mpg.biochem.mars.fx.bdv.fx.PlayRange;
import de.mpg.biochem.mars.fx.bdv.fx.ViewerOverlay.ViewPosition;
import de.mpg.biochem.mars.fx.dialogs.CommandHost;
import de.mpg.biochem.mars.fx.dialogs.CommandPanel;
import de.mpg.biochem.mars.fx.dialogs.RoverErrorDialog;
import de.mpg.biochem.mars.fx.util.ActionUtils;
import de.mpg.biochem.mars.metadata.MarsBdvSource;
import de.mpg.biochem.mars.metadata.MarsMetadata;
import de.mpg.biochem.mars.molecule.DnaMoleculeArchive;
import de.mpg.biochem.mars.molecule.Molecule;
import de.mpg.biochem.mars.molecule.MoleculeArchive;
import de.mpg.biochem.mars.molecule.MoleculeArchiveIndex;
import de.mpg.biochem.mars.molecule.MoleculeArchiveProperties;
import de.mpg.biochem.mars.molecule.SingleMoleculeArchive;
import de.mpg.biochem.mars.object.ObjectArchive;
import javafx.application.Platform;
import javafx.beans.binding.BooleanBinding;
import javafx.beans.property.ReadOnlyBooleanProperty;
import javafx.beans.property.ReadOnlyBooleanWrapper;
import javafx.beans.value.ObservableBooleanValue;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Tab;
import javafx.scene.control.ToggleGroup;
import javafx.scene.control.Tooltip;
import javafx.scene.input.Dragboard;
import javafx.scene.input.TransferMode;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;

/**
 * Content of the Image tabs: a JavaFX BigDataViewer display of the Bdv sources
 * of a metadata record, with sections for overlays and tools in its side panel.
 * An archive window has one, which is in the Image tab that was opened last, see
 * {@link #showIn}, or in its own window. The Metadata and Molecules tabs only differ in what is
 * selected there: a record, or a molecule, which is shown in the image of its
 * record. The view is kept unless something else is selected.
 * <p>
 * The viewer and its threads are created the first time something is shown.
 * Methods must be called on the JavaFX thread, except for those of
 * {@link MarsBdvView}, which the commands call from other threads.
 */
public class MarsImagePane extends BorderPane implements MarsBdvView,
	CommandHost
{

	// Title of the display options in the shared settings.
	private static final String DISPLAY = "Display";

	/** Name of the field of the rover file with the shared settings. */
	public static final String SETTINGS_FIELD = "imageSettings";

	/** Initial color of overlays. */
	public static final Color OVERLAY_COLOR = Color.rgb(255, 204, 0);

	private final Context context;

	private MarsViewerFXPane viewerPane;
	private MarsViewerFX viewer;
	private final List<ImageSection> sections = new ArrayList<>();
	private AbstractLocationSection<?> locationSection;
	private Function<MarsImagePane, List<ImageSection>> sectionFactory =
		pane -> Collections.emptyList();
	private boolean rendering = false;

	private volatile Archive archive;
	private volatile MarsBdvSources<?> sources;
	private volatile String metaUID;
	private boolean driftCorrected = false;
	// Selected in the Molecules tab, may be of another record than the one shown.
	private volatile Molecule molecule;
	// The molecule the view was last set for, in the record shown.
	private String viewedMoleculeUID;
	// True if a molecule was selected last, false if it was a record.
	private boolean moleculeShown = false;
	// The sources shown and those opened for each record, as text, to notice
	// when they are edited.
	private String shownSources;
	private final Map<String, String> openedSources = new HashMap<>();
	// Look up the record again, even if its UID did not change.
	private boolean checkRecord = true;
	private final ReadOnlyBooleanWrapper loaded = new ReadOnlyBooleanWrapper(
		false);
	private final ReadOnlyBooleanWrapper moleculeSelected =
		new ReadOnlyBooleanWrapper(false);
	private final CommandHost moleculeHost = new MoleculeHost();

	private ExecutorService loader;
	private ExecutorService background;
	private final AtomicLong loadGeneration = new AtomicLong();

	private Consumer<String> moleculeOpener;
	// The tab this is in, or whose selection it shows while it is detached.
	private Tab tab;
	private boolean detached = false;
	private Runnable windowSwitch;
	private Runnable windowRaiser;
	private Button windowButton;
	// Of the tools that draw on the image, so only one is used at a time.
	private final ToggleGroup drawingTools = new ToggleGroup();
	// What to show once the record is loaded: a view, or else the molecule, or
	// else all of the image.
	private View nextView;
	private boolean centerWhenLoaded = false;
	// Shown for the next molecule instead of centering on it.
	private View keptView;

	// Saved with the archive window.
	private boolean sidePanelVisible = true;
	private final SourceSettings sourceSettings = new SourceSettings();
	private boolean applyingSourceSettings = false;
	// Settings of the sections and the display options that were changed or
	// restored, by title. All others are the defaults.
	private final Map<String, Map<String, String>> settings =
		new LinkedHashMap<>();
	// The timepoints to play of each record, by UID.
	private final Map<String, PlayRange> playRanges = new LinkedHashMap<>();
	// The display options when they were last changed or restored.
	private Map<String, String> lastDisplay;
	// Before any stored settings were used.
	private Map<String, String> defaultDisplay;
	private final Map<String, Map<String, String>> sectionDefaults =
		new HashMap<>();
	private boolean applyingDisplay = false;

	/**
	 * @param context the context, for the commands.
	 */
	public MarsImagePane(final Context context) {
		this.context = context;
		sourceSettings.addListener(this::sourceSettingsChanged);
		setOnDragOver(e -> {
			if (getRoverFile(e.getDragboard()) != null) e.acceptTransferModes(
				TransferMode.COPY);
			e.consume();
		});
		setOnDragDropped(e -> {
			final File file = getRoverFile(e.getDragboard());
			e.setDropCompleted(file != null && importSettings(file));
			e.consume();
		});
		loaded.addListener((ob, o, n) -> {
			if (viewer != null) viewer.setCommandOverlaysVisible(n);
		});
	}

	/**
	 * Sets what makes the sections to show besides those of Mars. It is called
	 * each time the viewer is created, so after the archive is set. Must be
	 * called before anything is shown.
	 */
	public void setSectionFactory(
		final Function<MarsImagePane, List<ImageSection>> sectionFactory)
	{
		this.sectionFactory = Objects.requireNonNull(sectionFactory);
	}

	/**
	 * Sets what is called with the UID of a molecule when it is clicked, or null
	 * so that molecules can not be clicked.
	 */
	public void setMoleculeOpener(final Consumer<String> moleculeOpener) {
		this.moleculeOpener = moleculeOpener;
	}

	/**
	 * Sets what moves the image to its own window or back, and what brings that
	 * window to the front. Must be called before anything is shown.
	 */
	public void setWindowActions(final Runnable windowSwitch,
		final Runnable windowRaiser)
	{
		this.windowSwitch = windowSwitch;
		this.windowRaiser = windowRaiser;
	}

	/**
	 * Moves this to an Image tab, unless it is already there. While it is
	 * detached, it shows what is selected there from now on, but stays where it
	 * is.
	 */
	public void showIn(final Tab newTab) {
		if (tab != newTab) {
			if (tab != null && !detached) tab.setContent(null);
			tab = newTab;
			newTab.setContent(detached ? createPlaceholder() : this);
			checkRecord = true;
		}
		setRendering(true);
	}

	/** True if this was last moved to this tab. */
	public boolean isIn(final Tab tab) {
		return this.tab == tab;
	}

	/**
	 * Takes this out of its tab, so that it can be added to a window, or puts it
	 * back. While it is detached it is always rendered, since it can be seen
	 * whichever tab is open. Once it is back, it is not rendered until
	 * {@link #showIn} is called.
	 */
	public void setDetached(final boolean detached) {
		if (this.detached == detached) return;
		this.detached = detached;
		if (tab != null) tab.setContent(detached ? createPlaceholder() : this);
		updateWindowButton();
		setRendering(detached);
	}

	/** True while this is in its own window. */
	public boolean isDetached() {
		return detached;
	}

	/** What an Image tab shows while the image is in its own window. */
	private Node createPlaceholder() {
		final Label label = new Label("The image is in its own window.");
		final Button show = new Button("Show Window");
		show.setOnAction(e -> windowRaiser.run());
		final Button back = new Button("Bring Back");
		back.setOnAction(e -> windowSwitch.run());
		final HBox buttons = new HBox(8, show, back);
		buttons.setAlignment(Pos.CENTER);
		final VBox box = new VBox(12, label, buttons);
		box.setAlignment(Pos.CENTER);
		return box;
	}

	private void updateWindowButton() {
		if (windowButton == null) return;
		windowButton.setGraphic(ActionUtils.icon(detached ? Material.CALL_RECEIVED
			: Material.OPEN_IN_NEW, "1.1em"));
		windowButton.setTooltip(new Tooltip(detached
			? "Put the image back in the Image tab"
			: "Show the image in its own window"));
	}

	// ---------------------------------------------------------------------
	// What to show

	/**
	 * Sets the archive, or null when its window closes. Stops the viewer's
	 * threads and closes the sources shown so far.
	 */
	public void setArchive(
		final MoleculeArchive<Molecule, MarsMetadata, MoleculeArchiveProperties<Molecule, MarsMetadata>, MoleculeArchiveIndex<Molecule, MarsMetadata>> newArchive)
	{
		disposeViewer();
		archive = newArchive == null ? null : new Archive(newArchive);
	}

	/**
	 * Pauses rendering while this can not be seen, but never while it is
	 * detached.
	 */
	public void setRendering(final boolean rendering) {
		this.rendering = rendering || detached;
		if (viewer != null) viewer.setRendering(this.rendering);
		// The sources may be edited in the meantime.
		if (!rendering) checkRecord = true;
	}

	/** Looks up the record again the next time something is shown. */
	public void archiveUnlocked() {
		checkRecord = true;
	}

	/** Shows the sources of a metadata record, or nothing if it is null. */
	public void showMetadata(final MarsMetadata metadata) {
		// Nothing to show: don't start the viewer's threads (this also keeps a
		// closing archive window from creating a new viewer).
		if (archive == null || (metadata == null && viewer == null)) return;
		createViewer();
		moleculeShown = false;
		if (metadata == null) showNothing(null);
		else showRecord(metadata);
		selectedMoleculeViewed();
		selectionChanged();
	}

	/**
	 * Shows no record, for example because several are selected.
	 *
	 * @param message the reason shown instead of the image, or null.
	 */
	public void showNone(final String message) {
		if (archive == null || (message == null && viewer == null)) return;
		createViewer();
		keptView = null;
		molecule = null;
		showNothing(message);
		selectionChanged();
	}

	/**
	 * Selects a molecule and shows it in the image of its record. The record
	 * shown is kept if it is null.
	 */
	public void showMolecule(final Molecule newMolecule) {
		if (archive == null || (newMolecule == null && viewer == null)) return;
		createViewer();
		moleculeShown = true;

		final View kept = keptView;
		keptView = null;
		final String oldUID = getSelectedUID();
		molecule = newMolecule;
		final String recordUID = newMolecule == null ? metaUID : newMolecule
			.getMetadataUID();
		boolean loading = recordUID != null && !loaded.get();
		if (recordUID != null && (checkRecord || !recordUID.equals(metaUID))) {
			final MarsMetadata metadata = archive.get().getMetadata(recordUID);
			if (metadata != null) loading = showRecord(metadata);
			else {
				showNothing(newMolecule == null ? null
					: "The metadata record of this molecule is not in the archive.");
				loading = false;
			}
		}
		if (newMolecule == null) viewedMoleculeUID = null;
		else if (!newMolecule.getUID().equals(viewedMoleculeUID)) {
			viewedMoleculeUID = newMolecule.getUID();
			if (loading) {
				nextView = kept;
				centerWhenLoaded = true;
			}
			else if (kept != null) viewer.showView(kept);
			else centerOnMolecule();
		}
		selectionChanged();
		tellCommands(oldUID);
	}

	/**
	 * Sets the molecule selected in the Molecules tab while this shows what is
	 * selected in the Metadata tab. The view and the record are kept.
	 */
	public void setSelectedMolecule(final Molecule newMolecule) {
		if (newMolecule == molecule) return;
		final String oldUID = getSelectedUID();
		molecule = newMolecule;
		if (keptView != null || rendering) selectedMoleculeViewed();
		if (archive == null || viewer == null) return;
		// Otherwise done when this is shown again.
		if (rendering) selectionChanged();
		else updateSelected();
		tellCommands(oldUID);
	}

	/**
	 * The selected molecule is already in the image, so the view does not move to
	 * it when the user goes to the Molecules tab.
	 */
	private void selectedMoleculeViewed() {
		final String uid = getSelectedUID();
		if (uid != null) viewedMoleculeUID = uid;
	}

	private void selectionChanged() {
		updateSelected();
		sections.forEach(ImageSection::recordChanged);
	}

	/** Shows which record and molecule are selected. */
	private void updateSelected() {
		final Molecule selected = getSelectedMolecule();
		moleculeSelected.set(selected != null);
		if (viewer == null) return;
		viewer.setTitle(metaUID == null ? "" : "Metadata " + shortUID(metaUID) +
			(selected == null ? "" : "   Molecule " + shortUID(selected
				.getUID())));
	}

	/** The start of a UID, as in the labels of molecules. */
	static String shortUID(final String uid) {
		return uid.substring(0, Math.min(6, uid.length()));
	}

	private String getSelectedUID() {
		final Molecule selected = getSelectedMolecule();
		return selected == null ? null : selected.getUID();
	}

	/** Once the record is loaded, they are told that it changed. */
	private void tellCommands(final String oldUID) {
		final String uid = getSelectedUID();
		if (loaded.get() && uid != null && !uid.equals(oldUID)) CommandPanel
			.moleculeChanged(this);
	}

	/**
	 * Keeps the zoom, position and timepoint of a view for the next molecule
	 * selected, instead of centering on it, or not if it is null.
	 */
	public void keepView(final View view) {
		keptView = view;
	}

	/** The view, or null if there is no viewer yet. */
	public View getView() {
		return viewer == null ? null : viewer.getView();
	}

	/** Lets the image react to keys once the table of records took the focus. */
	public void focusImage() {
		final MarsViewerFX current = viewer;
		if (current != null) Platform.runLater(current::focusImage);
	}

	/**
	 * True if the overlays show all molecules of the record: if the user wants
	 * that, or if none of them is selected.
	 */
	public boolean isAllShown() {
		return locationSection == null || locationSection.isAllSelected() ||
			getSelectedMolecule() == null;
	}

	/** Shows all molecules of the record from now on. */
	public void showAll() {
		if (locationSection != null) locationSection.selectAll();
	}

	/** Works out again what the overlays show. */
	void refreshOverlays() {
		for (ImageSection section : sections)
			if (section instanceof MoleculeOverlaySection)
				((MoleculeOverlaySection<?>) section).refresh();
	}

	/** What a click on the overlays does, or null if no molecule is there. */
	private Runnable findClick(final ViewPosition view, final double x,
		final double y)
	{
		if (!loaded.get()) return null;
		for (ImageSection section : sections) {
			final Runnable click = section.findClick(view, x, y);
			if (click != null) return click;
		}
		if (moleculeOpener == null) return null;
		MoleculeOverlaySection.Hit nearest = null;
		for (ImageSection section : sections) {
			if (!(section instanceof MoleculeOverlaySection)) continue;
			final MoleculeOverlaySection.Hit hit =
				((MoleculeOverlaySection<?>) section).find(view, x, y);
			if (hit != null && (nearest == null || hit.distance < nearest.distance))
				nearest = hit;
		}
		// It is already open.
		if (nearest == null || moleculeShown && nearest.uid.equals(
			getSelectedUID())) return null;
		final String uid = nearest.uid;
		return () -> moleculeOpener.accept(uid);
	}

	private void showNothing(final String message) {
		nextView = null;
		viewedMoleculeUID = null;
		loadGeneration.incrementAndGet();
		metaUID = null;
		shownSources = null;
		loaded.set(false);
		viewer.clearSources();
		viewer.setPlayRange(null);
		viewer.setMessage(message);
	}

	/**
	 * Shows the sources of a record unless they are already shown. They are
	 * opened on a background thread. If something else is selected meanwhile, the
	 * stale result is dropped.
	 *
	 * @return true if the sources are being loaded.
	 */
	@SuppressWarnings({ "rawtypes", "unchecked" })
	private boolean showRecord(final MarsMetadata metadata) {
		checkRecord = false;
		final Collection<MarsBdvSource> recordSources = metadata.getBdvSources();
		if (recordSources == null || recordSources.isEmpty()) {
			showNothing(
				"No sources for this record.\nAdd them in the Sources tab.");
			metaUID = metadata.getUID();
			// They may be added while this message is shown.
			checkRecord = true;
			return false;
		}

		final String newSources = recordSources.stream().map(
			MarsImagePane::describe).collect(Collectors.joining("\n"));
		final boolean sameRecord = metadata.getUID().equals(metaUID);
		if (sameRecord && newSources.equals(shownSources)) return !loaded.get();

		// The view is kept if only the sources were edited.
		nextView = sameRecord && loaded.get() ? viewer.getView() : null;
		if (nextView == null) viewedMoleculeUID = null;
		centerWhenLoaded = false;
		loaded.set(false);
		// Sources are cached by record, so edited ones must be opened again.
		final String opened = openedSources.get(metadata.getUID());
		if (opened != null && !opened.equals(newSources)) closeSources();
		openedSources.put(metadata.getUID(), newSources);
		metaUID = metadata.getUID();
		if (!sameRecord) viewer.setPlayRange(null);
		// Sources with a single timepoint are never corrected.
		driftCorrected = recordSources.stream().anyMatch(source -> source
			.getCorrectDrift() && !source.getSingleTimePointMode());
		shownSources = newSources;
		if (sources == null) sources = new MarsBdvSources(true);
		if (loader == null) loader = newExecutor("Mars image loader");

		final long generation = loadGeneration.incrementAndGet();
		final MarsViewerFX viewer = this.viewer;
		final MarsBdvSources<?> sources = this.sources;
		viewer.setMessage("Loading...");
		loader.submit(() -> {
			try {
				sources.load(metadata);
				if (generation != loadGeneration.get()) return;

				viewer.setSources((List) sources.getViewSources(metadata.getUID()),
					(List) sources.getExportSources(metadata.getUID()), sources
						.getNumTimePoints(metadata.getUID()));
				// Only reads the image if there are sources without settings.
				if (viewer.state().getSources().stream().anyMatch(
					soc -> sourceSettings.get(soc.getSpimSource().getName()) == null))
					sources.getExportSources(metadata.getUID()).stream().filter(
						Objects::nonNull).findFirst().ifPresent(
							source -> viewer.initBrightness(source));
				applySourceSettings(viewer);
				Platform.runLater(() -> {
					if (generation != loadGeneration.get()) return;
					viewer.setMessage(null);
					// They may have been imported meanwhile.
					applySourceSettings(viewer);
					viewer.setPlayRange(playRanges.get(metaUID));
					loaded.set(true);
					storeSourceSettings(false);
					// One view, so that no other one is drawn before it.
					if (nextView != null) viewer.showView(nextView);
					else if (!centerWhenLoaded || !centerOnMolecule()) viewer
						.setFullView();
					nextView = null;
					viewer.preloadNextTimepoint();
					CommandPanel.recordChanged(this);
				});
			}
			// Anything not caught here would vanish in the executor and leave
			// "Loading..." on screen.
			catch (Throwable e) {
				// A wrong address or no connection is not an error in the software.
				if (!SourceException.isUnavailable(e)) e.printStackTrace();
				Platform.runLater(() -> {
					if (generation != loadGeneration.get()) return;
					showNothing(null);
					viewer.setError("The images of this record could not be opened",
						describeError(metadata.getUID(), e));
					// Try again the next time the record is selected.
					checkRecord = true;
				});
			}
		});
		return true;
	}

	/** Which record and source can't be shown, why, and what to do about it. */
	private static String describeError(final String recordUID,
		final Throwable error)
	{
		final StringBuilder text = new StringBuilder("Record: ").append(
			recordUID);
		if (error instanceof SourceException) {
			final MarsBdvSource source = ((SourceException) error).getSource();
			text.append("\nSource: ").append(source.getName());
			if (source.getPath() != null && !source.getPath().isBlank()) text.append(
				"\nAddress: ").append(source.getPath());
			if (source.isN5() && source.getN5Dataset() != null) text.append(
				"\nDataset: ").append(source.getN5Dataset());
		}
		text.append("\n\n").append(SourceException.getReason(error));
		if (SourceException.isOffline(error)) text.append(
			"\nCheck your network or VPN connection and the address in the Sources tab.");
		else if (SourceException.isUnavailable(error)) text.append(
			"\nCheck the address in the Sources tab.");
		return text.toString();
	}

	/**
	 * Everything that changes how a source is shown. Its properties do not: the
	 * Sources tab stores information about the dataset there once it is looked up,
	 * and the source would seem to be edited.
	 */
	private static String describe(final MarsBdvSource source) {
		return String.join("\t", source.getName(), source.getPath(), source
			.getN5Dataset(), String.valueOf(source.isN5()), String.valueOf(source
				.getChannel()), String.valueOf(source.getCorrectDrift()), String
					.valueOf(source.getSingleTimePointMode()), String.valueOf(source
						.getSingleTimePoint()), Arrays.toString(source
							.getAffineTransform3D().getRowPackedCopy()));
	}

	/**
	 * Centers the view on the selected molecule.
	 *
	 * @return false if the position of the molecule is not known.
	 */
	boolean centerOnMolecule() {
		final double[] position = getMoleculePosition();
		if (position == null) return false;
		viewer.centerOn(position[0], position[1], locationSection
			.getMagnification());
		return true;
	}

	/** Position of the selected molecule, or null if it is not known. */
	double[] getMoleculePosition() {
		final Molecule molecule = getSelectedMolecule();
		if (!loaded.get() || molecule == null || locationSection == null)
			return null;
		// DNAs, objects and arches first, then the X and Y columns.
		double[] position = null;
		for (ImageSection section : sections)
			if (position == null && section != locationSection) position = section
				.getPosition(molecule);
		return position != null ? position : locationSection.getPosition(
			molecule);
	}

	// ---------------------------------------------------------------------
	// Viewer

	private void createViewer() {
		if (viewer != null) return;
		viewerPane = new MarsViewerFXPane();
		viewerPane.setSidePanelVisible(sidePanelVisible);
		viewerPane.sidePanelVisibleProperty().addListener((ob, o,
			visible) -> sidePanelVisible = visible);
		viewer = viewerPane.getViewer();
		viewer.setShowRenderStats(false);
		if (windowSwitch != null) {
			windowButton = new Button();
			windowButton.setFocusTraversable(false);
			windowButton.setOnAction(e -> windowSwitch.run());
			updateWindowButton();
			viewer.addToolBarNode(windowButton);
		}
		defaultDisplay = getDisplay();
		applyDisplay(settings.get(DISPLAY));
		viewer.addDisplayListener(() -> {
			if (Platform.isFxApplicationThread()) displayEdited();
			else Platform.runLater(this::displayEdited);
		});
		viewer.setPlayRangeListener(range -> {
			// It belongs to the record shown.
			if (metaUID == null || !loaded.get()) return;
			if (range == null) playRanges.remove(metaUID);
			else playRanges.put(metaUID, range);
		});
		viewer.setRendering(rendering);
		viewer.setClickFinder(this::findClick);
		viewer.setKeyHandler(key -> loaded.get() && sections.stream().anyMatch(
			section -> section.keyPressed(key)));
		viewer.setCommandOverlaysVisible(false);
		setCenter(viewerPane);

		viewer.getConverterSetups().listeners().add(
			setup -> storeSourceSettings(true));
		viewer.addSliderBoundsListener(setup -> storeSourceSettings(true));
		viewer.addLutListener(soc -> storeSourceSettings(true));
		viewer.addFilterListener(soc -> storeSourceSettings(true));
		viewer.state().changeListeners().add(change -> {
			if (change == ViewerStateChange.VISIBILITY_CHANGED)
				storeSourceSettings(true);
		});

		if (archive.isObject()) sections.add(new ObjectSection(this));
		sections.addAll(sectionFactory.apply(this));
		updateSettings();
		locationSection = archive.isDna() ? new DnaLocationSection(this)
			: new LocationSection(this);
		sections.add(locationSection);
		final RoiManagerSection rois = archive.isDna() ? new RoiManagerSection(
			this) : null;
		sections.add(new ToolsSection(this, new ArrayList<>(sections), rois));
		if (rois != null) sections.add(rois);
		for (ImageSection section : sections) {
			sectionDefaults.put(section.getTitle(), section.getSettings());
			section.setSettings(settings.get(section.getTitle()));
			section.install();
			viewerPane.getSidePanel().addSection(section.getTitle(), section
				.getNode());
		}
	}

	private void disposeViewer() {
		loadGeneration.incrementAndGet();
		loaded.set(false);
		nextView = null;
		sections.forEach(ImageSection::dispose);
		sections.clear();
		drawingTools.getToggles().clear();
		locationSection = null;
		if (viewer != null) {
			viewerPane.closeBottomPanel();
			viewer.dispose();
			viewer = null;
			viewerPane = null;
			windowButton = null;
			setCenter(null);
		}
		closeSources();
		if (loader != null) loader.shutdown();
		if (background != null) background.shutdownNow();
		loader = null;
		background = null;
		metaUID = null;
		molecule = null;
		viewedMoleculeUID = null;
		moleculeShown = false;
		shownSources = null;
		checkRecord = true;
		moleculeSelected.set(false);
	}

	private void closeSources() {
		final MarsBdvSources<?> old = sources;
		sources = null;
		openedSources.clear();
		if (old == null) return;
		if (viewer != null) viewer.clearSources();
		// After any loading in progress.
		if (loader != null) loader.submit(old::close);
		else old.close();
	}

	private static ExecutorService newExecutor(final String name) {
		return Executors.newSingleThreadExecutor(r -> {
			final Thread thread = new Thread(r, name);
			thread.setDaemon(true);
			return thread;
		});
	}

	// ---------------------------------------------------------------------
	// For the sections

	/** The viewer. Set whenever there are sections. */
	public MarsViewerFX getViewer() {
		return viewer;
	}

	/** The sections (a copy). */
	List<ImageSection> getSections() {
		return new ArrayList<>(sections);
	}

	/** Expands a section and scrolls to it. */
	void revealSection(final String title) {
		if (viewerPane != null) viewerPane.getSidePanel().revealSection(title);
	}

	public Context getContext() {
		return context;
	}

	/** The archive, or null if it was closed. */
	public Archive getArchive() {
		return archive;
	}

	/** For the buttons of tools that draw on the image: only one is on. */
	public ToggleGroup getDrawingTools() {
		return drawingTools;
	}

	/** True while sources are shown. */
	public ReadOnlyBooleanProperty loadedProperty() {
		return loaded.getReadOnlyProperty();
	}

	/** True while a molecule of the record shown is selected. */
	public ReadOnlyBooleanProperty moleculeSelectedProperty() {
		return moleculeSelected.getReadOnlyProperty();
	}

	/** Runs a task in the background and its result on the JavaFX thread. */
	public <R> void runInBackground(final Supplier<R> task, final Consumer<R> done) {
		if (background == null) background = newExecutor("Mars image overlays");
		background.submit(() -> {
			try {
				final R result = task.get();
				Platform.runLater(() -> done.accept(result));
			}
			catch (Throwable e) {
				e.printStackTrace();
			}
		});
	}

	/** True if the drift of any source of the record shown is corrected. */
	boolean isDriftCorrected() {
		return driftCorrected;
	}

	// ---------------------------------------------------------------------
	// For the commands, which call these from other threads

	@Override
	public String getMetadataUID() {
		return metaUID;
	}

	private List<? extends Source<?>> loadedSources() {
		final MarsBdvSources<?> current = sources;
		final List<? extends Source<?>> list = current == null || metaUID == null
			? null : current.getExportSources(metaUID);
		return list == null ? Collections.emptyList() : list;
	}

	@Override
	public List<String> getSourceNames() {
		return loadedSources().stream().map(Source::getName).collect(Collectors
			.toList());
	}

	@Override
	public Source<?> getSource(final String name) {
		return loadedSources().stream().filter(source -> source.getName().equals(
			name)).findFirst().get();
	}

	@Override
	public long[] getSourceDimensions(final String name) {
		final MarsBdvSources<?> current = sources;
		return current == null ? null : current.getDimensions(metaUID, name);
	}

	@Override
	public Interval currentViewImageCoordinates() {
		return viewer.getVisibleRegion();
	}

	@Override
	public Molecule getSelectedMolecule() {
		final Molecule selected = molecule;
		return selected != null && selected.getMetadataUID() != null && selected
			.getMetadataUID().equals(metaUID) ? selected : null;
	}

	@Override
	public void showOverlay(final MarsBdvOverlay overlay, final String name) {
		final MarsViewerFX current = viewer;
		if (current != null) current.addOverlay(overlay);
	}

	@Override
	public void removeOverlay(final MarsBdvOverlay overlay) {
		final MarsViewerFX current = viewer;
		if (current != null) current.removeOverlay(overlay);
	}

	/**
	 * The color of a molecule from the LUT chosen in the Location section, or
	 * null if a single color is used.
	 */
	Color getMoleculeColor(final String uid) {
		return locationSection == null ? null : locationSection.getColor(uid);
	}

	@Override
	public void showMoleculeLocations() {
		Platform.runLater(() -> {
			if (locationSection != null) locationSection.showMolecules();
		});
	}

	@Override
	public void repaintOverlays() {
		final MarsViewerFX current = viewer;
		if (current != null) current.updateCommandOverlays();
	}

	@Override
	public CompletableFuture<Interval> selectRegion(final Interval initial,
		final Interval range, final boolean offerWhole)
	{
		final MarsViewerFX current = viewer;
		return current == null ? CompletableFuture.completedFuture(null) : current
			.selectRegion(initial, range, offerWhole);
	}

	// ---------------------------------------------------------------------
	// Panel with the settings of a tool

	@Override
	public void showPanel(final Region panel, final Runnable closed) {
		// The archive window may have been closed meanwhile.
		if (viewerPane == null) closed.run();
		else viewerPane.showBottomPanel(panel, closed);
	}

	@Override
	public void closePanel(final Region panel) {
		if (viewerPane != null && viewerPane.getBottomPanel() == panel) viewerPane
			.closeBottomPanel();
	}

	@Override
	public void fitPanel(final Region panel) {
		if (viewerPane != null && viewerPane.getBottomPanel() == panel) viewerPane
			.fitBottomPanel();
	}

	@Override
	public ObservableBooleanValue readyProperty() {
		return loaded;
	}

	/**
	 * Shows the panels of commands for the selected molecule, which can only be
	 * used while a molecule of the record shown is selected.
	 */
	CommandHost getMoleculeHost() {
		return moleculeHost;
	}

	private final class MoleculeHost implements CommandHost {

		private final BooleanBinding ready = loaded.and(moleculeSelected);

		@Override
		public void showPanel(final Region panel, final Runnable closed) {
			MarsImagePane.this.showPanel(panel, closed);
		}

		@Override
		public void closePanel(final Region panel) {
			MarsImagePane.this.closePanel(panel);
		}

		@Override
		public void fitPanel(final Region panel) {
			MarsImagePane.this.fitPanel(panel);
		}

		@Override
		public ObservableBooleanValue readyProperty() {
			return ready;
		}
	}

	// ---------------------------------------------------------------------
	// Settings

	/** Adds a listener that is called when the user changes source settings. */
	public void addSourceSettingsEditListener(final Runnable listener) {
		sourceSettings.addEditListener(listener);
	}

	/** Called on the JavaFX thread when the settings may have changed. */
	private void sourceSettingsChanged() {
		if (viewer != null && loaded.get() && !applyingSourceSettings)
			applySourceSettings(viewer);
	}

	/**
	 * Stores the settings of the sources shown.
	 *
	 * @param edited whether the user may have changed them.
	 */
	private void storeSourceSettings(final boolean edited) {
		// While loading, the stored settings are not applied yet.
		if (viewer == null || !loaded.get() || applyingSourceSettings) return;
		final List<SourceDisplaySettings> changed = new ArrayList<>();
		for (SourceAndConverter<?> soc : viewer.state().getSources()) {
			final ConverterSetup setup = viewer.getConverterSetups()
				.getConverterSetup(soc);
			if (setup == null) continue;
			final SourceDisplaySettings settings = new SourceDisplaySettings(soc
				.getSpimSource().getName(), setup);
			settings.lut = viewer.getLutName(soc);
			settings.visible = viewer.state().isSourceActive(soc);
			settings.filter = viewer.getFilter(soc);
			final Bounds bounds = viewer.getConverterSetups().getBounds().getBounds(
				setup);
			settings.sliderMin = bounds.getMinBound();
			settings.sliderMax = bounds.getMaxBound();
			changed.add(settings);
		}
		// This viewer already shows them.
		applyingSourceSettings = true;
		try {
			if (edited) sourceSettings.edit(changed);
			else sourceSettings.putAll(changed);
		}
		finally {
			applyingSourceSettings = false;
		}
	}

	/** Applies stored settings to the sources shown, by source name. */
	private void applySourceSettings(final MarsViewerFX viewer) {
		final boolean onFxThread = Platform.isFxApplicationThread();
		if (onFxThread) applyingSourceSettings = true;
		try {
			for (SourceAndConverter<?> soc : viewer.state().getSources()) {
				final SourceDisplaySettings settings = sourceSettings.get(soc
					.getSpimSource().getName());
				final ConverterSetup setup = viewer.getConverterSetups()
					.getConverterSetup(soc);
				if (settings == null || setup == null) continue;
				if (settings.sliderMin != null && settings.sliderMax != null) viewer
					.setSliderBounds(setup, new Bounds(settings.sliderMin,
						settings.sliderMax));
				settings.applyTo(setup);
				viewer.setLut(soc, settings.lut);
				viewer.setFilter(soc, settings.filter);
				if (settings.visible != null) viewer.state().setSourceActive(soc,
					settings.visible);
			}
		}
		finally {
			if (onFxThread) applyingSourceSettings = false;
		}
	}

	/** Called by a section when the user changed its settings. */
	void sectionEdited(final String title, final Map<String, String> changed) {
		if (!changed.isEmpty()) settings.computeIfAbsent(title,
			k -> new LinkedHashMap<>()).putAll(changed);
	}

	/** Renames stored settings of earlier versions. */
	private void updateSettings() {
		if (archive != null && archive.isDna()) DnaLocationSection.updateSettings(
			settings);
	}

	/** Uses the defaults for all settings that are not stored. */
	private void settingsReset() {
		updateSettings();
		for (ImageSection section : sections) {
			final Map<String, String> values = new LinkedHashMap<>(sectionDefaults
				.getOrDefault(section.getTitle(), Collections.emptyMap()));
			final Map<String, String> stored = settings.get(section.getTitle());
			if (stored != null) values.putAll(stored);
			section.setSettings(values);
		}
		if (defaultDisplay != null) {
			final Map<String, String> display = new LinkedHashMap<>(defaultDisplay);
			final Map<String, String> stored = settings.get(DISPLAY);
			if (stored != null) display.putAll(stored);
			applyDisplay(display);
		}
	}

	private static File getRoverFile(final Dragboard dragboard) {
		return dragboard.hasFiles() && dragboard.getFiles().size() == 1 &&
			dragboard.getFiles().get(0).getName().endsWith(".rover") ? dragboard
				.getFiles().get(0) : null;
	}

	/**
	 * Uses the Image settings of a rover file: those of the sources in it, by
	 * name, and of the sections and display options, which are the defaults if
	 * they are not in it. The view is kept.
	 *
	 * @return false if the file has no Image settings.
	 */
	public boolean importSettings(final File file) {
		final JsonNode node;
		try {
			node = findSettings(new ObjectMapper().readTree(file));
			if (node == null) {
				showImportError(file, "It has no settings of the Image tabs.");
				return false;
			}
			applySettings(node);
		}
		catch (IOException | RuntimeException e) {
			showImportError(file, e.getMessage());
			return false;
		}
		return true;
	}

	/**
	 * Uses Image settings found by {@link #findSettings}: those of the sources in
	 * them, by name, and of the sections and display options, which are the
	 * defaults if they are not in them.
	 */
	public void applySettings(final JsonNode node) throws IOException {
		final List<SourceDisplaySettings> sources = new ArrayList<>();
		final Map<String, Map<String, String>> sectionValues =
			new LinkedHashMap<>();
		{
			if (node.has("sources")) {
				final JsonParser parser = node.get("sources").traverse();
				parser.nextToken();
				while (parser.nextToken() != JsonToken.END_ARRAY)
					sources.add(new SourceDisplaySettings(parser));
			}
			if (node.has("sections")) node.get("sections").fields().forEachRemaining(
				section -> {
					final Map<String, String> values = new LinkedHashMap<>();
					section.getValue().fields().forEachRemaining(value -> values.put(
						value.getKey(), value.getValue().asText()));
					sectionValues.put(section.getKey(), values);
				});
		}
		settings.clear();
		settings.putAll(sectionValues);
		settingsReset();
		if (!sources.isEmpty()) sourceSettings.edit(sources);
	}

	/** The Image settings in a rover file, also from earlier versions. */
	public static JsonNode findSettings(final JsonNode root) {
		if (root == null) return null;
		if (root.has(SETTINGS_FIELD)) return root.get(SETTINGS_FIELD);
		for (String tab : new String[] { "metadataTab", "moleculesTab" }) {
			final JsonNode viewer = root.path(tab).path("centerPane").path(
				"imageViewer");
			if (viewer.has("sources") || viewer.has("sections")) return viewer;
		}
		return null;
	}

	private void showImportError(final File file, final String message) {
		if (getScene() == null) return;
		new RoverErrorDialog(getScene().getWindow(), "The Image settings of " +
			file.getName() + " could not be loaded. " + (message == null ? ""
				: message)).show();
	}

	private Map<String, String> getDisplay() {
		final Map<String, String> display = new LinkedHashMap<>();
		display.put("interpolation", viewer.getInterpolationMode().name());
		display.put("screenResolution", String.valueOf(viewer
			.isRenderAtPhysicalPixels()));
		display.put("renderTiming", String.valueOf(viewer.isShowRenderStats()));
		display.put("playSpeed", String.valueOf(viewer.getPlaySpeed()));
		display.put("playLoop", String.valueOf(viewer.isLooping()));
		return display;
	}

	private void displayEdited() {
		if (viewer == null || applyingDisplay) return;
		final Map<String, String> now = getDisplay();
		final Map<String, String> changed = new LinkedHashMap<>();
		now.forEach((name, value) -> {
			if (lastDisplay == null || !value.equals(lastDisplay.get(name))) changed
				.put(name, value);
		});
		lastDisplay = now;
		sectionEdited(DISPLAY, changed);
	}

	private void applyDisplay(final Map<String, String> display) {
		if (viewer == null || display == null) return;
		applyingDisplay = true;
		try {
			final String mode = display.get("interpolation");
			for (InterpolationMode m : InterpolationMode.values())
				if (m.name().equals(mode)) viewer.setInterpolationMode(m);
			final String screen = display.get("screenResolution");
			if (screen != null) viewer.setRenderAtPhysicalPixels(Boolean
				.parseBoolean(screen));
			final String timing = display.get("renderTiming");
			if (timing != null) viewer.setShowRenderStats(Boolean.parseBoolean(
				timing));
			final String loop = display.get("playLoop");
			if (loop != null) viewer.setLooping(Boolean.parseBoolean(loop));
			final String speed = display.get("playSpeed");
			if (speed != null && speed.matches("[1-9]\\d{0,3}")) viewer.setPlaySpeed(
				Integer.parseInt(speed));
		}
		finally {
			applyingDisplay = false;
		}
		lastDisplay = getDisplay();
	}

	/**
	 * Restores the settings written for each Image tab by earlier versions, which
	 * include those written by {@link #settingsToJSON} now.
	 */
	public void fromJSON(final JsonParser jParser) throws IOException {
		settingsFromJSON(jParser);
	}

	/**
	 * Writes the settings as a JSON object: those of the sources, the sections
	 * and the display options, and whether the side panel is shown.
	 */
	public void settingsToJSON(final JsonGenerator jGenerator)
		throws IOException
	{
		jGenerator.writeStartObject();
		jGenerator.writeBooleanField("sidePanel", sidePanelVisible);
		jGenerator.writeArrayFieldStart("sources");
		for (SourceDisplaySettings settings : sourceSettings.getAll())
			settings.toJSON(jGenerator);
		jGenerator.writeEndArray();
		jGenerator.writeObjectFieldStart("sections");
		for (Map.Entry<String, Map<String, String>> section : settings
			.entrySet())
		{
			jGenerator.writeObjectFieldStart(section.getKey());
			for (Map.Entry<String, String> setting : section.getValue().entrySet())
				jGenerator.writeStringField(setting.getKey(), setting.getValue());
			jGenerator.writeEndObject();
		}
		jGenerator.writeEndObject();
		jGenerator.writeObjectFieldStart("playRanges");
		for (Map.Entry<String, PlayRange> entry : playRanges.entrySet()) {
			// The record may have been deleted.
			if (archive != null && !archive.get().containsMetadata(entry.getKey()))
				continue;
			jGenerator.writeArrayFieldStart(entry.getKey());
			jGenerator.writeNumber(entry.getValue().first());
			jGenerator.writeNumber(entry.getValue().last());
			jGenerator.writeEndArray();
		}
		jGenerator.writeEndObject();
		jGenerator.writeEndObject();
	}

	/** Restores the settings written by {@link #settingsToJSON}. */
	public void settingsFromJSON(final JsonParser jParser) throws IOException {
		while (jParser.nextToken() != JsonToken.END_OBJECT) {
			final String field = jParser.getCurrentName();
			jParser.nextToken();
			if (!readSetting(field, jParser)) jParser.skipChildren();
		}
	}

	private boolean readSetting(final String field, final JsonParser jParser)
		throws IOException
	{
		if ("sources".equals(field)) {
			final List<SourceDisplaySettings> restored = new ArrayList<>();
			while (jParser.nextToken() != JsonToken.END_ARRAY)
				restored.add(new SourceDisplaySettings(jParser));
			sourceSettings.putAll(restored);
			return true;
		}
		if ("sidePanel".equals(field)) {
			sidePanelVisible = jParser.getBooleanValue();
			if (viewerPane != null) viewerPane.setSidePanelVisible(
				sidePanelVisible);
			return true;
		}
		if ("playRanges".equals(field)) {
			while (jParser.nextToken() != JsonToken.END_OBJECT) {
				final String uid = jParser.getCurrentName();
				jParser.nextToken();
				final List<Integer> values = new ArrayList<>();
				while (jParser.nextToken() != JsonToken.END_ARRAY)
					values.add(jParser.getIntValue());
				if (values.size() == 2) playRanges.put(uid, new PlayRange(values.get(0),
					values.get(1)));
			}
			if (viewer != null && loaded.get()) viewer.setPlayRange(playRanges.get(
				metaUID));
			return true;
		}
		if (!"sections".equals(field)) return false;
		while (jParser.nextToken() != JsonToken.END_OBJECT) {
			final String title = jParser.getCurrentName();
			final Map<String, String> values = new LinkedHashMap<>();
			jParser.nextToken();
			while (jParser.nextToken() != JsonToken.END_OBJECT) {
				final String name = jParser.getCurrentName();
				jParser.nextToken();
				values.put(name, jParser.getText());
			}
			sectionEdited(title, values);
		}
		updateSettings();
		for (ImageSection section : sections)
			section.setSettings(settings.get(section.getTitle()));
		applyDisplay(settings.get(DISPLAY));
		return true;
	}

	// ---------------------------------------------------------------------

	/** The archive shown, with what the sections need to know about it. */
	public static final class Archive {

		private final MoleculeArchive<Molecule, MarsMetadata, MoleculeArchiveProperties<Molecule, MarsMetadata>, MoleculeArchiveIndex<Molecule, MarsMetadata>> archive;

		Archive(
			final MoleculeArchive<Molecule, MarsMetadata, MoleculeArchiveProperties<Molecule, MarsMetadata>, MoleculeArchiveIndex<Molecule, MarsMetadata>> archive)
		{
			this.archive = Objects.requireNonNull(archive);
		}

		public
			MoleculeArchive<Molecule, MarsMetadata, MoleculeArchiveProperties<Molecule, MarsMetadata>, MoleculeArchiveIndex<Molecule, MarsMetadata>>
			get()
		{
			return archive;
		}

		boolean isSingleMolecule() {
			return (Object) archive instanceof SingleMoleculeArchive;
		}

		boolean isDna() {
			return (Object) archive instanceof DnaMoleculeArchive;
		}

		boolean isObject() {
			return (Object) archive instanceof ObjectArchive;
		}

		/** Names of all table columns or of all parameters. */
		public Collection<String> getNames(final boolean columns) {
			final Collection<String> names = columns ? archive.properties()
				.getColumnSet() : archive.properties().getParameterSet();
			return names == null ? Collections.emptySet() : new ArrayList<>(names);
		}

		/** Visits the molecules of a record until {@code canceled} is true. */
		public void forEachMolecule(final String metaUID,
			final BooleanSupplier canceled, final Consumer<Molecule> visitor)
		{
			for (String uid : new ArrayList<>(archive.getMoleculeUIDs())) {
				if (canceled.getAsBoolean()) return;
				if (!metaUID.equals(archive.getMetadataUIDforMolecule(uid))) continue;
				final Molecule molecule = archive.get(uid);
				if (molecule != null) visitor.accept(molecule);
			}
		}
	}
}
