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
        System.out.println("KryptonFlushHandlerTest OK");
    }
}
