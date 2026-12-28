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

import static org.kordamp.ikonli.fontawesome.FontAwesome.COLUMNS;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.scijava.plugin.Plugin;
import org.scijava.plugin.SciJavaPlugin;

import de.mpg.biochem.mars.fx.plot.tools.BoxPlotRenderer;
import de.mpg.biochem.mars.fx.plot.tools.MarsNumericAxis;
import de.mpg.biochem.mars.fx.util.ActionUtils;
import io.fair_acc.chartfx.XYChart;
import io.fair_acc.chartfx.axes.spi.CategoryAxis;
import io.fair_acc.dataset.spi.DefaultErrorDataSet;
import io.fair_acc.dataset.utils.DataSetStyleBuilder;
import javafx.scene.Node;
import net.imagej.ops.Initializable;

/**
 * A box plot for each group of molecules of a parameter or of a number
 * calculated from the tracks.
 *
 * @author Karl Duderstadt
 */
@Plugin(type = MoleculeArchiveDashboardWidget.class, name = "ParameterByGroupWidget")
public class ParameterByGroupWidget extends AbstractChartWidget implements SciJavaPlugin,
	Initializable
{

	private CategoryAxis xAxis;
	private MarsNumericAxis yAxis;
	private BoxPlotRenderer renderer;
	private SourceMenus source;
	private Choice groupBy;

	@Override
	protected XYChart createChart() {
		xAxis = createCategoryAxis();
		yAxis = createAxis();
		yAxis.setAutoRangePadding(0.05);
		renderer = new BoxPlotRenderer();
		return createChart(xAxis, yAxis, renderer);
	}

	@Override
	protected void addMenus() {
		source = new SourceMenus("parameter", "Value", null);
		groupBy = addGroupMenu("One box for", items -> ChartSource.getDefaultGroups(
			archive));
		addFilterMenus();
	}

	@Override
	protected String getInfo() {
		return "Compares a value between groups, for example the rate under different conditions. Each box is one group." +
			"\n\n" +
			"The line in the box is the median. The box holds the middle half of the values, the thin lines show the usual range and the dots are outliers." +
			"\n\n" +
			"The number of values is in brackets behind the name of the group. Boxes of only a few values say little.";
	}

	@Override
	protected String getDescription() {
		return "Compares the " + source.get().getText() +
			". The line in a box is the median, the box holds the middle half of the " +
			source.get().getUnits() + " and dots are outliers." + getGroupText(groupBy
				.get(), "box");
	}

	@Override
	protected Result calculate() throws InterruptedException {
		final ChartSource chosen = source.get();
		final String regionName = getRegion();
		final Values values = collect(groupBy.get(), molecule -> chosen.getValues(
			archive, molecule, regionName).stream().map(value -> new double[] {
				value }).toList());
		if (values.groups.isEmpty()) return createMessage(chosen);

		final Map<String, List<double[]>> largest = values.getLargest();
		final List<DefaultErrorDataSet> dataSets = new ArrayList<>();
		largest.forEach((group, numbers) -> {
			final int position = dataSets.size();
			final ChartData.Box box = ChartData.getBox(numbers.stream().mapToDouble(
				value -> value[0]).toArray());
			final DefaultErrorDataSet dataSet = new DefaultErrorDataSet(group);
			for (final double value : new double[] { box.lowerWhisker(), box
				.lowerQuartile(), box.median(), box.upperQuartile(), box
					.upperWhisker() })
				dataSet.add(position, value);
			for (final double outlier : box.outliers())
				dataSet.add(position, outlier);
			dataSet.setStyle(DataSetStyleBuilder.newInstance().setDatasetColor(
				COLORS[position]).build());
			dataSets.add(dataSet);
		});
		final List<String> categories = getCategories(largest);
		return () -> {
			xAxis.setCategories(categories);
			yAxis.setName(chosen.getLabel());
			setData(renderer, dataSets);
			setNote(values.getNote());
			xAxis.layout();
		};
	}

	@Override
	protected String getScriptName() {
		return "ParameterByGroup";
	}

	@Override
	protected Map<String, String> getScriptValues() {
		final Map<String, String> values = getScriptSettings(groupBy.get());
		ChartScripts.putValues(values, source.get());
		return values;
	}

	@Override
	public Node getIcon() {
		return ActionUtils.icon(COLUMNS, "1.2em");
	}

	@Override
	public String getName() {
		return "ParameterByGroupWidget";
	}

	@Override
	public String getLabel() {
		return "Compare groups";
	}
}
