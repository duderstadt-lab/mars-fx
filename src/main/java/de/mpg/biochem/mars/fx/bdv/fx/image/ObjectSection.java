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

import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;

import de.mpg.biochem.mars.image.PeakShape;
import de.mpg.biochem.mars.molecule.Molecule;
import de.mpg.biochem.mars.object.MartianObject;
import javafx.scene.Node;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ColorPicker;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;

/**
 * Outlines of objects in the timepoint shown. The counterpart of the
 * Object-Overlay card.
 */
class ObjectSection extends MoleculeOverlaySection<Map<Integer, PeakShape>> {

	private final GridPane grid = grid();
	private final CheckBox show, all;
	private final TextField thickness;
	private final ColorPicker color;

	ObjectSection(final MarsImagePane pane) {
		super(pane, "Object outline");
		final boolean perMolecule = pane.isMoleculeView();
		show = checkBox("show", perMolecule ? "Show" : "Show all objects",
			perMolecule, this::refresh);
		all = checkBox("all", "All objects", false, this::refresh);
		color = colorPicker("color", MarsImagePane.OVERLAY_COLOR, this::repaint);
		thickness = numberField("thickness", 2, this::repaint);
		if (perMolecule) grid.addRow(0, show, all);
		else wideRow(grid, show);
		row(grid, "Colour", color);
		row(grid, "Thickness", thickness);
	}

	@Override
	Node getNode() {
		return grid;
	}

	@Override
	protected boolean isShown() {
		return show.isSelected();
	}

	@Override
	protected boolean isAllShown() {
		return !pane.isMoleculeView() || all.isSelected();
	}

	@Override
	protected Function<Molecule, Map<Integer, PeakShape>> describer() {
		return molecule -> {
			if (!(molecule instanceof MartianObject)) return null;
			final MartianObject object = (MartianObject) molecule;
			final Map<Integer, PeakShape> shapes = new HashMap<>();
			for (int t : object.getShapeKeys())
				shapes.put(t, object.getShape(t));
			return shapes;
		};
	}

	@Override
	protected void prepare(final GraphicsContext gc, final ViewPosition view) {
		gc.setStroke(color.getValue());
		gc.setLineWidth(number(thickness));
	}

	@Override
	protected void draw(final GraphicsContext gc, final ViewPosition view,
		final Map<Integer, PeakShape> shapes)
	{
		final PeakShape shape = shapes.get(view.timepoint);
		if (shape == null) return;
		final double[] xs = new double[shape.x.length];
		final double[] ys = new double[shape.x.length];
		int n = 0;
		boolean visible = false;
		for (int i = 0; i < shape.x.length; i++) {
			if (Double.isNaN(shape.x[i]) || Double.isNaN(shape.y[i])) continue;
			xs[n] = view.x(shape.x[i], shape.y[i]);
			ys[n] = view.y(shape.x[i], shape.y[i]);
			visible |= xs[n] >= 0 && ys[n] >= 0 && xs[n] <= view.width &&
				ys[n] <= view.height;
			n++;
		}
		if (visible) gc.strokePolygon(xs, ys, n);
	}
}
