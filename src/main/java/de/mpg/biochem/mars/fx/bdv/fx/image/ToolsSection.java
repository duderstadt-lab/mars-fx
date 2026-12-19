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

import java.awt.Window;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.function.Consumer;
import java.util.function.Supplier;

import javax.swing.JDialog;

import org.scijava.Context;
import org.scijava.command.DynamicCommand;
import org.scijava.module.ModuleService;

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
 * archive. Commands that add molecules are in the Image tab of the metadata
 * records, commands for the selected molecule are in that of the molecules.
 */
class ToolsSection extends ImageSection {

	private final VBox box = new VBox(6);

	private ToggleButton drawButton;
	private DnaLineTool lineTool;
	private String drawingMetaUID;

	ToolsSection(final MarsImagePane pane) {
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
			return;
		}

		if (archive.isSingleMolecule()) add("Track Peaks...",
			"Find and track peaks and add them as molecules",
			MarsPeakTrackerBdvCommand::new, command -> {
				command.setBdvView(pane);
				command.setArchive(archive.get());
			});
		if (archive.isObject()) add("Find Objects...",
			"Find and track objects and add them to the archive",
			MarsObjectTrackerBdvCommand::new, command -> {
				command.setBdvView(pane);
				command.setArchive(archive.get());
			});
		if (archive.isDna()) {
			add("Find DNA...", "Find DNAs and add them as molecules",
				MarsDNAFinderBdvCommand::new, command -> {
					command.setBdvView(pane);
					command.setArchive(archive.get());
				});
			addDrawingTools();
		}
	}

	/** True if there are no tools for this archive. */
	boolean isEmpty() {
		return box.getChildren().isEmpty();
	}

	@Override
	Node getNode() {
		return box;
	}

	@Override
	void recordChanged() {
		// The lines belong to the record they were drawn on.
		if (lineTool != null && !drawingMetaUID.equals(pane.getMetadataUID()))
			drawButton.setSelected(false);
	}

	@Override
	void dispose() {
		lineTool = null;
	}

	private <C extends DynamicCommand> void add(final String text,
		final String tooltip, final Supplier<C> command,
		final Consumer<C> configure)
	{
		final Button button = new Button(text);
		button.setTooltip(new Tooltip(tooltip));
		button.setMaxWidth(Double.MAX_VALUE);
		if (pane.isMoleculeView()) button.disableProperty().bind(pane
			.moleculeSelectedProperty().not());
		button.setOnAction(e -> {
			final Thread thread = new Thread(() -> open(command.get(), configure),
				"Mars image command");
			thread.setDaemon(true);
			thread.start();
		});
		box.getChildren().add(button);
	}

	/**
	 * Opens the dialog of a command, or brings it to the front if it is already
	 * open. The command is configured and run directly, without the usual pre-
	 * and postprocessors, as the BigDataViewer window does.
	 */
	private <C extends DynamicCommand> void open(final C command,
		final Consumer<C> configure)
	{
		final Context context = pane.getContext();
		command.setContext(context);
		final String title = command.getInfo().getLabel();
		for (Window window : Window.getWindows())
			if (window instanceof JDialog && window.isVisible() && title.equals(
				((JDialog) window).getTitle()))
			{
				window.toFront();
				window.repaint();
				return;
			}
		configure.accept(command);
		try {
			context.service(ModuleService.class).run(command, true).get();
		}
		catch (InterruptedException | ExecutionException e) {
			e.printStackTrace();
		}
	}

	// ---------------------------------------------------------------------
	// Drawing DNAs

	private void addDrawingTools() {
		drawButton = new ToggleButton("Draw DNAs");
		drawButton.setTooltip(new Tooltip(
			"Click both ends of each DNA. Switch off to add them as molecules."));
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
