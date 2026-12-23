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

import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.event.ActionEvent;
import javafx.event.EventHandler;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.ProgressBar;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.text.Font;
import javafx.scene.text.Text;
import javafx.util.Duration;

/**
 * A spinning Mars with a progress bar and the time left, shown while an archive
 * is locked.
 */
public class MarsAnimation extends BorderPane {

	private double progress = -1;
	private final RemainingTime remainingTime = new RemainingTime();
	private final Timeline timeline;
	private final Text countdownLabel = new Text("");
	private final ProgressBar progressBar = new ProgressBar();
	private final BooleanProperty running = new SimpleBooleanProperty(false);

	/**
	 * Shows the same as another one, to have it in a second window.
	 *
	 * @param other the one that is started, stopped and told the progress.
	 */
	public MarsAnimation(final MarsAnimation other) {
		this();
		countdownLabel.textProperty().bind(other.countdownLabel.textProperty());
		progressBar.progressProperty().bind(other.progressBar.progressProperty());
		progressBar.visibleProperty().bind(other.progressBar.visibleProperty());
		running.bind(other.running);
	}

	/** Stops following the other one, when its window is closed. */
	public void dispose() {
		countdownLabel.textProperty().unbind();
		progressBar.progressProperty().unbind();
		progressBar.visibleProperty().unbind();
		running.unbind();
		running.set(false);
	}

	public MarsAnimation() {
		final MarsGlobe globe = new MarsGlobe(100);
		globe.spinWhile(running);

		setPrefSize(150, 100);
		setCenter(globe);

		countdownLabel.setFont(Font.font("Courier", 14));
		countdownLabel.setFill(Color.valueOf("#f5f5f5"));

		progressBar.setVisible(false);
		progressBar.managedProperty().bind(progressBar.visibleProperty());
		progressBar.setStyle("-fx-accent: #f5f5f5; " +
			"-fx-control-inner-background: black; " +
			"-fx-background-color: black; " + "-fx-border-width: 1;");

		timeline = new Timeline(new KeyFrame(Duration.millis(200),
			new EventHandler<ActionEvent>()
			{

				@Override
				public void handle(ActionEvent event) {
					update();
				}
			}));
		timeline.setCycleCount(Timeline.INDEFINITE);
		timeline.setAutoReverse(false);

		VBox vbox = new VBox();
		vbox.setSpacing(10);
		vbox.setAlignment(Pos.CENTER);
		vbox.getChildren().addAll(countdownLabel, progressBar);

		setBottom(vbox);
		// Insets(double top, double right, double bottom, double left)
		BorderPane.setMargin(vbox, new Insets(10, 0, 0, 0));
		BorderPane.setAlignment(vbox, Pos.CENTER);
	}

	private void update() {
		countdownLabel.setText(RemainingTime.format(remainingTime.get(now())));
		progressBar.setVisible(progress >= 0);
		if (progress >= 0) progressBar.setProgress(progress);
	}

	public void setProgress(double progress) {
		this.progress = progress;
		remainingTime.setProgress(now(), progress);
	}

	private static double now() {
		return System.nanoTime() / 1e9;
	}

	public void play() {
		remainingTime.reset();
		progress = -1;
		// Nothing of the task before.
		update();
		timeline.play();
		running.set(true);
	}

	public void stop() {
		timeline.stop();
		running.set(false);
	}
}
