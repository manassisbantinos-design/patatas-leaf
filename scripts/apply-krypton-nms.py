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
Scheduled on channel eventLoop (pipeline mutation thread-safe).
Handler added with addFirst: outbound writes travel tail->head, so
head-most handler is LAST outbound stage (after encoder/prepender/
compression/cipher) and sees framed ByteBuf wire bytes. (Draft 0002
said addLast -- that would receive pre-encoder Packet objects; fixed.)
Early PLAY packets before eventLoop task runs = stock, safe.
Fail-loud anchor drift -> exit 2 + krypton-nms-context.txt.
Idempotent via marker. LGPL upstream, policy reimplemented.
"""
import pathlib, re, sys
MARKER = "PatatasLeaf - Krypton"
CONN = "net/minecraft/network/Connection.java"
ROOTS = ["Leaf-Server/src/main/java", "leaf-server/src/minecraft/java", "leaf-server/src/main/java"]
HELPER = '''
    // PatatasLeaf - Krypton flush consolidation (default off)
    private void patatasInstallKrypton(final ProtocolInfo<?> protocol) {
        if (protocol.id() != ConnectionProtocol.PLAY) {
            this.channel.eventLoop().execute(() -> {
                var pipeline = this.channel.pipeline();
                if (pipeline.get(org.dreeam.leaf.krypton.KryptonFlushHandler.HANDLER_NAME) != null) {
                    pipeline.remove(org.dreeam.leaf.krypton.KryptonFlushHandler.HANDLER_NAME);
                }
            });
            return;
        }
        if (!org.dreeam.leaf.krypton.KryptonConfig.enabled()) return;
        this.channel.eventLoop().execute(() -> {
            var pipeline = this.channel.pipeline();
            if (pipeline.get(org.dreeam.leaf.krypton.KryptonFlushHandler.HANDLER_NAME) != null) return;
            var handler = new org.dreeam.leaf.krypton.KryptonFlushHandler();
            handler.setPlayState(true);
            pipeline.addFirst(org.dreeam.leaf.krypton.KryptonFlushHandler.HANDLER_NAME, handler);
        });
    }
    // PatatasLeaf - Krypton end

'''
CALL = "        patatasInstallKrypton(protocol); // " + MARKER + "\n"

def find(leaf):
    for r in ROOTS:
        p = leaf / r / CONN
        if p.is_file(): return p
    hits = [p for p in leaf.rglob("Connection.java") if "minecraft-patches" not in p.parts and "network" in p.parts]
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
    out.write_text("\n".join(lines)+"\n")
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
        print(f"already applied: {conn}"); return 0
    # Hook both sync + async outbound setup (0214 AlternativeJoin path)
    pat = re.compile(r"(?m)^([ \t]*)public (?:@Nullable ChannelFuture |void )setupOutboundProtocol(?:Async)?\(final ProtocolInfo<\?> protocol\) \{\n")
    hits = list(pat.finditer(src))
    # Pinned upstream (patch 0214) has BOTH sync + async; one hit
    # means the async join path silently lost its hook: fail loud.
    if len(hits) != 2: return dump(leaf, conn, f"expected 2 setupOutboundProtocol anchors, found {len(hits)}")
    for m in reversed(hits):
        src = src[:m.end()] + CALL + src[m.end():]
    anchor = "    public void setListenerForServerboundHandshake"
    if anchor not in src: return dump(leaf, conn, "no setListenerForServerboundHandshake anchor")
    src = src.replace(anchor, HELPER + anchor, 1)
    if check:
        print(f"check OK: {len(hits)} hook(s) in {conn} (not written)"); return 0
    conn.write_text(src)
    print(f"applied Krypton hook x{len(hits)}: {conn}"); return 0

if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
