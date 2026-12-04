package xtdpotato.xero_quest_journal.client;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.ObjectSelectionList;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import xtdpotato.xero_quest_journal.core.io.QuestLanguages;
import xtdpotato.xero_quest_journal.core.network.QuestLanguageNetwork;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeSet;

final class QuestLanguageScreen extends AnimatedQuestScreen {
    private final Screen parent;
    private final ButtonStyleSheet styles = ButtonStyleSheet.load();
    private String locale = ClientQuestLanguage.locale();
    private String search = "", selected = "", draftKey = "", draftValue = "", status = "";
    private long pending, deadline;
    private boolean creating;
    private EntryList list;
    private EditBox keyInput;
    private SmoothTextBox valueInput;
    private StyledButton add, save, copy, delete;

    QuestLanguageScreen(Screen parent) {
        super(text("title"));
        this.parent = parent;
    }

    private static Component text(String key, Object... args) {
        return Component.translatable("screen.xero_quest_journal.quest_lang." + key, args);
    }

    private boolean canEdit() { return minecraft.player != null && minecraft.player.hasPermissions(2); }
    private Map<String, String> entries() { return ClientQuestLanguage.entries().getOrDefault(locale, Map.of()); }
    private int panelWidth() { return Math.min(530, width - 24); }
    private int left() { return (width - panelWidth()) / 2; }
    private int split() { return left() + panelWidth() * 43 / 100; }
    private int top() { return 18; }
    private int footer() { return height - 60; }

    @Override protected void init() {
        clearWidgets();
        int left = left() + 12, right = split() + 9, rightWidth = left() + panelWidth() - 12 - right;
        int listWidth = split() - left - 5, top = top(), footer = footer();
        var choices = new TreeSet<>(minecraft.getLanguageManager().getLanguages().keySet());
        choices.addAll(ClientQuestLanguage.entries().keySet());
        choices.add(locale);
        addRenderableWidget(new StyledChoiceButton<>(left, top + 30, listWidth, 20, text("locale"),
                List.copyOf(choices), locale, code -> Component.literal(code), code -> {
                    if (!code.equals(locale)) withDiscard(() -> changeLocale(code));
                }, styles, "quest-lang-locale").searchable());
        var query = addRenderableWidget(new EditBox(font, left, top + 56, listWidth, 20, text("search")));
        query.setHint(text("search"));
        query.setMaxLength(128);
        query.setValue(search);
        list = addRenderableWidget(new EntryList(left, top + 81, listWidth, Math.max(26, footer - top - 87)));
        query.setResponder(value -> {
            search = value;
            list.setScrollAmount(0);
            refreshRows();
        });
        keyInput = addRenderableWidget(new EditBox(font, right, top + 46, rightWidth, 20, text("key")));
        keyInput.setMaxLength(QuestLanguages.MAX_KEY + 2);
        keyInput.setHint(Component.literal("lang.example"));
        keyInput.setValue(draftKey);
        keyInput.setResponder(value -> {
            draftKey = value;
            updateControls();
        });
        valueInput = addRenderableWidget(new SmoothTextBox(font, right, top + 86, rightWidth,
                Math.max(27, footer - top - 104), text("value"), text("value")));
        valueInput.setCharacterLimit(QuestLanguages.MAX_VALUE);
        valueInput.setValue(draftValue);
        valueInput.setValueListener(value -> {
            draftValue = value;
            updateControls();
        });
        add = button(left, footer, listWidth, "add", text("add"), () -> withDiscard(this::newEntry), false);
        int copyWidth = (rightWidth - 10) * 2 / 5;
        int saveWidth = (rightWidth - 10 - copyWidth) / 2;
        int deleteWidth = rightWidth - 10 - copyWidth - saveWidth;
        save = button(right, footer, saveWidth, "save", text("save"), this::save, true);
        copy = button(right + saveWidth + 5, footer, copyWidth, "copy_reference", text("copy"), this::copy, false);
        delete = button(right + rightWidth - deleteWidth, footer, deleteWidth, "delete", text("delete"),
                this::delete, false);
        button(right + rightWidth - 76, top + 7, 76, "back", Component.translatable("gui.back"), this::onClose, false);
        refreshRows();
        updateControls();
    }

    private StyledButton button(int x, int y, int w, String icon, Component label, Runnable action, boolean primary) {
        var button = JournalOverlayArt.action(x, y, w, label, action, styles,
                "quest-lang-" + icon, primary, icon);
        if (font.width(label) > w - 30) button.setTooltip(Tooltip.create(label));
        return addRenderableWidget(button);
    }

    private void changeLocale(String code) {
        locale = code;
        creating = false;
        selected = draftKey = draftValue = status = "";
        init();
    }

    private void newEntry() {
        creating = true;
        selected = draftKey = draftValue = status = "";
        init();
        setInitialFocus(keyInput);
    }

    private void select(String key) {
        if (key.equals(selected) && !creating || pending != 0) return;
        withDiscard(() -> {
            creating = false;
            selected = draftKey = key;
            draftValue = entries().getOrDefault(key, "");
            status = "";
            keyInput.setValue(draftKey);
            valueInput.setValue(draftValue);
            list.selectKey();
            updateControls();
        });
    }

    private void refreshRows() {
        String query = search.strip().toLowerCase(Locale.ROOT);
        list.replace(entries().entrySet().stream().sorted(Map.Entry.comparingByKey())
                .filter(entry -> entry.getKey().contains(query)
                        || entry.getValue().toLowerCase(Locale.ROOT).contains(query))
                .map(entry -> new Row(entry.getKey(), entry.getValue())).toList());
    }

    private String normalizedKey() {
        String key = draftKey.strip();
        if (key.startsWith("{") && key.endsWith("}")) key = key.substring(1, key.length() - 1);
        return key.startsWith("lang.") ? key : "lang." + key;
    }

    private boolean dirty() {
        return creating ? !draftKey.isBlank() || !draftValue.isEmpty()
                : !selected.isEmpty() && !draftValue.equals(entries().get(selected));
    }

    private void withDiscard(Runnable action) {
        if (pending != 0) return;
        if (dirty()) minecraft.setScreen(new QuestConfirmScreen(this, text("discard"), action));
        else action.run();
    }

    private void updateControls() {
        if (delete == null) return;
        boolean writable = canEdit() && pending == 0 && ClientQuestLanguage.loaded();
        boolean existing = entries().containsKey(selected);
        add.active = writable;
        keyInput.setEditable(writable && creating);
        valueInput.active = writable && (creating || existing);
        save.active = writable && dirty() && QuestLanguages.validKey(normalizedKey())
                && (!creating || !entries().containsKey(normalizedKey()));
        copy.active = !creating && existing;
        delete.active = writable && !creating && existing;
    }

    private void save() {
        if (save.active) send(QuestLanguageNetwork.SAVE, normalizedKey(), draftValue);
    }

    private void copy() {
        minecraft.keyboardHandler.setClipboard("{" + selected + "}");
        status = "copied";
    }

    private void delete() {
        String key = selected;
        minecraft.setScreen(new QuestConfirmScreen(this, text("confirm_delete", key), text("delete"),
                () -> send(QuestLanguageNetwork.DELETE, key, "")));
    }

    private void send(int action, String key, String value) {
        pending = ClientQuestLanguage.request(action, locale, key, value);
        deadline = System.nanoTime() + 12_000_000_000L;
        status = "working";
        updateControls();
    }

    void receive(QuestLanguageNetwork.State state) {
        if (pending != 0 && pending == state.id()) {
            pending = 0;
            status = state.result();
            if (status.equals("saved")) {
                selected = entries().containsKey(normalizedKey()) ? normalizedKey() : "";
                creating = false;
                draftKey = selected;
                draftValue = entries().getOrDefault(selected, "");
                init();
                return;
            }
        }
        refreshRows();
        updateControls();
    }

    @Override public void tick() {
        super.tick();
        if (pending != 0 && System.nanoTime() >= deadline) {
            pending = 0;
            status = "timeout";
            updateControls();
        }
    }

    @Override public boolean isPauseScreen() { return false; }
    @Override public void onClose() { withDiscard(() -> closeTo(parent)); }

    @Override protected void renderContents(GuiGraphics g, int mx, int my, float delta) {
        int x = left(), y = top(), w = panelWidth();
        JournalOverlayArt.panel(g, x, y, w, height - y - 14);
        g.drawString(font, title.copy().withStyle(ChatFormatting.BOLD), x + 12, y + 12, JournalOverlayArt.titleColor());
        g.fill(split(), y + 29, split() + 1, footer() - 5, JournalOverlayArt.edgeColor());
        g.drawString(font, text("key"), split() + 9, y + 32, JournalOverlayArt.mutedText());
        g.drawString(font, text("value"), split() + 9, y + 73, JournalOverlayArt.mutedText());
        if (list.children().isEmpty()) {
            String label = ClientQuestLanguage.loaded() ? search.isBlank() ? "empty" : "no_results" : "loading";
            g.drawCenteredString(font, text(label), (x + split()) / 2 + 4, y + 96, JournalOverlayArt.mutedText());
        }
        if (!status.isEmpty()) g.drawCenteredString(font, text(status), width / 2, footer() + 28,
                JournalOverlayArt.mutedText());
        super.renderContents(g, mx, my, delta);
    }

    private final class EntryList extends ObjectSelectionList<Row> {
        EntryList(int x, int y, int width, int height) {
            super(QuestLanguageScreen.this.minecraft, width, height, y, 28);
            setX(x);
            centerListVertically = false;
        }

        void replace(List<Row> rows) {
            replaceEntries(rows);
            selectKey();
            clampScrollAmount();
        }

        void selectKey() {
            super.setSelected(children().stream().filter(row -> row.key.equals(selected)).findFirst().orElse(null));
        }

        @Override public void setSelected(Row row) {
            if (row != null) select(row.key);
            else super.setSelected(null);
        }

        @Override protected void renderListBackground(GuiGraphics graphics) {}
        @Override protected void renderListSeparators(GuiGraphics graphics) {}
        @Override protected void renderSelection(GuiGraphics graphics, int y, int w, int h, int outer, int inner) {}
        @Override public int getRowWidth() { return getWidth() - 10; }
        @Override protected int getScrollbarPosition() { return getRight() - 5; }
    }

    private final class Row extends ObjectSelectionList.Entry<Row> {
        private final String key, value;
        Row(String key, String value) { this.key = key; this.value = value; }

        @Override public Component getNarration() { return Component.literal(key); }
        @Override public boolean mouseClicked(double x, double y, int button) {
            if (button != 0) return false;
            select(key);
            return true;
        }

        @Override public void render(GuiGraphics g, int index, int y, int x, int w, int h,
                                     int mx, int my, boolean hover, float delta) {
            boolean chosen = selected.equals(key);
            JournalOverlayArt.slab(g, x, y, w, 26, 4, JournalOverlayArt.listSurface(chosen, hover));
            if (chosen || hover) g.fill(x + 1, y + 3, x + 3, y + 23, JournalOverlayArt.accent());
            g.drawString(font, font.plainSubstrByWidth(key, w - 14), x + 7, y + 3, JournalOverlayArt.titleColor());
            g.drawString(font, font.plainSubstrByWidth(value.lines().findFirst().orElse(""), w - 14),
                    x + 7, y + 15, JournalOverlayArt.mutedText());
        }
    }
}
