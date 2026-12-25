package org.dreeam.leaf.ferrite;

import java.util.ArrayList;
import java.util.List;

public final class FastMapHooksTest {
    static final class FakeState {
        final int[] coords;
        FastMap<FakeState> map;
        int index = -1;
        FakeState(int... coords) { this.coords = coords; }
        FakeState with(int property, int value) {
            return map.neighbour(index, property, value);
        }
    }

    public static void main(String[] args) {
        // 3 properties: sizes 2 x 3 x 4 = 24 states, shuffled order
        int[] sizes = {2, 3, 4};
        List<FakeState> states = new ArrayList<>();
        for (int c = 3; c >= 0; c--)
            for (int b = 2; b >= 0; b--)
                for (int a = 1; a >= 0; a--)
                    states.add(new FakeState(a, b, c));
        FastMapHooks.initialize(states, sizes,
            (s, p) -> s.coords[p],
            (s, map, index) -> { s.map = map; s.index = index; });
        for (FakeState s : states) {
            if (s.map.get(s.index) != s) throw new AssertionError("index");
            for (int p = 0; p < sizes.length; p++) {
                for (int v = 0; v < sizes[p]; v++) {
                    FakeState n = s.with(p, v);
                    if (n.coords[p] != v) throw new AssertionError("neighbour coord");
                    for (int q = 0; q < sizes.length; q++) {
                        if (q != p && n.coords[q] != s.coords[q])
                            throw new AssertionError("neighbour side-effect");
                    }
                    if (n.with(p, s.coords[p]) != s)
                        throw new AssertionError("round-trip");
                }
            }
        }
        // singleton: 0 properties
        FakeState single = new FakeState();
        FastMapHooks.initialize(List.of(single), new int[0],
            (s, p) -> { throw new AssertionError("no properties"); },
            (s, map, index) -> { s.map = map; s.index = index; });
        if (single.index != 0 || single.map.get(0) != single)
            throw new AssertionError("singleton");
        // duplicate coords must fail loud
        try {
            FastMapHooks.initialize(
                List.of(new FakeState(0), new FakeState(0)), new int[]{2},
                (s, p) -> s.coords[p], (s, m, i) -> {});
            throw new AssertionError("duplicate not rejected");
        } catch (IllegalStateException expected) {
            // ok
        }
        System.out.println("FastMapHooksTest OK");
    }
}
