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

    // Volatile + settable: a Leaf config reload toggles
    // KryptonConfig at runtime, and an already-installed handler
    // syncs this from the live config (see KryptonFlushHandler),
    // so rollback takes effect on live PLAY connections instead
    // of only at the next protocol setup.
    private volatile boolean enabled;
    private final int flushBytes;
    private final long flushDelayNanos;

    private int queuedBytes;
    private long firstQueuedNanos = -1L;
    private long packetsHeld;
    private long flushes;
    // Bytes written through unflushed outside PLAY (login/config
    // passthrough): a later vanilla flush drains them for real, so
    // it must count in flushes() — otherwise the A/B flushes/sec
    // undercounts every passthrough flush and overstates the
    // consolidation win. Cleared by any flush() (one ctx.flush()
    // drains held + passthrough bytes together, counted once).
    private boolean passthroughPending;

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
        // Subtraction form: queuedBytes < flushBytes invariantly, and
        // queuedBytes + packetBytes would int-overflow (wrap negative,
        // stranding the queue) for a near-2GiB packetBytes estimate.
        boolean go = packetBytes >= flushBytes - queuedBytes
            || (queuedBytes > 0
                && nowNanos - firstQueuedNanos >= flushDelayNanos);
        if (go) return flush();
        if (queuedBytes == 0) firstQueuedNanos = nowNanos;
        queuedBytes += packetBytes;
        packetsHeld++;
        return Decision.HOLD;
    }

    /** Timer fired (scheduled flush): flush iff anything waits. */
    public Decision onTimer() {
        return onChannelInactive();
    }

    /** Non-PLAY write passed through without flushing (handler). */
    public void onPassthroughWrite() {
        passthroughPending = true;
    }

    /**
     * Channel closing / handler removal / vanilla-flush drain:
     * flush iff held or passthrough bytes are waiting. Empty
     * flushes return HOLD and are not counted in flushes().
     */
    public Decision onChannelInactive() {
        return queuedBytes > 0 || passthroughPending
            ? flush() : Decision.HOLD;
    }

    /** Delay to arm the flush timer with, or -1 if nothing held. */
    public long nanosUntilFlush(long nowNanos) {
        // queuedBytes > 0 alone means firstQueuedNanos is set:
        // nanoTime() has an arbitrary origin and may be negative,
        // so its sign must not double as the "nothing held" sentinel
        // (that returned -1 = no timer, stranding held packets).
        if (queuedBytes == 0) return -1L;
        long elapsed = nowNanos - firstQueuedNanos;
        // elapsed < 0 (now before first queued): full delay remains.
        // Subtracting it would overflow to a negative delay for a
        // near-Long.MAX_VALUE cap, and the handler treats delay < 0
        // as "no timer", stranding the held packets.
        if (elapsed < 0) return flushDelayNanos;
        return elapsed >= flushDelayNanos ? 0L : flushDelayNanos - elapsed;
    }

    private Decision flush() {
        queuedBytes = 0;
        firstQueuedNanos = -1L;
        passthroughPending = false;
        flushes++;
        return Decision.FLUSH;
    }

    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }

    public int queuedBytes() { return queuedBytes; }
    public long packetsHeld() { return packetsHeld; }
    public long flushes() { return flushes; }
}
