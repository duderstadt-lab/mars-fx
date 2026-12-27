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

import java.util.function.Consumer;

import de.mpg.biochem.mars.fx.util.MarsThemeManager;
import javafx.geometry.Insets;
import javafx.geometry.Point2D;
import javafx.scene.Cursor;
import javafx.scene.Node;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.MenuItem;
import javafx.scene.control.SeparatorMenuItem;
import javafx.scene.control.Slider;
import javafx.scene.control.Spinner;
import javafx.scene.control.Tooltip;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Region;

/**
 * A slider with all timepoints on which the user can mark those to play. They
 * are colored, with a handle below each end. Shift-dragging selects them.
 */
class PlayRangeSlider extends Region {

	private static final double HANDLE_WIDTH = 12;
	private static final double HANDLE_HEIGHT = 8;
	private static final String COLOR = "-fx-background-color: -fx-accent;";

	private final Slider slider;
	private final Consumer<PlayRange> edited;
	private final Region bar = new Region();
	private final Region firstHandle = handle(true);
	private final Region lastHandle = handle(false);
	private final Tooltip dragged = new Tooltip();
	private final ContextMenu menu = new ContextMenu();
	private final MenuItem startItem = new MenuItem();
	private final MenuItem endItem = new MenuItem();
	private final MenuItem clearItem = new MenuItem("Clear Range");

	private PlayRange range;
	// Where the user started to select a range, or -1.
	private int anchor = -1;
	// Where the menu was opened.
	private int menuTimepoint = 0;

	/**
	 * @param slider the slider with the timepoints.
	 * @param edited called with the range when the user changed it, or with null
	 *          when it was cleared.
	 */
	PlayRangeSlider(final Slider slider, final Consumer<PlayRange> edited) {
		this.slider = slider;
		this.edited = edited;
		bar.setManaged(false);
		bar.setMouseTransparent(true);
		bar.setStyle(COLOR);
		getChildren().addAll(slider, firstHandle, lastHandle);
		disableProperty().bind(slider.disableProperty());
		slider.maxProperty().addListener((ob, o, n) -> requestLayout());

		slider.setTooltip(new Tooltip(
			"Shift-drag to select the timepoints to play.\nRight-click for more options."));
		slider.addEventFilter(MouseEvent.ANY, this::sliderMouse);

		startItem.setOnAction(e -> edit(new PlayRange(menuTimepoint, range != null &&
			range.last() > menuTimepoint ? range.last() : getMax())));
		endItem.setOnAction(e -> edit(new PlayRange(range != null && range
			.first() < menuTimepoint ? range.first() : 0, menuTimepoint)));
		final MenuItem setItem = new MenuItem("Set Range...");
		setItem.setOnAction(e -> showDialog());
		clearItem.setOnAction(e -> edit(null));
		menu.getItems().addAll(startItem, endItem, new SeparatorMenuItem(), setItem,
			clearItem);
		setOnContextMenuRequested(e -> {
			showMenu(getTimepoint(e.getSceneX(), e.getSceneY()), e.getScreenX(), e
				.getScreenY());
			e.consume();
		});
		setRange(null);
	}

	/** Shows a range, or none if it is null. */
	void setRange(final PlayRange range) {
		this.range = range;
		for (Node node : new Node[] { bar, firstHandle, lastHandle })
			node.setVisible(range != null);
		clearItem.setDisable(range == null);
		requestLayout();
	}

	/** Changes the range as the user does. */
	private void edit(final PlayRange newRange) {
		final PlayRange limited = newRange == null ? null : newRange.limitTo(
			getMax() + 1);
		setRange(limited);
		edited.accept(limited);
	}

	private int getMax() {
		return (int) Math.round(slider.getMax());
	}

	private void showMenu(final int t, final double screenX,
		final double screenY)
	{
		menuTimepoint = t;
		startItem.setText("Start Range at t = " + t);
		startItem.setDisable(t >= getMax());
		endItem.setText("End Range at t = " + t);
		endItem.setDisable(t <= 0);
		menu.show(this, screenX, screenY);
	}

	/** Lets the user type the first and last timepoint. */
	void showDialog() {
		final int max = getMax();
		final Spinner<Integer> first = IntegerSpinner.create(0, max - 1,
			range == null ? 0 : range.first());
		final Spinner<Integer> last = IntegerSpinner.create(1, max, range == null
			? max : range.last());
		// The first timepoint is always before the last.
		first.valueProperty().addListener((ob, o, n) -> {
			if (n >= last.getValue()) last.getValueFactory().setValue(n + 1);
		});
		last.valueProperty().addListener((ob, o, n) -> {
			if (n <= first.getValue()) first.getValueFactory().setValue(n - 1);
		});
		final GridPane grid = new GridPane();
		grid.setHgap(8);
		grid.setVgap(8);
		grid.setPadding(new Insets(12));
		grid.addRow(0, new Label("First T"), first, new Label("Last T"), last);

		final Dialog<ButtonType> dialog = new Dialog<>();
		dialog.initOwner(getScene().getWindow());
		dialog.setTitle("Timepoints to Play");
		dialog.getDialogPane().setContent(grid);
		dialog.getDialogPane().getButtonTypes().addAll(ButtonType.OK,
			ButtonType.CANCEL);
		MarsThemeManager.applyTheme(dialog.getDialogPane());
		if (dialog.showAndWait().orElse(ButtonType.CANCEL) != ButtonType.OK) return;
		IntegerSpinner.commit(first);
		IntegerSpinner.commit(last);
		// Another record may be shown meanwhile.
		edit(new PlayRange(first.getValue(), last.getValue()));
	}

	// ---------------------------------------------------------------------
	// Mouse

	private void sliderMouse(final MouseEvent e) {
		if (e.getEventType() == MouseEvent.MOUSE_PRESSED) {
			final boolean menuClick = e.isPopupTrigger() || e
				.getButton() != MouseButton.PRIMARY || e.isControlDown();
			// Otherwise the timepoint would change.
			if (menuClick || e.isShiftDown()) e.consume();
			if (!menuClick && e.isShiftDown()) anchor = getTimepoint(e.getSceneX(), e
				.getSceneY());
		}
		else if (anchor >= 0 && e.getEventType() == MouseEvent.MOUSE_DRAGGED) {
			e.consume();
			final int t = getTimepoint(e.getSceneX(), e.getSceneY());
			if (t == anchor) return;
			dragTo(new PlayRange(Math.min(t, anchor), Math.max(t, anchor)));
			showDragged(range.first() + " - " + range.last(), t);
		}
		else if (anchor >= 0 && e.getEventType() == MouseEvent.MOUSE_RELEASED) {
			e.consume();
			anchor = -1;
			dragFinished();
		}
	}

	private Region handle(final boolean first) {
		final Region handle = new Region();
		// A triangle pointing at the timepoint.
		handle.setStyle(COLOR + "-fx-shape: \"M0 8 L6 0 L12 8 Z\";");
		handle.setPickOnBounds(true);
		handle.setCursor(Cursor.H_RESIZE);
		Tooltip.install(handle, new Tooltip((first ? "First" : "Last") +
			" timepoint to play. Drag to change it."));
		handle.setOnMousePressed(MouseEvent::consume);
		handle.setOnMouseDragged(e -> {
			e.consume();
			if (range == null || e.getButton() != MouseButton.PRIMARY) return;
			final int t = getTimepoint(e.getSceneX(), e.getSceneY());
			dragTo(first ? new PlayRange(Math.min(t, range.last() - 1), range.last())
				: new PlayRange(range.first(), Math.max(t, range.first() + 1)));
			final int moved = first ? range.first() : range.last();
			showDragged("t = " + moved, moved);
		});
		handle.setOnMouseReleased(e -> {
			e.consume();
			dragFinished();
		});
		return handle;
	}

	// The handles stay while dragging, even if all timepoints are selected.
	private void dragTo(final PlayRange newRange) {
		if (newRange.equals(range)) return;
		setRange(newRange);
		edited.accept(newRange);
	}

	private void dragFinished() {
		dragged.hide();
		if (range != null) edit(range);
	}

	private void showDragged(final String text, final int t) {
		if (getScene() == null || getScene().getWindow() == null) return;
		dragged.setText(text);
		final Point2D point = localToScreen(getX(t), 0);
		if (point != null) dragged.show(this, point.getX() - 15, point.getY() - 30);
	}

	// ---------------------------------------------------------------------
	// Layout. The thumb of the slider moves between half its width from both
	// ends.

	private double getThumbWidth() {
		final Node thumb = slider.lookup(".thumb");
		return thumb == null ? 0 : thumb.getLayoutBounds().getWidth();
	}

	private double getX(final int t) {
		final double thumb = getThumbWidth();
		return slider.getLayoutX() + thumb / 2 + (slider.getWidth() - thumb) * t /
			Math.max(1, getMax());
	}

	private int getTimepoint(final double sceneX, final double sceneY) {
		final double x = sceneToLocal(sceneX, sceneY).getX();
		final double length = slider.getWidth() - getThumbWidth();
		if (length <= 0) return 0;
		final double t = (x - getX(0)) / length * getMax();
		return (int) Math.max(0, Math.min(getMax(), Math.round(t)));
	}

	@Override
	protected void layoutChildren() {
		final double sliderHeight = slider.prefHeight(-1);
		final double y = Math.round((getHeight() - sliderHeight) / 2);
		slider.resizeRelocate(0, y, getWidth(), sliderHeight);
		if (range == null) return;

		slider.layout();
		final double first = getX(range.first());
		final double last = getX(range.last());
		firstHandle.resizeRelocate(first - HANDLE_WIDTH / 2, y + sliderHeight,
			HANDLE_WIDTH, HANDLE_HEIGHT);
		lastHandle.resizeRelocate(last - HANDLE_WIDTH / 2, y + sliderHeight,
			HANDLE_WIDTH, HANDLE_HEIGHT);

		// In the track, so that the thumb is above it.
		if (!(slider.lookup(".track") instanceof Pane)) return;
		final Pane track = (Pane) slider.lookup(".track");
		if (bar.getParent() != track) track.getChildren().add(bar);
		bar.resizeRelocate(first - slider.getLayoutX() - track.getLayoutX(), 0,
			last - first, track.getHeight());
	}

	@Override
	protected double computePrefHeight(final double width) {
		return slider.prefHeight(-1) + 2 * HANDLE_HEIGHT;
	}

	@Override
	protected double computeMinHeight(final double width) {
		return computePrefHeight(width);
	}

	@Override
	protected double computePrefWidth(final double height) {
		return slider.prefWidth(-1);
	}

	@Override
	protected double computeMinWidth(final double height) {
		return slider.minWidth(-1);
	}
}
