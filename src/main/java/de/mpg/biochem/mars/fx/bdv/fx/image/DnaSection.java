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

import java.util.function.Function;

import de.mpg.biochem.mars.image.DNASegment;
import de.mpg.biochem.mars.molecule.Molecule;
import javafx.scene.Node;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ColorPicker;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.scene.paint.Color;

/**
 * Lines along DNA molecules.
 */
class DnaSection extends MoleculeOverlaySection<DNASegment> {

	private final GridPane grid = grid();
	private final CheckBox show, all;
	private final TextField thickness;
	private final ColorPicker color;

	DnaSection(final MarsImagePane pane) {
		super(pane, "DNA");
		final boolean perMolecule = pane.isMoleculeView();
		show = checkBox("show", perMolecule ? "Show" : "Show all DNAs",
			perMolecule, this::refresh);
		all = checkBox("all", "All DNAs", false, this::refresh);
		color = colorPicker("color", MarsImagePane.OVERLAY_COLOR, this::repaint);
		thickness = numberField("thickness", 2, this::repaint);
		if (perMolecule) grid.addRow(0, show, all);
		else wideRow(grid, show);
		row(grid, "Color", color);
		row(grid, "Thickness", thickness);
	}

	@Override
	protected Node getNode() {
		return grid;
	}

	/** The DNA of a molecule, or null if it has none. */
	static DNASegment getSegment(final Molecule molecule) {
		final DNASegment segment = new DNASegment(parameter(molecule,
			"Dna_Top_X1"), parameter(molecule, "Dna_Top_Y1"), parameter(molecule,
				"Dna_Bottom_X2"), parameter(molecule, "Dna_Bottom_Y2"));
		return Double.isNaN(segment.getX1() + segment.getY1() + segment.getX2() +
			segment.getY2()) ? null : segment;
	}

	/** The middle of the DNA of a molecule, or null if it has none. */
	static double[] getCenter(final Molecule molecule) {
		final DNASegment dna = getSegment(molecule);
		return dna == null ? null : new double[] { (dna.getX1() + dna.getX2()) / 2,
			(dna.getY1() + dna.getY2()) / 2 };
	}

	@Override
	protected double[] getPosition(final Molecule molecule) {
		return getCenter(molecule);
	}

	private static double parameter(final Molecule molecule,
		final String name)
	{
		return molecule.hasParameter(name) ? molecule.getParameter(name)
			: Double.NaN;
	}

	@Override
	protected boolean usesMoleculeColors() {
		return true;
	}

	@Override
	protected Color getLineColor() {
		return color.getValue();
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
	protected Function<Molecule, DNASegment> describer() {
		return DnaSection::getSegment;
	}

	@Override
	protected void prepare(final GraphicsContext gc, final ViewPosition view) {
		gc.setStroke(color.getValue());
		gc.setLineWidth(number(thickness));
	}

	@Override
	protected void draw(final GraphicsContext gc, final ViewPosition view,
		final DNASegment dna)
	{
		gc.strokeLine(view.x(dna.getX1(), dna.getY1()), view.y(dna.getX1(), dna
			.getY1()), view.x(dna.getX2(), dna.getY2()), view.y(dna.getX2(), dna
				.getY2()));
	}

	@Override
	protected double distance(final ViewPosition view, final DNASegment dna,
		final double x, final double y)
	{
		return ifNear(distanceToLine(x, y, view.x(dna.getX1(), dna.getY1()), view
			.y(dna.getX1(), dna.getY1()), view.x(dna.getX2(), dna.getY2()), view.y(
				dna.getX2(), dna.getY2())), number(thickness));
	}
}
