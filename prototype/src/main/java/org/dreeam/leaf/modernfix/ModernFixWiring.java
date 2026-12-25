// Patatas Leaf prototype — ModernFix wiring glue (server subset).
// Pure Java, no NMS imports: Leaf patch calls these three hooks.
// Default off = every hook is a no-op / stock behaviour.
//  1. defer(name, task)      — startup: run after "Done" instead of
//                              during boot when heap <=1GB.
//  2. ReloadCache            — bounded LRU for datapack/reload data,
//                              cap = ModernFixConfig.reloadCacheCapMb.
//  3. trimIfNeeded(free,max) — run registered cache-clear hooks when
//                              free heap <15% (checked on reload +
//                              periodic tick, never per-tick hot path).
package org.dreeam.leaf.modernfix;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class ModernFixWiring {
    private ModernFixWiring() {}

    // ---- 1. deferred startup tasks ----
    private record Deferred(String name, Runnable task) {}
    private static final Deque<Deferred> QUEUE = new ArrayDeque<>();

    /** @return true if deferred (caller skips running it now). */
    public static synchronized boolean defer(String name, Runnable task,
                                             long maxHeapMb) {
        if (!ModernFixConfig.deferStartupTask(
                ModernFixConfig.enabled(), true, maxHeapMb)) return false;
        QUEUE.addLast(new Deferred(name, task));
        return true;
    }

    /** Call once after Done; runs FIFO, one failure never blocks rest. */
    public static synchronized int runDeferred() {
        int ran = 0;
        Deferred d;
        while ((d = QUEUE.pollFirst()) != null) {
            try { d.task().run(); ran++; }
            catch (Throwable t) {
                System.out.println("[PatatasLeaf] ModernFix deferred '"
                    + d.name() + "' failed: " + t);
            }
        }
        return ran;
    }
    public static synchronized int deferredCount() { return QUEUE.size(); }

    // ---- 2. bounded reload cache (LRU, byte-capped) ----
    public static final class ReloadCache<V> {
        private final long capBytes;
        private long bytes;
        private final LinkedHashMap<String, V> map =
            new LinkedHashMap<>(64, 0.75f, true);
        private final Map<String, Long> sizes = new LinkedHashMap<>();

        public ReloadCache(long maxHeapMb) {
            this.capBytes = ModernFixConfig.reloadCacheCapMb(maxHeapMb)
                * 1024L * 1024L;
        }
        public synchronized void put(String key, V value, long sizeBytes) {
            if (sizeBytes > capBytes) return; // oversize: never cache
            Long old = sizes.put(key, sizeBytes);
            bytes += sizeBytes - (old == null ? 0 : old);
            map.put(key, value);
            while (bytes > capBytes && !map.isEmpty()) {
                String eldest = map.keySet().iterator().next();
                map.remove(eldest);
                bytes -= sizes.remove(eldest);
            }
        }
        public synchronized V get(String key) { return map.get(key); }
        public synchronized void clear() { map.clear(); sizes.clear(); bytes = 0; }
        public synchronized long bytes() { return bytes; }
        public long capBytes() { return capBytes; }
        public synchronized int size() { return map.size(); }
    }

    // ---- 3. trim hooks ----
    private static final List<Runnable> TRIM_HOOKS = new ArrayList<>();
    public static synchronized void registerTrimHook(Runnable hook) {
        TRIM_HOOKS.add(hook);
    }
    /** @return true if trim ran. Safe to call on reload / slow tick. */
    public static boolean trimIfNeeded(long freeHeapMb, long maxHeapMb) {
        if (!ModernFixConfig.shouldTrim(
                ModernFixConfig.enabled(), freeHeapMb, maxHeapMb)) return false;
        List<Runnable> hooks;
        synchronized (ModernFixWiring.class) { hooks = new ArrayList<>(TRIM_HOOKS); }
        for (Runnable h : hooks) {
            try { h.run(); } catch (Throwable ignored) { /* never crash tick */ }
        }
        return true;
    }
    public static synchronized void resetForTests() {
        QUEUE.clear(); TRIM_HOOKS.clear();
    }
}
