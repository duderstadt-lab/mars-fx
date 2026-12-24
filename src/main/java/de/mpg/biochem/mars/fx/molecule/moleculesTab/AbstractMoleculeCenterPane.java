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

package de.mpg.biochem.mars.fx.molecule.moleculesTab;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.scijava.Context;

import org.kordamp.ikonli.material.Material;

import de.mpg.biochem.mars.fx.bdv.fx.image.MarsImagePane;
import de.mpg.biochem.mars.fx.event.InitializeMoleculeArchiveEvent;
import de.mpg.biochem.mars.fx.event.MoleculeArchiveEvent;
import de.mpg.biochem.mars.fx.event.MoleculeArchiveUnlockEvent;
import de.mpg.biochem.mars.fx.event.MoleculeEvent;
import de.mpg.biochem.mars.fx.event.MoleculeSelectionChangedEvent;
import de.mpg.biochem.mars.fx.molecule.moleculesTab.dashboard.MoleculeDashboard;
import de.mpg.biochem.mars.fx.molecule.moleculesTab.kymograph.KymographPane;
import de.mpg.biochem.mars.fx.plot.PlotPane;
import de.mpg.biochem.mars.fx.plot.event.PlotEvent;
import de.mpg.biochem.mars.fx.util.ActionUtils;
import de.mpg.biochem.mars.fx.plot.event.UpdatePlotAreaEvent;
import de.mpg.biochem.mars.fx.table.MarsTableView;
import de.mpg.biochem.mars.molecule.AbstractJsonConvertibleRecord;
import de.mpg.biochem.mars.molecule.Molecule;
import de.mpg.biochem.mars.table.MarsTable;
import javafx.event.Event;
import javafx.event.EventHandler;
import javafx.scene.Node;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TabPane.TabClosingPolicy;
import javafx.scene.layout.BorderPane;

public abstract class AbstractMoleculeCenterPane<M extends Molecule, P extends PlotPane>
	extends AbstractJsonConvertibleRecord implements MoleculeSubPane
{

	protected TabPane tabPane;
	protected Tab dataTableTab;
	protected Tab plotTab;
	protected Tab moleculeDashboardTab;
	protected Tab kymographTab;
	protected Tab imageTab;

	protected BorderPane dataTableContainer;
	protected P plotPane;
	protected MoleculeDashboard<M> moleculeDashboardPane;
	protected KymographPane kymographPane;
	// Shows the Bdv sources of the molecule's record, centered on the molecule.
	protected MarsImagePane imagePane;

	private static final String SEVERAL_SELECTED =
		"Several molecules are selected.\nSelect one to see it.";

	private boolean severalSelected = false;

	protected Set<List<String>> segmentTableNames;
	protected Set<String> refreshedTabs;
	protected Map<String, List<String>> tabNameToSegmentName;

	protected M molecule;

	public AbstractMoleculeCenterPane(final Context context) {
		super();
		context.inject(this);

		tabPane = new TabPane();
		tabPane.setFocusTraversable(false);

		dataTableTab = new Tab();
		dataTableTab.setText("Table");
		dataTableContainer = new BorderPane();
		dataTableTab.setContent(dataTableContainer);

		plotTab = new Tab();
		plotTab.setText("Plot");
		plotPane = createPlotPane(context);
		plotTab.setContent(plotPane.getNode());

		moleculeDashboardTab = new Tab();
		moleculeDashboardTab.setText("");
		moleculeDashboardTab.setGraphic(ActionUtils.icon(Material.DASHBOARD, "1.0em"));
		moleculeDashboardPane = new MoleculeDashboard<M>(context);
		moleculeDashboardTab.setContent(moleculeDashboardPane.getNode());

		// Only added for archives that support figures, see
		// updateKymographTab().
		kymographTab = new Tab();
		kymographTab.setText("Kymograph");
		kymographPane = new KymographPane(context);
		kymographTab.setContent(kymographPane.getNode());

		imageTab = new Tab();
		imageTab.setText("Image");
		imageTab.selectedProperty().addListener((ob, o, selected) -> {
			if (!selected && imagePane != null && imagePane.isIn(imageTab)) imagePane
				.setRendering(false);
		});

		tabPane.getTabs().add(dataTableTab);
		tabPane.getTabs().add(plotTab);
		tabPane.getTabs().add(imageTab);
		tabPane.getTabs().add(moleculeDashboardTab);
		tabPane.getSelectionModel().select(dataTableTab);

		tabPane.setTabClosingPolicy(TabClosingPolicy.UNAVAILABLE);

		segmentTableNames = new HashSet<List<String>>();
		refreshedTabs = new HashSet<String>();
		tabNameToSegmentName = new HashMap<String, List<String>>();

		getNode().addEventHandler(MoleculeEvent.MOLECULE_EVENT, this);
		getNode().addEventHandler(PlotEvent.PLOT_EVENT,
			new EventHandler<PlotEvent>()
			{

				@Override
				public void handle(PlotEvent e) {
					if (e.getEventType().getName().equals("UPDATE_PLOT_AREA")) {
						plotPane.fireEvent(new UpdatePlotAreaEvent());
						e.consume();
					}
				}
			});
		getNode().addEventHandler(MoleculeArchiveEvent.MOLECULE_ARCHIVE_EVENT,
			new EventHandler<MoleculeArchiveEvent>()
			{
				@Override
				public void handle(MoleculeArchiveEvent e) {
					if (e.getEventType().getName().equals(
						"INITIALIZE_MOLECULE_ARCHIVE"))
			    {
						plotPane.fireEvent(new InitializeMoleculeArchiveEvent(e
							.getArchive()));
						moleculeDashboardPane.fireEvent(new InitializeMoleculeArchiveEvent(e
							.getArchive()));
						boolean figuresSupported = kymographPane.setArchive(e.getArchive());
						// On close, leave the tabs alone: changing the selection here
						// would refresh tabs while the archive is being torn down.
						if (e.getArchive() == null) molecule = null;
						else updateKymographTab(figuresSupported);
						e.consume();
					}
					else if (e.getEventType().getName().equals(
						"MOLECULE_ARCHIVE_UNLOCK"))
			{
				plotPane.fireEvent(new MoleculeArchiveUnlockEvent(e.getArchive()));
				if (imagePane != null) imagePane.archiveUnlocked();
				e.consume();
			}
					else if (e.getEventType().getName().equals(
						"MOLECULE_ARCHIVE_LOCK"))
			{
				kymographPane.onArchiveLocked();
				e.consume();
			}
				}
			});

		tabPane.getSelectionModel().selectedItemProperty().addListener((ov, oldTab,
			newTab) -> {
			if (newTab == imageTab) showImage();
			else refreshSelectedTab();
		});
	}

	public void showImageTab() {
		tabPane.getSelectionModel().select(imageTab);
	}

	/** Sets the image to show in the Image tab, shared with the other tab. */
	public void setImagePane(final MarsImagePane imagePane) {
		this.imagePane = imagePane;
	}

	public MarsImagePane getImagePane() {
		return imagePane;
	}

	/** True if the image of a record is shown for this tab. */
	public boolean isImageShown() {
		return isImageVisible() && imagePane.isIn(imageTab) && imagePane
			.getMetadataUID() != null;
	}

	/** True if the image can be seen, here or in its own window. */
	private boolean isImageVisible() {
		return imagePane != null && (isImageTabOpen() || imagePane.isDetached());
	}

	private boolean isImageTabOpen() {
		// Unlike Tab.isSelected(), already set when the listeners are called.
		return tabPane.getSelectionModel().getSelectedItem() == imageTab;
	}

	/** Moves the image here and shows what is selected, if it can be seen. */
	public void showImage() {
		if (!isImageVisible()) return;
		imagePane.showIn(imageTab);
		if (severalSelected) imagePane.showNone(SEVERAL_SELECTED);
		else imagePane.showMolecule(molecule);
	}

	/**
	 * Set before telling this that no molecule is selected if the reason is that
	 * there are several. Then the image shows no record either.
	 */
	public void setSeveralSelected(final boolean severalSelected) {
		if (this.severalSelected && !severalSelected && molecule == null &&
			imagePane != null && isImageVisible() && imagePane.isIn(imageTab))
			imagePane.showNone(null);
		this.severalSelected = severalSelected;
	}

	public void refreshSelectedTab() {
		Tab selectedTab = tabPane.getSelectionModel().selectedItemProperty().get();
		String tabName = selectedTab.getText();
		
		if (molecule == null) {
			dataTableContainer.setCenter(new MarsTableView(new MarsTable()));
			plotPane.fireEvent(new MoleculeSelectionChangedEvent(null));
			moleculeDashboardPane.fireEvent(new MoleculeSelectionChangedEvent(null));
			if (selectedTab.equals(kymographTab)) kymographPane.refresh();
			updateImage();
			return;
		}

		updateImage();
		if (selectedTab.equals(imageTab)) return;

		// Tab has already been refreshed
		if (refreshedTabs.contains(tabName)) return;

		if (selectedTab.equals(dataTableTab)) {
			dataTableContainer.setCenter(new MarsTableView(molecule.getTable()));
		}
		else if (selectedTab.equals(plotTab)) {
			plotPane.fireEvent(new MoleculeSelectionChangedEvent(molecule));
		}
		else if (selectedTab.equals(moleculeDashboardTab)) {
			moleculeDashboardPane.fireEvent(new MoleculeSelectionChangedEvent(
				molecule));
		}
		else if (selectedTab.equals(kymographTab)) {
			kymographPane.refresh();
		}
		else {
			((BorderPane) selectedTab.getContent()).setCenter(new MarsTableView(
				molecule.getSegmentsTable(tabNameToSegmentName.get(tabName))));
		}
		refreshedTabs.add(tabName);
	}

	/**
	 * Shows the molecule if the image is here. Otherwise it is only marked as
	 * selected, in the image shown in the other tab.
	 */
	private void updateImage() {
		if (imagePane == null) return;
		// Only loads what changed, for example if the Bdv sources were edited.
		if (isImageVisible() && imagePane.isIn(imageTab)) {
			if (severalSelected) imagePane.showNone(SEVERAL_SELECTED);
			else imagePane.showMolecule(molecule);
		}
		else imagePane.setSelectedMolecule(molecule);
	}

	/**
	 * Show the kymograph tab right after the plot tab for archives that support
	 * figures, or remove it for archives that don't.
	 */
	protected void updateKymographTab(boolean supported) {
		if (supported) {
			kymographTab.setText(kymographPane.getTabName());
			if (!tabPane.getTabs().contains(kymographTab)) tabPane.getTabs().add(
				tabPane.getTabs().indexOf(plotTab) + 1, kymographTab);
		}
		else {
			if (tabPane.getSelectionModel().getSelectedItem() == kymographTab)
				tabPane.getSelectionModel().select(dataTableTab);
			tabPane.getTabs().remove(kymographTab);
		}
	}

	/**
	 * Show the kymograph tab and the dialog for generating figures for many
	 * molecules.
	 */
	public void showGenerateFiguresDialog() {
		if (tabPane.getTabs().contains(kymographTab)) tabPane.getSelectionModel()
			.select(kymographTab);
		kymographPane.showBatchDialog();
	}

	protected Tab buildSegmentTab(List<String> segmentTableName) {
		String tabName;
		if (segmentTableName.get(2).equals("")) tabName = segmentTableName.get(1) +
			" vs " + segmentTableName.get(0);
		else tabName = segmentTableName.get(1) + " vs " + segmentTableName.get(0) +
			" - " + segmentTableName.get(2);
		tabNameToSegmentName.put(tabName, segmentTableName);

		Tab segmentTableTab = new Tab(tabName);
		BorderPane segmentTableContainer = new BorderPane();
		segmentTableTab.setContent(segmentTableContainer);

		return segmentTableTab;
	}

	protected void updateSegmentTables() {
		// Build new segment table list
		Set<List<String>> newSegmentTableNames = new HashSet<List<String>>();
		if (molecule == null) {
			segmentTableNames = newSegmentTableNames;
			return;
		}
		
		for (List<String> segmentTableName : molecule.getSegmentsTableNames())
			newSegmentTableNames.add(segmentTableName);

		// Remove segment table tabs that are not needed
		segmentTableNames.stream().filter(segmentTableName -> !newSegmentTableNames
			.contains(segmentTableName)).forEach(segmentTableName -> tabPane.getTabs()
				.stream().filter(tab -> {
					String tabName;
					if (segmentTableName.get(2).equals("")) tabName = segmentTableName
						.get(1) + " vs " + segmentTableName.get(0);
					else tabName = segmentTableName.get(1) + " vs " + segmentTableName
						.get(0) + " - " + segmentTableName.get(2);
					return tab.getText().equals(tabName);
				}).findFirst().ifPresent(tabToRemove -> tabPane.getTabs().remove(
					tabToRemove)));

		// Add new segment table tabs that are needed
		newSegmentTableNames.stream().filter(name -> !segmentTableNames.contains(
			name)).forEach(name -> tabPane.getTabs().add(buildSegmentTab(name)));

		segmentTableNames = newSegmentTableNames;
	}

	@SuppressWarnings("unchecked")
	public void onMoleculeSelectionChangedEvent(Molecule molecule) {
		this.molecule = (M) molecule;
		kymographPane.setMolecule(molecule);
		moleculeDashboardPane.fireEvent(new MoleculeSelectionChangedEvent(
			molecule));

		// all tabs are now stale
		refreshedTabs.clear();

		updateSegmentTables();

		refreshSelectedTab();
	}

	@Override
	protected void createIOMaps() {

		setJsonField("plotPane", jGenerator -> {
			jGenerator.writeFieldName("plotPane");
			plotPane.toJSON(jGenerator);
		}, jParser -> plotPane.fromJSON(jParser));

		setJsonField("moleculeDashboard", jGenerator -> {
			jGenerator.writeFieldName("moleculeDashboard");
			moleculeDashboardPane.toJSON(jGenerator);
		}, jParser -> moleculeDashboardPane.fromJSON(jParser));

		// Before the Image tabs shared one image, whose settings the archive window
		// saves.
		setJsonField("imageViewer", null, jParser -> {
			if (imagePane != null) imagePane.fromJSON(jParser);
			else jParser.skipChildren();
		});

		setJsonField("kymographPane", jGenerator -> jGenerator.writeStringField(
			"kymographPane", kymographPane.getState()), jParser -> kymographPane
				.setState(jParser.getText()));

		/*
		 * 
		 * The fields below are needed for backwards compatibility.
		 * 
		 * Please remove for a future release.
		 * 
		 */

		setJsonField("PlotPane", null, jParser -> plotPane.fromJSON(jParser));

		setJsonField("MoleculeDashboard", null, jParser -> moleculeDashboardPane
			.fromJSON(jParser));
	}

	public abstract P createPlotPane(final Context context);

	@Override
	public Node getNode() {
		return tabPane;
	}

	@Override
	public void fireEvent(Event event) {
		getNode().fireEvent(event);
	}

	@Override
	public void handle(MoleculeEvent event) {
		event.invokeHandler(this);
		event.consume();
	}
}
