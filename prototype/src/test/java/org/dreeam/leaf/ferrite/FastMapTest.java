// Plain-main unit test (no JUnit dependency) so CI can run it with
// just javac/java before the full Leaf/paperweight build exists.
// Run: javac -d out $(find prototype/src -name '*.java') &&
//      java -cp out org.dreeam.leaf.ferrite.FastMapTest
// Index math + memory estimate + config parse are mirror-checked in
// scripts/mirror_test.py for VMs without a JDK; keep both in sync.
package org.dreeam.leaf.ferrite;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;

public final class FastMapTest {
    private static int checks = 0;

    public static void main(String[] args) {
        testSingleProperty();
        testMultiProperty();
        testNoProperties();
        testInvalid();
        testBuilder();
        testPropertyValueHelpers();
        testCoordsRoundTripExhaustive();
        testLargeMap();
        testOverflow();
        testMemoryEstimate();
        testDefensiveCopies();
        testConfigParse();
        System.out.println("FastMapTest OK (" + checks + " checks)");
    }

    private static void testSingleProperty() {
        // e.g. facing: 4 values
        String[] states = {"north", "east", "south", "west"};
        FastMap<String> map = FastMap.of(states, new int[]{4});
        map.validateComplete();
        eq("east", map.neighbour(0, 0, 1));
        eq("north", map.neighbour(3, 0, 0));
        eqInt(2, map.coord(2, 0));
        eqInt(4, map.sizeOf(0));
        eqInt(1, map.strideOf(0));
    }

    private static void testMultiProperty() {
        // e.g. facing(4) x powered(2) x waterlogged(2) = 16 states
        int[] sizes = {4, 2, 2};
        String[] states = new String[FastMap.totalStates(sizes)];
        for (int f = 0; f < 4; f++)
            for (int p = 0; p < 2; p++)
                for (int w = 0; w < 2; w++)
                    states[FastMap.indexOf(new int[]{f, p, w}, sizes)] =
                        "f" + f + "p" + p + "w" + w;
        FastMap<String> map = FastMap.of(states, sizes);
        map.validateComplete();
        int idx = FastMap.indexOf(new int[]{1, 0, 1}, sizes);
        eq("f1p0w1", map.get(idx));
        eq("f1p0w1", map.get(new int[]{1, 0, 1}));
        eq("f3p0w1", map.neighbour(idx, 0, 3)); // change facing only
        eq("f1p1w1", map.neighbour(idx, 1, 1)); // change powered only
        eq("f1p0w0", map.neighbour(idx, 2, 0)); // change waterlogged only
        // neighbour of neighbour returns original, all combos
        for (int i = 0; i < map.size(); i++)
            for (int prop = 0; prop < 3; prop++)
                for (int v = 0; v < sizes[prop]; v++) {
                    int n = map.neighbourIndex(i, prop, v);
                    eqInt(i, map.neighbourIndex(n, prop, map.coord(i, prop)));
                }
        // strides: mixed radix, property 0 fastest
        check(Arrays.equals(new int[]{1, 4, 8}, map.strides()), "strides");
        check(Arrays.equals(sizes, map.sizes()), "sizes");
    }

    private static void testNoProperties() {
        FastMap<String> map = FastMap.of(new String[]{"only"}, new int[]{});
        map.validateComplete();
        eqInt(1, map.size());
        eqInt(0, map.properties());
        eq("only", map.get(0));
        eqInt(0, map.indexOf(new int[]{}));
        check(map.coordsOf(0).length == 0, "empty coords");
        FastMap<String> built = FastMap.<String>builder(new int[]{})
            .put(new int[]{}, "only").build();
        eq("only", built.get(0));
    }

    private static void testInvalid() {
        expectThrow(() -> FastMap.of(new String[]{"a"}, new int[]{2}));
        expectThrow(() -> FastMap.of(new String[]{"a", "b"}, new int[]{0}));
        expectThrow(() -> FastMap.of(new String[]{"a", "b"}, new int[]{-1}));
        expectThrow(() -> FastMap.of(null, new int[]{2}));
        expectThrow(() -> FastMap.of(new String[]{"a"}, null));
        FastMap<String> map = FastMap.of(new String[]{"a", "b"}, new int[]{2});
        expectThrow(() -> map.neighbour(0, 0, 2));
        expectThrow(() -> map.neighbour(0, 0, -1));
        expectThrow(() -> map.neighbour(0, 1, 0));
        expectThrow(() -> map.neighbour(2, 0, 0));   // index out of range
        expectThrow(() -> map.neighbour(-1, 0, 0));
        expectThrow(() -> map.get(2));
        expectThrow(() -> map.coord(0, 5));
        expectThrow(() -> map.indexOf(new int[]{0, 0})); // wrong arity
        expectThrow(() -> map.indexOf(new int[]{2}));    // coord out of range
        expectThrow(() -> FastMap.indexOf(new int[]{0}, new int[]{2, 2}));
        expectThrow(() -> FastMap.coordsOf(4, new int[]{2, 2}));
        expectThrow(() -> FastMap.of(new String[]{"a", null}, new int[]{2})
            .validateComplete());
        expectThrow(() -> FastMap.of(new String[]{"a", null}, new int[]{2})
            .validateNoHoles());
    }

    private static void testBuilder() {
        int[] sizes = {3, 2};
        FastMap.Builder<String> builder = FastMap.builder(sizes);
        eqInt(6, builder.size());
        eqInt(6, builder.missingCount());
        check(!builder.isComplete(), "not complete yet");
        // fill in scrambled order, like StateDefinition iteration may
        int[][] order = {{2, 1}, {0, 0}, {1, 1}, {2, 0}, {0, 1}, {1, 0}};
        for (int[] coords : order) {
            builder.put(coords, "s" + coords[0] + "_" + coords[1]);
        }
        check(builder.isComplete(), "complete");
        eqInt(-1, builder.firstMissingIndex());
        FastMap<String> map = builder.build();
        map.validateComplete();
        eq("s2_1", map.get(new int[]{2, 1}));
        eq("s0_1", map.neighbour(map.indexOf(new int[]{2, 1}), 0, 0));

        // duplicate slot is a mapping bug: must fail loud
        FastMap.Builder<String> dup = FastMap.builder(new int[]{2});
        dup.put(0, "a");
        expectThrow(() -> dup.put(0, "b"));
        expectThrow(() -> dup.put(new int[]{0}, "b"));
        expectThrow(() -> dup.put(1, null));
        expectThrow(() -> dup.put(5, "x"));
        // incomplete build fails and reports the hole
        eqInt(1, dup.firstMissingIndex());
        expectThrow(dup::build);
    }

    private static void testPropertyValueHelpers() {
        List<String> facing = List.of("north", "east", "south", "west");
        List<Boolean> powered = List.of(false, true);
        List<List<?>> possible = List.of(facing, powered);
        check(Arrays.equals(new int[]{4, 2}, FastMap.sizesOf(possible)), "sizesOf");
        eqInt(2, FastMap.valueIndex(facing, "south"));
        eqInt(1, FastMap.valueIndex(powered, true));
        expectThrow(() -> FastMap.valueIndex(facing, "up"));
        expectThrow(() -> FastMap.sizesOf(List.of(List.of())));
        int[] coords = FastMap.coordsForValues(possible, List.of("west", true));
        check(Arrays.equals(new int[]{3, 1}, coords), "coordsForValues");
        expectThrow(() -> FastMap.coordsForValues(possible, List.of("west")));
        expectThrow(() -> FastMap.coordsForValues(possible, List.of("west", "yes")));

        // end-to-end glue as the StateDefinition patch will use it
        FastMap.Builder<String> builder = FastMap.builder(FastMap.sizesOf(possible));
        for (String f : facing)
            for (Boolean p : powered)
                builder.put(FastMap.coordsForValues(possible, List.of(f, p)), f + "/" + p);
        FastMap<String> map = builder.build();
        int idx = map.indexOf(FastMap.coordsForValues(possible, List.of("east", false)));
        eq("south/false", map.neighbour(idx, 0, FastMap.valueIndex(facing, "south")));
        eq("east/true", map.neighbour(idx, 1, FastMap.valueIndex(powered, true)));
    }

    private static void testCoordsRoundTripExhaustive() {
        int[] sizes = {5, 3, 7, 2}; // 210 states, asymmetric radices
        FastMap<Integer> map = identityMap(sizes);
        map.validateComplete();
        for (int i = 0; i < map.size(); i++) {
            int[] coords = map.coordsOf(i);
            eqInt(i, map.indexOf(coords));
            eqInt(i, FastMap.indexOf(coords, sizes));
            check(Arrays.equals(coords, FastMap.coordsOf(i, sizes)), "static coordsOf");
            for (int p = 0; p < sizes.length; p++) {
                eqInt(coords[p], map.coord(i, p));
            }
        }
        // changing one coord changes only that coord
        for (int i = 0; i < map.size(); i += 17) {
            for (int p = 0; p < sizes.length; p++) {
                int v = (map.coord(i, p) + 1) % sizes[p];
                int[] nCoords = map.coordsOf(map.neighbourIndex(i, p, v));
                for (int q = 0; q < sizes.length; q++) {
                    eqInt(q == p ? v : map.coord(i, q), nCoords[q]);
                }
            }
        }
    }

    private static void testLargeMap() {
        int[] sizes = {64, 64, 64}; // 262144 states, bigger than any vanilla block
        FastMap<Integer> map = identityMap(sizes);
        eqInt(262144, map.size());
        map.validateNoHoles();
        // deterministic LCG sample of neighbour round-trips (validateComplete
        // on this size is O(states*sum(sizes)) ~ 50M ops: fine in CI, but
        // keep the plain-main run snappy with a sample + full coords check)
        long rng = 0x2545F4914F6CDD1DL;
        for (int iter = 0; iter < 20000; iter++) {
            rng = rng * 6364136223846793005L + 1442695040888963407L;
            int i = (int) ((rng >>> 33) % map.size());
            int p = (int) ((rng >>> 17) % sizes.length);
            int v = (int) ((rng >>> 9) % sizes[p]);
            int n = map.neighbourIndex(i, p, v);
            eqInt(i, map.neighbourIndex(n, p, map.coord(i, p)));
            eqInt(v, map.coord(n, p));
            eqInt(n, map.get(n)); // identity map: state == its index
        }
        for (int i = 0; i < map.size(); i += 997) {
            eqInt(i, map.indexOf(map.coordsOf(i)));
        }
        // a million-state shape: 16^5
        FastMap<Integer> big = identityMap(new int[]{16, 16, 16, 16, 16});
        eqInt(1048576, big.size());
        big.validateNoHoles();
        eqInt(big.size() - 1, big.indexOf(new int[]{15, 15, 15, 15, 15}));
        eqInt(0, big.neighbourIndex(big.size() - 1, 4, 0)
            - FastMap.indexOf(new int[]{15, 15, 15, 15, 0}, new int[]{16, 16, 16, 16, 16}));
    }

    private static void testOverflow() {
        // product overflows int: must throw, never wrap to a small map
        expectThrow(() -> FastMap.totalStates(new int[]{65536, 65536}));
        expectThrow(() -> FastMap.totalStates(new int[]{Integer.MAX_VALUE, 2}));
        expectThrow(() -> FastMap.stridesFor(new int[]{65536, 65536}));
        expectThrow(() -> FastMap.builder(new int[]{100000, 100000}));
        expectThrow(() -> FastMap.indexOf(new int[]{0, 0}, new int[]{65536, 65536}));
        // just under the limit still computes (no allocation of this size)
        eqInt(1 << 30, FastMap.totalStates(new int[]{1 << 15, 1 << 15}));
        check(Arrays.equals(new int[]{1, 1 << 15},
            FastMap.stridesFor(new int[]{1 << 15, 1 << 15})), "large strides");
    }

    private static void testMemoryEstimate() {
        // exact formula values, mirrored in scripts/mirror_test.py
        // sizes {4,2,2}: 32 + align8(16+4*16)=80 + 2*align8(16+4*3)=64 -> 176
        eqLong(176, FastMap.estimatedBytesFor(new int[]{4, 2, 2}));
        // no properties: 32 + align8(16+4)=24 + 2*align8(16)=32 -> 88
        eqLong(88, FastMap.estimatedBytesFor(new int[]{}));
        // grows with states, and per-state cost tends to one ref (4 bytes)
        long small = FastMap.estimatedBytesFor(new int[]{16, 16});
        long large = FastMap.estimatedBytesFor(new int[]{64, 64, 64});
        check(large > small, "estimate grows");
        double perState = (double) large / 262144;
        check(perState > 4.0 && perState < 4.1, "per-state ~4 bytes: " + perState);
        // direction: FastMap beats vanilla neighbour tables for real blocks,
        // and the estimated saving grows with property count
        int[] block = {4, 2, 2, 3}; // 48 states
        check(FastMap.estimatedBytesFor(block)
            < FastMap.vanillaNeighbourTableBytesEstimate(block), "fastmap smaller");
        FastMap<Integer> map = identityMap(block);
        check(map.estimatedSavedBytes() > 0, "positive saving estimate");
        eqLong(FastMap.estimatedBytesFor(block), map.estimatedBytes());
        // sanity: vanilla estimate scales with sum(sizes) per state
        check(FastMap.vanillaNeighbourTableBytesEstimate(new int[]{8, 8})
            > FastMap.vanillaNeighbourTableBytesEstimate(new int[]{8}),
            "vanilla grows with entries");
    }

    private static void testDefensiveCopies() {
        String[] states = {"a", "b"};
        int[] sizes = {2};
        FastMap<String> map = FastMap.of(states, sizes);
        states[0] = "mutated";
        sizes[0] = 99;
        eq("a", map.get(0));
        eqInt(2, map.sizeOf(0));
        int[] leaked = map.sizes();
        leaked[0] = 99;
        eqInt(2, map.sizeOf(0));
        // Builder path: mutating the builder's internal array after
        // build() (reflection, retained reference) must not reach
        // the built map shared across chunk threads.
        FastMap.Builder<String> builder = FastMap.builder(new int[]{2});
        builder.put(0, "a");
        builder.put(1, "b");
        FastMap<String> built = builder.build();
        try {
            java.lang.reflect.Field f =
                FastMap.Builder.class.getDeclaredField("states");
            f.setAccessible(true);
            ((Object[]) f.get(builder))[0] = "mutated";
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
        eq("a", built.get(0));
    }

    private static void testConfigParse() {
        for (String token : new String[]{"true", "TRUE", " True ", "yes", "on", "1"}) {
            check(FerriteConfig.parse(token), "parse true: " + token);
        }
        for (String token : new String[]{"false", "FALSE", " no ", "off", "0"}) {
            check(!FerriteConfig.parse(token), "parse false: " + token);
        }
        expectThrow(() -> FerriteConfig.parse("maybe"));
        expectThrow(() -> FerriteConfig.parse(""));
        expectThrow(() -> FerriteConfig.parse(null));
        // boot path never crashes on a typo, falls back to default (off)
        check(!FerriteConfig.parseOrDefault(null, false), "null -> fallback");
        check(!FerriteConfig.parseOrDefault("  ", false), "blank -> fallback");
        check(!FerriteConfig.parseOrDefault("ture", false), "typo -> fallback");
        check(FerriteConfig.parseOrDefault("ture", true), "typo -> fallback true");
        check(FerriteConfig.parseOrDefault("on", false), "on parses");

        eq("performance.ferrite-fastmap", FerriteConfig.KEY);
        check(!FerriteConfig.DEFAULT_ENABLED, "default off");
        FerriteConfig.resetForTests();
        check(!FerriteConfig.fastMapEnabled(), "reset to off");
        Map<String, String> config = new HashMap<>();
        check(!FerriteConfig.applyFromMap(config), "missing key not applied");
        config.put(FerriteConfig.KEY, "yes");
        check(FerriteConfig.applyFromMap(config), "key applied");
        check(FerriteConfig.fastMapEnabled(), "enabled via map");
        Properties props = new Properties();
        props.setProperty(FerriteConfig.KEY, "off");
        check(FerriteConfig.applyFromProperties(props), "props applied");
        check(!FerriteConfig.fastMapEnabled(), "disabled via properties");
        check(FerriteConfig.bootLogLine(true).contains("on"), "boot line on");
        check(FerriteConfig.bootLogLine(false).contains("off"), "boot line off");
        FerriteConfig.resetForTests();
    }

    private static FastMap<Integer> identityMap(int[] sizes) {
        FastMap.Builder<Integer> builder = FastMap.builder(sizes);
        for (int i = 0; i < builder.size(); i++) {
            builder.put(i, i);
        }
        return builder.build();
    }

    private static void check(boolean condition, String label) {
        checks++;
        if (!condition) throw new AssertionError("check failed: " + label);
    }

    private static void eq(Object expected, Object actual) {
        checks++;
        if (!expected.equals(actual)) throw new AssertionError(expected + " != " + actual);
    }

    private static void eqInt(int expected, int actual) {
        checks++;
        if (expected != actual) throw new AssertionError(expected + " != " + actual);
    }

    private static void eqLong(long expected, long actual) {
        checks++;
        if (expected != actual) throw new AssertionError(expected + " != " + actual);
    }

    private static void expectThrow(Runnable r) {
        checks++;
        try {
            r.run();
        } catch (RuntimeException expected) {
            return;
        }
        throw new AssertionError("expected exception");
    }
}
