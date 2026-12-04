package xtdpotato.xero_quest_journal.client;

import com.google.gson.Gson;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Checkbox;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.ObjectSelectionList;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.neoforged.neoforge.network.PacketDistributor;
import xtdpotato.xero_quest_journal.core.model.QuestDefinition;
import xtdpotato.xero_quest_journal.core.network.QuestBookNetwork;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

import static xtdpotato.xero_quest_journal.core.network.QuestBookNetwork.*;

public final class QuestBookScreen extends AnimatedQuestScreen {
    private static final Gson GSON = new Gson();
    private static long nextSequence;

    private final Screen parent;
    private final ButtonStyleSheet styles = ButtonStyleSheet.load();
    private Library library;
    private Preview preview;
    private String selected = "";
    private String previewSelected = "";
    private String bookQuery = "", taskQuery = "";
    private String error = "";
    private String[] chunks;
    private long sequence, deadline;
    private int pendingAction;
    private BookList list;
    private EditBox search;
    private StyledButton add, inspect, confirm;
    private int detailScroll;
    private int detailHeight;

    QuestBookScreen(Screen parent) {
        super(text("title"));
        this.parent = parent;
    }

    public static void receive(Reply packet) {
        if (Minecraft.getInstance().screen instanceof QuestBookScreen screen) screen.accept(packet);
    }

    static void syncOnOpen(Minecraft game) {
        if (game.getConnection().hasChannel(Request.TYPE.id()))
            PacketDistributor.sendToServer(new Request(0, OPEN, "", "", false));
    }

    private void accept(Reply packet) {
        if (sequence == 0 || packet.sequence() != sequence || packet.count() < 1 || packet.count() > 100
                || packet.index() < 0 || packet.index() >= packet.count()) return;
        if (chunks == null) chunks = new String[packet.count()];
        if (chunks.length != packet.count()) return;
        chunks[packet.index()] = packet.data();
        if (Arrays.stream(chunks).anyMatch(java.util.Objects::isNull)) return;
        String data = String.join("", chunks);
        sequence = 0;
        chunks = null;
        try {
            switch (packet.status()) {
                case "library" -> {
                    library = GSON.fromJson(data, Library.class);
                    if (pendingAction == CREATE) {
                        bookQuery = "";
                        selected = library.created();
                    }
                    if (library.books().stream().noneMatch(book -> book.id().equals(selected)))
                        selected = library.active();
                    init();
                }
                case "preview" -> {
                    preview = GSON.fromJson(data, Preview.class);
                    taskQuery = "";
                    previewSelected = "";
                    detailScroll = 0;
                    init();
                }
                case "selected" -> minecraft.setScreen(QuestScreen.overview(
                        parent instanceof QuestScreen quest ? quest.bookParent() : parent));
                default -> error = packet.status();
            }
        } catch (RuntimeException invalid) {
            error = "failed";
        }
        updateButtons();
    }

    private void request(int action, String id, String name, boolean push) {
        if (sequence != 0) return;
        error = "";
        sequence = ++nextSequence;
        deadline = System.nanoTime() + 15_000_000_000L;
        pendingAction = action;
        PacketDistributor.sendToServer(new Request(sequence, action, id, name, push));
        updateButtons();
    }

    @Override public void tick() {
        super.tick();
        if (sequence != 0 && System.nanoTime() >= deadline) {
            sequence = 0;
            chunks = null;
            error = "timeout";
            updateButtons();
        }
    }

    @Override protected void init() {
        clearWidgets();
        int left = panelLeft(), top = panelTop(), panelWidth = panelWidth();
        int listWidth = preview == null ? panelWidth - 28 : panelWidth * 2 / 5;
        search = new EditBox(font, left + 14, top + 36, listWidth, 22, text("search"));
        search.setMaxLength(128);
        search.setHint(text("search"));
        search.setValue(preview == null ? bookQuery : taskQuery);
        addRenderableWidget(search);
        list = addRenderableWidget(new BookList(left + 14, top + 64, listWidth, footerY() - top - 83));
        refreshRows();
        search.setResponder(value -> {
            if (preview == null) bookQuery = value;
            else taskQuery = value;
            list.setScrollAmount(0);
            detailScroll = 0;
            refreshRows();
        });
        int y = footerY();
        if (preview == null) {
            int buttonWidth = Math.min(120, (panelWidth - 42) / 4);
            add = nav(left + 14, y, buttonWidth, "add", "add", () -> openDialog(CREATE, "", ""));
            inspect = nav(left + 18 + buttonWidth, y, buttonWidth, "preview", "preview",
                    () -> request(PREVIEW, selected, "", false));
            confirm = action(left + panelWidth - 14 - buttonWidth, y, buttonWidth,
                    Component.translatable("gui.done"), this::confirmSelection, "quest-book-confirm", true);
            action(left + panelWidth - 18 - 2 * buttonWidth, y, buttonWidth,
                    Component.translatable("gui.cancel"), this::onClose, "quest-book-cancel", false);
        } else {
            add = inspect = confirm = null;
            nav(left + panelWidth - 106, y, 92, "back", "back", this::onClose);
        }
        setInitialFocus(search);
        if (library == null && sequence == 0 && error.isEmpty()) request(LIST, "", "", false);
        updateButtons();
    }

    private void refreshRows() {
        List<Row> rows = new ArrayList<>();
        if (preview != null) {
            for (var task : preview.tasks()) {
                String group = preview.membership().getOrDefault(task.id(), "");
                var title = QuestText.title(task);
                if (matches(taskQuery, task.id() + " " + title.getString() + " " + group))
                    rows.add(new Row(task.id(), title, group.isEmpty() ? task.id() : group, task, false));
            }
        } else if (library != null) {
            for (var book : library.books()) {
                if (matches(bookQuery, book.id() + " " + book.name()))
                    rows.add(new Row(book.id(), ClientQuestLanguage.text(book.name()), book.id(), null,
                            book.id().equals(library.active())));
            }
        }
        list.replace(rows);
        updateButtons();
    }

    private static boolean matches(String query, String value) {
        String index = value.toLowerCase(Locale.ROOT);
        for (String word : query.strip().toLowerCase(Locale.ROOT).split("\\s+"))
            if (!index.contains(word)) return false;
        return true;
    }

    private void updateButtons() {
        if (add != null) add.active = sequence == 0 || library == null && !error.isEmpty();
        boolean hasSelection = sequence == 0 && library != null && list != null && list.getSelected() != null;
        if (inspect != null) inspect.active = hasSelection;
        if (confirm != null) confirm.active = hasSelection;
        if (add != null && library == null && !error.isEmpty()) add.setMessage(text("retry"));
    }

    private void confirmSelection() {
        if (list.getSelected() != null) openDialog(WORLD, selected, list.getSelected().label.getString());
    }

    private void openDialog(int action, String id, String name) {
        if (library == null) {
            request(LIST, "", "", false);
            return;
        }
        minecraft.setScreen(new BookDialog(action, id, name));
    }

    private StyledButton nav(int x, int y, int w, String label, String icon, Runnable action) {
        var button = new JournalNavButton(x, y, w, 24, text(label), ignored -> action.run(),
                styles, "quest-book-" + label, JournalNavButton.Kind.ACTION, icon).compactContent();
        button.setTooltip(Tooltip.create(text(label)));
        return addRenderableWidget(button);
    }

    private StyledButton action(int x, int y, int w, Component label, Runnable command, String id, boolean primary) {
        return addRenderableWidget(JournalOverlayArt.action(x, y, w, label, command, styles, id, primary));
    }

    private int panelWidth() { return Math.min(720, width - 24); }
    private int panelHeight() { return Math.min(460, height - 20); }
    private int panelLeft() { return (width - panelWidth()) / 2; }
    private int panelTop() { return (height - panelHeight()) / 2; }
    private int footerY() { return panelTop() + panelHeight() - 38; }

    @Override protected void renderContents(GuiGraphics g, int mouseX, int mouseY, float delta) {
        backdrop(g, JournalOverlayArt.scrim(0xE7000000));
        int x = panelLeft(), y = panelTop(), w = panelWidth();
        JournalOverlayArt.panel(g, x, y, w, panelHeight());
        JournalOverlayArt.header(g, x, y, w, 29);
        g.drawString(font, preview == null ? title : text("preview_title"), x + 14, y + 13,
                JournalOverlayArt.titleColor(), false);
        super.renderContents(g, mouseX, mouseY, delta);
        if (list.children().isEmpty()) {
            var message = sequence != 0 ? text("loading") : !error.isEmpty() ? text(error) : text("empty");
            g.drawString(font, message, x + 20, y + 76, JournalOverlayArt.TEXT, false);
        } else if (!error.isEmpty()) {
            g.drawString(font, text(error), x + 14, footerY() - 13, JournalOverlayArt.TEXT, false);
        }
        if (preview != null) renderDetail(g);
        JournalOverlayArt.rail(g, x + 14, footerY() - 4, x + w - 14);
    }

    private void renderDetail(GuiGraphics g) {
        Row row = list.getSelected();
        if (row == null || row.task == null) return;
        int x = list.getRight() + 14, right = panelLeft() + panelWidth() - 14, y = panelTop() + 39;
        int bottom = footerY() - 12;
        g.fill(x, y, right, bottom, JournalOverlayArt.listSurface(false, false));
        g.enableScissor(x, y, right, bottom);
        int next = y + 10 - detailScroll;
        int textWidth = right - x - 20;
        next = drawLines(g, row.label.copy().withStyle(net.minecraft.ChatFormatting.BOLD),
                x + 10, next, textWidth, JournalOverlayArt.titleColor()) + 4;
        var description = row.task.descriptionKey() == null || row.task.descriptionKey().isBlank()
                ? ClientQuestLanguage.text(row.task.description())
                : Component.translatableWithFallback(row.task.descriptionKey(), row.task.description());
        next = drawLines(g, description, x + 10, next, textWidth, JournalOverlayArt.TEXT);
        if (!row.task.objective().isBlank())
            next = drawLines(g, ClientQuestLanguage.text(row.task.objective()), x + 10, next + 8,
                    textWidth, JournalOverlayArt.titleColor());
        for (var step : row.task.steps()) {
            next = drawLines(g, ClientQuestLanguage.text(step.title()), x + 10, next + 6,
                    textWidth, JournalOverlayArt.titleColor());
            next = drawLines(g, ClientQuestLanguage.text(step.description()), x + 10, next,
                    textWidth, JournalOverlayArt.TEXT);
        }
        if (!row.task.rewards().isEmpty()) {
            next = drawLines(g, text("rewards"), x + 10, next + 8, textWidth, JournalOverlayArt.titleColor());
            for (var reward : row.task.rewards())
                next = drawLines(g, Component.literal(reward.item() + " × " + reward.count()), x + 10, next,
                        textWidth, JournalOverlayArt.TEXT);
        }
        g.disableScissor();
        detailHeight = Math.max(0, next + detailScroll + 8 - bottom);
    }

    private int drawLines(GuiGraphics g, Component text, int x, int y, int width, int color) {
        if (text.getString().isBlank()) return y;
        for (FormattedCharSequence line : font.split(text, Math.max(1, width))) {
            g.drawString(font, line, x, y, color, false);
            y += font.lineHeight + 2;
        }
        return y;
    }

    @Override public boolean mouseScrolled(double x, double y, double h, double v) {
        if (preview != null && x > list.getRight() && x < panelLeft() + panelWidth()
                && y >= panelTop() + 39 && y < footerY()) {
            detailScroll = Math.clamp(detailScroll - (int) Math.round(v * 24), 0, detailHeight);
            return true;
        }
        return super.mouseScrolled(x, y, h, v);
    }

    @Override public void onClose() {
        if (sequence != 0 && pendingAction >= CREATE) return;
        if (preview != null) {
            preview = null;
            error = "";
            init();
        } else closeTo(parent);
    }

    private final class BookList extends ObjectSelectionList<Row> {
        BookList(int x, int y, int width, int height) {
            super(QuestBookScreen.this.minecraft, width, Math.max(24, height), y, 28);
            setX(x);
            centerListVertically = false;
        }
        void replace(List<Row> rows) {
            replaceEntries(rows);
            String selection = preview == null ? selected : previewSelected;
            setSelected(rows.stream().filter(row -> row.id.equals(selection)).findFirst()
                    .orElse(preview == null || rows.isEmpty() ? null : rows.getFirst()));
            clampScrollAmount();
        }
        @Override public void setSelected(Row row) {
            if (row != getSelected()) detailScroll = 0;
            super.setSelected(row);
            if (row != null) {
                if (row.task == null) selected = row.id;
                else previewSelected = row.id;
            }
            updateButtons();
        }
        @Override protected void renderListBackground(GuiGraphics g) {}
        @Override protected void renderListSeparators(GuiGraphics g) {}
        @Override protected void renderSelection(GuiGraphics g, int top, int width, int height, int outer, int inner) {}
        @Override public int getRowWidth() { return getWidth() - 16; }
        @Override protected int getScrollbarPosition() { return getRight() - 6; }
        @Override public boolean mouseClicked(double x, double y, int button) {
            if (button == 1 && preview == null && sequence == 0 && isMouseOver(x, y)) {
                Row row = getEntryAtPosition(x, y);
                if (row != null) {
                    setSelected(row);
                    minecraft.setScreen(new BookDialog(-1, row.id, row.label.getString()));
                    return true;
                }
            }
            return super.mouseClicked(x, y, button);
        }
    }

    private final class Row extends ObjectSelectionList.Entry<Row> {
        private final String id;
        private final Component label;
        private final String subline;
        private final QuestDefinition task;
        private final boolean activeBook;

        Row(String id, Component label, String subline, QuestDefinition task, boolean activeBook) {
            this.id = id;
            this.label = label;
            this.subline = subline;
            this.task = task;
            this.activeBook = activeBook;
        }

        @Override public Component getNarration() { return label; }
        @Override public boolean mouseClicked(double x, double y, int button) {
            if (button != 0) return false;
            list.setSelected(this);
            return true;
        }
        @Override public void render(GuiGraphics g, int index, int top, int left, int width, int height,
                                     int mouseX, int mouseY, boolean hover, float delta) {
            boolean chosen = list.getSelected() == this;
            JournalOverlayArt.slab(g, left, top, width, 26, 4, JournalOverlayArt.listSurface(chosen, hover));
            if (chosen || hover) g.fill(left + 1, top + 3, left + 3, top + 23, JournalOverlayArt.accent());
            if (task != null && !task.icon().isBlank()) QuestIcons.render(g, task.icon(), left + 8, top + 5, 16);
            else drawBookIcon(g, left + 8, top + 5, JournalOverlayArt.titleColor());
            g.drawString(font, font.plainSubstrByWidth(label.getString(), Math.max(1, width - 35)), left + 29, top + 3,
                    JournalOverlayArt.titleColor(), false);
            String secondary = activeBook ? text("active").getString() : subline;
            g.drawString(font, font.plainSubstrByWidth(secondary, Math.max(1, width - 35)), left + 29,
                    top + 15, JournalOverlayArt.TEXT, false);
        }
    }

    static void drawBookIcon(GuiGraphics g, int x, int y, int color) {
        g.fill(x + 2, y + 2, x + 13, y + 3, color);
        g.fill(x + 2, y + 3, x + 4, y + 13, color);
        g.fill(x + 12, y + 3, x + 13, y + 11, color);
        g.fill(x + 4, y + 10, x + 13, y + 11, color);
        g.fill(x + 3, y + 13, x + 13, y + 14, color);
        g.fill(x + 6, y + 5, x + 10, y + 6, color);
        g.fill(x + 7, y + 6, x + 9, y + 8, color);
    }

    static Component text(String key, Object... args) {
        return Component.translatable("screen.xero_quest_journal.quest_book." + key, args);
    }

    private final class BookDialog extends AnimatedQuestScreen {
        private final int action;
        private final String id, name;
        private EditBox input;
        private Checkbox push;
        private boolean resolved;

        BookDialog(int action, String id, String name) {
            super(text(switch (action) {
                case CREATE -> "add";
                case RENAME -> "rename";
                case DELETE -> "delete";
                case WORLD -> "scope";
                default -> "manage";
            }));
            this.action = action;
            this.id = id;
            this.name = name;
        }

        private int boxWidth() { return Math.min(370, width - 26); }
        private int boxHeight() { return action == WORLD ? 158 : 126; }
        private int left() { return (width - boxWidth()) / 2; }
        private int top() { return (height - boxHeight()) / 2; }
        @Override protected boolean isModalScreen() { return true; }
        @Override protected void renderModalBackground(GuiGraphics g, float tick) {
            QuestBookScreen.this.render(g, -10000, -10000, tick);
        }
        @Override protected Viewport popupBounds() {
            return new Viewport(left(), top(), left() + boxWidth(), top() + boxHeight());
        }

        @Override protected void init() {
            int x = left() + 14, y = top() + 85, w = boxWidth() - 28;
            int half = (w - 8) / 2;
            if (action == WORLD) {
                push = addRenderableWidget(Checkbox.builder(text("push"), font).pos(x, top() + 51)
                        .tooltip(Tooltip.create(text("push_tooltip")))
                        .maxWidth(w).selected(true).build());
                button(x, y, half, text("world"), () -> submit(WORLD, "", push.selected()), true);
                button(x + half + 8, y, half, text("server"), () -> submit(SERVER, "", push.selected()), true);
                button(x, y + 32, w, Component.translatable("gui.cancel"), this::onClose, false);
            } else if (action == -1) {
                button(x, y, half, text("rename"), () -> replace(RENAME), false);
                button(x + half + 8, y, half, text("delete"), () -> replace(DELETE), false)
                        .active = library.removable().contains(id);
            } else {
                if (action != DELETE) {
                    input = addRenderableWidget(new EditBox(font, x, top() + 46, w, 22, text("name")));
                    input.setMaxLength(64);
                    input.setValue(name);
                    setInitialFocus(input);
                }
                button(x, y, half, Component.translatable("gui.cancel"), this::onClose, false);
                var save = button(x + half + 8, y, half, Component.translatable("gui.done"),
                        () -> submit(action, input == null ? "" : input.getValue().strip(), false), true);
                if (input != null) {
                    save.active = !input.getValue().isBlank();
                    input.setResponder(value -> save.active = !value.isBlank());
                }
            }
        }

        private StyledButton button(int x, int y, int w, Component label, Runnable command, boolean primary) {
            return addRenderableWidget(JournalOverlayArt.action(x, y, w, label, command, styles,
                    "quest-book-dialog-" + x + "-" + y, primary));
        }

        private void replace(int next) {
            minecraft.setScreen(new BookDialog(next, id, name));
        }

        private void submit(int operation, String newName, boolean synchronize) {
            if (resolved) return;
            resolved = true;
            minecraft.setScreen(QuestBookScreen.this);
            request(operation, id, newName, synchronize);
        }

        @Override protected void renderContents(GuiGraphics g, int x, int y, float delta) {
            JournalOverlayArt.panel(g, left(), top(), boxWidth(), boxHeight());
            JournalOverlayArt.header(g, left(), top(), boxWidth(), 27);
            g.drawString(font, title, left() + 14, top() + 12, JournalOverlayArt.titleColor(), false);
            Component body = switch (action) {
                case WORLD -> text("scope_message", name);
                case DELETE -> text("delete_message", name);
                case -1 -> Component.literal(name);
                default -> Component.empty();
            };
            if (!body.getString().isEmpty())
                g.drawString(font, font.plainSubstrByWidth(body.getString(), boxWidth() - 28), left() + 14, top() + 36,
                        JournalOverlayArt.TEXT, false);
            super.renderContents(g, x, y, delta);
        }

        @Override public void onClose() {
            if (resolved) return;
            resolved = true;
            closeTo(QuestBookScreen.this);
        }
        @Override public boolean isPauseScreen() { return false; }
    }

    @Override public boolean isPauseScreen() { return false; }
}
