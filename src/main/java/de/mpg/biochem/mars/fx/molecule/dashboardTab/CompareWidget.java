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

package de.mpg.biochem.mars.fx.molecule.dashboardTab;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.scijava.plugin.Plugin;
import org.scijava.plugin.SciJavaPlugin;

import de.mpg.biochem.mars.fx.dashboard.ScriptTemplates;
import de.mpg.biochem.mars.fx.plot.tools.MarsNumericAxis;
import io.fair_acc.chartfx.XYChart;
import io.fair_acc.chartfx.renderer.LineStyle;
import io.fair_acc.chartfx.renderer.spi.ErrorDataSetRenderer;
import io.fair_acc.dataset.spi.DefaultErrorDataSet;
import io.fair_acc.dataset.utils.DataSetStyleBuilder;
import javafx.scene.Node;
import net.imagej.ops.Initializable;

/**
 * A scatter plot of two numbers with one point for each molecule or track.
 *
 * @author Karl Duderstadt
 */
@Plugin(type = MoleculeArchiveDashboardWidget.class, name = "CompareWidget")
public class CompareWidget extends AbstractChartWidget implements SciJavaPlugin,
	Initializable
{

	private MarsNumericAxis xAxis;
	private MarsNumericAxis yAxis;
	private ErrorDataSetRenderer renderer;
	private SourceMenus x;
	private SourceMenus y;
	private Choice groupBy;

	@Override
	protected XYChart createChart() {
		xAxis = createAxis();
		yAxis = createAxis();
		xAxis.setAutoRangePadding(0.05);
		yAxis.setAutoRangePadding(0.05);
		renderer = createRenderer(LineStyle.NONE);
		renderer.setDrawMarker(true);
		return createChart(xAxis, yAxis, renderer);
	}

	@Override
	protected void addMenus() {
		x = new SourceMenus("x", "X axis", TrackValue.DURATION);
		y = new SourceMenus("y", "Y axis", null);
		groupBy = addGroupMenu("One color for", items -> ScriptTemplates.NO_GROUPS);
		addFilterMenus();
	}

	@Override
	protected String getInfo() {
		return "Shows whether two values are related, for example whether slow polymerases stay on DNA longer. Each dot is one track or molecule." +
			"\n\n" +
			"Dots along a rising or falling line mean that the values are related. A round cloud means that they are not.";
	}

	@Override
	protected String getDescription() {
		final ChartSource xSource = x.get();
		final ChartSource ySource = y.get();
		return "Each dot is one " + (xSource.isTrack() || ySource.isTrack()
			? "track" : "molecule") + ": its " + ySource.getText() + " against its " +
			xSource.getText() + "." + getGroupText(groupBy.get(), "color");
	}

	@Override
	protected Result calculate() throws InterruptedException {
		final ChartSource xSource = x.get();
		final ChartSource ySource = y.get();
		final String regionName = getRegion();
		final Values values = collect(groupBy.get(), molecule -> ChartSource
			.getPairs(archive, molecule, xSource, ySource, regionName));
		if (values.groups.isEmpty()) return createMessage(xSource, ySource);

		final Map<String, List<double[]>> largest = values.getLargest();
		final List<DefaultErrorDataSet> dataSets = new ArrayList<>();
		largest.forEach((group, points) -> {
			final DefaultErrorDataSet dataSet = new DefaultErrorDataSet(group);
			for (final double[] point : points)
				dataSet.add(point[0], point[1]);
			dataSet.setStyle(DataSetStyleBuilder.newInstance().setDatasetColor(
				COLORS[dataSets.size()]).setMarkerType("circle").setMarkerSize(points
					.size() > 2000 ? 1 : 2).build());
			dataSets.add(dataSet);
		});
		return () -> {
			xAxis.setName(xSource.getLabel());
			yAxis.setName(ySource.getLabel());
			chart.setLegendVisible(largest.size() > 1);
			setData(renderer, dataSets);
			setNote(values.getNote());
		};
	}

	@Override
	protected String getScriptName() {
		return "Compare";
	}

	@Override
	protected Map<String, String> getScriptValues() {
		final Map<String, String> values = getScriptSettings(groupBy.get());
		ChartScripts.putPairs(values, x.get(), y.get());
		return values;
	}

	@Override
	public Node getIcon() {
		return createIcon("bubblechartIcon");
	}

	@Override
	public String getName() {
		return "CompareWidget";
	}

	@Override
	public String getLabel() {
		return "Compare two values";
	}
}
