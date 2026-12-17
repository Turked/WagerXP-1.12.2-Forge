package com.mechgaming.wagerxp;

import java.util.*;
import org.junit.Test;
import static com.mechgaming.wagerxp.BracketPacket.*;
import static org.junit.Assert.*;

public class PoolTest {
    private static final UUID A = new UUID(0, 1), B = new UUID(0, 2), C = new UUID(0, 3);

    @org.junit.Rule public org.junit.rules.TemporaryFolder world = new org.junit.rules.TemporaryFolder();

    @Test public void restartPreservesOwnerAndLockAndNeverRepaysSettledMatch() throws Exception {
        java.nio.file.Path path = world.getRoot().toPath();
        BracketStore store = new BracketStore(path);
        Tournament t = event();
        assertTrue(t.assignOwner(A));
        t.matches.get(0).put(B, 0, 3);
        t.matches.get(0).put(C, 1, 5);
        store.publish(t);
        assertFalse(store.manage(B, t, BEGIN, 0, 0));
        assertTrue(store.manage(A, t, BEGIN, 0, 0));
        long deadline = t.matches.get(0).lockAt;
        store = new BracketStore(path);
        t = store.tournaments.get("Pool");
        Tournament.Match m = t.matches.get(0);
        assertEquals(deadline, m.lockAt);
        assertFalse(store.manage(A, t, WIN, 0, 1));
        assertTrue(store.lock(t, m, deadline));
        assertFalse(store.lock(t, m, deadline));
        for (int action : new int[]{VOID, CANCEL_ALL, WIN}) assertFalse(store.manage(B, t, action, 0, 1));
        assertTrue(store.manage(A, t, WIN, 0, 0));
        store = new BracketStore(path);
        t = store.tournaments.get("Pool");
        assertTrue(t.ended());
        assertFalse(store.manage(A, t, WIN, 0, 0));
        assertFalse(store.manage(A, t, VOID, 0, 0));
        try (java.io.InputStream in = java.nio.file.Files.newInputStream(path.resolve("wagerxp-brackets.dat"))) {
            net.minecraft.nbt.NBTTagList due = net.minecraft.nbt.CompressedStreamTools.readCompressed(in)
                    .getTagList("due", 10);
            assertEquals(1, due.tagCount());
            assertEquals(B, due.getCompoundTagAt(0).getUniqueId("id"));
            assertEquals(8, due.getCompoundTagAt(0).getInteger("xp"));
        }
    }

    private Tournament event() {
        return new Tournament("Pool", Arrays.asList("Alice", "Bob"), false);
    }

    private Map<UUID, Integer> finish(Tournament t, int side) {
        Map<UUID, Integer> paid = new HashMap<>();
        Tournament.Match m = t.matches.get(0);
        assertTrue(t.manage(BEGIN, 0, 0, null));
        assertTrue(m.lock(m.lockAt));
        assertTrue(t.manage(WIN, 0, side, (id, xp) -> assertNull(paid.put(id, xp))));
        assertFalse(t.manage(WIN, 0, side, (id, xp) -> fail()));
        assertEquals(m.total(), paid.values().stream().mapToLong(Integer::longValue).sum());
        return paid;
    }

    @Test public void onlyOwnSideCanBePulledUntilExactPersistedDeadline() {
        Tournament t = event();
        Tournament.Match m = t.matches.get(0);
        m.put(A, 0, 11);
        m.put(A, 1, 8);
        long start = System.currentTimeMillis();
        assertTrue(t.manage(BEGIN, 0, 0, null));
        long end = m.lockAt;
        assertTrue(end >= start + 10000 && end <= System.currentTimeMillis() + 10000);
        assertFalse(t.manage(BEGIN, 0, 0, null));
        assertFalse(t.manage(WIN, 0, 0, null));
        t = Tournament.read(t.write(null));
        m = t.matches.get(0);
        assertEquals(end, m.lockAt);
        assertFalse(m.lock(end - 1));
        assertEquals(0, m.pull(B, 0, end - 1));
        assertEquals(0, m.pull(A, 2, end - 1));
        assertEquals(11, m.pull(A, 0, end - 1));
        assertEquals(0, m.pull(A, 0, end - 1));
        assertTrue(m.accepts(A, 0, 2));
        m.put(A, 0, 2);
        assertArrayEquals(new int[]{2,8}, m.pool);
        assertFalse(m.bettingOpen(end));
        assertEquals(0, m.pull(A, 1, end));
        assertTrue(m.lock(end));
        assertFalse(m.lock(end + 1));
        assertFalse(m.accepts(C, 0, 1));
        assertEquals(0, m.pull(A, 0, end + 10));
        assertTrue(t.manage(WIN, 0, 0, (id, xp) -> assertEquals(10, xp.intValue())));
    }

    @Test public void expiredDeadlineClosesBeforeTickAndVoidClearsIt() {
        Tournament t = event();
        Tournament.Match m = t.matches.get(0);
        m.put(A, 0, 12);
        m.lockAt = 1;
        assertFalse(m.accepts(B, 1, 10));
        assertEquals(0, m.pull(A, 0, System.currentTimeMillis()));
        assertTrue(t.manage(VOID, 0, 0, (id, xp) -> assertEquals(12, xp.intValue())));
        assertFalse(m.lock(Long.MAX_VALUE));
        assertFalse(m.countingDown());
        assertTrue(m.accepts(A, 0, 1));
    }

    @Test public void previewReflectsPullAndLargestRemainderIncludingTwoSidedBettor() {
        Tournament t = event();
        Tournament.Match m = t.matches.get(0);
        m.put(A, 0, 11);
        m.put(B, 0, 4);
        m.put(B, 1, 5);
        assertEquals(15, Tournament.read(t.write(A)).matches.get(0).estimate(0, 0));
        assertEquals(11, m.pull(A, 0, 0));
        m.put(A, 0, 2);
        assertEquals(4, Tournament.read(t.write(A)).matches.get(0).estimate(0, 0));
        assertEquals(7, Tournament.read(t.write(B)).matches.get(0).estimate(0, 0));
        Map<UUID, Integer> paid = finish(t, 0);
        assertEquals(4, paid.get(A).intValue());
        assertEquals(7, paid.get(B).intValue());
        Tournament saved = Tournament.read(t.write(null));
        assertEquals(4, Tournament.read(saved.write(A)).matches.get(0).estimate(0, 0));
    }

    @Test public void tiesAreDeterministicAndNoWinningStakeRefundsAll() {
        for (boolean reversed : new boolean[]{true,false}) {
            Tournament t = event();
            Tournament.Match m = t.matches.get(0);
            m.put(reversed ? B : A, 0, 1);
            m.put(reversed ? A : B, 0, 1);
            m.put(C, 1, 1);
            assertEquals(2, finish(t, 0).get(A).intValue());
        }
        assertTrue(finish(event(), 1).isEmpty());
        for (int side = 0; side < 2; side++) {
            Tournament t = event();
            t.matches.get(0).put(A, 1, 8);
            t.matches.get(0).put(B, 1, 11);
            Map<UUID,Integer> paid = finish(t, side);
            assertEquals(8, paid.get(A).intValue());
            assertEquals(11, paid.get(B).intValue());
        }
    }

    @Test public void randomPoolsPreserveAllXpAndPayWithinOnePoint() {
        Random r = new Random(715);
        for (int n = 0; n < 500; n++) {
            Tournament t = event();
            Tournament.Match m = t.matches.get(0);
            for (int i = 0; i < 20; i++) {
                UUID id = new UUID(1, i);
                m.put(id, i % 2, 1 + r.nextInt(50000000));
                if (r.nextBoolean()) m.put(id, 1 - i % 2, 1 + r.nextInt(50000000));
            }
            int win = n % 2;
            Map<UUID,Integer> paid = finish(t, win);
            m.bets.forEach((id, stakes) -> {
                long numerator = (long) stakes[win] * m.total();
                long actual = (long) paid.getOrDefault(id, 0) * m.pool[win];
                assertTrue(Math.abs(numerator - actual) < m.pool[win]);
            });
        }
    }
}
