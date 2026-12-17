package com.mechgaming.wagerxp;

import java.util.List;
import mod.casinocraft.logic.card.LogicCardBlack;
import mod.casinocraft.util.Card;

/** Native deal, animations and dealer decisions, with one stake per hand. */
final class BlackjackLogic extends LogicCardBlack {
    private int firstStake, secondStake;

    BlackjackLogic(int table) { super(table); }

    @Override
    public void start2() {
        firstStake = secondStake = 1;
        super.start2();
        evaluate();
    }

    @Override
    public void command(int action) {
        int before = split;
        if (action == 3) {
            // WagerRound already charged the extra stake. The native double
            // skips the draw on the second hand. Hit once and stand if still active.
            if (before == 2) {
                secondStake = 2;
                command(0);
                if (turnstate == 2) command(1);
                return;
            }
            firstStake = 2;
        }
        super.command(action);
        if (action == 0 && (turnstate != 2 || split != before)
                && total(before == 2 ? cards_player2 : cards_player1) <= 21) {
            // The native ace counter can report a false bust with multiple aces.
            split = before;
            turnstate = 2;
            cards_dealer.get(1).hidden = true;
            reward[0] = 0;
            hand = "";
        }
        evaluate();
    }

    @Override
    public void updateLogic() {
        if (turnstate != 3) return;
        super.updateLogic();
        evaluate();
    }

    static int total(List<Card> cards) {
        int sum = 0;
        boolean ace = false;
        for (Card card : cards) {
            sum += Math.min(card.number + 1, 10);
            ace |= card.number == 0;
        }
        return ace && sum <= 11 ? sum + 10 : sum;
    }

    static int units(int player, int cards, int dealer, int dealerCards) {
        if (player > 21) return 0;
        boolean natural = player == 21 && cards == 2;
        if (dealer == 21 && dealerCards == 2) return natural ? 1 : 0;
        if (natural) return 3;
        if (dealer > 21 || player > dealer) return 2;
        return player == dealer ? 1 : 0;
    }

    private static final String[] RESULTS = {"Loss", "Draw", "Win", "BLACK JACK"};

    private void evaluate() {
        value_player1 = total(cards_player1);
        value_player2 = total(cards_player2);
        value_dealer = total(cards_dealer);
        if (turnstate != 4) return;
        int first = units(value_player1, cards_player1.size(), value_dealer, cards_dealer.size());
        reward[0] = firstStake * first;
        hand = RESULTS[first];
        if (split != 0) {
            int second = units(value_player2, cards_player2.size(), value_dealer, cards_dealer.size());
            reward[0] += secondStake * second;
            hand += " / " + RESULTS[second];
        }
    }
}
