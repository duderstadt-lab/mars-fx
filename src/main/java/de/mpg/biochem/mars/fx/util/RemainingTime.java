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

package de.mpg.biochem.mars.fx.util;

import java.util.ArrayList;
import java.util.List;

/**
 * Estimates how long a task still takes from its progress. It uses the recent
 * speed, so it adapts when a task gets faster or slower, and counts down between
 * the updates of the progress. All times are in seconds.
 */
class RemainingTime {

	// Nothing is shown before there is enough to go on.
	private static final double MIN_TIME = 6;
	private static final int MIN_UPDATES = 3;
	private static final double MIN_INTERVAL = 0.3;
	// The recent speed is that of at least this time and part of the task.
	private static final double MIN_WINDOW = 45;
	private static final double WINDOW_PART = 0.5;
	// How fast the time shown follows the estimate.
	private static final double SMOOTHING = 2;
	// A pause is not counted beyond this many times the second longest.
	private static final double MAX_PAUSE = 3;

	private static class Update {

		private final double time;
		private final double progress;

		private Update(final double time, final double progress) {
			this.time = time;
			this.progress = progress;
		}
	}

	// The recent ones, only those where the progress changed.
	private final List<Update> updates = new ArrayList<>();
	private double start;
	// Negative if there is none.
	private double shown = -1;
	// Follows the estimate, up and down.
	private double smooth = -1;
	private double lastShown;

	/** Forgets everything, for another task. */
	void reset() {
		updates.clear();
		shown = -1;
		smooth = -1;
	}

	/**
	 * @param now the time.
	 * @param progress the part of the task that is finished.
	 */
	void setProgress(final double now, final double progress) {
		// Not started, or finished.
		if (progress <= 0 || progress >= 1) {
			reset();
			return;
		}
		if (!updates.isEmpty()) {
			final double last = updates.get(updates.size() - 1).progress;
			if (progress == last) return;
			// The next step of a task that has several. Threads can also be slightly
			// out of order.
			if (progress < last) {
				if (last - progress < 0.05) return;
				reset();
			}
		}
		if (updates.isEmpty()) start = now;

		final double window = Math.max(MIN_WINDOW, WINDOW_PART * (now - start));
		// Those at about the same time are one, such as when several threads finish
		// together. This also keeps the list short.
		final int size = updates.size();
		if (size > 0) {
			final double interval = Math.max(MIN_INTERVAL, window / 200);
			final double before = size == 1 ? start : updates.get(size - 2).time;
			if (now - before < interval) updates.remove(size - 1);
		}
		updates.add(new Update(now, progress));
		// Always enough of them if they are rare.
		while (updates.size() > MIN_UPDATES + 1 && updates.get(1).time < now -
			window)
			updates.remove(0);
	}

	/** The time left, or a negative number if it is not known. */
	double get(final double now) {
		final double estimate = estimate(now);
		if (estimate < 0) shown = smooth = -1;
		else if (shown < 0) shown = smooth = estimate;
		else {
			final double passed = now - lastShown;
			smooth = Math.max(0, smooth - passed);
			smooth += (estimate - smooth) * (1 - Math.exp(-passed / (SMOOTHING +
				0.05 * smooth)));
			// Waits if there is slightly more left, instead of counting up.
			if (smooth < shown || smooth > 1.1 * shown + 2) shown = smooth;
		}
		lastShown = now;
		return shown;
	}

	private double estimate(final double now) {
		if (updates.size() < MIN_UPDATES || now - start < MIN_TIME) return -1;
		final Update first = updates.get(0);
		final Update last = updates.get(updates.size() - 1);
		final double time = getTimeWithoutPause();
		if (time <= 0) return -1;
		final double left = (1 - last.progress) * time / (last.progress -
			first.progress);
		// Stops counting down when the next update is late.
		final double interval = time / (updates.size() - 1);
		return Math.max(0, left - Math.min(now - last.time, 2 * interval));
	}

	/**
	 * The time of the recent updates. If they stopped once for unusually long, it
	 * most likely does not happen again and says nothing about the speed.
	 */
	private double getTimeWithoutPause() {
		double longest = 0;
		double second = 0;
		for (int i = 1; i < updates.size(); i++) {
			final double interval = updates.get(i).time - updates.get(i - 1).time;
			if (interval > longest) {
				second = longest;
				longest = interval;
			}
			else second = Math.max(second, interval);
		}
		final double time = updates.get(updates.size() - 1).time - updates.get(0).time;
		return time - Math.max(0, longest - MAX_PAUSE * second);
	}

	/** Such as about 1 h 20 min, about 5 min or 12 s. Empty if not known. */
	static String format(final double seconds) {
		if (seconds < 0) return "";
		if (seconds < 59.5) return Math.max(1, Math.round(seconds)) + " s";
		final long minutes = Math.round(seconds / 60);
		if (minutes < 60) return "about " + minutes + " min";
		final long rounded = Math.round(minutes / 5.0) * 5;
		return "about " + rounded / 60 + " h" + (rounded % 60 == 0 ? "" : " " +
			rounded % 60 + " min");
	}
}
