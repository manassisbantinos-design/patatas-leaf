package org.dreeam.leaf.config.modules.opt;

import org.dreeam.leaf.config.ConfigModules;
import org.dreeam.leaf.config.EnumConfigCategory;
import org.dreeam.leaf.alltheleaks.LeakGuardConfig;

// Patatas Leaf: AllTheLeaks (MIT upstream) vanilla-common guard.
// Auto-discovered by LeafConfig scan. Default off. Mod/Forge fixes
// n/a on Leaf. PARTIALLY wired in CI (scripts/apply-core-wiring.py):
// enabled=true only caps the NodeEvaluatorCache return pool
// (LeakGuardWiring.keepPooled). Clear-on-unload hooks and the soak
// sampler exist in prototype+tests only -- no production caller yet,
// so enabling does NOT clear caches on unload or detect leaks.
public class AllTheLeaksGuard extends ConfigModules {
    public String getBasePath() {
        return EnumConfigCategory.PERF.getBaseKeyName() + ".alltheleaks";
    }
    public static boolean enabled = false;
    @Override
    public void onLoaded() {
        config.addCommentRegionBased(getBasePath(), """
                AllTheLeaks guard (Patatas Leaf). Default off.
                enabled=true currently only caps the NodeEvaluator
                return pool; clear-on-unload and soak leak detection
                are not wired yet. Benchmark/soak before enabling.""",
            """
                AllTheLeaks 守护 (Patatas Leaf)。默认关闭。
                enabled=true 目前仅限制 NodeEvaluator 返回池大小;
                卸载清理与浸泡泄漏检测尚未接入。启用前请先测试.""");
        enabled = config.getBoolean(getBasePath() + ".enabled", enabled);
        LeakGuardConfig.setEnabled(enabled);
    }
}
