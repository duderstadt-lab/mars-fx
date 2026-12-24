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

package de.mpg.biochem.mars.fx.bdv.commands;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Supplier;

import net.imagej.ops.OpService;
import net.imglib2.Interval;
import net.imglib2.RandomAccessibleInterval;
import net.imglib2.realtransform.AffineTransform2D;
import net.imglib2.realtransform.AffineTransform3D;
import net.imglib2.type.NativeType;
import net.imglib2.type.numeric.RealType;
import net.imglib2.util.Intervals;
import net.imglib2.view.Views;

import org.scijava.Initializable;
import org.scijava.ItemVisibility;
import org.scijava.command.Command;
import org.scijava.command.InteractiveCommand;
import org.scijava.command.Previewable;
import org.scijava.convert.ConvertService;
import org.scijava.log.LogService;
import org.scijava.plugin.Parameter;
import org.scijava.plugin.Plugin;
import org.scijava.ui.UIService;
import org.scijava.widget.Button;
import org.scijava.widget.NumberWidget;

import bdv.viewer.Source;
import de.mpg.biochem.mars.fx.bdv.BlockLoader;
import de.mpg.biochem.mars.fx.bdv.DnaMolecule.DnaRoi;
import de.mpg.biochem.mars.fx.bdv.MarsBdvOverlay;
import de.mpg.biochem.mars.fx.bdv.MarsBdvView;
import de.mpg.biochem.mars.fx.dialogs.RegionCommand;
import de.mpg.biochem.mars.image.DNAFinder;
import de.mpg.biochem.mars.image.DNASegment;

/**
 * Finds the location of DNA molecules that are aligned in one direction, by
 * default vertically, within the specified length range. Calculates the gradient
 * of the image in this direction and applies a DoG filter. Then a search for
 * pairs of positive and negative peaks is conducted. Aligned pairs within the range provided that have signal all the
 * way between them are considered DNA molecules. The ends are fit with subpixel
 * accuracy. The DNAs are added to the ROI Manager, where they can be edited.
 *
 * @author Karl Duderstadt
 */
@Plugin(type = Command.class, label = "Bdv DNA Finder")
public class MarsDNAFinderBdvCommand extends InteractiveCommand implements Command,
	Initializable, Previewable, RegionCommand
{

	/**
	 * SERVICES
	 */
	@Parameter
	private LogService logService;

	@Parameter
	private OpService opService;

	@Parameter
	private UIService uiService;
	
	@Parameter
	private ConvertService convertService;

	private MarsBdvView bdvView;
	
	// Gets the UID of the metadata record and the DNAs found on it.
	private BiConsumer<String, List<DnaRoi>> receiver;

	// A typical DNA drawn by the user, or null.
	private Supplier<DNASegment> drawnDna = () -> null;

	/**
	 * INPUT SETTINGS
	 */

	@Parameter(visibility = ItemVisibility.MESSAGE, style = "groupLabel",
		persist = false)
	private String inputGroup = "Input";

	@Parameter(visibility = ItemVisibility.MESSAGE,
		style = "group:Input, align:center", persist = false)
	private String inputDetails = "Images with DNA molecules aligned in one direction";

	@Parameter(visibility = ItemVisibility.MESSAGE, style = "image, group:Input",
		persist = false)
	private String inputFigure = "DNAImageInput.png";
	
	@Parameter(label = "Source", choices = { "a", "b", "c" },
		style = "group:Input", persist = false)
	private String source = "";
	
	@Parameter(visibility = ItemVisibility.MESSAGE,
			style = "group:Input, align:center", persist = false)
	private String region = "";
	
	@Parameter(label = "Select region", style = "group:Input, align:center",
			description = "Select region to search for DNAs",
			callback = "selectRegion", persist = false)
	private Button regionSelectionButton;

	/**
	 * FINDER SETTINGS
	 */

	@Parameter(visibility = ItemVisibility.MESSAGE, style = "groupLabel")
	private String findGroup = "Find";

	@Parameter(label = "DNA length (pixels)", min = "1", style = "group:Find")
	private int optimalDNALength = 38;

	@Parameter(label = "Angle (degrees)", min = "0", max = "360",
		description = "Direction from the start to the end of the DNAs: 0 is right, 90 is down, 180 is left, 270 is up",
		style = "group:Find")
	private double angle = 90;

	@Parameter(label = "Use length and angle of drawn DNA",
		description = "Uses those of the DNA selected in the ROI Manager, or else of the ones that were drawn",
		style = "group:Find, align:center", callback = "useDrawnDna",
		persist = false)
	private Button drawnDnaButton;

	@Parameter(label = "Length tolerance (pixels)", min = "0",
		description = "DNAs can be this much shorter or longer",
		style = "group:Find")
	private int yDNAEndSearchRadius = 6;

	// Not named threshold, which was saved in pixel values.
	@Parameter(label = "Threshold (x noise)", min = "0.5", stepSize = "0.5",
		description = "How clearly the ends have to stand out from the noise in the image. Lower it to find dimmer DNAs.",
		style = "group:Find")
	private double noiseThreshold = 5;

	@Parameter(label = "Continuity", min = "0", max = "1", stepSize = "0.05",
		description = "Signal of the weakest part of a DNA relative to its ends. Raise it to leave out pairs of spots, 0 accepts all pairs.",
		style = NumberWidget.SLIDER_STYLE + ", group:Find")
	private double minimumContinuity = 0.5;

	/**
	 * ADVANCED SETTINGS
	 */
	@Parameter(visibility = ItemVisibility.MESSAGE, style = "groupLabel")
	private String advancedGroup = "Advanced";

	@Parameter(label = "Maximum tilt (pixels)", min = "0",
		description = "How far the ends of a DNA can deviate to the side of its direction",
		style = "group:Advanced")
	private int maximumTilt = 3;

	@Parameter(label = "DNA separation (pixels)", min = "1",
		description = "Smallest distance between the ends of different DNAs",
		style = "group:Advanced")
	private int minimumDistance = 6;

	@Parameter(label = "Gaussian Smoothing Sigma", min = "0.5", stepSize = "0.5",
		style = "group:Advanced")
	private double gaussSigma = 2;

	@Parameter(label = "DoG radius", min = "0.5", stepSize = "0.5",
		style = "group:Advanced")
	private double dogFilterRadius = 2;

	@Parameter(label = "Fit radius", min = "1",
		description = "Size of the region used to fit the ends",
		style = "group:Advanced")
	private int fitRadius = 4;

	/**
	 * Global Settings
	 */

	@Parameter(visibility = ItemVisibility.INVISIBLE, persist = false,
		callback = "previewChanged")
	private boolean preview = false;
	
	@Parameter(label = "Add to ROI Manager",
			description = "Lists the DNAs in the ROI Manager, where they can be edited before molecules are created",
			callback = "addToRoiManager", persist = false)
	private Button addDNAsButton;

	//@Parameter(label = "Label", style = ChoiceWidget.RADIO_BUTTON_VERTICAL_STYLE +
	//	", group:Preview", choices = { "Median intensity", "Variance intensity" })
	//private String previewLabelType;

	//@Parameter(label = "Timeout (s)", style = "group:Preview")
	//private int previewTimeout = 10;
	
	private Interval interval;
	private DnaMoleculePreviewOverlay previewOverlay;
	private final RegionSelector regionSelector = new RegionSelector(this,
		true);
	private boolean activeOverlay = false;
	private volatile List<DNASegment> segments;

	@Override
	public void initialize() {
		if (bdvView == null) return;
		SourceChoices.initialize(this, bdvView);
		interval = regionSelector.initialize(bdvView);
	}

	@Override
	public void run() {
		//DNA finding is triggered when the timepoint is changed in the overlay.
		//the overlay is added when preview is on.
	}

	@SuppressWarnings("unchecked")
	private <T extends RealType<T> & NativeType<T>> List<DNASegment> findDNAsInT(int t)
	{
		Source<T> bdvSource = (Source<T>) bdvView.getSource(source);
		
		//Remove the Z dimension
		RandomAccessibleInterval<T> img = Views.hyperSlice(bdvSource.getSource(t, 0), 2, 0);

		DNAFinder<T> dnaFinder = new DNAFinder<>(opService);
		dnaFinder.setGaussianSigma(gaussSigma);
		dnaFinder.setOptimalDNALength(optimalDNALength);
		dnaFinder.setMinimumDistance(minimumDistance);
		dnaFinder.setXDNAEndSearchRadius(maximumTilt);
		dnaFinder.setYDNAEndSearchRadius(yDNAEndSearchRadius);
		dnaFinder.setDogFilterRadius(dogFilterRadius);
		dnaFinder.setThresholdInNoiseUnits(true);
		dnaFinder.setThreshold(noiseThreshold);
		dnaFinder.setMinimumContinuity(minimumContinuity);
		dnaFinder.setFit(true);
		dnaFinder.setFitRadius(fitRadius);
		
		final AffineTransform3D bdvSourceTransform = new AffineTransform3D();
		bdvSource.getSourceTransform(t, 0, bdvSourceTransform);
		dnaFinder.setAngle(toSourceAngle(angle, bdvSourceTransform));
		
		Interval localInterval = BdvSourceIntervals.globalToSource(interval, bdvSourceTransform, img);
		if (Intervals.isEmpty(localInterval)) return new ArrayList<DNASegment>();
		BlockLoader.load(bdvSource, t, localInterval);
		RandomAccessibleInterval<T> imgView = Views.interval(img, localInterval);
		
		List<DNASegment> dnas = dnaFinder.findDNAs(imgView, imgView, t, 1);
		
	  //Now we transform from the original image coordinates to the BDV view coordinates.
		for (DNASegment dna : dnas) {
			double[] source = new double[] { dna.getX1(), dna.getY1(), 0 };
			double[] target = new double[3];
			bdvSourceTransform.apply(source, target);
			dna.setX1(target[0]);
			dna.setY1(target[1]);
			
			source[0] = dna.getX2();
			source[1] = dna.getY2();
			bdvSourceTransform.apply(source, target);
			dna.setX2(target[0]);
			dna.setY2(target[1]);
		}
		
		return dnas;
	}
	

	/** The angle in the source, which can be rotated or mirrored in the view. */
	private static double toSourceAngle(final double angle,
		final AffineTransform3D sourceTransform)
	{
		final double[] start = new double[3], end = new double[3];
		sourceTransform.applyInverse(start, new double[3]);
		sourceTransform.applyInverse(end, new double[] { Math.cos(Math.toRadians(
			angle)), Math.sin(Math.toRadians(angle)), 0 });
		return new DNASegment(start[0], start[1], end[0], end[1]).getAngle();
	}

	@Override
	public void preview() {
		if (preview) {
			if (previewOverlay == null) previewOverlay = new DnaMoleculePreviewOverlay();
			if (!activeOverlay) {
				bdvView.showOverlay(previewOverlay, "DNA-Preview");
				activeOverlay = true;
			}
			else bdvView.repaintOverlays();
		}
	}
	
	@Override
	public void cancel() {
		regionSelector.cancel();
		SourceChoices.remember(this, bdvView);
		if (activeOverlay && previewOverlay != null) bdvView.removeOverlay(previewOverlay);
		activeOverlay = false;
	}
	
	/** Called when the {@link #preview} parameter value changes. */
	protected void previewChanged() {
		if (!preview) cancel();
	}
	
	@Override
	public void recordChanged() {
		SourceChoices.update(this, bdvView);
		interval = regionSelector.update(bdvView);
		// They belong to the record shown before.
		segments = null;
		bdvView.repaintOverlays();
	}

	@Override
	public boolean isRegionSelected() {
		return regionSelector.isSelected(bdvView);
	}

	@Override
	public void selectRegion() {
		regionSelector.start(bdvView, (selected, wholeImage) -> interval = selected);
	}
	
	/** Called when the button below the angle is pressed. */
	protected void useDrawnDna() {
		final DNASegment drawn = drawnDna.get();
		if (drawn == null) throw new IllegalStateException(
			"There is no drawn DNA. Draw a typical one with Draw DNAs first, or select one in the ROI Manager.");
		optimalDNALength = (int) Math.max(1, Math.round(drawn.getLength()));
		angle = Math.round(drawn.getAngle() * 10) / 10.0;
		preview();
	}

	protected void addToRoiManager() {
		//save the current settings to the PrefService 
		//so they are reloaded the next time the command is opened.
		saveInputs();
		final List<DNASegment> found = segments;
		final List<DnaRoi> rois = new ArrayList<>();
		final DnaRoi.Origin origin = new DnaRoi.Origin(getInfo().getLabel(),
			describeInputs());
		if (found != null) for (DNASegment dna : found)
			if (!Double.isNaN(dna.getX1() + dna.getY1() + dna.getX2() + dna.getY2()))
				rois.add(new DnaRoi(dna, origin));
		if (rois.isEmpty()) throw new IllegalStateException(
			"No DNAs found. Switch on Preview to see which DNAs are found at the current time point.");
		receiver.accept(bdvView.getMetadataUID(), rois);
		// The preview would cover the DNAs while they are edited.
		segments = null;
		preview = false;
		if (activeOverlay) bdvView.removeOverlay(previewOverlay);
		activeOverlay = false;
	}
	
	/** The settings, for the log. */
	private Map<String, String> describeInputs() {
		final Map<String, String> inputs = new LinkedHashMap<>();
		inputs.put("Region", "(" + interval.min(0) + ", " + interval.min(1) + ") to (" + interval.max(0) + ", " + interval.max(1) + ")");
		inputs.put("Source", source);
		inputs.put("Gaussian smoothing sigma", String.valueOf(
			this.gaussSigma));
		inputs.put("DoG radius", String.valueOf(dogFilterRadius));
		inputs.put("Threshold (x noise)", String.valueOf(noiseThreshold));
		inputs.put("Minimum continuity", String.valueOf(minimumContinuity));
		inputs.put("Minimum distance", String.valueOf(minimumDistance));
		inputs.put("Optimal DNA length", String.valueOf(
			optimalDNALength));
		inputs.put("Angle", String.valueOf(angle));
		inputs.put("DNA end search radius Y", String.valueOf(
			yDNAEndSearchRadius));
		inputs.put("Maximum tilt", String.valueOf(maximumTilt));
		inputs.put("Fit radius", String.valueOf(fitRadius));
		return inputs;
	}
	
	public class DnaMoleculePreviewOverlay extends MarsBdvOverlay {
		private Color intersectionFillColor = new Color( 0x88994499, true );
		//https://github.com/bigdataviewer/bigdataviewer-core/blob/9d54b96f2b789ccd21e828db17cd41944bd18704/src/main/java/bdv/tools/boundingbox/TransformedBoxOverlay.java
		
		public DnaMoleculePreviewOverlay() {}

		@Override
		protected void draw(Graphics2D g) {
			AffineTransform2D transform = new AffineTransform2D();
			getCurrentTransform2D(transform);
			
			Interval selection = selectionToViewTransform(transform);
			g.setPaint( intersectionFillColor );
			g.fillRect((int) selection.min(0), (int) selection.min(1), (int)(selection.max(0) - selection.min(0)), (int)(selection.max(1) - selection.min(1)));
			
			// The other one can be set to null meanwhile.
			final List<DNASegment> found = findDNAsInT(getTimePointIndex());
			segments = found;
		  
			if (found.size() > 0) {
				for (DNASegment segment : found) {
					if (Double.isNaN(segment.getX1()) || Double.isNaN(segment.getY1()) || Double.isNaN(segment
						.getX2()) || Double.isNaN(segment.getY2())) return;
	
					final double[] globalCoords = new double[] { segment.getX1(), segment.getY1() };
					final double[] viewerCoords = new double[2];
					transform.apply(globalCoords, viewerCoords);
	
					int xSource = (int) Math.round(viewerCoords[0]);
					int ySource = (int) Math.round(viewerCoords[1]);
	
					final double[] globalCoords2 = new double[] { segment
						.getX2(), segment.getY2() };
					final double[] viewerCoords2 = new double[2];
					transform.apply(globalCoords2, viewerCoords2);
	
					int xTarget = (int) Math.round(viewerCoords2[0]);
					int yTarget = (int) Math.round(viewerCoords2[1]);
	
					g.setColor(getColor());
					g.setStroke(new BasicStroke(2));
					g.drawLine(xSource, ySource, xTarget, yTarget);
				}
			}
		}
		
		private Interval selectionToViewTransform(AffineTransform2D transform) {
			final double[] globalCoords = new double[] {interval.min(0), interval.min(1)};
			final double[] viewerCoords = new double[2];
			transform.apply(globalCoords, viewerCoords);

			int x1 = (int) Math.round(viewerCoords[0]);
			int y1 = (int) Math.round(viewerCoords[1]);

			final double[] globalCoords2 = new double[] { interval.max(0), interval.max(1) };
			final double[] viewerCoords2 = new double[2];
			transform.apply(globalCoords2, viewerCoords2);

			int x2 = (int) Math.round(viewerCoords2[0]);
			int y2 = (int) Math.round(viewerCoords2[1]);
			
			return Intervals.createMinMax( (long) x1, (long) y1, 
        														 (long) x2, (long) y2);
		}

	}
	
	/** The viewer this command was opened from. */
	public void setBdvView(MarsBdvView bdvView) {
		this.bdvView = bdvView;
	}

	public MarsBdvView getBdvView() {
		return bdvView;
	}

	/**
	 * Sets what gets the DNAs that are found, with the UID of their metadata
	 * record. Called on another thread than the JavaFX one.
	 */
	public void setReceiver(final BiConsumer<String, List<DnaRoi>> receiver) {
		this.receiver = receiver;
	}

	/**
	 * Sets what gives a typical DNA drawn by the user, whose length and angle can
	 * be used, or null if there is none. Called on another thread than the JavaFX
	 * one.
	 */
	public void setDrawnDna(final Supplier<DNASegment> drawnDna) {
		this.drawnDna = drawnDna;
	}
}
