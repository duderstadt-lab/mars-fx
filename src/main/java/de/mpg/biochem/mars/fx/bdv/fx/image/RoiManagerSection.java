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

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.stream.Collectors;
import java.util.stream.DoubleStream;

import de.mpg.biochem.mars.fx.bdv.DnaMolecule.DnaRecords;
import de.mpg.biochem.mars.fx.bdv.DnaMolecule.DnaRoi;
import de.mpg.biochem.mars.fx.bdv.fx.ViewerOverlay;
import de.mpg.biochem.mars.fx.molecule.AbstractMoleculeArchiveFxFrame;
import de.mpg.biochem.mars.image.DNASegment;
import javafx.application.Platform;
import javafx.beans.binding.Bindings;
import javafx.beans.value.ChangeListener;
import javafx.collections.FXCollections;
import javafx.collections.ListChangeListener;
import javafx.collections.ObservableList;
import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ColorPicker;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.SelectionMode;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.Tooltip;
import javafx.scene.input.KeyCode;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;

/**
 * Lists the DNAs that were drawn or found on the record shown, so that they can
 * be corrected before molecules are created from them. Also has the drawing
 * mode, in which they are added and moved on the image. Each record has its own
 * list, which is kept until the archive is closed.
 */
class RoiManagerSection extends ImageSection {

	static final String TITLE = "ROI Manager";

	private final Map<String, ObservableList<DnaRoi>> records = new HashMap<>();
	private final ObservableList<DnaRoi> none = FXCollections
		.observableArrayList();
	// The record whose DNAs are listed, or null.
	private String metaUID;

	private final ListView<DnaRoi> list = new ListView<>(none);
	private final Set<DnaRoi> selected = new HashSet<>();
	private final Label count = new Label();
	private final VBox box;

	private final ColorChoice colors;
	private final ColorPicker selectedColor;
	private final TextField thickness;

	private final ToggleButton drawButton;
	private final DnaRoiTool tool;
	private Runnable hideHint;
	private boolean disposed = false;

	private final ListChangeListener<DnaRoi> listChanged = c -> updateCount();
	private final ChangeListener<Boolean> loadedChanged = (ob, o,
		n) -> recordChanged();

	RoiManagerSection(final MarsImagePane pane) {
		super(pane, TITLE);
		tool = new DnaRoiTool(pane.loadedProperty()::get, list::getItems,
			selected::contains, this::select, this::add, this::repaint);

		drawButton = drawingButton("Draw DNAs",
			"Draw DNAs on the image and list them in the ROI Manager. The filled circle is the start, the empty one the end.");
		drawButton.setMaxWidth(Double.MAX_VALUE);
		drawButton.selectedProperty().addListener((ob, o, on) -> {
			if (on) startDrawing();
			else stopDrawing();
		});

		final Button create = new Button("Create Molecules");
		create.setTooltip(new Tooltip(
			"Add all DNAs in the list to the archive as molecules"));
		create.setMaxWidth(Double.MAX_VALUE);
		create.setOnAction(e -> createMolecules());

		list.setPrefHeight(180);
		list.setPlaceholder(new Label("No DNAs"));
		list.getSelectionModel().setSelectionMode(SelectionMode.MULTIPLE);
		list.setCellFactory(view -> new ListCell<DnaRoi>() {

			@Override
			protected void updateItem(final DnaRoi roi, final boolean empty) {
				super.updateItem(roi, empty);
				setText(empty || roi == null ? null : roi.getUID());
			}
		});
		list.getSelectionModel().getSelectedItems().addListener(
			(ListChangeListener<DnaRoi>) c -> {
				selected.clear();
				selected.addAll(list.getSelectionModel().getSelectedItems());
				repaint();
			});
		list.setOnKeyPressed(e -> {
			if (keyPressed(e.getCode())) e.consume();
		});

		final Button remove = new Button("Remove");
		remove.setTooltip(new Tooltip("Remove the selected DNAs from the list"));
		remove.disableProperty().bind(Bindings.isEmpty(list.getSelectionModel()
			.getSelectedItems()));
		remove.setOnAction(e -> removeSelected());
		final Button clear = new Button("Clear");
		clear.setTooltip(new Tooltip("Remove all DNAs from the list"));
		clear.setOnAction(e -> clear());
		for (Button button : new Button[] { remove, clear }) {
			button.setMaxWidth(Double.MAX_VALUE);
			HBox.setHgrow(button, Priority.ALWAYS);
		}
		for (Button button : new Button[] { create, clear })
			button.disableProperty().bind(Bindings.createBooleanBinding(() -> list
				.getItems().isEmpty(), count.textProperty(), list.itemsProperty()));

		// Not the color of the molecules that are already in the archive.
		colors = new ColorChoice(this, "colors", "color", Color.rgb(0, 220, 255),
			"One color, or a color for each DNA from a lookup table", this::repaint);
		selectedColor = colorPicker("selectedColor", Color.WHITE, this::repaint);
		selectedColor.setTooltip(new Tooltip(
			"Color of the DNAs selected in the list"));
		thickness = numberField("thickness", 2, this::repaint);
		tool.setStyle(this::getColor, () -> number(thickness));

		final GridPane options = grid();
		options.setPadding(Insets.EMPTY);
		row(options, "Color", colors.getNode());
		row(options, "Selected", selectedColor);
		row(options, "Thickness", thickness);

		box = new VBox(6, create, count, list, new HBox(6, remove, clear),
			options);
		box.setPadding(new Insets(6));
		box.disableProperty().bind(pane.loadedProperty().not());
		updateCount();
	}

	@Override
	protected Node getNode() {
		return box;
	}

	@Override
	protected void settingsRestored() {
		repaint();
	}

	private Color getColor(final DnaRoi roi) {
		// A new DNA is selected once it is in the list.
		if (selected.contains(roi) || tool.isNew(roi)) return selectedColor
			.getValue();
		return colors.get(roi.getUID());
	}

	/** Switches the drawing mode on and off. For the Tools section. */
	ToggleButton getDrawButton() {
		return drawButton;
	}

	@Override
	protected void install() {
		pane.getViewer().addOverlay((ViewerOverlay) tool);
		pane.loadedProperty().addListener(loadedChanged);
	}

	@Override
	protected void dispose() {
		disposed = true;
		pane.loadedProperty().removeListener(loadedChanged);
		pane.getViewer().removeOverlay((ViewerOverlay) tool);
	}

	@Override
	protected void recordChanged() {
		final String uid = pane.getMetadataUID();
		if (uid == null ? metaUID == null : uid.equals(metaUID)) return;
		tool.cancel();
		metaUID = uid;
		list.getSelectionModel().clearSelection();
		list.setItems(uid == null ? none : getRois(uid));
		updateCount();
		repaint();
	}

	private ObservableList<DnaRoi> getRois(final String uid) {
		return records.computeIfAbsent(uid, u -> {
			final ObservableList<DnaRoi> rois = FXCollections.observableArrayList();
			rois.addListener(listChanged);
			return rois;
		});
	}

	private void updateCount() {
		final int here = list.getItems().size();
		int others = -here;
		for (List<DnaRoi> rois : records.values())
			others += rois.size();
		count.setText(here + (here == 1 ? " DNA" : " DNAs") + (others > 0 ? ", " +
			others + " more on other records" : ""));
	}

	private void repaint() {
		if (!disposed) pane.getViewer().repaintOverlays();
	}

	// ---------------------------------------------------------------------
	// The list

	/**
	 * Adds DNAs that were found on a record and starts the drawing mode, so that
	 * they can be corrected. Those that are already listed are left out. May be
	 * called from any thread.
	 */
	void addFound(final String uid, final List<DnaRoi> found) {
		Platform.runLater(() -> {
			if (disposed) return;
			final ObservableList<DnaRoi> rois = getRois(uid);
			final List<DnaRoi> added = new ArrayList<>(found);
			added.removeIf(roi -> rois.stream().anyMatch(other -> other.isAt(roi
				.getSegment())));
			rois.addAll(added);
			drawButton.setSelected(true);
			reveal();
			repaint();
		});
	}

	/**
	 * A DNA with the median length and angle of those selected in the list, or
	 * else of those drawn on this record, or null if there are none. Not called
	 * from the JavaFX thread.
	 */
	DNASegment getDrawnDna() {
		final FutureTask<DNASegment> task = new FutureTask<>(() -> getTypical(list
			.getItems().stream().filter(roi -> selected.isEmpty() ? roi
				.getOrigin() == DnaRoi.Origin.DRAWN : selected.contains(roi)).map(
					DnaRoi::getSegment).collect(Collectors.toList())));
		Platform.runLater(task);
		try {
			return task.get();
		}
		catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			return null;
		}
		catch (ExecutionException e) {
			throw new IllegalStateException(e.getCause());
		}
	}

	private static DNASegment getTypical(final List<DNASegment> dnas) {
		if (dnas.isEmpty()) return null;
		final double length = median(dnas.stream().mapToDouble(
			DNASegment::getLength));
		// From the first one, since 359 and 1 degrees are close.
		final double first = dnas.get(0).getAngle();
		final double angle = Math.toRadians(first + median(dnas.stream()
			.mapToDouble(dna -> Math.IEEEremainder(dna.getAngle() - first, 360))));
		return new DNASegment(0, 0, length * Math.cos(angle), length * Math.sin(
			angle));
	}

	private static double median(final DoubleStream values) {
		final double[] sorted = values.sorted().toArray();
		return sorted[sorted.length / 2];
	}

	private void add(final DnaRoi roi) {
		list.getItems().add(roi);
		select(roi);
	}

	private void select(final DnaRoi roi) {
		if (roi != null && selected.size() == 1 && selected.contains(roi)) return;
		list.getSelectionModel().clearSelection();
		if (roi == null) return;
		list.getSelectionModel().select(roi);
		list.scrollTo(roi);
	}

	/** Removes the selected DNAs, in the drawing mode or not. */
	@Override
	protected boolean keyPressed(final KeyCode key) {
		if (selected.isEmpty() || key != KeyCode.DELETE &&
			key != KeyCode.BACK_SPACE) return false;
		removeSelected();
		return true;
	}

	private void removeSelected() {
		remove(list.getItems(), new HashSet<>(selected));
	}

	private void clear() {
		remove(list.getItems(), new HashSet<>(list.getItems()));
	}

	private void remove(final ObservableList<DnaRoi> rois,
		final Set<DnaRoi> removed)
	{
		tool.cancel();
		// Otherwise others would be selected instead.
		if (rois == list.getItems()) list.getSelectionModel().clearSelection();
		rois.removeAll(removed);
		repaint();
	}

	@Override
	protected Runnable findClick(final ViewerOverlay.ViewPosition view,
		final double x, final double y)
	{
		final double[] position = new double[3];
		view.transform.applyInverse(position, new double[] { x, y, 0 });
		final DnaRoi roi = tool.findLine(position[0], position[1],
			MoleculeOverlaySection.CLICK_TOLERANCE / view.scale());
		return roi == null ? null : () -> select(roi);
	}

	private void reveal() {
		pane.revealSection(TITLE);
	}

	// ---------------------------------------------------------------------
	// Drawing mode

	private void startDrawing() {
		final Button done = new Button("Done");
		done.setOnAction(e -> drawButton.setSelected(false));
		hideHint = pane.getViewer().setMouseTool(tool,
			"Drawing mode: drag from the start of a DNA to its end. The start has a filled circle. Drag the circles to edit, press delete to remove.",
			done);
		// So that the delete key works at once.
		pane.getViewer().focusImage();
		reveal();
	}

	private void stopDrawing() {
		tool.cancel();
		if (hideHint != null) hideHint.run();
		hideHint = null;
		if (disposed) return;
		repaint();
		// So that the delete key still works.
		pane.getViewer().focusImage();
	}

	private void createMolecules() {
		if (metaUID == null || list.getItems().isEmpty()) return;
		final String uid = metaUID;
		final ObservableList<DnaRoi> rois = list.getItems();
		final List<DnaRoi> created = new ArrayList<>(rois);
		final MarsImagePane.Archive archive = pane.getArchive();
		drawButton.setSelected(false);
		((AbstractMoleculeArchiveFxFrame<?, ?>) archive.get().getWindow()).runTask(
			() -> {
				DnaRecords.create(archive.get(), uid, created);
				// They stay in the list if this did not work.
				Platform.runLater(() -> {
					if (!disposed) remove(rois, new HashSet<>(created));
				});
			}, "Creating DnaMolecule records...");
	}
}
