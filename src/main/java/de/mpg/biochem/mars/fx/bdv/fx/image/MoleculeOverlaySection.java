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

import java.awt.geom.Line2D;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Function;

import de.mpg.biochem.mars.fx.bdv.fx.ViewerOverlay;
import de.mpg.biochem.mars.molecule.Molecule;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.effect.BlurType;
import javafx.scene.effect.DropShadow;
import javafx.scene.effect.Effect;
import javafx.scene.paint.Color;

/**
 * A section with an overlay that shows the selected molecule or all molecules
 * of the record. What is drawn for each molecule is worked out once, on a
 * background thread if it is for all of them, so drawing stays fast.
 *
 * @param <T> what is drawn for one molecule.
 */
public abstract class MoleculeOverlaySection<T> extends ImageSection implements
	ViewerOverlay
{

	/** How far from a line it can be clicked, in pixels on screen. */
	protected static final double CLICK_TOLERANCE = 5;

	private static final Effect HIGHLIGHT = new DropShadow(BlurType.GAUSSIAN,
		Color.WHITE, 3, 0.7, 0, 0);

	private static final class Item<T> {

		final String uid;
		final T value;

		Item(final String uid, final T value) {
			this.uid = uid;
			this.value = value;
		}
	}

	/** A molecule under the mouse. */
	static final class Hit {

		final String uid;
		final double distance;

		Hit(final String uid, final double distance) {
			this.uid = uid;
			this.distance = distance;
		}
	}

	private final AtomicLong generation = new AtomicLong();
	private Item<T> selected;
	// Null unless all molecules are loaded.
	private List<Item<T>> all;

	protected MoleculeOverlaySection(final MarsImagePane pane, final String title) {
		super(pane, title);
	}

	/** True if anything is drawn. */
	protected abstract boolean isShown();

	/** True if all molecules of the record are drawn. */
	protected final boolean isAllShown() {
		return pane.isAllShown();
	}

	/**
	 * Works out what to draw for a molecule, or null for nothing. The function
	 * is used on a background thread, so it must not use any controls.
	 */
	protected abstract Function<Molecule, T> describer();

	protected abstract void draw(GraphicsContext gc, ViewPosition view, T item);

	/**
	 * How far the mouse is from what is drawn for a molecule, in pixels on
	 * screen. Of several molecules the one with the smallest value is clicked.
	 *
	 * @param x canvas X of the mouse.
	 * @param y canvas Y of the mouse.
	 * @return infinity if it is too far away to click the molecule.
	 */
	protected double distance(final ViewPosition view, final T item,
		final double x, final double y)
	{
		return Double.POSITIVE_INFINITY;
	}

	/**
	 * True to draw each molecule in its color from the LUT chosen in the
	 * Location section, if one is chosen, instead of the color set by
	 * {@link #prepare}.
	 */
	protected boolean usesMoleculeColors() {
		return false;
	}

	/** Sets colors and line widths for the items that follow. */
	protected abstract void prepare(GraphicsContext gc, ViewPosition view);

	@Override
	protected void recordChanged() {
		refresh();
	}

	@Override
	protected void settingsRestored() {
		refresh();
	}

	@Override
	protected void install() {
		pane.getViewer().addOverlay((ViewerOverlay) this);
	}

	@Override
	protected void dispose() {
		generation.incrementAndGet();
		pane.getViewer().removeOverlay((ViewerOverlay) this);
	}

	/** Works out again what to draw. */
	protected void refresh() {
		final long current = generation.incrementAndGet();
		final Function<Molecule, T> describer = describer();
		final Molecule molecule = pane.getSelectedMolecule();
		selected = describe(describer, molecule);
		all = null;
		repaint();

		final String metaUID = pane.getMetadataUID();
		if (!isShown() || !isAllShown() || metaUID == null) return;
		final MarsImagePane.Archive archive = pane.getArchive();
		pane.runInBackground(() -> {
			final List<Item<T>> items = new ArrayList<>();
			archive.forEachMolecule(metaUID, () -> current != generation.get(),
				m -> {
					final Item<T> item = describe(describer, m);
					if (item != null) items.add(item);
				});
			return Collections.unmodifiableList(items);
		}, items -> {
			if (current != generation.get()) return;
			all = items;
			repaint();
		});
	}

	private static <T> Item<T> describe(final Function<Molecule, T> describer,
		final Molecule molecule)
	{
		final T value = molecule == null ? null : describer.apply(molecule);
		return value == null ? null : new Item<>(molecule.getUID(), value);
	}

	protected void repaint() {
		pane.getViewer().repaintOverlays();
	}

	@Override
	public void draw(final GraphicsContext gc, final ViewPosition view) {
		if (!isShown()) return;
		prepare(gc, view);
		final boolean withOthers = isAllShown() && all != null;
		if (withOthers) for (Item<T> item : all)
			if (!isSelected(item)) draw(gc, view, item);
		if (selected == null) return;
		// On top of the others and highlighted.
		if (withOthers) {
			prepare(gc, view);
			gc.setEffect(HIGHLIGHT);
		}
		draw(gc, view, selected);
	}

	private void draw(final GraphicsContext gc, final ViewPosition view,
		final Item<T> item)
	{
		final Color color = usesMoleculeColors() ? pane.getMoleculeColor(item.uid)
			: null;
		if (color == null) {
			draw(gc, view, item.value);
			return;
		}
		gc.save();
		gc.setStroke(color);
		draw(gc, view, item.value);
		gc.restore();
	}

	private boolean isSelected(final Item<T> item) {
		return selected != null && selected.uid.equals(item.uid);
	}

	/** The molecule drawn at a position on the canvas, or null if none is. */
	final Hit find(final ViewPosition view, final double x, final double y) {
		if (!isShown()) return null;
		Hit nearest = selected == null ? null : hit(view, selected, x, y, null);
		if (isAllShown() && all != null) for (Item<T> item : all)
			if (!isSelected(item)) nearest = hit(view, item, x, y, nearest);
		return nearest;
	}

	private Hit hit(final ViewPosition view, final Item<T> item, final double x,
		final double y, final Hit nearest)
	{
		final double distance = distance(view, item.value, x, y);
		return distance < (nearest == null ? Double.POSITIVE_INFINITY
			: nearest.distance) ? new Hit(item.uid, distance) : nearest;
	}

	/** Distance of (x, y) from the line between two points. */
	protected static double distanceToLine(final double x, final double y,
		final double x1, final double y1, final double x2, final double y2)
	{
		return Line2D.ptSegDist(x1, y1, x2, y2, x, y);
	}

	/**
	 * Distance on screen of the mouse from a line through points of the image,
	 * without those that are NaN. Infinity if there are no points.
	 */
	protected static double distanceToPolyline(final ViewPosition view,
		final double[] xs, final double[] ys, final double x, final double y)
	{
		double nearest = Double.POSITIVE_INFINITY;
		double x1 = Double.NaN, y1 = Double.NaN;
		for (int i = 0; i < xs.length; i++) {
			if (Double.isNaN(xs[i]) || Double.isNaN(ys[i])) continue;
			final double x2 = view.x(xs[i], ys[i]), y2 = view.y(xs[i], ys[i]);
			if (!Double.isNaN(x1)) nearest = Math.min(nearest, distanceToLine(x, y,
				x1, y1, x2, y2));
			x1 = x2;
			y1 = y2;
		}
		return nearest;
	}

	/** The distance if a line of this thickness can be clicked from there. */
	protected static double ifNear(final double distance,
		final double thickness)
	{
		return distance <= thickness / 2 + CLICK_TOLERANCE ? distance
			: Double.POSITIVE_INFINITY;
	}
}
