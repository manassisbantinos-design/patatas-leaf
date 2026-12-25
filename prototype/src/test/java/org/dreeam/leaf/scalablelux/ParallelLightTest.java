package org.dreeam.leaf.scalablelux;
import java.util.*;
import java.util.concurrent.*;
public final class ParallelLightTest {
    public static void main(String[] a) throws Exception {
        // Synthetic grid: each chunk light = f(neighbours) applied via
        // owning lane only; parallel result must equal serial result.
        int n = 32; // 32x32 chunks
        for (int lanesCfg : new int[]{1, 2, 4, 6, 8}) {
            ParallelLightScheduler s = new ParallelLightScheduler(8, lanesCfg);
            // stability + range
            for (int x = -n; x < n; x++) for (int z = -n; z < n; z++) {
                int l = s.laneFor(x, z);
                if (l < 0 || l >= s.lanes()) throw new AssertionError("lane range");
                if (l != s.laneFor(x, z)) throw new AssertionError("lane stable");
                if (!s.owns(l, x, z)) throw new AssertionError("owns");
            }
            byte[][] serial = run(n, null);
            byte[][] parallel = run(n, s);
            for (int i = 0; i < n * n; i++)
                if (!Arrays.equals(serial[i], parallel[i]))
                    throw new AssertionError("serial!=parallel lanes=" + lanesCfg);
        }
        System.out.println("ParallelLightTest OK");
    }
    static byte[][] run(int n, ParallelLightScheduler s) throws Exception {
        byte[][] grid = new byte[n * n][];
        for (int i = 0; i < grid.length; i++) {
            grid[i] = new byte[LightFormatGate.VALUES];
            Arrays.fill(grid[i], (byte) (i & 15));
        }
        // One propagation pass: chunk takes max of self/left neighbour -1.
        // Reads snapshot, writes own chunk only (owning-lane rule).
        byte[][] snap = new byte[grid.length][];
        for (int i = 0; i < grid.length; i++) snap[i] = grid[i].clone();
        List<Runnable> tasks = new ArrayList<>();
        for (int cx = 0; cx < n; cx++) for (int cz = 0; cz < n; cz++) {
            final int x = cx, z = cz;
            tasks.add(() -> {
                int i = z * n + x;
                int left = x > 0 ? snap[i - 1][0] : 0;
                int v = Math.max(snap[i][0], Math.max(0, left - 1));
                Arrays.fill(grid[i], (byte) v);
            });
        }
        if (s == null) { tasks.forEach(Runnable::run); return grid; }
        ExecutorService[] pools = new ExecutorService[s.lanes()];
        for (int i = 0; i < pools.length; i++) pools[i] = Executors.newSingleThreadExecutor();
        List<Future<?>> fut = new ArrayList<>();
        int idx = 0;
        for (int cx = 0; cx < n; cx++) for (int cz = 0; cz < n; cz++)
            fut.add(pools[s.laneFor(cx, cz)].submit(tasks.get(idx++)));
        for (Future<?> f : fut) f.get();
        for (ExecutorService p : pools) p.shutdown();
        return grid;
    }
}
