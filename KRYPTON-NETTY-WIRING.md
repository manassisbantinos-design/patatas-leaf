# Krypton Netty wiring plan (Patatas Leaf, patch 0002)

State 2026-12-25: policy (`KryptonConfig`) + config module
(`KryptonNetwork`, default off) compile into paperclip; handler
`KryptonFlushHandler` (ChannelDuplexHandler) written and
EmbeddedChannel-tested against real netty 4.2.15 jars; patch draft
`patches/0002-krypton-flush.patch` written with placeholder NMS
context. **Not installed in game yet, no gain claimed.**
Gain est. (roadmap): network CPU −0–10%, TPS +0–3% with players,
~0 idle. LGPL-3.0-only upstream; Paper/Leaf already carry most of
Krypton (Velocity lineage) — only flush consolidation is the delta.

## Where it hooks (Leaf/Paper pipeline)

Vanilla `ServerConnectionListener` / `Connection` builds per-channel:
`timeout → splitter (Varint21FrameDecoder) → decoder (PacketDecoder)
→ prepender (Varint21LengthFieldPrepender) → encoder (PacketEncoder)
→ [compression] → [cipher] → packet_handler`. Paper adds its own
handlers in the same initializer. Exact names/order must be
re-verified against the applied-patches tree in CI (local VM cannot
applyAllPatches: RAM/network) before writing the feature patch —
do not trust this list blindly.

Insertion point: **last outbound handler before the socket**, i.e.
after encoder/compression/cipher, so `ByteBuf.readableBytes()` is
the true wire size and HOLD only delays `flush()`, never encoding.
A `ChannelOutboundHandlerAdapter`:

```java
// sketch — real class in leaf-server, org.dreeam.leaf.krypton
public final class KryptonFlushHandler extends ChannelOutboundHandlerAdapter {
    private final KryptonFlushConsolidator c =
        new KryptonFlushConsolidator(KryptonConfig.enabled());
    private ScheduledFuture<?> timer;

    @Override public void write(ChannelHandlerContext ctx, Object msg,
                                ChannelPromise p) {
        int bytes = msg instanceof ByteBuf b ? b.readableBytes() : 0;
        boolean urgent = bytes == 0; // non-ByteBuf / control: never hold
        var d = c.onPacket(bytes, urgent, System.nanoTime());
        if (d == FLUSH) { cancelTimer(); ctx.writeAndFlush(msg, p); }
        else { ctx.write(msg, p); armTimer(ctx); }
    }
    @Override public void flush(ChannelHandlerContext ctx) {
        // Vanilla flush() calls become advisory while consolidating;
        // urgent/close paths above still force. If A/B shows vanilla
        // flush semantics matter (join burst), pass through when
        // queuedBytes==0 only.
        if (c.queuedBytes() == 0) ctx.flush();
    }
    @Override public void channelInactive(ChannelHandlerContext ctx) {
        if (c.onChannelInactive() == FLUSH) ctx.flush();
        cancelTimer(); ctx.fireChannelInactive();
    }
    // armTimer: ctx.executor().schedule(flush-if-held,
    //   c.nanosUntilFlush(now), NANOSECONDS); cancel on FLUSH.
}
```

## Rules that must not break

1. **Ordering**: HOLD is write-without-flush only; Netty preserves
   order. Urgent packet flushes the held queue ahead of itself
   (consolidator guarantees state reset; handler flushes channel).
2. **Never hold**: login/configuration/disconnect/keepalive-class
   traffic. At ByteBuf level packet type is gone — gate by pipeline
   state instead: handler installed **disabled**, enabled only when
   connection reaches PLAY state (Paper connection-state event /
   `Connection` state field in patch). Until then stock behaviour.
3. **Latency cap 2ms** (config): timer armed on first held packet,
   `nanosUntilFlush` from first-queued timestamp, not last.
4. **Backpressure**: if `!channel.isWritable()` (write buffer full)
   flush immediately and stop holding until writable again —
   consolidation must never grow the outbound buffer unboundedly.
   (Add `onWritabilityChanged` → force flush; consolidator counter
   `flushes` + held bytes exported for spark/A-B.)
5. **Geyser/Bedrock**: UDP/RakNet path untouched; only TCP Java
   pipeline. Smoke test Bedrock join anyway (shared config flag).
6. **Rollback**: `performance.krypton.enabled=false` (default) =
   handler not installed at all, zero overhead, stock Leaf.
7. **Compression threshold** (`shouldCompress`, 256B) is separate:
   vanilla threshold is negotiated at login; changing it is a
   protocol-visible change — do NOT wire until flush A/B passes,
   then its own patch + join test. Native libdeflate/cipher need
   Android ARM64 bionic builds: out of scope, Java fallback only.

## Steps

1. ✅ Policy + consolidator + handler + EmbeddedChannel tests +
   patch draft 0002 (placeholder context, renumber ~0316).
2. CI session: applyAllPatches, confirm pipeline handler names/order
   in `Connection`/`ServerConnectionListener`, write feature patch
   `0002-krypton-flush.patch` (handler + install-on-PLAY + config).
3. Boot test flag off (stock) and on (no players): Done, TPS 20.
4. Join smoke: Java client join/move/chat/disconnect, flag on;
   Bedrock/Geyser join; keepalive no timeout over 10 min idle.
5. A/B on Kirin 710, 1–4 players or bot load: MSPT p95, network
   CPU, flushes/sec, held bytes; keep only if ≥2% MSPT or ≥5%
   network CPU win, else drop (roadmap gate). Idle gain ~0 expected.
6. Only then consider compression-threshold patch.

## Prototype verification

`KryptonFlushTest`: off=stock, hold small, queue/latency/large/
urgent/close flush, timer no-op, counters. Local JDK 25.
