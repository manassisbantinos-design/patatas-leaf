package org.dreeam.leaf.config.modules.opt;

import org.dreeam.leaf.config.ConfigModules;
import org.dreeam.leaf.config.EnumConfigCategory;
import org.dreeam.leaf.modernfix.ModernFixConfig;

// Patatas Leaf: ModernFix (LGPL-3.0-only upstream) server subset
// config. Auto-discovered by LeafConfig package scan. Default off =
// stock Leaf startup/reload (A/B + rollback). NOTE: Done hook IS
// wired in CI (scripts/apply-modernfix-nms.py,
// ModernFixWiring.onServerDone, no-op when off). Drop if <5%.
public class ModernFixSubset extends ConfigModules {

    public String getBasePath() {
        return EnumConfigCategory.PERF.getBaseKeyName() + ".modernfix";
    }

    public static boolean enabled = false;

    @Override
    public void onLoaded() {
        config.addCommentRegionBased(getBasePath(), """
                ModernFix server subset (Patatas Leaf).
                PARTIALLY WIRED: only the Done hook runs; no
                deferrable-task, reload-cache or trim-hook call
                sites yet, so enabled=true is currently
                effectively a no-op. Default off until those
                land and A/B is benchmarked.""",
            """
                ModernFix 服务器子集 (Patatas Leaf)。
                默认关闭，基准测试通过后再开启.""");
        enabled = config.getBoolean(getBasePath() + ".enabled", enabled);
        ModernFixConfig.setEnabled(enabled);
    }
}
