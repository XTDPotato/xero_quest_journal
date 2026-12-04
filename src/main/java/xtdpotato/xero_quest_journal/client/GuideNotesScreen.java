package xtdpotato.xero_quest_journal.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;
import xtdpotato.xero_quest_journal.core.io.GuideNoteStore;
import xtdpotato.xero_quest_journal.core.model.GuideNote;
import xtdpotato.xero_quest_journal.core.model.GuideNote.Tab;
import xtdpotato.xero_quest_journal.core.network.GuideNoteNetwork;
import xtdpotato.xero_quest_journal.core.network.QuestClientInbox;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

final class GuideNotesScreen extends AnimatedQuestScreen {
    static final int INK = 0xFF252934;
    static final int PAPER = 0xFFF1E9D9;
    private static final int MUTED = 0xFFADB5C3;
    private static final int MENU_ROW = 22;
    private static final float BODY_SCALE = 1.15f;
    private static final AtomicLong SEQUENCE = new AtomicLong();
    private final Screen parent;
    private String deepLink;
    private final ButtonStyleSheet styles = ButtonStyleSheet.load();
    private final EnumMap<Tab, String> filters = new EnumMap<>(Tab.class);
    private final EnumMap<Tab, String> selections = new EnumMap<>(Tab.class);
    private final List<Row> rows = new ArrayList<>();
    private final Scroll listScroll = new Scroll(), detailScroll = new Scroll();
    private List<GuideNote> notes = List.of();
    private List<String> groups = List.of();
    private List<FormattedCharSequence> lines = List.of();
    private Tab tab = Tab.PEOPLE;
    private GuideNote selected;
    private String status = "loading";
    private boolean requested, editing, filterOpen;
    private int left, listRight, detailLeft, right, top, bottom, detailTop, columns, filterOffset;
    private Row pressed;
    private GuideNote context;
    private int menuX, menuY, menuWidth;
    private long pending;
    private int pendingTicks;
    private Consumer<String> result;
    private ScrollRail rail;
    private Row hovered;
    private float hoverAmount;
    private long lastFrame;

    private record Row(GuideNote note, String group, int x, int offset, int w, int h) {}

    GuideNotesScreen(Screen parent) {
        this(parent, "");
    }

    GuideNotesScreen(Screen parent, String noteId) {
        super(text("screen"));
        this.parent = parent;
        deepLink = noteId;
    }

    Screen parentScreen() { return parent; }

    static Component text(String key, Object... args) {
        return Component.translatable("screen.xero_quest_journal.guide." + key, args);
    }

    static Component display(String value) {
        String key = value.startsWith("@") ? value.substring(1) : "";
        return key.startsWith("screen.xero_quest_journal.guide.") ? Component.translatable(key)
                : ClientQuestLanguage.text(value);
    }

    boolean canEdit() {
        return ClientEditMode.enabled() && minecraft.player != null && minecraft.player.hasPermissions(2);
    }

    @Override protected void init() {
        clearWidgets();
        boolean previousMode = editing;
        editing = canEdit();
        left = Math.clamp(width * 7 / 100, 12, 130);
        right = width - left;
        listRight = width * 43 / 100;
        detailLeft = listRight + Math.clamp(width / 26, 17, 64);
        top = 48;
        bottom = Math.max(top + 16, height - 38);
        columns = Math.clamp((listRight - left + 8) / 51, 2, 5);
        int center = width / 2;
        tabButton(Tab.PEOPLE, center - 38, "people");
        tabButton(Tab.KNOWLEDGE, center + 4, "knowledge");
        keyButton(center - 59, 12, "Q", () -> switchTab(Tab.PEOPLE));
        keyButton(center + 43, 12, "E", () -> switchTab(Tab.KNOWLEDGE));
        addRenderableWidget(new JournalNavButton(width - 35, 6, 25, 25, Component.translatable("gui.done"),
                ignored -> onClose(), styles, "guide-close", JournalNavButton.Kind.ICON, "close"));
        if (editing) addRenderableWidget(new EditorIconButton(width - 66, 7, text("add"),
                this::create, styles, "guide-add", "add").dark());
        addRenderableWidget(new JournalNavButton(left, bottom + 7, listRight - left, 23, text("filter"),
                ignored -> toggleFilter(), styles, "guide-filter", JournalNavButton.Kind.ACTION, "guide-filter") {
            @Override protected void renderSurface(GuiGraphics g, ButtonStyle style, int background, int border) {
                int diameter = getHeight();
                int color = isHoveredOrFocused() || filterOpen ? JournalOverlayArt.titleColor() : PAPER;
                MailDecor.circle(g, getX(), getY(), diameter, color);
                MailDecor.circle(g, getRight() - diameter, getY(), diameter, color);
                g.fill(getX() + diameter / 2, getY(), getRight() - diameter / 2, getBottom(), color);
            }
            @Override protected void renderContent(GuiGraphics g, ButtonStyle style, int color) {
                GuideNoteIcons.draw(g, "filter", getX() + 8, getY() + 5, 13, INK);
                String label = text("filter_value", groupName(filter())).getString();
                g.drawString(font, font.plainSubstrByWidth(label, getWidth() - 42), getX() + 26, getY() + 7, INK, false);
                GuideNoteIcons.draw(g, filterOpen ? "up" : "down", getRight() - 18, getY() + 6, 11, INK);
            }
        });
        rail = addRenderableWidget(new ScrollRail(listRight + 3, top, bottom - top, listScroll.motion));
        if (!requested || previousMode != editing) {
            requested = true;
            status = "loading";
            if (!editing) notes = List.of();
            send(GuideNoteNetwork.Request.load(SEQUENCE.incrementAndGet(), editing), state -> status = state);
        }
        rebuild();
    }

    private void tabButton(Tab value, int x, String icon) {
        JournalNavButton button = new JournalNavButton(x, 3, 34, 33, text(icon), ignored -> switchTab(value),
                styles, "guide-" + icon, JournalNavButton.Kind.TAB, icon) {
            @Override protected void renderContent(GuiGraphics g, ButtonStyle style, int color) {
                GuideNoteIcons.draw(g, icon, getX() + 8, getY() + 6, 18,
                        tab == value ? INK : isHoveredOrFocused() ? PAPER : MUTED);
            }
        };
        button.setSelectionHighlighted(tab == value);
        addRenderableWidget(button);
    }

    private void keyButton(int x, int y, String key, Runnable action) {
        addRenderableWidget(new JournalNavButton(x, y, 14, 14, Component.literal(key),
                ignored -> action.run(), styles, "guide-key-" + key, JournalNavButton.Kind.KEY, "none"));
    }

    private void switchTab(Tab next) {
        if (tab == next) return;
        tab = next;
        closeMenus();
        listScroll.reset();
        detailScroll.reset();
        init();
        revealSelection();
    }

    private String filter() { return filters.getOrDefault(tab, ""); }
    private static Component groupName(String group) { return group.isEmpty() ? text("all") : display(group); }
    String groupKey(Tab type, String value) {
        return notes.stream().filter(note -> note.tab() == type)
                .map(GuideNote::group).filter(group -> group.equals(value) || display(group).getString().equals(value))
                .findFirst().orElse(value);
    }

    int positionOf(GuideNote entry) {
        int position = 0;
        for (GuideNote note : notes) {
            if (note.tab() == entry.tab() && note.group().equals(entry.group())) position++;
            if (note.id().equals(entry.id())) return position;
        }
        return 0;
    }

    private void rebuild() {
        var sections = new LinkedHashMap<String, List<GuideNote>>();
        for (GuideNote note : notes) {
            if (note.tab() == tab) sections.computeIfAbsent(note.group(), key -> new ArrayList<>()).add(note);
        }
        groups = List.copyOf(sections.keySet());
        if (!filter().isEmpty() && !groups.contains(filter())) filters.remove(tab);
        rows.clear();
        int y = 4;
        int available = listRight - left;
        int gap = 8;
        int cardWidth = (available - (columns - 1) * gap) / columns;
        int cardHeight = Math.clamp(cardWidth + 8, 42, 105);
        int rowHeight = Math.clamp(height / 18, 24, 52);
        for (var section : sections.entrySet()) {
            if (!filter().isEmpty() && !filter().equals(section.getKey())) continue;
            rows.add(new Row(null, section.getKey(), left, y, available, 19));
            y += 22;
            int index = 0;
            for (var note : section.getValue()) {
                if (tab == Tab.PEOPLE) {
                    int col = index % columns;
                    int x = left + col * (cardWidth + gap);
                    int w = col == columns - 1 ? listRight - x : cardWidth;
                    rows.add(new Row(note, "", x, y + index / columns * (cardHeight + gap), w, cardHeight));
                    index++;
                } else {
                    rows.add(new Row(note, "", left, y, available, rowHeight));
                    y += rowHeight + 6;
                }
            }
            if (tab == Tab.PEOPLE) y += (index + columns - 1) / columns * (cardHeight + gap);
            y += 8;
        }
        listScroll.motion.limit(y - (bottom - top));
        rail.visible = listScroll.motion.maximum() > 0;
        String id = selections.getOrDefault(tab, "");
        GuideNote next = rows.stream().map(Row::note).filter(note -> note != null && note.id().equals(id))
                .findFirst().orElseGet(() -> rows.stream().map(Row::note).filter(java.util.Objects::nonNull).findFirst().orElse(null));
        select(next);
    }

    private void select(GuideNote note) {
        if (!java.util.Objects.equals(selected, note)) detailScroll.reset();
        selected = note;
        if (note != null) selections.put(tab, note.id());
        detailTop = top + (note != null && !note.subtitle().isEmpty() ? 66 : 49);
        lines = note == null || note.body().isEmpty() ? List.of()
                : font.split(display(note.body()), Math.max(1, (int) ((right - detailLeft - 9) / BODY_SCALE)));
        detailScroll.motion.limit(lines.size() * 14 - (height - 16 - detailTop));
    }

    void showSaved(GuideNote note) {
        tab = note.tab();
        if (!filter().isEmpty() && !filter().equals(note.group())) filters.remove(tab);
        selections.put(tab, note.id());
        init();
        revealSelection();
    }

    private void revealSelection() {
        for (Row row : rows) {
            if (row.note == null || !row.note.equals(selected)) continue;
            double current = listScroll.motion.target();
            int viewportHeight = bottom - top;
            if (row.offset < current + 3) listScroll.motion.to(row.offset - 3);
            else if (row.offset + row.h > current + viewportHeight - 3)
                listScroll.motion.to(row.offset + row.h - viewportHeight + 3);
            break;
        }
    }

    private void create() {
        if (canEdit() && pending == 0 && status.equals("loaded"))
            minecraft.setScreen(new GuideNoteEditorScreen(this, null, tab, filter(),
                    "note_" + UUID.randomUUID().toString().replace("-", "")));
    }

    boolean submit(GuideNote original, GuideNote changed, Consumer<String> callback) {
        return submit(original, changed, 0, callback);
    }

    boolean submit(GuideNote original, GuideNote changed, int position, Consumer<String> callback) {
        if (!canEdit() || pending != 0) return false;
        GuideNoteNetwork.Request request;
        try { request = GuideNoteNetwork.Request.edit(SEQUENCE.incrementAndGet(), original, changed, position); }
        catch (IllegalArgumentException tooLarge) {
            callback.accept("too_large");
            return true;
        }
        send(request, callback);
        return true;
    }

    private void send(GuideNoteNetwork.Request request, Consumer<String> callback) {
        if (minecraft.getConnection() == null || !minecraft.getConnection().hasChannel(GuideNoteNetwork.Request.TYPE.id())) {
            callback.accept("unavailable");
            return;
        }
        pending = request.sequence();
        pendingTicks = 160;
        result = callback;
        PacketDistributor.sendToServer(request);
    }

    @Override public void tick() {
        super.tick();
        if (pending == 0 && editing != canEdit() && minecraft.screen == this) {
            closeMenus();
            init();
        }
        if (pending != 0) {
            var state = QuestClientInbox.takeGuideResult(pending);
            if (state != null) {
                String outcome = state.result();
                if (!state.json().isEmpty()) {
                    try {
                        applyNotes(state.json());
                    } catch (RuntimeException invalid) { outcome = "invalid"; }
                }
                finish(outcome);
            } else if (--pendingTicks == 0) finish("error");
        }
        if (pending == 0 && minecraft.screen == this) {
            var sync = QuestClientInbox.takeGuideNotes();
            if (sync != null && !sync.json().isEmpty()) {
                try {
                    applyNotes(sync.json());
                    status = "loaded";
                } catch (RuntimeException invalid) { status = "invalid"; }
            }
        }
    }

    private void applyNotes(String json) {
        var updated = GuideNoteStore.decode(json);
        if (!notes.equals(updated)) {
            notes = updated;
            closeMenus();
        }
        if (!deepLink.isEmpty()) {
            GuideNote target = notes.stream().filter(note -> note.id().equals(deepLink)).findFirst().orElse(null);
            if (target != null) {
                deepLink = "";
                tab = target.tab();
                filters.remove(tab);
                selections.put(tab, target.id());
                init();
                revealSelection();
                return;
            }
        }
        rebuild();
    }

    private void finish(String outcome) {
        Consumer<String> callback = result;
        pending = 0;
        result = null;
        callback.accept(outcome);
    }

    @Override protected void renderContents(GuiGraphics g, int mx, int my, float delta) {
        g.fill(0, 0, width, 37, JournalOverlayArt.headerColor());
        g.fill(0, 37, width, 38, JournalOverlayArt.edgeColor());
        GuideNoteIcons.draw(g, "notes", left, 11, 16, JournalOverlayArt.accent());
        String heading = text("heading", text(tab == Tab.PEOPLE ? "people" : "knowledge")).getString();
        g.drawString(font, font.plainSubstrByWidth(heading, Math.max(8, width / 2 - 64 - left - 20)),
                left + 21, 15, JournalOverlayArt.titleColor(), false);
        long now = System.nanoTime();
        double dt = lastFrame == 0 ? 1. / 60 : Math.clamp((now - lastFrame) / 1e9, 0, .1);
        lastFrame = now;
        listScroll.advance(dt);
        detailScroll.advance(dt);
        Row hit = filterOpen || context != null || inputBlocked() ? null : rowAt(mx, my);
        if (hit != hovered) {
            hovered = hit;
            hoverAmount = 0;
        }
        hoverAmount = animationMillis() == 0 ? 1 : (float) (1 - (1 - hoverAmount) * Math.exp(-24 * dt));
        drawList(g);
        drawDetails(g);
        super.renderContents(g, filterOpen || context != null ? -10000 : mx, filterOpen || context != null ? -10000 : my, delta);
        drawMenus(g, mx, my);
    }

    private void drawList(GuiGraphics g) {
        g.enableScissor(left - 5, top, listRight + 4, bottom);
        for (Row row : rows) {
            int y = rowY(row);
            if (y + row.h + 3 <= top || y - 3 >= bottom) continue;
            if (row.note == null) {
                g.drawString(font, font.plainSubstrByWidth(groupName(row.group).getString(), row.w),
                        row.x, y + 3, JournalOverlayArt.titleColor(), false);
            } else if (row != hovered) drawRow(g, row, y, false);
        }
        if (hovered != null) drawRow(g, hovered, rowY(hovered), true);
        g.disableScissor();
        if (rows.isEmpty()) {
            Component empty = text(status.equals("loaded") ? "empty" : "status." + status);
            int y = top + 8;
            for (var line : font.split(empty, listRight - left)) {
                g.drawString(font, line, left, y, MUTED, false);
                y += 12;
            }
        }
    }

    private void drawRow(GuiGraphics g, Row row, int y, boolean over) {
        boolean current = row.note.equals(selected);
        g.pose().pushPose();
        if (over) {
            float scale = 1 + (tab == Tab.PEOPLE ? .055f : .025f) * hoverAmount;
            float cx = row.x + row.w / 2f, cy = y + row.h / 2f;
            g.pose().translate(cx, cy, 0);
            g.pose().scale(scale, scale, 1);
            g.pose().translate(-cx, -cy, 0);
        }
        boolean bright = current && tab == Tab.KNOWLEDGE;
        g.fill(row.x, y, row.x + row.w, y + row.h,
                bright ? JournalOverlayArt.titleColor() : JournalOverlayArt.listSurface(current, over));
        if (tab == Tab.PEOPLE) {
            int labelHeight = 16;
            int size = Math.min(row.w - 10, row.h - labelHeight - 8);
            int iconX = row.x + (row.w - size) / 2;
            int iconY = y + (row.h - labelHeight - size) / 2;
            if (row.note.icon().isEmpty()) GuideNoteIcons.draw(g, "people", iconX, iconY, size, MUTED);
            else QuestIcons.render(g, row.note.icon(), iconX, iconY, size);
            g.fill(row.x, y + row.h - labelHeight, row.x + row.w, y + row.h,
                    JournalOverlayArt.listSurface(current, over));
            String label = font.plainSubstrByWidth(display(row.note.label()).getString(), row.w - 6);
            g.drawString(font, label, row.x + (row.w - font.width(label)) / 2, y + row.h - 12, PAPER, false);
        } else {
            int reserved = current ? 17 : 12;
            if (current) g.fill(row.x + 2, y + 3, row.x + 4, y + row.h - 3, JournalOverlayArt.edgeColor());
            if (!row.note.icon().isEmpty()) {
                QuestIcons.render(g, row.note.icon(), row.x + reserved - 4, y + (row.h - 16) / 2, 16);
                reserved += 20;
            }
            String label = font.plainSubstrByWidth(display(row.note.label()).getString(), row.w - reserved - 20);
            g.drawString(font, label, row.x + reserved, y + (row.h - 8) / 2, bright ? INK : PAPER, false);
        }
        if (current || over) g.renderOutline(row.x, y, row.w, row.h, over ? PAPER : JournalOverlayArt.accent());
        g.pose().popPose();
    }

    private void drawDetails(GuiGraphics g) {
        if (selected == null) return;
        String title = display(selected.title().isEmpty() ? selected.label() : selected.title()).getString();
        drawScaled(g, FormattedCharSequence.forward(font.plainSubstrByWidth(title, (right - detailLeft) / 2),
                net.minecraft.network.chat.Style.EMPTY), detailLeft, top + 8, 2, JournalOverlayArt.titleColor());
        if (!selected.subtitle().isEmpty()) {
            String subtitle = display(selected.subtitle()).getString();
            g.drawString(font, font.plainSubstrByWidth(subtitle, right - detailLeft), detailLeft, top + 36, PAPER, false);
        }
        g.fill(detailLeft, detailTop - 13, right, detailTop - 12, JournalOverlayArt.edgeColor());
        g.fill(detailLeft, detailTop - 14, detailLeft + 9, detailTop - 11, JournalOverlayArt.accent());
        g.enableScissor(detailLeft, detailTop, right, height - 16);
        int y = detailTop - detailScroll.pixels();
        for (var line : lines) {
            if (y + 14 >= detailTop && y < height - 16) drawScaled(g, line, detailLeft, y, BODY_SCALE, PAPER);
            y += 14;
        }
        g.disableScissor();
    }

    private void drawScaled(GuiGraphics g, FormattedCharSequence text, int x, int y, float scale, int color) {
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().scale(scale, scale, 1);
        g.drawString(font, text, 0, 0, color, false);
        g.pose().popPose();
    }

    private int visibleFilters() { return Math.min(groups.size() + 1, Math.max(1, (bottom - top - 8) / MENU_ROW)); }
    private int filterTop() { return bottom + 5 - visibleFilters() * MENU_ROW; }
    private String filterAt(int index) { return index == 0 ? "" : groups.get(index - 1); }

    private void drawMenus(GuiGraphics g, int mx, int my) {
        int fy = filterTop();
        renderAnimatedMenu(g, "guide-filter", filterOpen ? tab : null, viewport(left - 2, fy - 2, listRight + 2, bottom + 7), () -> {
            g.fill(left, fy, listRight, bottom + 5, JournalOverlayArt.panelColor());
            g.renderOutline(left, fy, listRight - left, visibleFilters() * MENU_ROW, JournalOverlayArt.edgeColor());
            for (int i = 0; i < visibleFilters(); i++) {
                String key = filterAt(i + filterOffset);
                int y = fy + i * MENU_ROW;
                boolean active = key.equals(filter());
                menuRow(g, left + 1, y + 1, listRight - left - 2, text("filter_value", groupName(key)),
                        active || contains(mx, my, left, y, listRight, y + MENU_ROW));
                if (active) g.fill(listRight - 11, y + 8, listRight - 7, y + 12, JournalOverlayArt.accent());
            }
        });
        renderAnimatedMenu(g, "guide-context", context, viewport(menuX - 2, menuY - 2,
                menuX + menuWidth + 2, menuY + 3 * MENU_ROW + 2), () -> {
            g.fill(menuX, menuY, menuX + menuWidth, menuY + 3 * MENU_ROW, JournalOverlayArt.panelColor());
            g.renderOutline(menuX, menuY, menuWidth, 3 * MENU_ROW, JournalOverlayArt.edgeColor());
            String[] actions = {"edit_card", "edit_details", "delete"};
            for (int i = 0; i < actions.length; i++) {
                int y = menuY + i * MENU_ROW;
                menuRow(g, menuX + 1, y + 1, menuWidth - 2, text(actions[i]),
                        contains(mx, my, menuX, y, menuX + menuWidth, y + MENU_ROW));
            }
        });
    }

    private void menuRow(GuiGraphics g, int x, int y, int w, Component label, boolean hover) {
        if (hover) g.fill(x, y, x + w, y + MENU_ROW - 2, JournalOverlayArt.listSurface(false, true));
        g.drawString(font, font.plainSubstrByWidth(label.getString(), w - 24), x + 9, y + 6,
                hover ? JournalOverlayArt.titleColor() : PAPER, false);
    }

    private void toggleFilter() {
        filterOpen = !filterOpen;
        context = null;
        if (filterOpen) filterOffset = 0;
    }

    private void closeMenus() { filterOpen = false; context = null; pressed = null; }
    private int rowY(Row row) { return top + row.offset - listScroll.pixels(); }
    private static boolean contains(double x, double y, int l, int t, int r, int b) {
        return x >= l && x < r && y >= t && y < b;
    }

    private Row rowAt(double x, double y) {
        if (!contains(x, y, left, top, listRight, bottom)) return null;
        for (Row row : rows) {
            int yy = rowY(row);
            if (row.note != null && contains(x, y, row.x, yy, row.x + row.w, yy + row.h)) return row;
        }
        return null;
    }

    @Override public boolean mouseClicked(double x, double y, int button) {
        if (inputBlocked()) return true;
        pressed = null;
        if (context != null) {
            GuideNote note = context;
            context = null;
            if (button == 0 && contains(x, y, menuX, menuY, menuX + menuWidth, menuY + 3 * MENU_ROW) && canEdit()) {
                int action = ((int) y - menuY) / MENU_ROW;
                if (action < 2) edit(note, action == 1);
                else minecraft.setScreen(new QuestConfirmScreen(this, text("delete_confirm", display(note.label())),
                        () -> submit(note, null, outcome -> {
                            if (!outcome.equals("deleted")) XeroTips.show(text("status." + outcome));
                        })));
            }
            return true;
        }
        if (filterOpen) {
            filterOpen = false;
            if (button == 0 && contains(x, y, left, filterTop(), listRight, bottom + 5)) {
                filters.put(tab, filterAt(filterOffset + ((int) y - filterTop()) / MENU_ROW));
                listScroll.reset();
                rebuild();
            }
            return true;
        }
        Row row = rowAt(x, y);
        if (row != null) {
            if (button == 0) pressed = row;
            else if (button == 1 && canEdit()) {
                select(row.note);
                openContext(row.note, (int) x, (int) y);
            }
            return true;
        }
        if (button == 1 && canEdit() && selected != null && contains(x, y, detailLeft, top, right, height - 16)) {
            openContext(selected, (int) x, (int) y);
            return true;
        }
        return super.mouseClicked(x, y, button);
    }

    private void edit(GuideNote note, boolean details) {
        var editor = new GuideNoteEditorScreen(this, note, note.tab(), note.group(), note.id());
        if (details) editor.focusDetails();
        minecraft.setScreen(editor);
    }

    private void openContext(GuideNote note, int x, int y) {
        context = note;
        menuWidth = Math.max(132, font.width(text("edit_details")) + 30);
        menuX = Math.clamp(x, 4, Math.max(4, width - menuWidth - 4));
        menuY = Math.clamp(y, 38, Math.max(38, height - 3 * MENU_ROW - 4));
    }

    @Override public boolean mouseReleased(double x, double y, int button) {
        if (button == 0 && pressed != null) {
            Row row = pressed;
            pressed = null;
            if (!inputBlocked() && row == rowAt(x, y)) select(row.note);
            return true;
        }
        return super.mouseReleased(x, y, button);
    }

    @Override public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        if (inputBlocked() || context != null) return true;
        pressed = null;
        if (filterOpen) {
            if (vertical != 0) filterOffset = Math.clamp(filterOffset - (int) Math.signum(vertical),
                    0, groups.size() + 1 - visibleFilters());
        } else if (contains(x, y, left - 5, top, listRight + 12, bottom)) {
            listScroll.wheel(-vertical * (tab == Tab.PEOPLE ? 51 : 34));
        } else if (contains(x, y, detailLeft, top, right, height - 16)) {
            detailScroll.wheel(-vertical * 35);
        } else return super.mouseScrolled(x, y, horizontal, vertical);
        return true;
    }

    @Override public boolean keyPressed(int key, int scan, int modifiers) {
        if (inputBlocked()) return true;
        if (context != null || filterOpen) {
            if (key == GLFW.GLFW_KEY_ESCAPE) closeMenus();
            return true;
        }
        switch (key) {
            case GLFW.GLFW_KEY_Q -> switchTab(Tab.PEOPLE);
            case GLFW.GLFW_KEY_E -> switchTab(Tab.KNOWLEDGE);
            case GLFW.GLFW_KEY_W, GLFW.GLFW_KEY_UP -> moveSelection(-1, true);
            case GLFW.GLFW_KEY_S, GLFW.GLFW_KEY_DOWN -> moveSelection(1, true);
            case GLFW.GLFW_KEY_A, GLFW.GLFW_KEY_LEFT -> moveSelection(-1, false);
            case GLFW.GLFW_KEY_D, GLFW.GLFW_KEY_RIGHT -> moveSelection(1, false);
            case GLFW.GLFW_KEY_PAGE_UP -> detailScroll.wheel(-(height - detailTop) * .8);
            case GLFW.GLFW_KEY_PAGE_DOWN -> detailScroll.wheel((height - detailTop) * .8);
            default -> { return super.keyPressed(key, scan, modifiers); }
        }
        return true;
    }

    private void moveSelection(int direction, boolean vertical) {
        List<Row> entries = rows.stream().filter(row -> row.note != null).toList();
        if (entries.isEmpty() || !vertical && tab != Tab.PEOPLE) return;
        int index = 0;
        while (index < entries.size() - 1 && !entries.get(index).note.equals(selected)) index++;
        Row current = entries.get(index);
        if (vertical && tab == Tab.PEOPLE) {
            for (int i = index + direction; i >= 0 && i < entries.size(); i += direction) {
                Row row = entries.get(i);
                if (row.offset == current.offset) continue;
                int nearest = i;
                for (int j = i + direction; j >= 0 && j < entries.size()
                        && entries.get(j).offset == row.offset; j += direction) {
                    if (Math.abs(entries.get(j).x - current.x) < Math.abs(entries.get(nearest).x - current.x)) nearest = j;
                }
                select(entries.get(nearest).note);
                break;
            }
        } else select(entries.get(Math.clamp(index + direction, 0, entries.size() - 1)).note);
        revealSelection();
    }

    @Override public void onClose() {
        if (context != null || filterOpen) closeMenus();
        else closeTo(parent);
    }

    @Override protected boolean isModalScreen() { return true; }
    @Override protected int popupScrimColor() { return 0xB3232A36; }
    @Override protected void renderModalBackground(GuiGraphics g, float delta) {
        if (parent == null) return;
        if (parent.width != width || parent.height != height) parent.resize(minecraft, width, height);
        parent.render(g, -10000, -10000, delta);
    }

    @Override public boolean isPauseScreen() { return false; }

    private static final class Scroll {
        final SmoothScroll motion = new SmoothScroll();
        double extension;

        void reset() { motion.jump(0); extension = 0; }
        int pixels() { return (int) Math.round(motion.position() + extension); }
        void wheel(double delta) {
            double target = motion.target() + delta;
            motion.to(target);
            if (animationMillis() == 0) { motion.jump(motion.target()); return; }
            double excess = target - motion.target();
            if (excess != 0) extension = Math.clamp(extension + excess * .22, -16, 16);
        }
        void advance(double dt) {
            motion.advance(dt);
            extension *= Math.exp(-12 * dt);
            if (Math.abs(extension) < .05) extension = 0;
        }
    }
}
