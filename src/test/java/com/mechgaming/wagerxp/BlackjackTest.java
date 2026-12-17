package com.mechgaming.wagerxp;

import java.util.*;
import mod.casinocraft.util.Card;
import org.junit.Test;
import static org.junit.Assert.*;

public class BlackjackTest {
    private static List<Card> cards(int... values) {
        List<Card> cards = new ArrayList<>();
        for (int v : values) cards.add(new Card(v - 1, 0));
        return cards;
    }

    private static BlackjackLogic game(int dealer) {
        BlackjackLogic game = new BlackjackLogic(1);
        game.RANDOM.setSeed(1205L);
        game.start2();
        game.turnstate = 2;
        game.cards_player1 = cards(5, 6);
        game.cards_dealer = cards(10, dealer - 10);
        game.cards_dealer.get(1).hidden = true;
        game.RANDOM.setSeed(69L); // Four consecutive ten-valued draws.
        return game;
    }

    private int net(BlackjackLogic game, int spent) {
        for (int i = 0; i < 200 && game.turnstate < 4; i++) game.update();
        assertEquals(4, game.turnstate);
        int before = 1297;
        int after = before - spent + Experience.credit(before - spent, 100, game.reward[0]);
        assertEquals(after, Experience.balance(Experience.levelFor(after),
                Experience.fraction(after, Experience.levelFor(after))));
        return after - before;
    }

    @Test public void doubleWinPushLossAndBust() {
        for (int total : new int[]{21, 17, 16, 22}) {
            BlackjackLogic game = game(17);
            game.cards_player1 = cards(5, total - 15);
            game.command(3);
            assertEquals(3, game.cards_player1.size());
            assertEquals(total, game.value_player1);
            assertEquals(total == 21 ? 200 : total == 17 ? 0 : -200, net(game, 200));
        }
    }

    @Test public void splitStakesAreIndependentAndEachDoubleDrawsExactlyOnce() {
        for (int mask = 0; mask <= 3; mask++) {
            BlackjackLogic game = game(18);
            game.cards_player1 = cards(8, 8);
            game.command(2);
            game.RANDOM.setSeed(69L);
            game.cards_player1 = cards(5, 6);
            game.cards_player2 = cards(10, 7);
            boolean first = (mask & 1) != 0, second = (mask & 2) != 0;
            game.command(first ? 3 : 1);
            assertEquals(2, game.split);
            game.command(second ? 3 : 1);
            assertEquals(first ? 3 : 2, game.cards_player1.size());
            assertEquals(second ? 3 : 2, game.cards_player2.size());
            assertEquals((first ? 200 : -100) - (second ? 200 : 100),
                    net(game, 200 + Integer.bitCount(mask) * 100));
        }
    }

    @Test public void bustedHandCannotWinWhenDealerAlsoBusts() {
        BlackjackLogic game = game(16);
        game.split = 1;
        game.cards_player1 = cards(10, 6);
        game.cards_player2 = cards(10, 8);
        game.command(3);
        game.command(1);
        assertEquals(-100, net(game, 300));
        assertEquals(26, game.value_dealer);
    }

    @Test public void aceDemotionDoesNotPrematurelyEndTheHand() {
        assertEquals(13, BlackjackLogic.total(cards(1, 1, 1)));
        assertEquals(21, BlackjackLogic.total(cards(1, 1, 9)));
        BlackjackLogic game = game(17);
        game.cards_player1 = cards(1, 1);
        game.command(0);
        assertEquals(12, game.value_player1);
        assertEquals(2, game.turnstate);
        assertTrue(game.cards_dealer.get(1).hidden);
    }

    @Test public void allOrdinaryTotalsAndNaturalPriority() {
        for (int player = 4; player <= 31; player++) for (int dealer = 4; dealer <= 31; dealer++) {
            int units = player > 21 ? 0 : dealer > 21 ? 2 : Integer.compare(player, dealer) + 1;
            assertEquals(units, BlackjackLogic.units(player, 3, dealer, 4));
            assertEquals(units, BlackjackLogic.units(player, 5, dealer, 3));
        }
        assertEquals(3, BlackjackLogic.units(21, 2, 17, 2));
        assertEquals(3, BlackjackLogic.units(21, 2, 21, 3));
        assertEquals(1, BlackjackLogic.units(21, 2, 21, 2));
        assertEquals(0, BlackjackLogic.units(21, 3, 21, 2));
        assertEquals(1, BlackjackLogic.units(17, 3, 17, 2));
    }
}
