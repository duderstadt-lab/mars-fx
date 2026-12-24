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

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import org.controlsfx.control.textfield.CustomTextField;
import org.scijava.Context;

import org.kordamp.ikonli.fontawesome.FontAwesome;

import de.mpg.biochem.mars.fx.bdv.fx.image.MarsImagePane;
import de.mpg.biochem.mars.fx.molecule.metadataTab.AbstractMetadataCenterPane;
import de.mpg.biochem.mars.fx.util.ActionUtils;
import de.mpg.biochem.mars.fx.event.InitializeMoleculeArchiveEvent;
import de.mpg.biochem.mars.fx.event.MetadataEvent;
import de.mpg.biochem.mars.fx.event.MetadataSelectionChangedEvent;
import de.mpg.biochem.mars.fx.event.MoleculeArchiveEvent;
import de.mpg.biochem.mars.fx.event.RecordsDeletedEvent;
import de.mpg.biochem.mars.fx.event.RunMoleculeArchiveTaskEvent;
import de.mpg.biochem.mars.fx.molecule.metadataTab.MetadataSubPane;
import de.mpg.biochem.mars.metadata.MarsMetadata;
import de.mpg.biochem.mars.molecule.JsonConvertibleRecord;
import de.mpg.biochem.mars.molecule.Molecule;
import de.mpg.biochem.mars.molecule.MoleculeArchive;
import de.mpg.biochem.mars.molecule.MoleculeArchiveIndex;
import de.mpg.biochem.mars.molecule.MoleculeArchiveProperties;
import javafx.application.Platform;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.collections.FXCollections;
import javafx.collections.ListChangeListener;
import javafx.collections.ObservableList;
import javafx.collections.transformation.FilteredList;
import javafx.event.EventHandler;
import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.control.Menu;
import javafx.scene.control.SplitPane;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.Region;

public abstract class AbstractMarsMetadataTab<I extends MarsMetadata, C extends MetadataSubPane, O extends MetadataSubPane>
	extends AbstractMoleculeArchiveTab implements MarsMetadataTab<C, O>
{

	protected SplitPane rootPane;
	protected C metadataCenterPane;
	protected O metadataPropertiesPane;

	protected I marsMetadata;

	protected CustomTextField filterField;
	protected Label nOfHitCountLabel;
	protected TableView<MetaIndexRow> metaIndexTable;
	protected ObservableList<MetaIndexRow> metaRowList = FXCollections
		.observableArrayList();

	protected FilteredList<MetaIndexRow> filteredData;
	

	// True while the list is rebuilt, which must not load records.
	private boolean updatingTable = false;

	private boolean severalSelected = false;

	// Selected once the records being deleted are gone.
	private String nextUID;

	private boolean locked = false;

	protected double propertiesDividerPostion = 0.87f;

	public AbstractMarsMetadataTab(final Context context) {
		super(context);

		Region microscopeIcon = new Region();
		microscopeIcon.getStyleClass().add("microscopeIcon");

		setIcon(microscopeIcon, "metadata");

		rootPane = new SplitPane();

		Node metadataTableIndexContainer = buildMetadataTableIndex();
		SplitPane.setResizableWithParent(metadataTableIndexContainer,
			Boolean.FALSE);
		rootPane.getItems().add(metadataTableIndexContainer);

		metadataCenterPane = createMetadataCenterPane(context);
		rootPane.getItems().add(metadataCenterPane.getNode());

		metadataPropertiesPane = createMetadataPropertiesPane(context);
		SplitPane.setResizableWithParent(metadataPropertiesPane.getNode(),
			Boolean.FALSE);
		rootPane.getItems().add(metadataPropertiesPane.getNode());

		rootPane.setDividerPositions(0.15f, 0.87f);

		getNode().addEventHandler(MoleculeArchiveEvent.MOLECULE_ARCHIVE_EVENT,
			this);
		getNode().addEventFilter(MetadataEvent.METADATA_EVENT,
			new EventHandler<MetadataEvent>()
			{

				@SuppressWarnings("unchecked")
				@Override
				public void handle(MetadataEvent e) {
					if (marsMetadata == null) return;		
					//If there are no metadata records do nothing...
					if (archive.getNumberOfMetadatas() == 0) return;
					
					if (e.getEventType().getName().equals("REFRESH_METADATA_EVENT")) {
						// We reload the record from the archive.. If virtual this will
						// reload from disk...
						marsMetadata = (I) archive.getMetadata(marsMetadata.getUID());

						// Update center pane and properties pane.
						metadataCenterPane.fireEvent(new MetadataSelectionChangedEvent(
							marsMetadata));
						metadataPropertiesPane.fireEvent(new MetadataSelectionChangedEvent(
							marsMetadata));
						Platform.runLater(() -> metaIndexTable.requestFocus());
						e.consume();
					}
					else if (e.getEventType().getName().equals(
						"REFRESH_METADATA_PROPERTIES_EVENT"))
					{
						metadataPropertiesPane.fireEvent(new MetadataSelectionChangedEvent(
							marsMetadata));
						Platform.runLater(() -> {
							metaIndexTable.requestFocus();
						});
						e.consume();
					}
					else if (e.getEventType().getName().equals("TAGS_CHANGED")) {
						metaIndexTable.refresh();
						e.consume();
					}
				}
			});

		getTab().setContent(rootPane);
	}

	@SuppressWarnings("unchecked")
	protected Node buildMetadataTableIndex() {
		metaIndexTable = new TableView<MetaIndexRow>();

		TableColumn<MetaIndexRow, Integer> rowIndexCol = new TableColumn<>("Index");
		rowIndexCol.setCellValueFactory(metaIndexRow -> new ReadOnlyObjectWrapper<>(
			metaIndexRow.getValue().getIndex()));
		rowIndexCol.setPrefWidth(50);
		rowIndexCol.setSortable(false);
		metaIndexTable.getColumns().add(rowIndexCol);

		TableColumn<MetaIndexRow, String> UIDColumn = new TableColumn<>("UID");
		UIDColumn.setCellValueFactory(metaIndexRow -> new ReadOnlyObjectWrapper<>(
			metaIndexRow.getValue().getUID()));
		UIDColumn.setSortable(false);
		metaIndexTable.getColumns().add(UIDColumn);

		TableColumn<MetaIndexRow, String> TagsColumn = new TableColumn<>("Tags");
		TagsColumn.setCellValueFactory(metaIndexRow -> new ReadOnlyObjectWrapper<>(
			metaIndexRow.getValue().getTags()));
		TagsColumn.setSortable(false);
		metaIndexTable.getColumns().add(TagsColumn);

		RecordTables.setUp(metaIndexTable, this::deleteSelected);
		// Both are needed: the first does not change if one of two records selected
		// is deselected, the second is told late.
		metaIndexTable.getSelectionModel().selectedItemProperty().addListener((
			observable, oldRow, newRow) -> selectionChanged());
		metaIndexTable.getSelectionModel().getSelectedItems().addListener(
			(ListChangeListener<MetaIndexRow>) change -> selectionChanged());

		filteredData = new FilteredList<>(metaRowList, p -> true);

		filterField = new CustomTextField();
		nOfHitCountLabel = new Label();

		filterField.setLeft(ActionUtils.icon(FontAwesome.SEARCH));
		filterField.setRight(nOfHitCountLabel);
		filterField.getStyleClass().add("find");
		filterField.textProperty().addListener((observable, oldValue, newValue) -> {
			// The rows selected may disappear, and the table would take the focus.
			metaIndexTable.getSelectionModel().clearSelection();
			filteredData.setPredicate(metaIndexRow -> {
				// If filter text is empty, display everything.
				if (newValue == null || newValue.isEmpty()) {
					return true;
				}

				if (Integer.toString(metaIndexRow.getIndex()).contains(newValue)) {
					return true;
				}
				else if (metaIndexRow.getUID().contains(newValue)) {
					return true;
				}
				else if (metaIndexRow.getTags().contains(newValue)) {
					return true;
				}
				return false;
			});
			nOfHitCountLabel.setText(filterField.getText().isEmpty() ? "" : "" +
				filteredData.size());
		});

		metaIndexTable.setItems(filteredData);

		//filterField.setStyle("-fx-background-radius: 2em; ");
		filterField.getStyleClass().add("rounded-corners-textfield");

		BorderPane borderPane = new BorderPane();
		Insets insets = new Insets(5);

		borderPane.setTop(filterField);
		BorderPane.setMargin(filterField, insets);

		borderPane.setCenter(metaIndexTable);

		return borderPane;
	}

	/**
	 * Shows the record selected, or none if there are several. The last one shown
	 * is kept if nothing is selected, for example while searching.
	 */
	private void selectionChanged() {
		if (updatingTable || archive == null) return;
		final List<MetaIndexRow> selected = metaIndexTable.getSelectionModel()
			.getSelectedItems();
		if (selected.size() == 1 && selected.get(0) != null) showMetadata(selected
			.get(0).getUID());
		else if (selected.size() > 1) showSeveralSelected();
		else {
			saveCurrentRecord();
			if (severalSelected) {
				setSeveralSelected(false);
				fireSelectionChanged();
			}
		}
	}

	@SuppressWarnings("unchecked")
	private void showMetadata(final String UID) {
		if (marsMetadata != null && marsMetadata.getUID().equals(UID)) return;
		// Need to save the current record when we change in the case the
		// virtual storage.
		saveCurrentRecord();
		marsMetadata = (I) archive.getMetadata(UID);
		setSeveralSelected(false);
		fireSelectionChanged();
		Platform.runLater(() -> metaIndexTable.requestFocus());
	}

	private void showSeveralSelected() {
		if (severalSelected) return;
		saveCurrentRecord();
		marsMetadata = null;
		setSeveralSelected(true);
		fireSelectionChanged();
	}

	private void setSeveralSelected(final boolean severalSelected) {
		this.severalSelected = severalSelected;
		if (metadataCenterPane instanceof AbstractMetadataCenterPane)
			((AbstractMetadataCenterPane<?>) metadataCenterPane).setSeveralSelected(
				severalSelected);
	}

	/** Update center pane and properties pane. */
	private void fireSelectionChanged() {
		metadataCenterPane.fireEvent(new MetadataSelectionChangedEvent(
			marsMetadata));
		metadataPropertiesPane.fireEvent(new MetadataSelectionChangedEvent(
			marsMetadata));
	}

	/** Deletes the records selected in the list if the user confirms it. */
	private void deleteSelected() {
		if (archive == null || locked) return;
		final Set<String> uids = new LinkedHashSet<>();
		for (MetaIndexRow row : RecordTables.getSelected(metaIndexTable))
			uids.add(row.getUID());
		if (uids.isEmpty()) return;

		final boolean one = uids.size() == 1;
		final List<String> molecules = archive.getMoleculeUIDs().stream().filter(
			UID -> {
				final String metaUID = archive.getMetadataUIDforMolecule(UID);
				return metaUID != null && uids.contains(metaUID);
			}).collect(Collectors.toList());
		final String question = (one ? "Delete the metadata record " + uids
			.iterator().next() + "?" : "Delete the " + uids.size() +
				" selected metadata records?") + " This cannot be undone.";
		final int choice;
		if (molecules.isEmpty()) choice = confirmDelete(question, "Delete");
		else {
			final boolean oneMolecule = molecules.size() == 1;
			choice = confirmDelete(question + "\n\n" + (oneMolecule
				? "1 molecule belongs" : molecules.size() + " molecules belong") +
				" to " + (one ? "it" : "them") + ". If you delete only the metadata, " +
				(oneMolecule ? "it stays" : "they stay") +
				" in the archive without a metadata record, so without images.",
				"Delete Metadata Only", oneMolecule ? "Delete Metadata and Molecule"
					: "Delete Metadata and Molecules");
		}
		if (choice < 0) return;
		// A script may have started meanwhile.
		if (archive == null || locked) return;

		nextUID = RecordTables.findNext(metaIndexTable, uids, MetaIndexRow::getUID);
		fireEvent(new RecordsDeletedEvent());
		fireEvent(new RunMoleculeArchiveTaskEvent(archive, () -> {
			if (choice == 1) molecules.parallelStream().forEach(UID -> archive.remove(
				UID));
			uids.forEach(UID -> archive.removeMetadata(UID));
		}, one ? "Deleting Metadata Record..." : "Deleting Metadata Records..."));
	}

	public void showProperties() {
		if (!rootPane.getItems().contains(metadataPropertiesPane.getNode())) {
			rootPane.getItems().add(metadataPropertiesPane.getNode());
			rootPane.setDividerPosition(1, propertiesDividerPostion);
		}
	}

	public void hideProperties() {
		if (rootPane.getItems().contains(metadataPropertiesPane.getNode())) {
			propertiesDividerPostion = rootPane.getDividerPositions()[1];
			rootPane.getItems().remove(metadataPropertiesPane.getNode());
		}
	}

	public void saveCurrentRecord() {
		if (marsMetadata != null && marsMetadata.isModified())
			archive.putMetadata(marsMetadata);
	}

	public MarsMetadata getSelectedMetadata() {
		return marsMetadata;
	}

	@Override
	public void onInitializeMoleculeArchiveEvent(
		MoleculeArchive<Molecule, MarsMetadata, MoleculeArchiveProperties<Molecule, MarsMetadata>, MoleculeArchiveIndex<Molecule, MarsMetadata>> archive)
	{
		super.onInitializeMoleculeArchiveEvent(archive);

		metadataCenterPane.fireEvent(new InitializeMoleculeArchiveEvent(archive));
		metadataPropertiesPane.fireEvent(new InitializeMoleculeArchiveEvent(archive));
		if (archive == null) {
			marsMetadata = null;
			metadataCenterPane.fireEvent(new MetadataSelectionChangedEvent(null));
			metadataPropertiesPane.fireEvent(new MetadataSelectionChangedEvent(null));
			return;
		}
		onMoleculeArchiveUnlockEvent();
	}

	@Override
	public Node getNode() {
		return rootPane;
	}

	@Override
	public ArrayList<Menu> getMenus() {
		return new ArrayList<Menu>();
	}
	
	@Override
	public boolean setSelectedMetadata(String UID) {
		MetaIndexRow row = metaRowList.stream().filter(r -> r.getUID().equals(UID))
			.findFirst().orElse(null);
		if (row == null) return false;
		if (!filteredData.contains(row)) filterField.clear();
		metaIndexTable.getSelectionModel().clearAndSelect(filteredData.indexOf(
			row));
		metaIndexTable.scrollTo(row);
		return marsMetadata != null && marsMetadata.getUID().equals(UID);
	}

	@Override
	public void setImagePane(final MarsImagePane imagePane) {
		if (metadataCenterPane instanceof AbstractMetadataCenterPane)
			((AbstractMetadataCenterPane<?>) metadataCenterPane).setImagePane(imagePane);
	}

	@Override
	public void showImage() {
		if (metadataCenterPane instanceof AbstractMetadataCenterPane)
			((AbstractMetadataCenterPane<?>) metadataCenterPane).showImage();
	}

	@Override
	public MarsImagePane getImagePane() {
		return metadataCenterPane instanceof AbstractMetadataCenterPane
			? (((AbstractMetadataCenterPane<?>) metadataCenterPane).getImagePane()) : null;
	}

	@Override
	protected void createIOMaps() {

		setJsonField("searchField", jGenerator -> jGenerator.writeStringField(
			"searchField", filterField.getText()), jParser -> filterField.setText(
				jParser.getText()));

		setJsonField("marsMetadataSelectionUID", jGenerator -> jGenerator
			.writeStringField("marsMetadataSelectionUID", (marsMetadata != null) ? marsMetadata.getUID() : ""),
			jParser -> {
				String moleculeSelectionUID = jParser.getText();
				for (int index = 0; index < filteredData.size(); index++) {
					if (filteredData.get(index).getUID().equals(moleculeSelectionUID)) {
						metaIndexTable.getSelectionModel().clearAndSelect(index);
						metaIndexTable.scrollTo(index);
					}
				}
			});

		setJsonField("centerPane", jGenerator -> {
			jGenerator.writeFieldName("centerPane");
			if (metadataCenterPane instanceof JsonConvertibleRecord)
				((JsonConvertibleRecord) metadataCenterPane).toJSON(jGenerator);
		}, jParser -> {
			if (metadataCenterPane instanceof JsonConvertibleRecord)
				((JsonConvertibleRecord) metadataCenterPane).fromJSON(jParser);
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

		setJsonField("MarsMetadataSelectionUID", null, jParser -> {
			String moleculeSelectionUID = jParser.getText();
			for (int index = 0; index < filteredData.size(); index++) {
				if (filteredData.get(index).getUID().equals(moleculeSelectionUID)) {
					metaIndexTable.getSelectionModel().clearAndSelect(index);
					metaIndexTable.scrollTo(index);
				}
			}
		});

		setJsonField("CenterPane", null, jParser -> {
			if (metadataCenterPane instanceof JsonConvertibleRecord)
				((JsonConvertibleRecord) metadataCenterPane).fromJSON(jParser);
		});

	}

	public abstract C createMetadataCenterPane(final Context context);

	public abstract O createMetadataPropertiesPane(final Context context);

	protected class MetaIndexRow {

		private int index;
		private String UID;

		MetaIndexRow(int index, String UID) {
			this.index = index;
			this.UID = UID;
		}

		int getIndex() {
			return index;
		}

		String getUID() {
			return UID;
		}

		String getTags() {
			return archive.getMetadataTagList(UID);
		}
	}

	@Override
	public void onMoleculeArchiveLockEvent() {
		locked = true;
		saveCurrentRecord();
	}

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
			metaIndexTable.requestFocus();
		});
	}

	@SuppressWarnings("unchecked")
	private void updateTable() {
		String currentUID = marsMetadata != null ? marsMetadata.getUID() : "";
		if (nextUID != null && !archive.containsMetadata(currentUID)) currentUID =
			nextUID;
		nextUID = null;

		// Several stay selected if they are still there.
		final Set<String> selectedUIDs = new HashSet<>();
		if (severalSelected) for (MetaIndexRow row : RecordTables.getSelected(
			metaIndexTable))
			if (archive.containsMetadata(row.getUID())) selectedUIDs.add(row
				.getUID());
		metaIndexTable.getSelectionModel().clearSelection();

		final List<String> metaUIDs = archive.getMetadataUIDs();
		final List<MetaIndexRow> rows = new ArrayList<>(metaUIDs.size());
		for (int index = 0; index < metaUIDs.size(); index++)
			rows.add(new MetaIndexRow(index, metaUIDs.get(index)));
		metaRowList.setAll(rows);

		if (selectedUIDs.size() > 1) {
			RecordTables.select(metaIndexTable, selectedUIDs, MetaIndexRow::getUID);
			if (metaIndexTable.getSelectionModel().getSelectedItems().size() > 1) {
				fireSelectionChanged();
				return;
			}
		}
		setSeveralSelected(false);

		int newIndex = 0;
		for (int index = 0; index < filteredData.size(); index++) {
			if (filteredData.get(index).getUID().equals(currentUID)) newIndex = index;
		}

		if (filteredData.size() > 0) {
			metaIndexTable.getSelectionModel().clearAndSelect(newIndex);
			marsMetadata = (I) archive.getMetadata(filteredData.get(newIndex)
				.getUID());
		}
		// A record that was deleted must not be saved again.
		else if (marsMetadata != null && !archive.containsMetadata(marsMetadata
			.getUID())) marsMetadata = null;
		fireSelectionChanged();
	}

	@Override
	public void onMoleculeArchiveSavingEvent() {
		saveCurrentRecord();
	}

	@Override
	public String getName() {
		return "metadataTab";
	}
}
