package xtdpotato.xero_quest_journal.client;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;
import xtdpotato.xero_quest_journal.core.network.AdventureProfileNetwork;
import xtdpotato.xero_quest_journal.core.network.AdventureProfileNetwork.LookRequest;
import xtdpotato.xero_quest_journal.core.network.AdventureProfileNetwork.LookState;
import xtdpotato.xero_quest_journal.core.network.QuestClientInbox;
import xtdpotato.xero_quest_journal.core.runtime.AdventureLooks;
import xtdpotato.xero_quest_journal.core.runtime.AdventureLooks.Appearance;
import xtdpotato.xero_quest_journal.core.runtime.AdventureLooks.Choice;
import xtdpotato.xero_quest_journal.core.runtime.AdventureLooks.Entry;

import java.util.ArrayList;
import java.util.List;

import static xtdpotato.xero_quest_journal.client.AdventureProfileScreen.text;

final class AdventureLookScreen extends AnimatedQuestScreen {
    private static final int CELL = 60, GAP = 5;
    private static long nextToken;
    private final AdventureProfileScreen owner;
    private final Screen parent;
    private final ButtonStyleSheet styles = ButtonStyleSheet.load();
    private final ClientQuestPlayers faces = new ClientQuestPlayers();
    private final ElasticScroll scroll = new ElasticScroll();
    private LookState state;
    private StyledButton use;
    private EditorIconButton edit, retake;
    private boolean frame, initial = true;
    private String selected = "", status = "";
    private int refresh;
    private long token;
    private int pressed = -1;
    private double pressY, pressScroll;
    private boolean dragged;

    AdventureLookScreen(AdventureProfileScreen owner, Screen parent) {
        super(text("avatar"));
        this.owner = owner;
        this.parent = parent;
    }

    static boolean supported(Minecraft game) {
        var connection = game.getConnection();
        return connection != null && connection.hasChannel(LookRequest.TYPE.id())
                && connection.hasChannel(LookState.TYPE.id());
    }

    static long send(int action, String id, boolean frame, String photo, Entry entry) {
        long token = ++nextToken;
        PacketDistributor.sendToServer(new LookRequest(token, action, id, frame, photo, entry));
        return token;
    }

    void upload(String photo) {
        frame = false;
        selected = AdventureLooks.PHOTO;
        request(AdventureProfileNetwork.PHOTO, "", photo, null);
    }

    private void request(int action, String id, String photo, Entry entry) {
        if (supported(minecraft)) {
            token = send(action, id, frame, photo, entry);
            refresh = 0;
        }
    }

    private int wide() { return Math.min(544, width - 18); }
    private int tall() { return Math.min(292, height - 16); }
    private int x() { return (width - wide()) / 2; }
    private int y() { return (height - tall()) / 2; }
    private int right() { return x() + wide(); }
    private int bottom() { return y() + tall(); }
    private int gridX() { return x() + 13; }
    private int gridY() { return y() + 50; }
    private int gridEnd() { return x() + wide() * 62 / 100; }
    private int gridBottom() { return bottom() - 13; }
    private int columns() { return Math.max(1, (gridEnd() - gridX() + GAP) / (CELL + GAP)); }
    private int cellWidth() { return (gridEnd() - gridX() - (columns() - 1) * GAP) / columns(); }
    private int detailX() { return gridEnd() + 13; }
    private int detailWidth() { return right() - detailX() - 13; }
    private int center() { return detailX() + detailWidth() / 2; }

    @Override public boolean isPauseScreen() { return false; }
    @Override protected boolean isModalScreen() { return true; }
    @Override protected boolean modalFadeOnly() { return true; }
    @Override protected Viewport popupBounds() { return viewport(x(), y(), right(), bottom()); }
    @Override protected void renderModalBackground(GuiGraphics g, float delta) { parent.render(g, -10000, -10000, delta); }
    @Override public void onClose() { closeTo(parent); }

    @Override protected void init() {
        clearWidgets();
        int tab = Math.min(120, (wide() - 70) / 2);
        addRenderableWidget(JournalOverlayArt.action(x() + 12, y() + 11, tab, text("avatar_tab"),
                () -> switchTab(false), styles, "look-avatar", !frame, "adventure_avatar"));
        addRenderableWidget(JournalOverlayArt.action(x() + 18 + tab, y() + 11, tab, text("frame_tab"),
                () -> switchTab(true), styles, "look-frame", frame, "photo_frame"));
        addRenderableWidget(new EditorIconButton(right() - 34, y() + 11, text("close"),
                this::onClose, styles, "look-close", "close").plated());
        edit = addRenderableWidget(new EditorIconButton(right() - 61, y() + 11, text("edit"),
                () -> {
                    var choice = selected();
                    if (choice != null && !choice.entry().id().isEmpty() && !choice.entry().id().equals(AdventureLooks.PHOTO))
                        minecraft.setScreen(new Editor(choice.entry()));
                }, styles, "look-edit", "edit").plated());
        use = addRenderableWidget(JournalOverlayArt.action(detailX(), bottom() - 37, detailWidth(),
                text("look_use"), this::use, styles, "look-use", true));
        retake = addRenderableWidget(new EditorIconButton(detailX(), bottom() - 63, text("look_take"),
                this::openCamera, styles, "look-retake", "photo_camera").plated());
        if (state == null && token == 0) request(AdventureProfileNetwork.CATALOG, "", "", null);
        controls();
    }

    @Override public void tick() {
        super.tick();
        if (isClosing()) return;
        accept();
        if (++refresh >= 40) request(AdventureProfileNetwork.CATALOG, "", "", null);
    }

    private void accept() {
        var next = QuestClientInbox.takeAdventureLook();
        if (next != null && next.token() == token) {
            state = next;
            if (!next.result().isEmpty()) {
                status = next.result();
                if (status.equals("saved")) owner.appearanceChanged();
            }
            if (initial || selected() == null) selected = equipped();
            initial = false;
        }
        controls();
    }

    private void switchTab(boolean next) {
        if (frame == next) return;
        frame = next;
        selected = equipped();
        status = "";
        scroll.jump(0);
        init();
    }

    private List<Choice> choices() {
        var rows = new ArrayList<Choice>();
        rows.add(new Choice(new Entry("", frame, "", "", "", 0, true), true));
        if (!frame) rows.add(new Choice(new Entry(AdventureLooks.PHOTO, false, "", "", "", 0, true), true));
        if (state != null)
            for (var entry : state.choices()) if (entry.entry().frame() == frame) rows.add(entry);
        return rows;
    }

    private String equipped() { return state == null ? "" : frame ? state.selected().frame() : state.selected().avatar(); }
    private Choice selected() {
        for (var choice : choices()) if (choice.entry().id().equals(selected)) return choice;
        return null;
    }

    private void controls() {
        var choice = selected();
        if (use == null || choice == null) return;
        boolean photo = selected.equals(AdventureLooks.PHOTO);
        boolean takePhoto = photo && (state == null || state.selected().photo().isEmpty());
        use.setMessage(text(takePhoto ? "look_take" : selected.equals(equipped()) ? "look_equipped" : "look_use"));
        use.active = state != null && choice.unlocked() && (takePhoto || !selected.equals(equipped()));
        edit.visible = ClientEditMode.enabled() && minecraft.player != null && minecraft.player.hasPermissions(2)
                && !selected.isEmpty() && !photo;
        retake.visible = photo && !takePhoto;
    }

    private void use() {
        if (!use.active) return;
        if (selected.equals(AdventureLooks.PHOTO) && state.selected().photo().isEmpty()) openCamera();
        else request(AdventureProfileNetwork.EQUIP, selected, "", null);
    }

    private void openCamera() { minecraft.setScreen(new AdventureCameraScreen(this, true)); }

    private Component name(Choice choice) {
        var entry = choice.entry();
        if (entry.id().isEmpty()) return text(frame ? "look_no_frame" : "avatar_0");
        if (entry.id().equals(AdventureLooks.PHOTO)) return text("look_photo");
        return Component.translatableWithFallback(entry.name(), entry.name());
    }

    private Appearance preview(Choice choice, boolean useFrame) {
        var entry = choice.entry();
        if (frame) {
            var profile = owner.currentAppearance();
            return new Appearance(profile.avatar(), entry.icon(), profile.photo());
        }
        return new Appearance(entry.id().equals(AdventureLooks.PHOTO) ? AdventureLooks.PHOTO : entry.icon(),
                useFrame ? owner.currentAppearance().frame() : "", state == null ? "" : state.selected().photo());
    }

    @Override protected void renderContents(GuiGraphics g, int mx, int my, float delta) {
        JournalOverlayArt.panel(g, x(), y(), wide(), tall());
        JournalOverlayArt.header(g, x() + 5, y() + 5, wide() - 10, 35);
        JournalOverlayArt.rounded(g, gridX() - 3, gridY() - 3, gridEnd() - gridX() + 6,
                gridBottom() - gridY() + 6, 6, JournalOverlayArt.CONTROL_PLATE);
        var rows = choices();
        scroll.limit(((rows.size() + columns() - 1) / columns()) * (CELL + GAP) - GAP - (gridBottom() - gridY()));
        if (!inputBlocked()) scroll.advance(ClientPreferences.get().reducedMotion);
        int hovered = indexAt(mx, my);
        g.enableScissor(gridX(), gridY(), gridEnd(), gridBottom());
        for (int i = 0; i < rows.size(); i++) {
            int cx = gridX() + i % columns() * (cellWidth() + GAP);
            int cy = gridY() + i / columns() * (CELL + GAP) - scroll.pixels();
            if (cy + CELL <= gridY() || cy >= gridBottom()) continue;
            var choice = rows.get(i);
            boolean marked = selected.equals(choice.entry().id());
            boolean used = choice.entry().id().equals(equipped());
            JournalOverlayArt.rounded(g, cx, cy, cellWidth(), CELL, 5, JournalOverlayArt.listSurface(marked, hovered == i));
            if (marked || hovered == i)
                g.renderOutline(cx + 1, cy + 1, cellWidth() - 2, CELL - 2, JournalOverlayArt.titleColor());
            drawPortrait(g, choice, cx + (cellWidth() - 28) / 2, cy + 6, 28, false);
            if (!choice.unlocked()) {
                g.pose().pushPose();
                g.pose().translate(0, 0, 300);
                JournalOverlayArt.rounded(g, cx + (cellWidth() - 33) / 2, cy + 4, 33, 32, 4, 0x66000000);
                JournalNavButton.drawIcon(g, "photo_lock", cx + (cellWidth() - 12) / 2, cy + 14, 12, 0xFFFAFAFA);
                g.pose().popPose();
            }
            centered(g, name(choice), cx + cellWidth() / 2, cy + 40, cellWidth() - 6, JournalOverlayArt.titleColor());
            if (used) centered(g, text("look_equipped"), cx + cellWidth() / 2, cy + 50,
                    cellWidth() - 4, JournalOverlayArt.mutedText());
        }
        g.disableScissor();
        var choice = selected();
        if (choice != null) {
            int size = Math.min(78, Math.min(detailWidth() - 10, Math.max(24, tall() - 159)));
            int top = y() + 58;
            JournalOverlayArt.rounded(g, center() - size / 2 - 7, top - 7, size + 14, size + 14,
                    7, JournalOverlayArt.headerColor());
            drawPortrait(g, choice, center() - size / 2, top, size, true);
            int baseline = top + size + 13;
            centered(g, name(choice).copy().withStyle(ChatFormatting.BOLD), center(), baseline,
                    detailWidth(), JournalOverlayArt.titleColor());
            var condition = choice.entry().condition().isBlank()
                    ? text(state == null ? "loading" : choice.unlocked() ? "look_available" : "look_locked")
                    : Component.translatableWithFallback(choice.entry().condition(), choice.entry().condition());
            int lineY = baseline + 14;
            for (var line : font.split(condition, detailWidth() - 4)) {
                if (lineY + font.lineHeight > bottom() - 68) break;
                g.drawString(font, line, center() - font.width(line) / 2, lineY, JournalOverlayArt.mutedText(), false);
                lineY += 11;
            }
            if (!status.isEmpty())
                centered(g, text(status), center(), bottom() - 62, detailWidth(), JournalOverlayArt.titleColor());
        }
        super.renderContents(g, mx, my, delta);
    }

    private void drawPortrait(GuiGraphics g, Choice choice, int x, int y, int size, boolean previewFrame) {
        var look = preview(choice, previewFrame);
        if (look.avatar().equals(AdventureLooks.PHOTO) && look.photo().isEmpty())
            JournalNavButton.drawIcon(g, "photo_camera", x + size / 4, y + size / 4, size / 2, JournalOverlayArt.titleColor());
        else if (minecraft.player != null) AdventurePortrait.draw(g, faces, minecraft.player.getUUID(), look, x, y, size);
    }

    private void centered(GuiGraphics g, Component message, int x, int y, int width, int color) {
        JournalOverlayArt.centeredFit(g, font, message, x, y, width, color);
    }

    private boolean inGrid(double x, double y) {
        return x >= gridX() && x < gridEnd() && y >= gridY() && y < gridBottom();
    }

    private int indexAt(double x, double y) {
        if (!inGrid(x, y)) return -1;
        int dx = (int) x - gridX(), dy = (int) y - gridY() + scroll.pixels();
        if (dy < 0 || dy % (CELL + GAP) >= CELL || dx % (cellWidth() + GAP) >= cellWidth()) return -1;
        int index = dy / (CELL + GAP) * columns() + dx / (cellWidth() + GAP);
        return index < choices().size() ? index : -1;
    }

    @Override public boolean mouseScrolled(double x, double y, double horizontal, double distance) {
        if (!inputBlocked() && inGrid(x, y)) {
            scroll.wheel(distance * 32);
            return true;
        }
        return super.mouseScrolled(x, y, horizontal, distance);
    }

    @Override public boolean mouseClicked(double x, double y, int button) {
        if (!inputBlocked() && button == 0 && inGrid(x, y)) {
            pressed = indexAt(x, y);
            pressY = y;
            pressScroll = scroll.position();
            dragged = false;
            return true;
        }
        return super.mouseClicked(x, y, button);
    }

    @Override public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        if (!inputBlocked() && button == 0 && (pressed >= 0 || dragged)) {
            if (!dragged && Math.abs(y - pressY) >= 4) {
                dragged = true;
                scroll.begin();
            }
            if (dragged) scroll.drag(pressScroll + pressY - y);
            return true;
        }
        return super.mouseDragged(x, y, button, dx, dy);
    }

    @Override public boolean mouseReleased(double x, double y, int button) {
        if (button == 0 && (pressed >= 0 || dragged)) {
            int index = indexAt(x, y);
            if (!inputBlocked() && !dragged && index >= 0 && pressed == index) select(index);
            scroll.release(dragged);
            pressed = -1;
            dragged = false;
            return true;
        }
        return super.mouseReleased(x, y, button);
    }

    private void select(int index) {
        selected = choices().get(index).entry().id();
        status = "";
        clearFocus();
        controls();
    }

    @Override public boolean keyPressed(int key, int scan, int mods) {
        if (inputBlocked()) return true;
        int step = switch (key) {
            case GLFW.GLFW_KEY_LEFT -> -1;
            case GLFW.GLFW_KEY_RIGHT -> 1;
            case GLFW.GLFW_KEY_UP -> -columns();
            case GLFW.GLFW_KEY_DOWN -> columns();
            default -> 0;
        };
        if (step != 0 && getFocused() == null) {
            var rows = choices();
            int index = Math.clamp(rows.indexOf(selected()) + step, 0, rows.size() - 1);
            select(index);
            int row = index / columns() * (CELL + GAP);
            if (row < scroll.pixels()) scroll.to(row);
            else if (row + CELL > scroll.pixels() + gridBottom() - gridY())
                scroll.to(row + CELL - (gridBottom() - gridY()));
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    private final class Editor extends AnimatedQuestScreen {
        private final Entry original;
        private final EditBox[] fields = new EditBox[4];
        private boolean unlocked, deleting;

        Editor(Entry entry) {
            super(text("edit"));
            original = entry;
            unlocked = entry.unlockedByDefault();
        }

        private int w() { return Math.min(340, width - 18); }
        private int lx() { return (width - w()) / 2; }
        private int ty() { return Math.max(4, (height - 224) / 2); }
        @Override public boolean isPauseScreen() { return false; }
        @Override protected boolean isModalScreen() { return true; }
        @Override protected boolean modalFadeOnly() { return true; }
        @Override protected Viewport popupBounds() { return viewport(lx(), ty(), lx() + w(), ty() + 224); }
        @Override protected void renderModalBackground(GuiGraphics g, float d) {
            AdventureLookScreen.this.render(g, -10000, -10000, d);
        }
        @Override public void onClose() { closeTo(AdventureLookScreen.this); }

        @Override protected void init() {
            clearWidgets();
            String[] keys = {"look_name", "look_icon", "look_condition", "look_order"};
            String[] values = {original.name(), original.icon(), original.condition(), Integer.toString(original.order())};
            int[] lengths = {64, 96, 180, 11};
            for (int i = 0; i < fields.length; i++) {
                var previous = fields[i];
                fields[i] = addRenderableWidget(new EditBox(font, lx() + 13, ty() + 45 + i * 31, w() - 26, 17, text(keys[i])));
                fields[i].setMaxLength(lengths[i]);
                fields[i].setValue(previous == null ? values[i] : previous.getValue());
            }
            var access = addRenderableWidget(JournalOverlayArt.action(lx() + 13, ty() + 166, (w() - 30) * 2 / 3,
                    text(unlocked ? "look_default_open" : "look_default_closed"), () -> {
                        unlocked = !unlocked;
                        init();
                    }, styles, "look-default", unlocked, "photo_lock"));
            access.setTooltip(net.minecraft.client.gui.components.Tooltip.create(access.getMessage()));
            addRenderableWidget(JournalOverlayArt.action(lx() + w() - (w() - 30) / 3 - 13, ty() + 166,
                    (w() - 30) / 3, text(deleting ? "look_remove_confirm" : "look_remove"), () -> {
                        if (!deleting) {
                            deleting = true;
                            init();
                            return;
                        }
                        request(AdventureProfileNetwork.REMOVE_ENTRY, original.id(), "", null);
                        onClose();
                    }, styles, "look-remove", false));
            addRenderableWidget(JournalOverlayArt.action(lx() + 13, ty() + 193, (w() - 32) / 2,
                    text("cancel"), this::onClose, styles, "look-cancel", false));
            addRenderableWidget(JournalOverlayArt.action(lx() + w() / 2 + 3, ty() + 193, (w() - 32) / 2,
                    text("confirm"), this::save, styles, "look-save", true));
        }

        private void save() {
            int order;
            try { order = Integer.parseInt(fields[3].getValue()); }
            catch (NumberFormatException exception) { fields[3].setTextColor(0xFFFF7777); return; }
            var icon = net.minecraft.resources.ResourceLocation.tryParse(fields[1].getValue());
            if (icon == null || !net.minecraft.core.registries.BuiltInRegistries.ITEM.containsKey(icon)
                    || icon.equals(net.minecraft.resources.ResourceLocation.withDefaultNamespace("air"))) {
                fields[1].setTextColor(0xFFFF7777);
                return;
            }
            if (fields[0].getValue().isBlank()) { fields[0].setTextColor(0xFFFF7777); return; }
            var updated = new Entry(original.id(), original.frame(), fields[0].getValue(), icon.toString(),
                    fields[2].getValue(), order, unlocked);
            request(AdventureProfileNetwork.UPDATE_ENTRY, original.id(), "", updated);
            onClose();
        }

        @Override protected void renderContents(GuiGraphics g, int mx, int my, float delta) {
            JournalOverlayArt.panel(g, lx(), ty(), w(), 224);
            g.drawString(font, getTitle().copy().withStyle(ChatFormatting.BOLD), lx() + 13, ty() + 13,
                    JournalOverlayArt.titleColor(), false);
            for (var field : fields) if (field != null)
                g.drawString(font, field.getMessage(), field.getX(), field.getY() - 10, JournalOverlayArt.mutedText(), false);
            super.renderContents(g, mx, my, delta);
        }
    }
}
