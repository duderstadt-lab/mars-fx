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

import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiConsumer;

import org.scijava.module.Module;

import de.mpg.biochem.mars.fx.bdv.MarsBdvView;
import de.mpg.biochem.mars.fx.dialogs.CommandPanel;
import de.mpg.biochem.mars.molecule.Molecule;
import net.imglib2.FinalRealInterval;
import net.imglib2.Interval;
import net.imglib2.realtransform.AffineTransform3D;
import net.imglib2.util.Intervals;

import bdv.viewer.Source;

/**
 * Lets the user select the region a command works on with a box over the image.
 * The buttons and the preview in the panel of the command are off meanwhile,
 * so it never runs on another region than the one shown.
 *
 * <p>The region is kept for the other records of the archive, and until the
 * archive is closed for when the command is opened again. The whole image is
 * that of the record shown. The box is only shown again when the user asks for
 * it.
 */
public final class RegionSelector {

	/** What the user selected last. */
	private static class Choice {

		private final Interval box;
		private final boolean whole;
		private final double[] center;

		private Choice(final Interval box, final boolean whole,
			final double[] center)
		{
			this.box = box;
			this.whole = whole;
			this.center = center;
		}
	}

	// By view and class of the command.
	private static final Map<MarsBdvView, Map<Class<?>, Choice>> CHOICES =
		new WeakHashMap<>();

	private final Module command;
	private final boolean offerWhole;
	private final boolean followDna;
	private CompletableFuture<Interval> selection;

	// The last one that is not the whole image, or null.
	private Interval box;
	private boolean whole;
	// Of the DNA the box is for, or null.
	private double[] center;

	/**
	 * @param command the command the region is for.
	 * @param offerWhole whether the user can also choose the whole image. It is
	 *          then used until a region is selected.
	 */
	public RegionSelector(final Module command, final boolean offerWhole) {
		this(command, offerWhole, false);
	}

	private RegionSelector(final Module command, final boolean offerWhole,
		final boolean followDna)
	{
		this.command = command;
		this.offerWhole = offerWhole;
		this.followDna = followDna;
		whole = offerWhole;
	}

	/**
	 * For a command that works on the selected DNA molecule. The region moves
	 * with the selection, so that it is at the same place relative to each DNA.
	 */
	public static RegionSelector forDna(final Module command) {
		return new RegionSelector(command, false, true);
	}

	/**
	 * Shows the box and returns at once. Does nothing if it is already shown.
	 *
	 * @param view the image.
	 * @param selected called in the background with the region and whether it is
	 *          the whole image. Not called if the user cancels.
	 */
	public synchronized void start(final MarsBdvView view,
		final BiConsumer<Interval, Boolean> selected)
	{
		if (selection != null && !selection.isDone()) return;
		final Interval image = getWholeImage(view);
		CommandPanel.setSelecting(command, true);
		final CompletableFuture<Interval> current = view.selectRegion(
			getStartRegion(view, image), image, offerWhole);
		selection = current;
		current.whenCompleteAsync((region, error) -> {
			try {
				if (region == null) return;
				final boolean isWhole = Intervals.equals(region, image);
				choose(view, region, isWhole);
				selected.accept(region, isWhole);
				CommandPanel.refresh(command);
				view.repaintOverlays();
			}
			finally {
				finished(current);
			}
		});
	}

	/** The region selected before, if it is in view. */
	private Interval getStartRegion(final MarsBdvView view,
		final Interval image)
	{
		if (isSelected(view) && box != null) {
			final Interval visible = view.currentViewImageCoordinates();
			final Interval inside = Intervals.intersect(box, image);
			boolean inView = !Intervals.isEmpty(inside);
			for (int d = 0; d < 2; d++) {
				final long middle = (inside.min(d) + inside.max(d)) / 2;
				inView &= visible.min(d) <= middle && middle <= visible.max(d);
			}
			if (inView) return inside;
		}
		return getDefaultRegion(view);
	}

	private synchronized void choose(final MarsBdvView view,
		final Interval region, final boolean isWhole)
	{
		whole = isWhole && offerWhole;
		if (!whole) {
			box = region;
			center = followDna ? getDnaCenter(view) : null;
		}
		remember(view);
	}

	private void remember(final MarsBdvView view) {
		synchronized (CHOICES) {
			CHOICES.computeIfAbsent(view, v -> new HashMap<>()).put(command
				.getClass(), new Choice(box, whole, center));
		}
	}

	/**
	 * Uses what was selected when the command was open before.
	 *
	 * @return the region to start with.
	 */
	public synchronized Interval initialize(final MarsBdvView view) {
		final Choice choice = getChoice(view);
		if (choice != null) {
			box = choice.box;
			whole = choice.whole;
			center = choice.center;
		}
		else if (!offerWhole) {
			box = getDefaultRegion(view);
			center = followDna ? getDnaCenter(view) : null;
		}
		return update(view);
	}

	/**
	 * Removes the box, if it is shown, since it belongs to the record or molecule
	 * shown before.
	 *
	 * @return the region for the record and molecule shown now.
	 */
	public synchronized Interval update(final MarsBdvView view) {
		cancel();
		if (followDna) moveToDna(view);
		return whole ? getBox(view, null) : getBox(view, box);
	}

	/**
	 * The region selected last, also if the whole image is used now. The whole
	 * image if there is none.
	 */
	synchronized Interval getBox(final MarsBdvView view) {
		return getBox(view, box);
	}

	private static Interval getBox(final MarsBdvView view, final Interval box) {
		if (box != null) return box;
		return view.getSourceNames().isEmpty() ? getDefaultRegion(view)
			: getWholeImage(view);
	}

	synchronized boolean isWhole() {
		return whole;
	}

	/** For commands with another input to switch to the whole image. */
	synchronized void setWhole(final MarsBdvView view, final boolean whole) {
		this.whole = whole;
		remember(view);
	}

	/**
	 * Whether the user selected a region or the whole image, now or when the
	 * command was open before.
	 */
	public boolean isSelected(final MarsBdvView view) {
		return getChoice(view) != null;
	}

	private Choice getChoice(final MarsBdvView view) {
		synchronized (CHOICES) {
			final Map<Class<?>, Choice> choices = CHOICES.get(view);
			return choices == null ? null : choices.get(command.getClass());
		}
	}

	private void moveToDna(final MarsBdvView view) {
		final double[] dna = getDnaCenter(view);
		if (dna == null) return;
		// Without a DNA until now, the box is centered on this one.
		if (center == null) center = new double[] { (box.min(0) + box.max(0)) /
			2.0, (box.min(1) + box.max(1)) / 2.0 };
		final long dx = Math.round(dna[0] - center[0]);
		final long dy = Math.round(dna[1] - center[1]);
		box = Intervals.translate(Intervals.translate(box, dx, 0), dy, 1);
		// What is lost by rounding must not add up over many molecules.
		center = new double[] { center[0] + dx, center[1] + dy };
	}

	/** The middle between the ends of the selected DNA, or null. */
	private static double[] getDnaCenter(final MarsBdvView view) {
		final Molecule molecule = view.getSelectedMolecule();
		if (molecule == null) return null;
		final double[] ends = new double[4];
		final String[] names = { "Dna_Top_X1", "Dna_Top_Y1", "Dna_Bottom_X2",
			"Dna_Bottom_Y2" };
		for (int i = 0; i < ends.length; i++) {
			if (!molecule.hasParameter(names[i])) return null;
			ends[i] = molecule.getParameter(names[i]);
			if (Double.isNaN(ends[i])) return null;
		}
		return new double[] { (ends[0] + ends[2]) / 2, (ends[1] + ends[3]) / 2 };
	}

	/**
	 * @throws IllegalStateException if no part of the region is in the image of
	 *           the record shown, which can be smaller than the one it was selected
	 *           in.
	 */
	static void checkInImage(final MarsBdvView view, final Interval region) {
		if (Intervals.isEmpty(Intervals.intersect(region, getWholeImage(view))))
			throw new IllegalStateException(
				"The selected region is outside the image of this record. " +
					"Select another one.");
	}

	private synchronized void finished(
		final CompletableFuture<Interval> finished)
	{
		// Unless another selection was started meanwhile.
		if (selection == finished) CommandPanel.setSelecting(command, false);
	}

	/** Removes the box, if it is shown. */
	public synchronized void cancel() {
		if (selection != null) selection.complete(null);
	}

	/** The central 60% of the region in view, in global coordinates. */
	public static Interval getDefaultRegion(final MarsBdvView view) {
		final Interval visible = view.currentViewImageCoordinates();
		final long width = visible.max(0) - visible.min(0);
		final long height = visible.max(1) - visible.min(1);
		return Intervals.createMinMax((long) (visible.min(0) + width * 0.2),
			(long) (visible.min(1) + height * 0.2), 0, (long) (visible.min(0) +
				width * 0.8), (long) (visible.min(1) + height * 0.8), 0);
	}

	/**
	 * The region that contains all sources at all time points, in global
	 * coordinates. Sources can have different transforms, which change with time
	 * when the drift is corrected.
	 */
	static Interval getWholeImage(final MarsBdvView view) {
		FinalRealInterval bounds = null;
		for (String name : view.getSourceNames()) {
			final Source<?> source = view.getSource(name);
			final Interval image = source.getSource(0, 0);
			final long[] dimensions = view.getSourceDimensions(name);
			final long timePoints = dimensions == null ? 1 : Math.max(1,
				dimensions[dimensions.length - 1]);
			final AffineTransform3D transform = new AffineTransform3D();
			for (int t = 0; t < timePoints; t++) {
				source.getSourceTransform(t, 0, transform);
				final FinalRealInterval box = transform.estimateBounds(image);
				bounds = bounds == null ? box : Intervals.union(bounds, box);
			}
		}
		if (bounds == null) throw new IllegalStateException(
			"There is no image to select a region in.");
		return Intervals.createMinMax((long) Math.floor(bounds.realMin(0)),
			(long) Math.floor(bounds.realMin(1)), 0, (long) Math.ceil(bounds
				.realMax(0)), (long) Math.ceil(bounds.realMax(1)), 0);
	}
}
