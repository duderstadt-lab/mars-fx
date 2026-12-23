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

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Supplier;

import mpicbg.spim.data.sequence.VoxelDimensions;
import net.imglib2.FinalInterval;
import net.imglib2.RandomAccessibleInterval;
import net.imglib2.RealRandomAccessible;
import net.imglib2.Volatile;
import net.imglib2.cache.img.CachedCellImg;
import net.imglib2.cache.img.CellLoader;
import net.imglib2.cache.img.ReadOnlyCachedCellImgFactory;
import net.imglib2.cache.img.ReadOnlyCachedCellImgOptions;
import net.imglib2.cache.volatiles.CacheHints;
import net.imglib2.cache.volatiles.LoadingStrategy;
import net.imglib2.realtransform.AffineTransform3D;
import net.imglib2.type.NativeType;
import net.imglib2.type.mask.Masked;
import net.imglib2.type.numeric.NumericType;
import net.imglib2.type.numeric.RealType;
import net.imglib2.util.Intervals;
import net.imglib2.util.Util;
import net.imglib2.view.Views;

import bdv.util.DefaultInterpolators;
import bdv.util.volatiles.SharedQueue;
import bdv.util.volatiles.VolatileViews;
import bdv.viewer.Interpolation;
import bdv.viewer.Source;
import de.mpg.biochem.mars.fx.bdv.ImageFilter;
import de.mpg.biochem.mars.n5.BlockSource;
import de.mpg.biochem.mars.n5.MarsSingleTimePointN5Source;

/**
 * Shows a source through an {@link ImageFilter}. Only the tiles in view are
 * filtered, on the threads of a queue, and appear as they are finished, just
 * like tiles that are loaded. They are kept in memory while there is room.
 * Without a filter this is the same as the wrapped source.
 *
 * @param <V> pixel type shown.
 */
class FilteredSource<V> implements Source<V>, BlockSource {

	private static final int TILE = 128;
	private static final int LARGE_TILE = 256;
	private static final int MAX_CACHED_PLANES = 100;

	private final Source<V> source;
	private final Source<?> loaded;
	private final Supplier<SharedQueue> queue;

	private ImageFilter filter = ImageFilter.NONE;
	// Filtered images by timepoint and level, the least recently used first.
	private final Map<Long, CachedCellImg<?, ?>> filtered = new LinkedHashMap<>(
		16, 0.75f, true)
	{

		private static final long serialVersionUID = 1L;

		@Override
		protected boolean removeEldestEntry(
			final Map.Entry<Long, CachedCellImg<?, ?>> eldest)
		{
			return size() > MAX_CACHED_PLANES;
		}
	};

	/**
	 * @param source the source to show.
	 * @param loaded the same source, but with every pixel present when it is
	 *          read. Null if there is none, then it can't be filtered.
	 * @param queue gives the queue for filtering, when it is needed.
	 */
	FilteredSource(final Source<V> source, final Source<?> loaded,
		final Supplier<SharedQueue> queue)
	{
		this.source = source;
		this.loaded = loaded;
		this.queue = queue;
	}

	/**
	 * The source without processing, with every pixel present when it is read,
	 * or else as shown without processing.
	 */
	Source<?> getRaw() {
		return loaded != null ? loaded : source;
	}

	boolean supportsFilter() {
		return loaded != null && loaded.getType() instanceof RealType && loaded
			.getType() instanceof NativeType;
	}

	synchronized ImageFilter getFilter() {
		return filter;
	}

	synchronized void setFilter(final ImageFilter filter) {
		if (this.filter.equals(filter)) return;
		this.filter = filter;
		filtered.clear();
	}

	private boolean isFiltered() {
		return supportsFilter() && getFilter().isActive();
	}

	/** The tiles that are filtered at once, or else the blocks that are loaded. */
	@Override
	public int[] getBlockSize() {
		if (isFiltered()) {
			final int tile = getTile(getFilter());
			return new int[] { tile, tile };
		}
		return source instanceof BlockSource ? ((BlockSource) source)
			.getBlockSize() : null;
	}

	private static int getTile(final ImageFilter filter) {
		return filter.size > 16 ? LARGE_TILE : TILE;
	}

	/** The source as shown, but with every pixel present when it is read. */
	Source<?> getLoadedSource() {
		if (loaded == null) return source;
		return isFiltered() ? new Loaded<>(loaded) : loaded;
	}

	/**
	 * A source that stays as it is now and has every pixel present when it is
	 * read.
	 *
	 * @param withFilter false for the source without its filter.
	 */
	Source<?> createLoadedSource(final boolean withFilter) {
		if (loaded == null) return source;
		if (!withFilter || !isFiltered()) return loaded;
		final FilteredSource<?> copy = new FilteredSource<>(loaded, loaded, queue);
		copy.setFilter(getFilter());
		return copy;
	}

	@SuppressWarnings({ "unchecked", "rawtypes" })
	private synchronized CachedCellImg<?, ?> getFiltered(final int t,
		final int level)
	{
		// The same plane is shown at all timepoints.
		final int plane = loaded instanceof MarsSingleTimePointN5Source ? 0 : t;
		return filtered.computeIfAbsent(((long) plane << 32) | level,
			k -> filter((RandomAccessibleInterval) loaded.getSource(plane, level),
				filter.scaled(scale(plane, level))));
	}

	/** How much smaller the image is at a level than at full resolution. */
	private double scale(final int t, final int level) {
		return level == 0 ? 1 : (double) loaded.getSource(t, 0).dimension(0) /
			loaded.getSource(t, level).dimension(0);
	}

	private static <T extends RealType<T> & NativeType<T>> CachedCellImg<T, ?>
		filter(final RandomAccessibleInterval<T> input, final ImageFilter filter)
	{
		final RandomAccessibleInterval<T> image = Views.zeroMin(input);
		final int[] tile = new int[image.numDimensions()];
		Arrays.fill(tile, 1);
		tile[0] = tile[1] = getTile(filter);
		final CellLoader<T> loader = cell -> {
			final long[] min = Intervals.minAsLongArray(cell);
			final long[] max = Intervals.maxAsLongArray(cell);
			// A tile has one plane.
			RandomAccessibleInterval<T> plane = image;
			RandomAccessibleInterval<T> output = cell;
			for (int d = min.length - 1; d > 1; d--) {
				plane = Views.hyperSlice(plane, d, min[d]);
				output = Views.hyperSlice(output, d, min[d]);
			}
			filter.apply(plane, Views.interval(output, new FinalInterval(new long[] {
				min[0], min[1] }, new long[] { max[0], max[1] })));
		};
		return new ReadOnlyCachedCellImgFactory().create(image
			.dimensionsAsLongArray(), Util.getTypeFromInterval(input)
				.createVariable(), loader, ReadOnlyCachedCellImgOptions.options()
					.cellDimensions(tile).volatileAccesses(true));
	}

	@SuppressWarnings({ "unchecked", "rawtypes" })
	@Override
	public RandomAccessibleInterval<V> getSource(final int t, final int level) {
		if (!isFiltered()) return source.getSource(t, level);
		final CachedCellImg img = getFiltered(t, level);
		final RandomAccessibleInterval result = source.getType() instanceof Volatile
			? VolatileViews.wrapAsVolatile(img, queue.get(), new CacheHints(
				LoadingStrategy.BUDGETED, 0, false)) : img;
		return Views.translate(result, Intervals.minAsLongArray(loaded.getSource(t,
			level)));
	}

	@SuppressWarnings({ "unchecked", "rawtypes" })
	@Override
	public RealRandomAccessible<V> getInterpolatedSource(final int t,
		final int level, final Interpolation method)
	{
		if (!isFiltered()) return source.getInterpolatedSource(t, level, method);
		return interpolate((RandomAccessibleInterval) getSource(t, level), method);
	}

	private static <T extends NumericType<T>> RealRandomAccessible<T>
		interpolate(final RandomAccessibleInterval<T> image,
			final Interpolation method)
	{
		return Views.interpolate(Views.extendZero(image),
			new DefaultInterpolators<T>().get(method));
	}

	@Override
	public RandomAccessibleInterval<? extends Masked<V>> getMaskedSource(
		final int t, final int level)
	{
		return isFiltered() ? Source.super.getMaskedSource(t, level) : source
			.getMaskedSource(t, level);
	}

	@Override
	public RealRandomAccessible<? extends Masked<V>> getInterpolatedMaskedSource(
		final int t, final int level, final Interpolation method)
	{
		return isFiltered() ? Source.super.getInterpolatedMaskedSource(t, level,
			method) : source.getInterpolatedMaskedSource(t, level, method);
	}

	@Override
	public boolean isPresent(final int t) {
		return source.isPresent(t);
	}

	@Override
	public boolean doBoundingBoxCulling() {
		return source.doBoundingBoxCulling();
	}

	@Override
	public void getSourceTransform(final int t, final int level,
		final AffineTransform3D transform)
	{
		source.getSourceTransform(t, level, transform);
	}

	@Override
	public V getType() {
		return source.getType();
	}

	@Override
	public String getName() {
		return source.getName();
	}

	@Override
	public VoxelDimensions getVoxelDimensions() {
		return source.getVoxelDimensions();
	}

	@Override
	public int getNumMipmapLevels() {
		return source.getNumMipmapLevels();
	}

	/** The filtered image with every pixel present when it is read. */
	private final class Loaded<T> implements Source<T> {

		private final Source<T> unfiltered;

		Loaded(final Source<T> unfiltered) {
			this.unfiltered = unfiltered;
		}

		@SuppressWarnings("unchecked")
		@Override
		public RandomAccessibleInterval<T> getSource(final int t,
			final int level)
		{
			return (RandomAccessibleInterval<T>) getFiltered(t, level);
		}

		@SuppressWarnings({ "unchecked", "rawtypes" })
		@Override
		public RealRandomAccessible<T> getInterpolatedSource(final int t,
			final int level, final Interpolation method)
		{
			return interpolate((RandomAccessibleInterval) getSource(t, level), method);
		}

		@Override
		public boolean isPresent(final int t) {
			return unfiltered.isPresent(t);
		}

		@Override
		public void getSourceTransform(final int t, final int level,
			final AffineTransform3D transform)
		{
			unfiltered.getSourceTransform(t, level, transform);
		}

		@Override
		public T getType() {
			return unfiltered.getType();
		}

		@Override
		public String getName() {
			return unfiltered.getName();
		}

		@Override
		public VoxelDimensions getVoxelDimensions() {
			return unfiltered.getVoxelDimensions();
		}

		@Override
		public int getNumMipmapLevels() {
			return unfiltered.getNumMipmapLevels();
		}
	}
}
