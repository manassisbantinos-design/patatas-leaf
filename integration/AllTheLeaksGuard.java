package org.dreeam.leaf.config.modules.opt;

import org.dreeam.leaf.config.ConfigModules;
import org.dreeam.leaf.config.EnumConfigCategory;
import org.dreeam.leaf.alltheleaks.LeakGuardConfig;

// Patatas Leaf: AllTheLeaks (MIT upstream) vanilla-common guard.
// Auto-discovered by LeafConfig scan. Default off. Mod/Forge fixes
// n/a on Leaf; bounded-cache/clear-on-unload wiring gated by 24h soak.
public class AllTheLeaksGuard extends ConfigModules {
    public String getBasePath() {
        return EnumConfigCategory.PERF.getBaseKeyName() + ".alltheleaks";
    }
    public static boolean enabled = false;
    @Override
    public void onLoaded() {
        config.addCommentRegionBased(getBasePath(), """
                AllTheLeaks guard (Patatas Leaf): bounded caches,
                clear on world unload, soak leak detection.
                Default off until 24h soak proves growth.""",
            """
                AllTheLeaks 守护 (Patatas Leaf)。
                默认关闭，24小时浸泡测试证明增长后再开启.""");
        enabled = config.getBoolean(getBasePath() + ".enabled", enabled);
        LeakGuardConfig.setEnabled(enabled);
    }
}
