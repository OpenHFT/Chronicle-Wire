/*
 * Copyright 2013-2025 chronicle.software; SPDX-License-Identifier: Apache-2.0
 */
package net.openhft.chronicle.wire;

import net.openhft.chronicle.bytes.Bytes;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class WireFieldAccessDenyRegressionTest extends WireTestCommon {

    public static class SampleDto extends SelfDescribingMarshallable {
        public boolean flag;
        public byte b;
        public short s;
        public char c;
        public int i;
        public long l;
        public float f;
        public double d;
        public String text;
    }

    public interface SampleListener {
        void onEvent(SampleDto dto);
    }

    @Test
    public void wireMarshallerAndMethodReaderRoundTripAllFieldTypes() {
        SampleDto in = new SampleDto();
        in.flag = true;
        in.b = 12;
        in.s = -345;
        in.c = 'Z';
        in.i = 0x123456;
        in.l = 0x0102030405060708L;
        in.f = 3.25f;
        in.d = -987.625d;
        in.text = "wire-deny-ok";

        Bytes<?> bytes = Bytes.allocateElasticOnHeap(256);
        try {
            Wire wire = new BinaryWire(bytes);
            wire.write("dto").marshallable(in);

            SampleDto out = new SampleDto();
            wire.read("dto").marshallable(out);
            assertEquals(in.flag, out.flag);
            assertEquals(in.b, out.b);
            assertEquals(in.s, out.s);
            assertEquals(in.c, out.c);
            assertEquals(in.i, out.i);
            assertEquals(in.l, out.l);
            assertEquals(in.f, out.f, 0.0f);
            assertEquals(in.d, out.d, 0.0d);
            assertEquals(in.text, out.text);
        } finally {
            bytes.releaseLast();
        }

        Bytes<?> methodBytes = Bytes.allocateElasticOnHeap(256);
        try {
            Wire wire = new BinaryWire(methodBytes);
            SampleListener writer = wire.methodWriter(SampleListener.class);
            writer.onEvent(in);

            final SampleDto[] received = new SampleDto[1];
            net.openhft.chronicle.bytes.MethodReader reader = wire.methodReader((SampleListener) dto -> received[0] = dto);
            assertTrue(reader.readOne());
            assertEquals(in.i, received[0].i);
            assertEquals(in.l, received[0].l);
            assertEquals(in.text, received[0].text);
        } finally {
            methodBytes.releaseLast();
        }
    }
}
