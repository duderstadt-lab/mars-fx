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
import java.util.Arrays;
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
 * A histogram of a parameter or of a number calculated from the tracks.
 *
 * @author Karl Duderstadt
 */
@Plugin(type = MoleculeArchiveDashboardWidget.class, name = "DistributionWidget")
public class DistributionWidget extends AbstractChartWidget implements SciJavaPlugin,
	Initializable
{

	private static final String NUMBER = "Number";
	private static final String FRACTION = "Fraction";

	private MarsNumericAxis xAxis;
	private MarsNumericAxis yAxis;
	private ErrorDataSetRenderer renderer;
	private SourceMenus source;
	private Choice groupBy;
	private Choice height;

	@Override
	protected XYChart createChart() {
		xAxis = createAxis();
		yAxis = createAxis();
		yAxis.setForceZeroInRange(true);
		renderer = createRenderer(LineStyle.HISTOGRAM);
		return createChart(xAxis, yAxis, renderer);
	}

	@Override
	protected void addMenus() {
		source = new SourceMenus("parameter", "Value", null);
		groupBy = addGroupMenu("One line for", items -> ScriptTemplates.NO_GROUPS);
		height = addMenu("height", "Height of the bars", () -> new ArrayList<>(List.of(NUMBER,
			FRACTION)), items -> NUMBER, item -> NUMBER.equals(item)
			? "How many tracks or molecules are in each range."
			: "The share of the tracks or molecules in each range. Better to compare groups of different size.");
		addFilterMenus();
	}

	@Override
	protected String getInfo() {
		return "Shows how often each value occurs. The values are sorted into ranges, and the line is higher where more tracks or molecules are in a range." +
			"\n\n" +
			"One peak means that most behave alike. Two peaks can mean that there are two kinds of molecules." +
			"\n\n" +
			"The median and the mean with its standard error are below the chart.";
	}

	@Override
	protected String getDescription() {
		return "How often each " + source.get().getText() +
			" occurs. The higher the line, the more " + source.get().getUnits() +
			" have a value in that range." + getGroupText(groupBy.get(), "line");
	}

	@Override
	protected Result calculate() throws InterruptedException {
		final ChartSource chosen = source.get();
		final String regionName = getRegion();
		final boolean fraction = FRACTION.equals(height.get());
		final Values values = collect(groupBy.get(), molecule -> chosen.getValues(
			archive, molecule, regionName).stream().map(value -> new double[] {
				value }).toList());
		if (values.groups.isEmpty()) return createMessage(chosen);

		final Map<String, List<double[]>> largest = values.getLargest();
		final ChartData.Bins bins = ChartData.getBins(largest.values().stream()
			.flatMapToDouble(group -> group.stream().mapToDouble(value -> value[0]))
			.toArray());

		final List<DefaultErrorDataSet> dataSets = new ArrayList<>();
		largest.forEach((group, numbers) -> {
			final int[] counts = ChartData.count(numbers.stream().mapToDouble(
				value -> value[0]).toArray(), bins);
			final DefaultErrorDataSet dataSet = new DefaultErrorDataSet(group);
			// Empty bins at both ends close the outline.
			for (int bin = -1; bin <= counts.length; bin++)
				dataSet.add(bins.min() + (bin + 0.5) * bins.width(), bin < 0 ||
					bin == counts.length ? 0 : fraction ? (double) counts[bin] / numbers
						.size() : counts[bin]);
			dataSet.setStyle(DataSetStyleBuilder.newInstance().setDatasetColor(
				COLORS[dataSets.size()]).setLineWidth(2).build());
			dataSets.add(dataSet);
		});
		final String note = values.getNote() + (largest.size() == 1 ? getSummary(
			largest.values().iterator().next()) : "");
		return () -> {
			xAxis.setName(chosen.getLabel());
			yAxis.setName(fraction ? "Fraction" : values.count == values.molecules
				? "Molecules" : "Tracks");
			chart.setLegendVisible(largest.size() > 1);
			setData(renderer, dataSets);
			setNote(note);
		};
	}

	/** The median and the mean with its standard error. */
	private static String getSummary(final List<double[]> values) {
		final double[] sorted = values.stream().mapToDouble(value -> value[0])
			.sorted().toArray();
		final double mean = Arrays.stream(sorted).average().getAsDouble();
		String summary = ", median " + format(ChartData.getQuantile(sorted, 0.5)) +
			", mean " + format(mean);
		if (sorted.length > 1) summary += " \u00b1 " + format(Math.sqrt(Arrays
			.stream(sorted).map(value -> (value - mean) * (value - mean)).sum() /
			(sorted.length - 1) / sorted.length));
		return summary;
	}

	@Override
	protected String getScriptName() {
		return "Distribution";
	}

	@Override
	protected Map<String, String> getScriptValues() {
		final Map<String, String> values = getScriptSettings(groupBy.get());
		ChartScripts.putValues(values, source.get());
		values.put("stat", FRACTION.equals(height.get()) ? "\"probability\""
			: "\"count\"");
		return values;
	}

	@Override
	public Node getIcon() {
		return createIcon("barchartIcon");
	}

	@Override
	public String getName() {
		return "DistributionWidget";
	}

	@Override
	public String getLabel() {
		return "Distribution";
	}
}
