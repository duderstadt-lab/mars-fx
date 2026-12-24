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

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Future;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

import net.imglib2.Interval;
import net.imglib2.RandomAccess;
import net.imglib2.RandomAccessibleInterval;
import net.imglib2.type.Type;

import bdv.viewer.Source;
import de.mpg.biochem.mars.n5.BlockSource;

/**
 * Loads the blocks of an image all at once. Code that reads the pixels one after
 * the other waits for each block before it gets to the next one, which takes
 * long if they come over the network.
 */
public final class BlockLoader {

	// Most of the time they wait for the disk or the network.
	private static final int THREADS = 32;

	private static final ThreadPoolExecutor EXECUTOR = createExecutor();

	private BlockLoader() {}

	private static ThreadPoolExecutor createExecutor() {
		final ThreadPoolExecutor executor = new ThreadPoolExecutor(THREADS,
			THREADS, 30, TimeUnit.SECONDS, new LinkedBlockingQueue<>(), r -> {
				final Thread thread = new Thread(r, "Mars block loader");
				thread.setDaemon(true);
				return thread;
			});
		// None are left when nothing is loaded.
		executor.allowCoreThreadTimeOut(true);
		return executor;
	}

	/**
	 * Loads a region and waits for it. Blocks that are already loaded are not
	 * loaded again. Returns at once if the source does not have blocks. A block
	 * that can't be loaded is ignored here and an error when its pixels are read.
	 *
	 * @param source a source with every pixel present when it is read.
	 * @param t the time point.
	 * @param region X and Y in the pixels of the source. Can be larger than the
	 *          image.
	 */
	public static void load(final Source<?> source, final int t,
		final Interval region)
	{
		load(source, t, region, () -> false);
	}

	/**
	 * Same as {@link #load(Source, int, Interval)}, but blocks are left out from
	 * when {@code cancelled} is true.
	 */
	public static void load(final Source<?> source, final int t,
		final Interval region, final BooleanSupplier cancelled)
	{
		if (!(source instanceof BlockSource)) return;
		final int[] size = ((BlockSource) source).getBlockSize();
		if (size == null || !source.isPresent(t)) return;
		final RandomAccessibleInterval<?> image = source.getSource(t, 0);

		final List<long[]> pixels = new ArrayList<>();
		for (long y : blockStarts(image, region, 1, size[1]))
			for (long x : blockStarts(image, region, 0, size[0])) {
				final long[] pixel = image.minAsLongArray();
				pixel[0] = x;
				pixel[1] = y;
				pixels.add(pixel);
			}
		if (pixels.size() == 1) {
			try {
				if (!cancelled.getAsBoolean()) read(image, pixels.get(0));
			}
			catch (RuntimeException e) {
				// See above.
			}
			return;
		}

		final List<Future<?>> blocks = new ArrayList<>();
		for (long[] pixel : pixels)
			blocks.add(EXECUTOR.submit(() -> {
				if (!cancelled.getAsBoolean()) read(image, pixel);
			}));
		for (Future<?> block : blocks) {
			try {
				block.get();
			}
			catch (ExecutionException e) {
				// See above.
			}
			catch (InterruptedException e) {
				blocks.forEach(b -> b.cancel(false));
				Thread.currentThread().interrupt();
				return;
			}
		}
	}

	/** The first position in the region of each block. */
	private static List<Long> blockStarts(
		final RandomAccessibleInterval<?> image, final Interval region,
		final int d, final int size)
	{
		final long min = Math.max(image.min(d), region.min(d));
		final long max = Math.min(image.max(d), region.max(d));
		final List<Long> starts = new ArrayList<>();
		for (long start = min; start <= max; start = image.min(d) + ((start - image
			.min(d)) / size + 1) * size)
			starts.add(start);
		return starts;
	}

	private static void read(final RandomAccessibleInterval<?> image,
		final long[] position)
	{
		final RandomAccess<?> access = image.randomAccess();
		access.setPosition(position);
		// The block is only loaded when the value is used.
		((Type<?>) access.get()).copy();
	}
}
