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
package de.mpg.biochem.mars.fx.bdv.commands;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

import org.scijava.command.DynamicCommand;
import org.scijava.module.MutableModuleItem;

import de.mpg.biochem.mars.fx.bdv.MarsBdvView;

/**
 * The choices of the {@code source} input of the commands. The source the user
 * chose is kept for all records that have it, and until the archive is closed
 * for when the command is opened again.
 */
public final class SourceChoices {

	// By view and class of the command.
	private static final Map<MarsBdvView, Map<Class<?>, String>> CHOSEN =
		new WeakHashMap<>();

	private SourceChoices() {}

	/** Offers the sources of the record shown when the command is opened. */
	public static void initialize(final DynamicCommand command,
		final MarsBdvView view)
	{
		offer(command, view, getChosen(command, view));
	}

	/**
	 * Offers the sources of the record shown. If it does not have the one chosen,
	 * its first one is used until a record that has it is shown.
	 */
	public static void update(final DynamicCommand command,
		final MarsBdvView view)
	{
		remember(command, view);
		offer(command, view, getChosen(command, view));
	}

	/** Remembers the source chosen, for when the command is opened again. */
	public static void remember(final DynamicCommand command,
		final MarsBdvView view)
	{
		final List<String> offered = getItem(command).getChoices();
		final Object current = command.getInput("source");
		if (offered == null || current == null || !offered.contains(current))
			return;
		final String chosen = getChosen(command, view);
		// Not if it only stands in for the one chosen.
		if (chosen != null && !offered.contains(chosen) && current.equals(offered
			.get(0))) return;
		synchronized (CHOSEN) {
			CHOSEN.computeIfAbsent(view, v -> new HashMap<>()).put(command
				.getClass(), (String) current);
		}
	}

	private static String getChosen(final DynamicCommand command,
		final MarsBdvView view)
	{
		synchronized (CHOSEN) {
			final Map<Class<?>, String> chosen = CHOSEN.get(view);
			return chosen == null ? null : chosen.get(command.getClass());
		}
	}

	private static void offer(final DynamicCommand command,
		final MarsBdvView view, final String chosen)
	{
		final List<String> names = view.getSourceNames();
		getItem(command).setChoices(names);
		if (chosen != null && names.contains(chosen)) command.setInput("source",
			chosen);
		else if (!names.isEmpty() && !names.contains(command.getInput("source")))
			command.setInput("source", names.get(0));
	}

	private static MutableModuleItem<String> getItem(
		final DynamicCommand command)
	{
		return command.getInfo().getMutableInput("source", String.class);
	}
}
