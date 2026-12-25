# Domain Benchmark Report — PatatasMC / Leaf / Java
Date: 2026-12-25 (Europe/Athens)

## Claim gate (phone, verified)
Huawei P Smart S, Kirin 710, 4GB (3673MB usable), PatatasMC 0.3.0,
Leaf 26.1.2, Android OpenJDK 25:
- Done 81.9s, TPS 20.0, idle Server RAM 335MB
- System 2612/3673MB, free ~1061MB, battery 39°C
All gains below are estimates until A/B on this phone, 3 runs median.

## Domain 1: Patatas Leaf (VM x86_64, JDK25, Xmx700M)
CI #19 paperclip 223MB, Ferrite FastMap hook inside.
- Stock boot: Done 47.9s first / 25.1s second; TPS 20.0
- Benchmark run: boot 36.0s wall (Done 32.8s), peak RSS 688MB, idle 686MB, TPS 20.0
- CI19 flag off: boot 31.0s, idle RSS ~676MB, TPS 20.0
- CI19 -D only: boot 28.7s, idle ~681MB, TPS 20.0 — NOTE: -D alone does NOT engage
- Engage (config performance.ferrite-fastmap.enabled=true, ± -D):
  boot 28.5s / 28.4s, Done 24.0s / 22.9s, idle RSS 669MB / 676MB, TPS 20.0
- A/B 6 runs -D only (not engaged): off median boot ~34.1s idle ~702MB;
  on median boot ~30.2s idle ~709MB — invalid for Ferrite claim, engagement missing
Verdict: hook boots, no crash, TPS 20. RAM win unproven (need engaged A/B,
pass gate idle RSS -20MB or more, boot not slower, TPS >= baseline-0.2).

## Domain 2: Boosts (prototype, default off, not wired unless noted)
| Boost | State | Gain estimate | Gate |
|---|---|---|---|
| Ferrite FastMap | wired CI, engage proven | RAM -20..-60MB phone est. | engaged A/B |
| Lithium | already in Leaf (~18 patches) | ~0 re-port | profile-first candidates |
| Krypton | flush consolidator prototype | TPS +0..3% players est. | Netty wiring A/B |
| ModernFix | wiring prototype + patch draft | boot -0..10% est. | CI anchor patch |
| C2ME | delta scheduler prototype | chunk gen +20..100% if beats Moonrise est. | last, parity+soak |
| ScalableLux | format gate prototype | chunk +0..30% est. | stock-load world compat |
| Noisium | seed parity 56 chunks OK, patch draft | worldgen +1..5% est. | real sampler parity |
| ThreadTweak | Android priority prototype, patch draft | TPS +0..5% est., can hurt | Kirin MSPT p95 |
| AllTheLeaks | guard prototype, soak script | 24h RAM stability est. | 24h soak slope <5MB/h |

## Domain 3: Patatas Java
- CI #15 green: JRE25 ARM64 Android artifact 36.6MB (unmodified recipe)
- Local strip (Temurin x86): JDK 303MB -> 240MB default, aggressive 235MB
  (aggressive breaks BufferedImage/AWT, opt-in only)
- GC presets g1/g1-compact/zgc all start locally; UseNeon invalid on ARM
- CDS in app 0.3.2: boot -2..8% est., TPS unchanged
- Corretto/Dragonwell cherry-pick: TPS +0..5% total est., score >=6/10 gate
- Graal JVMCI: RAM gate idle <= baseline+150MB, compiler est. 200-500MB,
  expected fail on Kirin; experiment only
Verdict: build proven, phone swap A/B pending (artifact verify + Leaf boot).

## Domain 4: PatatasMC App
- 0.3.0 phone-verified above; 0.3.1 polish, 0.3.2 CDS, 0.3.3 staged
  (WifiLock, cache sha256, atomic writes) compile-verified, no APK yet
- vs Anvil-MC: same Leaf/Java, boosts/cache/wake est. +5..15% RAM/TPS,
  no direct benchmark; free/no ads/premium difference
- Outside Java/Bedrock join, 1h screen-off soak: still unverified

## Next benchmarks (in order)
1. Engaged Ferrite A/B 3+3 VM, then Kirin phone
2. Patatas Java artifact verify (AArch64+bionic) + phone Leaf swap A/B
3. App 0.3.3 batch APK phone checklist vs 81.9s/TPS20/335MB
4. Load test: join, fly 500 blocks, 50 villagers, redstone, spark MSPT p95
5. 1h screen-off soak, then 24h AllTheLeaks soak
