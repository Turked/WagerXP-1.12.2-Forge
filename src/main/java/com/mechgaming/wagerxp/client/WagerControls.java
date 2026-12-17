package com.mechgaming.wagerxp.client;

import com.mechgaming.wagerxp.Game;
import com.mechgaming.wagerxp.WagerNetwork;
import com.mechgaming.wagerxp.WagerRound;
import mod.casinocraft.logic.LogicBase;
import mod.casinocraft.logic.card.LogicCardBlack;
import mod.casinocraft.logic.mino.LogicMinoRed;
import mod.casinocraft.logic.other.LogicSlotGame;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.client.resources.I18n;
import net.minecraft.client.renderer.GlStateManager;
import org.lwjgl.input.Keyboard;

import static com.mechgaming.wagerxp.WagerNetwork.*;

/** Coordinates are local to the original 256px table, including its 16px wooden rails. */
final class WagerControls {
    private final CasinoAudio audio = new CasinoAudio();
    private final Game game;
    private final LogicBase logic;
    private final GuiContainer screen;
    private GuiTextField amount;
    private FontRenderer font;
    private State state;
    private long sequence;
    private float scale;
    private boolean finished;
    private int errorTicks;
    private int nextLines = 1;

    WagerControls(Game game, LogicBase logic, GuiContainer screen) {
        this.game = game;
        this.logic = logic;
        this.screen = screen;
    }

    float fit(int width, int height) {
        int boardWidth = logic.tableID == 2 ? 520 : 304;
        scale = Math.min(1, Math.min(width / (float) boardWidth, height / 268f));
        return scale;
    }

    int toBoard(int coordinate) {
        return (int) (coordinate / scale);
    }

    void init(FontRenderer font) {
        this.font = font;
        String previous = amount == null ? "1" : amount.getText();
        boolean focused = amount != null && amount.isFocused();
        int cursor = amount == null ? 0 : amount.getCursorPosition();
        int selection = amount == null ? 0 : amount.getSelectionEnd();
        amount = new GuiTextField(0, font, 173, game == Game.SLOTS ? 7 : 4, 64, 9);
        amount.setEnableBackgroundDrawing(false);
        amount.setTextColor(game == Game.SLOTS ? 0xffffff : 0xffe4a0);
        amount.setMaxStringLength(10);
        amount.setValidator(value -> value.matches("[0-9]*"));
        amount.setText(previous);
        amount.setFocused(focused);
        amount.setCursorPosition(cursor);
        amount.setSelectionPos(selection);
    }

    void accept(State update) {
        if (update.window != screen.inventorySlots.windowId || (state != null && update.token != state.token)
                || update.board == null) return;
        if (update.error != 0 && (state == null || update.error != state.error)) errorTicks = 55;
        if (game == Game.SLOTS && update.settled && (state == null || !state.settled)) {
            nextLines = (int) Math.max(1, Math.min(5, update.spent / Math.max(1, update.stake)));
        }
        if (state == null) amount.setText(Integer.toString(Math.max(1, update.board.getInteger("lastStake"))));
        if (update.board.getBoolean("singleLine")) nextLines = 1;
        boolean wasEditing = editing();
        if (state != null && state.board.getLong("wagerRound") != update.board.getLong("wagerRound")) {
            finished = false;
        }
        logic.load(update.board);
        audio.update(logic, state, update);
        state = update;
        if (logic.turnstate < 4) finished = false;
        // Finish is a local acknowledgement. Never run the item's payout or reset handler.
        if (logic.turnstate >= 4 && game != Game.SLOTS && state.canStart) {
            logic.turnstate = finished ? 0 : 5;
        }
        if (!editing()) amount.setFocused(false);
        else if (!wasEditing) selectWager();
    }

    private void selectWager() {
        amount.setFocused(true);
        amount.setCursorPositionEnd();
        amount.setSelectionPos(0);
    }

    boolean joining() {
        return state != null && state.canStart && logic.turnstate == 2;
    }

    boolean activeSeat() {
        return state != null && state.seat >= 0 && !state.settled
                && (game != Game.ROULETTE || state.seat == logic.activePlayer);
    }

    boolean canReplay() {
        return state != null && state.settled && state.canStart && state.stake > 0 && !finished;
    }

    private boolean editing() {
        return state != null && state.canStart && logic.turnstate != 5 && !canReplay();
    }

    int stake() {
        return state == null ? 1 : Math.max(1, state.stake);
    }

    int available() {
        return state == null ? 0 : state.xp;
    }

    boolean ready() {
        return state != null;
    }

    void draw() {
        int y = game == Game.SLOTS ? 7 : 4;
        boolean betting = game == Game.ROULETTE && (logic.turnstate == 2 || logic.turnstate == 3);
        if (betting && state.error != 0 && errorTicks > 0) {
            centered(I18n.format("wagerxp.error." + state.error), 128, y, 220, 0xffaaa0);
        } else if (betting && !editing()) {
            String line = state.stake == 0 ? "Watching   " + logic.currentPlayer[logic.activePlayer % 6]
                    : "XP " + state.xp + "     Wager " + state.stake + "     Total " + state.spent;
            centered(line, 128, y, 220, 0xffffff);
        } else {
            centered(I18n.format("wagerxp.available", state.xp), 73, y, 110, 0xffffff);
            label(I18n.format("wagerxp.wager"), 135, y, 0xffffff);
            if (editing()) {
                drawWagerField(y);
                amount.drawTextBox();
            } else if (state.stake > 0) {
                label(String.valueOf(state.stake), 173, y, 0xffffff);
            }
        }
        if (betting) return;
        if (game != Game.SLOTS && logic.turnstate == 5 && canReplay()) {
            // FINISH is pre-rendered artwork. Reuse the original SCORE and START glyphs.
            Minecraft.getMinecraft().getTextureManager().bindTexture(mod.casinocraft.CasinoKeeper.TEXTURE_BUTTONS);
            GlStateManager.color(1, 1, 1, 1);
            screen.drawTexturedModalRect(135, 211, 124, 27, 10, 12);
            screen.drawTexturedModalRect(146, 211, 59, 27, 8, 12);
            screen.drawTexturedModalRect(155, 211, 90, 27, 7, 12);
            screen.drawTexturedModalRect(163, 211, 100, 27, 34, 12);
            screen.drawTexturedModalRect(198, 211, 136, 27, 9, 12);
        }
        if (game == Game.SLOTS && (state.canStart || activeSeat())) {
            if (canReplay()) {
                label("SPACE to SPIN", 128, 210, 0xffffff);
                label(state.board.getBoolean("singleLine") ? "TEST LINE" : nextLines < 5 ? "ENTER + LINE" : "MAX LINES", 128, 225, 0xffffff);
                label(nextLines + "x", 218, 7, 0xffffff);
                ((LogicSlotGame) logic).multiplier = nextLines;
            } else if (state.canStart) {
                label("ENTER to START", 128, 214, 0xffffff);
            } else if (logic.turnstate == 2) {
                label("SPACE to SPIN", 128, 210, 0xffffff);
                if (((LogicSlotGame) logic).multiplier < 5) label("ENTER + LINE", 128, 225, 0xffffff);
            } else if (state.canHold) label("SPACE to HOLD", 128, 210, 0xffffff);
        }
        String message = "";
        int color = 0xffffff;
        if (state.error != 0) {
            message = I18n.format("wagerxp.error." + state.error);
            color = 0xffaaa0;
        } else if (state.settled) {
            message = I18n.format("wagerxp.net", (state.net > 0 ? "+" : "") + state.net);
            if (game == Game.ROULETTE && logic.turnstate == 5) {
                message = I18n.format("wagerxp.roulette.result", ((LogicMinoRed) logic).result, message);
            }
            color = state.net >= 0 ? 0xbaff98 : 0xffaaa0;
        } else if (state.stake > 0) {
            message = I18n.format("wagerxp.committed", state.spent);
        }
        if (game == Game.SLOTS) centered(message, 62, 209, 112, color);
        else centered(message, 128, 244, 220, color);
    }

    private void drawWagerField(int y) {
        if (game == Game.SLOTS) {
            Gui.drawRect(170, y - 3, 238, y + 10, 0x880f1012);
            Gui.drawRect(171, y + 9, 238, y + 10, 0x99000000);
            Gui.drawRect(171, y + 10, 238, y + 11, amount.isFocused() ? 0xffffdc84 : 0xff868686);
            return;
        }
        // One pixel of wood remains above and below the recessed 14px field.
        Gui.drawRect(170, 1, 238, 15, amount.isFocused() ? 0xffffdc84 : 0xffc19c63);
        if (!amount.isFocused()) Gui.drawRect(170, 1, 237, 14, 0xff382512);
        Gui.drawRect(171, 2, 237, 14, 0xff271a10);
    }

    private void centered(String text, int x, int y, int max, int color) {
        if (text.isEmpty()) return;
        int width = font.getStringWidth(text);
        float factor = Math.min(1, max / (float) width);
        GlStateManager.pushMatrix();
        GlStateManager.translate(x, y + 4, 0);
        GlStateManager.scale(factor, factor, 1);
        label(text, -width / 2, -4, color);
        GlStateManager.popMatrix();
    }

    private void label(String text, int x, int y, int color) {
        font.drawString(text, x + 1, y + 1, 0);
        font.drawString(text, x, y, color);
    }

    void close() {
        audio.close();
    }

    void tick() {
        audio.tick();
        if (errorTicks > 0) errorTicks--;
        if (amount != null) amount.updateCursorCounter();
    }

    void key(char typed, int key) {
        if (key == Keyboard.KEY_ESCAPE) {
            Minecraft.getMinecraft().player.closeScreen();
        } else if (game == Game.SLOTS && canReplay()) {
            if (key == Keyboard.KEY_RETURN) {
                if (!state.board.getBoolean("singleLine") && nextLines < 5) {
                    nextLines++;
                    audio.click();
                } else audio.reject();
            }
            if (key == Keyboard.KEY_SPACE) request(REPLAY, nextLines);
        } else if (editing() && key == Keyboard.KEY_RETURN) {
            start();
        } else if (editing() && !amount.isFocused() && typed >= '0' && typed <= '9') {
            selectWager();
            amount.textboxKeyTyped(typed, key);
        } else if (editing() && amount.textboxKeyTyped(typed, key)) {
            return;
        } else if (game == Game.SLOTS && activeSeat()) {
            if (key == Keyboard.KEY_RETURN && logic.turnstate == 2 && ((LogicSlotGame) logic).multiplier < 5) {
                request(PAYLINE, 0);
            }
            if (key == Keyboard.KEY_SPACE && (logic.turnstate == 2 || state.canHold)) request(SPIN, 0);
        }
    }

    boolean consume(int x, int y, int button) {
        if (state == null || button != 0) return true;
        if (editing()) {
            int top = game == Game.SLOTS ? 4 : 1;
            if (x >= 170 && x < 238 && y >= top && y < top + 14) {
                amount.mouseClicked(Math.max(173, Math.min(236, x)), top + 7, button);
            } else {
                amount.mouseClicked(x, y, button);
            }
            if (y < 16) return true;
        }
        if (game == Game.SLOTS) {
            if (canReplay() && y < 21 && x >= 170 && x < 239) {
                finished = true;
                selectWager();
                return true;
            }
            if (x >= 126 && x < 222 && y >= 205 && y < 237) {
                key(' ', editing() || y >= 222 ? Keyboard.KEY_RETURN : Keyboard.KEY_SPACE);
            }
            return true;
        }
        if (logic.turnstate == 5) {
            if (x >= 132 && x < 210 && y >= 206 && y < 228 && canReplay()) {
                request(REPLAY, 1);
            } else if (x >= 46 && x < 124 && y >= 206 && y < 228) {
                finished = true;
                audio.click();
                logic.turnstate = 0;
                selectWager();
            }
            return true;
        }
        if (joining()) {
            if (x >= 26 && x < 104 && y >= 237 && y < 259) start();
            return true;
        }
        return logic.turnstate != 0 && (!activeSeat() || logic.turnstate != 2);
    }

    void start() {
        if (!editing()) return;
        try {
            request(START, Integer.parseInt(amount.getText()));
        } catch (NumberFormatException e) {
            request(START, 0);
        }
    }

    void action(int command) {
        if (!activeSeat()) return;
        if (game == Game.ROULETTE) {
            request(command == -1 ? PLACE : command == -2 ? END_TURN : SELECT, Math.max(command, 0));
        } else if (game == Game.BLACKJACK && command >= 0 && command <= 3) {
            if (command == 2 && !WagerRound.canSplit((LogicCardBlack) logic)) {
                audio.reject();
                return;
            }
            request(HIT + command, 0);
        }
    }

    private void request(int action, int value) {
        errorTicks = 55;
        audio.click();
        WagerNetwork.send(state, ++sequence, action, value);
    }
}
