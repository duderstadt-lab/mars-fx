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

/**
 * Draws one box for each data set. The y-values of a data set are the lower
 * whisker, lower quartile, median, upper quartile and upper whisker, followed by
 * the outliers. All have the position of the box as x-value.
 *
 * @author Karl Duderstadt
 */
public class BoxPlotRenderer extends
	AbstractErrorDataSetRendererParameter<BoxPlotRenderer> implements Renderer
{

	private static final double BOX_WIDTH = 0.6;

	private static final double OUTLIER_RADIUS = 1.5;

	@Override
	public boolean drawLegendSymbol(final DataSetNode style,
		final Canvas canvas)
	{
		return false;
	}

	@Override
	protected void render(final GraphicsContext gc, final DataSet dataSet,
		final DataSetNode style)
	{
		if (dataSet.getDataCount() < 5) return;

		final double position = dataSet.get(DataSet.DIM_X, 0);
		final double x = xAxis.getDisplayPosition(position);
		final double width = BOX_WIDTH * Math.abs(xAxis.getDisplayPosition(
			position + 1) - x);
		final double left = x - width / 2;
		final double lowerWhisker = getY(dataSet, 0);
		final double lowerQuartile = getY(dataSet, 1);
		final double median = getY(dataSet, 2);
		final double upperQuartile = getY(dataSet, 3);
		final double upperWhisker = getY(dataSet, 4);

		gc.save();
		gc.setStroke(style.getLineColor());
		gc.setFill(style.getLineColor());
		gc.setLineWidth(1.5);

		// The y-coordinates increase downwards.
		gc.setGlobalAlpha(0.3);
		gc.fillRect(left, upperQuartile, width, lowerQuartile - upperQuartile);
		gc.setGlobalAlpha(1);
		gc.strokeRect(left, upperQuartile, width, lowerQuartile - upperQuartile);
		gc.strokeLine(x, upperQuartile, x, upperWhisker);
		gc.strokeLine(x, lowerQuartile, x, lowerWhisker);
		gc.strokeLine(x - width / 4, upperWhisker, x + width / 4, upperWhisker);
		gc.strokeLine(x - width / 4, lowerWhisker, x + width / 4, lowerWhisker);
		gc.setLineWidth(3);
		gc.strokeLine(left, median, left + width, median);
		for (int i = 5; i < dataSet.getDataCount(); i++)
			gc.fillOval(x - OUTLIER_RADIUS, getY(dataSet, i) - OUTLIER_RADIUS, 2 *
				OUTLIER_RADIUS, 2 * OUTLIER_RADIUS);
		gc.restore();
	}

	private double getY(final DataSet dataSet, final int index) {
		return yAxis.getDisplayPosition(dataSet.get(DataSet.DIM_Y, index));
	}

	@Override
	protected BoxPlotRenderer getThis() {
		return this;
	}
}
