// EmbeddedChannel test for KryptonFlushHandler (real Netty).
// Run: javac -cp netty-all.jar ... && java -cp ... KryptonFlushHandlerTest
package org.dreeam.leaf.krypton;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import io.netty.channel.embedded.EmbeddedChannel;

public final class KryptonFlushHandlerTest {

    private static void check(boolean cond, String what) {
        if (!cond) throw new AssertionError(what);
    }

    private static ByteBuf bytes(int n) {
        return Unpooled.buffer(n).writeZero(n);
    }

    public static void main(String[] args) throws Exception {
        // Disabled consolidator = stock: every write flushes through.
        {
            KryptonFlushHandler h = new KryptonFlushHandler(
                new KryptonFlushConsolidator(false));
            h.setPlayState(true);
            EmbeddedChannel ch = new EmbeddedChannel(h);
            ch.writeOutbound(bytes(10));
            check(ch.readOutbound() != null, "disabled passes through");
            ch.close();
        }
        // Not PLAY yet: never hold, even when enabled.
        {
            KryptonFlushHandler h = new KryptonFlushHandler(
                new KryptonFlushConsolidator(true));
            EmbeddedChannel ch = new EmbeddedChannel(h);
            ch.writeOutbound(bytes(10));
            check(ch.readOutbound() != null, "pre-PLAY passes through");
            check(h.packetsHeld() == 0, "pre-PLAY holds nothing");
            ch.close();
        }
        // PLAY + enabled: small packet held until latency-cap timer.
        {
            KryptonFlushHandler h = new KryptonFlushHandler(
                new KryptonFlushConsolidator(true, 8192, 30_000_000L));
            h.setPlayState(true);
            EmbeddedChannel ch = new EmbeddedChannel(h);
            ch.writeOutbound(bytes(10));
            check(ch.readOutbound() == null, "small packet held");
            check(h.queuedBytes() == 10, "queued bytes tracked");
            Thread.sleep(80);
            ch.runScheduledPendingTasks();
            check(ch.readOutbound() != null, "timer flushes held packet");
            check(h.queuedBytes() == 0, "queue drained after timer");
            ch.close();
        }
        // Large packet flushes itself + everything held before it.
        {
            KryptonFlushHandler h = new KryptonFlushHandler(
                new KryptonFlushConsolidator(true));
            h.setPlayState(true);
            EmbeddedChannel ch = new EmbeddedChannel(h);
            ch.writeOutbound(bytes(10));
            check(ch.readOutbound() == null, "held before large");
            ch.writeOutbound(bytes(9000));
            check(ch.readOutbound() != null, "large flushes held first");
            check(ch.readOutbound() != null, "large itself out");
            ch.close();
        }
        // Non-ByteBuf control message is urgent, never held.
        {
            KryptonFlushHandler h = new KryptonFlushHandler(
                new KryptonFlushConsolidator(true));
            h.setPlayState(true);
            EmbeddedChannel ch = new EmbeddedChannel(h);
            ch.writeOutbound(bytes(10));
            check(ch.readOutbound() == null, "held before control");
            ch.writeOutbound("control");
            check(ch.readOutbound() != null, "control flushes held");
            check("control".equals(ch.readOutbound()), "control out");
            ch.close();
        }
        // Leaving PLAY: vanilla flush drains held bytes, never swallowed.
        {
            KryptonFlushHandler h = new KryptonFlushHandler(
                new KryptonFlushConsolidator(true, 8192, 30_000_000L));
            h.setPlayState(true);
            EmbeddedChannel ch = new EmbeddedChannel(h);
            ch.writeOutbound(bytes(10));
            check(ch.readOutbound() == null, "held in PLAY");
            h.setPlayState(false);
            ch.flush();
            ch.runPendingTasks();
            check(ch.readOutbound() != null, "non-PLAY flush drains held");
            check(h.queuedBytes() == 0, "queue drained leaving PLAY");
            ch.close();
        }
        // Handler removal (PLAY -> configuration) flushes held bytes.
        {
            KryptonFlushHandler h = new KryptonFlushHandler(
                new KryptonFlushConsolidator(true, 8192, 30_000_000L));
            h.setPlayState(true);
            EmbeddedChannel ch = new EmbeddedChannel(h);
            ch.writeOutbound(bytes(10));
            check(ch.readOutbound() == null, "held before removal");
            ch.pipeline().remove(h);
            ch.runPendingTasks();
            check(ch.readOutbound() != null, "removal flushes held");
            check(h.queuedBytes() == 0, "queue drained on removal");
            ch.close();
        }
        // Reentrant write during the timer's ctx.flush() (write-
        // completion listener sending the next packet): the new
        // held packet must arm a fresh timer, not strand behind
        // the still-running timer future (isDone false mid-task).
        {
            KryptonFlushHandler h = new KryptonFlushHandler(
                new KryptonFlushConsolidator(true, 8192, 30_000_000L));
            h.setPlayState(true);
            EmbeddedChannel ch = new EmbeddedChannel(h);
            boolean[] sent = {false};
            ch.write(bytes(10), ch.newPromise()).addListener(f -> {
                if (!sent[0]) {
                    sent[0] = true;
                    ch.write(bytes(10));
                }
            });
            ch.runPendingTasks();
            check(ch.readOutbound() == null, "first packet held");
            Thread.sleep(80);
            ch.runScheduledPendingTasks(); // timer flush + listener
            ch.runPendingTasks();
            check(ch.readOutbound() != null, "timer flushes first");
            Thread.sleep(80);
            ch.runScheduledPendingTasks(); // second packet's timer
            ch.runPendingTasks();
            check(ch.readOutbound() != null,
                "reentrant held packet flushed by fresh timer");
            check(h.queuedBytes() == 0, "queue drained after reentry");
            ch.close();
        }
        // flushes() A/B honesty: pre-PLAY passthrough writes drained
        // by one vanilla flush count once; a second, empty vanilla
        // flush is not counted (old code counted neither).
        {
            KryptonFlushHandler h = new KryptonFlushHandler(
                new KryptonFlushConsolidator(true));
            EmbeddedChannel ch = new EmbeddedChannel(h);
            ch.write(bytes(10));
            ch.write(bytes(10));
            ch.flush();
            ch.runPendingTasks();
            check(ch.readOutbound() != null, "passthrough out 1");
            check(ch.readOutbound() != null, "passthrough out 2");
            check(h.flushes() == 1, "passthrough flush counted once");
            ch.flush();
            ch.runPendingTasks();
            check(h.flushes() == 1, "empty vanilla flush not counted");
            ch.close();
        }
        // PLAY flush + following empty vanilla flush: counted once,
        // never double-counted.
        {
            KryptonFlushHandler h = new KryptonFlushHandler(
                new KryptonFlushConsolidator(true));
            h.setPlayState(true);
            EmbeddedChannel ch = new EmbeddedChannel(h);
            ch.writeOutbound(bytes(9000));
            check(ch.readOutbound() != null, "large out");
            check(h.flushes() == 1, "large flush counted");
            ch.flush();
            ch.runPendingTasks();
            check(h.flushes() == 1, "no double count after PLAY flush");
            ch.close();
        }
        // Handler removal with only passthrough bytes pending (no
        // PLAY bytes held) still drains and counts them.
        {
            KryptonFlushHandler h = new KryptonFlushHandler(
                new KryptonFlushConsolidator(true));
            EmbeddedChannel ch = new EmbeddedChannel(h);
            ch.write(bytes(10));
            ch.runPendingTasks();
            check(ch.readOutbound() == null, "passthrough unflushed");
            ch.pipeline().remove(h);
            ch.runPendingTasks();
            check(ch.readOutbound() != null, "removal drains passthrough");
            check(h.flushes() == 1, "removal passthrough flush counted");
            ch.close();
        }
        // Close same turn as a HOLD write (disconnect/kick): held
        // bytes flush before close instead of being discarded with
        // the outbound buffer; empty close counts no flush.
        {
            KryptonFlushHandler h = new KryptonFlushHandler(
                new KryptonFlushConsolidator(true));
            h.setPlayState(true);
            EmbeddedChannel ch = new EmbeddedChannel(h);
            ch.write(bytes(40));
            ch.flush(); // swallowed while held
            ch.runPendingTasks();
            check(ch.readOutbound() == null, "disconnect held pre-close");
            ch.close();
            ch.runPendingTasks();
            check(ch.readOutbound() != null, "close flushes held bytes");
            check(h.flushes() == 1, "close flush counted once");
            check(h.queuedBytes() == 0, "queue drained on close");
        }
        {
            KryptonFlushHandler h = new KryptonFlushHandler(
                new KryptonFlushConsolidator(true));
            h.setPlayState(true);
            EmbeddedChannel ch = new EmbeddedChannel(h);
            ch.close();
            ch.runPendingTasks();
            check(h.flushes() == 0, "empty close counts no flush");
        }
        // Disconnect same turn as a HOLD write: NIO disconnect
        // closes the socket, so held bytes flush first (close()
        // parity); empty disconnect counts no flush.
        {
            KryptonFlushHandler h = new KryptonFlushHandler(
                new KryptonFlushConsolidator(true));
            h.setPlayState(true);
            EmbeddedChannel ch = new EmbeddedChannel(h);
            ch.write(bytes(40));
            ch.flush(); // swallowed while held
            ch.runPendingTasks();
            check(ch.readOutbound() == null, "held pre-disconnect");
            ch.disconnect();
            ch.runPendingTasks();
            check(ch.readOutbound() != null,
                "disconnect flushes held bytes");
            check(h.flushes() == 1, "disconnect flush counted once");
            check(h.queuedBytes() == 0, "queue drained on disconnect");
            ch.close();
        }
        {
            KryptonFlushHandler h = new KryptonFlushHandler(
                new KryptonFlushConsolidator(true));
            h.setPlayState(true);
            EmbeddedChannel ch = new EmbeddedChannel(h);
            ch.disconnect();
            ch.runPendingTasks();
            check(h.flushes() == 0, "empty disconnect counts no flush");
            ch.close();
        }
        // Config-reload rollback on a live PLAY connection: the
        // production handler follows KryptonConfig, so toggling
        // off mid-PLAY stops holding immediately (held bytes
        // drain ahead of the next packet, vanilla flush no
        // longer swallowed) instead of consolidating until the
        // next protocol setup; re-enabling resumes holding.
        try {
            KryptonConfig.setEnabled(true);
            KryptonFlushHandler h = new KryptonFlushHandler();
            h.setPlayState(true);
            EmbeddedChannel ch = new EmbeddedChannel(h);
            ch.writeOutbound(bytes(10));
            check(ch.readOutbound() == null, "held while enabled");
            KryptonConfig.setEnabled(false); // Leaf reload rollback
            ch.writeOutbound(bytes(10));
            check(ch.readOutbound() != null, "rollback drains held");
            check(ch.readOutbound() != null, "rollback write stock");
            check(h.queuedBytes() == 0, "queue drained on rollback");
            ch.writeOutbound(bytes(10));
            check(ch.readOutbound() != null, "stock while rolled back");
            KryptonConfig.setEnabled(true);
            ch.writeOutbound(bytes(10));
            check(ch.readOutbound() == null, "re-enable holds again");
            KryptonConfig.setEnabled(false);
            ch.flush(); // stock again: never swallowed
            ch.runPendingTasks();
            check(ch.readOutbound() != null,
                "rollback vanilla flush drains held");
            check(h.queuedBytes() == 0, "queue drained by flush");
            ch.close();
        } finally {
            KryptonConfig.resetForTests();
        }
        System.out.println("KryptonFlushHandlerTest OK");
    }
}
