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
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import net.imglib2.RandomAccessibleInterval;
import net.imglib2.converter.Converter;
import net.imglib2.display.RealARGBColorConverter;
import net.imglib2.type.NativeType;
import net.imglib2.type.numeric.NumericType;

import bdv.BigDataViewer;
import bdv.SpimSource;
import bdv.spimdata.SpimDataMinimal;
import bdv.spimdata.XmlIoSpimDataMinimal;
import bdv.tools.brightness.ConverterSetup;
import bdv.util.volatiles.SharedQueue;
import bdv.viewer.Source;
import bdv.viewer.SourceAndConverter;
import de.mpg.biochem.mars.metadata.MarsBdvSource;
import de.mpg.biochem.mars.metadata.MarsMetadata;
import de.mpg.biochem.mars.n5.MarsN5SourceLoader;
import de.mpg.biochem.mars.n5.SharedN5Source;
import mpicbg.spim.data.SpimDataException;
import mpicbg.spim.data.registration.ViewRegistration;
import mpicbg.spim.data.sequence.ViewId;

/**
 * Builds and caches the BigDataViewer {@link Source}s for the
 * {@link MarsBdvSource}s of metadata records.
 * <p>
 * For each record two lists are kept: the sources to show in a viewer
 * (volatile if requested, so they load progressively) and the non-volatile
 * sources used for export and pixel scanning. Both share the blocks they load,
 * so what is on screen is not read again. N5 sources are loaded with
 * {@link MarsN5SourceLoader}; anything else is opened as a BDV XML (SpimData)
 * dataset.
 *
 * @param <T> pixel type of the sources.
 */
public class MarsBdvSources<T extends NumericType<T> & NativeType<T>> {

	// SharedQueue fetcher threads pull N5/Zarr chunks (local or, for a MinIO/S3-
	// backed archive, over the network) as the user scrubs through timepoints.
	// cores/2 undersizes this badly for a network source: chunk fetches are
	// latency-bound (waiting on a round trip), not CPU-bound, so the old default
	// left most of the possible concurrency unused — the same reasoning that led
	// to widening the Dataset Explorer's bucket-walk thread pool well past core
	// count. Floored at 16 regardless of core count, uncapped above it.
	public static final int SHARED_QUEUE_FETCHER_THREADS = Math.max(16, Runtime
		.getRuntime().availableProcessors());

	private final boolean useVolatile;
	private final SharedQueue sharedQueue;
	private final MarsN5SourceLoader sourceLoader = new MarsN5SourceLoader();

	private final Map<String, List<Source<T>>> viewSources = new HashMap<>();
	private final Map<String, List<Source<T>>> exportSources = new HashMap<>();
	private final Map<String, Map<String, long[]>> sourceDimensions =
		new HashMap<>();

	private int numTimePoints = 1;

	public MarsBdvSources(final boolean useVolatile) {
		this.useVolatile = useVolatile;
		this.sharedQueue = new BlockQueue(SHARED_QUEUE_FETCHER_THREADS);
	}

	/**
	 * Loads the sources of a metadata record unless they are already cached.
	 *
	 * @param meta the metadata record.
	 * @throws SourceException if a source cannot be opened. Nothing is cached for
	 *           the record in that case.
	 */
	public synchronized void load(final MarsMetadata meta)
		throws SourceException
	{
		if (viewSources.containsKey(meta.getUID())) return;

		final List<Source<T>> sources = new ArrayList<>();
		final List<Source<T>> sourcesForExport = new ArrayList<>();

		for (MarsBdvSource marsSource : meta.getBdvSources()) {
			try {
				open(marsSource, meta, sources, sourcesForExport);
			}
			catch (IOException | RuntimeException e) {
				throw new SourceException(marsSource, e);
			}
		}

		viewSources.put(meta.getUID(), sources);
		exportSources.put(meta.getUID(), sourcesForExport);
	}

	@SuppressWarnings("unchecked")
	private void open(final MarsBdvSource marsSource, final MarsMetadata meta,
		final List<Source<T>> sources, final List<Source<T>> sourcesForExport)
		throws IOException
	{
		if (marsSource.getPath() == null || marsSource.getPath().isBlank())
			throw new IOException("The source has no address.");
		if (!marsSource.isN5()) {
			final Source<T> source = loadAsSpimDataMinimal(marsSource, meta);
			sources.add(source);
			sourcesForExport.add(source);
			return;
		}
		if (useVolatile) {
			final SharedN5Source<T> shared = sourceLoader.loadN5SharedSource(
				marsSource, meta, sharedQueue);
			// The viewer gets the volatile type of T.
			sources.add((Source<T>) shared.getVolatileSource());
			sourcesForExport.add(shared.getSource());
		}
		else {
			final Source<T> source = sourceLoader.loadN5Source(marsSource, meta);
			sources.add(source);
			sourcesForExport.add(source);
		}
		syncSourceLoaderState(marsSource, meta);
	}

	/** True if the sources of the record with this UID are loaded. */
	public synchronized boolean contains(final String metaUID) {
		return viewSources.containsKey(metaUID);
	}

	/** Sources to show in a viewer (volatile if requested), or null. */
	public synchronized List<Source<T>> getViewSources(final String metaUID) {
		return viewSources.get(metaUID);
	}

	/** Non-volatile sources for export and pixel scanning, or null. */
	public synchronized List<Source<T>> getExportSources(final String metaUID) {
		return exportSources.get(metaUID);
	}

	/** Dimensions of a loaded source, or null if unknown. */
	public synchronized long[] getDimensions(final String metaUID,
		final String sourceName)
	{
		final Map<String, long[]> dims = sourceDimensions.get(metaUID);
		return (dims == null) ? null : dims.get(sourceName);
	}

	/** Largest number of time points across all loaded sources. */
	public synchronized int getNumTimePoints() {
		return numTimePoints;
	}

	/**
	 * Largest number of time points across the sources of one record (the last
	 * dimension of each source), or {@link #getNumTimePoints()} if the record's
	 * source dimensions are unknown.
	 */
	public synchronized int getNumTimePoints(final String metaUID) {
		final Map<String, long[]> dims = sourceDimensions.get(metaUID);
		if (dims == null || dims.isEmpty()) return numTimePoints;
		long max = 1;
		for (long[] d : dims.values())
			if (d != null && d.length > 0) max = Math.max(max, d[d.length - 1]);
		return (int) max;
	}

	public boolean isVolatile() {
		return useVolatile;
	}

	public SharedQueue getSharedQueue() {
		return sharedQueue;
	}

	/**
	 * Closes the N5 readers and stops the threads that load blocks once they are
	 * done with the current ones. Cached sources must not be used afterwards.
	 */
	public synchronized void close() {
		sharedQueue.shutdown();
		sourceLoader.close();
		viewSources.clear();
		exportSources.clear();
		sourceDimensions.clear();
	}

	/**
	 * Wraps a source with a converter to ARGB and a {@link ConverterSetup}
	 * exactly as {@code BdvFunctions.show(Source, ...)} does, so a viewer built
	 * on these renders like a BigDataViewer window. Converters of real valued
	 * sources are {@link LutColorConverter}s, so a LUT can be used instead of a
	 * color.
	 *
	 * @param source the source.
	 * @param setupId setup id for the {@link ConverterSetup}.
	 * @return the wrapped source and its converter setup.
	 */
	@SuppressWarnings({ "rawtypes", "unchecked" })
	public static SourceAndConverterSetup createSourceAndConverter(
		final Source<?> source, final int setupId)
	{
		final Object type = source.getType();
		if (!(type instanceof NumericType)) throw new IllegalArgumentException(
			"Unknown source type. Expected a NumericType.");
		Converter converter = BigDataViewer.createConverterToARGB(
			(NumericType) type);
		if (converter instanceof RealARGBColorConverter) converter =
			new LutColorConverter((RealARGBColorConverter) converter);
		final SourceAndConverter<?> soc = BigDataViewer.wrapWithTransformedSource(
			new SourceAndConverter(source, converter));
		return new SourceAndConverterSetup(soc, BigDataViewer.createConverterSetup(
			soc, setupId));
	}

	/** A {@link SourceAndConverter} and its {@link ConverterSetup}. */
	public static class SourceAndConverterSetup {

		public final SourceAndConverter<?> sourceAndConverter;
		public final ConverterSetup converterSetup;

		SourceAndConverterSetup(final SourceAndConverter<?> sourceAndConverter,
			final ConverterSetup converterSetup)
		{
			this.sourceAndConverter = sourceAndConverter;
			this.converterSetup = converterSetup;
		}
	}

	private void syncSourceLoaderState(final MarsBdvSource marsSource,
		final MarsMetadata meta)
	{
		if (sourceLoader.getNumTimePoints() > numTimePoints) numTimePoints =
			sourceLoader.getNumTimePoints();

		final long[] dimensions = sourceLoader.getDimensions(meta.getUID(),
			marsSource.getName());
		if (dimensions != null) sourceDimensions.computeIfAbsent(meta.getUID(),
			k -> new HashMap<>()).put(marsSource.getName(), dimensions);
	}

	private Source<T> loadAsSpimDataMinimal(final MarsBdvSource source,
		final MarsMetadata meta) throws IOException
	{
		SpimDataMinimal spimData;
		try {
			spimData = new XmlIoSpimDataMinimal().load(source.getPath());

			// Add transforms to spimData...
			final Map<ViewId, ViewRegistration> registrations = spimData
				.getViewRegistrations().getViewRegistrations();

			for (ViewId id : registrations.keySet()) {
				if (source.getCorrectDrift()) {
					final double dX = meta.getPlane(0, 0, 0, id.getTimePointId())
						.getXDrift();
					final double dY = meta.getPlane(0, 0, 0, id.getTimePointId())
						.getYDrift();
					registrations.get(id).getModel().set(source.getAffineTransform3D(dX,
						dY));
				}
				else registrations.get(id).getModel().set(source
					.getAffineTransform3D());
			}

			if (spimData.getSequenceDescription().getTimePoints()
				.size() > numTimePoints) numTimePoints = spimData
					.getSequenceDescription().getTimePoints().size();

			final Source<T> spimSource = new SpimSource<T>(spimData, 0, source
				.getName());

			// There must be a better way to get the dimensions from a spimSource...
			final RandomAccessibleInterval<T> img = spimSource.getSource(0, 0);

			final int dims = img.numDimensions();
			final long[] dimensions = new long[dims + 1];
			img.dimensions(dimensions);
			dimensions[dimensions.length - 1] = spimData.getSequenceDescription()
				.getTimePoints().size();

			sourceDimensions.computeIfAbsent(meta.getUID(), k -> new HashMap<>())
				.put(source.getName(), dimensions);

			return spimSource;
		}
		catch (SpimDataException e) {
			throw new IOException(e.getMessage(), e);
		}
	}
}
