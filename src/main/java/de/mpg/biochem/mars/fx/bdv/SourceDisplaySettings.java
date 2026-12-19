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

package de.mpg.biochem.mars.fx.bdv;

import java.io.IOException;
import java.util.Objects;

import com.fasterxml.jackson.core.JsonParser;

import bdv.tools.brightness.ConverterSetup;
import de.mpg.biochem.mars.molecule.AbstractJsonConvertibleRecord;
import net.imglib2.type.numeric.ARGBType;

/**
 * Display settings (colour, LUT and display range) of one source, saved by source
 * name in the rover file. Used by {@link MarsBdvFrame} and the JavaFX image
 * viewer.
 */
public class SourceDisplaySettings extends AbstractJsonConvertibleRecord {

	public String name;
	public int color;
	public double min, max;
	/** LUT used instead of the colour, or null. Only in the JavaFX viewer. */
	public String lut;
	/** Ends of the range slider, or null. Only in the JavaFX viewer. */
	public Double sliderMin, sliderMax;
	/** Whether the source is shown, or null. Only in the JavaFX viewer. */
	public Boolean visible;
	/** Filter for the image. Only in the JavaFX viewer. */
	public ImageFilter filter = ImageFilter.NONE;

	public SourceDisplaySettings(JsonParser jParser) throws IOException {
		super();
		fromJSON(jParser);
	}

	public SourceDisplaySettings(String name, ConverterSetup converterSetup) {
		this.name = name;
		this.color = converterSetup.getColor().get();
		this.min = converterSetup.getDisplayRangeMin();
		this.max = converterSetup.getDisplayRangeMax();
	}

	/** Whether a source looks the same with the other settings. */
	public boolean sameAs(final SourceDisplaySettings other) {
		return other != null && color == other.color && min == other.min &&
			max == other.max && Objects.equals(lut, other.lut) && Objects.equals(
				sliderMin, other.sliderMin) && Objects.equals(sliderMax,
					other.sliderMax) && Objects.equals(visible, other.visible) &&
			filter.equals(other.filter);
	}

	/** Applies the colour and display range to a converter setup. */
	public void applyTo(ConverterSetup converterSetup) {
		converterSetup.setColor(new ARGBType(color));
		converterSetup.setDisplayRange(min, max);
	}

	@Override
	protected void createIOMaps() {

		setJsonField("name", jGenerator -> jGenerator.writeStringField("name",
			name), jParser -> name = jParser.getText());

		setJsonField("color", jGenerator -> jGenerator.writeNumberField("color",
			color), jParser -> color = jParser.getIntValue());

		setJsonField("lut", jGenerator -> {
			if (lut != null) jGenerator.writeStringField("lut", lut);
		}, jParser -> lut = jParser.getText());

		setJsonField("min", jGenerator -> jGenerator.writeNumberField("min", min),
			jParser -> min = jParser.getDoubleValue());

		setJsonField("max", jGenerator -> jGenerator.writeNumberField("max", max),
			jParser -> max = jParser.getDoubleValue());

		setJsonField("sliderMin", jGenerator -> {
			if (sliderMin != null) jGenerator.writeNumberField("sliderMin",
				sliderMin);
		}, jParser -> sliderMin = jParser.getDoubleValue());

		setJsonField("sliderMax", jGenerator -> {
			if (sliderMax != null) jGenerator.writeNumberField("sliderMax",
				sliderMax);
		}, jParser -> sliderMax = jParser.getDoubleValue());

		setJsonField("visible", jGenerator -> {
			if (visible != null) jGenerator.writeBooleanField("visible", visible);
		}, jParser -> visible = jParser.getBooleanValue());

		setJsonField("filter", jGenerator -> {
			if (!filter.equals(ImageFilter.NONE)) jGenerator.writeStringField(
				"filter", filter.type.name());
		}, jParser -> {
			try {
				filter = new ImageFilter(ImageFilter.Type.valueOf(jParser.getText()),
					filter.size);
			}
			catch (IllegalArgumentException e) {
				// A filter of a later version.
			}
		});

		setJsonField("filterSize", jGenerator -> {
			if (!filter.equals(ImageFilter.NONE)) jGenerator.writeNumberField(
				"filterSize", filter.size);
		}, jParser -> filter = new ImageFilter(filter.type, jParser
			.getDoubleValue()));

	}
}
