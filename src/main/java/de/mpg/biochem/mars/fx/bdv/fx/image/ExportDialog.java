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
import java.util.List;
import java.util.stream.Collectors;

import javax.swing.SwingUtilities;

import net.imglib2.FinalRealInterval;
import net.imglib2.Interval;
import net.imglib2.realtransform.AffineTransform3D;
import net.imglib2.type.numeric.ARGBType;
import net.imglib2.util.Intervals;

import bdv.tools.brightness.ConverterSetup;
import bdv.viewer.Source;
import bdv.viewer.SourceAndConverter;
import de.mpg.biochem.mars.fx.bdv.LutColorConverter;
import de.mpg.biochem.mars.fx.bdv.fx.MarsViewerFX;
import de.mpg.biochem.mars.fx.dialogs.RoverErrorDialog;
import de.mpg.biochem.mars.fx.molecule.AbstractMoleculeArchiveFxFrame;
import de.mpg.biochem.mars.fx.util.MarsThemeManager;
import ij.ImagePlus;
import ij.process.LUT;
import javafx.application.Platform;
import javafx.beans.Observable;
import javafx.beans.binding.Bindings;
import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.control.ButtonBar;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.Spinner;
import javafx.scene.control.SpinnerValueFactory;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.VBox;
import javafx.stage.Window;
import javafx.util.StringConverter;

/**
 * Asks what to export after a region was selected: the exact region, the
 * timepoints and the sources.
 */
class ExportDialog extends Dialog<ButtonType> {

	private final MarsViewerFX viewer;
	private final Spinner<Integer> x, y, width, height, firstT, lastT;
	private final List<SourceAndConverter<?>> sources;
	private final List<CheckBox> sourceBoxes = new ArrayList<>();
	private final CheckBox processing = new CheckBox("Apply the filters");
	private final Label size = new Label();

	/** Lets the user select a region in the image and then opens the dialog. */
	static void open(final MarsImagePane pane, final Window owner) {
		final MarsViewerFX viewer = pane.getViewer();
		final Interval range = getImageRegion(viewer);
		viewer.selectRegion(getInitialRegion(pane), range, true).thenAccept(region -> {
			// Another record may be shown by now.
			if (region == null || viewer != pane.getViewer() || viewer.state()
				.getSources().isEmpty()) return;
			// Not from within the click that ended the selection.
			Platform.runLater(() -> {
				final ExportDialog dialog = new ExportDialog(viewer, region, range);
				dialog.initOwner(owner);
				dialog.showAndWait().filter(button -> button.getButtonData() ==
					ButtonBar.ButtonData.OK_DONE).ifPresent(button -> dialog.export(
						pane, owner));
			});
		});
	}

	ExportDialog(final MarsViewerFX viewer, final Interval region,
		final Interval range)
	{
		this.viewer = viewer;
		sources = new ArrayList<>(viewer.state().getSources());
		setTitle("Export Region");
		MarsThemeManager.applyTheme(getDialogPane());

		final int minX = (int) range.min(0), maxX = (int) range.max(0);
		final int minY = (int) range.min(1), maxY = (int) range.max(1);
		x = spinner(minX, maxX, region.min(0));
		y = spinner(minY, maxY, region.min(1));
		width = spinner(1, (int) range.dimension(0), region.dimension(0));
		height = spinner(1, (int) range.dimension(1), region.dimension(1));
		final int maxT = viewer.state().getNumTimepoints() - 1;
		firstT = spinner(0, maxT, 0);
		lastT = spinner(0, maxT, maxT);

		final GridPane grid = new GridPane();
		grid.setHgap(8);
		grid.setVgap(8);
		grid.setPadding(new Insets(12));
		grid.addRow(0, new Label("X"), x, new Label("Y"), y);
		grid.addRow(1, new Label("Width"), width, new Label("Height"), height);
		grid.addRow(2, new Label("First T"), firstT, new Label("Last T"), lastT);

		final VBox boxes = new VBox(6);
		for (SourceAndConverter<?> soc : sources) {
			final CheckBox box = new CheckBox(soc.getSpimSource().getName());
			box.setMnemonicParsing(false);
			box.setSelected(viewer.state().isSourceActive(soc));
			box.selectedProperty().addListener((ob, o, n) -> updateSize());
			sourceBoxes.add(box);
			boxes.getChildren().add(box);
		}
		grid.addRow(3, new Label("Sources"));
		grid.add(boxes, 1, 3, 3, 1);

		processing.setTooltip(new Tooltip(
			"Export the images as they are filtered in the Processing section, instead of the original pixels"));
		if (sources.stream().anyMatch(soc -> viewer.getFilter(soc).isActive())) grid
			.add(processing, 1, 4, 3, 1);
		grid.add(size, 1, 5, 3, 1);
		getDialogPane().setContent(grid);

		final ButtonType export = new ButtonType("Export",
			ButtonBar.ButtonData.OK_DONE);
		getDialogPane().getButtonTypes().addAll(export, ButtonType.CANCEL);
		final Node button = getDialogPane().lookupButton(export);
		button.disableProperty().bind(Bindings.createBooleanBinding(
			() -> sourceBoxes.stream().noneMatch(CheckBox::isSelected), sourceBoxes
				.stream().map(CheckBox::selectedProperty).toArray(
					Observable[]::new)));

		// The first timepoint is never after the last.
		firstT.valueProperty().addListener((ob, o, n) -> {
			if (n > lastT.getValue()) lastT.getValueFactory().setValue(n);
		});
		lastT.valueProperty().addListener((ob, o, n) -> {
			if (n < firstT.getValue()) firstT.getValueFactory().setValue(n);
		});
		for (Spinner<Integer> spinner : List.of(x, y, width, height, firstT, lastT))
			spinner.valueProperty().addListener((ob, o, n) -> updateSize());
		updateSize();
	}

	private Spinner<Integer> spinner(final int min, final int max,
		final long value)
	{
		final SpinnerValueFactory.IntegerSpinnerValueFactory factory =
			new SpinnerValueFactory.IntegerSpinnerValueFactory(min, max, (int) Math
				.max(min, Math.min(max, value)));
		factory.setConverter(new StringConverter<Integer>() {

			@Override
			public String toString(final Integer number) {
				return number == null ? "" : number.toString();
			}

			@Override
			public Integer fromString(final String text) {
				try {
					return Math.max(min, Math.min(max, Integer.parseInt(text.trim())));
				}
				catch (NumberFormatException e) {
					return factory.getValue();
				}
			}
		});
		final Spinner<Integer> spinner = new Spinner<>(factory);
		spinner.setEditable(true);
		spinner.setPrefWidth(100);
		spinner.focusedProperty().addListener((ob, o, focused) -> {
			if (!focused) commit(spinner);
		});
		return spinner;
	}

	private static void commit(final Spinner<Integer> spinner) {
		final SpinnerValueFactory<Integer> factory = spinner.getValueFactory();
		factory.setValue(factory.getConverter().fromString(spinner.getEditor()
			.getText()));
		spinner.getEditor().setText(factory.getConverter().toString(factory
			.getValue()));
	}

	private void updateSize() {
		final List<SourceAndConverter<?>> selected = getSelectedSources();
		final List<Source<?>> images = selected.stream().map(soc -> viewer
			.getLoadedSource(soc, false)).collect(Collectors.toList());
		final double bytes = (double) width.getValue() * height.getValue() *
			(lastT.getValue() - firstT.getValue() + 1) * images.size() * ImageExport
				.getBytesPerPixel(images);
		size.setText(bytes < 1e9 ? String.format("Size in memory: %.1f MB", bytes /
			1e6) : String.format("Size in memory: %.1f GB", bytes / 1e9));
	}

	private List<SourceAndConverter<?>> getSelectedSources() {
		final List<SourceAndConverter<?>> selected = new ArrayList<>();
		for (int i = 0; i < sources.size(); i++)
			if (sourceBoxes.get(i).isSelected()) selected.add(sources.get(i));
		return selected;
	}

	/** The region in global coordinates, with its last pixels. */
	Interval getRegion() {
		return Intervals.createMinSize(x.getValue(), y.getValue(), 0, width
			.getValue(), height.getValue(), 1);
	}

	/** The channels with the colors and ranges of the viewer. */
	List<ImageExport.Channel> getChannels() {
		final List<ImageExport.Channel> channels = new ArrayList<>();
		for (SourceAndConverter<?> soc : getSelectedSources()) {
			final boolean filter = processing.isSelected();
			final ConverterSetup setup = viewer.getConverterSetups()
				.getConverterSetup(soc);
			// The range is for the filtered image, which can be very different.
			final boolean useRange = filter || !viewer.getFilter(soc).isActive();
			channels.add(new ImageExport.Channel(viewer.getLoadedSource(soc, filter),
				createLut(viewer.getLut(soc), setup), useRange ? setup
					.getDisplayRangeMin() : Double.NaN, setup.getDisplayRangeMax()));
		}
		return channels;
	}

	private static LUT createLut(final LutColorConverter.Lut lut,
		final ConverterSetup setup)
	{
		final int color = setup.getColor().get();
		final byte[][] rgb = new byte[3][256];
		for (int i = 0; i < 256; i++) {
			final int argb = lut == null ? ARGBType.rgba(ARGBType.red(color) * i /
				255, ARGBType.green(color) * i / 255, ARGBType.blue(color) * i / 255,
				255) : lut.colors[i * (lut.colors.length - 1) / 255];
			rgb[0][i] = (byte) ARGBType.red(argb);
			rgb[1][i] = (byte) ARGBType.green(argb);
			rgb[2][i] = (byte) ARGBType.blue(argb);
		}
		return new LUT(rgb[0], rgb[1], rgb[2]);
	}

	private void export(final MarsImagePane pane, final Window owner) {
		for (Spinner<Integer> spinner : List.of(x, y, width, height, firstT, lastT))
			commit(spinner);
		final List<ImageExport.Channel> channels = getChannels();
		final Interval region = getRegion();
		final int first = firstT.getValue();
		final int last = lastT.getValue();
		final String position = "(" + region.min(0) + ", " + region.min(1) + ", " +
			region.dimension(0) + "x" + region.dimension(1) + ")";
		final String title = pane.isMoleculeView() && pane
			.getSelectedMolecule() != null ? "molecule " + pane.getSelectedMolecule()
				.getUID() : "metadata " + pane.getMetadataUID() + " " + position;

		final AbstractMoleculeArchiveFxFrame<?, ?> frame =
			(AbstractMoleculeArchiveFxFrame<?, ?>) pane.getArchive().get()
				.getWindow();
		frame.runTask(() -> {
			try {
				final ImagePlus imp = ImageExport.create(title, channels, region, first,
					last, frame::setProgress);
				SwingUtilities.invokeLater(imp::show);
			}
			catch (OutOfMemoryError e) {
				Platform.runLater(() -> new RoverErrorDialog(owner,
					"There is not enough memory for this region. Select a smaller region or fewer time points.")
						.show());
			}
		}, "Exporting region...");
	}

	// ---------------------------------------------------------------------
	// Regions

	/** The part of the coordinates that has pixels of any source. */
	static Interval getImageRegion(final MarsViewerFX viewer) {
		final int t = viewer.state().getCurrentTimepoint();
		FinalRealInterval bounds = null;
		for (SourceAndConverter<?> soc : viewer.state().getSources()) {
			final Source<?> source = soc.getSpimSource();
			final AffineTransform3D transform = new AffineTransform3D();
			source.getSourceTransform(t, 0, transform);
			final FinalRealInterval image = transform.estimateBounds(source.getSource(
				t, 0));
			bounds = bounds == null ? image : Intervals.union(bounds, image);
		}
		return Intervals.createMinMax(Math.round(bounds.realMin(0)), Math.round(
			bounds.realMin(1)), 0, Math.round(bounds.realMax(0)), Math.round(bounds
				.realMax(1)), 0);
	}

	/** 60% of the view, around the selected molecule if it has a position. */
	private static Interval getInitialRegion(final MarsImagePane pane) {
		final Interval view = pane.currentViewImageCoordinates();
		final double[] position = pane.getMoleculePosition();
		final double centerX = position != null ? position[0] : (view.min(0) + view
			.max(0)) / 2.0;
		final double centerY = position != null ? position[1] : (view.min(1) + view
			.max(1)) / 2.0;
		final double halfWidth = 0.3 * view.dimension(0);
		final double halfHeight = 0.3 * view.dimension(1);
		return Intervals.createMinMax((long) (centerX - halfWidth),
			(long) (centerY - halfHeight), 0, (long) (centerX + halfWidth),
			(long) (centerY + halfHeight), 0);
	}
}
