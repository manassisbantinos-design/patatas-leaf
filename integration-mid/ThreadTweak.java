package org.dreeam.leaf.config.modules.opt;

import org.bukkit.configuration.file.YamlConfiguration;
import org.dreeam.leaf.config.ConfigCategory;
import org.dreeam.leaf.config.ConfigModule;
import org.dreeam.leaf.config.annotations.ConfigInfo;

// Patatas Leaf: ThreadTweak scheduling config (mid config API, Leaf 26.2:
// ConfigModule + @ConfigInfo(category,name) + onLoaded(YamlConfiguration);
// integration-new/ is 26.3 annotations, integration/ old ConfigModules <=26.1.2). Default off =
// stock Leaf. Wired via apply-core-wiring into ExecutorFactory where present (optional pre-1.21.11). Pool size read once at startup: restart to apply enabled/workers. big-cores has no consumer yet (no-op).
@ConfigInfo(category = ConfigCategory.OPTIMIZATIONS, name = "thread-tweak")
public class ThreadTweak extends ConfigModule {

    public static boolean enabled = false;

    public static int workers = 0;

    public static boolean androidPriorities = false;

    public static int bigCores = 0; // 0 = unknown topology; no consumer yet


    @Override
    public void onLoaded(YamlConfiguration config) {
        enabled = getBoolean(config, "enabled", enabled,
            "ThreadTweak scheduling (Patatas Leaf). Default off = stock Folia async pool. enabled=true sizes that pool to cores-1 (or workers, clamped to cores); android-priorities additionally lowers its thread priority. Virtual threads bypass both. big-cores is not consumed yet (no-op). Restart to apply enabled/workers changes. Benchmark before enabling.");
        workers = getInt(config, "workers", workers);
        androidPriorities = getBoolean(config, "android-priorities", androidPriorities);
        bigCores = getInt(config, "big-cores", bigCores);
        // Numeric guard: negative/huge YAML values fall back to
        // 0 = policy default, never size a pool from them.
        if (workers < 0 || workers > 64) workers = 0;
        if (bigCores < 0 || bigCores > 64) bigCores = 0;
    }
}
