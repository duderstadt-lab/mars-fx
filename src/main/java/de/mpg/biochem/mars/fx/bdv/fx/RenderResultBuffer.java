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

package de.mpg.biochem.mars.fx.bdv.fx;

import java.util.function.Supplier;

/**
 * Triple buffering between the renderer and the JavaFX thread, the same
 * scheme as BDV's {@code TripleBuffer}: the renderer writes one buffer, a
 * finished buffer waits as pending, and the viewer reads a third. A buffer is
 * only handed back to the renderer once the viewer has moved on to a newer
 * one, so the renderer never writes the buffer on screen.
 *
 * @param <T> buffer type.
 */
class RenderResultBuffer<T> {

	private final Supplier<T> factory;

	private T writable;
	private T pending;
	private T readable;

	RenderResultBuffer(final Supplier<T> factory) {
		this.factory = factory;
	}

	/** A buffer the renderer may write into. */
	synchronized T getWritableBuffer() {
		if (writable == null) writable = factory.get();
		return writable;
	}

	/** Marks {@code buffer} as finished; it becomes the next to be read. */
	synchronized void doneWriting(final T buffer) {
		// Re-submitting the buffer being read means it was patched in place.
		if (buffer == readable) return;

		final T previousPending = pending;
		pending = buffer;
		// A pending buffer that was never read can be written again.
		if (writable == buffer) writable = previousPending;
	}

	/**
	 * The newest finished buffer, or null if nothing has been rendered yet. The
	 * previously read buffer becomes writable again.
	 */
	synchronized T getReadableBuffer() {
		if (pending != null) {
			final T previousReadable = readable;
			readable = pending;
			pending = null;
			if (writable == null) writable = previousReadable;
		}
		return readable;
	}

	synchronized void clear() {
		writable = null;
		pending = null;
		readable = null;
	}
}
