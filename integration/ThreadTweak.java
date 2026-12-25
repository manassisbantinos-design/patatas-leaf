package org.dreeam.leaf.config.modules.opt;
import org.dreeam.leaf.config.ConfigModules;
import org.dreeam.leaf.config.EnumConfigCategory;
// Patatas Leaf: ThreadTweak scheduling config (default off = current sizing).
// NOT wired into executors yet.
public class ThreadTweak extends ConfigModules {
    public String getBasePath() { return EnumConfigCategory.PERF.getBaseKeyName() + ".thread-tweak"; }
    public static boolean enabled = false;
    public static int workers = 0;
    @Override public void onLoaded() {
        enabled = config.getBoolean(getBasePath() + ".enabled", enabled);
        workers = config.getInt(getBasePath() + ".workers", workers);
    }
}
