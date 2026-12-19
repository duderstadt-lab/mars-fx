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

import de.mpg.biochem.mars.fx.bdv.fx.ViewerMouseTool;
import de.mpg.biochem.mars.fx.bdv.fx.ViewerOverlay;
import de.mpg.biochem.mars.image.DNASegment;
import javafx.scene.canvas.GraphicsContext;

/**
 * Draws lines along DNAs: click one end, then the other. The counterpart of
 * {@link de.mpg.biochem.mars.fx.bdv.DnaMolecule.LineEditor}.
 */
class DnaLineTool implements ViewerOverlay, ViewerMouseTool {

	private final List<DNASegment> segments = new ArrayList<>();
	private final Runnable changed;
	// The last segment still follows the mouse.
	private boolean unfinished = false;

	DnaLineTool(final Runnable changed) {
		this.changed = changed;
	}

	/** The finished lines. */
	List<DNASegment> getSegments() {
		return new ArrayList<>(unfinished ? segments.subList(0, segments.size() -
			1) : segments);
	}

	/** Removes the last line, finished or not. */
	void removeLast() {
		if (!segments.isEmpty()) segments.remove(segments.size() - 1);
		unfinished = false;
		changed.run();
	}

	void clear() {
		segments.clear();
		unfinished = false;
		changed.run();
	}

	@Override
	public boolean pressed(final double x, final double y,
		final double tolerance)
	{
		if (unfinished) moved(x, y);
		else segments.add(new DNASegment(x, y, x, y));
		unfinished = !unfinished;
		changed.run();
		return true;
	}

	@Override
	public void moved(final double x, final double y) {
		if (!unfinished) return;
		final DNASegment last = segments.get(segments.size() - 1);
		last.setX2(x);
		last.setY2(y);
		changed.run();
	}

	@Override
	public void draw(final GraphicsContext gc, final ViewPosition view) {
		gc.setStroke(MarsImagePane.OVERLAY_COLOR);
		gc.setLineWidth(3);
		for (DNASegment s : segments)
			gc.strokeLine(view.x(s.getX1(), s.getY1()), view.y(s.getX1(), s.getY1()),
				view.x(s.getX2(), s.getY2()), view.y(s.getX2(), s.getY2()));
	}
}
