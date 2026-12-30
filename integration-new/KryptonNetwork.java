package org.dreeam.leaf.config.modules.opt;

import org.dreeam.leaf.config.ConfigCategory;
import org.dreeam.leaf.config.ConfigModule;
import org.dreeam.leaf.config.annotations.ConfigClassInfo;
import org.dreeam.leaf.config.annotations.ConfigInfo;

// Patatas Leaf: Krypton network config (new config API, Leaf 26.2+:
// ConfigModule + @ConfigClassInfo/@ConfigInfo; integration/ keeps
// the old ConfigModules API for 26.1.2 and older). Default off =
// stock Leaf. Handler wired in CI (Connection hook, PLAY only). Join/Bedrock smoke tests gate enabling.
@ConfigClassInfo(category = ConfigCategory.PERF, name = "krypton", comments = {
    """Krypton network flush consolidation (Patatas Leaf). Batches small packets only; compression policy is prototype+tests only, not wired into the handler yet. Default off until A/B benchmarked with players."""
})
public class KryptonNetwork implements ConfigModule {

    @ConfigInfo(name = "enabled")
    public static boolean enabled = false;


    @Override
    public void onLoaded() {
        org.dreeam.leaf.krypton.KryptonConfig.setEnabled(enabled);
    }
}
