package com.mechgaming.wagerxp.client;

import com.mechgaming.wagerxp.WagerNetwork.State;
import mod.casinocraft.logic.LogicBase;
import mod.casinocraft.logic.card.LogicCardBlack;
import mod.casinocraft.logic.mino.LogicMinoRed;
import mod.casinocraft.logic.other.LogicSlotGame;
import net.minecraft.client.Minecraft;
import net.minecraft.client.audio.ISound;
import net.minecraft.client.audio.PositionedSoundRecord;
import net.minecraft.client.audio.SoundHandler;
import net.minecraft.init.SoundEvents;
import net.minecraft.util.SoundCategory;
import net.minecraft.util.SoundEvent;

import java.util.HashMap;
import java.util.Map;

import static com.mechgaming.wagerxp.CasinoCue.*;

/** One local soundscape per open table. Only authoritative snapshot transitions produce game cues. */
final class CasinoAudio {
    private final Map<SoundEvent, ISound> voices = new HashMap<>();
    private int ticks, lastClick = -10;
    private int locked, cards;
    private boolean hidden;
    private int blackjackDelay;
    private SoundEvent cardResult;
    private float cardPitch;

    private SoundHandler handler() {
        return Minecraft.getMinecraft().getSoundHandler();
    }

    private void play(SoundEvent event, float volume, float pitch) {
        play(event, volume, pitch, false);
    }

    private void play(SoundEvent event, float volume, float pitch, boolean loop) {
        if (loop && voices.containsKey(event)) return;
        stop(event);
        ISound sound = new PositionedSoundRecord(event.getSoundName(), SoundCategory.PLAYERS,
                volume, pitch, loop, 0, ISound.AttenuationType.NONE, 0, 0, 0);
        voices.put(event, sound);
        handler().playSound(sound);
    }

    private void stop(SoundEvent event) {
        ISound old = voices.remove(event);
        if (old != null) handler().stopSound(old);
    }

    void close() {
        for (ISound sound : voices.values()) handler().stopSound(sound);
        voices.clear();
        blackjackDelay = 0;
    }

    void tick() {
        ticks++;
        if (blackjackDelay > 0 && --blackjackDelay == 0) play(cardResult, .34f, cardPitch);
    }

    void click() {
        if (ticks - lastClick < 2) return;
        lastClick = ticks;
        play(SoundEvents.UI_BUTTON_CLICK, .2f, 1.1f);
    }

    void reject() {
        play(SoundEvents.ENTITY_VILLAGER_NO, .3f, 1.14f);
    }

    void update(LogicBase logic, State old, State now) {
        if (old == null) return;
        if (now.error != 0 && (old.error != now.error ||
                now.board.getLong("rejected") != old.board.getLong("rejected"))) reject();
        boolean participating = now.seat >= 0 && !now.settled;
        boolean newRound = now.board.getLong("wagerRound") != old.board.getLong("wagerRound");
        boolean joined = now.seat >= 0 && (newRound || old.seat < 0);
        boolean settled = now.settled && now.seat >= 0 && (newRound || !old.settled);
        if (!participating && !settled) return;
        if (joined) {
            close();
            locked = cards = 0;
            hidden = false;
        }
        if (now.spent > (joined ? 0 : old.spent)) play(WAGER.sound, .38f, 1f);
        boolean natural = false;
        if (logic instanceof LogicSlotGame) {
            slots((LogicSlotGame) logic);
        } else if (logic instanceof LogicMinoRed) {
            wheel((LogicMinoRed) logic, old);
        } else if (logic instanceof LogicCardBlack) {
            LogicCardBlack hand = (LogicCardBlack) logic;
            blackjack(hand);
            natural = hand.value_player1 == 21 && hand.cards_player1.size() == 2 && hand.cards_player2.isEmpty();
        }
        if (settled && now.spent > 0) {
            long paid = now.spent + now.net;
            // A paying line or position can return less than the combined stake.
            if (logic instanceof LogicCardBlack) {
                // A natural deals and settles in one packet. Let the card sound lead.
                cardResult = now.net < 0 ? SoundEvents.BLOCK_NOTE_BASS
                        : now.net == 0 ? SoundEvents.BLOCK_NOTE_HARP
                        : natural ? SoundEvents.ENTITY_PLAYER_LEVELUP : SoundEvents.ENTITY_EXPERIENCE_ORB_PICKUP;
                cardPitch = now.net < 0 ? .78f : now.net == 0 ? 1f : natural ? 1.3f : 1.15f;
                blackjackDelay = 5;
            } else if (paid == 0) {
                play(SoundEvents.BLOCK_NOTE_BASS, .34f, .78f);
            } else if (logic instanceof LogicSlotGame && paid >= 78L * now.stake) {
                play(JACKPOT.sound, .23f, 1f);
            } else if (paid >= 10L * now.stake) {
                play(SoundEvents.ENTITY_PLAYER_LEVELUP, .32f, 1f);
            } else {
                play(SoundEvents.ENTITY_EXPERIENCE_ORB_PICKUP, .4f, 1.15f);
            }
        }
    }

    private void blackjack(LogicCardBlack hand) {
        int count = hand.cards_player1.size() + hand.cards_player2.size() + hand.cards_dealer.size();
        boolean down = hand.cards_dealer.size() > 1 && hand.cards_dealer.get(1).hidden;
        if (hidden && !down) play(REVEAL.sound, .46f, 1f);
        else if (count > cards) play(cards == 0 ? DEAL.sound : PLACE.sound, .46f, 1.05f);
        cards = count;
        hidden = down;
    }

    private void slots(LogicSlotGame slots) {
        int stopped = 0;
        for (int i = 0; i < 3; i++) {
            if (slots.wheel > i && slots.wheelPos[i] % 48 == 0) stopped |= 1 << i;
        }
        if (slots.turnstate == 3 && stopped != 7) play(REELS.sound, .29f, 1f, true);
        else stop(REELS.sound);
        if ((stopped & ~locked) != 0) {
            play(STOP.sound, .58f, .85f + .1f * Integer.bitCount(stopped));
        }
        locked = stopped;
    }

    private void wheel(LogicMinoRed wheel, State old) {
        int previous = old.board.getInteger("timer");
        // Native motion ends at 20 ticks. Reserve its final revolution for the bounce.
        if (wheel.turnstate == 3 && wheel.timer > 44) {
            play(WHEEL.sound, .14f, 1f, true);
            if (previous <= 0) play(ROLL.sound, .48f, 1f);
        } else if (previous > 44 && wheel.timer <= 44) {
            stop(ROLL.sound);
            stop(WHEEL.sound);
            play(BOUNCE.sound, .51f, 1f);
        } else if (previous > 20 && wheel.timer <= 20) {
            stop(BOUNCE.sound);
            play(LAND.sound, .59f, .9f);
        }
    }
}
