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
import java.util.List;
import java.util.stream.Collectors;

import org.controlsfx.control.textfield.CustomTextField;

import org.kordamp.ikonli.fontawesome.FontAwesome;

import de.mpg.biochem.mars.fx.controls.ColorButton;
import de.mpg.biochem.mars.fx.dialogs.RoverErrorDialog;
import de.mpg.biochem.mars.fx.util.ActionUtils;
import de.mpg.biochem.mars.fx.util.Tables;
import de.mpg.biochem.mars.fx.event.MoleculeArchiveEvent;
import de.mpg.biochem.mars.metadata.MarsMetadata;
import de.mpg.biochem.mars.molecule.MarsRecord;
import de.mpg.biochem.mars.molecule.Molecule;
import de.mpg.biochem.mars.molecule.MoleculeArchive;
import de.mpg.biochem.mars.molecule.MoleculeArchiveIndex;
import de.mpg.biochem.mars.molecule.MoleculeArchiveProperties;
import de.mpg.biochem.mars.util.MarsRegion;
import javafx.application.Platform;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.event.EventHandler;
import javafx.geometry.Insets;
import javafx.scene.Cursor;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ColorPicker;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.cell.TextFieldTableCell;
import javafx.scene.layout.BorderPane;
import javafx.scene.paint.Color;

public abstract class AbstractRegionOfInterestTable {

	protected MoleculeArchive<Molecule, MarsMetadata, MoleculeArchiveProperties<Molecule, MarsMetadata>, MoleculeArchiveIndex<Molecule, MarsMetadata>> archive;
	protected MarsRecord record;

	protected BorderPane rootPane;

	protected CustomTextField addRegionNameField;
	protected TableView<MarsRegion> regionTable;
	protected ObservableList<MarsRegion> regionRowList = FXCollections
		.observableArrayList();

	public AbstractRegionOfInterestTable() {
		regionTable = new TableView<MarsRegion>();
		addRegionNameField = new CustomTextField();

		TableColumn<MarsRegion, MarsRegion> deleteColumn = new TableColumn<>();
		deleteColumn.setPrefWidth(30);
		deleteColumn.setMinWidth(30);
		deleteColumn.setCellValueFactory(param -> new ReadOnlyObjectWrapper<>(param
			.getValue()));
		deleteColumn.setCellFactory(
			param -> new TableCell<MarsRegion, MarsRegion>()
			{

				private final Button removeButton = new Button();

				@Override
				protected void updateItem(MarsRegion pRow, boolean empty) {
					super.updateItem(pRow, empty);

					if (pRow == null) {
						setGraphic(null);
						return;
					}

					removeButton.setGraphic(ActionUtils.icon(FontAwesome.MINUS, "1.0em"));
					removeButton.setCenterShape(true);
					removeButton.setStyle("-fx-background-radius: 5em; " +
						"-fx-min-width: 18px; " + "-fx-min-height: 18px; " +
						"-fx-max-width: 18px; " + "-fx-max-height: 18px;");

					setGraphic(removeButton);
					removeButton.setOnAction(e -> {
						record.removeRegion(pRow.getName());
						loadData();
						fireIndicatorChangedEvent();
					});
				}
			});
		deleteColumn.setStyle("-fx-alignment: CENTER;");
		deleteColumn.setSortable(false);
		regionTable.getColumns().add(deleteColumn);

		TableColumn<MarsRegion, String> nameColumn = new TableColumn<>("Name");
		nameColumn.setCellFactory(TextFieldTableCell.forTableColumn());
		nameColumn.setOnEditCommit(event -> {
			String newRegionName = event.getNewValue();
			if (!record.hasRegion(newRegionName)) {
				MarsRegion region = event.getRowValue();
				String oldName = region.getName();
				region.setName(newRegionName);

				// We need to rebuild the map to maintain the order in the table
				List<MarsRegion> regionList = new ArrayList<MarsRegion>();
				for (String key : record.getRegionNames()) {
					if (key.equals(oldName)) regionList.add(region);
					else regionList.add(record.getRegions().get(key));
				}
				record.removeAllRegions();

				for (MarsRegion item : regionList)
					record.putRegion(item);

				fireIndicatorChangedEvent();
			}
			else {
				((MarsRegion) event.getTableView().getItems().get(event
					.getTablePosition().getRow())).setName(event.getOldValue());
				regionTable.refresh();
			}
		});
		nameColumn.setCellValueFactory(
			regionOfInterest -> new ReadOnlyObjectWrapper<>(regionOfInterest
				.getValue().getName()));
		nameColumn.setSortable(false);
		nameColumn.setPrefWidth(100);
		nameColumn.setMinWidth(100);
		nameColumn.setStyle("-fx-alignment: CENTER-LEFT;");
		regionTable.getColumns().add(nameColumn);

		TableColumn<MarsRegion, ComboBox<String>> columnColumn = new TableColumn<>(
			"Column");
		columnColumn.setMinWidth(100);
		columnColumn.setCellValueFactory(cellData -> {
			ComboBox<String> columns = new ComboBox<String>();
			columns.getItems().addAll(archive.properties().getColumnSet());
			columns.getSelectionModel().select(cellData.getValue().getColumn());

			columns.getSelectionModel().selectedItemProperty().addListener((
				observable, oldColumn, newColumn) -> {
				if (newColumn != null) {
					cellData.getValue().setColumn(newColumn);
				}
			});

			return new ReadOnlyObjectWrapper<>(columns);
		});
		columnColumn.setStyle("-fx-alignment: CENTER;");
		columnColumn.setSortable(false);
		regionTable.getColumns().add(columnColumn);

		TableColumn<MarsRegion, String> startColumn = new TableColumn<>("Start");
		startColumn.setCellFactory(TextFieldTableCell.forTableColumn());
		startColumn.setOnEditCommit(event -> {
			try {
				double num = Double.valueOf(event.getNewValue());
				event.getRowValue().setStart(num);
			}
			catch (NumberFormatException e) {
				// Do nothing for the moment...
			}
		});
		startColumn.setCellValueFactory(
			regionOfInterest -> new ReadOnlyObjectWrapper<>(String.valueOf(
				regionOfInterest.getValue().getStart())));
		startColumn.setSortable(false);
		startColumn.setPrefWidth(100);
		startColumn.setMinWidth(100);
		startColumn.setEditable(true);
		startColumn.setStyle("-fx-alignment: CENTER-LEFT;");
		regionTable.getColumns().add(startColumn);

		TableColumn<MarsRegion, String> endColumn = new TableColumn<>("End");
		endColumn.setCellFactory(TextFieldTableCell.forTableColumn());
		endColumn.setOnEditCommit(event -> {
			try {
				double num = Double.valueOf(event.getNewValue());
				event.getRowValue().setEnd(num);
			}
			catch (NumberFormatException e) {
				// Do nothing for the moment...
			}
		});
		endColumn.setCellValueFactory(
			regionOfInterest -> new ReadOnlyObjectWrapper<>(String.valueOf(
				regionOfInterest.getValue().getEnd())));
		endColumn.setSortable(false);
		endColumn.setPrefWidth(100);
		endColumn.setMinWidth(100);
		endColumn.setEditable(true);
		endColumn.setStyle("-fx-alignment: CENTER-LEFT;");
		regionTable.getColumns().add(endColumn);

		TableColumn<MarsRegion, ColorPicker> colorColumn = new TableColumn<>(
			"Color");
		colorColumn.setCellValueFactory(cellData -> {
			Color color = Color.web("rgba(50,50,50,0.2)");
			try {
				color = Color.web(cellData.getValue().getColor());
			}
			catch (NullPointerException e1) {
				// e1.printStackTrace();

			}
			catch (IllegalArgumentException e2) {
				// e2.printStackTrace();
			}
			final MarsRegion region = cellData.getValue();
			final ColorPicker colorPicker = new ColorButton(withOpacity(color, region
				.getOpacity()));
			colorPicker.setOnAction(action -> {
				final Color picked = colorPicker.getValue();
				// The ready-made colors are opaque, so those keep the opacity.
				if (picked.getOpacity() < 1) region.setOpacity(Math.round(picked
					.getOpacity() * 1000) / 1000d);
				region.setColor(withOpacity(picked, region.getOpacity()).toString());
				updateRegion();
			});

			return new ReadOnlyObjectWrapper<>(colorPicker);
		});
		colorColumn.setMinWidth(70);
		colorColumn.setSortable(false);
		colorColumn.setStyle("-fx-alignment: CENTER;");
		regionTable.getColumns().add(colorColumn);

		TableColumn<MarsRegion, String> opacityColumn = new TableColumn<>(
			"Opacity");
		opacityColumn.setCellFactory(TextFieldTableCell.forTableColumn());
		opacityColumn.setOnEditCommit(event -> {
			try {
				double num = Double.valueOf(event.getNewValue());
				event.getRowValue().setOpacity(num);
				updateRegion();
			}
			catch (NumberFormatException e) {
				// Do nothing for the moment...
			}
		});
		opacityColumn.setCellValueFactory(
			regionOfInterest -> new ReadOnlyObjectWrapper<>(String.valueOf(
				regionOfInterest.getValue().getOpacity())));
		opacityColumn.setSortable(false);
		opacityColumn.setPrefWidth(100);
		opacityColumn.setMinWidth(100);
		opacityColumn.setEditable(true);
		opacityColumn.setStyle("-fx-alignment: CENTER-LEFT;");
		regionTable.getColumns().add(opacityColumn);

		regionTable.setItems(regionRowList);
		Tables.deselectOnBackgroundClick(regionTable);
		regionTable.setEditable(true);

		Button addButton = new Button();
		addButton.setGraphic(ActionUtils.icon(FontAwesome.PLUS, "1.0em"));
		addButton.setCenterShape(true);
		addButton.setCursor(Cursor.DEFAULT);
		addButton.setStyle("-fx-background-radius: 5em; " +
			"-fx-min-width: 18px; " + "-fx-min-height: 18px; " +
			"-fx-max-width: 18px; " + "-fx-max-height: 18px;");
		addButton.setOnAction(e -> {
			if (!addRegionNameField.getText().equals("")) {
				if (record == null) {
					Platform.runLater(() -> {
						RoverErrorDialog alert = new RoverErrorDialog(getNode().getScene()
							.getWindow(),
							"No record selected for the region.");
						alert.show();
					});
					return;
				}
				
				MarsRegion regionOfInterest = new MarsRegion(addRegionNameField
					.getText());
				record.putRegion(regionOfInterest);
				loadData();
			}
		});

		addRegionNameField.textProperty().addListener((observable, oldValue,
			newValue) -> {
			if (addRegionNameField.getText().isEmpty()) {
				addRegionNameField.setRight(new Label(""));
			}
			else {
				addRegionNameField.setRight(addButton);
			}
		});
		//addRegionNameField.setStyle("-fx-background-radius: 2em; ");
		addRegionNameField.getStyleClass().add("rounded-corners-textfield");

		rootPane = new BorderPane();
		Insets insets = new Insets(5);

		rootPane.setCenter(regionTable);

		rootPane.setBottom(addRegionNameField);
		BorderPane.setMargin(addRegionNameField, insets);

		getNode().addEventHandler(MoleculeArchiveEvent.MOLECULE_ARCHIVE_EVENT,
			new EventHandler<MoleculeArchiveEvent>()
			{
				@Override
				public void handle(MoleculeArchiveEvent e) {
					if (e.getEventType().getName().equals(
						"INITIALIZE_MOLECULE_ARCHIVE"))
			    {
						archive = e.getArchive();
						if (archive == null) record = null;
						e.consume();
					}
				}
			});

		addEventHandlers();
	}

	/** The color as the plot shows it, which ignores the opacity of the color. */
	private static Color withOpacity(final Color color, final double opacity) {
		return Color.color(color.getRed(), color.getGreen(), color.getBlue(), Double
			.isNaN(opacity) ? 1 : Math.max(0, Math.min(1, opacity)));
	}

	/** Shows a new color or opacity in the table and the plot. */
	private void updateRegion() {
		fireIndicatorChangedEvent();
		// Later, as this replaces the color picker that is still in use.
		Platform.runLater(regionTable::refresh);
	}

	public Node getNode() {
		return rootPane;
	}

	public void loadData() {
		if (record == null) {
			regionRowList.clear();
			return;
		}
		
		regionRowList.setAll(record.getRegionNames().stream().map(name -> record
			.getRegion(name)).collect(Collectors.toList()));
	}

	protected abstract void fireIndicatorChangedEvent();

	protected abstract void addEventHandlers();
}
