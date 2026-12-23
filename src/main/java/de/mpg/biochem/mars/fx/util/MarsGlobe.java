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

package de.mpg.biochem.mars.fx.util;

import javafx.animation.AnimationTimer;
import javafx.beans.value.ObservableValue;
import javafx.scene.Scene;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.image.PixelFormat;
import javafx.scene.image.WritableImage;
import javafx.scene.layout.StackPane;
import javafx.stage.Window;

/**
 * A spinning Mars, to use instead of a large progress indicator. Below about 40
 * pixels it is hard to see. It only spins while it is needed and its window is
 * open, so that nothing keeps running afterwards.
 */
public class MarsGlobe extends StackPane {

	private static final String IMAGE =
		"de/mpg/biochem/mars/fx/images/mars.jpg";

	private static final double SECONDS_PER_TURN = 2.5;

	private static final double NIGHT = 0.01;

	private static int[] map;
	private static int mapWidth;

	private final MarsSphere sphere;
	private final int[] pixels;
	private final WritableImage drawing;
	private final AnimationTimer timer;

	private boolean spinning = false;
	private long lastFrame = 0;
	private double turn = 0;

	/**
	 * @param diameter the diameter in pixels.
	 */
	public MarsGlobe(final double diameter) {
		loadMap();

		// Twice the size for high resolution screens.
		final int size = (int) Math.round(2 * diameter);
		sphere = new MarsSphere(map, mapWidth, size, NIGHT);
		pixels = new int[size * size];
		drawing = new WritableImage(size, size);
		draw();

		final ImageView view = new ImageView(drawing);
		view.setFitWidth(diameter);
		view.setFitHeight(diameter);
		view.setSmooth(true);
		getChildren().add(view);
		setMinSize(diameter, diameter);
		setPrefSize(diameter, diameter);
		setMaxSize(diameter, diameter);

		timer = new AnimationTimer() {

			@Override
			public void handle(final long now) {
				if (lastFrame > 0) turn = (turn + (now - lastFrame) / 1e9 /
					SECONDS_PER_TURN) % 1;
				lastFrame = now;
				draw();
			}
		};
	}

	private static void loadMap() {
		if (map != null) return;
		final Image image = new Image(IMAGE);
		mapWidth = (int) image.getWidth();
		final int height = mapWidth / 2;
		final int[] colors = new int[mapWidth * height];
		image.getPixelReader().getPixels(0, 0, mapWidth, height, PixelFormat
			.getIntArgbInstance(), colors, 0, mapWidth);
		map = colors;
	}

	private void draw() {
		sphere.draw(turn, pixels);
		final int size = (int) drawing.getWidth();
		drawing.getPixelWriter().setPixels(0, 0, size, size, PixelFormat
			.getIntArgbPreInstance(), pixels, 0, size);
	}

	/**
	 * Sets when it spins. Call it once.
	 *
	 * @param needed for example whether it is visible.
	 */
	public void spinWhile(final ObservableValue<Boolean> needed) {
		spinWhile(needed, sceneProperty().flatMap(Scene::windowProperty).flatMap(
			Window::showingProperty).orElse(false));
	}

	void spinWhile(final ObservableValue<Boolean> needed,
		final ObservableValue<Boolean> windowOpen)
	{
		final Runnable update = () -> {
			if (needed.getValue() && windowOpen.getValue()) start();
			else stop();
		};
		needed.addListener((ob, o, n) -> update.run());
		windowOpen.addListener((ob, o, n) -> update.run());
		update.run();
	}

	private void start() {
		if (spinning) return;
		spinning = true;
		lastFrame = 0;
		timer.start();
	}

	private void stop() {
		spinning = false;
		timer.stop();
	}

	boolean isSpinning() {
		return spinning;
	}
}
