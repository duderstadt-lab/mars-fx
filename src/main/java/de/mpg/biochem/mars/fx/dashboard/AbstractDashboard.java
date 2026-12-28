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

package de.mpg.biochem.mars.fx.dashboard;

import static org.kordamp.ikonli.fontawesome.FontAwesome.BOMB;
import static org.kordamp.ikonli.fontawesome.FontAwesome.REFRESH;
import static org.kordamp.ikonli.fontawesome.FontAwesome.STOP;

import com.fasterxml.jackson.core.JsonToken;

import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

import org.scijava.Context;
import org.scijava.log.LogService;
import org.scijava.object.ObjectService;
import org.scijava.plugin.Parameter;

import de.mpg.biochem.mars.fx.dialogs.RoverConfirmationDialog;
import de.mpg.biochem.mars.fx.event.DashboardChangedEvent;
import de.mpg.biochem.mars.fx.util.Action;
import de.mpg.biochem.mars.fx.util.ActionUtils;
import de.mpg.biochem.mars.fx.util.MarsJFXMasonryPane;
import de.mpg.biochem.mars.molecule.AbstractJsonConvertibleRecord;
import javafx.application.Platform;
import javafx.beans.value.ChangeListener;
import javafx.beans.value.ObservableValue;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.event.EventHandler;
import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.control.ButtonBase;
import javafx.scene.control.ButtonType;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.ToolBar;
import javafx.scene.input.DragEvent;
import javafx.scene.input.Dragboard;
import javafx.scene.input.TransferMode;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;

public abstract class AbstractDashboard<W extends MarsDashboardWidget> extends
	AbstractJsonConvertibleRecord implements MarsDashboard<W>
{

	@Parameter
	protected MarsDashboardWidgetService marsDashboardWidgetService;

	@Parameter
	protected LogService log;

	@Parameter
	protected ObjectService objectService;

	private BorderPane borderPane;

	private ScrollPane scrollPane;
	private MarsJFXMasonryPane widgetPane;
	private ToolBar toolbar;

	private final int MAX_THREADS = 1;

	private final List<WidgetRunnable> activeWidgets = Collections
		.synchronizedList(new ArrayList<>());

	private final ExecutorService executor = Executors.newFixedThreadPool(
		MAX_THREADS, runnable -> {
			Thread t = new Thread(runnable);
			t.setDaemon(true);
			return t;
		});

	protected ObservableList<W> widgets = FXCollections.observableArrayList();

	public AbstractDashboard(final Context context) {
		super();
		context.inject(this);

		borderPane = new BorderPane();

		Action removeAllWidgets = new Action("Remove all", null, BOMB, e -> {

			widgets.stream().filter(widget -> widget.isRunning()).forEach(
				widget -> stopWidget(widget));

			RoverConfirmationDialog alert = new RoverConfirmationDialog(getNode()
				.getScene().getWindow(),
				"Are you sure you want to remove all widgets?");

			Optional<ButtonType> result = alert.showAndWait();
			if (result.get() == ButtonType.OK) {
				widgets.clear();
				widgetPane.getChildren().clear();
				getNode().fireEvent(new DashboardChangedEvent());
			}
		});

		Action stopAllWidgets = new Action("Stop all", null, STOP, e -> widgets
			.stream().filter(widget -> widget.isRunning()).forEach(
				widget -> stopWidget(widget)));

		Action reloadWidgets = new Action("Reload", null, REFRESH, e -> {
			// executor.shutdownNow();
			widgets.stream().filter(widget -> !widget.isRunning()).forEach(
				widget -> runWidget(widget));
		});

		toolbar = new ToolBar();

		// horizontal spacer
		Region spacer = new Region();
		HBox.setHgrow(spacer, Priority.ALWAYS);
		toolbar.getItems().add(spacer);

		toolbar.getItems().addAll(ActionUtils.createToolBarButton(removeAllWidgets),
			ActionUtils.createToolBarButton(stopAllWidgets), ActionUtils
				.createToolBarButton(reloadWidgets));

		borderPane.setTop(toolbar);

		widgetPane = new MarsJFXMasonryPane();
		widgetPane.setLayoutMode(MarsJFXMasonryPane.LayoutMode.BIN_PACKING);
		widgetPane.setLimitRow(100000);
		widgetPane.setCellWidth(50);
		widgetPane.setCellHeight(50);
		widgetPane.setPadding(new Insets(10, 10, 10, 10));

		widgetPane.layoutBoundsProperty().addListener(new ChangeListener<Object>() {

			@Override
			public void changed(ObservableValue<? extends Object> observable,
				Object oldValue, Object newValue)
			{
				int hCells = (int) (getWidgetPane().getWidth() / getWidgetPane()
					.getCellWidth());
				double containerWidth = hCells * getWidgetPane().getCellWidth();

				boolean outOfBoundsWidget = widgets.stream().filter(widget -> widget
					.getWidth() > getWidgetPane().getWidth()).findFirst().isPresent();

				if (outOfBoundsWidget) {
					widgets.stream().filter(widget -> widget.getWidth() > containerWidth)
						.forEach(widget -> widget.setWidth(containerWidth));

					// getWidgetPane().clearLayout();
					// getWidgetPane().layout();
				}
			}
		});

		scrollPane = new ScrollPane();
		scrollPane.setContent(widgetPane);
		scrollPane.setFitToWidth(true);
		borderPane.setCenter(scrollPane);

		borderPane.setOnDragOver(new EventHandler<DragEvent>() {

			@Override
			public void handle(DragEvent event) {
				if (event.getGestureSource() != borderPane && event.getDragboard()
					.hasFiles())
				{
					event.acceptTransferModes(TransferMode.COPY);
				}
				event.consume();
			}
		});

		borderPane.setOnDragDropped(new EventHandler<DragEvent>() {

			@Override
			public void handle(DragEvent event) {
				Dragboard db = event.getDragboard();
				boolean success = false;
				if (db.hasFiles() && db.getFiles().get(0).getName().endsWith(
					".rover"))
				{
					success = importFromRoverFile(db.getFiles().get(0));
				}
				/* let the source know whether the string was successfully 
				 * transferred and used */
				event.setDropCompleted(success);
				event.consume();
			}
		});
	}

	public void runWidget(MarsDashboardWidget widget) {
		executor.execute(new WidgetRunnable(widget));
	}

	public void stopWidget(MarsDashboardWidget widget) {
		activeWidgets.stream().filter(wr -> wr.getWidget().equals(widget))
			.findFirst().ifPresent(activeWidget -> activeWidget.stop());
	}

	public Node getNode() {
		return borderPane;
	}

	public MarsJFXMasonryPane getWidgetPane() {
		return widgetPane;
	}

	public ObservableList<W> getWidgets() {
		return widgets;
	}

	public void addWidget(W widget) {
		widgets.add(widget);
		widgetPane.getChildren().add(widget.getNode());
		scrollPane.layout();
		getNode().fireEvent(new DashboardChangedEvent());
	}

	/** Stops and removes all widgets, before those of a rover file are added. */
	public void removeAllWidgets() {
		widgets.stream().filter(widget -> widget.isRunning()).forEach(
			widget -> stopWidget(widget));
		widgets.clear();
		widgetPane.getChildren().clear();
	}

	public void removeWidget(W widget) {
		widgets.remove(widget);
		widgetPane.getChildren().remove(widget.getNode());
		getNode().fireEvent(new DashboardChangedEvent());
	}

	public ButtonBase createWidgetButton(String widgetName) {
		// HACK to get the Icon for the toolbar before any widgets have been added
		// to
		// the Dashboard...
		// We create a dummy widget just to get the Icon but never use it.
		// What is the workaround - can't seem to use a static method because that
		// couldn't be in the interface.
		MarsDashboardWidget dummyWidgetForIcon = marsDashboardWidgetService
			.createWidget(widgetName);

		ButtonBase widgetButton = ActionUtils.createToolBarButton(dummyWidgetForIcon
			.getLabel(), dummyWidgetForIcon.getIcon(), e -> {
				W widget = createWidget(widgetName);
				addWidget(widget);
				if (widget.isRunWhenAdded()) runWidget(widget);
			}, null);

		return widgetButton;
	}

	protected void discoverWidgets() {
		if (marsDashboardWidgetService == null) return;

		Set<String> discoveredWidgets = getWidgetNames();

		ArrayList<Node> widgetButtons = new ArrayList<Node>();

		// Add all the expected widgets in the order defined by widgetToolbarOrder
		getWidgetToolbarOrder().stream().filter(widgetName -> discoveredWidgets
			.contains(widgetName)).forEach(widgetName -> widgetButtons.add(
				createWidgetButton(widgetName)));

		// Now add any newly discovered widgets besides the default set
		discoveredWidgets.stream().filter(widgetName -> !getWidgetToolbarOrder()
			.contains(widgetName)).forEach(widgetName -> widgetButtons.add(
				createWidgetButton(widgetName)));

		toolbar.getItems().addAll(0, widgetButtons);
	}

	@Override
	protected void createIOMaps() {

		setJsonField("widgets", jGenerator -> {
			jGenerator.writeArrayFieldStart("widgets");
			for (MarsDashboardWidget widget : widgets) {
				jGenerator.writeStartObject();
				jGenerator.writeStringField("name", widget.getName());
				jGenerator.writeFieldName("settings");
				widget.toJSON(jGenerator);
				jGenerator.writeEndObject();
			}
			jGenerator.writeEndArray();
		}, jParser -> {
			removeAllWidgets();
			while (jParser.nextToken() != JsonToken.END_ARRAY) {
				while (jParser.nextToken() != JsonToken.END_OBJECT) {
					W widget = null;

					if ("name".equals(jParser.getCurrentName())) {
						jParser.nextToken();
						widget = createSavedWidget(jParser.getText());
						if (widget != null) addWidget(widget);
					}

					jParser.nextToken();

					if ("settings".equals(jParser.getCurrentName())) {
						jParser.nextToken();
						if (widget != null) widget.fromJSON(jParser);
						else jParser.skipChildren();
					}
				}
			}
		});

		/*
		 * 
		 * The fields below are needed for backwards compatibility.
		 * 
		 * Please remove for a future release.
		 * 
		 */

		setJsonField("Widgets", null, jParser -> {
			removeAllWidgets();
			while (jParser.nextToken() != JsonToken.END_ARRAY) {
				while (jParser.nextToken() != JsonToken.END_OBJECT) {
					W widget = null;

					if ("Name".equals(jParser.getCurrentName())) {
						jParser.nextToken();
						widget = createSavedWidget(jParser.getText());
						if (widget != null) addWidget(widget);
					}

					jParser.nextToken();

					if ("Settings".equals(jParser.getCurrentName())) {
						jParser.nextToken();
						if (widget != null) widget.fromJSON(jParser);
						else jParser.skipChildren();
					}
				}
			}
		});
	}

	/**
	 * Creates a widget of an archive or rover file.
	 *
	 * @return null if there is no such widget, so the others can still be loaded.
	 */
	private W createSavedWidget(final String widgetName) {
		if (getWidgetNames().contains(widgetName)) return createWidget(widgetName);
		// The chart types of earlier versions, which all had a script.
		if (widgetName.matches(".*(CategoryChart|Histogram|XYChart|BubbleChart)Widget"))
			return createWidget(getScriptWidgetName());
		log.warn("This version of Mars has no " + widgetName + ". It was left out.");
		return null;
	}

	/** Adds a widget with a Python script and runs it. */
	public void addScriptWidget(final String script) {
		final W widget = createWidget(getScriptWidgetName());
		((AbstractScriptableWidget) widget).setScript(WidgetLanguage.PYTHON,
			script);
		addWidget(widget);
		runWidget(widget);
	}

	/** The name of the widget for scripts. */
	protected abstract String getScriptWidgetName();

	public abstract W createWidget(String widgetName);

	public abstract ArrayList<String> getWidgetToolbarOrder();

	public abstract Set<String> getWidgetNames();

	public abstract boolean importFromRoverFile(File roverFile);

	class WidgetRunnable implements Runnable {

		private final MarsDashboardWidget runnable;

		private Thread thread;
		private AtomicBoolean canceled = new AtomicBoolean(false);

		public WidgetRunnable(MarsDashboardWidget runnable) {
			this.runnable = runnable;
			runnable.setRunning(true);
			runnable.spin();
			activeWidgets.add(this);
		}

		@Override
		public void run() {
			synchronized (this) {
				if (canceled.get()) return;
				thread = Thread.currentThread();
				// Of a widget that was stopped before.
				Thread.interrupted();
			}
			try {
				runnable.run();
			}
			catch (RuntimeException e) {
				log.error("The widget " + runnable.getName() + " failed", e);
			}
			finally {
				// So stop doesn't interrupt the next widget.
				synchronized (this) {
					thread = null;
				}
			}
			// A widget that was stopped can already be running again.
			if (canceled.get()) return;
			activeWidgets.remove(this);
			runnable.setRunning(false);
			Platform.runLater(() -> {
				if (!runnable.isRunning()) runnable.stopSpinning();
			});
		}

		public MarsDashboardWidget getWidget() {
			return runnable;
		}

		public void stop() {
			synchronized (this) {
				canceled.set(true);
				if (thread != null) thread.interrupt();
			}
			activeWidgets.remove(this);
			runnable.stopSpinning();
			runnable.setRunning(false);
		}
	}
}
