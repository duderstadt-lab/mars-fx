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

import java.io.FileNotFoundException;
import java.io.IOException;
import java.net.ConnectException;
import java.net.NoRouteToHostException;
import java.net.SocketTimeoutException;
import java.net.UnknownHostException;
import java.nio.file.NoSuchFileException;

import org.janelia.saalfeldlab.n5.N5Exception;

import de.mpg.biochem.mars.metadata.MarsBdvSource;
import mpicbg.spim.data.SpimDataException;
import software.amazon.awssdk.awscore.exception.AwsServiceException;
import software.amazon.awssdk.core.exception.SdkException;

/**
 * Thrown if a source can't be opened. Names the source and gives the reason in
 * words for users.
 */
public class SourceException extends IOException {

	private final MarsBdvSource source;

	SourceException(final MarsBdvSource source, final Throwable cause) {
		super("Source " + source.getName() + " (" + source.getPath() +
			"): " + getReason(cause), cause);
		this.source = source;
	}

	/** The source that can't be opened. */
	public MarsBdvSource getSource() {
		return source;
	}

	/**
	 * True if images can't be reached or read, for example because of a wrong
	 * address or a missing VPN connection. False for errors in the software.
	 */
	public static boolean isUnavailable(final Throwable error) {
		for (Throwable e = error; e != null; e = e.getCause())
			if (!(e instanceof SourceException) && (e instanceof IOException ||
				e instanceof N5Exception || e instanceof SdkException ||
				e instanceof SpimDataException)) return true;
		return false;
	}

	/** True if the server of the images can't be reached. */
	public static boolean isOffline(final Throwable error) {
		for (Throwable e = error; e != null; e = e.getCause())
			if (e instanceof UnknownHostException || isSilent(e)) return true;
		return false;
	}

	/** Why images can't be opened, in one sentence. */
	public static String getReason(final Throwable error) {
		for (Throwable e = error; e != null; e = e.getCause()) {
			if (e instanceof UnknownHostException) return "The server" + getHost(
				e) + " could not be found.";
			if (isSilent(e)) return "The server does not answer.";
			if (e instanceof FileNotFoundException ||
				e instanceof NoSuchFileException) return "There is no such file or folder.";
			if (e instanceof AwsServiceException) {
				final int status = ((AwsServiceException) e).statusCode();
				if (status == 401 || status == 403)
					return "The server does not allow access to it.";
				if (status == 404) return "The server has nothing at this address.";
			}
		}
		// The first one is about what was opened, its causes are about details.
		final Throwable e = error instanceof SourceException ? error.getCause()
			: error;
		final String message = e.getMessage();
		return message == null || message.isBlank() ? e.getClass()
			.getSimpleName() : message.strip().lines().findFirst().get();
	}

	private static boolean isSilent(final Throwable e) {
		return e instanceof ConnectException ||
			e instanceof NoRouteToHostException ||
			e instanceof SocketTimeoutException;
	}

	/** The message is the host, sometimes followed by a colon and details. */
	private static String getHost(final Throwable e) {
		final String message = e.getMessage();
		if (message == null) return "";
		final String host = message.split(":", 2)[0].strip();
		return host.isEmpty() || host.contains(" ") ? "" : " " + host;
	}
}
