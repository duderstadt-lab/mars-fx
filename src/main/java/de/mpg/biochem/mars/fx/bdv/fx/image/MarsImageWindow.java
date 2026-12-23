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

import org.controlsfx.control.MaskerPane;

import de.mpg.biochem.mars.fx.util.IJStage;
import de.mpg.biochem.mars.fx.util.MarsAnimation;
import de.mpg.biochem.mars.fx.util.MarsThemeManager;
import javafx.beans.value.ObservableValue;
import javafx.geometry.Rectangle2D;
import javafx.scene.Scene;
import javafx.scene.layout.StackPane;
import javafx.stage.Screen;
import javafx.stage.Stage;

/**
 * The window of the image while it is separate from the archive window. It is
 * independent of the archive window, so either can be in front.
 */
public class MarsImageWindow {

	private static final double WIDTH = 900;
	private static final double HEIGHT = 700;

	private final Stage stage = new Stage();
	private final StackPane root;
	private final MarsAnimation mars;
	private IJStage ijStage;

	/**
	 * @param image is moved to the window.
	 * @param title of the window.
	 * @param locked while true nothing in the window can be clicked.
	 * @param message shown while it is locked.
	 * @param mars shown above the message. Disposed when the window is closed.
	 * @param bounds the initial position and size, or null.
	 * @param closeRequested called when the user closes the window, which stays
	 *          open until {@link #close()} is called.
	 */
	public MarsImageWindow(final MarsImagePane image,
		final ObservableValue<String> title, final ObservableValue<Boolean> locked,
		final ObservableValue<String> message, final MarsAnimation mars,
		final Rectangle2D bounds, final Runnable closeRequested)
	{
		this.mars = mars;
		final MaskerPane masker = new MaskerPane();
		masker.setStyle("-fx-accent: #f5f5f5; -fx-text-fill: #f5f5f5;");
		masker.setProgressNode(mars);
		masker.visibleProperty().bind(locked);
		masker.textProperty().bind(message);
		root = new StackPane(image, masker);

		final Scene scene = new Scene(root);
		MarsThemeManager.applyTheme(scene);
		stage.setScene(scene);
		stage.titleProperty().bind(title);
		stage.setOnCloseRequest(e -> {
			e.consume();
			closeRequested.run();
		});

		stage.setWidth(bounds == null ? WIDTH : bounds.getWidth());
		stage.setHeight(bounds == null ? HEIGHT : bounds.getHeight());
		// The screen it was on may not be connected anymore.
		if (bounds != null && !Screen.getScreensForRectangle(bounds).isEmpty()) {
			stage.setX(bounds.getMinX());
			stage.setY(bounds.getMinY());
		}
	}

	/** @param menuBar shown on macOS while the window has the focus. */
	public void show(final java.awt.MenuBar menuBar) {
		// Otherwise ImageJ would get the keys pressed in the window.
		ijStage = new IJStage(stage);
		ijStage.setMenuBar(menuBar);
		ijStage.buildShadowFrame();
		stage.show();
	}

	public void toFront() {
		stage.setIconified(false);
		stage.toFront();
	}

	/** Closes the window. The image can be moved elsewhere afterwards. */
	public void close() {
		root.getChildren().clear();
		mars.dispose();
		stage.titleProperty().unbind();
		if (ijStage != null) {
			final IJStage frame = ijStage;
			ijStage = null;
			javax.swing.SwingUtilities.invokeLater(frame::cleanup);
		}
		stage.close();
	}

	public Scene getScene() {
		return stage.getScene();
	}

	/** The position and size, or null if it was not shown yet. */
	public Rectangle2D getBounds() {
		if (Double.isNaN(stage.getX()) || Double.isNaN(stage.getY())) return null;
		return new Rectangle2D(stage.getX(), stage.getY(), stage.getWidth(), stage
			.getHeight());
	}
}
