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

import bdv.viewer.Source;
import de.mpg.biochem.mars.fx.bdv.MarsBdvView;
import de.mpg.biochem.mars.fx.dialogs.ImageCommand;
import de.mpg.biochem.mars.image.MarsImageUtils;
import de.mpg.biochem.mars.image.Peak;
import de.mpg.biochem.mars.image.PeakShape;
import de.mpg.biochem.mars.image.PeakTracker;
import de.mpg.biochem.mars.metadata.MarsBdvSource;
import de.mpg.biochem.mars.metadata.MarsMetadata;
import de.mpg.biochem.mars.n5.MarsN5SourceLoader;
import de.mpg.biochem.mars.molecule.Molecule;
import de.mpg.biochem.mars.molecule.MoleculeArchive;
import de.mpg.biochem.mars.molecule.MoleculeArchiveIndex;
import de.mpg.biochem.mars.molecule.MoleculeArchiveProperties;
import de.mpg.biochem.mars.object.MartianObject;
import de.mpg.biochem.mars.table.MarsTable;
import de.mpg.biochem.mars.util.LogBuilder;
import de.mpg.biochem.mars.util.MarsUtil;
import ij.gui.PolygonRoi;
import ij.gui.Roi;
import ij.process.FloatPolygon;
import net.imagej.ops.OpService;
import net.imglib2.Interval;
import net.imglib2.IterableInterval;
import net.imglib2.RandomAccessibleInterval;
import net.imglib2.RealLocalizable;
import net.imglib2.algorithm.labeling.ConnectedComponents.StructuringElement;
import net.imglib2.algorithm.neighborhood.HyperSphereShape;
import net.imglib2.interpolation.randomaccess.NLinearInterpolatorFactory;
import net.imglib2.outofbounds.OutOfBoundsMirrorFactory;
import net.imglib2.outofbounds.OutOfBoundsMirrorFactory.Boundary;
import net.imglib2.realtransform.AffineTransform2D;
import net.imglib2.realtransform.AffineTransform3D;
import net.imglib2.realtransform.RealViews;
import net.imglib2.realtransform.Scale;
import net.imglib2.roi.IterableRegion;
import net.imglib2.roi.Masks;
import net.imglib2.roi.Regions;
import net.imglib2.roi.geom.GeomMasks;
import net.imglib2.roi.geom.real.Polygon2D;
import net.imglib2.roi.geom.real.WritableBox;
import net.imglib2.roi.geom.real.WritablePolygon2D;
import net.imglib2.roi.labeling.ImgLabeling;
import net.imglib2.roi.labeling.LabelRegion;
import net.imglib2.roi.labeling.LabelRegions;
import net.imglib2.type.NativeType;
import net.imglib2.type.logic.BitType;
import net.imglib2.type.logic.BoolType;
import net.imglib2.type.numeric.RealType;
import net.imglib2.type.numeric.integer.UnsignedShortType;
import net.imglib2.util.Intervals;
import net.imglib2.util.Util;
import net.imglib2.view.IntervalView;
import net.imglib2.view.Views;
import org.scijava.Initializable;
import org.scijava.ItemVisibility;
import org.scijava.app.StatusService;
import org.scijava.command.Command;
import org.scijava.command.DynamicCommand;
import org.scijava.command.InteractiveCommand;
import org.scijava.command.Previewable;
import org.scijava.convert.ConvertService;
import org.scijava.log.LogService;
import org.scijava.module.MutableModuleItem;
import org.scijava.plugin.Parameter;
import org.scijava.plugin.Plugin;
import org.scijava.ui.UIService;
import org.scijava.util.DoubleArray;
import org.scijava.widget.Button;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

@Plugin(type = Command.class, label = "Bdv Object Integrator")
public class MarsObjectIntegrationBdvCommand extends DynamicCommand implements Command,
Initializable, Previewable, ImageCommand
{

	/**
	 * SERVICES
	 */
	@Parameter
	private LogService logService;
	
	@Parameter
	private ConvertService convertService;
	
	@Parameter
	private OpService opService;
	
	@Parameter
	private UIService uiService;

	@Parameter
	private StatusService statusService;
	
	/**
	 * IMAGE
	 */
	private MarsBdvView bdvView;
	
	private MoleculeArchive<Molecule, MarsMetadata, MoleculeArchiveProperties<Molecule, MarsMetadata>, MoleculeArchiveIndex<Molecule, MarsMetadata>> archive;

	/**
	 * INPUT SETTINGS
	 */
	
	@Parameter(visibility = ItemVisibility.MESSAGE, style = "groupLabel",
		persist = false)
	private String inputGroup = "Input";

	@Parameter(label = "Source", choices = { "a", "b", "c" },
		style = "group:Input", persist = false)
	private String source = "";

	@Parameter(label = "Background integration radius")
	private long radius = 10;

	@Parameter(label = "All Objects")
	private boolean integrateAll = false;

	@Parameter(label = "Threads", required = false, min = "1", max = "120")
	private int nThreads = Math.max(1, Runtime.getRuntime().availableProcessors() - 2);

	@Parameter(visibility = ItemVisibility.MESSAGE, style = "groupLabel",
		persist = false)
	private String boundariesGroup = "Boundaries (pixels)";

	@Parameter(label = "X0")
	private int X0 = 0;

	@Parameter(label = "Y0")
	private int Y0 = 0;

	@Parameter(label = "Width")
	private int width = 1024;

	@Parameter(label = "Height")
	private int height = 1024;

	private AtomicInteger progressInteger = new AtomicInteger(0);

	private Set<String> sourceNotPresent = new HashSet<>();

	private Interval imgInterval;

	private String objectUID;

	// Integration reads every pixel of a shape, so sources must be loaded
	// non-volatile (not the viewer's volatile sources) or partially-loaded
	// tiles would silently drop regions from the integration. Sources are
	// loaded here directly, independent of which metadata record the BDV
	// viewer happens to have displayed, so integrate-all covers every record.
	// The loader uses the blocks of the viewer for the records it has open.
	private final MarsN5SourceLoader sourceLoader = new MarsN5SourceLoader();
	private final Map<String, Map<String, Source>> recordSources = new HashMap<>();

	@Override
	public void initialize() {
		final MutableModuleItem<String> channelItems = getInfo().getMutableInput(
			"source", String.class);
		channelItems.setChoices(bdvView.getSourceNames());
	}

	// Loads all N5 sources for a metadata record up front, single-threaded.
	// integrateObjectInT only reads from recordSources afterward, so the
	// concurrent per-object/per-timepoint tasks never race on the loader.
	private void preloadSources(MarsMetadata meta) {
		if (meta == null || recordSources.containsKey(meta.getUID())) return;
		Map<String, Source> byName = new HashMap<>();
		for (MarsBdvSource marsSource : meta.getBdvSources()) {
			if (marsSource.isN5()) {
				try {
					byName.put(marsSource.getName(), sourceLoader.loadN5Source(
						marsSource, meta));
				}
				catch (IOException e) {
					e.printStackTrace();
				}
			}
		}
		recordSources.put(meta.getUID(), byName);
	}

	private Source getPreloadedSource(String metaUID, String sourceName) {
		Map<String, Source> byName = recordSources.get(metaUID);
		return (byName == null) ? null : byName.get(sourceName);
	}
	
	@Override
	public void recordChanged() {
		SourceChoices.update(this, bdvView);
		moleculeChanged();
	}

	@Override
	public void moleculeChanged() {
		final Molecule selected = bdvView.getSelectedMolecule();
		if (selected != null) objectUID = selected.getUID();
	}

	@Override
	public void run() {
		archive.getWindow().lock();
		//save the current settings to the PrefService
		//so they are reloaded the next time the command is opened.
		saveInputs();
		archive.getWindow().updateLockMessage((integrateAll) ? "Integrating objects" : "Integrating object");
		imgInterval = Intervals.createMinMax(X0, Y0, X0 + width - 1,
				Y0 + height - 1);

		if (integrateAll) {
			//Preload sources for every referenced metadata record sequentially,
			//before any concurrent integration tasks start reading them.
			Set<String> metaUIDs = new HashSet<>();
			archive.molecules().forEach(object -> metaUIDs.add(object.getMetadataUID()));
			metaUIDs.forEach(uid -> preloadSources(archive.getMetadata(uid)));

			//Integrate all with one thread per object
			List<Runnable> tasks = new ArrayList<>();
			archive.molecules().forEach( object -> tasks.add(() -> integrateObject((MartianObject) object)));
			MarsUtil.threadPoolBuilder(statusService, logService, () -> {
				archive.getWindow().setProgress((double) progressInteger.get() / archive.getNumberOfMolecules());
			}, tasks, nThreads);
		} else {
			//Integrate just one object
			MartianObject object = (MartianObject) archive.get(objectUID);
			preloadSources(archive.getMetadata(object.getMetadataUID()));
			integrateObject(object);
		}

		LogBuilder builder = new LogBuilder();
		String log = LogBuilder.buildTitleBlock(getInfo().getLabel());
		addInputParameterLog(builder);
		log += builder.buildParameterList();

		String successMessage = log + "\n" + LogBuilder.endBlock(true);
		String failMessage = log + "Requested source " + source + " does not exist.\n" + LogBuilder.endBlock(false);

		if (integrateAll)
			archive.metadata().forEach(metadata -> {
				if (sourceNotPresent.contains(metadata.getUID()))
					metadata.logln(failMessage);
				else
					metadata.logln(successMessage);
			});
		else archive.getMetadata(bdvView.getMetadataUID()).logln(successMessage);
		archive.getWindow().unlock();
		sourceLoader.close();
	}

	private void integrateObject(MartianObject object) {
		ConcurrentMap<Integer, Double> tToShapeSum = new ConcurrentHashMap<>();
		ConcurrentMap<Integer, Double> tToPixelMedianBackground = new ConcurrentHashMap<>();
		ConcurrentMap<Integer, Double> tToShapeIntensity = new ConcurrentHashMap<>();
		if (integrateAll) {
			for (int t : object.getShapeKeys()) integrateObjectInT(t, object, tToShapeSum, tToPixelMedianBackground, tToShapeIntensity);
		} else {
			List<Runnable> tasks = new ArrayList<>();
			for (int t : object.getShapeKeys()) tasks.add(() -> integrateObjectInT(t, object, tToShapeSum, tToPixelMedianBackground, tToShapeIntensity));
			MarsUtil.threadPoolBuilder(statusService, logService, () -> {
				archive.getWindow().setProgress((double) progressInteger.get() / object.getShapeKeys().size());
			}, tasks, nThreads);
		}
		//Add sum, median pixel background, and intensity (sum - medianPixelBG * numPixels...) to table
		object.getTable().rows().forEach(row -> {
			int theT = (int)row.getValue("T");
			row.setValue(source + "_Median_Background_Pixel", tToPixelMedianBackground.getOrDefault(theT, Double.NaN));
			row.setValue(source + "_Sum_Pixels", tToShapeSum.getOrDefault(theT, Double.NaN));
			row.setValue(source + "_Intensity", tToShapeIntensity.getOrDefault(theT, Double.NaN));
		});
	}

	@SuppressWarnings("unchecked")
	private <T extends RealType<T> & NativeType<T>> void integrateObjectInT(
			int t, MartianObject object, ConcurrentMap<Integer, Double> tToShapeSum, ConcurrentMap<Integer, Double> tToPixelMedianBackground, ConcurrentMap<Integer, Double> tToShapeIntensity)
	{
		Source<T> bdvSource = (Source<T>) getPreloadedSource(object.getMetadataUID(), source);
		if (bdvSource == null) {
			sourceNotPresent.add(object.getMetadataUID());
			return;
		}

		//Remove the Z dimension
		RandomAccessibleInterval<T> img = Views.hyperSlice(bdvSource.getSource(t, 0), 2, 0);

		//Shapes are stored in global BDV coordinates while img holds the
		//untransformed pixels of the source. Map the shape into the local pixel
		//frame of this source before sampling.
		final AffineTransform3D bdvSourceTransform = new AffineTransform3D();
		bdvSource.getSourceTransform(t, 0, bdvSourceTransform);

		PeakShape globalShape = object.getShape(t);
		final double[] shapeX = new double[globalShape.x.length];
		final double[] shapeY = new double[globalShape.y.length];
		final double[] global = new double[3];
		final double[] local = new double[3];
		for (int i = 0; i < shapeX.length; i++) {
			global[0] = globalShape.x[i];
			global[1] = globalShape.y[i];
			global[2] = 0;
			bdvSourceTransform.applyInverse(local, global);
			shapeX[i] = local[0];
			shapeY[i] = local[1];
		}
		PeakShape shape = new PeakShape(shapeX, shapeY);

		//Find shape boundaries that define integration interval
		double xmin = Double.POSITIVE_INFINITY;
		double xmax = Double.NEGATIVE_INFINITY;
		for (double x: shape.x) {
			if (x < xmin) xmin = x;
			if (x > xmax) xmax = x;
		}

		double ymin = Double.POSITIVE_INFINITY;
		double ymax = Double.NEGATIVE_INFINITY;
		for (double y: shape.y) {
			if (y < ymin) ymin = y;
			if (y > ymax) ymax = y;
		}

		Interval integrationInterval = Intervals.createMinMax((long) xmin - radius, (long) ymin - radius, (long) xmax + radius, (long) ymax + radius);

		//remove regions outside imgInterval. For example, on other half of dual view.
		Interval finalInterval = Intervals.intersect(imgInterval, integrationInterval);
		img = Views.interval(img, finalInterval);

		//Sum pixels inside shape
		final WritablePolygon2D polygon = GeomMasks.closedPolygon2D(shape.x, shape.y);
		final IterableRegion<BoolType> region = Masks.toIterableRegion(polygon);
		IterableInterval<T> neighborhood = Regions.sample(region, Views.extendMirrorDouble(img));
		final DoubleArray intensities = new DoubleArray();
		for ( final T pixel : neighborhood )
		{
			final double val = pixel.getRealDouble();
			if ( Double.isNaN( val ) )
				continue;
			intensities.addValue( val );
		}

		double sum;
		if ( intensities.isEmpty() ) sum = Double.NaN;
		else
		{
			sum = 0;
			for ( int i = 0; i < intensities.size(); i++ )
				sum += intensities.getArray()[ i ];
		}
		tToShapeSum.put(t, sum);

		//find median in pixel values in local background surrounding shape
		final WritableBox innerBox = GeomMasks.closedBox(new double[] { xmin, ymin }, new double[] { xmax, ymax });
		final WritableBox outerBox = GeomMasks.closedBox(new double[] { xmin - radius, ymin - radius}, new double[] { xmax + radius, ymax + radius });
		final IterableRegion<BoolType> backgroundRegion = Masks.toIterableRegion(outerBox.minus(innerBox));
		IterableInterval<T> backgroundNeighborhood = Regions.sample(backgroundRegion, Views.extendMirrorDouble(img));
		final DoubleArray backgroundPixels = new DoubleArray();
		for ( final T pixel : backgroundNeighborhood )
		{
			final double val = pixel.getRealDouble();
			if ( Double.isNaN( val ) )
				continue;
			backgroundPixels.addValue( val );
		}
		Util.quicksort( backgroundPixels.getArray(), 0, backgroundPixels.size() - 1 );

		final double medianBackgroundPixelValue = Double.valueOf( backgroundPixels.getArray()[ backgroundPixels.size() / 2 ] );
		tToPixelMedianBackground.put(t, medianBackgroundPixelValue);

		//Calculate background subtracted intensity
		tToShapeIntensity.put(t, Double.valueOf( sum - medianBackgroundPixelValue * intensities.size() ));

		progressInteger.incrementAndGet();
	}
	
	private void addInputParameterLog(LogBuilder builder) {
		builder.addParameter("Source", source);
	}
	
	/** The viewer this command was opened from. */
	public void setBdvView(MarsBdvView bdvView) {
		this.bdvView = bdvView;
	}

	public MarsBdvView getBdvView() {
		return bdvView;
	}

	public void setArchive(MoleculeArchive<Molecule, MarsMetadata, MoleculeArchiveProperties<Molecule, MarsMetadata>, MoleculeArchiveIndex<Molecule, MarsMetadata>> archive) {
		this.archive = archive;
	}
	
	public MoleculeArchive<Molecule, MarsMetadata, MoleculeArchiveProperties<Molecule, MarsMetadata>, MoleculeArchiveIndex<Molecule, MarsMetadata>> getArchive() {
		return archive;
	}

	public void setSelectedObjectUID(String objectUID) {
		this.objectUID = objectUID;
	}

	public String getSelectedObjectUID() {
		return this.objectUID;
	}
}

