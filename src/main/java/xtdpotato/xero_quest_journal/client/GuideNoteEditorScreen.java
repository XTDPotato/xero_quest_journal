package xtdpotato.xero_quest_journal.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.network.chat.Component;
import xtdpotato.xero_quest_journal.core.model.GuideNote;
import xtdpotato.xero_quest_journal.core.model.GuideNote.Tab;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

import static xtdpotato.xero_quest_journal.client.GuideNotesScreen.PAPER;
import static xtdpotato.xero_quest_journal.client.GuideNotesScreen.text;

final class GuideNoteEditorScreen extends AnimatedQuestScreen {
    private final GuideNotesScreen parent;
    private final ButtonStyleSheet styles = ButtonStyleSheet.load();
    private final GuideNote original;
    private final String id;
    private final Tab startTab;
    private final String startGroup;
    private final String startPosition;
    private final List<Caption> captions = new ArrayList<>();
    private Tab tab;
    private String group, label, icon, titleValue, subtitle, body, position, error = "";
    private boolean waiting, details, requiresUnlock;
    private StyledButton saveButton;

    private record Caption(int x, int y, Component text) {}

    GuideNoteEditorScreen(GuideNotesScreen parent, GuideNote original, Tab tab, String group, String id) {
        super(text(original == null ? "add" : "edit"));
        this.parent = parent;
        this.original = original;
        this.id = id;
        this.tab = startTab = tab;
        this.group = startGroup = group;
        label = original == null ? "" : original.label();
        icon = original == null ? "" : original.icon();
        titleValue = original == null ? "" : original.title();
        subtitle = original == null ? "" : original.subtitle();
        body = original == null ? "" : original.body();
        position = startPosition = original == null ? "" : Integer.toString(parent.positionOf(original));
        requiresUnlock = original != null && original.requiresUnlock();
    }

    void focusDetails() { details = true; }

    @Override protected void init() {
        clearWidgets();
        captions.clear();
        int margin = Math.clamp(width / 16, 12, 88);
        int split = width * 43 / 100;
        int detail = split + Math.clamp(width / 28, 15, 55);
        int leftWidth = split - margin;
        int detailWidth = width - margin - detail;
        captions.add(new Caption(margin, 56, text("type")));
        addRenderableWidget(new StyledChoiceButton<>(margin, 68, leftWidth, 22, text("type"),
                List.of(Tab.PEOPLE, Tab.KNOWLEDGE), tab, next -> text(next == Tab.PEOPLE ? "people" : "knowledge"),
                next -> tab = next, styles, "guide-editor-tab"));
        int positionWidth = 44;
        field("group_field", margin, 98, leftWidth - positionWidth - 8, group, 96, value -> group = value);
        field("position", split - positionWidth, 98, positionWidth, position, 3, value -> position = value)
                .setFilter(value -> value.matches("[0-9]{0,3}"));
        EditBox labelField = field("label", margin, 135, leftWidth, label, 128, value -> label = value);
        field("image", margin, 172, leftWidth - 29, icon, 256, value -> icon = value);
        addRenderableWidget(new EditorIconButton(split - 23, 184, text("image"), this::pickImage,
                styles, "guide-editor-image", "item").dark());
        int toggleWidth = leftWidth / 2;
        field("id", margin, 209, leftWidth - toggleWidth - 8, id, 64, ignored -> {}).setEditable(false);
        addRenderableWidget(new StyledChoiceButton<>(split - toggleWidth, 221, toggleWidth, 20, text("access"),
                List.of(false, true), requiresUnlock, value -> text(value ? "locked" : "public"),
                value -> requiresUnlock = value, styles, "guide-editor-access"));
        field("title", detail, 56, detailWidth, titleValue, 128, value -> titleValue = value);
        field("subtitle", detail, 93, detailWidth, subtitle, 256, value -> subtitle = value);
        captions.add(new Caption(detail, 131, text("body")));
        var bodyField = new MultiLineEditBox(font, detail, 143, detailWidth, Math.max(36, height - 190),
                Component.empty(), text("body"));
        bodyField.setCharacterLimit(12000);
        bodyField.setValue(body.contains("{lang.") ? body : GuideNotesScreen.display(body).getString());
        String initialBody = bodyField.getValue(), storedBody = body;
        bodyField.setValueListener(value -> body = value.equals(initialBody) ? storedBody : value);
        addRenderableWidget(bodyField);
        saveButton = addRenderableWidget(new StyledButton(width - 160, height - 30, 70, 22,
                Component.translatable("screen.xero_quest_journal.save"), ignored -> save(), styles, "guide-editor-save"));
        saveButton.active = !waiting;
        addRenderableWidget(new StyledButton(width - 82, height - 30, 70, 22, Component.translatable("gui.cancel"),
                ignored -> onClose(), styles, "guide-editor-cancel"));
        if (details) setInitialFocus(bodyField);
        else setInitialFocus(labelField);
    }

    private EditBox field(String key, int x, int y, int w, String value, int limit, Consumer<String> change) {
        Component label = text(key);
        captions.add(new Caption(x, y, label));
        var field = new EditBox(font, x, y + 12, w, 20, label);
        field.setMaxLength(limit);
        String initial = value.contains("{lang.") ? value : GuideNotesScreen.display(value).getString();
        field.setValue(initial);
        field.setResponder(next -> change.accept(next.equals(initial) ? value : next));
        return addRenderableWidget(field);
    }

    private void pickImage() {
        if (waiting) return;
        minecraft.setScreen(QuestScreen.pickResource(this, icon, false, value -> icon = value));
    }

    private void save() {
        if (waiting) return;
        GuideNote draft;
        int desiredPosition;
        try {
            String normalizedGroup = group.isBlank() ? "@screen.xero_quest_journal.guide.group.other"
                    : parent.groupKey(tab, group.strip());
            draft = new GuideNote(id, tab, normalizedGroup, label, icon, titleValue, subtitle, body, requiresUnlock);
            boolean sameGroup = original != null && tab == original.tab() && normalizedGroup.equals(original.group());
            desiredPosition = position.isEmpty() || position.equals(startPosition) ? 0 : Integer.parseInt(position);
            if (!position.isEmpty() && !position.equals(startPosition) && (desiredPosition < 1 || desiredPosition > 512)) {
                error = "position_invalid";
                return;
            }
            if (desiredPosition == 0 && !sameGroup) desiredPosition = 512;
            if (!QuestIcons.valid(icon)) {
                error = "image_invalid";
                return;
            }
        } catch (IllegalArgumentException invalid) {
            error = "invalid";
            return;
        }
        waiting = true;
        saveButton.active = false;
        error = "";
        if (!parent.submit(original, draft, desiredPosition, outcome -> {
            waiting = false;
            if (outcome.equals("saved")) {
                parent.showSaved(draft);
                closeTo(parent);
            } else {
                saveButton.active = true;
                error = outcome;
            }
        })) {
            waiting = false;
            saveButton.active = true;
            error = "permission";
        }
    }

    @Override public void tick() {
        super.tick();
        if (waiting) parent.tick();
    }

    @Override protected void renderContents(GuiGraphics g, int mouseX, int mouseY, float delta) {
        backdrop(g, 0xFF232A36);
        g.fill(0, 0, width, 38, JournalOverlayArt.headerColor());
        int margin = Math.clamp(width / 16, 12, 88);
        GuideNoteIcons.draw(g, "notes", margin, 10, 18, JournalOverlayArt.accent());
        g.drawString(font, getTitle(), margin + 25, 15, JournalOverlayArt.titleColor(), false);
        g.fill(width * 43 / 100 + 6, 53, width * 43 / 100 + 7, height - 42, 0xFF444750);
        for (Caption caption : captions) g.drawString(font, caption.text, caption.x, caption.y, PAPER, false);
        if (height > 311 && !icon.isBlank()) QuestIcons.render(g, icon, margin + 6, 250, 28);
        if (waiting || !error.isEmpty()) {
            String status = text("status." + (waiting ? "saving" : error)).getString();
            g.drawString(font, font.plainSubstrByWidth(status, width - 176 - margin), margin, height - 23,
                    waiting ? PAPER : 0xFFFFB4A9, false);
        }
        super.renderContents(g, mouseX, mouseY, delta);
    }

    private boolean dirty() {
        if (original == null) return tab != startTab || !group.equals(startGroup) || !label.isEmpty()
                || !icon.isEmpty() || !titleValue.isEmpty() || !subtitle.isEmpty() || !body.isEmpty()
                || !position.equals(startPosition) || requiresUnlock;
        return tab != original.tab() || !group.equals(original.group()) || !label.equals(original.label())
                || !icon.equals(original.icon()) || !titleValue.equals(original.title())
                || !subtitle.equals(original.subtitle()) || !body.equals(original.body())
                || !position.equals(startPosition) || requiresUnlock != original.requiresUnlock();
    }

    @Override public void onClose() {
        if (waiting) return;
        if (dirty()) minecraft.setScreen(new QuestConfirmScreen(this, text("discard"),
                () -> closeTo(parent)));
        else closeTo(parent);
    }

    @Override public boolean isPauseScreen() { return false; }
}
