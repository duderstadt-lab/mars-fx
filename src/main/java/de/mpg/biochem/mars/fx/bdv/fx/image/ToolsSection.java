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

import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

import org.scijava.command.DynamicCommand;

import de.mpg.biochem.mars.fx.bdv.DnaMolecule.DnaRecords;
import de.mpg.biochem.mars.fx.bdv.commands.MarsDNAFinderBdvCommand;
import de.mpg.biochem.mars.fx.bdv.commands.MarsDNAPeakTrackerBdvCommand;
import de.mpg.biochem.mars.fx.bdv.commands.MarsObjectIntegrationBdvCommand;
import de.mpg.biochem.mars.fx.bdv.commands.MarsObjectTrackerBdvCommand;
import de.mpg.biochem.mars.fx.bdv.commands.MarsPeakTrackerBdvCommand;
import de.mpg.biochem.mars.fx.bdv.fx.ViewerOverlay;
import de.mpg.biochem.mars.fx.dialogs.RoverConfirmationDialog;
import de.mpg.biochem.mars.fx.molecule.AbstractMoleculeArchiveFxFrame;
import de.mpg.biochem.mars.image.DNASegment;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.VBox;

/**
 * Buttons for the commands that work on the image, depending on the type of
 * archive. Commands that add molecules work in the Image tab of the metadata
 * records; their buttons in that of the molecules switch to it. Commands for
 * the selected molecule are in the Image tab of the molecules.
 */
class ToolsSection extends ImageSection {

	private static final String TRACK_PEAKS = "Track Peaks", TRACK_PEAKS_TIP =
		"Find and track peaks and add them as molecules";
	private static final String FIND_OBJECTS = "Find Objects...",
			FIND_OBJECTS_TIP = "Find and track objects and add them to the archive";
	private static final String FIND_DNA = "Find DNA...", FIND_DNA_TIP =
		"Find DNAs and add them as molecules";
	private static final String DRAW_DNA = "Draw DNAs", DRAW_DNA_TIP =
		"Click both ends of each DNA. Switch off to add them as molecules";

	private final VBox box = new VBox(6);

	private ToggleButton drawButton;
	private DnaLineTool lineTool;
	private String drawingMetaUID;

	/**
	 * @param others sections that may have tools of their own.
	 */
	ToolsSection(final MarsImagePane pane, final List<ImageSection> others) {
		super(pane, "Tools");
		box.setPadding(new Insets(6));
		box.disableProperty().bind(pane.loadedProperty().not());
		final MarsImagePane.Archive archive = pane.getArchive();

		if (pane.isMoleculeView()) {
			if (archive.isDna()) add("Add Track...",
				"Track peaks on the selected DNA and add them to its table",
				MarsDNAPeakTrackerBdvCommand::new, command -> {
					command.setBdvView(pane);
					command.setArchive(archive.get());
				});
			if (archive.isObject()) add("Integrate Objects...",
				"Measure the intensity inside the outline of the selected object or of all objects",
				MarsObjectIntegrationBdvCommand::new, command -> {
					command.setBdvView(pane);
					command.setArchive(archive.get());
					command.setSelectedObjectUID(pane.getSelectedMolecule().getUID());
				});
			others.forEach(section -> box.getChildren().addAll(section.getTools()));
			if (archive.isSingleMolecule()) box.getChildren().add(metadataToolButton(
				TRACK_PEAKS, TRACK_PEAKS_TIP));
			if (archive.isObject()) box.getChildren().add(metadataToolButton(
				FIND_OBJECTS, FIND_OBJECTS_TIP));
			if (archive.isDna()) box.getChildren().addAll(metadataToolButton(FIND_DNA,
				FIND_DNA_TIP), metadataToolButton(DRAW_DNA, DRAW_DNA_TIP));
			addExport();
			return;
		}

		if (archive.isSingleMolecule()) box.getChildren().add(metadataTool(
			panelCommandButton(TRACK_PEAKS, TRACK_PEAKS_TIP,
				MarsPeakTrackerBdvCommand::new, command -> {
					command.setBdvView(pane);
					command.setArchive(archive.get());
				})));
		if (archive.isObject()) box.getChildren().add(metadataTool(commandButton(
			FIND_OBJECTS, FIND_OBJECTS_TIP, MarsObjectTrackerBdvCommand::new,
			command -> {
				command.setBdvView(pane);
				command.setArchive(archive.get());
			})));
		if (archive.isDna()) {
			box.getChildren().add(metadataTool(commandButton(FIND_DNA, FIND_DNA_TIP,
				MarsDNAFinderBdvCommand::new, command -> {
					command.setBdvView(pane);
					command.setArchive(archive.get());
				})));
			addDrawingTools();
		}
		others.forEach(section -> box.getChildren().addAll(section.getTools()));
		addExport();
	}

	private void addExport() {
		final Button button = new Button("Export Region...");
		button.setTooltip(new Tooltip(
			"Select a region and open it as a normal ImageJ image"));
		button.setMaxWidth(Double.MAX_VALUE);
		button.setOnAction(e -> ExportDialog.open(pane, box.getScene()
			.getWindow()));
		box.getChildren().add(button);
	}

	@Override
	protected Node getNode() {
		return box;
	}

	@Override
	protected void recordChanged() {
		// The lines belong to the record they were drawn on.
		if (lineTool != null && !drawingMetaUID.equals(pane.getMetadataUID()))
			drawButton.setSelected(false);
	}

	@Override
	protected void dispose() {
		lineTool = null;
	}

	private <C extends DynamicCommand> void add(final String text,
		final String tooltip, final Supplier<C> command,
		final Consumer<C> configure)
	{
		box.getChildren().add(commandButton(text, tooltip, command, configure));
	}

	// ---------------------------------------------------------------------
	// Drawing DNAs

	private void addDrawingTools() {
		drawButton = metadataTool(new ToggleButton(DRAW_DNA));
		drawButton.setTooltip(new Tooltip(DRAW_DNA_TIP + "."));
		final Button removeLast = new Button("Remove last");
		final Button clear = new Button("Clear");
		removeLast.disableProperty().bind(drawButton.selectedProperty().not());
		clear.disableProperty().bind(drawButton.selectedProperty().not());
		removeLast.setOnAction(e -> lineTool.removeLast());
		clear.setOnAction(e -> lineTool.clear());
		drawButton.selectedProperty().addListener((ob, o, selected) -> {
			if (selected) startDrawing();
			else finishDrawing();
		});
		box.getChildren().add(new FlowPane(6, 6, drawButton, removeLast, clear));
	}

	private void startDrawing() {
		drawingMetaUID = pane.getMetadataUID();
		lineTool = new DnaLineTool(pane.getViewer()::repaintOverlays);
		pane.getViewer().addOverlay(lineTool);
		pane.getViewer().setMouseTool(lineTool);
	}

	private void finishDrawing() {
		if (lineTool == null) return;
		final List<DNASegment> segments = lineTool.getSegments();
		final String metaUID = drawingMetaUID;
		pane.getViewer().setMouseTool(null);
		pane.getViewer().removeOverlay((ViewerOverlay) lineTool);
		lineTool = null;
		if (segments.isEmpty()) return;

		// Not from within the change that ended the drawing.
		Platform.runLater(() -> {
			if (pane.getArchive() == null || box.getScene() == null) return;
			final AbstractMoleculeArchiveFxFrame<?, ?> frame =
				(AbstractMoleculeArchiveFxFrame<?, ?>) pane.getArchive().get()
					.getWindow();
			new RoverConfirmationDialog(box.getScene().getWindow(),
				"Create DnaMolecule records from drawn DNAs?", "Yes", "No")
					.showAndWait().ifPresent(result -> {
						if (result.getButtonData().isDefaultButton()) frame.runTask(
							() -> DnaRecords.create(pane.getArchive().get(), metaUID,
								segments), "Creating DnaMolecule records...");
					});
		});
	}
}
