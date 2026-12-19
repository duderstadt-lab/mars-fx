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

package de.mpg.biochem.mars.fx.molecule.metadataTab;

import java.io.IOException;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicLong;

import org.scijava.Context;
import org.scijava.plugin.Parameter;

import org.kordamp.ikonli.material.Material;

import com.fasterxml.jackson.core.JsonToken;

import bdv.tools.brightness.ConverterSetup;
import bdv.viewer.SourceAndConverter;
import de.mpg.biochem.mars.fx.bdv.MarsBdvSources;
import de.mpg.biochem.mars.fx.bdv.SourceDisplaySettings;
import de.mpg.biochem.mars.fx.bdv.fx.MarsViewerFX;
import de.mpg.biochem.mars.fx.bdv.fx.MarsViewerFXPane;
import de.mpg.biochem.mars.fx.editor.LogPane;
import de.mpg.biochem.mars.fx.event.InitializeMoleculeArchiveEvent;
import de.mpg.biochem.mars.fx.event.MetadataEvent;
import de.mpg.biochem.mars.fx.event.MetadataSelectionChangedEvent;
import de.mpg.biochem.mars.fx.event.MoleculeArchiveEvent;
import de.mpg.biochem.mars.fx.molecule.metadataTab.dashboard.MarsMetadataDashboard;
import de.mpg.biochem.mars.fx.util.ActionUtils;
import de.mpg.biochem.mars.metadata.MarsMetadata;
import de.mpg.biochem.mars.molecule.AbstractJsonConvertibleRecord;
import javafx.event.Event;
import javafx.event.EventHandler;
import javafx.scene.Node;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TabPane.TabClosingPolicy;
import javafx.scene.layout.BorderPane;

public abstract class AbstractMetadataCenterPane<I extends MarsMetadata> extends
	AbstractJsonConvertibleRecord implements MetadataSubPane
{

	protected TabPane tabPane;
	protected BorderPane OMEContainer;
	protected Tab OMETab;
	protected MarsOMEView OMEView;

	protected Tab logTab;
	protected BorderPane logContainer;
	protected LogPane logPane;

	protected Tab marsMetadataDashboardTab;
	protected MarsMetadataDashboard<I> marsMetadataDashboardPane;

	protected Tab BdvTab;
	protected BdvViewTable bdvViewTable;

	// Image tab: a JavaFX BigDataViewer display of the selected record's Bdv
	// sources. The viewer and its threads are created the first time the tab
	// is selected.
	protected Tab imageTab;
	protected MarsViewerFXPane imageViewerPane;
	protected MarsViewerFX imageViewer;
	// Colour and display range by source name, saved in the rover file.
	protected final Map<String, SourceDisplaySettings> imageDisplaySettings =
		new LinkedHashMap<>();
	protected boolean imageSidePanelVisible = true;
	protected MarsBdvSources<?> imageSources;
	protected ExecutorService imageLoader;
	protected final AtomicLong imageLoadGeneration = new AtomicLong();

	protected HashSet<String> refreshedTabs;

	protected I marsMetadata;

	@Parameter
	protected Context context;

	public AbstractMetadataCenterPane(final Context context) {
		super();
		context.inject(this);
		tabPane = new TabPane();
		tabPane.setFocusTraversable(false);

		OMETab = new Tab();
		OMETab.setText("OME");
		OMEContainer = new BorderPane();
		OMEView = new MarsOMEView(context);
		OMEContainer.setCenter(OMEView.getNode());
		OMETab.setContent(OMEContainer);

		tabPane.getTabs().add(OMETab);
		tabPane.setTabClosingPolicy(TabClosingPolicy.UNAVAILABLE);

		BdvTab = new Tab();
		BdvTab.setText("Bdv Sources");
		bdvViewTable = new BdvViewTable();
		BdvTab.setContent(bdvViewTable.getNode());
		tabPane.getTabs().add(BdvTab);

		imageTab = new Tab();
		imageTab.setText("Image");
		imageTab.selectedProperty().addListener((ob, o, selected) -> {
			if (imageViewer != null) imageViewer.setRendering(selected);
		});
		tabPane.getTabs().add(imageTab);

		logTab = new Tab();
		logTab.setText("Log");
		logContainer = new BorderPane();

		logTab.setContent(logContainer);

		logPane = new LogPane();
		// logPane.setEditable(false);
		logContainer.setCenter(logPane.getNode());

		tabPane.getTabs().add(logTab);

		marsMetadataDashboardTab = new Tab();
		marsMetadataDashboardTab.setText("");
		marsMetadataDashboardTab.setGraphic(ActionUtils.icon(Material.DASHBOARD, "1.0em"));
		marsMetadataDashboardPane = new MarsMetadataDashboard<I>(context);
		marsMetadataDashboardTab.setContent(marsMetadataDashboardPane.getNode());

		tabPane.getTabs().add(marsMetadataDashboardTab);

		tabPane.setStyle("");
		tabPane.getStylesheets().clear();

		tabPane.getSelectionModel().select(OMETab);

		refreshedTabs = new HashSet<String>();

		getNode().addEventHandler(MetadataEvent.METADATA_EVENT, this);
		getNode().addEventHandler(MoleculeArchiveEvent.MOLECULE_ARCHIVE_EVENT,
			new EventHandler<MoleculeArchiveEvent>()
			{

				@Override
				public void handle(MoleculeArchiveEvent e) {
					if (e.getEventType().getName().equals(
						"INITIALIZE_MOLECULE_ARCHIVE"))
			{
						marsMetadataDashboardPane.fireEvent(
							new InitializeMoleculeArchiveEvent(e.getArchive()));
						if (e.getArchive() == null) marsMetadata = null;
						resetImageViewer(e.getArchive() == null);
						e.consume();
					}
				}
			});

		tabPane.getSelectionModel().selectedItemProperty().addListener((ov, oldTab,
			newTab) -> {
			refreshSelectedTab();
		});
	}

	public void refreshSelectedTab() {
		Tab selectedTab = tabPane.getSelectionModel().selectedItemProperty().get();
		String tabName = selectedTab.getText();

		// Tab has already been refreshed
		if (refreshedTabs.contains(tabName)) return;

		if (selectedTab.equals(OMETab)) {
			loadOMEMetadata();
		}
		else if (selectedTab.equals(imageTab)) {
			loadImage();
		}
		else if (selectedTab.equals(logTab)) {
			loadLog();
		}
		else if (selectedTab.equals(marsMetadataDashboardTab)) {
			marsMetadataDashboardPane.fireEvent(new MetadataSelectionChangedEvent(
				marsMetadata));
		}
		else {

		}
		refreshedTabs.add(tabName);
	}

	/**
	 * Shows the Bdv sources of the selected record in the Image tab. Sources are
	 * opened on a background thread; if the selection changes meanwhile, the
	 * stale result is dropped.
	 */
	@SuppressWarnings({ "rawtypes", "unchecked" })
	protected void loadImage() {
		// Nothing to show: don't start the viewer's threads (this also keeps a
		// closing archive window from recreating a disposed viewer).
		if (marsMetadata == null && imageViewer == null) return;

		if (imageViewer == null) {
			imageViewerPane = new MarsViewerFXPane();
			imageViewerPane.setSidePanelVisible(imageSidePanelVisible);
			imageViewerPane.sidePanelVisibleProperty().addListener((ob, o,
				visible) -> imageSidePanelVisible = visible);
			imageViewer = imageViewerPane.getViewer();
			imageViewer.setShowRenderStats(false);
			imageViewer.setRendering(imageTab.isSelected());
			imageTab.setContent(imageViewerPane);
		}
		// Keep the settings of the record shown so far.
		captureImageDisplaySettings();
		if (imageSources == null) imageSources = new MarsBdvSources(true);
		if (imageLoader == null) imageLoader = Executors.newSingleThreadExecutor(
			r -> {
				Thread thread = new Thread(r, "Mars image tab loader");
				thread.setDaemon(true);
				return thread;
			});

		final long generation = imageLoadGeneration.incrementAndGet();
		final MarsMetadata meta = marsMetadata;
		final MarsViewerFX viewer = imageViewer;
		final MarsBdvSources<?> sources = imageSources;

		if (meta == null || meta.getBdvSources() == null || meta.getBdvSources()
			.isEmpty())
		{
			viewer.clearSources();
			viewer.setMessage(meta == null ? null
				: "No Bdv sources for this record.\nAdd them in the Bdv Sources tab.");
			return;
		}

		viewer.setMessage("Loading...");
		imageLoader.submit(() -> {
			try {
				sources.load(meta);
			}
			catch (IOException | RuntimeException e) {
				e.printStackTrace();
				if (generation == imageLoadGeneration.get()) {
					viewer.clearSources();
					viewer.setMessage("Could not open the Bdv sources:\n" + e
						.getMessage());
				}
				return;
			}
			if (generation != imageLoadGeneration.get()) return;

			viewer.setSources((java.util.List) sources.getViewSources(meta
				.getUID()), sources.getNumTimePoints(meta.getUID()));
			viewer.initBrightness();
			applyImageDisplaySettings(viewer);
			viewer.setFullView();
			viewer.setMessage(null);
		});
	}

	/**
	 * Drops the Image tab's cached sources, for example when a new archive is
	 * loaded. With {@code dispose} the viewer's threads are also stopped, as
	 * when the archive window closes.
	 */
	protected void resetImageViewer(boolean dispose) {
		imageLoadGeneration.incrementAndGet();
		if (imageViewer != null) {
			if (dispose) {
				captureImageDisplaySettings();
				imageViewer.dispose();
				imageViewer = null;
				imageViewerPane = null;
				imageTab.setContent(null);
			}
			else {
				captureImageDisplaySettings();
				imageViewer.clearSources();
			}
		}
		if (imageSources != null) {
			final MarsBdvSources<?> sources = imageSources;
			imageSources = null;
			if (imageLoader != null) imageLoader.submit(sources::close);
			else sources.close();
		}
		if (dispose && imageLoader != null) {
			imageLoader.shutdown();
			imageLoader = null;
		}
	}

	/** Stores the colour and display range of the sources shown. */
	protected void captureImageDisplaySettings() {
		if (imageViewer == null) return;
		for (SourceAndConverter<?> soc : imageViewer.state().getSources()) {
			ConverterSetup setup = imageViewer.getConverterSetups()
				.getConverterSetup(soc);
			if (setup == null) continue;
			String name = soc.getSpimSource().getName();
			SourceDisplaySettings settings = new SourceDisplaySettings(name, setup);
			settings.lut = imageViewer.getLutName(soc);
			imageDisplaySettings.put(name, settings);
		}
	}

	/** Restores saved colours and display ranges by source name. */
	protected void applyImageDisplaySettings(MarsViewerFX viewer) {
		for (SourceAndConverter<?> soc : viewer.state().getSources()) {
			SourceDisplaySettings settings = imageDisplaySettings.get(soc
				.getSpimSource().getName());
			ConverterSetup setup = viewer.getConverterSetups().getConverterSetup(
				soc);
			if (settings == null || setup == null) continue;
			settings.applyTo(setup);
			viewer.setLut(soc, settings.lut);
		}
	}

	protected void loadOMEMetadata() {
		if (marsMetadata == null) return;
		OMEView.fill(marsMetadata);
	}

	@Override
	protected void createIOMaps() {

		setJsonField("marsMetadataDashboard", jGenerator -> {
			jGenerator.writeFieldName("marsMetadataDashboard");
			marsMetadataDashboardPane.toJSON(jGenerator);
		}, jParser -> marsMetadataDashboardPane.fromJSON(jParser));

		setJsonField("imageViewer", jGenerator -> {
			captureImageDisplaySettings();
			jGenerator.writeObjectFieldStart("imageViewer");
			jGenerator.writeBooleanField("sidePanel", imageSidePanelVisible);
			jGenerator.writeArrayFieldStart("sources");
			for (SourceDisplaySettings settings : imageDisplaySettings.values())
				settings.toJSON(jGenerator);
			jGenerator.writeEndArray();
			jGenerator.writeEndObject();
		}, jParser -> {
			while (jParser.nextToken() != JsonToken.END_OBJECT) {
				String field = jParser.getCurrentName();
				jParser.nextToken();
				if ("sidePanel".equals(field)) {
					imageSidePanelVisible = jParser.getBooleanValue();
					if (imageViewerPane != null) imageViewerPane.setSidePanelVisible(
						imageSidePanelVisible);
				}
				else if ("sources".equals(field)) {
					while (jParser.nextToken() != JsonToken.END_ARRAY) {
						SourceDisplaySettings settings = new SourceDisplaySettings(jParser);
						imageDisplaySettings.put(settings.name, settings);
					}
				}
				else jParser.skipChildren();
			}
		});

		/*
		 * 
		 * The fields below are needed for backwards compatibility.
		 * 
		 * Please remove for a future release.
		 * 
		 */

		setJsonField("MarsMetadataDashboard", null,
			jParser -> marsMetadataDashboardPane.fromJSON(jParser));
	}

	protected void loadLog() {
		if (marsMetadata != null)
			logPane.setMarkdown(marsMetadata.getLog());
	}

	@SuppressWarnings("unchecked")
	@Override
	public void onMetadataSelectionChangedEvent(MarsMetadata marsMetadata) {
		this.marsMetadata = (I) marsMetadata;
		// all tabs are now stale
		refreshedTabs.clear();
		
		refreshSelectedTab();

		bdvViewTable.fireEvent(new MetadataSelectionChangedEvent(marsMetadata));
		marsMetadataDashboardPane.fireEvent(new MetadataSelectionChangedEvent(
			marsMetadata));
	}

	@Override
	public Node getNode() {
		return tabPane;
	}

	@Override
	public void fireEvent(Event event) {
		getNode().fireEvent(event);
	}

	@Override
	public void handle(MetadataEvent event) {
		event.invokeHandler(this);
		event.consume();
	}
}
