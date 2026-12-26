// Patatas Leaf — Krypton (LGPL-3.0-only upstream) flush-consolidation
// Netty handler. Thin ChannelDuplexHandler delegating all
// HOLD/FLUSH decisions to KryptonFlushConsolidator (pure Java,
// unit-tested). Installed disabled; enabled only in PLAY state by
// the Connection hook in patches/0002-krypton-flush.patch, so
// handshake/status/login/configuration traffic is never held.
// Default config off = handler not installed at all (stock Leaf).
//
// Insertion point: last outbound handler before the socket, after
// encoder/compression/cipher, so ByteBuf.readableBytes() is the true
// wire size and HOLD only delays flush(), never encoding. Ordering
// is preserved by Netty: HOLD is write-without-flush only.
package org.dreeam.leaf.krypton;

import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelDuplexHandler;
import io.netty.channel.ChannelPromise;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

public final class KryptonFlushHandler extends ChannelDuplexHandler {

    public static final String HANDLER_NAME = "patatas_krypton_flush";

    private final KryptonFlushConsolidator consolidator;
    private volatile boolean playState;
    private ScheduledFuture<?> timer;

    public KryptonFlushHandler() {
        this(new KryptonFlushConsolidator(KryptonConfig.enabled()));
    }

    KryptonFlushHandler(KryptonFlushConsolidator consolidator) {
        this.consolidator = consolidator;
    }

    /** Called by the Connection hook when outbound protocol = PLAY. */
    public void setPlayState(boolean playState) {
        this.playState = playState;
    }

    public boolean isPlayState() {
        return playState;
    }

    @Override
    public void write(ChannelHandlerContext ctx, Object msg, ChannelPromise promise) {
        if (!playState) {
            // Handshake/status/login/configuration: stock behaviour,
            // never hold (disconnect/keepalive-class safety). Bytes
            // held from a preceding PLAY phase drain ahead of this
            // packet, in order, instead of waiting for the timer.
            boolean held = consolidator.queuedBytes() > 0;
            if (held) {
                cancelTimer();
                consolidator.onChannelInactive();
            }
            ctx.write(msg, promise);
            if (held) {
                ctx.flush();
            } else {
                // Unflushed passthrough: the vanilla flush that
                // later drains it is a real flush and must count.
                consolidator.onPassthroughWrite();
            }
            return;
        }
        int bytes = msg instanceof ByteBuf buf ? buf.readableBytes() : 0;
        // Non-ByteBuf / control messages and a full write buffer are
        // urgent: flush everything held ahead of them, never grow
        // the outbound buffer unboundedly (backpressure rule).
        boolean urgent = bytes == 0 || !ctx.channel().isWritable();
        KryptonFlushConsolidator.Decision decision =
            consolidator.onPacket(bytes, urgent, System.nanoTime());
        if (decision == KryptonFlushConsolidator.Decision.FLUSH) {
            cancelTimer();
            ctx.write(msg, promise);
            ctx.flush();
        } else {
            ctx.write(msg, promise);
            armTimer(ctx);
        }
    }

    @Override
    public void flush(ChannelHandlerContext ctx) {
        // Vanilla flush() is advisory while consolidating small
        // packets; the latency-cap timer / queue-size / urgent paths
        // force the real flush. Nothing held = pass through.
        if (playState && consolidator.queuedBytes() > 0) {
            return; // swallowed: timer/urgent/size will flush
        }
        // Outside PLAY a vanilla flush is never swallowed, even
        // with PLAY bytes still held: drain them now. Count it in
        // flushes() iff held/passthrough bytes actually drain;
        // an empty vanilla flush still passes through (bytes
        // written bypassing this handler) but is not counted.
        if (consolidator.onChannelInactive()
                == KryptonFlushConsolidator.Decision.FLUSH) {
            cancelTimer();
        }
        ctx.flush();
    }

    @Override
    public void channelWritabilityChanged(ChannelHandlerContext ctx) {
        if (!ctx.channel().isWritable()
                && consolidator.onChannelInactive()
                    == KryptonFlushConsolidator.Decision.FLUSH) {
            cancelTimer();
            ctx.flush();
        }
        ctx.fireChannelWritabilityChanged();
    }

    @Override
    public void channelInactive(ChannelHandlerContext ctx) {
        // Cancel before flush, as in handlerRemoved: a reentrant
        // write during ctx.flush() must not see the stale timer,
        // skip arming, and then have that timer cancelled under it.
        cancelTimer();
        if (consolidator.onChannelInactive()
                == KryptonFlushConsolidator.Decision.FLUSH) {
            ctx.flush();
        }
        ctx.fireChannelInactive();
    }

    @Override
    public void handlerRemoved(ChannelHandlerContext ctx) {
        // Removal (PLAY -> configuration) must not strand held
        // bytes behind a cancelled timer: flush them, in order,
        // before any configuration-phase packet is encoded.
        cancelTimer();
        if (consolidator.onChannelInactive()
                == KryptonFlushConsolidator.Decision.FLUSH) {
            ctx.flush();
        }
    }

    @Override
    public void close(ChannelHandlerContext ctx, ChannelPromise promise) {
        // Close in the same turn as a HOLD write (kick/disconnect/
        // shutdown: vanilla flush swallowed, timer not yet fired)
        // would discard held bytes with the outbound buffer — the
        // client sees abrupt close instead of the disconnect reason.
        // Flush first, restoring stock flush-then-close parity;
        // partial-write remainder is then Netty's, as in vanilla.
        cancelTimer();
        if (consolidator.onChannelInactive()
                == KryptonFlushConsolidator.Decision.FLUSH) {
            ctx.flush();
        }
        ctx.close(promise);
    }

    private void armTimer(ChannelHandlerContext ctx) {
        if (timer != null && !timer.isDone()) {
            return; // already armed from first held packet
        }
        long delay = consolidator.nanosUntilFlush(System.nanoTime());
        if (delay < 0) {
            return;
        }
        try {
            timer = ctx.executor().schedule(() -> {
                // Clear before flushing: while this task runs its
                // future is not done yet, so a reentrant write from
                // a write-completion listener during ctx.flush()
                // would see a live timer, skip arming, and strand
                // its held packet with no timer ever firing.
                timer = null;
                if (consolidator.onTimer()
                        == KryptonFlushConsolidator.Decision.FLUSH) {
                    ctx.flush();
                }
            }, delay, TimeUnit.NANOSECONDS);
        } catch (RejectedExecutionException e) {
            // EventLoop shutting down (e.g. disconnect/close racing
            // the HOLD write, which is already queued): no timer
            // will ever fire, so flush held bytes now instead of
            // stranding them and throwing out of write().
            timer = null;
            if (consolidator.onChannelInactive()
                    == KryptonFlushConsolidator.Decision.FLUSH) {
                ctx.flush();
            }
        }
    }

    private void cancelTimer() {
        if (timer != null) {
            timer.cancel(false);
            timer = null;
        }
    }

    // A/B counters (spark / benchmark export). flushes() counts
    // effective flushes only: held or passthrough bytes drained;
    // empty vanilla flushes are not counted.
    public long packetsHeld() {
        return consolidator.packetsHeld();
    }

    public long flushes() {
        return consolidator.flushes();
    }

    public int queuedBytes() {
        return consolidator.queuedBytes();
    }
}
