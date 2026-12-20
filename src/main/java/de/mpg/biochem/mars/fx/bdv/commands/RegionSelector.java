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

import java.util.concurrent.CompletableFuture;
import java.util.function.BiConsumer;

import org.scijava.module.Module;

import de.mpg.biochem.mars.fx.bdv.MarsBdvView;
import de.mpg.biochem.mars.fx.dialogs.CommandDialog;
import net.imglib2.FinalRealInterval;
import net.imglib2.Interval;
import net.imglib2.realtransform.AffineTransform3D;
import net.imglib2.util.Intervals;

import bdv.viewer.Source;

/**
 * Lets the user select the region a command works on with a box over the image.
 * The buttons and the preview in the window of the command are off meanwhile,
 * so it never runs on another region than the one shown.
 */
public final class RegionSelector {

	private final Module command;
	private final boolean offerWhole;
	private CompletableFuture<Interval> selection;

	/**
	 * @param command the command the region is for.
	 * @param offerWhole whether the user can also choose the whole image.
	 */
	public RegionSelector(final Module command, final boolean offerWhole) {
		this.command = command;
		this.offerWhole = offerWhole;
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
		CommandDialog.setSelecting(command, true);
		final CompletableFuture<Interval> current = view.selectRegion(
			getDefaultRegion(view), image, offerWhole);
		selection = current;
		current.whenCompleteAsync((region, error) -> {
			try {
				if (region == null) return;
				selected.accept(region, Intervals.equals(region, image));
				CommandDialog.refresh(command);
				view.repaintOverlays();
			}
			finally {
				finished(current);
			}
		});
	}

	private synchronized void finished(
		final CompletableFuture<Interval> finished)
	{
		// Unless another selection was started meanwhile.
		if (selection == finished) CommandDialog.setSelecting(command, false);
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
