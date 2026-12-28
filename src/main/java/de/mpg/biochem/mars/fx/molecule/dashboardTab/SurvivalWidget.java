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

import static org.kordamp.ikonli.fontawesome.FontAwesome.HOURGLASS_HALF;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.scijava.plugin.Plugin;
import org.scijava.plugin.SciJavaPlugin;

import de.mpg.biochem.mars.fx.dashboard.ScriptTemplates;
import de.mpg.biochem.mars.fx.plot.tools.MarsNumericAxis;
import de.mpg.biochem.mars.fx.util.ActionUtils;
import de.mpg.biochem.mars.metadata.MarsMetadata;
import de.mpg.biochem.mars.molecule.Molecule;
import io.fair_acc.chartfx.XYChart;
import io.fair_acc.chartfx.renderer.LineStyle;
import io.fair_acc.chartfx.renderer.spi.ErrorDataSetRenderer;
import io.fair_acc.dataset.spi.DefaultErrorDataSet;
import io.fair_acc.dataset.utils.DataSetStyleBuilder;
import javafx.scene.Node;
import net.imagej.ops.Initializable;

/**
 * The fraction of tracks that remain over time, for example until a dye bleaches
 * or a protein leaves. Tracks that last until the end of the video are not
 * counted as ended.
 *
 * @author Karl Duderstadt
 */
@Plugin(type = MoleculeArchiveDashboardWidget.class, name = "SurvivalWidget")
public class SurvivalWidget extends AbstractChartWidget implements
	SciJavaPlugin, Initializable
{

	private MarsNumericAxis xAxis;
	private MarsNumericAxis yAxis;
	private ErrorDataSetRenderer renderer;
	private SourceMenus source;
	private Choice groupBy;

	@Override
	protected XYChart createChart() {
		xAxis = createAxis();
		yAxis = createAxis();
		yAxis.setForceZeroInRange(true);
		yAxis.setName("Fraction remaining");
		renderer = createRenderer(LineStyle.NORMAL);
		return createChart(xAxis, yAxis, renderer);
	}

	@Override
	protected void addMenus() {
		source = new SourceMenus("time", "Time", TrackValue.DURATION);
		groupBy = addGroupMenu("One line for", items -> ScriptTemplates.NO_GROUPS);
		addFilterMenus();
	}

	@Override
	protected String getInfo() {
		return "Shows how long something lasts, for example until a protein leaves or a dye bleaches. The line starts at 1, when all are there, and goes down each time one ends." +
			"\n\n" +
			"Half of them have ended where the line crosses 0.5. A steep line means that they end quickly." +
			"\n\n" +
			"Tracks that last until the end of the video could have gone on, so they are not counted as ended (Kaplan-Meier).";
	}

	@Override
	protected String getDescription() {
		return "The share of " + source.get().getUnits() +
			" that are still there after a time. It starts at 1 and drops whenever one ends." +
			getGroupText(groupBy.get(), "line");
	}

	@Override
	protected Result calculate() throws InterruptedException {
		final ChartSource chosen = source.get();
		final String regionName = getRegion();
		final boolean duration = TrackValue.of(chosen
			.show()) == TrackValue.DURATION && chosen.time() != null;
		final Map<String, Integer> videoLengths = new ConcurrentHashMap<>();
		// The time and 1 if the track ended or 0 if the video did.
		final Values values = collect(groupBy.get(), molecule -> {
			if (!duration) return chosen.getValues(archive, molecule, regionName)
				.stream().map(value -> new double[] { value, 1 }).toList();
			final int length = videoLengths.computeIfAbsent(molecule
				.getMetadataUID(), key -> getVideoLength(molecule));
			return ChartData.getTracks(archive, molecule, chosen.time(), chosen
				.column(), regionName).stream().map(track -> new double[] {
					TrackValue.DURATION.calculate(track.line()), length > 0 && track
						.lastFrame() >= length - 1 ? 0 : 1 }).toList();
		});
		if (values.groups.isEmpty()) return createMessage(chosen);

		final Map<String, List<double[]>> largest = values.getLargest();
		final List<DefaultErrorDataSet> dataSets = new ArrayList<>();
		int remaining = 0;
		for (final Map.Entry<String, List<double[]>> entry : largest.entrySet()) {
			final List<double[]> group = entry.getValue();
			final boolean[] ended = new boolean[group.size()];
			for (int i = 0; i < ended.length; i++) {
				ended[i] = group.get(i)[1] > 0;
				if (!ended[i]) remaining++;
			}
			final ChartData.Line line = ChartData.getSurvival(group.stream()
				.mapToDouble(value -> value[0]).toArray(), ended);
			final DefaultErrorDataSet dataSet = new DefaultErrorDataSet(entry
				.getKey());
			for (int i = 0; i < line.x().length; i++)
				dataSet.add(line.x()[i], line.y()[i]);
			dataSet.setStyle(DataSetStyleBuilder.newInstance().setDatasetColor(
				COLORS[dataSets.size()]).setLineWidth(2).build());
			dataSets.add(dataSet);
		}
		final String note = values.getNote() + (remaining > 0 ? ", " + remaining +
			" until the end of the video" : "");
		return () -> {
			xAxis.setName(chosen.getLabel());
			chart.setLegendVisible(largest.size() > 1);
			setData(renderer, dataSets);
			setNote(note);
		};
	}

	/** The number of time points or 0 if it isn't known. */
	private int getVideoLength(final Molecule molecule) {
		final MarsMetadata metadata = archive.getMetadata(molecule
			.getMetadataUID());
		return metadata == null || metadata.getImageCount() == 0 ? 0 : metadata
			.getImage(0).getSizeT();
	}

	@Override
	protected String getScriptName() {
		return "Survival";
	}

	@Override
	protected Map<String, String> getScriptValues() {
		final Map<String, String> values = getScriptSettings(groupBy.get());
		ChartScripts.putValues(values, source.get());
		ChartScripts.putSurvival(values, source.get());
		return values;
	}

	@Override
	public Node getIcon() {
		return ActionUtils.icon(HOURGLASS_HALF, "1.2em");
	}

	@Override
	public String getName() {
		return "SurvivalWidget";
	}

	@Override
	public String getLabel() {
		return "Survival";
	}
}
