# Patatas Paper 26.4.1 (own fork, partial Leaf port)

2026-12-31. Minecraft 26.4.1 out 2026-12-17. Leaf upstream
(Winds-Studio/Leaf) has NO ver/26.4.1 branch (checked ls-remote:
newest ver/26.3). Paper has dev/26.4.1 (beta/ALPHA channel,
mcVersion 26.4.1-rc-4). So this is **Patatas Paper**, not Leaf.

## Inside
- FerriteCore FastMap + all 10 boost packages (prototype, default
  off) via scripts/integrate-into-paper.sh +
  integration-paper/PatatasPaperConfig (system-property gates,
  Paper has no Leaf config API).
- Ferrite NMS hook via scripts/apply-ferrite-nms.py (Paper roots
  added; anchor drift = loud log, not false claim).
- CI job paper-2641-build -> artifact patatas-paper-26.4.1.

## Leaf patches ported (anchor script apply-leaf-opts-paper.py)
Leaf patches MIT unless header differs; attribution kept in code.
- 0288 Short-circuit isOnFire checks
- 0297 Avoid registry access lookup on random tick
- 0298 Skip GenericGameEvent if no listeners
- 0250 Only update frozen ticks if changed
- 0277 Skip item merge checks for full stacks (partial: break only,
  tryToMerge signature change skipped)

## Leaf patches skipped and why (NOT full Leaf)
Leaf 26.3 has 315 minecraft feature patches; 88 reference Leaf
config/API (org.dreeam.leaf.config) which Paper does not have.
Skipped groups: config-gated features (needs Leaf config system
port), async/multithreaded tracker & chunk system (0253, 0233:
deep Paper-internal divergence, high break risk on beta),
Lithium/C2ME-scale rewrites (0305/0301/0300 etc: need their own
port+soak), GUI/theme, Purpur/Leaves gameplay features, io_uring
(0227: native deps), anti-xray/perf systems tied to Leaf config.
Port more only one-by-one with CI + phone soak, or when Leaf
ver/26.4.1 appears switch back to real Leaf matrix.

## Status states
code-ready: yes (local fake-tree tests pass). CI-green: pending
push. in-APK: no (app still bundles Leaf 26.3 + ViaVersion
fallback). phone-proven: no.
