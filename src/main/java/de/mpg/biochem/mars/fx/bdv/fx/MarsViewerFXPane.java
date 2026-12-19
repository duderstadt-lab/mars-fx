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

import org.kordamp.ikonli.material.Material;

import de.mpg.biochem.mars.fx.util.ActionUtils;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.scene.control.SplitPane;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.BorderPane;

/**
 * A {@link MarsViewerFX} with its {@link MarsViewerSidePanel} on the right.
 * The side panel can be hidden with the button in the viewer's bottom bar.
 */
public class MarsViewerFXPane extends BorderPane {

	private final MarsViewerFX viewer;
	private final MarsViewerSidePanel sidePanel;
	private final SplitPane splitPane;
	private final BooleanProperty sidePanelVisible = new SimpleBooleanProperty(
		true);
	private double dividerPosition = 0.75;

	public MarsViewerFXPane() {
		viewer = new MarsViewerFX();
		sidePanel = new MarsViewerSidePanel(viewer);

		splitPane = new SplitPane(viewer, sidePanel);
		splitPane.setDividerPositions(dividerPosition);
		SplitPane.setResizableWithParent(sidePanel, Boolean.FALSE);
		setCenter(splitPane);

		final ToggleButton toggle = new ToggleButton();
		toggle.setGraphic(ActionUtils.icon(Material.TUNE, "1.1em"));
		toggle.setTooltip(new Tooltip("Show or hide the settings panel"));
		toggle.setFocusTraversable(false);
		toggle.selectedProperty().bindBidirectional(sidePanelVisible);
		viewer.addToolBarNode(toggle);

		sidePanelVisible.addListener((ob, o, visible) -> {
			if (visible) {
				if (!splitPane.getItems().contains(sidePanel)) {
					splitPane.getItems().add(sidePanel);
					splitPane.setDividerPositions(dividerPosition);
				}
			}
			else if (splitPane.getItems().contains(sidePanel)) {
				dividerPosition = splitPane.getDividerPositions()[0];
				splitPane.getItems().remove(sidePanel);
			}
		});
	}

	public MarsViewerFX getViewer() {
		return viewer;
	}

	public MarsViewerSidePanel getSidePanel() {
		return sidePanel;
	}

	public BooleanProperty sidePanelVisibleProperty() {
		return sidePanelVisible;
	}

	public boolean isSidePanelVisible() {
		return sidePanelVisible.get();
	}

	public void setSidePanelVisible(final boolean visible) {
		sidePanelVisible.set(visible);
	}
}
