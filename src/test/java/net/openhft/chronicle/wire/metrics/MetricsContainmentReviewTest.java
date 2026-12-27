/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire.metrics;

import org.junit.After;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.fail;

public class MetricsContainmentReviewTest {
    @After
    public void reset() {
        Metrics.resetForTesting();
    }

    @Test
    public void bindingFailureMustNotBreakRegistration() {
        Metrics.install(source -> {
            throw new NoClassDefFoundError("optional adapter");
        });
        assertNotNull(Metrics.forSource("review.binding"));
    }

    @Test
    public void firstSinkFailureMustLeaveCallerAndLaterSamplesRunning() {
        CapturingMetricsOut sink = new CapturingMetricsOut() {
            private boolean first = true;

            @Override
            public void counterMetric(CounterMetric metric) {
                if (first) {
                    first = false;
                    throw new AssertionError("sample rejected");
                }
                super.counterMetric(metric);
            }
        };
        Metrics.install(source -> sink);
        MetricsOut out = Metrics.forSource("review.sink");
        out.counterMetric(new CounterMetric().name("x").count(1).delta(1));
        out.counterMetric(new CounterMetric().name("x").count(2).delta(1));
        assertEquals(1, sink.methods.size());
    }

    @Test
    public void fatalVirtualMachineErrorsStillPropagate() {
        VirtualMachineError fatalBinding = new OutOfMemoryError("simulated binding oom");
        try {
            Metrics.install(source -> {
                throw fatalBinding;
            });
            Metrics.forSource("review.fatal.binding");
            fail("Expected VirtualMachineError to propagate from binding");
        } catch (VirtualMachineError actual) {
            assertSame(fatalBinding, actual);
        }

        Metrics.resetForTesting();
        VirtualMachineError fatalSink = new OutOfMemoryError("simulated sink oom");
        Metrics.install(source -> new CapturingMetricsOut() {
            @Override
            public void counterMetric(CounterMetric metric) {
                throw fatalSink;
            }
        });
        MetricsOut out = Metrics.forSource("review.fatal.sink");
        try {
            out.counterMetric(new CounterMetric().name("x").count(1).delta(1));
            fail("Expected VirtualMachineError to propagate from sink");
        } catch (VirtualMachineError actual) {
            assertSame(fatalSink, actual);
        }
    }
}
