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

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.IntFunction;

/** Processes several time points at once. */
public final class TimePoints {

	private TimePoints() {}

	/**
	 * Finds something at each time point, such as peaks.
	 *
	 * @param timePoints the time points to look at.
	 * @param finder called from several threads.
	 * @return what was found by time point, in their order, without those where
	 *         nothing was found.
	 */
	public static <T> TreeMap<Integer, List<T>> find(
		final Collection<Integer> timePoints, final IntFunction<List<T>> finder)
	{
		final ExecutorService threads = Executors.newFixedThreadPool(Math.max(1,
			Runtime.getRuntime().availableProcessors() - 2));
		try {
			final Map<Integer, Future<List<T>>> results = new LinkedHashMap<>();
			for (int t : timePoints)
				results.put(t, threads.submit(() -> finder.apply(t)));
			final TreeMap<Integer, List<T>> found = new TreeMap<>();
			for (Map.Entry<Integer, Future<List<T>>> result : results.entrySet()) {
				final List<T> list = result.getValue().get();
				if (!list.isEmpty()) found.put(result.getKey(), list);
			}
			return found;
		}
		catch (ExecutionException e) {
			if (e.getCause() instanceof RuntimeException)
				throw (RuntimeException) e.getCause();
			throw new IllegalStateException(e.getCause());
		}
		catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new IllegalStateException("Interrupted while processing the " +
				"time points.", e);
		}
		finally {
			threads.shutdownNow();
		}
	}
}
