package org.dreeam.leaf.config.modules.opt;

import org.dreeam.leaf.config.ConfigCategory;
import org.dreeam.leaf.config.ConfigModule;
import org.dreeam.leaf.config.annotations.ConfigClassInfo;
import org.dreeam.leaf.config.annotations.ConfigInfo;

// Patatas Leaf: ThreadTweak scheduling config (new config API, Leaf 26.2+:
// ConfigModule + @ConfigClassInfo/@ConfigInfo; integration/ keeps
// the old ConfigModules API for 26.1.2 and older). Default off =
// stock Leaf. Wired via apply-core-wiring into ExecutorFactory where present (optional pre-1.21.11). Pool size read once at startup: restart to apply enabled/workers. big-cores has no consumer yet (no-op).
@ConfigClassInfo(category = ConfigCategory.PERF, name = "thread-tweak", comments = {
    """ThreadTweak scheduling (Patatas Leaf). Default off = stock Folia async pool. enabled=true sizes that pool to cores-1 (or workers, clamped to cores); android-priorities additionally lowers its thread priority. Virtual threads bypass both. big-cores is not consumed yet (no-op). Restart to apply enabled/workers changes. Benchmark before enabling."""
})
public class ThreadTweak implements ConfigModule {

    @ConfigInfo(name = "enabled")
    public static boolean enabled = false;

    @ConfigInfo(name = "workers")
    public static int workers = 0;

    @ConfigInfo(name = "android-priorities")
    public static boolean androidPriorities = false;

    @ConfigInfo(name = "big-cores")
    public static int bigCores = 0; // 0 = unknown topology; no consumer yet


    @Override
    public void onLoaded() {
        // Numeric guard: negative/huge YAML values fall back to
        // 0 = policy default, never size a pool from them.
        if (workers < 0 || workers > 64) workers = 0;
        if (bigCores < 0 || bigCores > 64) bigCores = 0;
    }
}
