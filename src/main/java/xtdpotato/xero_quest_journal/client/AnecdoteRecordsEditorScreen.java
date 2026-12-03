package xtdpotato.xero_quest_journal.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;
import xtdpotato.xero_quest_journal.core.model.AnecdoteDefinition;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

final class AnecdoteRecordsEditorScreen extends AnimatedQuestScreen {
    private final Screen parent;
    private final AnecdoteDefinition entry;
    private final Consumer<List<AnecdoteDefinition.Record>> changed;
    private final List<AnecdoteDefinition.Record> records = new ArrayList<>();
    private final SmoothScroll scroll = new SmoothScroll();
    private int pressed = -1;
    private int pressedButton = -1;
    private int selected = -1;
    private int left, panelWidth, listTop, listBottom;
    private static final int ROW_HEIGHT = 38, ROW_STEP = 43;
    private StyledButton edit, delete, up, down, save;

    AnecdoteRecordsEditorScreen(Screen parent, AnecdoteDefinition entry,
                                Consumer<List<AnecdoteDefinition.Record>> changed) {
        super(Component.translatable("screen.xero_quest_journal.anecdote.records_title", entry.title()));
        this.parent = parent;
        this.entry = entry;
        this.changed = changed;
        records.addAll(entry.records());
    }

    @Override protected void init() {
        clearWidgets();
        panelWidth = Math.min(width - 32, 720);
        left = (width - panelWidth) / 2;
        listTop = 64;
        listBottom = height - 54;
        var close = new EditorIconButton(left + panelWidth - 34, 26,
                Component.translatable("screen.xero_quest_journal.close"),
                this::onClose, ButtonStyleSheet.load(), "anecdote-records-close", "close");
        close.setTooltip(net.minecraft.client.gui.components.Tooltip.create(close.getMessage()));
        addRenderableWidget(close);
        int y = height - 40;
        var add = tool(left + 12, y, "record_add", "add", this::createRecord);
        add.active = records.size() < AnecdoteDefinition.MAX_RECORDS;
        edit = tool(left + 42, y, "record_edit", "edit", () -> {
            if (selected >= 0) openRecord(records.get(selected), false);
        });
        up = tool(left + 72, y, "record_move_up", "sort_up", () -> move(-1));
        down = tool(left + 102, y, "record_move_down", "sort_down", () -> move(1));
        delete = tool(left + 132, y, "delete_record", "delete", this::deleteSelected);
        var styles = ButtonStyleSheet.load();
        save = addRenderableWidget(new StyledButton(left + panelWidth - 148, y, 64, 24, text("save"),
                ignored -> apply(), styles, "anecdote-records-save"));
        addRenderableWidget(new StyledButton(left + panelWidth - 76, y, 64, 24, text("cancel"),
                ignored -> onClose(), styles, "anecdote-records-cancel"));
        updateControls();
    }

    private StyledButton tool(int x, int y, String key, String icon, Runnable action) {
        var button = new EditorIconButton(x, y, text(key), action, ButtonStyleSheet.load(),
                "anecdote-records-" + key, icon);
        button.setTooltip(net.minecraft.client.gui.components.Tooltip.create(text(key)));
        return addRenderableWidget(button);
    }

    private Component text(String key, Object... args) {
        return Component.translatable("screen.xero_quest_journal.anecdote." + key, args);
    }

    @Override protected void renderContents(GuiGraphics g, int mx, int my, float delta) {
        g.fill(0, 0, width, height, 0xFF202A3B);
        g.fill(left, 20, left + panelWidth, height - 10, 0xFFF2EBDC);
        g.renderOutline(left, 20, panelWidth, height - 30, 0xFFC7B38C);
        g.drawString(font, font.plainSubstrByWidth(title.getString(), panelWidth - 58),
                left + 14, 33, 0xFF53586A, false);
        g.hLine(left + 12, left + panelWidth - 12, listTop - 8, 0xFFC7B38C);
        g.hLine(left + 12, left + panelWidth - 12, listBottom + 7, 0xFFC7B38C);
        scroll.limit(Math.max(0, records.size() * ROW_STEP - (listBottom - listTop)));
        scroll.advance();
        int hovered = rowAt(mx, my);
        g.enableScissor(left + 6, listTop, left + panelWidth - 6, listBottom);
        int x = left + 12, rowWidth = panelWidth - 24;
        for (int index = 0; index < records.size(); index++) {
            var row = records.get(index);
            int y = listTop + index * ROW_STEP - scroll.pixels();
            if (y + ROW_HEIGHT <= listTop || y >= listBottom) continue;
            g.fill(x, y, x + rowWidth, y + ROW_HEIGHT, index == selected ? 0xFFF1DFB9 : 0xFFFAF5EB);
            g.renderOutline(x, y, rowWidth, ROW_HEIGHT, hovered == index ? 0xFF91642F : 0xFFD5C198);
            var bold = Component.literal(row.title()).withStyle(net.minecraft.ChatFormatting.BOLD);
            var firstLine = font.split(bold, rowWidth - 20).stream().findFirst().orElseThrow();
            g.drawString(font, firstLine, x + 10, y + 7, 0xFF414650, false);
            g.drawString(font, font.plainSubstrByWidth(row.body().replace('\n', ' '), rowWidth - 20),
                    x + 10, y + 22, 0xFF645D50, false);
        }
        g.disableScissor();
        if (records.isEmpty()) centered(g, text("records_empty_author"), width / 2, height / 2, 0xFF89816F);
        super.renderContents(g, mx, my, delta);
    }

    private static void centered(GuiGraphics g, Component text, int center, int y, int color) {
        var font = Minecraft.getInstance().font;
        g.drawString(font, text, center - font.width(text) / 2, y, color, false);
    }

    @Override public boolean mouseClicked(double x, double y, int button) {
        if (inputBlocked()) return true;
        if (super.mouseClicked(x, y, button)) return true;
        int row = rowAt(x, y);
        if (row < 0 || button > 1) return false;
        pressed = row;
        pressedButton = button;
        return true;
    }

    @Override public boolean mouseReleased(double x, double y, int button) {
        if (pressed < 0 || button != pressedButton) return super.mouseReleased(x, y, button);
        int row = pressed;
        pressed = -1;
        if (!inputBlocked() && rowAt(x, y) == row) {
            selected = row;
            updateControls();
            if (button == 1) openRecord(records.get(row), false);
        }
        return true;
    }

    private int rowAt(double x, double y) {
        if (x < left + 12 || x >= left + panelWidth - 12 || y < listTop || y >= listBottom) return -1;
        int offset = (int) (y - listTop) + scroll.pixels();
        int row = offset / ROW_STEP;
        return row < records.size() && offset % ROW_STEP < ROW_HEIGHT ? row : -1;
    }

    void createRecord() {
        if (records.size() >= AnecdoteDefinition.MAX_RECORDS) return;
        var fresh = new AnecdoteDefinition.Record("record_" + java.util.UUID.randomUUID(),
                text("new_record").getString(), "");
        openRecord(fresh, true);
    }

    void openRecord(AnecdoteDefinition.Record record, boolean creating) {
        Minecraft.getInstance().setScreen(new AnecdoteRecordEditorScreen(this, entry.withRecords(records), record, creating, updated -> {
            records.clear();
            records.addAll(updated.records());
            if (creating) selected = records.size() - 1;
        }));
    }

    private void deleteSelected() {
        if (selected < 0) return;
        int index = selected;
        minecraft.setScreen(new QuestConfirmScreen(this, text("record_delete_confirm"), () -> {
            records.remove(index);
            selected = Math.min(index, records.size() - 1);
            updateControls();
        }));
    }

    private void move(int step) {
        int target = selected + step;
        if (selected < 0 || target < 0 || target >= records.size()) return;
        java.util.Collections.swap(records, selected, target);
        select(target);
    }

    private void select(int row) {
        selected = row;
        int offset = row * ROW_STEP;
        if (offset < scroll.pixels()) scroll.jump(offset);
        else if (offset + ROW_HEIGHT > scroll.pixels() + listBottom - listTop)
            scroll.jump(offset + ROW_HEIGHT - (listBottom - listTop));
        updateControls();
    }

    private void updateControls() {
        edit.active = delete.active = selected >= 0;
        up.active = selected > 0;
        down.active = selected >= 0 && selected + 1 < records.size();
        save.active = !records.equals(entry.records());
    }

    private void apply() {
        changed.accept(List.copyOf(records));
        closeTo(parent);
    }

    @Override public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        if (inputBlocked()) return true;
        if (x < left || x >= left + panelWidth || y < listTop || y >= listBottom)
            return super.mouseScrolled(x, y, horizontal, vertical);
        scroll.wheel(vertical * 30);
        return true;
    }

    @Override public void onClose() {
        if (!records.equals(entry.records()))
            minecraft.setScreen(new QuestConfirmScreen(this, text("discard"), () -> minecraft.setScreen(parent)));
        else closeTo(parent);
    }
    @Override public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (inputBlocked()) return true;
        if (!records.isEmpty() && (keyCode == GLFW.GLFW_KEY_UP || keyCode == GLFW.GLFW_KEY_DOWN)) {
            int step = keyCode == GLFW.GLFW_KEY_UP ? -1 : 1;
            if ((modifiers & GLFW.GLFW_MOD_ALT) != 0) move(step);
            else select(selected < 0 ? 0 : Math.clamp(selected + step, 0, records.size() - 1));
            return true;
        }
        if (selected >= 0 && getFocused() == null && (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER)) {
            openRecord(records.get(selected), false);
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }
    @Override public boolean isPauseScreen() { return false; }
}
