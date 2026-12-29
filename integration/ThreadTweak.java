package org.dreeam.leaf.config.modules.opt;

import org.dreeam.leaf.config.ConfigModules;
import org.dreeam.leaf.config.EnumConfigCategory;

// Patatas Leaf: ThreadTweak scheduling config (default off = stock).
// Auto-discovered by LeafConfig package scan. WIRED in CI via
// scripts/apply-core-wiring.py into ExecutorFactory
// .buildFoliaAsyncSchedulerExecutor (NOT patches/0007, draft only):
// enabled=true sizes the Folia async pool core to
// ThreadTweakConfig.workers(cores, workers) (cores-1, or the
// configured workers clamped to cores) instead of stock
// max(4, cores/2); enabled AND android-priorities also drops those
// threads to BACKGROUND java priority (MIN+1) instead of NORM-1.
// Caveats: virtual threads bypass pool/priority entirely (see the
// "ThreadTweak effective" boot log from apply-core-wiring.py);
// big-cores has NO production consumer yet (affinityMask / Android
// nice applier are prototype+test only), so setting it is a no-op.
// Load order (static audit 2026-12-26): LeafConfig.loadConfig() runs
// in Main before Bootstrap (upstream minecraft-patch 0004) and
// ConfigModules.initModules() calls onLoaded() for every module
// under org.dreeam.leaf.config.modules, so these statics are set
// long before FoliaAsyncScheduler's field initializer builds the
// executor (upstream paper-patch 0027) -- the same assumption
// upstream makes reading VirtualThreadSupport in ExecutorFactory.
// Exact scheduler construction site is Paper-side (not in this
// tree), so the "ThreadTweak effective" boot log stays the proof.
// Pool core size is read ONCE at that build (no setCorePoolSize
// anywhere): changing enabled/workers needs a restart; a config
// reload only affects priority of threads created afterwards.
// Benchmark-gated on Kirin 710 MSPT p95 before any default-on;
// est. TPS +0-5%, can hurt. See SCALABLELUX-NOISIUM-THREADTWEAK.md.
public class ThreadTweak extends ConfigModules {

    public String getBasePath() {
        return EnumConfigCategory.PERF.getBaseKeyName() + ".thread-tweak";
    }

    public static boolean enabled = false;
    public static int workers = 0;
    public static boolean androidPriorities = false;
    public static int bigCores = 0; // 0 = unknown topology; no consumer yet

    @Override
    public void onLoaded() {
        config.addCommentRegionBased(getBasePath(), """
                ThreadTweak scheduling (Patatas Leaf).
                Default off = stock Folia async pool. enabled=true sizes
                that pool to cores-1 (or workers, clamped to cores);
                android-priorities additionally lowers its thread
                priority. Virtual threads bypass both. big-cores is
                not consumed yet (no-op). Pool size is read once at
                startup: restart to apply enabled/workers changes
                (reload only affects new threads' priority).
                Benchmark before enabling.""",
            """
                ThreadTweak 调度 (Patatas Leaf)。
                默认关闭=原版 Folia 异步线程池。enabled=true 时池大小为
                cores-1(或 workers,上限为 cores);android-priorities
                还会降低其线程优先级。虚拟线程会绕过两者。big-cores
                尚未接入(无效果)。池大小仅在启动时读取一次:修改
                enabled/workers 需重启(重载仅影响新线程的优先级)。
                启用前请先做基准测试。""");
        enabled = config.getBoolean(getBasePath() + ".enabled", enabled);
        workers = config.getInt(getBasePath() + ".workers", workers);
        // Numeric guard: negative/huge YAML values fall back to
        // 0 = policy default, never size a pool from them.
        if (workers < 0 || workers > 64) workers = 0;
        androidPriorities = config.getBoolean(getBasePath() + ".android-priorities", androidPriorities);
        bigCores = config.getInt(getBasePath() + ".big-cores", bigCores);
        if (bigCores < 0 || bigCores > 64) bigCores = 0;
    }
}
