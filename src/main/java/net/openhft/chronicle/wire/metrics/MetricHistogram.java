/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire.metrics;

import net.openhft.chronicle.core.util.Histogram;
import net.openhft.chronicle.wire.SelfDescribingMarshallable;
import net.openhft.chronicle.wire.ValueIn;
import net.openhft.chronicle.wire.WireIn;
import net.openhft.chronicle.wire.WireOut;

import java.util.Arrays;

/**
 * A marshallable snapshot of a {@link Histogram}: the sample {@code count}, {@code min},
 * {@code max} and {@code sum} of the window and the values at a fixed set of
 * {@linkplain #percentileFractions() percentile fractions}, plus the window's non-empty
 * buckets. The fractions run up to and include {@code 1.0}, the worst observation
 * ({@link #worst()}).
 * <p>
 * <b>Wire form.</b> Each percentile is a named field ({@code p50}, {@code p90}, {@code p99},
 * {@code p99_9}, {@code p99_99}, {@code worst}), so a reader does not need this class's
 * fraction list. Percentiles describe one window of one producer and must not be averaged.
 * To combine windows, processes or hosts, add the bucket counts instead: {@code bucketKeys}
 * and {@code bucketSamples} are parallel sequences holding the non-empty buckets in
 * ascending key order, at the precision given by {@code bucketFractionBits}; see
 * {@link #bucketKey(int)} and {@link #bucketLowerBound(long, int)}. {@code overRange}
 * counts observations above the source histogram's range.
 * <p>
 * One instance is embedded in each {@link HistogramMetric} at registration; per flush,
 * {@link #sampleFrom(Histogram)} overwrites this instance in place - the percentile array is
 * sized once at construction, so sampling never allocates.
 * <p>
 * {@code min} and {@code max} come from the histogram ({@link Histogram#min()} /
 * {@link Histogram#max()}); {@code sum} does <b>not</b> - core's {@code Histogram} tracks
 * neither a sum nor an exposed mean, so the producing instrument maintains it (one long add
 * per sample in {@link LatencyInstrument#record(long)}, still allocation-free) and sets it via
 * {@link #sum(long)} at flush.
 */
public class MetricHistogram extends SelfDescribingMarshallable {

    /**
     * The sentinel {@link #sum()} value meaning "the producer did not supply a sum".
     * Producers that only see a pre-built {@link Histogram} (which tracks neither a sum nor
     * a mean) leave the sum unset; consumers/exporters must omit sum-derived output rather
     * than compute averages from a fake zero. Use {@link #hasSum()} to test.
     */
    public static final long SUM_UNSET = -1;

    // The percentile fractions captured by sampleFrom, in ascending order. The terminal
    // 1.0 fraction is the worst observation.
    static final double[] FRACTIONS = {0.5, 0.9, 0.99, 0.999, 0.9999, 1.0};

    // The wire field name of the value at each of FRACTIONS. Named fields, not a positional
    // array, so a reader never has to know this class's fraction list to interpret a value.
    private static final String[] PERCENTILE_NAMES = {"p50", "p90", "p99", "p99_9", "p99_99", "worst"};

    /**
     * The precision of the emitted buckets: each power of two is split into
     * {@code 2^BUCKET_FRACTION_BITS} buckets, so a bucket is at most 9% wide. It is the same
     * for every producer, which is what makes buckets from different windows, processes and
     * hosts mergeable by key. It is also written with every snapshot as
     * {@code bucketFractionBits}, so a later change is visible to readers.
     */
    public static final int BUCKET_FRACTION_BITS = 3;

    private static final long[] NO_BUCKETS = {};

    // Number of observations in the window
    private long count;

    // Smallest observation in the window (Histogram.min(), bucket-quantised)
    private double min;

    // Largest observation in the window (Histogram.max(), bucket-quantised)
    private double max;

    // Sum of the window's observations; maintained by the instrument, not the Histogram.
    // SUM_UNSET when the producer cannot know it (e.g. it only sees a pre-built Histogram).
    private long sum = SUM_UNSET;

    // Values at FRACTIONS, in the unit the samples were recorded in (normally nanoseconds).
    // The terminal element (fraction 1.0) is the worst observation.
    private double[] percentiles = new double[FRACTIONS.length];

    // Precision of the emitted buckets: each power of two is split into 2^bits buckets.
    private int bucketFractionBits = BUCKET_FRACTION_BITS;

    // Observations above the range of the source histogram; they are in count but in no bucket.
    private long overRange;

    // The non-empty buckets of the window, in ascending key order. Only the first bucketCount
    // elements are meaningful; the arrays keep their capacity between flushes.
    private int bucketCount;
    private long[] bucketKeys = NO_BUCKETS;
    private long[] bucketSamples = NO_BUCKETS;

    /**
     * Creates an empty snapshot; the percentile array is allocated here, once.
     */
    public MetricHistogram() {
        // Required for Wire deserialization.
    }

    /**
     * Returns the fixed percentile fractions captured by {@link #sampleFrom(Histogram)}.
     * Allocates a defensive copy - registration/consumer-side use only.
     *
     * @return the fractions, in ascending order
     */
    public static double[] percentileFractions() {
        return FRACTIONS.clone();
    }

    /**
     * Copies the current state of the given histogram into this snapshot: {@code count},
     * {@code min}, {@code max} and the percentiles (whose terminal 1.0 fraction is the
     * {@linkplain #worst() worst} observation). {@code sum} is left untouched - the
     * histogram cannot supply it, see the class javadoc; the producing instrument sets it
     * via {@link #sum(long)}.
     * The window's non-empty buckets are captured too. Does not allocate in the steady
     * state: the bucket arrays grow only when a window has more non-empty buckets than any
     * window before it.
     *
     * @param histogram the histogram to sample
     * @return this instance for chaining
     */
    public MetricHistogram sampleFrom(Histogram histogram) {
        count = histogram.totalCount();
        sampleBuckets(histogram);
        if (count == 0) {
            min = Double.NaN;
            max = Double.NaN;
            Arrays.fill(percentiles, Double.NaN);
            return this;
        }
        min = histogram.min();
        max = histogram.max();
        for (int i = 0; i < FRACTIONS.length; i++)
            percentiles[i] = histogram.percentile(FRACTIONS[i]);
        return this;
    }

    // Folds the histogram's buckets down to bucketFractionBits precision, keeping the non-empty
    // ones. Allocates only when a window has more non-empty buckets than any window before it.
    private void sampleBuckets(Histogram histogram) {
        final int[] samples = histogram.sampleCount();
        final long floor = histogram.floor();
        bucketFractionBits = Math.min(BUCKET_FRACTION_BITS, histogram.fractionBits());
        final int shift = histogram.fractionBits() - bucketFractionBits;
        overRange = histogram.overRange();
        bucketCount = 0;
        long key = Long.MIN_VALUE;
        long n = 0;
        for (int i = 0; i < samples.length; i++) {
            final int c = samples[i];
            if (c == 0)
                continue;
            final long k = (i + floor) >> shift;
            if (k != key) {
                if (n != 0)
                    addBucket(key, n);
                key = k;
                n = 0;
            }
            n += c;
        }
        if (n != 0)
            addBucket(key, n);
    }

    private void addBucket(long key, long samples) {
        if (bucketCount == bucketKeys.length) {
            final int capacity = Math.max(16, bucketCount * 2);
            bucketKeys = Arrays.copyOf(bucketKeys, capacity);
            bucketSamples = Arrays.copyOf(bucketSamples, capacity);
        }
        bucketKeys[bucketCount] = key;
        bucketSamples[bucketCount] = samples;
        bucketCount++;
    }

    /**
     * Returns the number of observations in the window.
     *
     * @return the count
     */
    public long count() {
        return count;
    }

    /**
     * Returns the smallest observation in the window, bucket-quantised like the percentiles.
     *
     * @return the minimum
     */
    public double min() {
        return min;
    }

    /**
     * Returns the largest observation in the window, bucket-quantised like the percentiles.
     *
     * @return the maximum
     */
    public double max() {
        return max;
    }

    /**
     * Returns the sum of the window's observations, as maintained by the producing
     * instrument - see the class javadoc - or {@link #SUM_UNSET} when the producer could
     * not supply one.
     *
     * @return the sum, or {@link #SUM_UNSET}
     */
    public long sum() {
        return sum;
    }

    /**
     * @return {@code true} if the producing instrument supplied a sum for this window;
     * consumers must not treat an unset sum as zero (averages would read as 0)
     */
    public boolean hasSum() {
        return sum >= 0;
    }

    /**
     * Sets the sum of the window's observations; called by the producing instrument at
     * flush, after {@link #sampleFrom(Histogram)}.
     *
     * @param sum the sum to set
     * @return this instance for chaining
     */
    public MetricHistogram sum(long sum) {
        this.sum = sum;
        return this;
    }

    /**
     * Returns the value at the i-th of the {@linkplain #percentileFractions() fixed fractions}.
     *
     * @param index the fraction index
     * @return the percentile value
     */
    public double percentile(int index) {
        return percentiles[index];
    }

    /**
     * Returns the worst (100th percentile) observation - the terminal element of the
     * percentile array, i.e. the value at the {@code 1.0} fraction. No dedicated field
     * backs it; it is derived from the percentiles so it round-trips with them.
     *
     * @return the worst value
     */
    public double worst() {
        return percentiles[percentiles.length - 1];
    }

    /**
     * Returns the precision of this snapshot's buckets: each power of two is split into
     * {@code 2^bucketFractionBits} buckets. Normally {@link #BUCKET_FRACTION_BITS}; lower
     * only when the source histogram was itself coarser. Snapshots merge by key only when
     * this value is equal.
     *
     * @return the number of fraction bits of the bucket keys
     */
    public int bucketFractionBits() {
        return bucketFractionBits;
    }

    /**
     * Returns the number of observations above the range of the source histogram. They are
     * included in {@link #count()} and in no bucket.
     *
     * @return the over-range count
     */
    public long overRange() {
        return overRange;
    }

    /**
     * Returns the number of non-empty buckets in the window.
     *
     * @return the bucket count
     */
    public int bucketCount() {
        return bucketCount;
    }

    /**
     * Returns the key of the i-th non-empty bucket; keys ascend with {@code index}. A key
     * identifies the same value range in every snapshot with the same
     * {@link #bucketFractionBits()}, so counts for equal keys can be added. The range is
     * {@code [bucketLowerBound(key), bucketLowerBound(key + 1))}.
     *
     * @param index the bucket index, from 0 to {@link #bucketCount()} - 1
     * @return the bucket key
     */
    public long bucketKey(int index) {
        checkBucketIndex(index);
        return bucketKeys[index];
    }

    /**
     * Returns the number of observations in the i-th non-empty bucket.
     *
     * @param index the bucket index, from 0 to {@link #bucketCount()} - 1
     * @return the number of observations
     */
    public long bucketSamples(int index) {
        checkBucketIndex(index);
        return bucketSamples[index];
    }

    private void checkBucketIndex(int index) {
        if (index < 0 || index >= bucketCount)
            throw new IndexOutOfBoundsException("bucket " + index + " of " + bucketCount);
    }

    /**
     * Returns the inclusive lower bound of the bucket with the given key, in the unit the
     * samples were recorded in. The exclusive upper bound is the lower bound of
     * {@code key + 1}. A key is the IEEE 754 bit pattern of a value shifted right by
     * {@code 52 - fractionBits}, so this needs no table and is the same in any language.
     *
     * @param key          the bucket key
     * @param fractionBits the snapshot's {@link #bucketFractionBits()}
     * @return the lower bound of the bucket
     */
    public static double bucketLowerBound(long key, int fractionBits) {
        return Double.longBitsToDouble(key << (52 - fractionBits));
    }

    @Override
    public void writeMarshallable(WireOut wire) {
        wire.write("count").int64(count);
        wire.write("sum").int64(sum);
        if (count > 0) {
            wire.write("min").float64(min);
            wire.write("max").float64(max);
            for (int i = 0; i < PERCENTILE_NAMES.length; i++)
                wire.write(PERCENTILE_NAMES[i]).float64(percentiles[i]);
        }
        wire.write("bucketFractionBits").int32(bucketFractionBits);
        wire.write("overRange").int64(overRange);
        wire.write("bucketKeys").array(bucketKeys, bucketCount);
        wire.write("bucketSamples").array(bucketSamples, bucketCount);
    }

    @Override
    public void readMarshallable(WireIn wire) {
        count = wire.read("count").int64();
        sum = wire.read("sum").int64();
        if (count > 0) {
            min = wire.read("min").float64();
            max = wire.read("max").float64();
            for (int i = 0; i < PERCENTILE_NAMES.length; i++)
                percentiles[i] = wire.read(PERCENTILE_NAMES[i]).float64();
        } else {
            min = Double.NaN;
            max = Double.NaN;
            Arrays.fill(percentiles, Double.NaN);
        }
        bucketFractionBits = wire.read("bucketFractionBits").int32();
        overRange = wire.read("overRange").int64();
        bucketCount = 0;
        wire.read("bucketKeys").sequence(this, MetricHistogram::readBucketKeys);
        wire.read("bucketSamples").sequence(this, MetricHistogram::readBucketSamples);
    }

    private static void readBucketKeys(MetricHistogram h, ValueIn in) {
        while (in.hasNextSequenceItem())
            h.addBucket(in.int64(), 0);
    }

    private static void readBucketSamples(MetricHistogram h, ValueIn in) {
        for (int i = 0; in.hasNextSequenceItem(); i++) {
            final long samples = in.int64();
            if (i < h.bucketCount)
                h.bucketSamples[i] = samples;
        }
    }

    @Override
    public boolean equals(Object o) {
        if (this == o)
            return true;
        if (!(o instanceof MetricHistogram))
            return false;
        final MetricHistogram that = (MetricHistogram) o;
        if (count != that.count || sum != that.sum || overRange != that.overRange
                || bucketFractionBits != that.bucketFractionBits || bucketCount != that.bucketCount
                || Double.compare(min, that.min) != 0 || Double.compare(max, that.max) != 0
                || !Arrays.equals(percentiles, that.percentiles))
            return false;
        return sameBuckets(that);
    }

    private boolean sameBuckets(MetricHistogram that) {
        for (int i = 0; i < bucketCount; i++)
            if (bucketKeys[i] != that.bucketKeys[i] || bucketSamples[i] != that.bucketSamples[i])
                return false;
        return true;
    }

    @Override
    public int hashCode() {
        int result = Long.hashCode(count);
        result = 31 * result + Long.hashCode(sum);
        result = 31 * result + Arrays.hashCode(percentiles);
        for (int i = 0; i < bucketCount; i++)
            result = 31 * result + Long.hashCode(bucketKeys[i] * 31 + bucketSamples[i]);
        return result;
    }
}
