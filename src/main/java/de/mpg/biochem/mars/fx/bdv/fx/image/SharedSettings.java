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
package de.mpg.biochem.mars.fx.bdv.fx.image;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Settings of the sections and the display options by section title. Shared by
 * the Image tabs of an archive window, so a change in one is made in the other
 * too. Only settings that were changed or restored are kept, so each tab
 * starts with its own defaults. Used on the JavaFX thread.
 */
class SharedSettings {

	/** Called when settings are changed. */
	interface Listener {

		/**
		 * @param source the pane they were changed in.
		 * @param changed only the settings that changed.
		 */
		void changed(Object source, String title, Map<String, String> changed);
	}

	private final Map<String, Map<String, String>> values =
		new LinkedHashMap<>();
	private final List<Listener> listeners = new CopyOnWriteArrayList<>();
	private final List<Runnable> resetListeners = new CopyOnWriteArrayList<>();

	void addListener(final Listener listener) {
		listeners.add(listener);
	}

	/**
	 * Adds a listener that is called when all settings are replaced, after which
	 * those that are not stored are the defaults again.
	 */
	void addResetListener(final Runnable listener) {
		resetListeners.add(listener);
	}

	/** Replaces all settings, for example with those of another file. */
	void replaceAll(final Map<String, Map<String, String>> all) {
		values.clear();
		all.forEach((title, settings) -> values.put(title, new LinkedHashMap<>(
			settings)));
		resetListeners.forEach(Runnable::run);
	}

	/** The settings of a section, or null if none were changed or restored. */
	Map<String, String> get(final String title) {
		final Map<String, String> settings = values.get(title);
		return settings == null ? null : new LinkedHashMap<>(settings);
	}

	/** All of them, by title. */
	Map<String, Map<String, String>> getAll() {
		final Map<String, Map<String, String>> all = new LinkedHashMap<>();
		values.forEach((title, settings) -> all.put(title, new LinkedHashMap<>(
			settings)));
		return all;
	}

	/** Stores changed settings and tells the listeners. */
	void put(final Object source, final String title,
		final Map<String, String> changed)
	{
		if (changed.isEmpty()) return;
		values.computeIfAbsent(title, k -> new LinkedHashMap<>()).putAll(changed);
		final Map<String, String> copy = new LinkedHashMap<>(changed);
		listeners.forEach(listener -> listener.changed(source, title, copy));
	}
}
