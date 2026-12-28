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

import static org.kordamp.ikonli.fontawesome.FontAwesome.TASKS;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.scijava.plugin.Plugin;
import org.scijava.plugin.SciJavaPlugin;

import de.mpg.biochem.mars.fx.dashboard.ScriptTemplates;
import de.mpg.biochem.mars.fx.plot.tools.MarsNumericAxis;
import de.mpg.biochem.mars.fx.plot.tools.StackedBarRenderer;
import de.mpg.biochem.mars.fx.util.ActionUtils;
import de.mpg.biochem.mars.molecule.MoleculeArchive;
import io.fair_acc.chartfx.XYChart;
import io.fair_acc.chartfx.axes.spi.CategoryAxis;
import io.fair_acc.dataset.spi.DefaultErrorDataSet;
import io.fair_acc.dataset.utils.DataSetStyleBuilder;
import javafx.scene.Node;
import net.imagej.ops.Initializable;

/**
 * Bars with the fraction of molecules that have a tag or a value of a parameter,
 * for example an outcome or a number of proteins.
 *
 * @author Karl Duderstadt
 */
@Plugin(type = MoleculeArchiveDashboardWidget.class, name = "FractionsWidget")
public class FractionsWidget extends AbstractChartWidget implements
	SciJavaPlugin, Initializable
{

	private static final String TAGS = "Tags";
	private static final String FRACTION = "Fraction";
	private static final String NUMBER = "Number";
	private static final String OTHER = "Other";

	private CategoryAxis xAxis;
	private MarsNumericAxis yAxis;
	private StackedBarRenderer renderer;
	private Choice category;
	private Choice height;
	private Choice groupBy;

	@Override
	protected XYChart createChart() {
		xAxis = createCategoryAxis();
		yAxis = createAxis();
		yAxis.setForceZeroInRange(true);
		renderer = new StackedBarRenderer();
		return createChart(xAxis, yAxis, renderer);
	}

	@Override
	protected void addMenus() {
		category = addMenu("category", "Colors", () -> {
			final List<String> items = getParameters();
			items.add(0, TAGS);
			return items;
		}, items -> {
			final String name = getDefaultCategory(archive);
			return ScriptTemplates.TAG.equals(name) ? TAGS : name;
		}, item -> TAGS.equals(item)
			? "One color for each combination of tags."
			: "One color for each value of this parameter.");
		height = addMenu("height", "Height of the bars", () -> new ArrayList<>(List.of(FRACTION,
			NUMBER)), items -> FRACTION, item -> FRACTION.equals(
				item) ? "All bars have the same height and show shares."
					: "The bars show how many molecules there are.");
		groupBy = addGroupMenu("One bar for", items -> getDefaultGroups(archive));
		addFilterMenus(false);
	}

	/** Tags, or the number of tracks if there are no tags. */
	static String getDefaultCategory(final MoleculeArchive<?, ?, ?, ?> archive) {
		if (!archive.properties().getTagSet().isEmpty()) return ScriptTemplates.TAG;
		return archive.properties().getParameterSet().stream().filter(
			name -> name.startsWith("Number_")).sorted().findFirst().orElse(
				ScriptTemplates.TAG);
	}

	/** Tags by tag would only repeat them. */
	static String getDefaultGroups(final MoleculeArchive<?, ?, ?, ?> archive) {
		final String groups = ChartSource.getDefaultGroups(archive);
		return ScriptTemplates.TAG.equals(groups) ? ScriptTemplates.NO_GROUPS
			: groups;
	}

	@Override
	protected String getInfo() {
		return "Shows how the molecules are divided, for example how many have each tag or each outcome. Each bar is one group and each color is one category." +
			"\n\n" +
			"The thin black lines show the standard error of a fraction. They are longer if there are fewer molecules." +
			"\n\n" +
			"The number of molecules is in brackets behind the name of the group.";
	}

	@Override
	protected String getDescription() {
		return (FRACTION.equals(height.get()) ? "What share of the molecules has "
			: "How many molecules have ") + (TAGS.equals(category.get())
			? "which tags" : "which value of " + category.get()) + "." + getGroupText(
				groupBy.get(), "bar");
	}

	@Override
	protected Result calculate() throws InterruptedException {
		final String name = category.get();
		final boolean fraction = FRACTION.equals(height.get());

		final Map<String, String> tags;
		if (TAGS.equals(name)) {
			final Map<String, Collection<String>> tagsByMolecule = new HashMap<>();
			for (final String uid : getUIDs()) {
				final List<String> list = new ArrayList<>(archive.moleculeTags(uid));
				list.remove(getTag());
				tagsByMolecule.put(uid, list);
			}
			tags = ChartData.joinTags(tagsByMolecule);
		}
		else tags = null;

		// The category of each molecule as number.
		final Map<String, Integer> numbers = new LinkedHashMap<>();
		final Values values = collect(groupBy.get(), molecule -> {
			final String text = tags != null ? tags.get(molecule.getUID()) : ChartData
				.getText(molecule, name);
			if (text == null) return List.of();
			synchronized (numbers) {
				return List.of(new double[] { numbers.computeIfAbsent(text,
					key -> numbers.size()) });
			}
		});
		if (values.groups.isEmpty()) return getUIDs().isEmpty() ? createMessage()
			: () -> showMessage("No molecule has the parameter " + name + ".");
		if (numbers.size() > MAX_GROUPS && numbers.keySet().stream().allMatch(
			text -> text.matches("-?\\d+(\\.\\d+)?"))) return () -> showMessage(name +
				" has " + numbers.size() +
				" different values. Use the chart Distribution for it.");

		// Those of most molecules in the order of their names.
		final Map<String, List<Integer>> counts = new LinkedHashMap<>();
		final Map<Integer, String> names = new HashMap<>();
		numbers.forEach((text, number) -> names.put(number, text));
		values.groups.values().forEach(group -> group.forEach(value -> counts
			.computeIfAbsent(names.get((int) value[0]), key -> new ArrayList<>()).add(
				1)));
		final List<String> categories = new ArrayList<>(ChartData.getLargest(counts,
			counts.size() > MAX_GROUPS ? MAX_GROUPS - 1 : MAX_GROUPS).keySet());
		if (counts.size() > MAX_GROUPS) categories.add(OTHER);

		final Map<String, List<double[]>> largest = values.getLargest();
		final List<DefaultErrorDataSet> dataSets = new ArrayList<>();
		for (final String text : categories) {
			final DefaultErrorDataSet dataSet = new DefaultErrorDataSet(text);
			dataSet.setStyle(DataSetStyleBuilder.newInstance().setDatasetColor(
				COLORS[dataSets.size()]).build());
			dataSets.add(dataSet);
		}
		int position = 0;
		for (final List<double[]> group : largest.values()) {
			final int[] sizes = new int[categories.size()];
			for (final double[] value : group) {
				final int index = categories.indexOf(names.get((int) value[0]));
				sizes[index < 0 ? sizes.length - 1 : index]++;
			}
			int sum = 0;
			for (int i = 0; i < sizes.length; i++) {
				final double total = fraction ? group.size() : 1;
				final double bottom = sum / total;
				sum += sizes[i];
				final double top = sum / total;
				final double part = (double) sizes[i] / group.size();
				// The last part has the same error as the others together.
				final double error = fraction && sizes[i] > 0 && sum < group.size()
					? Math.sqrt(part * (1 - part) / group.size()) : 0;
				for (final double y : new double[] { bottom, top, Math.max(0, top -
					error), Math.min(1, top + error) })
					dataSets.get(i).add(position, error == 0 && y != bottom ? top : y);
			}
			position++;
		}
		final List<String> labels = getCategories(largest);
		return () -> {
			xAxis.setCategories(labels);
			yAxis.setName(fraction ? "Fraction of molecules" : "Molecules");
			chart.setLegendVisible(true);
			setData(renderer, dataSets);
			setNote(values.getNote().replace("value", "molecule") + (fraction
				? ". Lines show the standard error." : ""));
			xAxis.layout();
		};
	}

	@Override
	protected String getScriptName() {
		return "Fractions";
	}

	@Override
	protected Map<String, String> getScriptValues() {
		final Map<String, String> values = getScriptSettings(groupBy.get());
		values.putAll(ChartScripts.getFractionValues(TAGS.equals(category.get())
			? ScriptTemplates.TAG : category.get()));
		values.put("fraction", FRACTION.equals(height.get()) ? "True" : "False");
		return values;
	}

	@Override
	public Node getIcon() {
		return ActionUtils.icon(TASKS, "1.2em");
	}

	@Override
	public String getName() {
		return "FractionsWidget";
	}

	@Override
	public String getLabel() {
		return "Fractions";
	}
}
