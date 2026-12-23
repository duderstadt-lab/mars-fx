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

package de.mpg.biochem.mars.fx.molecule.moleculesTab.kymograph;

import javafx.beans.property.ReadOnlyBooleanProperty;
import javafx.beans.property.ReadOnlyBooleanWrapper;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.input.MouseEvent;
import javafx.scene.input.ScrollEvent;
import javafx.scene.input.ZoomEvent;
import javafx.scene.layout.Region;
import javafx.scene.shape.Rectangle;

/**
 * Shows a figure with the same gestures as the Image tab: dragging and
 * scrolling on a trackpad pan, pinching and the mouse wheel zoom (shift faster,
 * ctrl slower) around the mouse. The figure is fitted to the view until the
 * user zooms.
 */
class FigureView extends Region {

	private static final double MARGIN = 5;
	private static final double MAX_SCALE = 40;

	private final ImageView imageView = new ImageView();

	// Screen pixels per figure pixel, and where the top left corner is.
	private double scale = 1;
	private double x, y;

	private final ReadOnlyBooleanWrapper fitted = new ReadOnlyBooleanWrapper(
		true);
	private final ReadOnlyBooleanWrapper actualSize = new ReadOnlyBooleanWrapper(
		false);

	// Between the start and the end of scrolling on a trackpad.
	private boolean trackpadScrolling = false;
	private double dragX, dragY;

	FigureView() {
		imageView.setSmooth(true);
		imageView.setManaged(false);
		imageView.setMouseTransparent(true);
		getChildren().add(imageView);
		setMinSize(0, 0);

		final Rectangle clip = new Rectangle();
		clip.widthProperty().bind(widthProperty());
		clip.heightProperty().bind(heightProperty());
		setClip(clip);

		addEventHandler(MouseEvent.MOUSE_PRESSED, e -> {
			dragX = e.getX();
			dragY = e.getY();
			e.consume();
		});
		addEventHandler(MouseEvent.MOUSE_DRAGGED, e -> {
			pan(e.getX() - dragX, e.getY() - dragY);
			dragX = e.getX();
			dragY = e.getY();
			e.consume();
		});

		// Only sent for trackpads, not for mouse wheels.
		addEventHandler(ScrollEvent.SCROLL_STARTED, e -> trackpadScrolling = true);
		addEventHandler(ScrollEvent.SCROLL_FINISHED,
			e -> trackpadScrolling = false);
		addEventHandler(ScrollEvent.SCROLL, this::scroll);

		// Pinching on a trackpad.
		addEventHandler(ZoomEvent.ZOOM, e -> {
			zoom(e.getZoomFactor(), e.getX(), e.getY());
			e.consume();
		});
	}

	private void scroll(ScrollEvent e) {
		e.consume();
		// Inertia follows after the end.
		if ((trackpadScrolling || e.isInertia()) && !e.isShiftDown() && !e
			.isControlDown())
		{
			pan(e.getDeltaX(), e.getDeltaY());
			return;
		}
		// JavaFX turns shift + vertical scroll into horizontal scroll on some
		// platforms.
		final boolean vertical = e.getDeltaY() != 0;
		final double delta = vertical ? e.getDeltaY() : e.getDeltaX();
		final double multiplier = vertical ? e.getMultiplierY() : e
			.getMultiplierX();
		if (delta == 0) return;
		final double notches = delta / (multiplier > 0 ? multiplier : 40);
		final double speed = e.isShiftDown() && !e.isControlDown() ? 10 : e
			.isControlDown() && !e.isShiftDown() ? 0.1 : 1;
		// The same steps as in the Image tab.
		final double step = 1 + 0.05 * speed * Math.abs(notches);
		zoom(notches > 0 ? step : 1 / step, e.getX(), e.getY());
	}

	Image getImage() {
		return imageView.getImage();
	}

	/**
	 * Shows another figure. Zoom and position stay, and so does the size on
	 * screen of a figure with the same shape, for example after interpolation.
	 */
	void setImage(Image image) {
		final Image last = imageView.getImage();
		imageView.setImage(image);
		if (image == null) return;
		if (last != null && !fitted.get() && !actualSize.get()) {
			final double wider = image.getWidth() / last.getWidth();
			final double higher = image.getHeight() / last.getHeight();
			if (Math.abs(wider / higher - 1) < 0.02) scale /= wider;
		}
		update();
	}

	ReadOnlyBooleanProperty fittedProperty() {
		return fitted.getReadOnlyProperty();
	}

	ReadOnlyBooleanProperty actualSizeProperty() {
		return actualSize.getReadOnlyProperty();
	}

	/** Fits the figure to the view, also when the view is resized. */
	void fit() {
		fitted.set(true);
		update();
	}

	/** Shows one figure pixel per screen pixel, with the same center. */
	void showActualSize() {
		if (imageView.getImage() == null) {
			scale = 1;
			fitted.set(false);
			actualSize.set(true);
			return;
		}
		final double centerX = (getWidth() / 2 - x) / scale;
		final double centerY = (getHeight() / 2 - y) / scale;
		fitted.set(false);
		scale = 1;
		x = getWidth() / 2 - centerX;
		y = getHeight() / 2 - centerY;
		update();
	}

	void pan(double dx, double dy) {
		// Nothing is out of view.
		if (imageView.getImage() == null || fitted.get()) return;
		x += dx;
		y += dy;
		update();
	}

	/** Zooms in by a factor, or out if it is below 1, around a position. */
	void zoom(double factor, double aroundX, double aroundY) {
		if (imageView.getImage() == null || !(factor > 0) || Double.isInfinite(
			factor)) return;
		final double smallest = Math.min(1, fitScale()) / 4;
		final double newScale = Math.max(smallest, Math.min(MAX_SCALE, scale *
			factor));
		if (newScale == scale) return;
		x = aroundX - (aroundX - x) * newScale / scale;
		y = aroundY - (aroundY - y) * newScale / scale;
		scale = newScale;
		fitted.set(false);
		update();
	}

	private double fitScale() {
		final Image image = imageView.getImage();
		return Math.min(Math.max(10, getWidth() - 2 * MARGIN) / image.getWidth(),
			Math.max(10, getHeight() - 2 * MARGIN) / image.getHeight());
	}

	private void update() {
		final Image image = imageView.getImage();
		if (image == null) return;
		if (fitted.get()) scale = fitScale();
		final double width = image.getWidth() * scale;
		final double height = image.getHeight() * scale;
		if (fitted.get()) {
			x = (getWidth() - width) / 2;
			y = (getHeight() - height) / 2;
		}
		else {
			x = keepInView(x, width, getWidth());
			y = keepInView(y, height, getHeight());
		}
		actualSize.set(!fitted.get() && scale == 1);
		imageView.setFitWidth(width);
		imageView.setFitHeight(height);
		imageView.relocate(snapPositionX(x), snapPositionY(y));
	}

	/**
	 * A figure smaller than the view stays inside it, and a larger one fills it,
	 * so the figure can't be lost.
	 */
	private static double keepInView(double position, double size, double view) {
		return Math.max(Math.min(0, view - size), Math.min(Math.max(0, view -
			size), position));
	}

	@Override
	protected void layoutChildren() {
		update();
	}

	// The view takes the space it gets, whatever the size of the figure.
	@Override
	protected double computePrefWidth(double height) {
		return 0;
	}

	@Override
	protected double computePrefHeight(double width) {
		return 0;
	}
}
