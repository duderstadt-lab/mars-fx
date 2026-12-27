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
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.function.Predicate;

import net.imglib2.img.Img;
import net.imglib2.img.array.ArrayImgs;
import net.imglib2.type.numeric.integer.UnsignedShortType;
import net.imglib2.type.volatiles.VolatileUnsignedShortType;
import net.imglib2.view.Views;
import net.imglib2.Interval;
import net.imglib2.type.numeric.RealType;
import net.imglib2.type.numeric.IntegerType;
import net.imglib2.RandomAccessibleInterval;
import java.util.concurrent.atomic.AtomicLong;
import java.util.Arrays;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import net.imglib2.Volatile;
import net.imglib2.realtransform.AffineTransform3D;
import net.imglib2.util.Intervals;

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
import bdv.util.Bounds;
import bdv.util.volatiles.SharedQueue;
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
import de.mpg.biochem.mars.fx.bdv.BlockLoader;
import de.mpg.biochem.mars.fx.bdv.BlockQueue;
import de.mpg.biochem.mars.fx.bdv.ImageFilter;
import de.mpg.biochem.mars.fx.bdv.LutColorConverter;
import de.mpg.biochem.mars.fx.bdv.MarsBdvOverlay;
import de.mpg.biochem.mars.fx.bdv.MarsBdvSources;
import de.mpg.biochem.mars.fx.bdv.ViewerSetup;
import de.mpg.biochem.mars.fx.bdv.commands.BdvSourceIntervals;
import de.mpg.biochem.mars.fx.util.ActionUtils;
import de.mpg.biochem.mars.fx.util.FijiLuts;
import javafx.application.Platform;
import javafx.beans.value.ChangeListener;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Cursor;
import javafx.scene.Node;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.control.Button;
import javafx.scene.control.CheckMenuItem;
import javafx.scene.control.ContextMenu;
import javafx.scene.control.Label;
import javafx.scene.control.MenuItem;
import javafx.scene.control.RadioMenuItem;
import javafx.scene.control.SeparatorMenuItem;
import javafx.scene.control.Slider;
import javafx.scene.control.ToggleGroup;
import javafx.scene.control.Tooltip;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.image.PixelBuffer;
import javafx.scene.image.PixelFormat;
import javafx.scene.image.WritableImage;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.input.ScrollEvent;
import javafx.scene.input.ZoomEvent;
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
import javafx.scene.text.TextAlignment;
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
 * mouse button pans, as does scrolling on a trackpad, and nothing rotates: the
 * mouse wheel zooms (shift faster, ctrl slower), as do pinching on a trackpad
 * and the up and down keys, left and right (shift 10 at a time) and
 * {@code M}/{@code N} (or {@code ]}/{@code [}) step through timepoints and
 * {@code I} steps through the interpolations.
 * <p>
 * Call {@link #dispose()} when the viewer is no longer needed to stop its
 * threads.
 */
public class MarsViewerFX extends BorderPane {

	private static final int MAX_CACHED_DISPLAY_IMAGES = 8;
	private static final int FAST_TIME_STEP = 10;
	/** Speeds to choose from, in timepoints per second. */
	private static final int[] PLAY_SPEEDS = { 1, 2, 5, 10, 15, 20, 30, 45, 60 };
	private static final int DEFAULT_PLAY_SPEED = 10;
	private static final int READ_TILE = 128;
	private static final long BLOCK_TIMEOUT_NANOS = 10_000_000_000L;
	private static final double HIT_TOLERANCE = 7;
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
	private final List<Consumer<ConverterSetup>> sliderBoundsListeners =
		new CopyOnWriteArrayList<>();

	// Filters of the sources. The queue is made when the first one is used.
	private final Map<SourceAndConverter<?>, FilteredSource<?>> filteredSources =
		new ConcurrentHashMap<>();
	private final List<Consumer<SourceAndConverter<?>>> filterListeners =
		new CopyOnWriteArrayList<>();
	private SharedQueue filterQueue;
	// Loads the time point that will probably be shown next.
	private final ExecutorService preloader = new ThreadPoolExecutor(1, 1, 0,
		TimeUnit.SECONDS, new LinkedBlockingQueue<>(), r -> {
			final Thread thread = new Thread(r, "MarsViewerFX preloader");
			thread.setDaemon(true);
			return thread;
		}, new ThreadPoolExecutor.DiscardPolicy());
	private final AtomicLong preloadRequest = new AtomicLong();
	// Only used by the preloader.
	private int lastTimepoint = 0;
	private ExecutorService contrastExecutor;

	private final Pane canvasPane;
	private final ImageView imageView;
	private final Slider timeSlider;
	private final PlayRangeSlider playRangeSlider;
	private final Label timeLabel;
	private final HBox timeBar;
	private final Label statsLabel;
	private String lastStats = "";
	private final Label messageLabel;
	// Above the message if it is about an error.
	private final ImageView messageRover = new ImageView();
	private final Label messageHeading = new Label();
	private final VBox messageBox;

	// Text over the image, as in a BigDataViewer window.
	private final Label timepointLabel = infoLabel();
	private final Label positionLabel = infoLabel();
	// The raw value of the current source under the mouse, read in the
	// background since it may have to be loaded.
	private final Label valueLabel = infoLabel();
	private final ExecutorService valueReader = Executors
		.newSingleThreadExecutor(r -> {
			final Thread thread = new Thread(r, "Mars pixel value");
			thread.setDaemon(true);
			return thread;
		});
	private final AtomicLong valueRequest = new AtomicLong();
	private String valueKey;
	private final Label titleLabel = infoLabel();
	private boolean mouseInside = false;

	// Overlays, drawn at the position of the image on screen.
	private final StackPane viewPane;
	private final Canvas overlayCanvas = new Canvas();
	private final List<ViewerOverlay> overlays = new ArrayList<>();
	private final Map<MarsBdvOverlay, Java2DOverlay> java2DOverlays =
		new HashMap<>();
	private final AffineTransform3D shownTransform = new AffineTransform3D();
	private ViewerMouseTool mouseTool;
	private boolean mouseToolActive = false;
	private ViewerClickFinder clickFinder;
	private Predicate<KeyCode> keyHandler;
	// The left button was pressed while there was no mouse tool.
	private boolean pressedOnImage = false;
	private Runnable cancelRegionSelection;
	// Tells the user about the mouse tool, or null.
	private HBox toolBar;
	private boolean commandOverlaysVisible = true;

	// Render-pixel size of the canvas, read by the painter thread.
	private volatile int canvasWidth;
	private volatile int canvasHeight;

	// Used in place of linear interpolation, see BicubicSource.
	private volatile boolean bicubic = false;
	private final List<Runnable> displayListeners =
		new CopyOnWriteArrayList<>();

	private volatile boolean rendering = true;
	private volatile boolean disposed = false;
	private boolean renderAtPhysicalPixels = false;
	private double outputScale = 1;
	// Position to show once the viewer has a size.
	private Runnable pendingView;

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
	// The window this is in changes when the image is moved to its own window.
	private Window watchedWindow;
	private final ChangeListener<Window> windowListener = (ob, o,
		window) -> watchRenderScale(window);
	private final ChangeListener<Number> renderScaleListener = (ob, o,
		n) -> canvasResized();
	// Between the start and the end of scrolling on a trackpad.
	private boolean trackpadScrolling = false;
	private boolean updatingTimeSlider = false;

	// Playing the video. Only changed on the JavaFX thread.
	private final Button playButton = new Button();
	private final Tooltip playTooltip = new Tooltip();
	private final ToggleGroup playSpeeds = new ToggleGroup();
	private final CheckMenuItem playLoop = new CheckMenuItem("Loop");
	private volatile int playSpeed = DEFAULT_PLAY_SPEED;
	private volatile boolean looping = true;
	// Null to play all timepoints.
	private volatile PlayRange playRange;
	private Consumer<PlayRange> playRangeListener = range -> {};
	// Not null while playing.
	private volatile Thread player;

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
			if (o != null) o.windowProperty().removeListener(windowListener);
			if (scene != null) scene.windowProperty().addListener(windowListener);
			watchRenderScale(scene == null ? null : scene.getWindow());
		});

		statsLabel = new Label();
		statsLabel.setManaged(false);
		statsLabel.setStyle(
			"-fx-text-fill: white; -fx-background-color: rgba(0,0,0,0.6); -fx-padding: 2 6 2 6; -fx-font-size: 0.85em;");
		statsLabel.relocate(6, 6);
		statsLabel.setMouseTransparent(true);
		statsLabel.setVisible(false);
		overlayCanvas.setManaged(false);
		overlayCanvas.setMouseTransparent(true);
		overlayCanvas.widthProperty().bind(canvasPane.widthProperty());
		overlayCanvas.heightProperty().bind(canvasPane.heightProperty());
		canvasPane.getChildren().addAll(overlayCanvas, statsLabel);

		messageLabel = new Label();
		messageLabel.setWrapText(true);
		messageLabel.setTextAlignment(TextAlignment.CENTER);
		messageLabel.setStyle("-fx-text-fill: #cccccc; -fx-font-size: 1.1em;");
		messageHeading.setWrapText(true);
		messageHeading.setTextAlignment(TextAlignment.CENTER);
		messageHeading.setStyle(
			"-fx-text-fill: #f5f5f5; -fx-font-size: 1.3em; -fx-font-weight: bold;");
		messageRover.setPreserveRatio(true);
		messageRover.setSmooth(true);
		messageRover.setFitWidth(114);
		messageBox = new VBox(12, messageRover, messageHeading, messageLabel);
		messageBox.setAlignment(Pos.CENTER);
		messageBox.setPadding(new Insets(20));
		messageBox.setMaxWidth(640);
		messageBox.setMouseTransparent(true);
		messageBox.setVisible(false);

		installInputHandlers();
		final VBox positionBox = new VBox(2, timepointLabel, positionLabel,
			valueLabel);
		positionBox.setAlignment(Pos.TOP_RIGHT);
		positionBox.setMouseTransparent(true);
		positionBox.setMaxSize(Region.USE_PREF_SIZE, Region.USE_PREF_SIZE);
		final Insets infoMargin = new Insets(6);
		viewPane = new StackPane(canvasPane, positionBox, titleLabel,
			messageBox);
		titleLabel.setVisible(false);
		StackPane.setAlignment(titleLabel, Pos.TOP_CENTER);
		StackPane.setMargin(titleLabel, infoMargin);
		StackPane.setAlignment(positionBox, Pos.TOP_RIGHT);
		StackPane.setMargin(positionBox, infoMargin);
		viewPane.setMinSize(0, 0);
		setCenter(viewPane);

		// Time bar
		timeSlider = new Slider(0, 0, 0);
		timeSlider.setBlockIncrement(1);
		timeSlider.setMajorTickUnit(1);
		timeSlider.setMinorTickCount(0);
		timeSlider.setSnapToTicks(true);
		timeSlider.setFocusTraversable(false);
		playRangeSlider = new PlayRangeSlider(timeSlider, range -> {
			playRange = range;
			updatePlayButton();
			playRangeListener.accept(range);
		});
		HBox.setHgrow(playRangeSlider, Priority.ALWAYS);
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

		buildPlayButton();
		timeBar = new HBox(6, playButton, playRangeSlider, timeLabel,
			fullViewButton);
		timeBar.setAlignment(Pos.CENTER_LEFT);
		timeBar.setPadding(new Insets(1, 6, 1, 6));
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
		setSources(sources, null, numTimepoints);
	}

	/**
	 * Same as {@link #setSources(List, int)}, for sources that can be filtered
	 * although they load progressively.
	 *
	 * @param sources the sources to show.
	 * @param loadedSources the same sources in the same order, but with every
	 *          pixel present when it is read. Null if there are none.
	 * @param numTimepoints number of timepoints.
	 */
	public void setSources(final List<? extends Source<?>> sources,
		final List<? extends Source<?>> loadedSources, final int numTimepoints)
	{
		final List<SourceAndConverter<?>> socs = new ArrayList<>();
		clearSources();
		for (int i = 0; i < sources.size(); i++) {
			final Source<?> source = sources.get(i);
			if (source == null) continue;
			final Source<?> loaded = loadedSources != null ? loadedSources.get(i)
				: source.getType() instanceof Volatile ? null : source;
			final FilteredSource<?> filteredSource = new FilteredSource<>(source,
				loaded, this::getFilterQueue);
			final MarsBdvSources.SourceAndConverterSetup sc = MarsBdvSources
				.createSourceAndConverter(new BicubicSource<>(filteredSource,
					() -> bicubic), nextSetupId++);
			filteredSources.put(sc.sourceAndConverter, filteredSource);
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
	 * Shows a message centered over the image, or hides it if {@code message} is
	 * null. May be called from any thread.
	 */
	public void setMessage(final String message) {
		if (!Platform.isFxApplicationThread()) {
			Platform.runLater(() -> setMessage(message));
			return;
		}
		showMessage(null, message);
	}

	/**
	 * Shows what went wrong centered over the image, below an unhappy rover, until
	 * another message is set. May be called from any thread.
	 */
	public void setError(final String heading, final String details) {
		if (!Platform.isFxApplicationThread()) {
			Platform.runLater(() -> setError(heading, details));
			return;
		}
		if (messageRover.getImage() == null) messageRover.setImage(new Image(
			"de/mpg/biochem/mars/fx/images/RoverError.png"));
		showMessage(heading, details);
	}

	private void showMessage(final String heading, final String message) {
		for (Node node : new Node[] { messageRover, messageHeading }) {
			node.setVisible(heading != null);
			node.setManaged(heading != null);
		}
		messageHeading.setText(heading == null ? "" : heading);
		messageLabel.setText(message == null ? "" : message);
		messageBox.setVisible(message != null);
	}

	/** Sets the text shown at the top while there is an image, or "" for none. */
	public void setTitle(final String title) {
		titleLabel.setText(title);
		updateTimepointLabel();
	}

	/** Removes all sources and ends the selection of a region. */
	public void clearSources() {
		preloadRequest.incrementAndGet();
		stopPlaying();
		state.clearSources();
		filteredSources.clear();
		Platform.runLater(() -> {
			updateTimeControls();
			if (cancelRegionSelection != null) cancelRegionSelection.run();
		});
	}

	/**
	 * Sets the display range of every source from its own histogram, as
	 * {@link #autoContrast} does for one.
	 */
	public void autoContrastAll() {
		new ArrayList<>(state.getSources()).forEach(this::autoContrast);
	}

	/**
	 * Sets the display range of one source from its histogram, with its filter.
	 * Returns at once and reads the image in the background.
	 */
	public void autoContrast(final SourceAndConverter<?> soc) {
		final ConverterSetup setup = converterSetups.getConverterSetup(soc);
		if (setup != null) estimateRange(soc, range -> setup.setDisplayRange(range
			.getMinBound(), range.getMaxBound()));
	}

	private synchronized void estimateRange(final SourceAndConverter<?> soc,
		final Consumer<Bounds> consumer)
	{
		final FilteredSource<?> source = soc == null ? null : filteredSources.get(
			soc);
		if (source == null || disposed) return;
		if (contrastExecutor == null) contrastExecutor = Executors
			.newSingleThreadExecutor(r -> {
				final Thread thread = new Thread(r, "MarsViewerFX contrast");
				thread.setDaemon(true);
				return thread;
			});
		final int t = state.getCurrentTimepoint();
		contrastExecutor.submit(() -> {
			try {
				final RandomAccessibleInterval<UnsignedShortType> shown = readShown(
					source, t);
				if (disposed) return;
				final Bounds range = shown != null ? ViewerSetup.estimateRange(shown,
					0.001, 0.999) : ViewerSetup.estimateSourceRange(source
						.getLoadedSource(), t, 0.001, 0.999);
				Platform.runLater(() -> {
					// Another record may be shown by now.
					if (filteredSources.get(soc) == source) consumer.accept(range);
				});
			}
			catch (RuntimeException e) {
				if (!disposed) e.printStackTrace();
			}
		});
	}

	/**
	 * Copies the pixels of a tile, or requests the first block that is missing.
	 *
	 * @return false if a block is missing.
	 */
	private static boolean copyTile(
		final RandomAccessibleInterval<VolatileUnsignedShortType> plane,
		final RandomAccessibleInterval<UnsignedShortType> copy,
		final Interval tile)
	{
		final net.imglib2.Cursor<VolatileUnsignedShortType> in = Views
			.flatIterable(Views.interval(plane, tile)).cursor();
		final net.imglib2.Cursor<UnsignedShortType> out = Views.flatIterable(Views
			.interval(copy, tile)).cursor();
		while (in.hasNext()) {
			final VolatileUnsignedShortType pixel = in.next();
			if (!pixel.isValid()) return false;
			out.next().set(pixel.get());
		}
		return true;
	}

	/**
	 * Copies a plane out of the blocks loaded for the screen. Blocks that are
	 * missing are requested all at once and waited for. Reading the loaded version
	 * of the source would request them one after the other, which takes long if
	 * they come over the network.
	 *
	 * @return the plane, or null if it can't be read this way.
	 */
	private RandomAccessibleInterval<UnsignedShortType> readShown(
		final Source<?> source, final int t)
	{
		if (!(source.getType() instanceof VolatileUnsignedShortType) || !source
			.isPresent(t)) return null;
		@SuppressWarnings("unchecked")
		final RandomAccessibleInterval<VolatileUnsignedShortType> image =
			(RandomAccessibleInterval<VolatileUnsignedShortType>) source.getSource(t,
				source.getNumMipmapLevels() - 1);
		final RandomAccessibleInterval<VolatileUnsignedShortType> plane = Views
			.zeroMin(Views.hyperSlice(image, 2, ViewerSetup.middlePlane(image)));
		final long width = plane.dimension(0), height = plane.dimension(1);
		final Img<UnsignedShortType> copy = ArrayImgs.unsignedShorts(width, height);

		final List<Interval> missingTiles = new ArrayList<>();
		for (long y = 0; y < height; y += READ_TILE)
			for (long x = 0; x < width; x += READ_TILE)
				missingTiles.add(Intervals.createMinMax(x, y, Math.min(width, x +
					READ_TILE) - 1, Math.min(height, y + READ_TILE) - 1));

		int fewestMissing = Integer.MAX_VALUE;
		long lastProgress = System.nanoTime();
		long pause = 20;
		while (!disposed) {
			missingTiles.removeIf(tile -> copyTile(plane, copy, tile));
			final int missing = missingTiles.size();
			if (missing == 0) return copy;

			final long now = System.nanoTime();
			if (missing < fewestMissing) {
				fewestMissing = missing;
				lastProgress = now;
				pause = 20;
			}
			// A block that can't be read never arrives.
			else if (now - lastProgress > BLOCK_TIMEOUT_NANOS) return null;
			// Blocks that failed are requested again, so not too often.
			else pause = Math.min(1000, pause * 2);
			try {
				Thread.sleep(pause);
			}
			catch (InterruptedException e) {
				Thread.currentThread().interrupt();
				return null;
			}
		}
		return null;
	}

	/**
	 * Sets the display range of all sources from the histogram of one, as the
	 * BigDataViewer window does when it opens. The volatile sources shown have no
	 * pixels until they are loaded, so this is the one to use right after
	 * {@link #setSources}.
	 *
	 * @param source fully loaded version of the first source.
	 */
	public void initBrightness(final Source<?> source) {
		final int t = state.getCurrentTimepoint();
		if (source.isPresent(t)) BlockLoader.load(source, t, source.getSource(t,
			0));
		final Bounds range = ViewerSetup.estimateSourceRange(source, t, 0.001,
			0.999);
		for (ConverterSetup setup : getConverterSetupList())
			setup.setDisplayRange(range.getMinBound(), range.getMaxBound());
	}

	/** Shows the whole current source, centered, once the viewer has a size. */
	public void setFullView() {
		showWhenSized(() -> state.setViewerTransform(fullViewTransform()));
	}

	/**
	 * Centers the view on a position, once the viewer has a size. May be called
	 * from any thread.
	 *
	 * @param x global X.
	 * @param y global Y.
	 * @param magnification zoom, relative to the full view.
	 */
	public void centerOn(final double x, final double y,
		final double magnification)
	{
		showWhenSized(() -> {
			final AffineTransform3D transform = fullViewTransform();
			transform.scale(magnification);
			final double[] target = new double[3];
			transform.apply(new double[] { x, y, 0 }, target);
			transform.set(transform.get(0, 3) - target[0] + canvasWidth / 2.0, 0, 3);
			transform.set(transform.get(1, 3) - target[1] + canvasHeight / 2.0, 1,
				3);
			state.setViewerTransform(transform);
		});
	}

	/** The zoom, position and timepoint shown, to show them in another viewer. */
	public static final class View {

		private final AffineTransform3D transform;
		private final double width, height;
		private final int timepoint;

		private View(final AffineTransform3D transform, final double width,
			final double height, final int timepoint)
		{
			this.transform = transform;
			this.width = width;
			this.height = height;
			this.timepoint = timepoint;
		}
	}

	public View getView() {
		return new View(state.getViewerTransform(), canvasWidth, canvasHeight, state
			.getCurrentTimepoint());
	}

	/** Shows a view with the same zoom and the same position in the center. */
	public void showView(final View view) {
		state.setCurrentTimepoint(Math.max(0, Math.min(state.getNumTimepoints() -
			1, view.timepoint)));
		showWhenSized(() -> {
			final AffineTransform3D transform = view.transform.copy();
			transform.set(transform.get(0, 3) + (canvasWidth - view.width) / 2, 0, 3);
			transform.set(transform.get(1, 3) + (canvasHeight - view.height) / 2, 1,
				3);
			state.setViewerTransform(transform);
		});
	}

	private AffineTransform3D fullViewTransform() {
		return ViewerSetup.initTransform(canvasWidth, canvasHeight, false, state);
	}

	private void showWhenSized(final Runnable view) {
		if (!Platform.isFxApplicationThread()) {
			Platform.runLater(() -> showWhenSized(view));
			return;
		}
		pendingView = null;
		if (canvasWidth <= 0 || canvasHeight <= 0) pendingView = view;
		else view.run();
	}

	/** The region in view in global coordinates. May be called from any thread. */
	public Interval getVisibleRegion() {
		final AffineTransform3D transform = state.getViewerTransform();
		final double[] min = new double[3];
		final double[] max = new double[3];
		transform.applyInverse(min, new double[3]);
		transform.applyInverse(max, new double[] { canvasWidth, canvasHeight, 0 });
		return Intervals.createMinMax((long) min[0], (long) min[1], (long) max[0],
			(long) max[1]);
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

	/** Name of the LUT a source is shown with, or null if it uses a color. */
	public String getLutName(final SourceAndConverter<?> soc) {
		final LutColorConverter.Lut lut = getLut(soc);
		return lut == null ? null : lut.name;
	}

	/** The LUT a source is shown with, or null if it uses a color. */
	public LutColorConverter.Lut getLut(final SourceAndConverter<?> soc) {
		return supportsLut(soc) ? ((LutColorConverter<?>) soc.getConverter())
			.getLut() : null;
	}

	/**
	 * Shows a source with one of Fiji's LUTs, or with its color if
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

	/** True if the source can be filtered. */
	public boolean supportsFilter(final SourceAndConverter<?> soc) {
		final FilteredSource<?> source = filteredSources.get(soc);
		return source != null && source.supportsFilter();
	}

	/** The filter a source is shown with. */
	public ImageFilter getFilter(final SourceAndConverter<?> soc) {
		final FilteredSource<?> source = filteredSources.get(soc);
		return source == null ? ImageFilter.NONE : source.getFilter();
	}

	/** Shows a source with a filter. May be called from any thread. */
	public void setFilter(final SourceAndConverter<?> soc,
		final ImageFilter filter)
	{
		final FilteredSource<?> source = filteredSources.get(soc);
		if (source == null || !source.supportsFilter() || source.getFilter()
			.equals(filter)) return;
		source.setFilter(filter);
		filterListeners.forEach(listener -> listener.accept(soc));
		requestRepaint();
	}

	/**
	 * The image of a source with every pixel present when it is read, for
	 * example to export it.
	 *
	 * @param filtered whether to apply the filter it is shown with.
	 */
	public Source<?> getLoadedSource(final SourceAndConverter<?> soc,
		final boolean filtered)
	{
		final FilteredSource<?> source = filteredSources.get(soc);
		return source == null ? soc.getSpimSource() : source.createLoadedSource(
			filtered);
	}

	/** Adds a listener that is called when the filter of a source changes. */
	public void addFilterListener(
		final Consumer<SourceAndConverter<?>> listener)
	{
		filterListeners.add(listener);
	}

	private synchronized SharedQueue getFilterQueue() {
		if (filterQueue == null) {
			filterQueue = new BlockQueue(Math.max(1, Runtime.getRuntime()
				.availableProcessors() - 1));
			cacheControls.addCacheControl(filterQueue);
			if (disposed) filterQueue.shutdown();
		}
		return filterQueue;
	}

	/** Sets the lowest and highest value of the range slider of a source. */
	public void setSliderBounds(final ConverterSetup setup,
		final Bounds bounds)
	{
		if (bounds.equals(converterSetups.getBounds().getBounds(setup))) return;
		converterSetups.getBounds().setBounds(setup, bounds);
		sliderBoundsListeners.forEach(listener -> listener.accept(setup));
	}

	/** Adds a listener that is called when slider bounds are set. */
	public void addSliderBoundsListener(final Consumer<ConverterSetup> listener) {
		sliderBoundsListeners.add(listener);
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
		else stopPlaying();
	}

	public boolean isRendering() {
		return rendering;
	}

	/**
	 * Render at physical pixels on HiDPI screens (sharper, but about four
	 * times the pixels on a 2x display) instead of logical pixels (default).
	 */
	public void setRenderAtPhysicalPixels(final boolean physical) {
		if (physical == renderAtPhysicalPixels) return;
		this.renderAtPhysicalPixels = physical;
		canvasResized();
		displayListeners.forEach(Runnable::run);
	}

	public boolean isRenderAtPhysicalPixels() {
		return renderAtPhysicalPixels;
	}

	/** Shows or hides the render timing readout in the top left corner. */
	public void setShowRenderStats(final boolean show) {
		if (show == statsLabel.isVisible()) return;
		statsLabel.setVisible(show);
		updateStatsLabel();
		displayListeners.forEach(Runnable::run);
	}

	private void updateStatsLabel() {
		if (!statsLabel.isVisible()) return;
		statsLabel.setText(lastStats.isEmpty() ? "No frame drawn yet" : lastStats);
		// It is not managed, so nothing else gives it a size.
		statsLabel.autosize();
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
		stopPlaying();
		valueReader.shutdownNow();
		preloader.shutdownNow();
		painterThread.interrupt();
		renderer.kill();
		renderingExecutorService.shutdown();
		state.clearSources();
		filteredSources.clear();
		synchronized (this) {
			if (filterQueue != null) filterQueue.shutdown();
			if (contrastExecutor != null) contrastExecutor.shutdownNow();
		}
		renderResultBuffer.clear();
		Platform.runLater(() -> {
			if (cancelRegionSelection != null) cancelRegionSelection.run();
			java2DOverlays.values().forEach(Java2DOverlay::dispose);
			java2DOverlays.clear();
			overlays.clear();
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
			shownTransform.set(result.getViewerTransform());
			display = getDisplayImage(w, h);
			display.pixelBuffer.updateBuffer(pb -> {
				result.copyTo(display.pixels);
				return null;
			});
		}

		if (imageView.getImage() != display.image) imageView.setImage(display
			.image);

		// Same as BufferedImageOverlayRenderer: a lower resolution result is
		// scaled up (nearest neighbor) to fill the canvas.
		final double drawWidth = Math.max(canvasWidth, (int) (w / scaleFactor +
			0.5));
		final double drawHeight = Math.max(canvasHeight, (int) (h / scaleFactor +
			0.5));
		imageView.setFitWidth(drawWidth / outputScale);
		imageView.setFitHeight(drawHeight / outputScale);

		lastStats = String.format("%d×%d @ %.2f · %.1f ms · full res %.1f ms", w,
			h, scaleFactor, lastPaintMillis, fullResolutionPaintMillis);
		updateStatsLabel();
		repaintOverlays();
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
	// Overlays and tools. JavaFX thread only unless noted.

	public void addOverlay(final ViewerOverlay overlay) {
		if (!overlays.contains(overlay)) overlays.add(overlay);
		repaintOverlays();
	}

	public void removeOverlay(final ViewerOverlay overlay) {
		overlays.remove(overlay);
		repaintOverlays();
	}

	/** Shows the overlay of a command. May be called from any thread. */
	public void addOverlay(final MarsBdvOverlay overlay) {
		Platform.runLater(() -> {
			if (disposed || java2DOverlays.containsKey(overlay)) return;
			final double pixelScale = getScene() == null || getScene()
				.getWindow() == null ? 1 : getScene().getWindow().getRenderScaleX();
			final Java2DOverlay java2DOverlay = new Java2DOverlay(overlay,
				pixelScale, this::repaintOverlays);
			java2DOverlays.put(overlay, java2DOverlay);
			addOverlay(java2DOverlay);
		});
	}

	/** Removes the overlay of a command. May be called from any thread. */
	public void removeOverlay(final MarsBdvOverlay overlay) {
		Platform.runLater(() -> {
			final Java2DOverlay java2DOverlay = java2DOverlays.remove(overlay);
			if (java2DOverlay == null) return;
			java2DOverlay.dispose();
			removeOverlay(java2DOverlay);
		});
	}

	/**
	 * Draws the overlays of commands again, for example because their settings
	 * changed. May be called from any thread.
	 */
	public void updateCommandOverlays() {
		Platform.runLater(() -> {
			java2DOverlays.values().forEach(Java2DOverlay::invalidate);
			repaintOverlays();
		});
	}

	/**
	 * Hides the overlays of commands, which read the sources, while those are not
	 * loaded.
	 */
	public void setCommandOverlaysVisible(final boolean visible) {
		commandOverlaysVisible = visible;
		updateCommandOverlays();
	}

	/** Draws the overlays again over the image on screen. */
	public void repaintOverlays() {
		final GraphicsContext gc = overlayCanvas.getGraphicsContext2D();
		final double w = overlayCanvas.getWidth();
		final double h = overlayCanvas.getHeight();
		gc.clearRect(0, 0, w, h);
		if (disposed || w <= 0 || h <= 0 || state.getSources().isEmpty()) return;

		final ViewerOverlay.ViewPosition view = overlayPosition();
		for (ViewerOverlay overlay : new ArrayList<>(overlays)) {
			if (!commandOverlaysVisible && overlay instanceof Java2DOverlay) continue;
			gc.save();
			try {
				overlay.draw(gc, view);
			}
			finally {
				gc.restore();
			}
		}
	}

	private ViewerOverlay.ViewPosition overlayPosition() {
		final AffineTransform3D transform = shownTransform.copy();
		transform.scale(1 / outputScale);
		return new ViewerOverlay.ViewPosition(transform, state
			.getCurrentTimepoint(), overlayCanvas.getWidth(), overlayCanvas
				.getHeight());
	}

	/** Sets the tool that gets mouse events first, or null for none. */
	public void setMouseTool(final ViewerMouseTool tool) {
		mouseTool = tool;
		mouseToolActive = false;
		pressedOnImage = false;
		canvasPane.setCursor(null);
	}

	/**
	 * Sets the mouse tool and shows a bar with a hint at the bottom of the image,
	 * so that the user knows that dragging does something else.
	 *
	 * @param tool the tool.
	 * @param hint what the user can do.
	 * @param buttons shown next to the hint.
	 * @return removes the tool, unless there is another one by now, and the bar.
	 */
	public Runnable setMouseTool(final ViewerMouseTool tool, final String hint,
		final Button... buttons)
	{
		// It would give the image back to the tool that was used before.
		cancelRegionSelection();
		if (toolBar != null) viewPane.getChildren().remove(toolBar);
		final HBox bar = createBar(hint, buttons);
		toolBar = bar;
		viewPane.getChildren().add(bar);
		setMouseTool(tool);
		return () -> {
			cancelRegionSelection();
			viewPane.getChildren().remove(bar);
			if (toolBar == bar) toolBar = null;
			if (mouseTool == tool) setMouseTool(null);
		};
	}

	private void cancelRegionSelection() {
		if (cancelRegionSelection != null) cancelRegionSelection.run();
	}

	/** A bar for the bottom of the image. */
	private static HBox createBar(final String hint, final Button... buttons) {
		final Label label = new Label(hint);
		label.setStyle("-fx-text-fill: white;");
		label.setWrapText(true);
		final HBox bar = new HBox(8, label);
		for (Button button : buttons) {
			button.setMinWidth(Region.USE_PREF_SIZE);
			bar.getChildren().add(button);
		}
		bar.setAlignment(Pos.CENTER);
		bar.setPadding(new Insets(6, 10, 6, 10));
		bar.setMaxSize(Region.USE_PREF_SIZE, Region.USE_PREF_SIZE);
		bar.setStyle(
			"-fx-background-color: rgba(0,0,0,0.7); -fx-background-radius: 6;");
		StackPane.setAlignment(bar, Pos.BOTTOM_CENTER);
		StackPane.setMargin(bar, new Insets(10));
		return bar;
	}

	/**
	 * Sets what finds the things that can be clicked in the overlays, or null
	 * for none. Nothing can be clicked while there is a mouse tool.
	 */
	public void setClickFinder(final ViewerClickFinder finder) {
		clickFinder = finder;
	}

	/**
	 * Sets what gets keys pressed on the image that the mouse tool did not use, or
	 * null for none. It returns true to use the key.
	 */
	public void setKeyHandler(final Predicate<KeyCode> handler) {
		keyHandler = handler;
	}

	private Runnable findClick(final MouseEvent e) {
		return clickFinder == null || mouseTool != null || disposed || state
			.getSources().isEmpty() ? null : clickFinder.find(overlayPosition(), e
				.getX(), e.getY());
	}

	/** Gives the image the keyboard focus. */
	public void focusImage() {
		canvasPane.requestFocus();
	}

	/**
	 * Lets the user select a region with a box over the image. May be called
	 * from any thread.
	 *
	 * @param initial the region to start with, in global coordinates.
	 * @param range the selection is kept inside this region.
	 * @param offerWhole whether there is a button to select all of it as the
	 *          whole image.
	 * @return completes with the region, or null if the user cancels. Complete it
	 *         with null to remove the box.
	 */
	public CompletableFuture<Interval> selectRegion(final Interval initial,
		final Interval range, final boolean offerWhole)
	{
		final CompletableFuture<Interval> selection = new CompletableFuture<>();
		Platform.runLater(() -> {
			if (disposed || selection.isDone()) {
				selection.complete(null);
				return;
			}
			if (cancelRegionSelection != null) cancelRegionSelection.run();

			final RegionBox box = new RegionBox(initial, range,
				this::repaintOverlays);
			final Button use = new Button("Use region");
			final Button whole = new Button("Whole image");
			whole.setTooltip(new Tooltip("Use the whole image instead of the box"));
			final Button cancel = new Button("Cancel");
			final HBox bar = createBar("Drag the box or its corners", offerWhole
				? new Button[] { use, whole, cancel } : new Button[] { use, cancel });

			final ViewerMouseTool previousTool = mouseTool;
			final Runnable cancelThis = () -> selection.complete(null);
			final Runnable remove = () -> {
				if (!viewPane.getChildren().remove(bar)) return;
				if (cancelRegionSelection == cancelThis) cancelRegionSelection = null;
				if (toolBar != null) toolBar.setVisible(true);
				// Another tool may have been chosen meanwhile.
				if (mouseTool == box) setMouseTool(previousTool);
				removeOverlay(box);
			};
			cancelRegionSelection = cancelThis;
			use.setOnAction(e -> selection.complete(box.getInterval()));
			whole.setOnAction(e -> selection.complete(range));
			cancel.setOnAction(e -> cancelThis.run());

			// Both are at the same place.
			if (toolBar != null) toolBar.setVisible(false);
			viewPane.getChildren().add(bar);
			addOverlay(box);
			setMouseTool(box);
			selection.whenComplete((region, error) -> {
				if (Platform.isFxApplicationThread()) remove.run();
				else Platform.runLater(remove);
			});
		});
		return selection;
	}

	// ---------------------------------------------------------------------
	// Text over the image

	private void updateTimepointLabel() {
		timepointLabel.setVisible(state.getCurrentSource() != null);
		titleLabel.setVisible(state.getCurrentSource() != null && !titleLabel
			.getText().isEmpty());
	}

	private void updatePositionLabel() {
		final boolean show = mouseInside && state.getCurrentSource() != null;
		positionLabel.setVisible(show);
		if (!show) {
			valueRequest.incrementAndGet();
			valueLabel.setVisible(false);
			return;
		}
		final double[] position = mousePosition();
		positionLabel.setText(String.format(Locale.US, "%6.1f, %6.1f", position[0],
			position[1]));
		updateValueLabel(position);
	}

	/** Reads the raw value of the current source at a position. */
	private void updateValueLabel(final double[] position) {
		final SourceAndConverter<?> soc = state.getCurrentSource();
		final int t = state.getCurrentTimepoint();
		final Source<?> spim = soc.getSpimSource();
		// Without processing and interpolation.
		final FilteredSource<?> filtered = filteredSources.get(soc);
		final Source<?> raw = filtered != null ? filtered.getRaw() : spim;
		final AffineTransform3D transform = new AffineTransform3D();
		raw.getSourceTransform(t, 0, transform);
		final double[] voxel = new double[3];
		transform.applyInverse(voxel, position);
		final long[] pixel = new long[3];
		for (int d = 0; d < 3; d++)
			pixel[d] = Math.round(voxel[d]);
		final String key = spim.getName() + " " + t + " " + Arrays.toString(pixel);
		// Every frame drawn asks again.
		if (key.equals(valueKey) && valueLabel.isVisible()) return;
		valueKey = key;
		final long request = valueRequest.incrementAndGet();
		valueReader.execute(() -> {
			if (request != valueRequest.get()) return;
			String value;
			try {
				value = readValue(raw, t, pixel);
			}
			catch (RuntimeException e) {
				value = null;
			}
			final String text = value == null ? null : spim.getName() + ": " +
				value;
			Platform.runLater(() -> {
				if (request != valueRequest.get()) return;
				valueLabel.setVisible(text != null && mouseInside);
				if (text != null) valueLabel.setText(text);
			});
		});
	}

	/** The value at a pixel, or null if there is none. */
	private static String readValue(final Source<?> source, final int t,
		final long[] pixel)
	{
		if (!source.isPresent(t)) return null;
		final RandomAccessibleInterval<?> image = source.getSource(t, 0);
		final long[] position = new long[image.numDimensions()];
		for (int d = 0; d < position.length; d++) {
			position[d] = d < pixel.length ? pixel[d] : 0;
			if (position[d] < image.min(d) || position[d] > image.max(d))
				return null;
		}
		Object value = image.getAt(position);
		if (value instanceof Volatile) {
			if (!((Volatile<?>) value).isValid()) return null;
			value = ((Volatile<?>) value).get();
		}
		if (value instanceof IntegerType) return String.valueOf(
			((IntegerType<?>) value).getIntegerLong());
		if (value instanceof RealType) {
			final double v = ((RealType<?>) value).getRealDouble();
			return v == Math.rint(v) && Math.abs(v) < 1e15 ? String.valueOf(
				(long) v) : String.format(Locale.US, "%.4g", v);
		}
		return String.valueOf(value);
	}

	/** The size of a few screen pixels in global coordinates. */
	private double hitTolerance() {
		final AffineTransform3D transform = state.getViewerTransform();
		return HIT_TOLERANCE * outputScale / Math.hypot(transform.get(0, 0),
			transform.get(1, 0));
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
		if (watchedWindow != null) watchedWindow.renderScaleXProperty()
			.removeListener(renderScaleListener);
		watchedWindow = window;
		if (window == null) return;
		window.renderScaleXProperty().addListener(renderScaleListener);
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

		if (pendingView != null) showWhenSized(pendingView);
		requestRepaint();
	}

	// ---------------------------------------------------------------------
	// Input

	private void installInputHandlers() {
		canvasPane.addEventHandler(MouseEvent.MOUSE_MOVED, e -> {
			updateMouse(e);
			if (mouseTool == null) {
				canvasPane.setCursor(findClick(e) == null ? null : Cursor.HAND);
				return;
			}
			final double[] position = mousePosition();
			mouseTool.moved(position[0], position[1]);
			canvasPane.setCursor(mouseTool.getCursor(position[0], position[1],
				hitTolerance()));
		});

		canvasPane.addEventHandler(MouseEvent.MOUSE_EXITED, e -> {
			mouseInside = false;
			updatePositionLabel();
		});

		canvasPane.addEventHandler(MouseEvent.MOUSE_PRESSED, e -> {
			canvasPane.requestFocus();
			updateMouse(e);
			if (activeDrag != null || mouseToolActive) return;
			pressedOnImage = mouseTool == null && e
				.getButton() == MouseButton.PRIMARY;
			if (mouseTool != null && e.getButton() == MouseButton.PRIMARY) {
				final double[] position = mousePosition();
				mouseToolActive = mouseTool.pressed(position[0], position[1],
					hitTolerance());
				if (mouseToolActive) {
					e.consume();
					return;
				}
			}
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
			if (mouseToolActive) {
				final double[] position = mousePosition();
				mouseTool.dragged(position[0], position[1]);
			}
			else if (activeDrag != null) activeDrag.drag(mouseX, mouseY);
			e.consume();
		});

		canvasPane.addEventHandler(MouseEvent.MOUSE_RELEASED, e -> {
			updateMouse(e);
			if (e.getButton() == MouseButton.PRIMARY && mouseToolActive) {
				mouseToolActive = false;
				final double[] position = mousePosition();
				mouseTool.released(position[0], position[1]);
			}
			if (activeDrag != null) {
				activeDrag.end(mouseX, mouseY);
				activeDrag = null;
			}
			e.consume();
			if (!pressedOnImage || e.getButton() != MouseButton.PRIMARY) return;
			pressedOnImage = false;
			// Otherwise the image was dragged.
			final Runnable click = e.isStillSincePress() ? findClick(e) : null;
			if (click != null) click.run();
		});

		// Only sent for trackpads, not for mouse wheels.
		canvasPane.addEventHandler(ScrollEvent.SCROLL_STARTED,
			e -> trackpadScrolling = true);
		canvasPane.addEventHandler(ScrollEvent.SCROLL_FINISHED,
			e -> trackpadScrolling = false);

		canvasPane.addEventHandler(ScrollEvent.SCROLL, e -> {
			updateMouse(e.getX(), e.getY());
			// Inertia follows after the end.
			if ((trackpadScrolling || e.isInertia()) && !e.isShiftDown() && !e
				.isControlDown())
			{
				pan(e.getDeltaX() * outputScale, e.getDeltaY() * outputScale);
				e.consume();
				return;
			}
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

		// Pinching on a trackpad.
		canvasPane.addEventHandler(ZoomEvent.ZOOM, e -> {
			updateMouse(e.getX(), e.getY());
			zoom(e.getZoomFactor());
			e.consume();
		});

		canvasPane.addEventHandler(KeyEvent.KEY_PRESSED, e -> {
			if (mouseTool != null && mouseTool.keyPressed(e.getCode()) ||
				keyHandler != null && keyHandler.test(e.getCode()) || handleKey(e)) e
					.consume();
		});
	}

	/** Moves the image by a distance on the canvas. */
	private void pan(final double dx, final double dy) {
		final AffineTransform3D transform = state.getViewerTransform();
		transform.set(transform.get(0, 3) + dx, 0, 3);
		transform.set(transform.get(1, 3) + dy, 1, 3);
		state.setViewerTransform(transform);
	}

	/** Zooms in by a factor, or out if it is below 1, around the mouse. */
	private void zoom(final double factor) {
		if (!(factor > 0) || Double.isInfinite(factor)) return;
		final AffineTransform3D transform = state.getViewerTransform();
		transform.set(transform.get(0, 3) - mouseX, 0, 3);
		transform.set(transform.get(1, 3) - mouseY, 1, 3);
		transform.scale(factor);
		transform.set(transform.get(0, 3) + mouseX, 0, 3);
		transform.set(transform.get(1, 3) + mouseY, 1, 3);
		state.setViewerTransform(transform);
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
		displayListeners.forEach(Runnable::run);
		requestRepaint();
	}

	/**
	 * Adds a listener that is called when the interpolation mode, rendering at
	 * screen resolution, the render timing or how videos are played is changed.
	 */
	public void addDisplayListener(final Runnable listener) {
		displayListeners.add(listener);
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
	// Playing

	private void buildPlayButton() {
		playButton.setFocusTraversable(false);
		playButton.setTooltip(playTooltip);
		playButton.setOnAction(e -> {
			if (isPlaying()) stopPlaying();
			else play();
		});
		final ContextMenu menu = new ContextMenu();
		for (int speed : PLAY_SPEEDS) {
			final RadioMenuItem item = new RadioMenuItem(speed + " fps");
			item.setUserData(speed);
			item.setToggleGroup(playSpeeds);
			item.setOnAction(e -> setPlaySpeed(speed));
			menu.getItems().add(item);
		}
		playLoop.setOnAction(e -> setLooping(playLoop.isSelected()));
		final MenuItem rangeItem = new MenuItem("Set Range...");
		rangeItem.setOnAction(e -> playRangeSlider.showDialog());
		menu.getItems().addAll(new SeparatorMenuItem(), playLoop, rangeItem);
		playButton.setContextMenu(menu);
		updatePlayButton();
	}

	private void updatePlayButton() {
		playButton.setGraphic(ActionUtils.icon(isPlaying() ? Material.PAUSE
			: Material.PLAY_ARROW, "1.1em"));
		final PlayRange range = getPlayRange();
		playTooltip.setText((isPlaying() ? "Pause" : "Play") + (range == null ? ""
			: " t = " + range.first() + " to " + range.last()) + " (" + playSpeed +
			" fps). Right-click to change the speed.");
		playSpeeds.getToggles().forEach(item -> item.setSelected(item.getUserData()
			.equals(playSpeed)));
		playLoop.setSelected(looping);
	}

	/** Timepoints per second when playing. */
	public int getPlaySpeed() {
		return playSpeed;
	}

	/** Sets the timepoints per second. Also works while playing. */
	public void setPlaySpeed(final int speed) {
		final boolean changed = speed != playSpeed;
		playSpeed = Math.max(1, speed);
		updatePlayButton();
		if (changed) displayListeners.forEach(Runnable::run);
	}

	public boolean isLooping() {
		return looping;
	}

	/** Sets whether to start again after the last timepoint. */
	public void setLooping(final boolean looping) {
		final boolean changed = looping != this.looping;
		this.looping = looping;
		updatePlayButton();
		if (changed) displayListeners.forEach(Runnable::run);
	}

	/** The timepoints that are played, or null if all are. */
	public PlayRange getPlayRange() {
		final PlayRange range = playRange;
		return range == null ? null : range.limitTo(state.getNumTimepoints());
	}

	/**
	 * Sets the timepoints that are played, or null for all. The others can still
	 * be selected with the slider. Must be called on the JavaFX thread.
	 */
	public void setPlayRange(final PlayRange range) {
		playRange = range == null ? null : range.limitTo(state
			.getNumTimepoints());
		playRangeSlider.setRange(playRange);
		updatePlayButton();
	}

	/** Sets what is told when the user changed the timepoints to play. */
	public void setPlayRangeListener(final Consumer<PlayRange> listener) {
		playRangeListener = listener;
	}

	public boolean isPlaying() {
		return player != null;
	}

	/**
	 * Shows one timepoint after the other, starting with the current one, or the
	 * first one to play if the last one or one outside the range is shown. Each is loaded before it is shown, so
	 * playing is slower if the images can't be loaded in time.
	 */
	public void play() {
		if (isPlaying() || disposed || !rendering || state
			.getNumTimepoints() <= 1) return;
		final PlayRange range = getPlayRange();
		final int first = range == null ? 0 : range.first();
		final int last = range == null ? state.getNumTimepoints() - 1 : range
			.last();
		final int t = state.getCurrentTimepoint();
		if (t < first || t >= last) state.setCurrentTimepoint(first);
		final Thread thread = new Thread(this::playTimepoints,
			"MarsViewerFX player");
		thread.setDaemon(true);
		player = thread;
		updatePlayButton();
		thread.start();
	}

	/** May be called from any thread. */
	public void stopPlaying() {
		if (player == null) return;
		player = null;
		if (Platform.isFxApplicationThread()) updatePlayButton();
		else Platform.runLater(this::updatePlayButton);
	}

	// Called on the player thread.
	private void playTimepoints() {
		final Thread thread = Thread.currentThread();
		final BooleanSupplier stopped = () -> player != thread;
		long shown = System.nanoTime();
		try {
			while (!stopped.getAsBoolean()) {
				final int t = state.getCurrentTimepoint();
				// The range can be changed meanwhile.
				final PlayRange range = getPlayRange();
				final int first = range == null ? 0 : range.first();
				final boolean last = t >= (range == null ? state.getNumTimepoints() - 1
					: range.last());
				if (last && !looping) break;
				final int next = last || t < first ? first : t + 1;
				preload(next, stopped);
				// In short steps, since the speed can be changed meanwhile.
				long wait;
				while ((wait = shown + 1_000_000_000L / playSpeed - System
					.nanoTime()) > 0 && !stopped.getAsBoolean())
					TimeUnit.NANOSECONDS.sleep(Math.min(wait, 50_000_000L));
				// Without catching up after a timepoint that took long to load.
				shown = wait > -20_000_000L ? shown + 1_000_000_000L / playSpeed
					: System.nanoTime();
				final CountDownLatch done = new CountDownLatch(1);
				Platform.runLater(() -> {
					// The user can choose another one or stop meanwhile.
					if (!stopped.getAsBoolean() && state.getCurrentTimepoint() == t &&
						next < state.getNumTimepoints()) state.setCurrentTimepoint(next);
					done.countDown();
				});
				done.await();
			}
		}
		catch (InterruptedException e) {
			thread.interrupt();
		}
		finally {
			// Not one that was started since.
			Platform.runLater(() -> {
				if (player == thread) stopPlaying();
			});
		}
	}

	// ---------------------------------------------------------------------
	// State

	private void viewerStateChanged(final ViewerStateChange change) {
		switch (change) {
			case CURRENT_TIMEPOINT_CHANGED:
				preloadNextTimepoint();
				// Falls through.
			case NUM_TIMEPOINTS_CHANGED:
				Platform.runLater(this::updateTimeControls);
				requestRepaint();
				break;
			case CURRENT_SOURCE_CHANGED:
				Platform.runLater(() -> {
					updateTimepointLabel();
					// The pixel value is of the current source.
					updatePositionLabel();
				});
				break;
			case CURRENT_GROUP_CHANGED:
			case GROUP_NAME_CHANGED:
				break;
			case NUM_SOURCES_CHANGED:
				Platform.runLater(this::repaintOverlays);
				requestRepaint();
				break;
			default:
				requestRepaint();
				break;
		}
	}

	/**
	 * Loads the part of the image in view at the next time point, in the direction
	 * the user moved last, so that it can be shown at once. Returns at once. What
	 * was requested for another time point is left out.
	 */
	public void preloadNextTimepoint() {
		final long request = preloadRequest.incrementAndGet();
		if (disposed || !rendering) return;
		preloader.execute(() -> {
			final BooleanSupplier outdated = () -> disposed || request !=
				preloadRequest.get();
			if (outdated.getAsBoolean()) return;
			final int t = state.getCurrentTimepoint();
			final int next = t < lastTimepoint ? t - 1 : t + 1;
			lastTimepoint = t;
			// What is shown now comes first.
			preload(t, outdated);
			if (next >= 0 && next < state.getNumTimepoints()) preload(next,
				outdated);
		});
	}

	private void preload(final int t, final BooleanSupplier outdated) {
		if (outdated.getAsBoolean() || canvasWidth <= 0 || canvasHeight <= 0)
			return;
		final Interval view = getVisibleRegion();
		// A copy, since another record may be shown meanwhile.
		for (SourceAndConverter<?> soc : state.snapshot().getActiveSources()) {
			final FilteredSource<?> filtered = filteredSources.get(soc);
			if (filtered == null || outdated.getAsBoolean()) continue;
			final Source<?> source = filtered.getRaw();
			if (!source.isPresent(t)) continue;
			final AffineTransform3D transform = new AffineTransform3D();
			source.getSourceTransform(t, 0, transform);
			BlockLoader.load(source, t, BdvSourceIntervals.globalToSource(view,
				transform, source.getSource(t, 0)), outdated);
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
		playButton.setDisable(numTimepoints <= 1);
		timepointLabel.setText("t = " + t);
		timeLabel.setText("t " + t + " / " + Math.max(0, numTimepoints - 1));
	}

	/** The current viewer transform (a copy). */
	public AffineTransform3D getViewerTransform() {
		return state.getViewerTransform();
	}
}
