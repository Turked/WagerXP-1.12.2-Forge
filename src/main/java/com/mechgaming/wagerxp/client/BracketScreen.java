package com.mechgaming.wagerxp.client;

import com.mechgaming.wagerxp.Tournament;
import com.mechgaming.wagerxp.Tournament.Match;
import java.io.IOException;
import net.minecraft.client.audio.PositionedSoundRecord;
import net.minecraft.init.SoundEvents;
import net.minecraft.client.network.NetworkPlayerInfo;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.util.ResourceLocation;
import org.lwjgl.opengl.GL11;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

import static com.mechgaming.wagerxp.BracketPacket.*;

final class BracketScreen extends GuiScreen {
    // Scope camera memory to this connection. Identically named tournaments
    // on different servers must not share a position.
    private static final Map<net.minecraft.client.network.NetHandlerPlayClient, Map<String, Camera>> CAMERAS =
            new WeakHashMap<>();

    private static final class Camera {
        final float x, y, zoom;
        final int selected;

        Camera(BracketScreen screen) {
            x = screen.panX;
            y = screen.panY;
            zoom = screen.zoom;
            selected = screen.selected;
        }

        void restore(BracketScreen screen) {
            screen.panX = screen.targetX = x;
            screen.panY = screen.targetY = y;
            screen.zoom = screen.targetZoom = zoom;
            screen.selected = selected;
        }
    }

    private static final int W = 476, H = 274;
    private static final int DIM = 0x404040, PAPER = 0xffffff, MINT = 0x207020, TITLE = 0x303030;
    private static final ResourceLocation OAK = new ResourceLocation("textures/blocks/planks_oak.png");
    private static final ResourceLocation WIDGETS = new ResourceLocation("textures/gui/widgets.png");
    private static final int MAP_Y = 34, MAP_H = 208;
    private static final ResourceLocation STONE = new ResourceLocation("textures/gui/advancements/backgrounds/stone.png");
    private static final ResourceLocation WINDOW = new ResourceLocation("textures/gui/advancements/window.png");
    private final List<String> online = new ArrayList<>(), seeds = new ArrayList<>(), assignments = new ArrayList<>();
    private final List<Hit> hits = new ArrayList<>();
    private final Map<Integer, Node> nodes = new LinkedHashMap<>();
    private boolean draft, preview, doubles, owner, manage, dragging, moved;
    private int selected, side, pending = -1, slot = -1, dragX, dragY, boardWidth, boardHeight, divider;
    private float panX, panY, targetX, targetY, zoom = 1, targetZoom = 1, scroll, targetScroll;
    private long lastFrame, token;
    private int xp;
    private String tooltip;
    private GuiTextField search;
    private int mx, my;
    private float scale, x0, y0;
    private Tournament event;
    private GuiTextField name, stake;
    private String notice = "";
    private int timer;

    static void receive(NBTTagCompound tag) {
        Minecraft mc = Minecraft.getMinecraft();
        if (tag.hasKey("published")) {
            if (mc.currentScreen instanceof BracketScreen) {
                BracketScreen current = (BracketScreen) mc.currentScreen;
                if (current.draft && current.token == tag.getLong("published")) {
                    current.token = 0;
                    mc.displayGuiScreen(null);
                }
            }
            return;
        }
        boolean open = tag.getBoolean("open");
        if (!open && !(mc.currentScreen instanceof BracketScreen)) return;
        BracketScreen screen = open ? new BracketScreen() : (BracketScreen) mc.currentScreen;
        screen.token = tag.getLong("token");
        screen.owner = tag.getBoolean("owner");
        screen.xp = tag.getInteger("balance");
        screen.draft = tag.hasKey("online");
        if (screen.draft) {
            screen.online.clear();
            NBTTagList list = tag.getTagList("online", 8);
            for (int i = 0; i < list.tagCount(); i++) screen.online.add(list.getStringTagAt(i));
            Collections.sort(screen.online, String.CASE_INSENSITIVE_ORDER);
        } else {
            screen.event = Tournament.read(tag);
            if (open) {
                Camera camera = CAMERAS.getOrDefault(mc.getConnection(), Collections.emptyMap()).get(screen.event.name);
                if (camera != null) camera.restore(screen);
            }
            screen.layout();
            screen.pending = -1;
            if (screen.event.ended()) {
                screen.manage = false;
                screen.timer = 0;
            }
        }
        if (!tag.getString("notice").isEmpty() && (screen.draft || !screen.event.ended())) {
            screen.notice = tag.getString("notice");
            screen.timer = 90;
            if (screen.draft) screen.reject();
        }
        if (open) {
            if (mc.currentScreen instanceof BracketScreen) ((BracketScreen) mc.currentScreen).token = 0;
            mc.displayGuiScreen(screen);
        }
    }

    public void initGui() {
        scale = Math.min(1, Math.min((width - 6f) / W, (height - 6f) / H));
        x0 = (width - W * scale) / 2;
        y0 = (height - H * scale) / 2;
        if (name == null) {
            search = new GuiTextField(3, fontRenderer, 329, 79, 128, 14);
            name = new GuiTextField(1, fontRenderer, 15, 34, 284, 18);
            name.setMaxStringLength(40);
            name.setFocused(draft);
            stake = new GuiTextField(2, fontRenderer, 324, 151, 136, 16);
            stake.setMaxStringLength(10);
            stake.setValidator(value -> value.matches("[0-9]*"));
            stake.setText("1");
        }
    }

    public boolean doesGuiPauseGame() { return false; }

    public void onGuiClosed() {
        if (mc.getConnection() == null) return;
        if (!draft && event != null) {
            CAMERAS.computeIfAbsent(mc.getConnection(), key -> new HashMap<>()).put(event.name, new Camera(this));
        }
        if (token != 0) submit(CLOSE);
    }

    public void updateScreen() {
        search.updateCursorCounter();
        name.updateCursorCounter();
        stake.updateCursorCounter();
        if (timer > 0) timer--;
    }

    public void drawScreen(int x, int y, float partial) {
        drawDefaultBackground();
        mx = local(x, x0);
        my = local(y, y0);
        hits.clear();
        GlStateManager.pushMatrix();
        GlStateManager.translate(x0, y0, 0);
        GlStateManager.scale(scale, scale, 1);
        try {
            tooltip = null;
            animate();
            window();
            if (!draft || preview) {
                String info = draft ? seeds.size() + " entrants" : xp + " XP available";
                String suffix = preview ? " (Preview)" : "";
                label(fontRenderer.trimStringToWidth(event.name, 410 - fontRenderer.getStringWidth(info + suffix)) + suffix, 13, 14, TITLE);
                right(info, 433, 14, DIM);
            }
            button(444, 8, 22, 20, "x", false, () -> mc.displayGuiScreen(null));
            if (draft && !preview) roster();
            else bracket();
            if (timer > 0) {
                box(9, 249, 458, 17, 0xffc6c6c6);
                center(notice, 238, 254, TITLE);
            }
        } finally {
            GL11.glDisable(GL11.GL_SCISSOR_TEST);
            GlStateManager.popMatrix();
        }
        if (tooltip != null) drawHoveringText(tooltip, x, y);
    }

    private void animate() {
        long now = System.nanoTime();
        float fraction = 1 - (float) Math.exp(-Math.min(0.1, (now - lastFrame) / 1e9) * 16);
        lastFrame = now;
        zoom += (targetZoom - zoom) * fraction;
        targetX = clamp(targetX, boardWidth * targetZoom - 296);
        targetY = clamp(targetY, boardHeight * targetZoom - MAP_H);
        panX += (targetX - panX) * fraction;
        panY += (targetY - panY) * fraction;
        scroll += (targetScroll - scroll) * fraction;
    }

    private static float clamp(float n, float max) { return Math.max(0, Math.min(n, max)); }

    private void clip(int x, int y, int w, int h) {
        float sx = mc.displayWidth / (float) width, sy = mc.displayHeight / (float) height;
        GL11.glEnable(GL11.GL_SCISSOR_TEST);
        GL11.glScissor(Math.round((x0 + x * scale) * sx), mc.displayHeight - Math.round((y0 + (y + h) * scale) * sy),
                Math.round(w * scale * sx), Math.round(h * scale * sy));
    }

    private void roster() {
        label("Tournament name", 14, 16, DIM);
        name.drawTextBox();
        button(323, 33, 138, 20, doubles ? "Double elimination" : "Single elimination", false, () -> doubles = !doubles);
        label("Roster: click to add", 14, 64, DIM);
        list(15, 80, 284, 158, online, false);
        label("Selected players", 323, 82, DIM);
        right(seeds.size() + " / 32", 461, 82, TITLE);
        boolean full = !seeds.isEmpty() && seeds.size() >= Math.min(online.size(), Tournament.LIMIT);
        button(323, 98, 138, 20, full ? "Deselect All" : "Select All", false, () -> {
            if (full) {
                seeds.clear();
                return;
            }
            for (String user : online) {
                if (seeds.size() >= Tournament.LIMIT) break;
                if (!seeds.contains(user)) seeds.add(user);
            }
        });
        button(323, 218, 138, 20, "Preview >", false, () -> {
            if (seeds.size() < 2 || name.getText().trim().isEmpty()) {
                warn("Enter a name and select at least two participants.");
                return;
            }
            preview = true;
            timer = selected = 0;
            panX = panY = targetX = targetY = 0;
            zoom = targetZoom = 1;
            shuffle();
        });
        label("Select 2 to 32 participants. Scroll to browse the roster.", 15, 254, DIM);
    }

    private void reject() {
        mc.getSoundHandler().playSound(PositionedSoundRecord.getMasterRecord(SoundEvents.ENTITY_VILLAGER_NO, 1f));
    }

    private void warn(String text) { reject(); notice = text; timer = 60; }

    private void list(int x, int y, int w, int h, List<String> options, boolean picker) {
        targetScroll = clamp(targetScroll, options.size() * 19 - h);
        box(x - 1, y - 1, w + 2, h + 2, 0xff373737);
        clip(x, y, w, h);
        mc.getTextureManager().bindTexture(OAK);
        GlStateManager.color(1, 1, 1, 1);
        drawModalRectWithCustomSizedTexture(x, y, 0, 0, w, h, 32, 32);
        box(x, y, w, h, 0x65000000);
        for (int i = 0; i < options.size(); i++) {
            int top = y + 19 * i - Math.round(scroll);
            if (top + 19 <= y || top >= y + h) continue;
            String user = options.get(i);
            boolean picked = picker ? assignments.get(slot).equals(user) : seeds.contains(user);
            boolean hover = inside(x, y, w, h) && inside(x, top, w, 19);
            if (hover || picked) box(x, top, w, 19, hover ? 0xbb536ab0 : 0xa435792a);
            head(user, x + 4, top + 3);
            fontRenderer.drawStringWithShadow(user, x + 20, top + 5, PAPER);
            if (picked) right(picker ? "*" : "Selected", x + w - 12, top + 5, 0xbaff91);
            int start = Math.max(top, y);
            hits.add(new Hit(x, start, w, Math.min(y + h, top + 19) - start, () -> {
                if (picker) {
                    assignments.set(slot, user);
                    updatePreview();
                    closePicker();
                } else if (!seeds.remove(user)) {
                    if (seeds.size() < Tournament.LIMIT) seeds.add(user);
                    else warn("Maximum 32 participants.");
                }
            }));
        }
        GL11.glDisable(GL11.GL_SCISSOR_TEST);
    }

    private void head(String user, int x, int y) {
        NetworkPlayerInfo info = mc.getConnection().getPlayerInfo(user);
        ResourceLocation skin = info == null ? DefaultPlayerSkin.getDefaultSkin(UUID.nameUUIDFromBytes(
                user.getBytes(java.nio.charset.StandardCharsets.UTF_8))) : info.getLocationSkin();
        mc.getTextureManager().bindTexture(skin);
        GlStateManager.color(1, 1, 1, 1);
        drawScaledCustomSizeModalRect(x, y, 8, 8, 8, 8, 12, 12, 64, 64);
        GlStateManager.enableBlend();
        drawScaledCustomSizeModalRect(x, y, 40, 8, 8, 8, 12, 12, 64, 64);
    }

    private void shuffle() {
        assignments.clear();
        assignments.addAll(seeds);
        Collections.shuffle(assignments);
        closePicker();
        updatePreview();
    }

    private void updatePreview() {
        timer = 0;
        event = new Tournament(name.getText().trim(), assignments, doubles);
        layout();
    }

    private boolean invalid(int index) {
        if (index < 0 || index >= assignments.size()) return false;
        String user = assignments.get(index);
        return !seeds.contains(user) || Collections.frequency(assignments, user) != 1;
    }

    private void closePicker() {
        slot = -1;
        search.setFocused(false);
        scroll = targetScroll = 0;
    }

    private void edit() {
        if (selected >= 0) label("Match #" + (selected + 1), 323, 43, TITLE);
        if (slot >= 0) {
            button(404, 36, 55, 18, "Cancel", false, this::closePicker);
            label("Search participants", 327, 62, DIM);
            search.drawTextBox();
            List<String> options = new ArrayList<>();
            for (String user : seeds) if (user.toLowerCase(Locale.ROOT).contains(search.getText().toLowerCase(Locale.ROOT))) options.add(user);
            list(325, 99, 134, 140, options, true);
            return;
        }
        for (int i = 0; selected >= 0 && i < 2; i++) {
            Match m = event.matches.get(selected);
            int ref = i == 0 ? m.left : m.right;
            int y = 59 + i * 24;
            if (ref >= 0 && ref < Tournament.LIMIT) {
                String user = assignments.get(ref);
                button(323, y, 138, 20, user.isEmpty() ? "Choose player" : user, false, () -> {
                    slot = ref;
                    search.setText("");
                    search.setFocused(true);
                    scroll = targetScroll = 0;
                });
                if (invalid(ref)) box(324, y + 1, 3, 18, 0xffff3030);
                if (!user.isEmpty()) head(user, 327, y + 4);
            } else label(event.source(ref), 327, y + 6, DIM);
        }
        button(323, 119, 66, 20, "Clear", false, () -> {
            Collections.fill(assignments, "");
            updatePreview();
        });
        button(395, 119, 66, 20, "Shuffle", false, this::shuffle);
        boolean ok = true;
        for (int i = 0; i < assignments.size(); i++) if (invalid(i)) ok = false;
        if (!ok) label("Fix red assignments", 323, 153, 0xaa0000);
        button(323, 193, 138, 20, "Publish", false, ok, () -> submit(PUBLISH));
        button(323, 218, 138, 20, "< Back", false, () -> { preview = false; timer = 0; closePicker(); });
    }

    private static final class Node {
        final int x, y;
        Node(int x, int y) { this.x = x; this.y = y; }
    }

    private void layout() {
        nodes.clear();
        Map<String, List<Integer>> upper = new LinkedHashMap<>(), lower = new LinkedHashMap<>();
        for (int i = 0; i < event.matches.size(); i++) {
            Match m = event.matches.get(i);
            if (m.round.startsWith("Reset") && m.a == Tournament.UNKNOWN) continue;
            (m.round.startsWith("Lower") ? lower : upper).computeIfAbsent(m.round, k -> new ArrayList<>()).add(i);
        }
        boardWidth = 0;
        divider = section(upper, 0);
        boardHeight = lower.isEmpty() ? divider : section(lower, divider + 7);
        if (selected >= 0 && !nodes.containsKey(selected)) selected = -1;
    }

    private int section(Map<String, List<Integer>> columns, int top) {
        int rows = 1;
        for (List<Integer> group : columns.values()) rows = Math.max(rows, group.size());
        int h = rows * 64;
        int x = top == 0 ? 8 : 156;
        for (List<Integer> group : columns.values()) {
            // The grand final follows both tracks. Only layout columns move.
            if (event.matches.get(group.get(0)).round.startsWith("Grand")) {
                long rounds = event.matches.stream().map(m -> m.round).filter(r -> r.startsWith("Lower")).distinct().count();
                x = Math.max(x, 156 + 148 * (int) rounds);
            }
            for (int i = 0; i < group.size(); i++) {
                int y = top + 18 + (2 * i + 1) * h / (2 * group.size()) - 25;
                nodes.put(group.get(i), new Node(x, y));
            }
            x += 148;
        }
        boardWidth = Math.max(boardWidth, x - 8);
        return top + 22 + h;
    }

    private void bracket() {
        box(10, MAP_Y - 2, 300, MAP_H + 4, 0xff373737);
        clip(12, MAP_Y, 296, MAP_H);
        mc.getTextureManager().bindTexture(STONE);
        GlStateManager.color(.55f, .55f, .55f, 1);
        drawModalRectWithCustomSizedTexture(12, MAP_Y, 0, 0, 296, MAP_H, 16, 16);
        GlStateManager.color(1, 1, 1, 1);
        GlStateManager.pushMatrix();
        GlStateManager.translate(12 - panX, MAP_Y - panY, 0);
        GlStateManager.scale(zoom, zoom, 1);
        if (event.doubles) for (int x = 0; x < boardWidth; x += 8) box(x, divider, 4, 2, 0xffeeeeee);
        nodes.forEach((index, node) -> {
            if (node.y > divider) return;
            Match match = event.matches.get(index);
            connect(match.left, node, 19);
            connect(match.right, node, 37);
        });
        // Draw lower advancement last so its dotted paths stay on top.
        nodes.forEach((index, node) -> {
            if (node.y <= divider) return;
            Match match = event.matches.get(index);
            connect(match.left, node, 19);
            connect(match.right, node, 37);
        });
        Set<String> headers = new HashSet<>();
        nodes.forEach((index, node) -> {
            Match match = event.matches.get(index);
            if (headers.add(match.round)) {
                boolean lower = node.y > divider;
                String label = match.round;
                if (lower) label = "Losers / Round " + label.substring(6);
                else if (event.doubles && !label.contains("final")) label = "Winners / " + label;
                center(label, node.x + 66, (lower ? divider + 7 : 0) + 5, PAPER);
            }
            card(index, match, node);
        });
        GlStateManager.popMatrix();
        GL11.glDisable(GL11.GL_SCISSOR_TEST);
        if (preview) edit();
        else if (selected >= 0) detail(event.matches.get(selected));
        label(event.cancelled ? "Cancelled / Unsettled wagers refunded" : !preview && event.champion >= 0
                ? "Champion: " + event.entry(event.champion) : "", 13, 254, DIM);
    }

    private void connect(int ref, Node to, int offset) {
        if (ref < Tournament.LIMIT) return;
        Node from = nodes.get((ref - Tournament.LIMIT) / 2);
        // Hide drop paths only. The match graph still resolves the original loser references.
        if (from == null || (from.y < divider && to.y > divider)) return;
        boolean dotted = from.y > divider;
        int color = nodes.get(selected) == to ? 0xffacccff : 0xffeeeeee;
        int x = from.x + 132, y = from.y + 26, end = to.y + offset;
        int bend = to.x - (offset == 19 ? 10 : 6);
        line(x, y, bend, y, color, dotted);
        line(bend, y, bend, end, color, dotted);
        line(bend, end, to.x, end, color, dotted);
    }

    private void line(int x, int y, int a, int b, int color, boolean dotted) {
        int length = Math.max(Math.abs(x - a), Math.abs(y - b)) + 2;
        int startX = Math.min(x, a), startY = Math.min(y, b);
        for (int i = 0; i < length; i += dotted ? 6 : length) {
            int size = dotted ? Math.min(length - i, 4) : length;
            if (a == x) box(startX, startY + i, 2, size, color);
            else box(startX + i, startY, size, 2, color);
        }
    }

    private boolean over(Node n) {
        float x = (mx - 12 + panX) / zoom - n.x, y = (my - MAP_Y + panY) / zoom - n.y;
        return inside(12, MAP_Y, 296, MAP_H) && x >= 0 && x < 132 && y >= 0 && y < 51;
    }

    private void card(int index, Match m, Node n) {
        int x = n.x, y = n.y;
        boolean bad = preview && (invalid(m.left) || invalid(m.right));
        boolean hover = over(n);
        if (hover) {
            tooltip = "Match #" + (index + 1) + "   " + event.source(m.left) + " / " + event.source(m.right);
            if (preview && m.left < Tournament.LIMIT) tooltip += "   Click to edit";
        }
        box(x - 1, y - 1, 134, 53, bad ? 0xffff3333 : hover ? 0xffffffff : selected == index ? 0xff96afff : 0xff111111);
        frame(x, y, 132, 51);
        String status = m.b == Tournament.BYE || m.a == Tournament.BYE ? "Bye" : m.done() ? "Complete"
                : event.cancelled ? "Cancelled" : m.countingDown() ? "Locks in " + m.secondsLeft() + "s"
                : m.started ? "Live" : !m.ready() ? "Pending" : preview ? "Edit" : "Open";
        label("#" + (index + 1) + "   " + status, x + 6, y + 5, bad ? 0xaa0000 : DIM);
        for (int i = 0; i < 2; i++) {
            int seed = i == 0 ? m.a : m.b, ref = i == 0 ? m.left : m.right;
            String user = seed == Tournament.UNKNOWN ? event.source(ref) : event.entry(seed);
            int row = y + 16 + 16 * i;
            if (seed >= 0 && !user.isEmpty()) head(user, x + 6, row);
            String pool = m.pool[i] + " XP";
            int space = 103 - fontRenderer.getStringWidth(pool);
            String text = user.isEmpty() ? "Choose..." : user;
            int color = preview && invalid(ref) ? 0xb00000 : seed >= 0 && seed == m.winner ? MINT : TITLE;
            label(fontRenderer.trimStringToWidth(text, space), x + 21, row + 2, color);
            if (m.a != Tournament.BYE && m.b != Tournament.BYE) right(pool, x + 126, row + 2, DIM);
        }
    }

    private void zoom(int direction, int x, int y) {
        float next = Math.max(.25f, Math.min(2, targetZoom * (direction > 0 ? 1.2f : 1 / 1.2f)));
        targetX = (targetX + x) * next / targetZoom - x;
        targetY = (targetY + y) * next / targetZoom - y;
        targetZoom = next;
    }

    private void detail(Match m) {
        label("Match #" + (selected + 1), 323, 48, TITLE);
        if (owner && !event.ended()) button(403, 42, 58, 20, manage ? "Bets" : "Manage", false, () -> {
            manage = !manage;
            pending = -1;
        });
        boolean open = m.bettingOpen(System.currentTimeMillis()) && !event.ended();
        int pick = side;
        for (int i = 0; i < 2; i++) {
            int ix = i;
            int seed = i == 0 ? m.a : m.b;
            button(323, 66 + 24 * i, 138, 20, event.entry(seed), m.done() ? m.winner == seed
                    : (open || manage) && ix == pick, () -> {
                if (open || manage) { side = ix; pending = -1; }
            });
            if (seed >= 0) head(event.entry(seed), 327, 70 + i * 24);
        }
        label((event.cancelled && !m.done() ? "Refunded   " : "Pool   ") + m.total() + " XP", 323, 118, DIM);
        if (manage && !event.ended()) {
            if (m.ready()) {
                if (m.started) {
                    String prefix = "Selected winner: ";
                    String winner = event.entry(side == 0 ? m.a : m.b);
                    int offset = fontRenderer.getStringWidth(prefix);
                    int room = 138 - offset;
                    if (fontRenderer.getStringWidth(winner) > room) {
                        winner = fontRenderer.trimStringToWidth(winner, room - fontRenderer.getStringWidth("...")) + "...";
                    }
                    label(prefix, 323, 139, DIM);
                    label(winner, 323 + offset, 139, MINT);
                }
                if (m.countingDown()) label("Match starts in " + m.secondsLeft() + "s", 323, 164, MINT);
                else action(159, m.started ? "Declare winner" : "Start match", m.started ? WIN : BEGIN);
                action(185, "Void + refund", VOID);
            } else label(m.done() ? "Match complete" : "Awaiting results", 323, 140, DIM);
            action(215, "Cancel tournament", CANCEL_ALL);
        } else {
            String bets = m.mine[0] + " / " + m.mine[1] + " XP";
            if (fontRenderer.getStringWidth("Your bets: " + bets) <= 138) bets = "Your bets: " + bets;
            else if (fontRenderer.getStringWidth(bets) > 138) bets = m.mine[side] + " XP on selection";
            label(bets, 323, 133, DIM);
            if (open && m.mine[side] == 0) {
                stake.drawTextBox();
                int estimate = m.estimate(side, amount());
                label("Est. return: " + estimate + " XP", 323, 178, MINT);
                label(m.countingDown() ? "Locks in " + m.secondsLeft() + "s" : "At the current pool", 323, 191, DIM);
                button(323, 211, 138, 20, "Confirm wager", false, () -> {
                    if (amount() > 0 && amount() <= xp && estimate > 0) submit(BET);
                    else warn("Check your XP and wager amount.");
                });
            } else if (m.done() || event.cancelled) {
                int win = m.winner == m.a ? 0 : 1;
                boolean refund = !m.done() || m.pool[win] == 0;
                int payout = refund ? m.mine[0] + m.mine[1] : m.estimate(win, 0);
                label(m.done() ? "Winner" : "Cancelled", 323, 157, DIM);
                if (m.done()) label(event.entry(m.winner), 323, 171, MINT);
                label((refund ? "Refund: " : "Payout: ") + payout + " XP", 323, 202, DIM);
            } else {
                label(m.started ? "Live / Locked" : open ? "Wager confirmed" : "Awaiting results", 323, 160, DIM);
                if (open) {
                    label("Return: " + m.estimate(side, 0) + " XP", 323, 177, MINT);
                    if (m.countingDown()) label("Locks in " + m.secondsLeft() + "s", 323, 191, DIM);
                    button(323, 211, 138, 20, "Pull wager", false, () -> submit(PULL));
                }
            }
        }
    }

    private void action(int y, String text, int action) {
        button(323, y, 138, 20, pending == action ? "Confirm?" : text, false, () -> {
            if (pending == action) submit(action);
            else pending = action;
        });
    }

    private int amount() {
        try { return Integer.parseInt(stake.getText()); }
        catch (NumberFormatException ignored) { return 0; }
    }

    private void submit(int action) {
        send(token, action, selected, action == PUBLISH ? doubles ? 1 : 0 : side, amount(), name.getText(), assignments);
    }

    protected void keyTyped(char typed, int key) throws IOException {
        if (slot >= 0) {
            if (key == Keyboard.KEY_ESCAPE) closePicker();
            else { search.textboxKeyTyped(typed, key); targetScroll = scroll = 0; }
        } else if (key == Keyboard.KEY_ESCAPE) super.keyTyped(typed, key);
        else if (draft && !preview) name.textboxKeyTyped(typed, key);
        else if (!draft && !manage && selected >= 0) stake.textboxKeyTyped(typed, key);
    }

    public void handleMouseInput() throws IOException {
        super.handleMouseInput();
        int delta = Integer.signum(Mouse.getEventDWheel());
        if (delta != 0) wheel(delta, isCtrlKeyDown(), isShiftKeyDown());
    }

    private void wheel(int delta, boolean ctrl, boolean shift) {
        if ((draft && !preview && inside(15, 80, 284, 158)) || (slot >= 0 && inside(325, 99, 134, 140))) {
            targetScroll -= delta * 45;
        } else if ((!draft || preview) && inside(12, MAP_Y, 296, MAP_H)) {
            if (ctrl) zoom(delta, mx - 12, my - MAP_Y);
            else if (shift || boardHeight * zoom <= MAP_H) targetX -= delta * 55;
            else targetY -= delta * 55;
        }
    }

    protected void mouseClicked(int mouseX, int mouseY, int key) {
        mx = local(mouseX, x0);
        my = local(mouseY, y0);
        if (key != 0) return;
        if (draft && !preview) name.mouseClicked(mx, my, key);
        else if (slot >= 0) search.mouseClicked(mx, my, key);
        else stake.mouseClicked(mx, my, key);
        for (Hit hit : hits) if (inside(hit.x, hit.y, hit.w, hit.h)) {
            hit.action.run();
            return;
        }
        if ((preview || !draft) && inside(12, MAP_Y, 296, MAP_H)) {
            for (Map.Entry<Integer, Node> e : nodes.entrySet()) if (over(e.getValue())) {
                selected = e.getKey();
                closePicker();
                pending = -1;
                side = 0;
                return;
            }
            dragging = true;
            moved = false;
            dragX = mx;
            dragY = my;
            targetX = panX;
            targetY = panY;
        }
    }

    protected void mouseClickMove(int x, int y, int button, long elapsed) {
        if (!dragging || button != 0) return;
        if (!moved && Math.abs(dragX - local(x, x0)) + Math.abs(dragY - local(y, y0)) < 3) return;
        moved = true;
        targetX += dragX - local(x, x0);
        targetY += dragY - local(y, y0);
        dragX = local(x, x0);
        dragY = local(y, y0);
    }

    protected void mouseReleased(int x, int y, int button) {
        if (button != 0 || !dragging) return;
        dragging = false;
        if (moved || Math.abs(dragX - local(x, x0)) + Math.abs(dragY - local(y, y0)) >= 3) return;
        selected = pending = -1;
        if (!draft) timer = 0;
        side = 0;
        closePicker();
        stake.setFocused(false);
    }

    // Stretch the straight edges of the vanilla advancements frame, preserving
    // the pixel-sized corners and the native inset around the map.
    private void window() {
        frame(0, 0, W, H);
        mc.getTextureManager().bindTexture(WINDOW);
        GlStateManager.color(1, 1, 1, 1);
        drawTexturedModalRect(0, 0, 0, 0, 8, 8);
        drawTexturedModalRect(W - 8, 0, 244, 0, 8, 8);
        drawTexturedModalRect(0, H - 8, 0, 132, 8, 8);
        drawTexturedModalRect(W - 8, H - 8, 244, 132, 8, 8);
        drawScaledCustomSizeModalRect(8, 0, 10, 0, 1, 6, W - 16, 6, 256, 256);
        drawScaledCustomSizeModalRect(8, H - 6, 10, 134, 1, 6, W - 16, 6, 256, 256);
        drawScaledCustomSizeModalRect(0, 8, 0, 24, 6, 1, 6, H - 16, 256, 256);
        drawScaledCustomSizeModalRect(W - 6, 8, 246, 24, 6, 1, 6, H - 16, 256, 256);
    }

    private void frame(int x, int y, int w, int h) {
        box(x, y, w, h, 0xff000000);
        box(x + 1, y + 1, w - 2, h - 2, 0xff555555);
        box(x + 1, y + 1, w - 4, h - 4, 0xffffffff);
        box(x + 3, y + 3, w - 6, h - 6, 0xffc6c6c6);
    }

    private int local(int coord, float origin) { return (int) ((coord - origin) / scale); }
    private boolean inside(int x, int y, int w, int h) { return mx >= x && mx < x + w && my >= y && my < y + h; }
    private void box(int x, int y, int w, int h, int color) { drawRect(x, y, x + w, y + h, color); }
    private void label(String s, int x, int y, int color) { fontRenderer.drawString(s, x, y, color); }
    private void center(String s, int x, int y, int color) { label(s, x - fontRenderer.getStringWidth(s) / 2, y, color); }
    private void right(String s, int x, int y, int color) { label(s, x - fontRenderer.getStringWidth(s), y, color); }

    private void button(int x, int y, int w, int h, String text, boolean on, Runnable action) {
        button(x, y, w, h, text, on, true, action);
    }

    // The widget atlas is 200 x 20 per state. Preserve both edges even for odd sizes.
    private void button(int x, int y, int w, int h, String text, boolean on, boolean enabled, Runnable action) {
        boolean hover = inside(x, y, w, h);
        boolean pressed = on || (enabled && hover && Mouse.isButtonDown(0) && !dragging);
        int v = !enabled || pressed ? 46 : hover ? 86 : 66;
        int left = w / 2, right = w - left, top = h / 2, bottom = h - top;
        mc.getTextureManager().bindTexture(WIDGETS);
        GlStateManager.color(1, 1, 1, 1);
        drawTexturedModalRect(x, y, 0, v, left, top);
        drawTexturedModalRect(x + left, y, 200 - right, v, right, top);
        drawTexturedModalRect(x, y + top, 0, v + 20 - bottom, left, bottom);
        drawTexturedModalRect(x + left, y + top, 200 - right, v + 20 - bottom, right, bottom);
        if (pressed) {
            box(x + 1, y + 1, w - 2, 1, 0xff232323);
            box(x + 1, y + 2, 1, h - 3, 0xff232323);
        }
        int color = !enabled ? 0xaaaaaa : hover ? 0xffffa0 : 0xffffff;
        fontRenderer.drawStringWithShadow(text, x + (w - fontRenderer.getStringWidth(text)) / 2,
                y + (h - 8) / 2 + (pressed ? 1 : 0), color);
        GlStateManager.color(1, 1, 1, 1);
        if (hover && hoverText(text) != null) tooltip = hoverText(text);
        hits.add(new Hit(x, y, w, h, enabled ? action : () -> warn("Resolve the highlighted assignments before publishing.")));
    }

    private String hoverText(String text) {
        switch (text) {
            case "Clear": return "Clear pairings and keep participants";
            case "Shuffle": return "Randomize all opening matches";
            default: return null;
        }
    }

    private static final class Hit {
        final int x, y, w, h;
        final Runnable action;
        Hit(int x, int y, int w, int h, Runnable action) {
            this.x = x;
            this.y = y;
            this.w = w;
            this.h = h;
            this.action = action;
        }
    }
}
