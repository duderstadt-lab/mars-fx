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

import static org.kordamp.ikonli.fontawesome.FontAwesome.TAG;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.scijava.plugin.Parameter;
import org.scijava.plugin.Plugin;
import org.scijava.plugin.SciJavaPlugin;

import de.mpg.biochem.mars.fx.dashboard.AbstractDashboardWidget;
import de.mpg.biochem.mars.fx.util.ActionUtils;
import de.mpg.biochem.mars.metadata.MarsMetadata;
import de.mpg.biochem.mars.molecule.Molecule;
import de.mpg.biochem.mars.molecule.MoleculeArchive;
import de.mpg.biochem.mars.molecule.MoleculeArchiveIndex;
import de.mpg.biochem.mars.molecule.MoleculeArchiveProperties;
import javafx.animation.Interpolator;
import javafx.animation.KeyFrame;
import javafx.animation.KeyValue;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.beans.property.DoubleProperty;
import javafx.beans.property.SimpleDoubleProperty;
import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.util.Duration;
import net.imagej.ops.Initializable;

/**
 * A bar for each tag with the number of molecules that have it. The full length
 * is all molecules. With the mouse over a tag, the bars show how many of its
 * molecules have the other tags.
 *
 * @author Karl Duderstadt
 */
@Plugin(type = MoleculeArchiveDashboardWidget.class,
	name = "TagFrequencyWidget")
public class TagFrequencyWidget extends AbstractDashboardWidget implements
	MoleculeArchiveDashboardWidget, SciJavaPlugin, Initializable
{

	private static final double BAR_HEIGHT = 10;

	/** Of the bars of all molecules while the mouse is over a tag. */
	private static final double FAINT = 0.3;

	@Parameter
	protected MoleculeArchive<Molecule, MarsMetadata, MoleculeArchiveProperties<Molecule, MarsMetadata>, MoleculeArchiveIndex<Molecule, MarsMetadata>> archive;

	private final VBox rows = new VBox();
	private final Label noteLabel = new Label();
	private List<Row> bars = List.of();
	private Timeline timeline = new Timeline();
	private int total;
	private String note = "";

	/** A tag with the molecules that have it, by their index. */
	private record Tag(String name, BitSet molecules) {

		int size() {
			return molecules.cardinality();
		}

		/** The number of molecules with both tags. */
		int getOverlap(final Tag other) {
			final BitSet both = (BitSet) molecules.clone();
			both.and(other.molecules);
			return both.cardinality();
		}
	}

	/** The bar of a tag. */
	private final class Row extends VBox {

		private final Tag tag;
		private final Label count = new Label();
		private final Region whole = new Region();
		private final Region part = new Region();
		/** The filled fraction of the bar. */
		private final DoubleProperty filled = new SimpleDoubleProperty();

		private Row(final Tag tag, final String color) {
			super(3);
			this.tag = tag;
			final Label name = new Label(tag.name());
			name.setMinWidth(0);
			count.setMinWidth(Region.USE_PREF_SIZE);
			final Region space = new Region();
			HBox.setHgrow(space, Priority.ALWAYS);

			final Pane bar = new Pane();
			bar.setMinHeight(BAR_HEIGHT);
			bar.setMaxHeight(BAR_HEIGHT);
			bar.setStyle(getStyle("rgba(128, 128, 128, 0.2)"));
			whole.setStyle(getStyle(color));
			whole.setOpacity(FAINT);
			whole.prefWidthProperty().bind(bar.widthProperty().multiply((double) tag
				.size() / total));
			part.setStyle(getStyle(color));
			part.prefWidthProperty().bind(bar.widthProperty().multiply(filled));
			// Rare tags can be seen, too.
			whole.setMinWidth(3);
			whole.setPrefHeight(BAR_HEIGHT);
			part.setPrefHeight(BAR_HEIGHT);
			bar.getChildren().addAll(whole, part);

			getChildren().addAll(new HBox(5, name, space, count), bar);
			// No gaps between the rows, or it flickers when the mouse moves.
			setPadding(new Insets(4, 10, 4, 10));
			setOnMouseEntered(e -> show(tag));
		}

		private String getStyle(final String color) {
			return "-fx-background-radius: 3; -fx-background-color: " + color + ";";
		}
	}

	@Override
	public void initialize() {
		super.initialize();

		rows.setPadding(new Insets(0, 0, 5, 0));
		rows.setOnMouseExited(e -> show(null));
		final ScrollPane scrollPane = new ScrollPane(rows);
		scrollPane.setFitToWidth(true);
		scrollPane.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
		scrollPane.setStyle(
			"-fx-background: transparent; -fx-background-color: transparent;");

		noteLabel.setPadding(new Insets(5, 10, 5, 10));
		noteLabel.setMinHeight(Region.USE_PREF_SIZE);
		final BorderPane pane = new BorderPane();
		pane.setCenter(scrollPane);
		pane.setBottom(noteLabel);
		setContent(getIcon(), pane);
		getContentTab().setText(getLabel());

		rootPane.setMinSize(300, 250);
		rootPane.setMaxSize(300, 250);
	}

	@Override
	public void run() {
		final List<String> uids = archive.getMoleculeUIDs();
		final Map<String, BitSet> molecules = new HashMap<>();
		int untagged = 0;
		for (int i = 0; i < uids.size(); i++) {
			boolean tagged = false;
			for (final String tag : archive.moleculeTags(uids.get(i))) {
				molecules.computeIfAbsent(tag, key -> new BitSet()).set(i);
				tagged = true;
			}
			if (!tagged) untagged++;
		}
		// The most frequent tag is first.
		final List<Tag> tags = molecules.entrySet().stream().map(
			entry -> new Tag(entry.getKey(), entry.getValue())).sorted(Comparator
				.comparingInt(Tag::size).reversed().thenComparing(Tag::name)).toList();

		final String text = uids.size() + (uids.size() == 1 ? " molecule"
			: " molecules") + (untagged > 0 ? ", " + untagged + " without a tag"
				: "");
		Platform.runLater(() -> {
			total = uids.size();
			note = text;
			final List<Row> newBars = new ArrayList<>();
			for (final Tag tag : tags)
				newBars.add(new Row(tag, AbstractChartWidget.COLORS[newBars.size() %
					AbstractChartWidget.COLORS.length]));
			bars = newBars;
			rows.getChildren().setAll(newBars);
			show(null);
		});
	}

	/**
	 * Shows how many molecules have each tag.
	 *
	 * @param selected Only those with this tag, or null for all molecules.
	 */
	private void show(final Tag selected) {
		timeline.stop();
		timeline = new Timeline();
		final int molecules = selected == null ? total : selected.size();
		for (final Row row : bars) {
			final int count = selected == null ? row.tag.size() : row.tag.getOverlap(
				selected);
			row.count.setText(count + " (" + getPercentage(count, molecules) + ")");
			row.setOpacity(count == 0 ? 0.5 : 1);
			timeline.getKeyFrames().add(new KeyFrame(Duration.millis(250),
				new KeyValue(row.filled, (double) count / total,
					Interpolator.EASE_BOTH)));
		}
		noteLabel.setText(selected == null ? note : "Of the " + molecules +
			" with " + selected.name());
		timeline.play();
	}

	/** Never 0% or 100% if that is only rounded. */
	static String getPercentage(final int count, final int total) {
		final double percentage = 100.0 * count / total;
		if (count > 0 && percentage < 1) return "<1%";
		if (count < total && percentage > 99) return ">99%";
		return Math.round(percentage) + "%";
	}

	@Override
	protected void createIOMaps() {
		// Nothing to save
	}

	@Override
	public void setArchive(
		MoleculeArchive<Molecule, MarsMetadata, MoleculeArchiveProperties<Molecule, MarsMetadata>, MoleculeArchiveIndex<Molecule, MarsMetadata>> archive)
	{
		this.archive = archive;
	}

	@Override
	public
		MoleculeArchive<Molecule, MarsMetadata, MoleculeArchiveProperties<Molecule, MarsMetadata>, MoleculeArchiveIndex<Molecule, MarsMetadata>>
		getArchive()
	{
		return archive;
	}

	@Override
	public Node getIcon() {
		return (Node) ActionUtils.icon(TAG, "1.2em");
	}

	@Override
	public String getLabel() {
		return "Molecules per tag";
	}

	@Override
	public boolean isRunWhenAdded() {
		return true;
	}

	@Override
	public String getName() {
		return "TagFrequencyWidget";
	}
}
