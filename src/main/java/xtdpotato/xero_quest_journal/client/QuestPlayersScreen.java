package xtdpotato.xero_quest_journal.client;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;
import xtdpotato.xero_quest_journal.core.model.QuestDefinition;
import xtdpotato.xero_quest_journal.core.network.QuestPlayerNetwork.Player;

import java.util.HashMap;
import java.util.List;

final class QuestPlayersScreen extends AnimatedQuestScreen {
    private static final String PREFIX = "screen.xero_quest_journal.";
    private static final int ROW_HEIGHT = 35, ROW_STEP = 38;
    private final QuestScreen parent;
    private final QuestDefinition quest;
    private final ClientQuestPlayers data;
    private List<Player> players = List.of();
    private int firstRow;
    private Player editing;
    private EditBox noteField;

    QuestPlayersScreen(QuestScreen parent, QuestDefinition quest, ClientQuestPlayers data) {
        super(label("title"));
        this.parent = parent;
        this.quest = quest;
        this.data = data;
    }

    static Component label(String key, Object... args) {
        return Component.translatable(PREFIX + "players." + key, args);
    }

    private int panelWidth() { return Math.min(402, width - 24); }
    private int panelHeight() { return Math.min(314, height - 24); }
    private int left() { return (width - panelWidth()) / 2; }
    private int top() { return (height - panelHeight()) / 2; }
    private int bottom() { return top() + panelHeight(); }
    private int rowsTop() { return top() + 55; }
    private int rowsPerPage() { return Math.max(1, (bottom() - 42 - rowsTop()) / ROW_STEP); }
    private int lastOffset() { return Math.max(0, players.size() - rowsPerPage()); }

    @Override protected boolean isModalScreen() { return true; }
    @Override protected boolean modalFadeOnly() { return true; }
    @Override public boolean isPauseScreen() { return false; }
    @Override protected Viewport popupBounds() {
        return viewport(left(), top(), left() + panelWidth(), bottom());
    }
    @Override protected void renderModalBackground(GuiGraphics graphics, float delta) {
        parent.render(graphics, -10000, -10000, delta);
    }
    @Override public void onClose() { closeTo(parent); }

    @Override public void tick() {
        data.poll(minecraft, quest.id());
        if (editing == null && !players.equals(data.players())) {
            players = data.players();
            init();
        }
    }

    @Override protected void init() {
        String draft = noteField == null ? null : noteField.getValue();
        noteField = null;
        clearWidgets();
        setFocused(null);
        firstRow = Math.clamp(firstRow, 0, lastOffset());
        var styles = ButtonStyleSheet.load();
        int right = left() + panelWidth(), footer = bottom() - 34;
        addRenderableWidget(new EditorIconButton(right - 33, top() + 9,
                Component.translatable(PREFIX + "close"), this::onClose, styles, "players-close", "close").dark());
        if (QuestRankScreen.supported(minecraft)) {
            var rank = new EditorIconButton(right - 61, top() + 9, QuestRankScreen.text("title"),
                    () -> minecraft.setScreen(new QuestRankScreen(this, data)), styles, "quest-rank", "quest_rank").dark();
            rank.active = editing == null;
            addRenderableWidget(rank);
        }
        for (int i = firstRow; i < Math.min(players.size(), firstRow + rowsPerPage()); i++) {
            Player player = players.get(i);
            int y = rowsTop() + (i - firstRow) * ROW_STEP;
            addRenderableWidget(new PlayerRow(left() + 12, y, panelWidth() - 52, player, styles));
            var edit = new EditorIconButton(right - 37, y + 5, label("note_for", player.name()),
                    () -> editNote(player), styles, "players-note-" + player.name(), "edit").dark();
            edit.active = editing == null;
            addRenderableWidget(edit);
        }
        if (editing != null) {
            noteField = new EditBox(font, left() + 12, footer + 2, panelWidth() - 160, 20, label("note"));
            noteField.setMaxLength(80);
            noteField.setHint(label("note"));
            noteField.setValue(draft == null ? note(editing) : draft);
            addRenderableWidget(noteField);
            setInitialFocus(noteField);
            addRenderableWidget(JournalOverlayArt.action(right - 144, footer, 64,
                    Component.translatable(PREFIX + "cancel"), this::cancelNote, styles, "players-note-cancel", false));
            addRenderableWidget(JournalOverlayArt.action(right - 76, footer, 64,
                    Component.translatable(PREFIX + "save"), this::saveNote, styles, "players-note-save", true));
        } else if (lastOffset() > 0) {
            var previous = new EditorIconButton(left() + 12, footer,
                    label("previous"), () -> scroll(-rowsPerPage()), styles, "players-previous", "back").dark();
            previous.active = firstRow > 0;
            addRenderableWidget(previous);
            var next = new EditorIconButton(right - 36, footer,
                    label("next"), () -> scroll(rowsPerPage()), styles, "players-next", "forward").dark();
            next.active = firstRow < lastOffset();
            addRenderableWidget(next);
        }
    }

    @Override protected void renderContents(GuiGraphics g, int mouseX, int mouseY, float delta) {
        JournalOverlayArt.panel(g, left(), top(), panelWidth(), panelHeight());
        JournalOverlayArt.header(g, left() + 4, top() + 4, panelWidth() - 8, 44);
        g.drawString(font, getTitle().copy().withStyle(ChatFormatting.BOLD), left() + 12, top() + 12,
                JournalOverlayArt.titleColor(), false);
        g.drawString(font, font.plainSubstrByWidth(QuestText.title(quest).getString(), panelWidth() - 56), left() + 12, top() + 29,
                JournalOverlayArt.mutedText(), false);
        if (players.isEmpty()) {
            var state = label(data.loaded() ? "empty" : "loading");
            g.drawCenteredString(font, state, width / 2, top() + panelHeight() / 2, JournalOverlayArt.mutedText());
        } else if (editing == null && lastOffset() > 0) {
            String range = (firstRow + 1) + "-" + Math.min(players.size(), firstRow + rowsPerPage()) + " / " + players.size();
            g.drawCenteredString(font, range, width / 2, bottom() - 26, JournalOverlayArt.mutedText());
        }
        super.renderContents(g, mouseX, mouseY, delta);
    }

    @Override public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        if (!inputBlocked() && editing == null && popupBounds().contains(x, y) && vertical != 0 && lastOffset() > 0) {
            scroll(vertical > 0 ? -1 : 1);
            return true;
        }
        return super.mouseScrolled(x, y, horizontal, vertical);
    }

    @Override public boolean keyPressed(int key, int scan, int modifiers) {
        if (inputBlocked()) return true;
        if (editing != null) {
            if (key == GLFW.GLFW_KEY_ESCAPE) {
                cancelNote();
                return true;
            }
            if (noteField.isFocused() && (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER)) {
                saveNote();
                return true;
            }
        } else if (key == GLFW.GLFW_KEY_PAGE_UP || key == GLFW.GLFW_KEY_PAGE_DOWN) {
            scroll(key == GLFW.GLFW_KEY_PAGE_UP ? -rowsPerPage() : rowsPerPage());
            return true;
        }
        return super.keyPressed(key, scan, modifiers);
    }

    private void scroll(int amount) {
        int next = Math.clamp(firstRow + amount, 0, lastOffset());
        if (next != firstRow) {
            firstRow = next;
            init();
        }
    }

    private void editNote(Player player) {
        editing = player;
        init();
    }

    private void cancelNote() {
        editing = null;
        players = data.players();
        init();
    }

    private void saveNote() {
        var preferences = ClientPreferences.get();
        var previous = preferences.questPlayerNotes;
        var updated = new HashMap<>(previous);
        String value = noteField.getValue().strip();
        String key = editing.id().toString();
        if (value.isEmpty()) updated.remove(key);
        else updated.put(key, value);
        preferences.questPlayerNotes = updated;
        if (!preferences.save()) {
            preferences.questPlayerNotes = previous;
            XeroTips.show(label("note_failed"));
            return;
        }
        cancelNote();
    }

    private static String note(Player player) {
        String value = ClientPreferences.get().questPlayerNotes.get(player.id().toString());
        return value == null ? "" : value;
    }

    private void copy(Player player) {
        if (editing != null) return;
        minecraft.keyboardHandler.setClipboard(player.name());
        XeroTips.show(label("copied", player.name()));
    }

    private final class PlayerRow extends StyledButton {
        private final Player player;

        PlayerRow(int x, int y, int width, Player player, ButtonStyleSheet styles) {
            super(x, y, width, ROW_HEIGHT, Component.literal(player.name()), ignored -> copy(player), styles,
                    "players-copy-" + player.name(), "quest-player-row");
            this.player = player;
            var status = label(player.completed() ? "completed" : player.unlocked() ? "unlocked" : "locked");
            if (!player.online()) status = status.copy().append("\n").append(label("offline"));
            setTooltip(Tooltip.create(status));
        }

        @Override protected void renderSurface(GuiGraphics g, ButtonStyle style, int background, int border) {
            int surface = JournalOverlayArt.listSurface(player.unlocked(), false);
            g.fill(getX(), getY(), getRight(), getBottom(), JournalOverlayArt.faded(surface, opacity()));
            if (player.unlocked()) g.fill(getX() + 1, getY() + 5, getX() + 3, getBottom() - 5, JournalOverlayArt.accent());
            if (isHoveredOrFocused()) g.renderOutline(getX(), getY(), getWidth(), getHeight(), JournalOverlayArt.titleColor());
        }

        @Override protected void renderHoverOutline(GuiGraphics g, int color) {}

        private float opacity() { return player.unlocked() ? 1F : .5F; }

        @Override protected void renderContent(GuiGraphics g, ButtonStyle style, int color) {
            int x = getX() + 8, y = getY() + 6;
            g.renderOutline(x - 1, y - 1, 24, 24, JournalOverlayArt.faded(JournalOverlayArt.edgeColor(), opacity()));
            data.drawFace(g, player, x, y, 22, opacity());
            if (player.completed()) QuestStatusIcons.renderCheckbox(g, true, x + 13, y + 13, 12, false, 1F);
            int textX = x + 31;
            int available = getRight() - textX - 6;
            String remark = note(player);
            int idColor = JournalOverlayArt.faded(player.online() ? 0xFFFFFFFF : 0xFFADB3BD, opacity());
            if (remark.isEmpty()) {
                g.drawString(font, font.plainSubstrByWidth(player.name(), available), textX, y + 7, idColor, false);
            } else {
                var name = Component.literal(remark).withStyle(ChatFormatting.BOLD);
                g.drawString(font, Language.getInstance().getVisualOrder(font.substrByWidth(name, available)), textX, y + 1,
                        JournalOverlayArt.faded(0xFF8EC7FF, player.online() ? opacity() : .5F), false);
                g.pose().pushPose();
                g.pose().translate(textX, y + 13, 0);
                g.pose().scale(.8F, .8F, 1);
                g.drawString(font, font.plainSubstrByWidth(player.name(), (int) (available / .8F)), 0, 0, idColor, false);
                g.pose().popPose();
            }
        }
    }
}
