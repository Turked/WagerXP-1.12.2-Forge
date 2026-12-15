package com.mechgaming.wagerxp.client;

import com.mechgaming.wagerxp.Game;
import com.mechgaming.wagerxp.WagerNetwork;
import com.mechgaming.wagerxp.WagerRound;
import java.util.ArrayList;
import java.util.List;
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
import org.lwjgl.input.Keyboard;

import static com.mechgaming.wagerxp.WagerNetwork.*;

final class WagerControls {
    private static final int CREAM = 0xfff3e6c1;
    private static final int GOLD = 0xfff5cf78;
    private static final int GREEN = 0xffa8e787;
    private static final int RED = 0xffff9f91;

    private final Game game;
    private final LogicBase logic;
    private final GuiContainer screen;
    private final List<Button> buttons = new ArrayList<>();
    private GuiTextField amount;
    private FontRenderer font;
    private WagerNetwork.State state;
    private long sequence;
    private int left;
    private int top;
    private float scale = 1;

    WagerControls(Game game, LogicBase logic, GuiContainer screen) {
        this.game = game;
        this.logic = logic;
        this.screen = screen;
    }

    float fit(int width, int height) {
        // Wide roulette uses both halves of the original table artwork.
        int boardWidth = logic.tableID == 2 ? 520 : 264;
        scale = Math.min(1, Math.min(width / (float) boardWidth, height / 264f));
        return scale;
    }

    int toBoard(int coordinate) {
        return (int) (coordinate / scale);
    }

    void init(FontRenderer font, int left, int top) {
        this.font = font;
        this.left = left;
        this.top = top;
        String previous = amount == null ? "1" : amount.getText();
        amount = new GuiTextField(0, font, left + 186, top + 3, 65, 14);
        amount.setMaxStringLength(10);
        amount.setValidator(value -> value.matches("[0-9]*"));
        amount.setText(previous);
        buttons.clear();
    }

    void accept(WagerNetwork.State update) {
        if (update.window == screen.inventorySlots.windowId && (state == null || update.token == state.token)
                && update.board != null) {
            state = update;
            logic.load(update.board);
        }
    }

    boolean activeSeat() {
        return state != null && state.seat >= 0 && (game != Game.ROULETTE || state.seat == logic.activePlayer);
    }

    void draw(int mouseX, int mouseY) {
        buttons.clear();
        Gui.drawRect(left, top, left + 256, top + 19, 0xee1e1b17);
        if (state == null) {
            text("connecting", left + 6, top + 6, CREAM);
            return;
        }
        text("available", left + 6, top + 6, GREEN, state.xp);
        if (state.canStart) {
            text("wager", left + 146, top + 6, CREAM);
            amount.drawTextBox();
            int actionY = game == Game.ROULETTE && logic.turnstate != 0 ? 236 : 206;
            String label = logic.turnstate == 2 ? "join" : (logic.turnstate >= 4 ? "again" : "start");
            button(label, 85, actionY, 86, START);
        } else if (state.stake > 0) {
            text("current", left + 144, top + 6, GOLD, state.stake);
        }

        if (state.error != 0) {
            String message = I18n.format("wagerxp.error." + state.error);
            banner(message, game == Game.ROULETTE ? 20 : 244, RED);
        } else if (state.settled) {
            String message = I18n.format("wagerxp.net", (state.net > 0 ? "+" : "") + state.net);
            if (game == Game.ROULETTE && logic.turnstate == 4) {
                message = I18n.format("wagerxp.roulette.result", ((LogicMinoRed) logic).result, message);
            }
            banner(message, game == Game.ROULETTE ? 20 : 244, state.net >= 0 ? GREEN : RED);
        } else if (state.stake > 0) {
            banner(I18n.format("wagerxp.committed", state.spent), game == Game.ROULETTE ? 20 : 244, GOLD);
        }

        switch (game) {
            case ROULETTE:
                if (activeSeat() && logic.turnstate == 2) {
                    button("place", 24, 236, 92, PLACE);
                    button("end_turn", 140, 236, 92, END_TURN);
                }
                break;
            case SLOTS:
                LogicSlotGame slots = (LogicSlotGame) logic;
                if (activeSeat() && slots.turnstate == 2) {
                    if (slots.multiplier < 5) {
                        button("payline", 20, 216, 104, PAYLINE);
                    }
                    button("spin", 132, 216, 104, SPIN);
                } else if (activeSeat() && state.canHold) {
                    button("hold", 86, 216, 84, SPIN);
                }
                break;
            case BLACKJACK:
                if (activeSeat() && logic.turnstate == 2) {
                    button("hit", 24, 204, 92, HIT);
                    button("stand", 140, 204, 92, STAND);
                    if (WagerRound.canSplit((LogicCardBlack) logic) && state.xp >= state.stake) {
                        button("split", 24, 164, 92, SPLIT);
                    }
                    if (state.xp >= state.stake) {
                        button("double", 140, 164, 92, DOUBLE);
                    }
                }
                break;
            default:
                throw new AssertionError(game);
        }

        for (Button button : buttons) {
            button.draw(font, mouseX, mouseY);
        }
    }

    void tick() {
        if (amount != null) {
            amount.updateCursorCounter();
        }
    }

    void key(char typed, int key) {
        if (key == Keyboard.KEY_ESCAPE) {
            Minecraft.getMinecraft().player.closeScreen();
            return;
        }
        if (state == null) {
            return;
        }
        if (state.canStart && key == Keyboard.KEY_RETURN) {
            request(START, wager());
        } else if (state.canStart && amount.textboxKeyTyped(typed, key)) {
            return;
        } else if (game == Game.SLOTS && activeSeat()) {
            if (key == Keyboard.KEY_RETURN && logic.turnstate == 2 && ((LogicSlotGame) logic).multiplier < 5) {
                request(PAYLINE, 0);
            }
            if (key == Keyboard.KEY_SPACE && (logic.turnstate == 2 || state.canHold)) {
                request(SPIN, 0);
            }
        }
    }

    void click(int x, int y, int mouseButton) {
        if (state == null) {
            return;
        }
        if (state.canStart) {
            amount.mouseClicked(x, y, mouseButton);
        }
        if (mouseButton != 0) {
            return;
        }
        for (Button button : buttons) {
            if (button.contains(x, y)) {
                request(button.action, button.action == START ? wager() : 0);
                return;
            }
        }
        if (game == Game.ROULETTE && activeSeat() && logic.turnstate == 2) {
            selectRoulette(x - left, y - top);
        }
    }

    private void selectRoulette(int x, int y) {
        int cellWidth = logic.tableID == 1 ? 8 : 16;
        int gridLeft = logic.tableID == 1 ? 30 : -64;
        if (x < gridLeft || x >= gridLeft + 25 * cellWidth || y < 36 || (y >= 156 && y < 168) || y >= 232) {
            return;
        }
        int row = y >= 200 ? 6 : (y >= 168 ? 5 : (y - 36) / 24);
        request(SELECT, (x - gridLeft) / cellWidth + row * 25);
    }

    private int wager() {
        try {
            return Integer.parseInt(amount.getText());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private void request(int action, int value) {
        WagerNetwork.send(state, ++sequence, action, value);
    }

    private void text(String key, int x, int y, int color, Object... arguments) {
        font.drawStringWithShadow(I18n.format("wagerxp." + key, arguments), x, y, color);
    }

    private void banner(String value, int y, int color) {
        int width = font.getStringWidth(value);
        int x = left + (256 - width) / 2;
        Gui.drawRect(x - 4, top + y - 2, x + width + 4, top + y + 10, 0xdd1e1b17);
        font.drawStringWithShadow(value, x, top + y, color);
    }

    private void button(String label, int x, int y, int width, int action) {
        buttons.add(new Button(left + x, top + y, width, action, I18n.format("wagerxp.button." + label)));
    }

    private static final class Button {
        private final int x;
        private final int y;
        private final int width;
        private final int action;
        private final String label;

        Button(int x, int y, int width, int action, String label) {
            this.x = x;
            this.y = y;
            this.width = width;
            this.action = action;
            this.label = label;
        }

        boolean contains(int mouseX, int mouseY) {
            return mouseX >= x && mouseX < x + width && mouseY >= y && mouseY < y + 18;
        }

        void draw(FontRenderer font, int mouseX, int mouseY) {
            boolean hover = contains(mouseX, mouseY);
            Gui.drawRect(x, y, x + width, y + 18, hover ? GOLD : 0xff8d7750);
            Gui.drawRect(x + 1, y + 1, x + width - 1, y + 17, hover ? 0xff4b3c28 : 0xff2c251c);
            font.drawStringWithShadow(label, x + (width - font.getStringWidth(label)) / 2, y + 5, CREAM);
        }
    }
}
