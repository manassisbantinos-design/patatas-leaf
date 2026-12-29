// Patatas Leaf — ThreadTweak (MIT) sizing logic, WIRED in CI via
// scripts/apply-core-wiring.py into ExecutorFactory
// .buildFoliaAsyncSchedulerExecutor (pool core = workers(cores,
// configured) only when performance.thread-tweak.enabled=true;
// default off = stock max(4, cores/2)). Pure logic, unit-tested,
// benchmark-gated; no gain proven. big-cores stays a no-op (see
// integration/ThreadTweak.java).
package org.dreeam.leaf.threadtweak;

/** Thread-pool sizing for chunk/worldgen workers on small ARM phones. */
public final class ThreadTweakConfig {
    public static final String KEY = "performance.thread-tweak";
    private ThreadTweakConfig() {}

    /** Workers = cores-1 (leave main tick a core), clamped [1, cores]. */
    public static int workers(int cores, int configured) {
        if (cores < 1) throw new IllegalArgumentException("cores<1");
        if (configured > 0) return Math.min(configured, cores);
        return Math.max(1, cores - 1);
    }

    /** Main-thread priority boost only when workers would starve tick. */
    public static boolean boostMainPriority(int cores, int workers) {
        return workers >= cores && cores > 1;
    }
}
