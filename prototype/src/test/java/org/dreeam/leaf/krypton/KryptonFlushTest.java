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

        // Negative nanoTime origin (legal): timer delay must still
        // arm, not report -1 and strand the held packet.
        var n = new KryptonFlushConsolidator(true);
        eq(Decision.HOLD, n.onPacket(50, false, -5 * MS));
        eq(MS, n.nanosUntilFlush(-4 * MS));
        eq(0L, n.nanosUntilFlush(-2 * MS));
        eq(Decision.FLUSH, n.onPacket(50, false, -2 * MS));

        // Huge packetBytes must flush, not int-overflow the queue
        // sum negative and strand it.
        var h = new KryptonFlushConsolidator(true);
        eq(Decision.HOLD, h.onPacket(8000, false, 0));
        eq(Decision.FLUSH, h.onPacket(Integer.MAX_VALUE, false, 0));
        eq(0, h.queuedBytes());

        // Zero latency cap: held packet is due immediately.
        var d0 = new KryptonFlushConsolidator(true, 8192, 0L);
        eq(Decision.HOLD, d0.onPacket(50, false, 0));
        eq(0L, d0.nanosUntilFlush(0));

        // Huge latency cap + now before first queued: delay must
        // stay the full cap, not overflow negative (= no timer).
        var big = new KryptonFlushConsolidator(true, 8192, Long.MAX_VALUE);
        eq(Decision.HOLD, big.onPacket(50, false, 1_000L));
        eq(Long.MAX_VALUE, big.nanosUntilFlush(999L));

        // Disable mid-queue (config reload): held bytes still
        // drain via timer and via next packet, never stranded.
        var dis = new KryptonFlushConsolidator(true);
        eq(Decision.HOLD, dis.onPacket(50, false, 0));
        dis.setEnabled(false);
        eq(Decision.FLUSH, dis.onTimer());
        eq(0, dis.queuedBytes());
        var dis2 = new KryptonFlushConsolidator(true);
        eq(Decision.HOLD, dis2.onPacket(50, false, 0));
        dis2.setEnabled(false);
        eq(Decision.FLUSH, dis2.onPacket(50, false, 0));
        eq(0, dis2.queuedBytes());
        // Passthrough + held together: one flush, counted once.
        var pt = new KryptonFlushConsolidator(true);
        pt.onPassthroughWrite();
        eq(Decision.HOLD, pt.onPacket(50, false, 0));
        long before = pt.flushes();
        eq(Decision.FLUSH, pt.onChannelInactive());
        eq(before + 1, pt.flushes());
        eq(Decision.HOLD, pt.onChannelInactive());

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
