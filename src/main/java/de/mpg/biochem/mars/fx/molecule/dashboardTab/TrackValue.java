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

import java.util.Arrays;
import java.util.function.ToDoubleFunction;

import de.mpg.biochem.mars.fx.molecule.dashboardTab.ChartData.Line;

/**
 * A number calculated from a track, with the Python code for the same. In Python
 * a track is a DataFrame with the columns x and y.
 *
 * @author Karl Duderstadt
 */
enum TrackValue {
		SPEED("rate, either direction", "Rate of %s, either direction", 3,
			line -> Math.abs(getSlope(line)),
			"abs(np.polyfit(track.x, track.y, 1)[0])"),
		RATE("rate", "Rate of %s", 3, TrackValue::getSlope,
			"np.polyfit(track.x, track.y, 1)[0]"),
		DISTANCE("distance", "Distance in %s", 1, line -> Arrays.stream(line.y())
			.max().getAsDouble() - Arrays.stream(line.y()).min().getAsDouble(),
			"track.y.max() - track.y.min()"),
		CHANGE("change from start to end", "Change of %s", 1, line -> getEnd(line) -
			getStart(line),
			"track.y[track.x.idxmax()] - track.y[track.x.idxmin()]"),
		DURATION("duration", "Duration", 1, line -> Arrays.stream(line.x()).max()
			.getAsDouble() - Arrays.stream(line.x()).min().getAsDouble(),
			"track.x.max() - track.x.min()"),
		START("start", "Start of %s", 1, TrackValue::getStart,
			"track.y[track.x.idxmin()]"),
		END("end", "End of %s", 1, TrackValue::getEnd, "track.y[track.x.idxmax()]"),
		MEAN("mean", "Mean of %s", 1, line -> Arrays.stream(line.y()).average()
			.getAsDouble(), "track.y.mean()"),
		DEVIATION("standard deviation", "Standard deviation of %s", 2, line -> {
			final double mean = Arrays.stream(line.y()).average().getAsDouble();
			return Math.sqrt(Arrays.stream(line.y()).map(y -> (y - mean) * (y - mean))
				.sum() / (line.y().length - 1));
		}, "track.y.std()");

	/** So they can't be mistaken for parameters. */
	private static final String START_OF_NAME = "Track: ";

	private final String name;
	private final String label;
	private final int points;
	private final ToDoubleFunction<Line> function;
	private final String python;

	TrackValue(final String name, final String label, final int points,
		final ToDoubleFunction<Line> function, final String python)
	{
		this.name = START_OF_NAME + name;
		this.label = label;
		this.points = points;
		this.function = function;
		this.python = python;
	}

	/** The name in menus. */
	String getName() {
		return name;
	}

	/** The name of an axis. */
	String getLabel(final String column, final String time) {
		final boolean seconds = time != null && time.endsWith("(s)");
		return String.format(label, column) + (this == DURATION ? seconds ? " (s)"
			: " (time points)" : this == RATE || this == SPEED ? seconds ? " (1/s)"
				: " (per time point)" : "");
	}

	/** NaN if the track is too short. */
	double calculate(final Line line) {
		return line.x().length < points ? Double.NaN : function.applyAsDouble(line);
	}

	/** What it is, for the settings. */
	String getHelp() {
		return switch (this) {
			case SPEED -> "How fast the column changes: the slope of a straight line through each track, without its sign.";
			case RATE -> "How fast the column changes: the slope of a straight line through each track. Negative if it decreases.";
			case DISTANCE -> "The highest minus the lowest value of each track.";
			case CHANGE -> "The last minus the first value of each track.";
			case DURATION -> "The time from the first to the last point of each track.";
			case START -> "The first value of each track.";
			case END -> "The last value of each track.";
			case MEAN -> "The mean of all values of each track.";
			case DEVIATION -> "How much the values of each track vary.";
		};
	}

	/** The fewest points of a track. */
	int getPoints() {
		return points;
	}

	String getPython() {
		return python;
	}

	/** Null for the name of a parameter. */
	static TrackValue of(final String name) {
		return Arrays.stream(values()).filter(value -> value.name.equals(name))
			.findFirst().orElse(null);
	}

	/** Of a line fit. */
	static double getSlope(final Line line) {
		final double x = Arrays.stream(line.x()).average().orElse(Double.NaN);
		final double y = Arrays.stream(line.y()).average().orElse(Double.NaN);
		double xy = 0;
		double xx = 0;
		for (int i = 0; i < line.x().length; i++) {
			xy += (line.x()[i] - x) * (line.y()[i] - y);
			xx += (line.x()[i] - x) * (line.x()[i] - x);
		}
		return xy / xx;
	}

	static double getStart(final Line line) {
		return line.y()[getFirst(line)];
	}

	/** The index of the first time. */
	static int getFirst(final Line line) {
		int first = 0;
		for (int i = 1; i < line.x().length; i++)
			if (line.x()[i] < line.x()[first]) first = i;
		return first;
	}

	private static double getEnd(final Line line) {
		int last = 0;
		for (int i = 1; i < line.x().length; i++)
			if (line.x()[i] > line.x()[last]) last = i;
		return line.y()[last];
	}
}
