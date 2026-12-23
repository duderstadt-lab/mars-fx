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

import java.util.concurrent.Callable;

import bdv.util.volatiles.SharedQueue;

/**
 * A queue that lets its threads finish the blocks they are loading when it is
 * shut down. {@link SharedQueue} interrupts them, which makes requests to S3
 * fail and print their stack trace. Blocks that are still waiting are dropped.
 */
public class BlockQueue extends SharedQueue {

	private final Object lock = new Object();

	// Guarded by lock.
	private int loading = 0;
	private boolean closed = false;

	public BlockQueue(final int numThreads) {
		super(numThreads);
	}

	@Override
	public void put(final Callable<?> block, final int priority,
		final boolean enqueueToFront)
	{
		super.put(() -> {
			synchronized (lock) {
				if (closed) return null;
				loading++;
			}
			try {
				return block.call();
			}
			finally {
				synchronized (lock) {
					loading--;
					if (closed && loading == 0) stopThreads();
				}
			}
		}, priority, enqueueToFront);
	}

	/** Returns at once. The threads stop when nothing is being loaded. */
	@Override
	public void shutdown() {
		synchronized (lock) {
			if (closed) return;
			closed = true;
			clear();
			if (loading == 0) stopThreads();
		}
	}

	private void stopThreads() {
		super.shutdown();
	}
}
