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
        System.out.println("KryptonFlushHandlerTest OK");
    }
}
