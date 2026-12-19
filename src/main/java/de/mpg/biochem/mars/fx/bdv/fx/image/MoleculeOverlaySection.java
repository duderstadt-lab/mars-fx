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
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Function;

import de.mpg.biochem.mars.fx.bdv.fx.ViewerOverlay;
import de.mpg.biochem.mars.molecule.Molecule;
import javafx.scene.canvas.GraphicsContext;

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

	private final AtomicLong generation = new AtomicLong();
	private T selected;
	// Null unless all molecules are loaded.
	private List<T> all;

	protected MoleculeOverlaySection(final MarsImagePane pane, final String title) {
		super(pane, title);
	}

	/** True if anything is drawn. */
	protected abstract boolean isShown();

	/** True if all molecules of the record are drawn. */
	protected abstract boolean isAllShown();

	/**
	 * Works out what to draw for a molecule, or null for nothing. The function
	 * is used on a background thread, so it must not use any controls.
	 */
	protected abstract Function<Molecule, T> describer();

	protected abstract void draw(GraphicsContext gc, ViewPosition view, T item);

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
		selected = molecule == null ? null : describer.apply(molecule);
		all = null;
		repaint();

		final String metaUID = pane.getMetadataUID();
		if (!isShown() || !isAllShown() || metaUID == null) return;
		final MarsImagePane.Archive archive = pane.getArchive();
		pane.runInBackground(() -> {
			final List<T> items = new ArrayList<>();
			archive.forEachMolecule(metaUID, () -> current != generation.get(),
				m -> {
					final T item = describer.apply(m);
					if (item != null) items.add(item);
				});
			return Collections.unmodifiableList(items);
		}, items -> {
			if (current != generation.get()) return;
			all = items;
			repaint();
		});
	}

	protected void repaint() {
		pane.getViewer().repaintOverlays();
	}

	@Override
	public void draw(final GraphicsContext gc, final ViewPosition view) {
		if (!isShown()) return;
		prepare(gc, view);
		if (isAllShown() && all != null) for (T item : all)
			draw(gc, view, item);
		else if (selected != null) draw(gc, view, selected);
	}
}
