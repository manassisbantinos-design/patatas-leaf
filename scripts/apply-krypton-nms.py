#!/usr/bin/env python3
"""Apply Krypton flush install hook to GENERATED Leaf Connection.java in CI.

Run AFTER applyAllPatches + integrate-into-leaf.sh, BEFORE paperclip:
    python3 ../scripts/apply-krypton-nms.py . [--check]

Anchors (verified upstream Leaf ver/26.1.2 patch 0214):
  setupOutboundProtocol(ProtocolInfo) and setupOutboundProtocolAsync(...)
Both get patatasInstallKrypton(protocol) as first statement; helper
method inserted before setListenerForServerboundHandshake.

Install semantics: only KryptonConfig.enabled() (performance.krypton,
default false = never installed, stock) AND protocol.id()==PLAY.
Any non-PLAY outbound setup (e.g. PLAY -> configuration
reconfiguration) removes the handler on the eventLoop; removal
flushes held PLAY bytes first (handlerRemoved), so configuration
traffic is never held and packet order is preserved.
Runs on channel eventLoop (pipeline mutation thread-safe): sync if
already on it, so PLAY-exit removal/flush precedes configuration
writes in the same task; queued via execute() otherwise. A generation
counter invalidates queued tasks superseded by a later setup call:
without it a queued PLAY install could run after a sync configuration
removal (installing a PLAY handler over configuration traffic), and a
queued removal could strip a handler a sync PLAY setup just kept.
Enabled is re-read inside the task, so toggling off before it runs
(or before a PLAY re-setup) removes instead of installing.
Stock-path safety: the hook runs even when disabled/non-PLAY, so it
must never throw into setupOutboundProtocol — null channel (setup
before channelActive) returns, a null/wrong-flow protocol returns
without mutating pipeline or generation (hook precedes upstream's
flow validation, which then throws stock; otherwise an invalid PLAY
setup would install a PLAY handler over configuration traffic), and
a terminated eventLoop
(shutdown race) rejecting execute() is swallowed; the channel is
dying either way, so install/remove is moot.
Handler added with addFirst: outbound writes travel tail->head, so
head-most handler is LAST outbound stage (after encoder/prepender/
compression/cipher) and sees framed ByteBuf wire bytes. (Draft 0002
said addLast -- that would receive pre-encoder Packet objects; fixed.)
Early PLAY packets before eventLoop task runs = stock, safe.
Fail-loud anchor drift -> exit 2 + krypton-nms-context.txt; --check
on an applied file also verifies placement (hooks first statement,
flow guard before generation bump), not just fragment presence.
Idempotent via marker. LGPL upstream, policy reimplemented.
"""
import pathlib, re, sys
MARKER = "PatatasLeaf - Krypton"
CONN = "net/minecraft/network/Connection.java"
ROOTS = ["Leaf-Server/src/main/java", "leaf-server/src/minecraft/java", "leaf-server/src/main/java"]
HELPER = '''
    // PatatasLeaf - Krypton flush consolidation (default off)
    private final java.util.concurrent.atomic.AtomicLong patatasKryptonGeneration =
        new java.util.concurrent.atomic.AtomicLong();
    private void patatasInstallKrypton(final ProtocolInfo<?> protocol) {
        // Hook is first statement, before upstream flow validation:
        // a null/wrong-flow protocol must not mutate pipeline or
        // generation (invalid PLAY setup would install over
        // configuration traffic; generation bump would cancel a
        // queued valid install). Upstream validation throws stock.
        if (protocol == null || protocol.flow() != this.getSending()) return;
        // Every setup call supersedes queued tasks from earlier ones:
        // a stale install must not land after a sync removal (PLAY
        // handler over configuration traffic), nor a stale removal
        // strip the handler a sync PLAY setup just kept.
        final long generation = patatasKryptonGeneration.incrementAndGet();
        // Stock-path safety (hook runs even disabled/non-PLAY):
        // setup before channelActive has no channel yet; never
        // throw into setupOutboundProtocol for a default-off hook.
        final io.netty.channel.Channel channel = this.channel;
        if (channel == null) return;
        if (protocol.id() != ConnectionProtocol.PLAY) {
            Runnable remove = () -> {
                if (generation != patatasKryptonGeneration.get()) return;
                var pipeline = channel.pipeline();
                if (pipeline.get(org.dreeam.leaf.krypton.KryptonFlushHandler.HANDLER_NAME) != null) {
                    pipeline.remove(org.dreeam.leaf.krypton.KryptonFlushHandler.HANDLER_NAME);
                }
            };
            // Sync on eventLoop: removal flush (handlerRemoved) must
            // precede configuration writes later in this same task;
            // a queued task would run after them and hold them.
            if (channel.eventLoop().inEventLoop()) remove.run();
            else {
                try { channel.eventLoop().execute(remove); }
                catch (java.util.concurrent.RejectedExecutionException ignored) {
                    // EventLoop terminated (shutdown race): channel
                    // dying, removal moot; never break stock setup.
                }
            }
            return;
        }
        Runnable install = () -> {
            if (generation != patatasKryptonGeneration.get()) return;
            var pipeline = channel.pipeline();
            // Re-read enabled here, not at setup time: toggling off
            // while queued (or before a PLAY re-setup) is a rollback,
            // so remove any installed handler instead of keeping it.
            if (!org.dreeam.leaf.krypton.KryptonConfig.enabled()) {
                if (pipeline.get(org.dreeam.leaf.krypton.KryptonFlushHandler.HANDLER_NAME) != null) {
                    pipeline.remove(org.dreeam.leaf.krypton.KryptonFlushHandler.HANDLER_NAME);
                }
                return;
            }
            if (pipeline.get(org.dreeam.leaf.krypton.KryptonFlushHandler.HANDLER_NAME) != null) return;
            var handler = new org.dreeam.leaf.krypton.KryptonFlushHandler();
            handler.setPlayState(true);
            pipeline.addFirst(org.dreeam.leaf.krypton.KryptonFlushHandler.HANDLER_NAME, handler);
        };
        if (channel.eventLoop().inEventLoop()) install.run();
        else {
            try { channel.eventLoop().execute(install); }
            catch (java.util.concurrent.RejectedExecutionException ignored) {
                // EventLoop terminated (shutdown race): channel
                // dying, install moot; never break stock setup.
            }
        }
    }
    // PatatasLeaf - Krypton end

'''
CALL = "        patatasInstallKrypton(protocol); // " + MARKER + "\n"
CALL_RE = re.compile(r"        patatasInstallKrypton\(\w+\); // " + re.escape(MARKER) + "\n")

def find(leaf):
    for r in ROOTS:
        p = leaf / r / CONN
        if p.is_file(): return p
    # Sorted: rglob order is filesystem-dependent; with >1 candidate the
    # pick must be deterministic across CI runners, not inode order.
    hits = sorted((p for p in leaf.rglob("Connection.java") if "minecraft-patches" not in p.parts and "network" in p.parts), key=str)
    return hits[0] if hits else None

def dump(leaf, conn, why):
    out = leaf / "krypton-nms-context.txt"
    lines = [f"anchor drift: {why}", f"connection: {conn}"]
    if conn and conn.is_file():
        src = conn.read_text(errors="replace").splitlines()
        for i, l in enumerate(src):
            if "setupOutboundProtocol" in l or "setListenerForServerboundHandshake" in l:
                lines.append(f"--- line {i+1} ---")
                lines += [f"{j+1}: {src[j]}" for j in range(max(0,i-3), min(len(src),i+8))]
    print("\n".join(lines), file=sys.stderr)
    try:
        out.write_text("\n".join(lines)+"\n")
    except OSError as e:  # e.g. leaf dir itself missing: still fail loud, exit 2
        print(f"FAIL: {why}; context unwritable ({e})", file=sys.stderr); return 2
    print(f"FAIL: {why}; context -> {out}", file=sys.stderr); return 2

def main(argv):
    check = "--check" in argv
    args = [a for a in argv if a != "--check"]
    if len(args) != 1:
        print("usage: apply-krypton-nms.py <leaf-checkout> [--check]", file=sys.stderr); return 2
    leaf = pathlib.Path(args[0]); conn = find(leaf)
    if conn is None: return dump(leaf, None, "Connection.java not found")
    src = conn.read_text()
    if MARKER in src:
        # Marker alone is not proof: a partial/interrupted edit must
        # fail loud, not pass as applied. Require both hooks + helper.
        missing = []
        calls = len(CALL_RE.findall(src))
        if calls not in (1, 2): missing.append(f"hook calls={calls}/1-2")
        if src.count("private void patatasInstallKrypton") != 1: missing.append("helper")
        if "// PatatasLeaf - Krypton end" not in src: missing.append("helper end")
        if "pipeline.addFirst(org.dreeam.leaf.krypton.KryptonFlushHandler.HANDLER_NAME" not in src: missing.append("addFirst")
        # Helper is inserted verbatim, so its safety gates must be intact:
        # default-off check (exact negation: inverted gate would install
        # while OFF), PLAY-only install, non-PLAY removal/flush, the
        # eventLoop-sync lines (queued removal would hold config traffic),
        # the generation guard on both queued tasks (stale install after
        # sync removal / stale removal after sync PLAY setup), and the
        # duplicate-install guard.
        if src.count("if (generation != patatasKryptonGeneration.get()) return;") != 2:
            missing.append("generation guards")
        # Stock-path guards: null channel + both execute() rejections
        # swallowed, else a default-off hook can throw into setup.
        if src.count("catch (java.util.concurrent.RejectedExecutionException ignored)") != 2:
            missing.append("rejected-execution guards")
        for frag, label in [("if (!org.dreeam.leaf.krypton.KryptonConfig.enabled()) {", "enabled gate"),
                            ("patatasKryptonGeneration.incrementAndGet()", "generation bump"),
                            ("protocol.id() != ConnectionProtocol.PLAY", "PLAY gate"),
                            ("pipeline.remove(org.dreeam.leaf.krypton.KryptonFlushHandler.HANDLER_NAME)", "remove"),
                            ("handler.setPlayState(true)", "setPlayState"),
                            ("if (channel == null) return;", "channel null guard"),
                            ("if (protocol == null || protocol.flow() != this.getSending()) return;", "flow guard"),
                            ("if (channel.eventLoop().inEventLoop()) remove.run();", "remove sync"),
                            ("if (channel.eventLoop().inEventLoop()) install.run();", "install sync"),
                            ("if (pipeline.get(org.dreeam.leaf.krypton.KryptonFlushHandler.HANDLER_NAME) != null) return;", "dup guard")]:
            if frag not in src: missing.append(label)
        # Presence is not placement: a flow guard moved after the
        # generation bump, or a hook call no longer first statement
        # in its setup method (upstream validation/encoding runs
        # first), reopens the holes above while every fragment
        # check still passes. Verify positions, fail loud.
        guard = "if (protocol == null || protocol.flow() != this.getSending()) return;"
        bump = "patatasKryptonGeneration.incrementAndGet()"
        if guard in src and bump in src and src.index(guard) > src.index(bump):
            missing.append("flow guard order")
        hook_first = re.compile(
            r"(?m)^[ \t]*public (?:<[^>]+> )?(?:@Nullable ChannelFuture |ChannelFuture |void )"
            r"setupOutboundProtocol(?:Async)?\((?:final )?ProtocolInfo<[^>]+> (\w+)\) \{\n"
            + r"        patatasInstallKrypton\(\1\); // " + re.escape(MARKER) + "\n")
        if len(hook_first.findall(src)) != calls:
            missing.append("hook first-statement placement")
        if missing: return dump(leaf, conn, "partial Krypton edit, missing: " + ", ".join(missing))
        print(f"already applied: {conn}"); return 0
    # Hook both sync + async outbound setup (0214 AlternativeJoin path)
    # 26.x: final param + Async variant (Leaf async join patch).
    # 1.21.x: vanilla param has no final and may have no Async
    # variant (CI #73 anchors=0); param name is protocolInfo there
    # vs protocol on 26.x (CI #78). Accept optional final, 1-2 hits,
    # but the sync method must always be present.
    pat = re.compile(r"(?m)^([ \t]*)public (?:<[^>]+> )?(?:@Nullable ChannelFuture |ChannelFuture |void )setupOutboundProtocol(Async)?\((?:final )?ProtocolInfo<[^>]+> (\w+)\) \{\n")
    hits = list(pat.finditer(src))
    if not (1 <= len(hits) <= 2) or all(m.group(2) for m in hits):
        return dump(leaf, conn, f"expected 1-2 setupOutboundProtocol anchors incl. sync, found {len(hits)}")
    for m in reversed(hits):
        src = src[:m.end()] + f"        patatasInstallKrypton({m.group(3)}); // {MARKER}\n" + src[m.end():]
    anchor = "    public void setListenerForServerboundHandshake"
    if anchor not in src: return dump(leaf, conn, "no setListenerForServerboundHandshake anchor")
    src = src.replace(anchor, HELPER + anchor, 1)
    if check:
        print(f"check OK: {len(hits)} hook(s) in {conn} (not written)"); return 0
    conn.write_text(src)
    print(f"applied Krypton hook x{len(hits)}: {conn}"); return 0

if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
