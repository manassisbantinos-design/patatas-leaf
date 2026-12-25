package org.dreeam.leaf.config.modules.opt;
import org.dreeam.leaf.config.ConfigModules;
import org.dreeam.leaf.config.EnumConfigCategory;
// Patatas Leaf: ThreadTweak scheduling config (default off = current sizing).
// NOT wired into executors yet. android-priorities: role nice values
// (main -2 .. background 10) via AndroidThreadPriority, benchmark-gated
// on Kirin 710 MSPT p95 before any default-on.
public class ThreadTweak extends ConfigModules {
    public String getBasePath() { return EnumConfigCategory.PERF.getBaseKeyName() + ".thread-tweak"; }
    public static boolean enabled = false;
    public static int workers = 0;
    public static boolean androidPriorities = false;
    public static int bigCores = 0; // 0 = unknown topology, no affinity
    @Override public void onLoaded() {
        enabled = config.getBoolean(getBasePath() + ".enabled", enabled);
        workers = config.getInt(getBasePath() + ".workers", workers);
        androidPriorities = config.getBoolean(getBasePath() + ".android-priorities", androidPriorities);
        bigCores = config.getInt(getBasePath() + ".big-cores", bigCores);
    }
}
