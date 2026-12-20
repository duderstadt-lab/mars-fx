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
package de.mpg.biochem.mars.fx.dialogs;

import javafx.geometry.Insets;
import javafx.geometry.Orientation;
import javafx.scene.control.Label;
import javafx.scene.layout.Region;
import javafx.scene.shape.ArcTo;
import javafx.scene.shape.HLineTo;
import javafx.scene.shape.MoveTo;
import javafx.scene.shape.Path;
import javafx.scene.shape.VLineTo;

/** A rounded outline with a title in its upper edge. */
class GroupBox extends Region {

	private static final double RADIUS = 8, TITLE_X = 14, TITLE_GAP = 4;
	private static final Insets PADDING = new Insets(10, 10, 14, 10);

	private final Label title;
	private final Region content;
	private final Path outline = new Path();

	GroupBox(final String title, final Region content) {
		this.title = new Label(title);
		this.title.setStyle("-fx-font-weight: bold;");
		this.content = content;
		// Readable on light and dark backgrounds.
		outline.setStyle(
			"-fx-stroke: -fx-text-background-color; -fx-opacity: 0.4;");
		outline.setManaged(false);
		getChildren().addAll(outline, this.title, content);
	}

	@Override
	public Orientation getContentBias() {
		return null;
	}

	@Override
	protected double computePrefWidth(final double height) {
		return Math.ceil(Math.max(content.prefWidth(-1) + PADDING.getLeft() + PADDING
			.getRight(), title.prefWidth(-1) + 2 * TITLE_X));
	}

	@Override
	protected double computePrefHeight(final double width) {
		return Math.ceil(title.prefHeight(-1) + PADDING.getTop() + content
			.prefHeight(-1) + PADDING.getBottom());
	}

	@Override
	protected double computeMinWidth(final double height) {
		return computePrefWidth(height);
	}

	@Override
	protected double computeMinHeight(final double width) {
		return computePrefHeight(width);
	}

	@Override
	protected void layoutChildren() {
		final double titleWidth = Math.ceil(title.prefWidth(-1));
		final double titleHeight = Math.ceil(title.prefHeight(-1));
		title.resizeRelocate(TITLE_X, 0, titleWidth, titleHeight);
		content.resizeRelocate(PADDING.getLeft(), titleHeight + PADDING.getTop(),
			getWidth() - PADDING.getLeft() - PADDING.getRight(), getHeight() -
				titleHeight - PADDING.getTop() - PADDING.getBottom());

		// From the end of the title around to its start.
		final double left = 0.5, right = getWidth() - 0.5, bottom = getHeight() -
			0.5, top = Math.floor(titleHeight / 2) + 0.5;
		outline.getElements().setAll(new MoveTo(TITLE_X + titleWidth + TITLE_GAP,
			top), new HLineTo(right - RADIUS), arc(right, top + RADIUS),
			new VLineTo(bottom - RADIUS), arc(right - RADIUS, bottom), new HLineTo(
				left + RADIUS), arc(left, bottom - RADIUS), new VLineTo(top + RADIUS),
			arc(left + RADIUS, top), new HLineTo(TITLE_X - TITLE_GAP));
	}

	private static ArcTo arc(final double x, final double y) {
		return new ArcTo(RADIUS, RADIUS, 0, x, y, false, true);
	}
}
