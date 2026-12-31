package org.dreeam.leaf.config.modules.opt;

import org.dreeam.leaf.config.ConfigCategory;
import org.dreeam.leaf.config.ConfigModule;

// Patatas Leaf: ThreadTweak scheduling config (mid config API, Leaf 26.2:
// abstract ConfigModule + basePath() + globalConfig.getBoolean/getInt;
// integration-new/ is 26.3 annotations, integration/ old ConfigModules <=26.1.2). Default off =
// stock Leaf. Wired via apply-core-wiring into ExecutorFactory where present (optional pre-1.21.11). Pool size read once at startup: restart to apply enabled/workers. big-cores has no consumer yet (no-op).
public class ThreadTweak extends ConfigModule {

    public String basePath() {
        return ConfigCategory.PERF.basePath() + ".thread-tweak";
    }

    public static boolean enabled = false;

    public static int workers = 0;

    public static boolean androidPriorities = false;

    public static int bigCores = 0; // 0 = unknown topology; no consumer yet


    @Override
    public void onLoaded() {
        enabled = globalConfig.getBoolean(basePath() + ".enabled", enabled,
            "ThreadTweak scheduling (Patatas Leaf). Default off = stock Folia async pool. enabled=true sizes that pool to cores-1 (or workers, clamped to cores); android-priorities additionally lowers its thread priority. Virtual threads bypass both. big-cores is not consumed yet (no-op). Restart to apply enabled/workers changes. Benchmark before enabling.");
        workers = globalConfig.getInt(basePath() + ".workers", workers);
        androidPriorities = globalConfig.getBoolean(basePath() + ".android-priorities", androidPriorities);
        bigCores = globalConfig.getInt(basePath() + ".big-cores", bigCores);
        // Numeric guard: negative/huge YAML values fall back to
        // 0 = policy default, never size a pool from them.
        if (workers < 0 || workers > 64) workers = 0;
        if (bigCores < 0 || bigCores > 64) bigCores = 0;
    }
}
