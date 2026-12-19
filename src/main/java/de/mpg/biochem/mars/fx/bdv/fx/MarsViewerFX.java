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

import java.nio.IntBuffer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

import net.imglib2.realtransform.AffineTransform3D;

import org.kordamp.ikonli.material.Material;
import org.scijava.ui.behaviour.Behaviour;
import org.scijava.ui.behaviour.ClickBehaviour;
import org.scijava.ui.behaviour.DragBehaviour;
import org.scijava.ui.behaviour.ScrollBehaviour;
import org.scijava.ui.behaviour.io.InputTriggerConfig;
import org.scijava.ui.behaviour.util.Behaviours;

import bdv.TransformEventHandler2D;
import bdv.TransformState;
import bdv.cache.CacheControl;
import bdv.tools.brightness.ConverterSetup;
import bdv.viewer.ConverterSetups;
import bdv.viewer.DisplayMode;
import bdv.viewer.Interpolation;
import bdv.viewer.Source;
import bdv.viewer.SourceAndConverter;
import bdv.viewer.SynchronizedViewerState;
import bdv.viewer.BasicViewerState;
import bdv.viewer.ViewerOptions;
import bdv.viewer.ViewerStateChange;
import bdv.viewer.render.MultiResolutionRenderer;
import bdv.viewer.render.PainterThread;
import bdv.viewer.render.RenderTarget;
import de.mpg.biochem.mars.fx.bdv.LutColorConverter;
import de.mpg.biochem.mars.fx.bdv.MarsBdvFrame;
import de.mpg.biochem.mars.fx.bdv.MarsBdvSources;
import de.mpg.biochem.mars.fx.util.ActionUtils;
import de.mpg.biochem.mars.fx.util.FijiLuts;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Slider;
import javafx.scene.control.Tooltip;
import javafx.scene.image.ImageView;
import javafx.scene.image.PixelBuffer;
import javafx.scene.image.PixelFormat;
import javafx.scene.image.WritableImage;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.input.ScrollEvent;
import javafx.scene.layout.Background;
import javafx.scene.layout.BackgroundFill;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.CornerRadii;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.shape.Rectangle;
import javafx.stage.Window;

/**
 * A native JavaFX BigDataViewer display. It reuses bdv-core's rendering
 * engine unchanged — {@link SynchronizedViewerState}, {@link PainterThread},
 * {@link MultiResolutionRenderer} with BDV's default options, BDV's
 * converters and {@link TransformEventHandler2D} for navigation — and only
 * replaces the Swing display with an {@link ImageView} backed by a
 * {@link PixelBuffer}.
 * <p>
 * Navigation follows a 2D BigDataViewer window, except that dragging with any
 * mouse button pans and nothing rotates: scroll zooms (shift faster, ctrl
 * slower), as do the up and down keys, left and right (shift 10 at a time) and
 * {@code M}/{@code N} (or {@code ]}/{@code [}) step through timepoints and
 * {@code I} steps through the interpolations.
 * <p>
 * Call {@link #dispose()} when the viewer is no longer needed to stop its
 * threads.
 */
public class MarsViewerFX extends BorderPane {

	private static final int MAX_CACHED_DISPLAY_IMAGES = 8;
	private static final int FAST_TIME_STEP = 10;
	private static final String INFO_STYLE =
		"-fx-text-fill: white; -fx-background-color: rgba(0,0,0,0.45); -fx-padding: 1 6 1 6; -fx-font-family: monospace;";

	/** How values between the pixels of the sources are calculated. */
	public enum InterpolationMode {
			/** Every pixel is shown as a square of uniform value. */
			NONE,
			/** BDV's linear interpolation along all axes. */
			LINEAR,
			/** Smooth cubic interpolation in X and Y. */
			BICUBIC
	}

	private final ViewerOptions.Values options;

	private final SynchronizedViewerState state;
	private final ConverterSetups converterSetups;
	private final CacheControl.CacheControls cacheControls;
	private final PainterThread painterThread;
	// PainterThread only holds a weak reference to its Paintable and silently
	// exits once that is garbage collected, so this field must keep it alive.
	private final PainterThread.Paintable paintable = this::paint;
	private final ExecutorService renderingExecutorService;
	private final MultiResolutionRenderer renderer;
	private final RenderResultBuffer<ArgbRenderResult> renderResultBuffer;
	private final TransformEventHandler2D transformEventHandler;
	private final Map<String, Behaviour> behaviours = new HashMap<>();
	private final List<Consumer<SourceAndConverter<?>>> lutListeners =
		new CopyOnWriteArrayList<>();

	private final Pane canvasPane;
	private final ImageView imageView;
	private final Slider timeSlider;
	private final Label timeLabel;
	private final HBox timeBar;
	private final Label statsLabel;
	private final Label messageLabel;

	// Text over the image, as in a BigDataViewer window.
	private final Label timepointLabel = infoLabel();
	private final Label positionLabel = infoLabel();
	private boolean mouseInside = false;

	// Render-pixel size of the canvas, read by the painter thread.
	private volatile int canvasWidth;
	private volatile int canvasHeight;

	// Used in place of linear interpolation, see BicubicSource.
	private volatile boolean bicubic = false;
	private final List<Runnable> interpolationListeners =
		new CopyOnWriteArrayList<>();

	private volatile boolean rendering = true;
	private volatile boolean disposed = false;
	private boolean renderAtPhysicalPixels = false;
	private double outputScale = 1;
	private boolean fullViewPending = false;

	private final AtomicBoolean displayRefreshPending = new AtomicBoolean();
	private final Map<Long, DisplayImage> displayImages = new LinkedHashMap<Long, DisplayImage>(16, 0.75f, true) {

		private static final long serialVersionUID = 1L;

		@Override
		protected boolean removeEldestEntry(Map.Entry<Long, DisplayImage> eldest) {
			return size() > MAX_CACHED_DISPLAY_IMAGES;
		}
	};

	private int nextSetupId = 0;

	// Render timing, written by the painter thread.
	private volatile double lastPaintMillis;
	private volatile double fullResolutionPaintMillis = Double.NaN;
	private volatile double lastSubmittedScaleFactor;

	// Drag in progress and last mouse position in render pixels.
	private DragBehaviour activeDrag;
	private int mouseX, mouseY;
	private boolean updatingTimeSlider = false;

	public MarsViewerFX() {
		options = ViewerOptions.options().values;

		state = new SynchronizedViewerState(new BasicViewerState());
		state.setAccumulateProjectorFactory(options.getAccumulateProjectorFactory());
		state.setInterpolation(Interpolation.NEARESTNEIGHBOR);
		state.setDisplayMode(DisplayMode.FUSED);

		converterSetups = new ConverterSetups(state);
		cacheControls = new CacheControl.CacheControls();
		renderResultBuffer = new RenderResultBuffer<>(ArgbRenderResult::new);

		painterThread = new PainterThread(new ThreadGroup("MarsViewerFX"),
			"MarsViewerFX painter", paintable);
		painterThread.setDaemon(true);

		renderingExecutorService = new ForkJoinPool(options
			.getNumRenderingThreads());
		renderer = new MultiResolutionRenderer(new FxRenderTarget(),
			painterThread, options.getScreenScales(), options.getTargetRenderNanos(),
			options.getNumRenderingThreads(), renderingExecutorService, options
				.isUseVolatileIfAvailable(), cacheControls);

		transformEventHandler = new TransformEventHandler2D(TransformState.from(
			state::getViewerTransform, state::setViewerTransform));
		transformEventHandler.install(new Behaviours(new InputTriggerConfig(),
			"bdv")
		{

			@Override
			public void behaviour(final Behaviour behaviour, final String name,
				final String... defaultTriggers)
			{
				behaviours.put(name, behaviour);
			}
		});

		// Display
		imageView = new ImageView();
		imageView.setSmooth(false);
		imageView.setPreserveRatio(false);
		imageView.setManaged(false);

		canvasPane = new Pane(imageView);
		canvasPane.setMinSize(0, 0);
		canvasPane.setPrefSize(400, 300);
		canvasPane.setBackground(new Background(new BackgroundFill(Color.BLACK,
			CornerRadii.EMPTY, Insets.EMPTY)));
		final Rectangle clip = new Rectangle();
		clip.widthProperty().bind(canvasPane.widthProperty());
		clip.heightProperty().bind(canvasPane.heightProperty());
		canvasPane.setClip(clip);
		canvasPane.setFocusTraversable(true);
		canvasPane.widthProperty().addListener((ob, o, n) -> canvasResized());
		canvasPane.heightProperty().addListener((ob, o, n) -> canvasResized());
		canvasPane.sceneProperty().addListener((ob, o, scene) -> {
			if (scene != null) scene.windowProperty().addListener((ob2, o2,
				window) -> watchRenderScale(window));
			if (scene != null) watchRenderScale(scene.getWindow());
		});

		statsLabel = new Label();
		statsLabel.setManaged(false);
		statsLabel.setStyle(
			"-fx-text-fill: white; -fx-background-color: rgba(0,0,0,0.6); -fx-padding: 2 6 2 6; -fx-font-size: 0.85em;");
		statsLabel.relocate(6, 6);
		canvasPane.getChildren().add(statsLabel);

		messageLabel = new Label();
		messageLabel.setMouseTransparent(true);
		messageLabel.setVisible(false);
		messageLabel.setWrapText(true);
		messageLabel.setStyle("-fx-text-fill: #cccccc; -fx-font-size: 1.1em;");

		installInputHandlers();
		final VBox positionBox = new VBox(2, timepointLabel, positionLabel);
		positionBox.setAlignment(Pos.TOP_RIGHT);
		positionBox.setMouseTransparent(true);
		positionBox.setMaxSize(Region.USE_PREF_SIZE, Region.USE_PREF_SIZE);
		final Insets infoMargin = new Insets(6);
		final StackPane viewPane = new StackPane(canvasPane, positionBox, messageLabel);
		StackPane.setAlignment(positionBox, Pos.TOP_RIGHT);
		StackPane.setMargin(positionBox, infoMargin);
		setCenter(viewPane);

		// Time bar
		timeSlider = new Slider(0, 0, 0);
		timeSlider.setBlockIncrement(1);
		timeSlider.setMajorTickUnit(1);
		timeSlider.setMinorTickCount(0);
		timeSlider.setSnapToTicks(true);
		timeSlider.setFocusTraversable(false);
		HBox.setHgrow(timeSlider, Priority.ALWAYS);
		timeSlider.valueProperty().addListener((ob, o, n) -> {
			if (updatingTimeSlider) return;
			final int t = (int) Math.round(n.doubleValue());
			if (t != state.getCurrentTimepoint()) state.setCurrentTimepoint(t);
		});

		timeLabel = new Label();
		timeLabel.setMinWidth(80);

		final Button fullViewButton = new Button();
		fullViewButton.setGraphic(ActionUtils.icon(Material.ZOOM_OUT_MAP, "1.1em"));
		fullViewButton.setTooltip(new Tooltip("Full view"));
		fullViewButton.setFocusTraversable(false);
		fullViewButton.setOnAction(e -> setFullView());

		timeBar = new HBox(6, timeSlider, timeLabel, fullViewButton);
		timeBar.setAlignment(Pos.CENTER_LEFT);
		timeBar.setPadding(new Insets(4, 6, 4, 6));
		setBottom(timeBar);

		state.changeListeners().add(this::viewerStateChanged);
		converterSetups.listeners().add(setup -> requestRepaint());

		updateTimeControls();
		updateTimepointLabel();
		updatePositionLabel();
		painterThread.start();
	}

	private static Label infoLabel() {
		final Label label = new Label();
		label.setMouseTransparent(true);
		label.setStyle(INFO_STYLE);
		return label;
	}

	// ---------------------------------------------------------------------
	// Sources

	/**
	 * Replaces the sources shown with {@code sources}, wrapped with converters
	 * exactly as {@code BdvFunctions.show} does. May be called from any thread.
	 *
	 * @param sources the sources to show.
	 * @param numTimepoints number of timepoints.
	 */
	public void setSources(final List<? extends Source<?>> sources,
		final int numTimepoints)
	{
		final List<SourceAndConverter<?>> socs = new ArrayList<>();
		state.clearSources();
		for (Source<?> source : sources) {
			if (source == null) continue;
			final MarsBdvSources.SourceAndConverterSetup sc = MarsBdvSources
				.createSourceAndConverter(new BicubicSource<>(source,
					() -> bicubic), nextSetupId++);
			converterSetups.put(sc.sourceAndConverter, sc.converterSetup);
			socs.add(sc.sourceAndConverter);
		}
		state.addSources(socs);
		state.setSourcesActive(socs, true);
		if (!socs.isEmpty()) state.setCurrentSource(socs.get(0));
		state.setNumTimepoints(Math.max(1, numTimepoints));
		if (state.getCurrentTimepoint() >= numTimepoints) state
			.setCurrentTimepoint(0);
		Platform.runLater(this::updateTimeControls);
	}

	/**
	 * Shows a message centred over the image, or hides it if {@code message} is
	 * null. May be called from any thread.
	 */
	public void setMessage(final String message) {
		if (!Platform.isFxApplicationThread()) {
			Platform.runLater(() -> setMessage(message));
			return;
		}
		messageLabel.setText(message == null ? "" : message);
		messageLabel.setVisible(message != null);
	}

	/** Removes all sources. */
	public void clearSources() {
		state.clearSources();
		Platform.runLater(this::updateTimeControls);
	}

	/**
	 * Sets the display range of all sources from the histogram of the current
	 * source, as the BigDataViewer window does when it opens.
	 */
	public void initBrightness() {
		MarsBdvFrame.initBrightness(0.001, 0.999, state, converterSetups);
	}

	/** Shows the whole current source, centred, once the viewer has a size. */
	public void setFullView() {
		if (!Platform.isFxApplicationThread()) {
			Platform.runLater(this::setFullView);
			return;
		}
		if (canvasWidth <= 0 || canvasHeight <= 0) {
			fullViewPending = true;
			return;
		}
		fullViewPending = false;
		state.setViewerTransform(MarsBdvFrame.initTransform(canvasWidth,
			canvasHeight, false, state));
	}

	public SynchronizedViewerState state() {
		return state;
	}

	public ConverterSetups getConverterSetups() {
		return converterSetups;
	}

	/** True if the source can be shown with a LUT. */
	public boolean supportsLut(final SourceAndConverter<?> soc) {
		return soc.getConverter() instanceof LutColorConverter;
	}

	/** Name of the LUT a source is shown with, or null if it uses a colour. */
	public String getLutName(final SourceAndConverter<?> soc) {
		final LutColorConverter.Lut lut = getLut(soc);
		return lut == null ? null : lut.name;
	}

	/** The LUT a source is shown with, or null if it uses a colour. */
	public LutColorConverter.Lut getLut(final SourceAndConverter<?> soc) {
		return supportsLut(soc) ? ((LutColorConverter<?>) soc.getConverter())
			.getLut() : null;
	}

	/**
	 * Shows a source with one of Fiji's LUTs, or with its colour if
	 * {@code name} is null or there is no such LUT. May be called from any
	 * thread.
	 *
	 * @param soc the source.
	 * @param name LUT name, see {@link FijiLuts#names()}.
	 */
	public void setLut(final SourceAndConverter<?> soc, final String name) {
		if (!supportsLut(soc) || Objects.equals(name, getLutName(soc))) return;
		final int[] colors = FijiLuts.load(name);
		((LutColorConverter<?>) soc.getConverter()).setLut(colors == null ? null
			: new LutColorConverter.Lut(name, colors));
		lutListeners.forEach(listener -> listener.accept(soc));
		requestRepaint();
	}

	/** Adds a listener that is called when the LUT of a source changes. */
	public void addLutListener(final Consumer<SourceAndConverter<?>> listener) {
		lutListeners.add(listener);
	}

	/** The converter setup of each source, in source order. */
	public List<ConverterSetup> getConverterSetupList() {
		final List<ConverterSetup> setups = new ArrayList<>();
		for (SourceAndConverter<?> soc : state.getSources())
			setups.add(converterSetups.getConverterSetup(soc));
		return setups;
	}

	// ---------------------------------------------------------------------
	// Rendering control

	/**
	 * Pauses or resumes rendering, for example while the viewer's tab is not
	 * shown. Repaints on resume.
	 */
	public void setRendering(final boolean rendering) {
		this.rendering = rendering;
		if (rendering) requestRepaint();
	}

	public boolean isRendering() {
		return rendering;
	}

	/**
	 * Render at physical pixels on HiDPI screens (sharper, but about four
	 * times the pixels on a 2x display) instead of logical pixels (default).
	 */
	public void setRenderAtPhysicalPixels(final boolean physical) {
		this.renderAtPhysicalPixels = physical;
		canvasResized();
	}

	public boolean isRenderAtPhysicalPixels() {
		return renderAtPhysicalPixels;
	}

	/** Shows or hides the render timing readout in the top left corner. */
	public void setShowRenderStats(final boolean show) {
		statsLabel.setVisible(show);
	}

	public boolean isShowRenderStats() {
		return statsLabel.isVisible();
	}

	/** Adds a control to the end of the bottom bar. */
	public void addToolBarNode(final Node node) {
		timeBar.getChildren().add(node);
	}

	public void requestRepaint() {
		if (!disposed) renderer.requestRepaint();
	}

	/** Stops the painter and rendering threads. The viewer can't be reused. */
	public void dispose() {
		if (disposed) return;
		disposed = true;
		rendering = false;
		painterThread.interrupt();
		renderer.kill();
		renderingExecutorService.shutdown();
		state.clearSources();
		renderResultBuffer.clear();
		Platform.runLater(() -> {
			imageView.setImage(null);
			displayImages.clear();
		});
	}

	// Called on the painter thread.
	private void paint() {
		if (!rendering || disposed) return;
		if (canvasWidth <= 0 || canvasHeight <= 0) return;

		final long start = System.nanoTime();
		final boolean repaint;
		try {
			repaint = renderer.paint(state);
		}
		catch (RuntimeException e) {
			// The renderer is stopped while it may still be painting.
			if (disposed) return;
			throw e;
		}
		final double millis = (System.nanoTime() - start) / 1e6;

		if (repaint) {
			lastPaintMillis = millis;
			if (lastSubmittedScaleFactor == 1.0) fullResolutionPaintMillis = millis;
			scheduleDisplayRefresh();
		}
	}

	private void scheduleDisplayRefresh() {
		if (displayRefreshPending.compareAndSet(false, true)) Platform.runLater(
			this::refreshDisplay);
	}

	// Called on the FX thread: shows the newest render result.
	private void refreshDisplay() {
		displayRefreshPending.set(false);
		if (disposed) return;

		final ArgbRenderResult result = renderResultBuffer.getReadableBuffer();
		if (result == null) return;

		final int w;
		final int h;
		final double scaleFactor;
		final DisplayImage display;
		synchronized (result) {
			w = result.getWidth();
			h = result.getHeight();
			if (w <= 0 || h <= 0) return;
			scaleFactor = result.getScaleFactor();
			display = getDisplayImage(w, h);
			display.pixelBuffer.updateBuffer(pb -> {
				result.copyTo(display.pixels);
				return null;
			});
		}

		if (imageView.getImage() != display.image) imageView.setImage(display
			.image);

		// Same as BufferedImageOverlayRenderer: a lower resolution result is
		// scaled up (nearest neighbour) to fill the canvas.
		final double drawWidth = Math.max(canvasWidth, (int) (w / scaleFactor +
			0.5));
		final double drawHeight = Math.max(canvasHeight, (int) (h / scaleFactor +
			0.5));
		imageView.setFitWidth(drawWidth / outputScale);
		imageView.setFitHeight(drawHeight / outputScale);

		if (statsLabel.isVisible()) statsLabel.setText(String.format(
			"%d×%d @ %.2f · %.1f ms · full res %.1f ms", w, h, scaleFactor,
			lastPaintMillis, fullResolutionPaintMillis));
		updatePositionLabel();
	}

	private DisplayImage getDisplayImage(final int w, final int h) {
		final long key = ((long) w << 32) | (h & 0xffffffffL);
		DisplayImage display = displayImages.get(key);
		if (display == null) {
			display = new DisplayImage(w, h);
			displayImages.put(key, display);
		}
		return display;
	}

	private static final class DisplayImage {

		final int[] pixels;
		final PixelBuffer<IntBuffer> pixelBuffer;
		final WritableImage image;

		DisplayImage(final int w, final int h) {
			pixels = new int[w * h];
			pixelBuffer = new PixelBuffer<>(w, h, IntBuffer.wrap(pixels), PixelFormat
				.getIntArgbPreInstance());
			image = new WritableImage(pixelBuffer);
		}
	}

	private final class FxRenderTarget implements
		RenderTarget<ArgbRenderResult>
	{

		@Override
		public ArgbRenderResult getReusableRenderResult() {
			return renderResultBuffer.getWritableBuffer();
		}

		@Override
		public ArgbRenderResult createRenderResult() {
			return new ArgbRenderResult();
		}

		@Override
		public void setRenderResult(final ArgbRenderResult renderResult) {
			lastSubmittedScaleFactor = renderResult.getScaleFactor();
			renderResultBuffer.doneWriting(renderResult);
		}

		@Override
		public int getWidth() {
			return canvasWidth;
		}

		@Override
		public int getHeight() {
			return canvasHeight;
		}
	}

	// ---------------------------------------------------------------------
	// Text over the image

	private void updateTimepointLabel() {
		timepointLabel.setVisible(state.getCurrentSource() != null);
	}

	private void updatePositionLabel() {
		final boolean show = mouseInside && state.getCurrentSource() != null;
		positionLabel.setVisible(show);
		if (!show) return;
		final double[] position = mousePosition();
		positionLabel.setText(String.format(Locale.US, "%6.1f, %6.1f", position[0],
			position[1]));
	}

	/** Global coordinates of the mouse. */
	private double[] mousePosition() {
		final double[] position = new double[3];
		state.getViewerTransform().applyInverse(position, new double[] { mouseX,
			mouseY, 0 });
		return position;
	}

	// ---------------------------------------------------------------------
	// Size

	private void watchRenderScale(final Window window) {
		if (window == null) return;
		window.renderScaleXProperty().addListener((ob, o, n) -> canvasResized());
		canvasResized();
	}

	private void canvasResized() {
		outputScale = 1;
		if (renderAtPhysicalPixels && getScene() != null && getScene()
			.getWindow() != null) outputScale = getScene().getWindow()
				.getRenderScaleX();

		final int w = (int) Math.round(canvasPane.getWidth() * outputScale);
		final int h = (int) Math.round(canvasPane.getHeight() * outputScale);
		if (w == canvasWidth && h == canvasHeight) return;
		if (w <= 0 || h <= 0) return;

		final boolean firstSize = canvasWidth <= 0 || canvasHeight <= 0;
		canvasWidth = w;
		canvasHeight = h;
		transformEventHandler.setCanvasSize(w, h, !firstSize);

		if (fullViewPending) setFullView();
		requestRepaint();
	}

	// ---------------------------------------------------------------------
	// Input

	private void installInputHandlers() {
		canvasPane.addEventHandler(MouseEvent.MOUSE_MOVED, this::updateMouse);

		canvasPane.addEventHandler(MouseEvent.MOUSE_EXITED, e -> {
			mouseInside = false;
			updatePositionLabel();
		});

		canvasPane.addEventHandler(MouseEvent.MOUSE_PRESSED, e -> {
			canvasPane.requestFocus();
			updateMouse(e);
			if (activeDrag != null) return;
			if (e.getButton() != MouseButton.PRIMARY && e
				.getButton() != MouseButton.SECONDARY && e
					.getButton() != MouseButton.MIDDLE) return;
			final Behaviour b = behaviours.get(
				TransformEventHandler2D.DRAG_TRANSLATE);
			if (b instanceof DragBehaviour) {
				activeDrag = (DragBehaviour) b;
				activeDrag.init(mouseX, mouseY);
			}
			e.consume();
		});

		canvasPane.addEventHandler(MouseEvent.MOUSE_DRAGGED, e -> {
			updateMouse(e);
			if (activeDrag != null) activeDrag.drag(mouseX, mouseY);
			e.consume();
		});

		canvasPane.addEventHandler(MouseEvent.MOUSE_RELEASED, e -> {
			updateMouse(e);
			if (activeDrag != null) {
				activeDrag.end(mouseX, mouseY);
				activeDrag = null;
			}
			e.consume();
		});

		canvasPane.addEventHandler(ScrollEvent.SCROLL, e -> {
			updateMouse(e.getX(), e.getY());
			final String name;
			if (e.isShiftDown() && !e.isControlDown()) name =
				TransformEventHandler2D.ZOOM_FAST;
			else if (e.isControlDown() && !e.isShiftDown()) name =
				TransformEventHandler2D.ZOOM_SLOW;
			else name = TransformEventHandler2D.ZOOM_NORMAL;

			// JavaFX turns shift + vertical scroll into horizontal scroll on some
			// platforms.
			double delta = e.getDeltaY();
			double multiplier = e.getMultiplierY();
			if (delta == 0) {
				delta = e.getDeltaX();
				multiplier = e.getMultiplierX();
			}
			if (delta == 0) return;
			// AWT wheel rotation: one notch = 1, positive when scrolling down.
			final double wheelRotation = -delta / (multiplier > 0 ? multiplier
				: 40);

			final Behaviour b = behaviours.get(name);
			if (b instanceof ScrollBehaviour) ((ScrollBehaviour) b).scroll(
				wheelRotation, false, mouseX, mouseY);
			e.consume();
		});

		canvasPane.addEventHandler(KeyEvent.KEY_PRESSED, e -> {
			if (handleKey(e)) e.consume();
		});
	}

	private boolean handleKey(final KeyEvent e) {
		final KeyCode code = e.getCode();
		final boolean shift = e.isShiftDown();
		final boolean ctrl = e.isControlDown();

		switch (code) {
			case UP:
				return click(shift ? TransformEventHandler2D.KEY_ZOOM_IN_FAST : ctrl
					? TransformEventHandler2D.KEY_ZOOM_IN_SLOW
					: TransformEventHandler2D.KEY_ZOOM_IN);
			case DOWN:
				return click(shift ? TransformEventHandler2D.KEY_ZOOM_OUT_FAST : ctrl
					? TransformEventHandler2D.KEY_ZOOM_OUT_SLOW
					: TransformEventHandler2D.KEY_ZOOM_OUT);
			case LEFT:
				stepTimepoint(shift ? -FAST_TIME_STEP : -1);
				return true;
			case RIGHT:
				stepTimepoint(shift ? FAST_TIME_STEP : 1);
				return true;
			case I:
				nextInterpolation();
				return true;
			case M:
			case CLOSE_BRACKET:
				stepTimepoint(1);
				return true;
			case N:
			case OPEN_BRACKET:
				stepTimepoint(-1);
				return true;
			default:
				return false;
		}
	}

	private boolean click(final String name) {
		final Behaviour b = behaviours.get(name);
		if (!(b instanceof ClickBehaviour)) return false;
		((ClickBehaviour) b).click(mouseX, mouseY);
		return true;
	}

	private void updateMouse(final MouseEvent e) {
		updateMouse(e.getX(), e.getY());
	}

	private void updateMouse(final double x, final double y) {
		mouseX = (int) Math.round(x * outputScale);
		mouseY = (int) Math.round(y * outputScale);
		mouseInside = true;
		updatePositionLabel();
	}

	public InterpolationMode getInterpolationMode() {
		if (state.getInterpolation() == Interpolation.NEARESTNEIGHBOR)
			return InterpolationMode.NONE;
		return bicubic ? InterpolationMode.BICUBIC : InterpolationMode.LINEAR;
	}

	public void setInterpolationMode(final InterpolationMode mode) {
		if (mode == getInterpolationMode()) return;
		bicubic = mode == InterpolationMode.BICUBIC;
		state.setInterpolation(mode == InterpolationMode.NONE
			? Interpolation.NEARESTNEIGHBOR : Interpolation.NLINEAR);
		// Switching between linear and bicubic doesn't change the viewer state.
		interpolationListeners.forEach(Runnable::run);
		requestRepaint();
	}

	/** Adds a listener that is called when the interpolation mode is set. */
	public void addInterpolationListener(final Runnable listener) {
		interpolationListeners.add(listener);
	}

	/** Switches to the next interpolation: none, linear, bicubic. */
	public void nextInterpolation() {
		final InterpolationMode[] modes = InterpolationMode.values();
		setInterpolationMode(modes[(getInterpolationMode().ordinal() + 1) %
			modes.length]);
	}

	/** Moves the current timepoint by {@code step}, clamped to the range. */
	public void stepTimepoint(final int step) {
		final int t = Math.max(0, Math.min(state.getNumTimepoints() - 1, state
			.getCurrentTimepoint() + step));
		state.setCurrentTimepoint(t);
	}

	// ---------------------------------------------------------------------
	// State

	private void viewerStateChanged(final ViewerStateChange change) {
		switch (change) {
			case CURRENT_TIMEPOINT_CHANGED:
			case NUM_TIMEPOINTS_CHANGED:
				Platform.runLater(this::updateTimeControls);
				requestRepaint();
				break;
			case CURRENT_SOURCE_CHANGED:
				Platform.runLater(this::updateTimepointLabel);
				break;
			case CURRENT_GROUP_CHANGED:
			case GROUP_NAME_CHANGED:
				break;
			default:
				requestRepaint();
				break;
		}
	}

	private void updateTimeControls() {
		final int numTimepoints = state.getNumTimepoints();
		final int t = state.getCurrentTimepoint();
		updatingTimeSlider = true;
		timeSlider.setMax(Math.max(0, numTimepoints - 1));
		timeSlider.setValue(t);
		updatingTimeSlider = false;
		timeSlider.setDisable(numTimepoints <= 1);
		timepointLabel.setText("t = " + t);
		timeLabel.setText("t " + t + " / " + Math.max(0, numTimepoints - 1));
	}

	/** The current viewer transform (a copy). */
	public AffineTransform3D getViewerTransform() {
		return state.getViewerTransform();
	}
}
