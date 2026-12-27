/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire.metrics;

import java.util.concurrent.atomic.AtomicLong;

/**
 * A monotonic counter instrument: {@link #inc()} / {@link #inc(long)} are thread-safe
 * atomic updates; the flush emits the running total and the window's delta through the
 * instrument's reused {@link CounterMetric}.
 */
public class CounterInstrument extends Instrument {

    private final CounterMetric metric;

    // Atomic so shared owners can record while a monitor thread flushes the window.
    private final AtomicLong count = new AtomicLong();
    private final AtomicLong lastFlushedCount = new AtomicLong();

    CounterInstrument(String source, String name) {
        metric = new CounterMetric().source(source).name(name);
    }

    @Override
    Metric<?> metric() {
        return metric;
    }

    /**
     * Adds a registration-time label to this instrument's metric.
     *
     * @param key   the label key
     * @param value the label value
     * @return this instance for chaining
     * @throws IllegalArgumentException if {@code key} is invalid or duplicate, or {@code value} is {@code null}
     */
    public CounterInstrument label(String key, String value) {
        addLabel(metric, key, value);
        return this;
    }

    /**
     * Sets the registration-time unit of this instrument's metric.
     *
     * @param unit the unit
     * @return this instance for chaining
     */
    public CounterInstrument unit(String unit) {
        metric.unit(unit);
        return this;
    }

    /**
     * Increments the counter by one. Hot path: no allocation; one atomic add.
     */
    public void inc() {
        inc(1);
    }

    /**
     * Increments the counter by {@code n}. Hot path: no allocation; one atomic add.
     * Negative {@code n} throws: counters are exported with the Prometheus monotonic
     * contract, where a decrease reads as a process restart.
     *
     * @param n the amount to add
     * @throws IllegalArgumentException if {@code n} is negative
     */
    public void inc(long n) {
        if (n < 0)
            throw new IllegalArgumentException(
                    "negative delta " + n + " on monotonic counter '" + metric.name() + "'");
        count.addAndGet(n);
    }

    /**
     * Returns the running total.
     *
     * @return the count
     */
    public long count() {
        return count.get();
    }

    @Override
    void flushTo(MetricsOut out, long eventTime, long intervalNs) {
        long c = count.get();
        long previous = lastFlushedCount.getAndSet(c);
        out.counterMetric(metric.count(c).delta(c - previous)
                .eventTime(eventTime).intervalNs(intervalNs));
    }

    @Override
    void rollWindow() {
        lastFlushedCount.set(count.get());
    }
}
