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

package de.mpg.biochem.mars.fx.molecule;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import org.controlsfx.control.textfield.CustomTextField;
import org.scijava.Context;

import org.kordamp.ikonli.fontawesome.FontAwesome;

import de.mpg.biochem.mars.fx.bdv.fx.image.MarsImagePane;
import de.mpg.biochem.mars.fx.util.ActionUtils;
import de.mpg.biochem.mars.fx.event.InitializeMoleculeArchiveEvent;
import de.mpg.biochem.mars.fx.event.MoleculeArchiveEvent;
import de.mpg.biochem.mars.fx.event.MoleculeArchiveLockEvent;
import de.mpg.biochem.mars.fx.event.MoleculeArchiveUnlockEvent;
import de.mpg.biochem.mars.fx.event.MoleculeEvent;
import de.mpg.biochem.mars.fx.event.MoleculeSelectionChangedEvent;
import de.mpg.biochem.mars.fx.event.RecordsDeletedEvent;
import de.mpg.biochem.mars.fx.event.RunMoleculeArchiveTaskEvent;
import de.mpg.biochem.mars.fx.molecule.moleculesTab.AbstractMoleculeCenterPane;
import de.mpg.biochem.mars.fx.molecule.moleculesTab.MoleculeSubPane;
import de.mpg.biochem.mars.fx.plot.event.NewMetadataPositionEvent;
import de.mpg.biochem.mars.fx.plot.event.NewMetadataRegionEvent;
import de.mpg.biochem.mars.fx.plot.event.NewMoleculePositionEvent;
import de.mpg.biochem.mars.fx.plot.event.NewMoleculeRegionEvent;
import de.mpg.biochem.mars.fx.plot.event.PlotEvent;
import de.mpg.biochem.mars.fx.plot.event.UpdateMetadataPositionEvent;
import de.mpg.biochem.mars.fx.plot.event.UpdateMoleculePositionEvent;
import de.mpg.biochem.mars.fx.plot.event.UpdateMoleculeRegionEvent;
import de.mpg.biochem.mars.fx.plot.event.UpdatePlotAreaEvent;
import de.mpg.biochem.mars.metadata.MarsMetadata;
import de.mpg.biochem.mars.molecule.JsonConvertibleRecord;
import de.mpg.biochem.mars.molecule.Molecule;
import de.mpg.biochem.mars.molecule.MoleculeArchive;
import de.mpg.biochem.mars.molecule.MoleculeArchiveIndex;
import de.mpg.biochem.mars.molecule.MoleculeArchiveProperties;
import de.mpg.biochem.mars.util.MarsPosition;
import de.mpg.biochem.mars.util.MarsRegion;
import impl.org.controlsfx.skin.CustomTextFieldSkin;
import javafx.application.Platform;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.collections.FXCollections;
import javafx.collections.ListChangeListener;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
import javafx.collections.transformation.SortedList;
import javafx.css.PseudoClass;
import javafx.event.Event;
import javafx.event.EventHandler;
import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.control.Menu;
import javafx.scene.control.SplitPane;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableRow;
import javafx.scene.control.TableView;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;

public abstract class AbstractMoleculesTab<M extends Molecule, C extends MoleculeSubPane, O extends MoleculeSubPane>
	extends AbstractMoleculeArchiveTab implements MoleculesTab<C, O>
{

	protected SplitPane rootPane;
	protected C moleculeCenterPane;
	protected O moleculePropertiesPane;

	protected M molecule;

	protected CustomTextField filterField;
	protected CustomTextFieldSkin filterFieldSkin;
	protected TableView<MoleculeIndexRow> moleculeIndexTable;
	protected ObservableList<MoleculeIndexRow> moleculeRowList = FXCollections
		.observableArrayList();

	protected FilteredList<MoleculeIndexRow> filteredData;
	/**
	 * Display order of the table: filteredData sorted by whichever column the
	 * user clicked, or archive order when no column is sorted. All positional
	 * lookups against the table must go through this list.
	 */
	protected SortedList<MoleculeIndexRow> sortedData;

	/**
	 * UIDs of molecules that appeared in the archive during the most recent
	 * lock/unlock cycle (e.g. added by a command). Their rows are highlighted
	 * until the next command runs.
	 */
	protected final Set<String> newlyAddedUIDs = new HashSet<>();
	private static final PseudoClass NEWLY_ADDED = PseudoClass.getPseudoClass(
		"newly-added");
	private static final DateTimeFormatter CREATED_FORMAT = DateTimeFormatter
		.ofPattern("yyyy-MM-dd HH:mm:ss").withZone(ZoneId.systemDefault());

	protected MoleculeRecordCache cache;


	// True while the list is rebuilt, which must not load records.
	private boolean updatingTable = false;

	private boolean severalSelected = false;

	// Selected once the records being deleted are gone.
	private String nextUID;

	private boolean locked = false;
	protected double propertiesDividerPostion = 0.87f;

	public AbstractMoleculesTab(final Context context) {
		super(context);

		Region moleculeIcon = new Region();
		moleculeIcon.getStyleClass().add("moleculeIcon");

		setIcon(moleculeIcon, "molecules");

		rootPane = new SplitPane();

		Node moleculeTableIndexContainer = buildMoleculeTableIndex();
		SplitPane.setResizableWithParent(moleculeTableIndexContainer,
			Boolean.FALSE);
		rootPane.getItems().add(moleculeTableIndexContainer);

		moleculeCenterPane = createMoleculeCenterPane(context);
		rootPane.getItems().add(moleculeCenterPane.getNode());

		moleculePropertiesPane = createMoleculePropertiesPane(context);
		SplitPane.setResizableWithParent(moleculePropertiesPane.getNode(),
			Boolean.FALSE);
		rootPane.getItems().add(moleculePropertiesPane.getNode());

		rootPane.setDividerPositions(0.15f, 0.87f);

		getNode().addEventHandler(MoleculeArchiveEvent.MOLECULE_ARCHIVE_EVENT,
			this);
		getNode().addEventFilter(PlotEvent.PLOT_EVENT,
			new EventHandler<PlotEvent>()
			{

				@Override
				public void handle(PlotEvent e) {
					// There is nothing to add them to.
					if (molecule == null && e.getEventType().getName().matches(
						"(NEW|UPDATE)_(MOLECULE|METADATA)_.*"))
					{
						e.consume();
						return;
					}
					switch (e.getEventType().getName()) {
						case "NEW_MOLECULE_REGION":
							newMoleculeRegion(e);
							break;
						case "UPDATE_MOLECULE_REGION":
							updateMoleculeRegion(e);
							break;
						case "NEW_METADATA_REGION":
							newMetadataRegion(e);
							break;
						case "UPDATE_METADATA_REGION":
							updateMetadataRegion(e);
							break;
						case "NEW_MOLECULE_POSITION":
							newMoleculePosition(e);
							break;
						case "UPDATE_MOLECULE_POSITION":
							updateMoleculePosition(e);
							break;
						case "NEW_METADATA_POSITION":
							newMetadataPosition(e);
							break;
						case "UPDATE_METADATA_POSITION":
							updateMetadataPosition(e);
						default:
							return;
					}
					moleculeCenterPane.fireEvent(new UpdatePlotAreaEvent());
					// Remove this consume if we want to catch events in archive frame and
					// redirect them to the metadata pane.
					e.consume();
				};
			});
		getNode().addEventFilter(MoleculeEvent.MOLECULE_EVENT,
			new EventHandler<MoleculeEvent>()
			{

				@SuppressWarnings("unchecked")
				@Override
				public void handle(MoleculeEvent e) {
					if (molecule == null || archive == null) return;
					//If there are no molecule records do nothing...
					if (archive.getNumberOfMolecules() == 0) return;
					
					if (e.getEventType().getName().equals("INDICATOR_CHANGED")) {
						moleculeCenterPane.fireEvent(new UpdatePlotAreaEvent());
						e.consume();
					}
					else if (e.getEventType().getName().equals(
						"REFRESH_MOLECULE_EVENT"))
					{
						// Reload molecule due to changes in the virtual store copy on the
						// disk.. Invalidate first, or the cache would just return the
						// stale retained instance and the refresh would silently do
						// nothing.
						if (molecule == null) return;
						cache.invalidate(molecule.getUID());
						molecule = (M) cache.get(molecule.getUID());

						moleculeCenterPane.fireEvent(new MoleculeSelectionChangedEvent(
							molecule));
						moleculePropertiesPane.fireEvent(new MoleculeSelectionChangedEvent(
							molecule));
						Platform.runLater(() -> moleculeIndexTable.requestFocus());
						e.consume();
					}
							else if (e.getEventType().getName().equals(
								"REFRESH_MOLECULE_PROPERTIES_EVENT"))
					{
						moleculePropertiesPane.fireEvent(new MoleculeSelectionChangedEvent(
							molecule));
						Platform.runLater(() -> {
							moleculeIndexTable.requestFocus();
						});
						e.consume();
					}
							else if (e.getEventType().getName().equals("TAGS_CHANGED")) {
								moleculeIndexTable.refresh();
								e.consume();
					}
				}
			});

		getTab().setContent(rootPane);
	}

	private void newMoleculeRegion(final PlotEvent e) {
		int num = 1;
		String name = "Region 1";
		while (molecule.hasRegion(name)) {
			num++;
			name = "Region " + num;
		}
		MarsRegion roi = ((NewMoleculeRegionEvent) e).getRegion();
		roi.setName(name);
		molecule.putRegion(roi);
		moleculePropertiesPane.fireEvent(new MoleculeSelectionChangedEvent(
			molecule));
	}

	private void newMetadataRegion(final PlotEvent e) {
		MarsMetadata metaData = archive.getMetadata(molecule.getMetadataUID());
		if (metaData == null) return;
		int num = 1;
		String name = "Region 1";
		while (metaData.hasRegion(name)) {
			num++;
			name = "Region " + num;
		}
		MarsRegion roi = ((NewMetadataRegionEvent) e).getRegion();
		roi.setName(name);
		metaData.putRegion(roi);
		archive.putMetadata(metaData);
	}

	private void newMoleculePosition(final PlotEvent e) {
		int num = 1;
		String name = "Position 1";
		while (molecule.hasPosition(name)) {
			num++;
			name = "Position " + num;
		}
		MarsPosition poi = ((NewMoleculePositionEvent) e).getPosition();
		poi.setName(name);
		molecule.putPosition(poi);
		moleculePropertiesPane.fireEvent(new MoleculeSelectionChangedEvent(
			molecule));
	}

	private void newMetadataPosition(final PlotEvent e) {
		MarsMetadata metaData = archive.getMetadata(molecule.getMetadataUID());
		if (metaData == null) return;
		int num = 1;
		String name = "Position 1";
		while (metaData.hasPosition(name)) {
			num++;
			name = "Position " + num;
		}
		MarsPosition poi = ((NewMetadataPositionEvent) e).getPosition();
		poi.setName(name);
		metaData.putPosition(poi);
		archive.putMetadata(metaData);
	}

	private void updateMoleculeRegion(final PlotEvent e) {
		MarsRegion newRoi = ((UpdateMoleculeRegionEvent) e).getRegion();
		MarsRegion oldRoi = molecule.getRegion(newRoi.getName());
		oldRoi.setStart(newRoi.getStart());
		oldRoi.setEnd(newRoi.getEnd());
		molecule.putRegion(oldRoi);
		moleculePropertiesPane.fireEvent(new MoleculeSelectionChangedEvent(
			molecule));
	}

	private void updateMetadataRegion(final PlotEvent e) {
		MarsMetadata metaData = archive.getMetadata(molecule.getMetadataUID());
		if (metaData == null) return;
		MarsRegion newRoi = ((NewMetadataRegionEvent) e).getRegion();
		MarsRegion oldRoi = metaData.getRegion(newRoi.getName());
		oldRoi.setStart(newRoi.getStart());
		oldRoi.setEnd(newRoi.getEnd());
		archive.putMetadata(metaData);
	}

	private void updateMoleculePosition(final PlotEvent e) {
		MarsPosition newPoi = ((UpdateMoleculePositionEvent) e).getPosition();
		MarsPosition oldPoi = molecule.getPosition(newPoi.getName());
		oldPoi.setPosition(newPoi.getPosition());
		molecule.putPosition(oldPoi);
		moleculePropertiesPane.fireEvent(new MoleculeSelectionChangedEvent(
			molecule));
	}

	private void updateMetadataPosition(final PlotEvent e) {
		MarsMetadata metaData = archive.getMetadata(molecule.getMetadataUID());
		if (metaData == null) return;
		MarsPosition newPoi = ((UpdateMetadataPositionEvent) e).getPosition();
		MarsPosition oldPoi = metaData.getPosition(newPoi.getName());
		oldPoi.setPosition(newPoi.getPosition());
		archive.putMetadata(metaData);
	}

	@SuppressWarnings("unchecked")
	protected Node buildMoleculeTableIndex() {
		BorderPane borderPane = new BorderPane();

		moleculeIndexTable = new TableView<MoleculeIndexRow>();

		TableColumn<MoleculeIndexRow, Integer> rowIndexCol = new TableColumn<>(
			"Index");
		rowIndexCol.setCellValueFactory(molIndexRow -> new ReadOnlyObjectWrapper<>(
			molIndexRow.getValue().getIndex()));
		rowIndexCol.setPrefWidth(50);
		rowIndexCol.setSortable(false);
		moleculeIndexTable.getColumns().add(rowIndexCol);

		TableColumn<MoleculeIndexRow, String> UIDColumn = new TableColumn<>("UID");
		UIDColumn.setCellValueFactory(molIndexRow -> new ReadOnlyObjectWrapper<>(
			molIndexRow.getValue().getUID()));
		moleculeIndexTable.getColumns().add(UIDColumn);

		TableColumn<MoleculeIndexRow, String> TagsColumn = new TableColumn<>(
			"Tags");
		TagsColumn.setCellValueFactory(molIndexRow -> new ReadOnlyObjectWrapper<>(
			molIndexRow.getValue().getTags()));
		moleculeIndexTable.getColumns().add(TagsColumn);

		TableColumn<MoleculeIndexRow, String> metaUIDColumn = new TableColumn<>(
			"metaUID");
		metaUIDColumn.setCellValueFactory(
			molIndexRow -> new ReadOnlyObjectWrapper<>(molIndexRow.getValue()
				.getImageMetaDataUID()));
		moleculeIndexTable.getColumns().add(metaUIDColumn);

		// The cell value is the Instant so sorting is chronological; records that
		// predate the created field have null and sort first.
		TableColumn<MoleculeIndexRow, Instant> createdColumn = new TableColumn<>(
			"Created");
		createdColumn.setCellValueFactory(
			molIndexRow -> new ReadOnlyObjectWrapper<>(molIndexRow.getValue()
				.getCreated()));
		createdColumn.setCellFactory(column -> new TableCell<MoleculeIndexRow, Instant>() {
			@Override
			protected void updateItem(Instant item, boolean empty) {
				super.updateItem(item, empty);
				setText((empty || item == null) ? null : CREATED_FORMAT.format(item));
			}
		});
		createdColumn.setPrefWidth(140);
		moleculeIndexTable.getColumns().add(createdColumn);

		moleculeIndexTable.setRowFactory(table -> {
			TableRow<MoleculeIndexRow> row = new TableRow<MoleculeIndexRow>() {
				@Override
				protected void updateItem(MoleculeIndexRow item, boolean empty) {
					super.updateItem(item, empty);
					pseudoClassStateChanged(NEWLY_ADDED, !empty && item != null &&
						newlyAddedUIDs.contains(item.getUID()));
				}
			};
			return row;
		});

		RecordTables.setUp(moleculeIndexTable, this::deleteSelected);
		// Both are needed: the first does not change if one of two molecules
		// selected is deselected, the second is told late.
		moleculeIndexTable.getSelectionModel().selectedItemProperty().addListener((
			observable, oldRow, newRow) -> selectionChanged());
		moleculeIndexTable.getSelectionModel().getSelectedItems().addListener(
			(ListChangeListener<MoleculeIndexRow>) change -> selectionChanged());

		filteredData = new FilteredList<>(moleculeRowList, p -> true);
		filterField = new CustomTextField();
		filterFieldSkin = new CustomTextFieldSkin(filterField) {

			@Override
			public ObjectProperty<Node> leftProperty() {
				return filterField.leftProperty();
			}

			@Override
			public ObjectProperty<Node> rightProperty() {
				return filterField.rightProperty();
			}
		};
		filterField.setSkin(filterFieldSkin);
		filterField.setLeft(ActionUtils.icon(FontAwesome.SEARCH));
		filterField.getStyleClass().add("find");
		filterField.textProperty().addListener((observable, oldValue, newValue) -> {
			// If we don't clear the selection while we are searching the table will
			// steal the focus after every letter we type.
			moleculeIndexTable.getSelectionModel().clearSelection();
			filteredData.setPredicate(row -> matches(row, newValue));

			// Super hacky way of ensuring the textfield can resize when not selected
			// with no text.
			if (filterField.getText().isEmpty()) {
				// filterField.setRight(null);
				Node nodeToRemove = null;
				for (Node node : filterFieldSkin.getChildren()) {
					if (node instanceof StackPane) if (((StackPane) node).getStyleClass()
						.get(0).equals("right-pane")) nodeToRemove = node;
				}
				if (nodeToRemove != null) filterFieldSkin.getChildren().remove(
					nodeToRemove);
			}
			else {
				filterField.setRight(new Label(filteredData.size() + " "));
			}
		});

		sortedData = new SortedList<>(filteredData);
		sortedData.comparatorProperty().bind(moleculeIndexTable
			.comparatorProperty());
		moleculeIndexTable.setItems(sortedData);

		//filterField.setStyle("-fx-background-radius: 2em; ");
		filterField.getStyleClass().add("rounded-corners-textfield");

		Insets insets = new Insets(5);

		borderPane.setTop(filterField);
		BorderPane.setMargin(filterField, insets);

		borderPane.setCenter(moleculeIndexTable);

		return borderPane;
	}

	private boolean matches(final MoleculeIndexRow row, final String filter) {
		// If filter text is empty, display everything.
		if (filter == null || filter.isEmpty()) return true;

		for (String str : filter.split(",")) {
			if (str.trim().startsWith("!")) {
				if (row.contains(str.trim().substring(1))) return false;
			}
			else if (!row.contains(str.trim())) return false;
		}
		return true;
	}

	/**
	 * Shows the molecule selected, or none if there are several. The last one
	 * shown is kept if nothing is selected, for example while searching.
	 */
	private void selectionChanged() {
		if (updatingTable || archive == null) return;
		final List<MoleculeIndexRow> selected = moleculeIndexTable
			.getSelectionModel().getSelectedItems();
		if (selected.size() == 1 && selected.get(0) != null) showMolecule(selected
			.get(0).getUID());
		else if (selected.size() > 1) showSeveralSelected();
		else {
			saveOutgoing();
			if (severalSelected) setSeveralSelected(false);
		}
	}

	// Save the outgoing record (asynchronously, via the cache) only if it
	// actually changed.
	private void saveOutgoing() {
		if (molecule != null && molecule.isModified()) cache.saveAsync(molecule);
	}

	@SuppressWarnings("unchecked")
	private void showMolecule(final String UID) {
		if (molecule != null && molecule.getUID().equals(UID)) return;
		saveOutgoing();
		molecule = (M) cache.get(UID);
		setSeveralSelected(false);

		// Here is an opportunity to update global indexes based
		if (molecule != null) archive.properties().addMoleculeProperties(molecule);

		fireSelectionChanged();
		Platform.runLater(() -> moleculeIndexTable.requestFocus());

		cache.updateWindow(visibleMoleculeUIDs(), moleculeIndexTable
			.getSelectionModel().getSelectedIndex());
	}

	private void showSeveralSelected() {
		if (severalSelected) return;
		saveOutgoing();
		molecule = null;
		setSeveralSelected(true);
		fireSelectionChanged();
	}

	private void setSeveralSelected(final boolean severalSelected) {
		this.severalSelected = severalSelected;
		if (moleculeCenterPane instanceof AbstractMoleculeCenterPane)
			((AbstractMoleculeCenterPane<?, ?>) moleculeCenterPane)
				.setSeveralSelected(severalSelected);
	}

	/** Update center pane and properties pane. */
	private void fireSelectionChanged() {
		moleculeCenterPane.fireEvent(new MoleculeSelectionChangedEvent(molecule));
		moleculePropertiesPane.fireEvent(new MoleculeSelectionChangedEvent(
			molecule));
	}

	/** Deletes the molecules selected in the list if the user confirms it. */
	private void deleteSelected() {
		if (archive == null || locked) return;
		final Set<String> uids = new LinkedHashSet<>();
		for (MoleculeIndexRow row : RecordTables.getSelected(moleculeIndexTable))
			uids.add(row.getUID());
		if (uids.isEmpty()) return;

		final String question = uids.size() == 1 ? "Delete the molecule " + uids
			.iterator().next() + "?" : "Delete the " + uids.size() +
				" selected molecules?";
		if (confirmDelete(question + " This cannot be undone.", "Delete") < 0)
			return;
		// A script may have started meanwhile.
		if (archive == null || locked) return;

		nextUID = RecordTables.findNext(moleculeIndexTable, uids,
			MoleculeIndexRow::getUID);
		fireEvent(new RecordsDeletedEvent());
		fireEvent(new RunMoleculeArchiveTaskEvent(archive, () -> uids
			.parallelStream().forEach(UID -> archive.remove(UID)), uids.size() == 1
				? "Deleting Molecule..." : "Deleting Molecules..."));
	}

	public void showProperties() {
		if (!rootPane.getItems().contains(moleculePropertiesPane.getNode())) {
			rootPane.getItems().add(moleculePropertiesPane.getNode());
			rootPane.setDividerPosition(1, propertiesDividerPostion);
		}
	}

	public void hideProperties() {
		if (rootPane.getItems().contains(moleculePropertiesPane.getNode())) {
			propertiesDividerPostion = rootPane.getDividerPositions()[1];
			rootPane.getItems().remove(moleculePropertiesPane.getNode());
		}
	}

	public void saveCurrentRecord() {
		if (molecule != null && molecule.isModified()) archive.put(molecule);
	}

	@Override
	public Molecule getSelectedMolecule() {
		return molecule;
	}
	
	@Override
	public void setSelectedMolecule(String UID) {
		for (int index = 0; index < sortedData.size(); index++) {
			if (sortedData.get(index).getUID().equals(UID)) {
				moleculeIndexTable.getSelectionModel().clearAndSelect(index);
				moleculeIndexTable.scrollTo(index);
				return;
			}
		}
	}
	
	@Override
	public boolean openImage(String UID) {
		if (!(moleculeCenterPane instanceof AbstractMoleculeCenterPane))
			return false;
		if (sortedData.stream().noneMatch(row -> row.getUID().equals(UID))) {
			if (moleculeRowList.stream().noneMatch(row -> row.getUID().equals(UID)))
				return false;
			filterField.clear();
		}
		setSelectedMolecule(UID);
		// The tab the user has open is kept if the image is in its own window.
		if (getImagePane() != null && !getImagePane().isDetached())
			((AbstractMoleculeCenterPane<?, ?>) moleculeCenterPane).showImageTab();
		return molecule != null && molecule.getUID().equals(UID);
	}

	@Override
	public void setSelectedMolecule(Molecule molecule) {
		setSelectedMolecule(molecule.getUID());
	}

	@Override
	public Node getNode() {
		return rootPane;
	}

	@Override
	public void fireEvent(Event event) {
		getNode().fireEvent(event);
	}

	@Override
	public void onInitializeMoleculeArchiveEvent(
		MoleculeArchive<Molecule, MarsMetadata, MoleculeArchiveProperties<Molecule, MarsMetadata>, MoleculeArchiveIndex<Molecule, MarsMetadata>> archive)
	{
		super.onInitializeMoleculeArchiveEvent(archive);

		moleculeCenterPane.fireEvent(new InitializeMoleculeArchiveEvent(archive));
		moleculePropertiesPane.fireEvent(new InitializeMoleculeArchiveEvent(archive));

		// Flushes any dirty records before the cache is torn down or replaced,
		// so switching or closing an archive never silently drops an edit.
		if (cache != null) cache.shutdown();

		if (archive == null) {
			cache = null;
			molecule = null;
			moleculeCenterPane.fireEvent(new MoleculeSelectionChangedEvent(null));
			moleculePropertiesPane.fireEvent(new MoleculeSelectionChangedEvent(null));
			return;
		}

		cache = new MoleculeRecordCache(archive);
		cache.setLookAhead(prefService.getInt(SettingsTab.class,
			"recordCacheLookAhead", 10));
		cache.setLookBehind(prefService.getInt(SettingsTab.class,
			"recordCacheLookBehind", 3));

		onMoleculeArchiveUnlockEvent();
	}

	@Override
	public void showGenerateFiguresDialog() {
		if (moleculeCenterPane instanceof AbstractMoleculeCenterPane)
			((AbstractMoleculeCenterPane<?, ?>) moleculeCenterPane)
				.showGenerateFiguresDialog();
	}

	@Override
	public void setCacheLookAhead(int lookAhead) {
		if (cache != null) cache.setLookAhead(lookAhead);
	}

	@Override
	public void setCacheLookBehind(int lookBehind) {
		if (cache != null) cache.setLookBehind(lookBehind);
	}

	private List<String> visibleMoleculeUIDs() {
		List<String> uids = new ArrayList<>(sortedData.size());
		for (MoleculeIndexRow row : sortedData)
			uids.add(row.getUID());
		return uids;
	}

	@Override
	public ArrayList<Menu> getMenus() {
		return null;
	}

	@Override
	public void setImagePane(final MarsImagePane imagePane) {
		if (moleculeCenterPane instanceof AbstractMoleculeCenterPane)
			((AbstractMoleculeCenterPane<?, ?>) moleculeCenterPane).setImagePane(imagePane);
	}

	@Override
	public void showImage() {
		if (moleculeCenterPane instanceof AbstractMoleculeCenterPane)
			((AbstractMoleculeCenterPane<?, ?>) moleculeCenterPane).showImage();
	}

	@Override
	public MarsImagePane getImagePane() {
		return moleculeCenterPane instanceof AbstractMoleculeCenterPane
			? (((AbstractMoleculeCenterPane<?, ?>) moleculeCenterPane).getImagePane()) : null;
	}

	@Override
	protected void createIOMaps() {

		setJsonField("searchField", jGenerator -> jGenerator.writeStringField(
			"searchField", filterField.getText()), jParser -> filterField.setText(
				jParser.getText()));

		setJsonField("moleculeSelectionUID", jGenerator -> jGenerator
			.writeStringField("moleculeSelectionUID", (molecule != null) ? molecule.getUID() : ""), jParser -> {
				String moleculeSelectionUID = jParser.getText();
				for (int index = 0; index < sortedData.size(); index++) {
					if (sortedData.get(index).getUID().equals(moleculeSelectionUID)) {
						moleculeIndexTable.getSelectionModel().clearAndSelect(index);
						moleculeIndexTable.scrollTo(index);
					}
				}
			});

		setJsonField("centerPane", jGenerator -> {
			jGenerator.writeFieldName("centerPane");
			if (moleculeCenterPane instanceof JsonConvertibleRecord)
				((JsonConvertibleRecord) moleculeCenterPane).toJSON(jGenerator);
		}, jParser -> {
			if (moleculeCenterPane instanceof JsonConvertibleRecord)
				((JsonConvertibleRecord) moleculeCenterPane).fromJSON(jParser);
		});

		/*
		 * 
		 * The fields below are needed for backwards compatibility.
		 * 
		 * Please remove for a future release.
		 * 
		 */

		setJsonField("SearchField", null, jParser -> filterField.setText(jParser
			.getText()));

		setJsonField("MoleculeSelectionUID", null, jParser -> {
			String moleculeSelectionUID = jParser.getText();
			for (int index = 0; index < sortedData.size(); index++) {
				if (sortedData.get(index).getUID().equals(moleculeSelectionUID)) {
					moleculeIndexTable.getSelectionModel().clearAndSelect(index);
					moleculeIndexTable.scrollTo(index);
				}
			}
		});

		setJsonField("CenterPane", null, jParser -> {
			if (moleculeCenterPane instanceof JsonConvertibleRecord)
				((JsonConvertibleRecord) moleculeCenterPane).fromJSON(jParser);
		});
	}

	public abstract C createMoleculeCenterPane(final Context context);

	public abstract O createMoleculePropertiesPane(final Context context);

	protected class MoleculeIndexRow {

		private int index;
		private String UID;

		MoleculeIndexRow(int index, String UID) {
			this.index = index;
			this.UID = UID;
		}

		boolean contains(String str) {
			if (Integer.toString(getIndex()).contains(str)) {
				return true;
			}
			else if (getUID().contains(str)) {
				return true;
			}
			else if (getTags().contains(str)) {
				return true;
			}
			else if (getImageMetaDataUID().contains(str)) {
				return true;
			}
			else if (getCreated() != null && CREATED_FORMAT.format(getCreated())
				.contains(str))
			{
				return true;
			}
			else {
				return false;
			}
		}

		int getIndex() {
			return index;
		}

		String getUID() {
			return UID;
		}

		String getTags() {
			return archive.getTagList(UID);
		}

		String getImageMetaDataUID() {
			return archive.getMetadataUIDforMolecule(UID);
		}

		Instant getCreated() {
			return archive.getMoleculeCreated(UID);
		}
	}

	@Override
	public void onMoleculeArchiveLockEvent() {
		locked = true;
		// Any queued async save must land before a script/command/save runs
		// against the store, so block here until the cache is fully flushed.
		if (cache != null) cache.flushAndWait();
		saveCurrentRecord();
		moleculeCenterPane.fireEvent(new MoleculeArchiveLockEvent(archive));
	}

	@SuppressWarnings("unchecked")
	@Override
	public void onMoleculeArchiveUnlockEvent() {
		locked = false;
		updatingTable = true;
		try {
			updateTable();
		}
		finally {
			updatingTable = false;
		}
		Platform.runLater(() -> {
			moleculeIndexTable.requestFocus();
		});
	}

	@SuppressWarnings("unchecked")
	private void updateTable() {
		// Records on disk may have changed under a bulk operation that just ran
		// under the archive lock (which already flushed anything dirty here via
		// onMoleculeArchiveLockEvent), so discard retained instances rather than
		// risk showing a stale one.
		if (cache != null) cache.invalidateAll();

		//Check if the current molecule was deleted, if so set molecule = null
		if (molecule != null && !archive.contains(molecule.getUID())) {
			molecule = null; 
			moleculeCenterPane.fireEvent(new MoleculeSelectionChangedEvent(null));
			moleculePropertiesPane.fireEvent(new MoleculeSelectionChangedEvent(null));
		}
		String currentUID = "";
		if (molecule != null) currentUID = molecule.getUID();
		else if (nextUID != null) currentUID = nextUID;
		nextUID = null;

		// Several stay selected if they are still there.
		final Set<String> selectedUIDs = new HashSet<>();
		if (severalSelected) for (MoleculeIndexRow row : RecordTables.getSelected(
			moleculeIndexTable))
			if (archive.contains(row.getUID())) selectedUIDs.add(row.getUID());
		moleculeIndexTable.getSelectionModel().clearSelection();

		// Work out which molecules appeared since the archive was locked so their
		// rows can be highlighted. An empty previous list means the archive was
		// just opened, in which case nothing is "new".
		Set<String> previousUIDs = new HashSet<>();
		for (MoleculeIndexRow row : moleculeRowList)
			previousUIDs.add(row.getUID());
		newlyAddedUIDs.clear();

		moleculeRowList.clear();
		if (archive.getNumberOfMolecules() > 0) {
			List<String> UIDs = archive.getMoleculeUIDs();
			List<MoleculeIndexRow> rows = new ArrayList<>(UIDs.size());
			for (int index = 0; index < UIDs.size(); index++) {
				MoleculeIndexRow row = new MoleculeIndexRow(index, UIDs.get(index));
				rows.add(row);
				if (!previousUIDs.isEmpty() && !previousUIDs.contains(row.getUID()))
					newlyAddedUIDs.add(row.getUID());
			}
			moleculeRowList.setAll(rows);

			// Manually update filter in case a script changed the tags
			filteredData.setPredicate(row -> matches(row, filterField
				.getText()));

			if (selectedUIDs.size() > 1) {
				RecordTables.select(moleculeIndexTable, selectedUIDs,
					MoleculeIndexRow::getUID);
				if (moleculeIndexTable.getSelectionModel().getSelectedItems()
					.size() > 1)
				{
					moleculeCenterPane.fireEvent(new MoleculeArchiveUnlockEvent(archive));
					fireSelectionChanged();
					return;
				}
			}
			if (severalSelected) setSeveralSelected(false);

			// Keep the previous selection if it still exists; otherwise jump to
			// the first newly added record so it is easy to find.
			int newIndex = 0;
			boolean foundCurrent = false;
			for (int index = 0; index < sortedData.size(); index++) {
				if (sortedData.get(index).getUID().equals(currentUID)) {
					newIndex = index;
					foundCurrent = true;
				}
			}
			if (!foundCurrent && !newlyAddedUIDs.isEmpty()) {
				for (int index = 0; index < sortedData.size(); index++) {
					if (newlyAddedUIDs.contains(sortedData.get(index).getUID())) {
						newIndex = index;
						break;
					}
				}
			}

			// In the Image tab, keep showing the record of a molecule that was
			// deleted, for example replaced, instead of jumping to another one.
			final boolean keepImage = !foundCurrent &&
				moleculeCenterPane instanceof AbstractMoleculeCenterPane &&
				((AbstractMoleculeCenterPane<?, ?>) moleculeCenterPane)
					.isImageShown();
			if (sortedData.size() > 0 && keepImage) {
				molecule = null;
				moleculeIndexTable.getSelectionModel().clearSelection();
				moleculeCenterPane.fireEvent(new MoleculeArchiveUnlockEvent(archive));
				moleculeCenterPane.fireEvent(new MoleculeSelectionChangedEvent(null));
				moleculePropertiesPane.fireEvent(new MoleculeSelectionChangedEvent(
					null));
			}
			else if (sortedData.size() > 0) {
				moleculeIndexTable.getSelectionModel().clearAndSelect(newIndex);
				moleculeIndexTable.scrollTo(newIndex);
				molecule = (M) cache.get(moleculeIndexTable.getSelectionModel()
					.getSelectedItem().getUID());
				moleculeCenterPane.fireEvent(new MoleculeArchiveUnlockEvent(archive));
				moleculeCenterPane.fireEvent(new MoleculeSelectionChangedEvent(
					molecule));
				moleculePropertiesPane.fireEvent(new MoleculeSelectionChangedEvent(
					molecule));
				cache.updateWindow(visibleMoleculeUIDs(), newIndex);
			}
			else moleculeCenterPane.fireEvent(new MoleculeArchiveUnlockEvent(
				archive));
		}
		else {
			if (severalSelected) setSeveralSelected(false);
			moleculeCenterPane.fireEvent(new MoleculeArchiveUnlockEvent(archive));
		}

	}

	@Override
	public void onMoleculeArchiveSavingEvent() {
		// The archive is always locked when saving and that saves the current
		// record...
		// We don't need to do it twice.
		// saveCurrentRecord();
	}

	@Override
	public String getName() {
		return "moleculesTab";
	}
}
