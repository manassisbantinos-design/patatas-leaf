// Patatas Leaf prototype — Krypton Netty flush-consolidation state
// machine. Pure Java, no Netty dependency: the real handler is a thin
// ChannelOutboundHandlerAdapter delegating here, so this logic is
// unit-testable without a channel. Wired via KryptonFlushHandler +
// scripts/apply-krypton-nms.py (see KRYPTON-NETTY-WIRING.md).
// Default off = handler never installed, stock flush-every-packet.
//
// Threading contract: Netty event-loop confined. All methods must be
// called from the channel's event loop (handler callbacks already
// are); no synchronization by design — same as Netty handlers.
package org.dreeam.leaf.krypton;

/** Decides HOLD vs FLUSH per outbound packet, per connection. */
public final class KryptonFlushConsolidator {

    public enum Decision { HOLD, FLUSH }

    private final boolean enabled;
    private final int flushBytes;
    private final long flushDelayNanos;

    private int queuedBytes;
    private long firstQueuedNanos = -1L;
    private long packetsHeld;
    private long flushes;

    public KryptonFlushConsolidator(boolean enabled) {
        this(enabled, KryptonConfig.DEFAULT_FLUSH_BYTES,
             KryptonConfig.DEFAULT_FLUSH_DELAY_MS * 1_000_000L);
    }

    public KryptonFlushConsolidator(boolean enabled, int flushBytes,
                                    long flushDelayNanos) {
        if (flushBytes <= 0) throw new IllegalArgumentException("flushBytes");
        if (flushDelayNanos < 0) throw new IllegalArgumentException("delay");
        this.enabled = enabled;
        this.flushBytes = flushBytes;
        this.flushDelayNanos = flushDelayNanos;
    }

    /**
     * One outbound packet is about to be written (handler write()).
     * @param packetBytes encoded size estimate (ByteBuf readableBytes)
     * @param urgent      login/disconnect/keepalive-class packet:
     *                    never held, flushes anything queued before it
     * @param nowNanos    System.nanoTime() from the event loop
     * @return FLUSH = write+flush now; HOLD = write only, arm timer
     *         for {@link #nanosUntilFlush(long)}
     */
    public Decision onPacket(int packetBytes, boolean urgent, long nowNanos) {
        if (packetBytes < 0) throw new IllegalArgumentException("bytes");
        // Zero-byte (control/empty) packets are never held: queuedBytes
        // would stay 0, so nanosUntilFlush/onTimer/onChannelInactive
        // could never drain them. Flush drains anything held before it.
        if (!enabled || urgent || packetBytes == 0) return flush();
        boolean go = packetBytes >= flushBytes
            || queuedBytes + packetBytes >= flushBytes
            || (queuedBytes > 0
                && nowNanos - firstQueuedNanos >= flushDelayNanos);
        if (go) return flush();
        if (queuedBytes == 0) firstQueuedNanos = nowNanos;
        queuedBytes += packetBytes;
        packetsHeld++;
        return Decision.HOLD;
    }

    /** Timer fired (scheduled flush): flush iff anything is held. */
    public Decision onTimer() {
        return queuedBytes > 0 ? flush() : Decision.HOLD;
    }

    /** Channel closing / exception: never lose held bytes silently. */
    public Decision onChannelInactive() {
        return queuedBytes > 0 ? flush() : Decision.HOLD;
    }

    /** Delay to arm the flush timer with, or -1 if nothing held. */
    public long nanosUntilFlush(long nowNanos) {
        if (queuedBytes == 0 || firstQueuedNanos < 0) return -1L;
        return Math.max(0L, firstQueuedNanos + flushDelayNanos - nowNanos);
    }

    private Decision flush() {
        queuedBytes = 0;
        firstQueuedNanos = -1L;
        flushes++;
        return Decision.FLUSH;
    }

    public int queuedBytes() { return queuedBytes; }
    public long packetsHeld() { return packetsHeld; }
    public long flushes() { return flushes; }
}
