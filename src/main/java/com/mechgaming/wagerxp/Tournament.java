package com.mechgaming.wagerxp;

import java.util.*;
import java.util.function.BiConsumer;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.nbt.NBTTagString;

/** A deterministic match graph. Only completed matches can feed a later round. */
public final class Tournament {
    public static final int BYE = -1, UNKNOWN = -2, LIMIT = 32;
    public final String name;
    // Old worlds did not record a creator. Only the one-time migration can fill a missing UUID.
    private UUID owner;

    boolean ownedBy(UUID player) { return player != null && player.equals(owner); }

    boolean assignOwner(UUID player) {
        if (owner != null || player == null) return false;
        owner = player;
        return true;
    }
    public final List<String> players;
    public final boolean doubles;
    public final List<Match> matches = new ArrayList<>();
    public int champion = UNKNOWN;
    public boolean cancelled;
    long revision;
    private int grandFinal = -1;

    private final boolean legacy;

    public Tournament(String name, List<String> seeds, boolean doubles) {
        this(name, seeds, doubles, false);
    }

    private Tournament(String name, List<String> seeds, boolean doubles, boolean legacy) {
        if (seeds.size() < 2 || seeds.size() > LIMIT) throw new IllegalArgumentException("Invalid field size");
        this.name = name;
        this.players = new ArrayList<>(seeds);
        this.doubles = doubles;
        this.legacy = legacy;
        if (!legacy) {
            generate();
            advance();
            return;
        }
        // Original save format. Match indices are referenced by outstanding wagers.
        int size = Integer.highestOneBit(seeds.size() - 1) * 2;
        List<Integer> upper = new ArrayList<>(), lower = new ArrayList<>();
        // Spread free passes over distinct pairs, preserving the order in the preview.
        int seed = 0;
        for (int pair = 0; pair < size / 2; pair++) {
            upper.add(seed++);
            upper.add(pair < seeds.size() - size / 2 ? seed++ : BYE);
        }
        int round = 0, lowerRound = 0;
        while (upper.size() > 1) {
            List<Integer> drops = new ArrayList<>();
            String label = !doubles && upper.size() == 2 ? "Final" : (doubles ? "Upper " : "Round ") + (++round);
            upper = pair(upper, label, drops);
            if (!doubles) continue;
            if (lower.isEmpty()) {
                lower = drops;
            } else {
                Collections.reverse(drops);
                List<Integer> merge = new ArrayList<>();
                for (int i = 0; i < drops.size(); i++) {
                    merge.add(lower.get(i));
                    merge.add(drops.get(i));
                }
                lower = pair(merge, "Lower " + (++lowerRound), null);
            }
            if (lower.size() > 1) lower = pair(lower, "Lower " + (++lowerRound), null);
        }
        if (doubles) {
            grandFinal = matches.size();
            matches.add(new Match("Grand final", upper.get(0), lower.get(0)));
            matches.add(new Match("Reset final", upper.get(0), lower.get(0)));
        }
        advance();
    }

    private void generate() {
        List<Integer> upper = new ArrayList<>(), lower = new ArrayList<>();
        for (int i = 0; i < players.size(); i++) upper.add(i);
        int round = 0, consolation = 0;
        while (upper.size() > 1) {
            round++;
            int count = upper.size();
            String title = count == 2 ? "Final" : count <= 4 ? "Semifinals" : "Round " + round;
            List<Integer> losses = new ArrayList<>();
            // Rotate a previous bye away from the next free pass.
            if (round > 1 && count % 2 != 0) Collections.rotate(upper, 1);
            upper = pair(upper, title, losses);
            if (!doubles) continue;
            Collections.reverse(losses);
            List<Integer> field = new ArrayList<>();
            for (int i = 0; i < Math.max(lower.size(), losses.size()); i++) {
                if (i < lower.size()) field.add(lower.get(i));
                if (i < losses.size()) field.add(losses.get(i));
            }
            lower = field;
            // Only real losses enter this side. Reduce to a single challenger
            // after the last undefeated match has contributed its loser.
            while (lower.size() > 1) {
                lower = pair(lower, "Lower " + (++consolation), null);
                if (upper.size() > 1) break;
            }
        }
        if (doubles) {
            grandFinal = matches.size();
            matches.add(new Match("Grand final", upper.get(0), lower.get(0)));
            int finalRef = LIMIT + 2 * grandFinal;
            matches.add(new Match("Reset final", finalRef + 1, finalRef));
        }
    }

    // Seed indices are below LIMIT. The low bit on a match reference denotes its loser.
    private List<Integer> pair(List<Integer> entries, String label, List<Integer> drops) {
        List<Integer> winners = new ArrayList<>();
        for (int i = 0; i < entries.size(); i += 2) {
            int ref = LIMIT + 2 * matches.size();
            winners.add(ref);
            int other = i + 1 < entries.size() ? entries.get(i + 1) : BYE;
            if (drops != null && (legacy || other != BYE)) drops.add(ref + 1);
            matches.add(new Match(label, entries.get(i), other));
        }
        return winners;
    }

    private int resolve(int ref) {
        if (ref < LIMIT) return ref;
        Match source = matches.get((ref - LIMIT) / 2);
        if (!source.done() || ref % 2 == 0) return source.winner;
        return source.winner == source.a ? source.b : source.a;
    }

    public String entry(int seed) {
        return seed == UNKNOWN ? "TBD" : seed == BYE ? "Bye" : players.get(seed);
    }

    public String source(int ref) {
        if (ref < LIMIT) return entry(ref);
        return (ref % 2 == 0 ? "Winner #" : "Loser #") + (1 + (ref - LIMIT) / 2);
    }

    public boolean ended() { return cancelled || champion >= 0; }

    private void advance() {
        for (int i = 0; i < matches.size(); i++) {
            if (doubles && i == grandFinal + 1) {
                Match grand = matches.get(grandFinal);
                if (!grand.done() || grand.winner == grand.a) {
                    champion = grand.winner;
                    return;
                }
            }
            Match m = matches.get(i);
            m.a = resolve(m.left);
            m.b = resolve(m.right);
            if (m.a != UNKNOWN && m.b != UNKNOWN && (m.a == BYE || m.b == BYE)) {
                m.winner = Math.max(m.a, m.b);
            }
        }
        champion = matches.get(matches.size() - 1).winner;
    }

    public static final class Match {
        public final String round;
        public final int left, right;
        public int a = UNKNOWN, b = UNKNOWN, winner = UNKNOWN, cancellations;
        public boolean started;
        long lockAt;
        private boolean legacyRounding;
        private final int[] returns = new int[2];
        private final List<Map<UUID, Integer>> payouts = Arrays.asList(null, null);
        public final int[] pool = new int[2];
        public final int[] mine = new int[2];
        final Map<UUID, int[]> bets = new LinkedHashMap<>();

        Match(String round, int left, int right) {
            this.round = round;
            this.left = left;
            this.right = right;
        }

        public boolean done() { return winner != UNKNOWN; }
        public boolean ready() { return !done() && a >= 0 && b >= 0; }
        public int total() { return pool[0] + pool[1]; }

        public boolean bettingOpen(long now) {
            return ready() && !started && (lockAt == 0 || now < lockAt);
        }

        public boolean countingDown() { return lockAt != 0; }

        public int secondsLeft() {
            return (int) (Math.max(0, lockAt - System.currentTimeMillis()) + 999) / 1000;
        }

        boolean lock(long now) {
            if (!ready() || started || lockAt == 0 || now < lockAt) return false;
            lockAt = 0;
            started = true;
            return true;
        }

        public int estimate(int side, int additional) {
            if (additional == 0) return returns[side];
            if (additional < 0) return 0;
            long stake = additional + (long) mine[side];
            long backed = pool[side] + (long) additional;
            long total = total() + (long) additional;
            return backed <= 0 || total > Integer.MAX_VALUE ? 0 : (int) (stake * total / backed);
        }

        boolean accepts(UUID id, int side, int xp) {
            return bettingOpen(System.currentTimeMillis()) && (side == 0 || side == 1)
                    && (!bets.containsKey(id) || bets.get(id)[side] == 0)
                    && xp > 0 && xp <= Integer.MAX_VALUE - total();
        }

        void put(UUID id, int side, int xp) {
            bets.computeIfAbsent(id, ignored -> new int[2])[side] = xp;
            pool[side] += xp;
            Collections.fill(payouts, null);
        }

        void rollback(UUID id, int side) {
            int[] stakes = bets.get(id);
            pool[side] -= stakes[side];
            Collections.fill(payouts, null);
            stakes[side] = 0;
            if (stakes[1 - side] == 0) bets.remove(id);
        }

        int pull(UUID id, int side, long now) {
            int[] stakes = bets.get(id);
            if (!bettingOpen(now) || stakes == null || side < 0 || side > 1 || stakes[side] == 0) return 0;
            int amount = stakes[side];
            rollback(id, side);
            return amount;
        }

        // Allocate indivisible XP by largest remainder. The pool cap ensures
        // even the largest stake * total fits in a signed long. Cache per pool.
        private Map<UUID, Integer> distribution(int side) {
            if (payouts.get(side) != null) return payouts.get(side);
            Map<UUID, Integer> result = new LinkedHashMap<>();
            Map<UUID, Long> fractions = new HashMap<>();
            int remaining = total();
            for (Map.Entry<UUID, int[]> entry : bets.entrySet()) {
                int stake = entry.getValue()[side];
                if (stake == 0) continue;
                long product = (long) stake * total();
                int share = (int) (product / pool[side]);
                remaining -= share;
                result.put(entry.getKey(), share);
                fractions.put(entry.getKey(), product % pool[side]);
            }
            if (!legacyRounding && remaining > 0 && !result.isEmpty()) {
                List<UUID> order = new ArrayList<>(result.keySet());
                order.sort(Comparator.<UUID>comparingLong(fractions::get).reversed()
                        .thenComparing(Comparator.naturalOrder()));
                for (int i = 0; i < remaining; i++) result.merge(order.get(i), 1, Integer::sum);
            }
            payouts.set(side, result);
            return result;
        }

        private void settle(BiConsumer<UUID, Integer> pay, boolean refund) {
            int side = winner == a ? 0 : 1;
            lockAt = 0;
            if (refund || pool[side] == 0) {
                bets.forEach((id, stakes) -> pay.accept(id, stakes[0] + stakes[1]));
            } else {
                distribution(side).forEach(pay);
            }
        }
    }

    boolean manage(int action, int index, int side, BiConsumer<UUID, Integer> pay) {
        if (ended()) return false;
        if (action == BracketPacket.CANCEL_ALL) {
            for (Match m : matches) if (!m.done()) m.settle(pay, true);
            cancelled = true;
        } else {
            if (index < 0 || index >= matches.size()) return false;
            Match m = matches.get(index);
            if (!m.ready()) return false;
            if (action == BracketPacket.BEGIN && !m.started && !m.countingDown()) {
                m.lockAt = System.currentTimeMillis() + 10_000L;
            } else if (action == BracketPacket.WIN && m.started && (side == 0 || side == 1)) {
                m.winner = side == 0 ? m.a : m.b;
                m.settle(pay, false);
                advance();
            } else if (action == BracketPacket.VOID) {
                m.settle(pay, true);
                m.started = false;
                m.bets.clear();
                Collections.fill(m.payouts, null);
                m.pool[0] = m.pool[1] = 0;
                m.cancellations++;
            } else return false;
        }
        revision++;
        return true;
    }

    // Null viewer denotes the durable server record. Never send another bettor's identity.
    NBTTagCompound write(UUID viewer) {
        NBTTagCompound tag = new NBTTagCompound();
        tag.setString("name", name);
        if (owner != null && viewer == null) tag.setUniqueId("owner", owner);
        tag.setBoolean("compact", !legacy);
        tag.setBoolean("double", doubles);
        tag.setBoolean("cancelled", cancelled);
        tag.setLong("revision", revision);
        NBTTagList names = new NBTTagList(), rounds = new NBTTagList();
        for (String player : players) names.appendTag(new NBTTagString(player));
        tag.setTag("players", names);
        for (Match m : matches) {
            NBTTagCompound row = new NBTTagCompound();
            row.setInteger("winner", m.winner);
            row.setBoolean("started", m.started);
            row.setBoolean("exact", !m.legacyRounding);
            if (m.countingDown()) {
                if (viewer == null) row.setLong("deadline", m.lockAt);
                else row.setLong("remaining", Math.max(0, m.lockAt - System.currentTimeMillis()));
            }
            row.setInteger("void", m.cancellations);
            if (viewer == null) {
                NBTTagList bets = new NBTTagList();
                m.bets.forEach((id, bet) -> {
                    for (int side = 0; side < 2; side++) {
                        if (bet[side] == 0) continue;
                        NBTTagCompound stake = new NBTTagCompound();
                        stake.setUniqueId("id", id);
                        stake.setInteger("side", side);
                        stake.setInteger("xp", bet[side]);
                        bets.appendTag(stake);
                    }
                });
                row.setTag("bets", bets);
            } else {
                row.setIntArray("pool", m.pool.clone());
                if (m.bets.containsKey(viewer)) {
                    row.setIntArray("mine", m.bets.get(viewer).clone());
                    row.setIntArray("returns", new int[] { m.distribution(0).getOrDefault(viewer, 0),
                            m.distribution(1).getOrDefault(viewer, 0) });
                }
            }
            rounds.appendTag(row);
        }
        tag.setTag("matches", rounds);
        return tag;
    }

    public static Tournament read(NBTTagCompound tag) {
        NBTTagList names = tag.getTagList("players", 8), rows = tag.getTagList("matches", 10);
        List<String> players = new ArrayList<>();
        for (int i = 0; i < names.tagCount(); i++) players.add(names.getStringTagAt(i));
        Tournament t = new Tournament(tag.getString("name"), players, tag.getBoolean("double"), !tag.getBoolean("compact"));
        if (tag.hasUniqueId("owner")) t.assignOwner(tag.getUniqueId("owner"));
        t.cancelled = tag.getBoolean("cancelled");
        t.revision = tag.getLong("revision");
        if (rows.tagCount() != t.matches.size()) throw new IllegalStateException("Invalid tournament data");
        for (int i = 0; i < rows.tagCount(); i++) {
            NBTTagCompound row = rows.getCompoundTagAt(i);
            Match m = t.matches.get(i);
            m.winner = row.getInteger("winner");
            m.started = row.getBoolean("started");
            m.legacyRounding = m.done() && !row.getBoolean("exact");
            m.lockAt = row.hasKey("remaining") ? System.currentTimeMillis() + row.getLong("remaining")
                    : row.getLong("deadline");
            m.cancellations = row.getInteger("void");
            if (row.hasKey("pool")) {
                System.arraycopy(row.getIntArray("pool"), 0, m.pool, 0, 2);
                if (row.hasKey("returns")) System.arraycopy(row.getIntArray("returns"), 0, m.returns, 0, 2);
                if (row.hasKey("mine")) System.arraycopy(row.getIntArray("mine"), 0, m.mine, 0, 2);
            }
            NBTTagList bets = row.getTagList("bets", 10);
            for (int j = 0; j < bets.tagCount(); j++) {
                NBTTagCompound bet = bets.getCompoundTagAt(j);
                m.put(bet.getUniqueId("id"), bet.getInteger("side"), bet.getInteger("xp"));
            }
        }
        t.advance();
        return t;
    }
}
