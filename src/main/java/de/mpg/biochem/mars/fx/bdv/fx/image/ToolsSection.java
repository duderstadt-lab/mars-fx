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

import de.mpg.biochem.mars.fx.bdv.commands.MarsDNAFinderBdvCommand;
import de.mpg.biochem.mars.fx.bdv.commands.MarsDNAPeakTrackerBdvCommand;
import de.mpg.biochem.mars.fx.bdv.commands.MarsObjectIntegrationBdvCommand;
import de.mpg.biochem.mars.fx.bdv.commands.MarsObjectTrackerBdvCommand;
import de.mpg.biochem.mars.fx.bdv.commands.MarsPeakTrackerBdvCommand;
import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.VBox;

/**
 * Buttons for the commands that work on the image, depending on the type of
 * archive: those that add molecules to the record shown, then those for the
 * selected molecule.
 */
class ToolsSection extends ImageSection {

	private final VBox box = new VBox(6);

	/**
	 * @param others sections that may have tools of their own.
	 * @param rois lists the DNAs that are drawn and found, null if the archive is
	 *          not for DNAs.
	 */
	ToolsSection(final MarsImagePane pane, final List<ImageSection> others,
		final RoiManagerSection rois)
	{
		super(pane, "Tools");
		box.setPadding(new Insets(6));
		box.disableProperty().bind(pane.loadedProperty().not());
		final MarsImagePane.Archive archive = pane.getArchive();

		if (archive.isSingleMolecule()) add(commandButton("Track Peaks",
			"Find and track peaks and add them as molecules",
			MarsPeakTrackerBdvCommand::new, command -> {
				command.setBdvView(pane);
				command.setArchive(archive.get());
			}));
		if (archive.isObject()) {
			add(commandButton("Find Objects",
				"Find and track objects and add them to the archive",
				MarsObjectTrackerBdvCommand::new, command -> {
					command.setBdvView(pane);
					command.setArchive(archive.get());
				}));
			add(moleculeCommandButton("Integrate Objects",
				"Measure the intensity inside the outline of the selected object or of all objects",
				MarsObjectIntegrationBdvCommand::new, command -> {
					command.setBdvView(pane);
					command.setArchive(archive.get());
					command.setSelectedObjectUID(pane.getSelectedMolecule().getUID());
				}));
		}
		if (rois != null) {
			add(commandButton("Find DNAs",
				"Find DNAs and list them in the ROI Manager",
				MarsDNAFinderBdvCommand::new, command -> {
					command.setBdvView(pane);
					command.setReceiver(rois::addFound);
					command.setDrawnLength(rois::getDrawnLength);
				}));
			add(rois.getDrawButton());
			add(moleculeCommandButton("Add Track",
				"Track peaks on the selected DNA and add them to its table",
				MarsDNAPeakTrackerBdvCommand::new, command -> {
					command.setBdvView(pane);
					command.setArchive(archive.get());
				}));
		}
		others.forEach(section -> box.getChildren().addAll(section.getTools()));
		addExport();
	}

	private void add(final Node tool) {
		box.getChildren().add(tool);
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
}
