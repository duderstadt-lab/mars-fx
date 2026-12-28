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

package de.mpg.biochem.mars.fx.plot.tools;

import io.fair_acc.chartfx.renderer.Renderer;
import io.fair_acc.chartfx.renderer.spi.AbstractErrorDataSetRendererParameter;
import io.fair_acc.chartfx.ui.css.DataSetNode;
import io.fair_acc.dataset.DataSet;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.paint.Color;

/**
 * Draws parts of stacked bars. Each data set is one part of all bars. For each
 * bar it has four points with the position of the bar as x-value and these
 * y-values: bottom, top, lower end and upper end of the error bar. There is no
 * error bar if the last two are the same.
 *
 * @author Karl Duderstadt
 */
public class StackedBarRenderer extends
	AbstractErrorDataSetRendererParameter<StackedBarRenderer> implements Renderer
{

	/** The number of points for each bar. */
	public static final int POINTS = 4;

	private static final double BAR_WIDTH = 0.6;

	@Override
	public boolean drawLegendSymbol(final DataSetNode style,
		final Canvas canvas)
	{
		final GraphicsContext gc = canvas.getGraphicsContext2D();
		gc.save();
		gc.setFill(style.getLineColor());
		gc.fillRect(1, 1, canvas.getWidth() - 2, canvas.getHeight() - 2);
		gc.restore();
		return true;
	}

	@Override
	protected void render(final GraphicsContext gc, final DataSet dataSet,
		final DataSetNode style)
	{
		gc.save();
		for (int i = 0; i + POINTS <= dataSet.getDataCount(); i += POINTS) {
			final double position = dataSet.get(DataSet.DIM_X, i);
			final double x = xAxis.getDisplayPosition(position);
			final double width = BAR_WIDTH * Math.abs(xAxis.getDisplayPosition(
				position + 1) - x);
			// The y-coordinates increase downwards.
			final double bottom = getY(dataSet, i);
			final double top = getY(dataSet, i + 1);
			gc.setFill(style.getLineColor());
			gc.fillRect(x - width / 2, top, width, bottom - top);

			final double low = getY(dataSet, i + 2);
			final double high = getY(dataSet, i + 3);
			if (low == high) continue;
			gc.setStroke(Color.gray(0.2));
			gc.setLineWidth(1.5);
			gc.strokeLine(x, low, x, high);
			gc.strokeLine(x - width / 10, low, x + width / 10, low);
			gc.strokeLine(x - width / 10, high, x + width / 10, high);
		}
		gc.restore();
	}

	private double getY(final DataSet dataSet, final int index) {
		return yAxis.getDisplayPosition(dataSet.get(DataSet.DIM_Y, index));
	}

	@Override
	protected StackedBarRenderer getThis() {
		return this;
	}
}
