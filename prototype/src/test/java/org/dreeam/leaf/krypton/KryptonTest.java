package org.dreeam.leaf.krypton;
public final class KryptonTest {
    public static void main(String[] a) {
        // Disabled = stock: always flush, never compress.
        if (!KryptonConfig.shouldFlush(false, 0, 10, 0)) throw new AssertionError("off flush");
        if (KryptonConfig.shouldCompress(false, 100000)) throw new AssertionError("off compress");
        // On: hold small packet, flush on size / queue / latency cap.
        if (KryptonConfig.shouldFlush(true, 0, 100, 0)) throw new AssertionError("hold small");
        if (!KryptonConfig.shouldFlush(true, 0, 8192, 0)) throw new AssertionError("large flush");
        if (!KryptonConfig.shouldFlush(true, 8100, 100, 0)) throw new AssertionError("queue flush");
        if (!KryptonConfig.shouldFlush(true, 0, 100, 2)) throw new AssertionError("latency flush");
        if (KryptonConfig.shouldCompress(true, 255)) throw new AssertionError("small no compress");
        if (!KryptonConfig.shouldCompress(true, 256)) throw new AssertionError("compress");
        assertEq(1, KryptonConfig.varIntSize(0));
        assertEq(1, KryptonConfig.varIntSize(127));
        assertEq(2, KryptonConfig.varIntSize(128));
        // Zero-byte/negative never held; huge packet flushes
        // (subtraction form, no int overflow); negative never
        // compresses.
        if (!KryptonConfig.shouldFlush(true, 0, 0, 0)) throw new AssertionError("zero flush");
        if (!KryptonConfig.shouldFlush(true, 8000, Integer.MAX_VALUE, 0)) throw new AssertionError("huge flush");
        if (KryptonConfig.shouldCompress(true, -1)) throw new AssertionError("neg compress");
        assertEq(5, KryptonConfig.varIntSize(-1));
        assertEq(2, KryptonConfig.varIntSize(16383));
        assertEq(3, KryptonConfig.varIntSize(16384));
        assertEq(3, KryptonConfig.varIntSize(2097151));
        assertEq(4, KryptonConfig.varIntSize(2097152));
        assertEq(4, KryptonConfig.varIntSize(268435455));
        assertEq(5, KryptonConfig.varIntSize(268435456));
        assertEq(5, KryptonConfig.varIntSize(Integer.MAX_VALUE));
        assertEq(5, KryptonConfig.varIntSize(Integer.MIN_VALUE));
        System.out.println("KryptonTest OK");
    }
    static void assertEq(int e, int g) { if (e != g) throw new AssertionError(e + " != " + g); }
}
