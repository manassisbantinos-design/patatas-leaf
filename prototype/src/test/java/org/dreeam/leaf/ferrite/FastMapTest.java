// Plain-main unit test (no JUnit dependency) so CI can run it with
// just javac/java before the full Leaf/paperweight build exists.
// Run: javac -d out $(find prototype/src -name '*.java') &&
//      java -cp out org.dreeam.leaf.ferrite.FastMapTest
package org.dreeam.leaf.ferrite;

public final class FastMapTest {
    private static int checks = 0;

    public static void main(String[] args) {
        testSingleProperty();
        testMultiProperty();
        testNoProperties();
        testInvalid();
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
    }

    private static void testNoProperties() {
        FastMap<String> map = FastMap.of(new String[]{"only"}, new int[]{});
        map.validateComplete();
        eqInt(1, map.size());
        eq("only", map.get(0));
    }

    private static void testInvalid() {
        expectThrow(() -> FastMap.of(new String[]{"a"}, new int[]{2}));
        expectThrow(() -> FastMap.of(new String[]{"a", "b"}, new int[]{0}));
        FastMap<String> map = FastMap.of(new String[]{"a", "b"}, new int[]{2});
        expectThrow(() -> map.neighbour(0, 0, 2));
        expectThrow(() -> map.neighbour(0, 1, 0));
        expectThrow(() -> FastMap.of(new String[]{"a", null}, new int[]{2}).validateComplete());
    }

    private static void eq(Object expected, Object actual) {
        checks++;
        if (!expected.equals(actual)) throw new AssertionError(expected + " != " + actual);
    }

    private static void eqInt(int expected, int actual) {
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
