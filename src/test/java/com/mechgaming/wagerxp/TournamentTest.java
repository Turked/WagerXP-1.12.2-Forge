package com.mechgaming.wagerxp;

import java.util.*;
import org.junit.Test;
import static com.mechgaming.wagerxp.BracketPacket.*;
import static org.junit.Assert.*;

public class TournamentTest {
    private static Tournament bracket(int count, boolean doubles) {
        List<String> seeds = new ArrayList<>();
        for (int i = 0; i < count; i++) seeds.add("Player" + i);
        return new Tournament("Test", seeds, doubles);
    }

    @Test public void everyEntrantExceptChampionLosesExactlyOnceOrTwice() {
        Random random = new Random(723);
        for (boolean twice : new boolean[]{false, true}) {
            for (int n = 2; n <= Tournament.LIMIT; n++) {
                Tournament t = bracket(n, twice);
                assertEquals(n % 2, t.matches.subList(0, (n + 1) / 2).stream().filter(m -> m.b == Tournament.BYE).count());
                int[] losses = new int[n];
                for (int i = 0; i < t.matches.size() && !t.ended(); i++) {
                    Tournament.Match m = t.matches.get(i);
                    if (m.done()) continue;
                    assertTrue(m.ready());
                    assertNotEquals(m.a, m.b);
                    assertFalse(t.manage(WIN, i, 0, null));
                    assertTrue(t.manage(BEGIN, i, 0, null));
                    assertTrue(m.lock(m.lockAt));
                    assertFalse(m.accepts(UUID.randomUUID(), 0, 1));
                    int side = random.nextInt(2);
                    losses[side == 0 ? m.b : m.a]++;
                    assertTrue(t.manage(WIN, i, side, (id, xp) -> fail()));
                    assertFalse(t.manage(WIN, i, side, (id, xp) -> fail()));
                    if (i % 4 == 0) t = Tournament.read(t.write(null));
                }
                assertTrue(t.champion >= 0);
                for (int i = 0; i < n; i++) {
                    if (i == t.champion) assertTrue(losses[i] < (twice ? 2 : 1));
                    else assertEquals(twice ? 2 : 1, losses[i]);
                }
            }
        }
    }

    @Test public void viewIsPrivateAndPayoutCannotExceedPool() {
        Tournament t = bracket(3, true);
        UUID a = UUID.randomUUID(), b = UUID.randomUUID(), c = UUID.randomUUID();
        Tournament.Match m = t.matches.get(0);
        assertFalse(m.accepts(a, -1, 10));
        assertFalse(m.accepts(a, 0, 0));
        assertFalse(m.accepts(a, 1, Integer.MIN_VALUE));
        m.put(a, 0, 5);
        assertTrue(m.accepts(a, 1, 1));
        assertFalse(m.accepts(a, 0, 1));
        m.put(b, 0, 4);
        m.put(c, 1, Integer.MAX_VALUE - 9);
        assertFalse(m.accepts(UUID.randomUUID(), 1, 1));
        Tournament.Match visible = Tournament.read(t.write(b)).matches.get(0);
        assertTrue(visible.bets.isEmpty());
        assertEquals(4, visible.mine[0]);
        Map<UUID, Integer> result = new HashMap<>();
        t = Tournament.read(t.write(null));
        assertTrue(t.manage(BEGIN, 0, 0, null));
        assertTrue(t.matches.get(0).lock(Long.MAX_VALUE));
        assertTrue(t.manage(WIN, 0, 0, result::put));
        assertEquals(visible.estimate(0, 0), result.get(b).intValue());
        assertEquals(Integer.MAX_VALUE, result.get(a) + (long) result.get(b));
        assertFalse(result.containsKey(c));
    }

    @Test public void twoSidedWagerSurvivesRollbackAndRestart() {
        UUID id = UUID.randomUUID();
        Tournament t = bracket(5, true);
        Tournament.Match match = t.matches.get(0);
        match.put(id, 1, 7);
        match.put(id, 0, 8);
        match.rollback(id, 0);
        assertArrayEquals(new int[]{0, 7}, match.pool);
        match.put(id, 0, 9);
        t = Tournament.read(t.write(null));
        List<Integer> paid = new ArrayList<>();
        assertTrue(t.manage(BEGIN, 0, 0, null));
        assertTrue(t.matches.get(0).lock(Long.MAX_VALUE));
        assertTrue(t.manage(WIN, 0, 1, (who, xp) -> paid.add(xp)));
        assertEquals(Collections.singletonList(16), paid);
    }

    @Test public void voidRefundsOnceAndReopensWhileCancellationIsFinal() {
        Tournament t = bracket(4, false);
        UUID id = UUID.randomUUID();
        List<Integer> payments = new ArrayList<>();
        t.matches.get(0).put(id, 0, 45);
        t.matches.get(1).put(id, 1, 19);
        assertFalse(t.matches.get(2).accepts(id, 0, 1));
        assertTrue(t.manage(VOID, 0, 0, (who, xp) -> payments.add(xp)));
        assertTrue(t.matches.get(0).accepts(id, 0, 1));
        assertTrue(t.manage(CANCEL_ALL, 0, 0, (who, xp) -> payments.add(xp)));
        assertFalse(t.manage(CANCEL_ALL, 0, 0, (who, xp) -> payments.add(xp)));
        assertEquals(Arrays.asList(45, 19), payments);
    }

    @Test
    public void legacyOwnershipIsAssignedOnlyOnceAndSurvivesSaving() {
        Tournament t = new Tournament("Winter", Arrays.asList("A", "B"), false);
        Tournament legacy = Tournament.read(t.write(null));
        UUID owner = UUID.randomUUID();
        UUID other = UUID.randomUUID();
        assertFalse(legacy.ownedBy(other));
        assertTrue(legacy.assignOwner(owner));
        Tournament restored = Tournament.read(legacy.write(null));
        assertTrue(restored.ownedBy(owner));
        assertFalse(restored.assignOwner(other));
        assertFalse(restored.ownedBy(other));
    }
}
