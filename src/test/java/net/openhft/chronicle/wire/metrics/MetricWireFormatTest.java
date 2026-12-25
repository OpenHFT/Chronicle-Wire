/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire.metrics;

import net.openhft.chronicle.bytes.Bytes;
import net.openhft.chronicle.core.util.Histogram;
import net.openhft.chronicle.wire.LongConversion;
import net.openhft.chronicle.wire.NanoTimestampLongConverter;
import net.openhft.chronicle.wire.Wire;
import net.openhft.chronicle.wire.WireTestCommon;
import net.openhft.chronicle.wire.WireType;
import org.junit.Test;

import java.util.Map;
import java.util.TreeMap;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/**
 * Pins the parts of the metric wire format that readers in other processes and other
 * languages depend on: the event time unit, the names of the percentile fields and the
 * mergeable bucket counts of a histogram.
 */
public class MetricWireFormatTest extends WireTestCommon {

    private static final long EVENT_TIME_NS = 1_700_000_000_123_456_789L;

    private static Map<Long, Long> buckets(MetricHistogram mh) {
        Map<Long, Long> map = new TreeMap<>();
        for (int i = 0; i < mh.bucketCount(); i++)
            map.put(mh.bucketKey(i), mh.bucketSamples(i));
        return map;
    }

    @Test
    public void eventTimeIsEpochNanosNotTheServiceTimeUnit() throws NoSuchFieldException {
        LongConversion conversion = Metric.class.getDeclaredField("eventTime").getAnnotation(LongConversion.class);
        assertEquals(NanoTimestampLongConverter.class, conversion.value());

        String text = new GaugeMetric().source("chronicle.test").name("g").eventTime(EVENT_TIME_NS).toString();
        assertTrue(text, text.contains("eventTime: 2023-11-14T22:13:20.123456789"));
    }

    @Test
    public void percentilesAreNamedFields() {
        Histogram histogram = new Histogram();
        for (int i = 1; i <= 1000; i++)
            histogram.sampleNanos(i * 1000L);
        String text = new HistogramMetric().source("chronicle.test").name("h_ns")
                .histogram(new MetricHistogram().sampleFrom(histogram).sum(1)).toString();
        for (String name : new String[]{"p50:", "p90:", "p99:", "p99_9:", "p99_99:", "worst:"})
            assertTrue(name + " missing in " + text, text.contains(name));
        assertFalse(text, text.contains("percentiles:"));
    }

    @Test
    public void bucketsCoverEverySampleWithinTheirBounds() {
        Histogram histogram = new Histogram();
        long[] samples = {1, 2, 3, 999, 1_000, 1_001, 64_000, 1_000_000, 123_456_789L, 40_000_000_000L};
        for (long sample : samples)
            histogram.sampleNanos(sample);
        MetricHistogram mh = new MetricHistogram().sampleFrom(histogram);

        assertEquals(MetricHistogram.BUCKET_FRACTION_BITS, mh.bucketFractionBits());
        long total = 0;
        for (int i = 0; i < mh.bucketCount(); i++) {
            assertTrue(mh.bucketSamples(i) > 0);
            if (i > 0)
                assertTrue(mh.bucketKey(i) > mh.bucketKey(i - 1));
            total += mh.bucketSamples(i);
        }
        assertEquals(samples.length, total + mh.overRange());
        for (long sample : samples) {
            boolean found = false;
            for (int i = 0; i < mh.bucketCount(); i++) {
                double lower = MetricHistogram.bucketLowerBound(mh.bucketKey(i), mh.bucketFractionBits());
                double upper = MetricHistogram.bucketLowerBound(mh.bucketKey(i) + 1, mh.bucketFractionBits());
                found |= lower <= sample && sample < upper;
            }
            assertTrue("no bucket for " + sample, found);
        }
    }

    @Test
    public void bucketsFromTwoWindowsMergeToTheCombinedWindow() {
        Histogram first = new Histogram();
        Histogram second = new Histogram();
        Histogram combined = new Histogram();
        for (int i = 1; i <= 5_000; i++) {
            long a = 500 + i * 37L;
            long b = 90_000 + i * 1_001L;
            first.sampleNanos(a);
            combined.sampleNanos(a);
            second.sampleNanos(b);
            combined.sampleNanos(b);
        }
        Map<Long, Long> merged = buckets(new MetricHistogram().sampleFrom(first));
        for (Map.Entry<Long, Long> e : buckets(new MetricHistogram().sampleFrom(second)).entrySet())
            merged.merge(e.getKey(), e.getValue(), Long::sum);

        assertEquals(buckets(new MetricHistogram().sampleFrom(combined)), merged);
    }

    @Test
    public void overRangeSamplesAreCountedNotBucketed() {
        Histogram histogram = new Histogram(10, 4);
        histogram.sampleNanos(100);
        histogram.sampleNanos(1L << 40);
        MetricHistogram mh = new MetricHistogram().sampleFrom(histogram);
        assertEquals(1, mh.overRange());
        assertEquals(1, mh.bucketCount());
        assertEquals(2, mh.count());
    }

    @Test
    public void emptyWindowHasNoBuckets() {
        Histogram histogram = new Histogram();
        histogram.sampleNanos(1000);
        MetricHistogram mh = new MetricHistogram().sampleFrom(histogram);
        assertEquals(1, mh.bucketCount());
        histogram.reset();
        mh.sampleFrom(histogram);
        assertEquals(0, mh.bucketCount());
        assertEquals(0, mh.overRange());
    }

    @Test
    public void histogramRoundTripsInYamlAndBinary() {
        Histogram histogram = new Histogram();
        for (int i = 1; i <= 2_000; i++)
            histogram.sampleNanos(i * 777L);
        HistogramMetric metric = new HistogramMetric().source("chronicle.test").name("h_ns")
                .histogram(new MetricHistogram().sampleFrom(histogram).sum(123))
                .eventTime(EVENT_TIME_NS).intervalNs(1_000_000_000L);
        assertTrue(metric.histogram().bucketCount() > 10);

        for (WireType wireType : new WireType[]{WireType.YAML_ONLY, WireType.BINARY_LIGHT}) {
            Bytes<?> bytes = Bytes.allocateElasticOnHeap();
            Wire wire = wireType.apply(bytes);
            metric.writeMarshallable(wire);
            HistogramMetric copy = new HistogramMetric();
            copy.readMarshallable(wire);

            assertEquals(wireType.toString(), metric, copy);
            assertEquals(EVENT_TIME_NS, copy.eventTime());
            assertEquals(buckets(metric.histogram()), buckets(copy.histogram()));
            assertEquals(metric.histogram().worst(), copy.histogram().worst(), 0.0);
            assertEquals(metric.histogram().percentile(2), copy.histogram().percentile(2), 0.0);
            assertEquals(123, copy.histogram().sum());
        }
        assertEquals(metric, metric.deepCopy());
        assertEquals(metric.hashCode(), metric.deepCopy().hashCode());
    }

    @Test
    public void aReusedSnapshotWithFewerBucketsEqualsAFreshOne() {
        Histogram wide = new Histogram();
        for (int i = 1; i <= 2_000; i++)
            wide.sampleNanos(i * 777L);
        Histogram narrow = new Histogram();
        narrow.sampleNanos(5_000);

        MetricHistogram reused = new MetricHistogram().sampleFrom(wide);
        reused.sampleFrom(narrow);
        assertEquals(new MetricHistogram().sampleFrom(narrow), reused);
    }

    @Test
    public void emptyWindowWritesNoNanToWireAndRoundTrips() {
        HistogramMetric metric = new HistogramMetric().source("chronicle.test").name("h_empty_ns")
                .histogram(new MetricHistogram().sampleFrom(new Histogram()).sum(0))
                .eventTime(EVENT_TIME_NS).intervalNs(1_000_000_000L);

        String yaml = metric.toString();
        assertFalse(yaml, yaml.contains("NaN"));

        for (WireType wireType : new WireType[]{WireType.YAML_ONLY, WireType.BINARY_LIGHT}) {
            Bytes<?> bytes = Bytes.allocateElasticOnHeap();
            Wire wire = wireType.apply(bytes);
            metric.writeMarshallable(wire);
            HistogramMetric copy = new HistogramMetric();
            copy.readMarshallable(wire);

            assertEquals(wireType.toString(), metric, copy);
            assertEquals(0, copy.histogram().count());
            assertTrue(Double.isNaN(copy.histogram().min()));
            assertTrue(Double.isNaN(copy.histogram().max()));
            assertTrue(Double.isNaN(copy.histogram().worst()));
        }
    }

    @Test
    public void unsetGaugeEmitsNoFakeZeroWhileObservedZeroEmits() {
        MetricsRegistry registry = Metrics.newRegistry("chronicle.test.gauge.state");
        GaugeInstrument gauge = registry.gauge("chronicle_test_backlog");
        CapturingMetricsOut capture = new CapturingMetricsOut();

        assertFalse(gauge.isSet());
        registry.flush(capture, EVENT_TIME_NS, 1_000_000_000L);
        assertEquals(0, capture.size());

        gauge.set(0.0);
        assertTrue(gauge.isSet());
        registry.flush(capture, EVENT_TIME_NS + 1, 1_000_000_000L);
        assertEquals(1, capture.size());
        assertEquals(0.0, capture.<GaugeMetric>metric(0).value(), 0.0);

        gauge.clear();
        assertFalse(gauge.isSet());
        registry.flush(capture, EVENT_TIME_NS + 2, 1_000_000_000L);
        assertEquals(1, capture.size());
    }
}
