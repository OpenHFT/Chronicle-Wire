/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire.metrics;

/**
 * A gauge instrument: {@link #set(double)} publishes the latest reading with a volatile
 * last-value store; the flush emits that latest value through the instrument's reused
 * {@link GaugeMetric}.
 */
public class GaugeInstrument extends Instrument {

    private final GaugeMetric metric;

    // Last-writer-wins publication for concurrent record/flush paths.
    // NaN marks an unset/cleared gauge so no fake zero is emitted before observation.
    private volatile double value = Double.NaN;

    GaugeInstrument(String source, String name) {
        metric = new GaugeMetric().source(source).name(name);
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
    public GaugeInstrument label(String key, String value) {
        addLabel(metric, key, value);
        return this;
    }

    /**
     * Sets the registration-time unit of this instrument's metric.
     *
     * @param unit the unit
     * @return this instance for chaining
     */
    public GaugeInstrument unit(String unit) {
        metric.unit(unit);
        return this;
    }

    /**
     * Records the current reading. Hot path: no allocation; one volatile store.
     *
     * @param value the reading
     */
    public void set(double value) {
        this.value = value;
    }

    /**
     * Returns whether this gauge currently holds an observed value.
     *
     * @return {@code true} if {@link #set(double)} has been called with a non-{@code NaN}
     *         value since creation or the last {@link #clear()}
     */
    public boolean isSet() {
        return !Double.isNaN(value);
    }

    /**
     * Clears this gauge back to its unset state so subsequent flushes omit it rather than
     * emitting a stale reading or a fake zero.
     */
    public void clear() {
        this.value = Double.NaN;
    }

    /**
     * Returns the latest reading, or {@link Double#NaN} if unset.
     *
     * @return the value
     */
    public double value() {
        return value;
    }

    @Override
    void flushTo(MetricsOut out, long eventTime, long intervalNs) {
        double v = value;
        if (!Double.isNaN(v))
            out.gaugeMetric(metric.value(v).eventTime(eventTime).intervalNs(intervalNs));
    }

    @Override
    void rollWindow() {
        // last-value gauge: no window state to advance
    }
}
