package xtdpotato.xero_quest_journal.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;
import xtdpotato.xero_quest_journal.core.model.AnecdoteDefinition;

import java.util.ArrayList;
import java.util.function.Consumer;

final class AnecdoteRecordEditorScreen extends AnimatedQuestScreen {
    private final Screen parent;
    private final AnecdoteDefinition entry;
    private final AnecdoteDefinition.Record initial;
    private final boolean creating;
    private final Consumer<AnecdoteDefinition> save;
    private EditBox title;
    private EditBox completedIcon;
    private EditBox quest;
    private SmoothTextBox body;
    private ButtonStyleSheet styles;
    private int left, panelWidth;

    AnecdoteRecordEditorScreen(Screen parent, AnecdoteDefinition entry, AnecdoteDefinition.Record initial,
                               boolean creating, Consumer<AnecdoteDefinition> save) {
        super(Component.translatable("screen.xero_quest_journal.anecdote." + (creating ? "record_create" : "record_edit")));
        this.parent = parent;
        this.entry = entry;
        this.initial = initial;
        this.creating = creating;
        this.save = save;
    }

    private Component text(String key) { return Component.translatable("screen.xero_quest_journal.anecdote." + key); }

    @Override protected void init() {
        String currentTitle = title == null ? initial.title() : title.getValue();
        String currentIcon = completedIcon == null ? initial.completedIcon() : completedIcon.getValue();
        String currentBody = body == null ? initial.body() : body.getValue();
        String currentQuest = quest == null ? initial.generatedQuestId() : quest.getValue();
        clearWidgets();
        styles = ButtonStyleSheet.load();
        panelWidth = Math.min(width - 32, 720);
        left = (width - panelWidth) / 2;
        title = new EditBox(font, left + 16, 62, panelWidth - 32, 20, text("record_title"));
        title.setMaxLength(256);
        title.setValue(currentTitle);
        addRenderableWidget(title);
        int fieldWidth = (panelWidth - 44) / 2;
        int rightField = left + 28 + fieldWidth;
        completedIcon = new EditBox(font, left + 16, 100, fieldWidth - 26, 20, text("completed_icon"));
        completedIcon.setMaxLength(2048);
        completedIcon.setValue(currentIcon);
        addRenderableWidget(completedIcon);
        addRenderableWidget(new EditorIconButton(left + 16 + fieldWidth - 24, 98, text("completed_icon"),
                () -> minecraft.setScreen(QuestScreen.pickResource(this, completedIcon.getValue(), false,
                        value -> completedIcon.setValue(value))), styles, "anecdote-completion-icon", "item"));
        quest = new EditBox(font, rightField, 100, fieldWidth - 26, 20, text("record_quest"));
        quest.setMaxLength(64);
        quest.setValue(currentQuest);
        addRenderableWidget(quest);
        addRenderableWidget(new EditorIconButton(rightField + fieldWidth - 24, 98, text("record_quest"),
                () -> minecraft.setScreen(new QuestTaskPickerScreen(this, quest.getValue(), "",
                        ids -> quest.setValue(ids.isEmpty() ? "" : ids.getFirst())).singleSelectionOnly()),
                styles, "anecdote-record-quest", "category_anecdotes"));
        body = new SmoothTextBox(font, left + 16, 139, panelWidth - 32, Math.max(24, height - 188),
                text("record_body"), text("record_body_hint"));
        body.setCharacterLimit(8192);
        body.setValue(currentBody);
        addRenderableWidget(body);
        addRenderableWidget(new StyledButton(left + panelWidth - 158, height - 40, 66, 24,
                text("save"), ignored -> commit(), styles, "anecdote-record-save", "toolbar-button"));
        addRenderableWidget(new StyledButton(left + panelWidth - 82, height - 40, 64, 24,
                text("cancel"), ignored -> onClose(), styles, "anecdote-record-cancel", "toolbar-button"));
        var close = new EditorIconButton(left + panelWidth - 34, 26,
                Component.translatable("screen.xero_quest_journal.close"),
                this::onClose, styles, "anecdote-record-editor-close", "close");
        close.setTooltip(net.minecraft.client.gui.components.Tooltip.create(close.getMessage()));
        addRenderableWidget(close);
    }

    private void commit() {
        String value = title.getValue().strip();
        if (value.isBlank()) {
            XeroTips.show(text("record_title_required"));
            return;
        }
        AnecdoteDefinition.Record result;
        try {
            result = new AnecdoteDefinition.Record(initial.id(), value, body.getValue(),
                    completedIcon.getValue(), quest.getValue());
        } catch (IllegalArgumentException invalid) {
            XeroTips.show(text("record_invalid"));
            return;
        }
        var records = new ArrayList<>(entry.records());
        if (creating) records.add(result);
        else {
            int index = -1;
            for (int i = 0; i < records.size(); i++) if (records.get(i).id().equals(initial.id())) index = i;
            if (index >= 0) records.set(index, result);
            else return;
        }
        save.accept(entry.withRecords(records));
        minecraft.setScreen(parent);
    }

    @Override protected void renderContents(GuiGraphics g, int mx, int my, float delta) {
        g.fill(0, 0, width, height, 0xFF202A3B);
        g.fill(left, 20, left + panelWidth, height - 10, 0xFFF2EBDC);
        g.renderOutline(left, 20, panelWidth, height - 30, 0xFFC6B18A);
        g.drawString(font, getTitle().copy().withStyle(net.minecraft.ChatFormatting.BOLD), left + 16, 32, 0xFF51586B, false);
        caption(g, "record_title", left + 16, 51);
        caption(g, "completed_icon", left + 16, 89);
        caption(g, "record_quest", quest.getX(), 89);
        caption(g, "record_body", left + 16, 128);
        super.renderContents(g, mx, my, delta);
    }

    private void caption(GuiGraphics g, String label, int x, int y) {
        g.drawString(font, text(label), x, y, 0xFF615747, false);
    }
    @Override public void onClose() {
        boolean dirty = !initial.title().equals(title.getValue()) || !initial.body().equals(body.getValue())
                || !initial.completedIcon().equals(completedIcon.getValue()) || !initial.generatedQuestId().equals(quest.getValue());
        if (dirty) Minecraft.getInstance().setScreen(new QuestConfirmScreen(this, text("discard"),
                () -> Minecraft.getInstance().setScreen(parent)));
        else closeTo(parent);
    }
    @Override public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) { onClose(); return true; }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }
    @Override public boolean isPauseScreen() { return false; }
}
