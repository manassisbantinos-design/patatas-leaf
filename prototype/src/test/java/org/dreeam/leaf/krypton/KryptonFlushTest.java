package org.dreeam.leaf.krypton;
import org.dreeam.leaf.krypton.KryptonFlushConsolidator.Decision;
public final class KryptonFlushTest {
    static final long MS = 1_000_000L;
    public static void main(String[] a) {
        // Off = stock: every packet flushes, nothing held.
        var off = new KryptonFlushConsolidator(false);
        eq(Decision.FLUSH, off.onPacket(10, false, 0));
        eq(0, off.queuedBytes());

        // On: small packets held, timer flush at latency cap (2ms).
        var c = new KryptonFlushConsolidator(true);
        eq(Decision.HOLD, c.onPacket(100, false, 0));
        eq(Decision.HOLD, c.onPacket(100, false, MS));
        eq(200, c.queuedBytes());
        eq(MS, c.nanosUntilFlush(MS));            // 1ms left of 2ms cap
        eq(Decision.FLUSH, c.onTimer());
        eq(0, c.queuedBytes());
        eq(Decision.HOLD, c.onTimer());           // empty timer = no-op
        eq(-1L, c.nanosUntilFlush(0));

        // Queue reaching flushBytes flushes immediately.
        var q = new KryptonFlushConsolidator(true);
        eq(Decision.HOLD, q.onPacket(8000, false, 0));
        eq(Decision.FLUSH, q.onPacket(192, false, 0)); // 8000+192=8192

        // Single large packet never held.
        eq(Decision.FLUSH, new KryptonFlushConsolidator(true)
            .onPacket(8192, false, 0));

        // Urgent packet flushes held queue ahead of it (ordering).
        var u = new KryptonFlushConsolidator(true);
        eq(Decision.HOLD, u.onPacket(50, false, 0));
        eq(Decision.FLUSH, u.onPacket(20, true, 0));
        eq(0, u.queuedBytes());

        // Latency cap already exceeded on next packet -> flush.
        var l = new KryptonFlushConsolidator(true);
        eq(Decision.HOLD, l.onPacket(50, false, 0));
        eq(Decision.FLUSH, l.onPacket(50, false, 3 * MS));

        // Channel close flushes held bytes; empty close is no-op.
        var x = new KryptonFlushConsolidator(true);
        eq(Decision.HOLD, x.onChannelInactive());
        eq(Decision.HOLD, x.onPacket(50, false, 0));
        eq(Decision.FLUSH, x.onChannelInactive());

        // Zero-byte packet never held (no timer could drain it);
        // it flushes anything held before it.
        var z = new KryptonFlushConsolidator(true);
        eq(Decision.FLUSH, z.onPacket(0, false, 0));
        eq(Decision.HOLD, z.onPacket(50, false, 0));
        eq(Decision.FLUSH, z.onPacket(0, false, 0));
        eq(0, z.queuedBytes());
        eq(-1L, z.nanosUntilFlush(0));

        // Latency cap honoured at nanos precision, not whole ms:
        // fractional-ms and sub-ms caps flush on the next packet.
        var f = new KryptonFlushConsolidator(true, 8192, 2_500_000L);
        eq(Decision.HOLD, f.onPacket(50, false, 0));
        eq(Decision.FLUSH, f.onPacket(50, false, 2_900_000L));
        var s = new KryptonFlushConsolidator(true, 8192, 500_000L);
        eq(Decision.HOLD, s.onPacket(50, false, 0));
        eq(Decision.FLUSH, s.onPacket(50, false, 600_000L));

        // Counters for A/B metrics.
        eq(2L, c.packetsHeld());
        if (c.flushes() < 1) throw new AssertionError("flushes");

        System.out.println("KryptonFlushTest OK");
    }
    static void eq(Object e, Object g) {
        if (!e.equals(g)) throw new AssertionError(e + " != " + g);
    }
    static void eq(long e, long g) {
        if (e != g) throw new AssertionError(e + " != " + g);
    }
}
