package xtdpotato.xero_quest_journal.client;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

import static xtdpotato.xero_quest_journal.client.QuestChatScreen.label;

final class QuestChatComposerTools {
    private enum Panel { PHRASES, EMOTES, FAVORITES, GROUPS }
    private static final String FAVORITES = "favorites";
    private static final String ALL = "all";
    private static final int BUTTON = 20;
    private static final int TAB = 42;
    private final QuestChatScreen screen;
    private final ElasticScroll tabs = new ElasticScroll();
    private final ElasticScroll editorTabs = new ElasticScroll();
    private final ElasticScroll grid = new ElasticScroll();
    private final ElasticScroll groupList = new ElasticScroll();
    private final UiMotion phraseButton = new UiMotion(false, System.nanoTime());
    private final UiMotion emoteButton = new UiMotion(false, System.nanoTime());
    private final List<Target> targets = new ArrayList<>();
    private final HashMap<String, Double> orderPositions = new HashMap<>();
    private Panel panel;
    private Rect bounds, tabArea, gridArea, groupArea, orderArea;
    private Rect phraseControl, emoteControl;
    private String group = QuestChatEmotes.DEFAULT_GROUPS.getFirst(), preview = group;
    private String favoriteFilter = ALL;
    private List<String> editing;
    private List<String> favoriteDraft, groupDraft;
    private Target pressed;
    private int pressedButton;
    private boolean captured, dragged;
    private double startX, startY, startScroll;
    private ElasticScroll dragScroll;
    private String reorder;
    private double reorderX;
    private long orderFrame;
    private String hoverId;
    private final UiMotion hover = new UiMotion(false, System.nanoTime());
    private Font font;

    QuestChatComposerTools(QuestChatScreen screen) {
        this.screen = screen;
    }

    boolean open() { return panel != null; }
    private boolean fullScreen() { return panel == Panel.FAVORITES || panel == Panel.GROUPS; }
    boolean pointerCaptured() { return captured; }

    void close() {
        switchPanel(null);
    }

    private void switchPanel(Panel next) {
        if (panel == next) return;
        panel = next;
        pressed = null;
        resetDrag(false);
        targets.clear();
        if (!fullScreen()) {
            editing = favoriteDraft = groupDraft = null;
        } else if (favoriteDraft == null) {
            var prefs = ClientPreferences.get();
            favoriteDraft = new ArrayList<>(prefs.chatFavoriteEmotes);
            groupDraft = new ArrayList<>(prefs.chatEmoteGroups);
            favoriteFilter = ALL;
            preview = group.equals(FAVORITES) ? QuestChatEmotes.GROUPS.getFirst() : group;
            if (!QuestChatEmotes.GROUPS.contains(preview)) preview = QuestChatEmotes.GROUPS.getFirst();
            orderPositions.clear();
            orderFrame = 0;
            editorTabs.jump(0);
        }
        if (fullScreen()) editing = next == Panel.FAVORITES ? favoriteDraft : groupDraft;
        grid.jump(0);
        groupList.jump(0);
    }

    void render(GuiGraphics g, Font font, int mx, int my, int left, int right, int footer, boolean active) {
        this.font = font;
        targets.clear();
        tabArea = gridArea = groupArea = orderArea = null;
        if (!active && open()) close();
        phraseControl = new Rect(left, footer + 12, BUTTON, BUTTON);
        emoteControl = new Rect(right - 46, footer + 12, BUTTON, BUTTON);
        long now = System.nanoTime();
        int duration = AnimatedQuestScreen.popupAnimationMillis();
        phraseButton.target(panel == Panel.PHRASES, now, duration);
        emoteButton.target(panel != null && panel != Panel.PHRASES, now, duration);
        circleButton(g, phraseControl, "phrases", label("phrases"), phraseButton.eased(), active, mx, my);
        circleButton(g, emoteControl, "emotes", label("emotes"), emoteButton.eased(), active, mx, my);
        if (panel == null) {
            screen.renderAnimatedMenu(g, "chat-composer", null, screen.viewport(0, 0, 0, 0), 0, true, () -> {});
            screen.renderAnimatedMenu(g, "chat-emote-editor", null, screen.viewport(0, 0, 0, 0), 0, true, () -> {});
            return;
        }

        if (panel == Panel.PHRASES) {
            int w = Math.min(188, right - left);
            int h = Math.min(188, footer);
            bounds = new Rect(left, footer - h, w, h);
        } else if (panel == Panel.EMOTES) {
            int w = Math.min(310, right - left);
            int h = Math.min(204, footer);
            bounds = new Rect(right - w, footer - h, w, h);
        } else {
            bounds = new Rect(0, 0, g.guiWidth(), g.guiHeight());
        }
        Panel shown = panel;
        boolean editor = fullScreen();
        if (editor)
            screen.renderAnimatedMenu(g, "chat-composer", null, screen.viewport(0, 0, 0, 0), 0, true, () -> {});
        screen.renderAnimatedMenu(g, editor ? "chat-emote-editor" : "chat-composer", editor ? "emote-editor" : shown,
                screen.viewport(bounds.x, bounds.y, bounds.right(), bounds.bottom()), 0, true, () -> {
                    if (editor) renderEditorFrame(g, mx, my);
                    else JournalOverlayArt.panel(g, bounds.x, bounds.y, bounds.w, bounds.h);
                    switch (shown) {
                        case PHRASES -> renderPhrases(g, mx, my);
                        case EMOTES -> renderEmotes(g, mx, my);
                        case FAVORITES -> renderFavorites(g, mx, my);
                        case GROUPS -> renderGroups(g, mx, my);
                    }
                });
        if (!editor)
            screen.renderAnimatedMenu(g, "chat-emote-editor", null, screen.viewport(0, 0, 0, 0), 0, true, () -> {});
    }

    private void renderEditorFrame(GuiGraphics g, int mx, int my) {
        int w = bounds.w, h = bounds.h;
        g.fillGradient(0, 0, w, h, JournalOverlayArt.headerColor() | 0xFF000000,
                JournalOverlayArt.panelColor() | 0xFF000000);
        g.fill(0, 0, w, 36, JournalOverlayArt.panelColor() | 0xFF000000);
        g.fill(0, h - 35, w, h, JournalOverlayArt.panelColor() | 0xFF000000);
        JournalOverlayArt.rail(g, 12, 35, w - 12);
        JournalOverlayArt.rail(g, 12, h - 36, w - 12);
        int center = w / 2;
        drawFit(g, label("manage_groups").copy().withStyle(ChatFormatting.BOLD), 14, 14,
                Math.max(0, center - 103), JournalOverlayArt.titleColor());
        action(g, mx, my, "editor:groups", label("saved_groups"), new Rect(center - 82, 6, 80, 23),
                panel == Panel.GROUPS, () -> switchPanel(Panel.GROUPS));
        action(g, mx, my, "editor:favorites", label("edit_favorites"), new Rect(center + 2, 6, 80, 23),
                panel == Panel.FAVORITES, () -> switchPanel(Panel.FAVORITES));
        iconAction(g, mx, my, "cancel", Component.translatable("gui.cancel"), "close",
                new Rect(w - 32, 6, 23, 23), this::dismiss);
    }

    private void circleButton(GuiGraphics g, Rect r, String id, Component name, float amount, boolean active,
                              int mx, int my) {
        boolean hot = active && panel == null && r.contains(mx, my);
        boolean pressedHere = active && pressed != null && pressed.id.equals(id);
        int base = JournalOverlayArt.actionSurface(true, hot, pressedHere);
        circle(g, r, JournalOverlayArt.faded(base, (active ? 1F : .45F) * (1 - amount)), false);
        circle(g, r, JournalOverlayArt.faded(JournalOverlayArt.titleColor(), hot ? 1F : amount), true);
        int icon = JournalOverlayArt.mix(JournalOverlayArt.actionText(true, base), JournalOverlayArt.titleColor(), amount);
        int x = r.x + 5, y = r.y + 5;
        if (id.equals("phrases")) {
            for (int i = 0; i < 3; i++) {
                g.fill(x, y + 1 + i * 3, x + 2, y + 2 + i * 3, icon);
                g.fill(x + 4, y + 1 + i * 3, x + 10, y + 2 + i * 3, icon);
            }
        } else {
            g.fill(x + 2, y, x + 8, y + 1, icon);
            g.fill(x + 2, y + 9, x + 8, y + 10, icon);
            g.fill(x, y + 2, x + 1, y + 8, icon);
            g.fill(x + 9, y + 2, x + 10, y + 8, icon);
            for (int dy : new int[]{1, 8}) {
                g.fill(x + 1, y + dy, x + 2, y + dy + 1, icon);
                g.fill(x + 8, y + dy, x + 9, y + dy + 1, icon);
            }
            g.fill(x + 2, y + 3, x + 4, y + 5, icon);
            g.fill(x + 6, y + 3, x + 8, y + 5, icon);
            g.fill(x + 3, y + 6, x + 7, y + 7, icon);
        }
        if (active && (panel == null || panel == Panel.PHRASES || panel == Panel.EMOTES)) {
            Panel wanted = id.equals("phrases") ? Panel.PHRASES : Panel.EMOTES;
            target(id, r, () -> switchPanel(panel == wanted ? null : wanted));
            if (hot) screen.setTooltipForNextRenderPass(name);
        }
    }

    private static void circle(GuiGraphics g, Rect r, int color, boolean outline) {
        int[] inset = {7, 5, 4, 3, 2, 1, 1, 0, 0, 0, 0, 0, 0, 1, 1, 2, 3, 4, 5, 7};
        if ((color >>> 24) == 0) return;
        for (int row = 0; row < inset.length; row++) {
            int left = r.x + inset[row], right = r.right() - inset[row], y = r.y + row;
            if (!outline || row == 0 || row == inset.length - 1) g.fill(left, y, right, y + 1, color);
            else {
                int stroke = Math.max(1, Math.max(inset[row - 1], inset[row + 1]) - inset[row]);
                g.fill(left, y, left + stroke, y + 1, color);
                g.fill(right - stroke, y, right, y + 1, color);
            }
        }
    }

    private void renderPhrases(GuiGraphics g, int mx, int my) {
        heading(g, label("phrases"));
        int count = 8;
        int row = 19;
        gridArea = new Rect(bounds.x + 7, bounds.y + 25, bounds.w - 14, bounds.h - 31);
        grid.limit(count * row - gridArea.h);
        grid.advance(ClientPreferences.get().reducedMotion);
        g.enableScissor(gridArea.x, gridArea.y, gridArea.right(), gridArea.bottom());
        for (int i = 0; i < count; i++) {
            Component phrase = label("phrase." + (i + 1));
            var r = new Rect(gridArea.x, gridArea.y + i * row - grid.pixels(), gridArea.w, row - 1);
            var hit = r.clip(gridArea);
            if (hit == null) continue;
            drawAction(g, hit.contains(mx, my) ? mx : -1, my, "phrase:" + i, phrase, r, false);
            target("phrase:" + i, hit, () -> {
                screen.insertChatDraft(phrase.getString());
                close();
            });
        }
        g.disableScissor();
    }

    private void renderEmotes(GuiGraphics g, int mx, int my) {
        boolean favorites = group.equals(FAVORITES);
        boolean custom = group.equals(ClientChatEmotes.GROUP);
        heading(g, label("emote_group." + group));
        if (custom) iconAction(g, mx, my, "import", label("import_emote"), "add",
                new Rect(bounds.right() - 24, bounds.y + 3, 17, 16), ClientChatEmotes::choosePng);
        gridArea = new Rect(bounds.x + 7, bounds.y + 25, bounds.w - 14, Math.max(1, bounds.h - 68));
        var prefs = ClientPreferences.get();
        List<String> emotes = favorites ? prefs.chatFavoriteEmotes : custom ? prefs.chatCustomEmotes
                : ids(QuestChatEmotes.group(group));
        drawGrid(g, gridArea, emotes, favorites || custom, mx, my);
        var gear = new Rect(bounds.right() - 34, bounds.bottom() - 35, 27, 27);
        tabArea = new Rect(bounds.x + 7, gear.y, gear.x - bounds.x - 11, gear.h);
        tabs.limit((prefs.chatEmoteGroups.size() + 2) * TAB - tabArea.w);
        tabs.advance(prefs.reducedMotion);
        g.enableScissor(tabArea.x, tabArea.y, tabArea.right(), tabArea.bottom());
        int x = tabArea.x - tabs.pixels();
        renderTab(g, FAVORITES, x, mx, my);
        x += TAB;
        renderTab(g, ClientChatEmotes.GROUP, x, mx, my);
        for (String id : prefs.chatEmoteGroups) {
            x += TAB;
            renderTab(g, id, x, mx, my);
        }
        g.disableScissor();
        iconAction(g, mx, my, "manage", label("manage_groups"), "settings", gear, () -> switchPanel(Panel.GROUPS));
    }

    private void renderTab(GuiGraphics g, String id, int x, int mx, int my) {
        var r = new Rect(x + 2, tabArea.y + 1, TAB - 4, tabArea.h - 2);
        var hit = r.clip(tabArea);
        if (hit == null) return;
        boolean hot = hit.contains(mx, my) && !dragged;
        boolean selected = group.equals(id);
        JournalOverlayArt.slab(g, r.x, r.y, r.w, r.h, 5, JournalOverlayArt.listSurface(selected, hot));
        if (selected) g.fill(r.x + 8, r.bottom() - 2, r.right() - 8, r.bottom() - 1, JournalOverlayArt.accent());
        if (hot) {
            g.renderOutline(r.x, r.y, r.w, r.h, JournalOverlayArt.edgeColor());
            screen.setTooltipForNextRenderPass(label("emote_group." + id));
        }
        groupIcon(g, id, r.centerX(), r.y + 12);
        target("tab:" + id, hit, () -> {
            group = id;
            grid.jump(0);
        });
    }

    private void renderFavorites(GuiGraphics g, int mx, int my) {
        g.drawString(font, label("favorite_count", editing.size(), QuestChatEmotes.FAVORITE_LIMIT),
                15, 44, JournalOverlayArt.titleColor(), false);
        var filters = new ArrayList<>(List.of(ALL, FAVORITES, ClientChatEmotes.GROUP));
        filters.addAll(QuestChatEmotes.GROUPS);
        tabArea = new Rect(13, 60, bounds.w - 26, 27);
        editorTabs.limit(filters.size() * TAB - tabArea.w);
        editorTabs.advance(ClientPreferences.get().reducedMotion);
        g.enableScissor(tabArea.x, tabArea.y, tabArea.right(), tabArea.bottom());
        for (int i = 0; i < filters.size(); i++) {
            String filter = filters.get(i);
            Rect rect = new Rect(tabArea.x + i * TAB + 2 - editorTabs.pixels(), tabArea.y + 1, TAB - 4, 25);
            Rect hit = rect.clip(tabArea);
            if (hit == null) continue;
            boolean hot = hit.contains(mx, my) && !dragged;
            JournalOverlayArt.slab(g, rect.x, rect.y, rect.w, rect.h, 4,
                    JournalOverlayArt.listSurface(favoriteFilter.equals(filter), hot));
            if (favoriteFilter.equals(filter))
                g.fill(rect.x + 3, rect.bottom() - 2, rect.right() - 3, rect.bottom() - 1, JournalOverlayArt.accent());
            if (filter.equals(ALL)) QuestChatScreen.channelIcon(g, "world", rect.centerX() - 6, rect.y + 6,
                    JournalOverlayArt.titleColor());
            else groupIcon(g, filter, rect.centerX(), rect.y + 12);
            if (hot) screen.setTooltipForNextRenderPass(label(filter.equals(ALL) ? "all" : "emote_group." + filter));
            target("filter:" + filter, hit, () -> { favoriteFilter = filter; grid.jump(0); });
        }
        g.disableScissor();
        gridArea = new Rect(13, 92, bounds.w - 26, Math.max(1, bounds.h - 132));
        List<String> available = switch (favoriteFilter) {
            case FAVORITES -> editing;
            case ClientChatEmotes.GROUP -> ClientPreferences.get().chatCustomEmotes;
            case ALL -> {
                var ordered = new java.util.LinkedHashSet<>(editing);
                ordered.addAll(ClientPreferences.get().chatCustomEmotes);
                ordered.addAll(ids(QuestChatEmotes.ALL));
                yield List.copyOf(ordered);
            }
            default -> ids(QuestChatEmotes.group(favoriteFilter));
        };
        drawGrid(g, gridArea, available, false, mx, my);
        action(g, mx, my, "clear", label("clear_favorites"), new Rect(13, bounds.bottom() - 29, 98, 22),
                false, editing::clear);
        saveButton(g, mx, my);
    }

    private void renderGroups(GuiGraphics g, int mx, int my) {
        int step = Math.min(52, (bounds.w - 26) / QuestChatEmotes.GROUPS.size());
        g.drawString(font, label("saved_groups"), 15, 44, JournalOverlayArt.titleColor(), false);
        orderArea = new Rect(13, 60, step * QuestChatEmotes.GROUPS.size(), 28);
        long now = System.nanoTime();
        double factor = ClientPreferences.get().reducedMotion || orderFrame == 0 ? 1
                : -Math.expm1(-22 * Math.min(.05, (now - orderFrame) / 1e9));
        orderFrame = now;
        for (int i = 0; i < QuestChatEmotes.GROUPS.size(); i++) {
            Rect r = new Rect(orderArea.x + i * step, orderArea.y, step - 3, orderArea.h);
            JournalOverlayArt.slab(g, r.x, r.y, r.w, r.h, 4, JournalOverlayArt.listSurface(false, false));
            if (i >= editing.size()) continue;
            String id = editing.get(i);
            double oldX = orderPositions.getOrDefault(id, (double) r.x);
            double nextX = oldX + (r.x - oldX) * factor;
            orderPositions.put(id, nextX);
            if (dragged && id.equals(reorder)) continue;
            Rect visual = new Rect((int) Math.round(nextX), r.y, r.w, r.h);
            drawOrderedGroup(g, id, visual, visual.contains(mx, my) && !dragged);
            targets.add(new Target("order:" + id, visual, () -> { preview = id; grid.jump(0); }, () -> editing.remove(id)));
        }
        if (dragged && reorder != null) {
            int x = Math.clamp((int) Math.round(reorderX) - step / 2, orderArea.x, orderArea.right() - step);
            orderPositions.put(reorder, (double) x);
            drawOrderedGroup(g, reorder, new Rect(x, orderArea.y - 2, step - 3, orderArea.h), true);
        }
        int split = Math.min(170, bounds.w * 29 / 100);
        g.drawString(font, label("available_groups"), 15, 98, JournalOverlayArt.mutedText(), false);
        groupArea = new Rect(13, 111, split - 19, Math.max(1, bounds.h - 152));
        gridArea = new Rect(split + 5, groupArea.y, bounds.right() - split - 12, groupArea.h);
        drawFit(g, label("emote_group." + preview).copy().withStyle(ChatFormatting.BOLD),
                gridArea.x, 98, gridArea.w, JournalOverlayArt.titleColor());
        groupList.limit(QuestChatEmotes.GROUPS.size() * 24 - groupArea.h);
        groupList.advance(ClientPreferences.get().reducedMotion);
        g.enableScissor(groupArea.x, groupArea.y, groupArea.right(), groupArea.bottom());
        int y = groupArea.y - groupList.pixels();
        for (String id : QuestChatEmotes.GROUPS) {
            var r = new Rect(groupArea.x, y, groupArea.w, 22);
            var hit = r.clip(groupArea);
            y += 24;
            if (hit == null) continue;
            boolean hot = hit.contains(mx, my) && !dragged;
            JournalOverlayArt.slab(g, r.x, r.y, r.w, r.h, 4, JournalOverlayArt.listSurface(id.equals(preview), hot));
            groupIcon(g, id, r.x + 12, r.y + 11);
            drawFit(g, label("emote_group." + id), r.x + 25, r.y + 7, r.w - 48, JournalOverlayArt.TEXT);
            target("preview:" + id, hit, () -> { preview = id; grid.jump(0); });
            var add = new Rect(r.right() - 20, r.y + 2, 18, 18);
            if (editing.contains(id)) {
                g.drawCenteredString(font, "\u2713", add.centerX(), add.y + 4, JournalOverlayArt.titleColor());
            } else if (add.clip(groupArea) != null) {
                boolean overAdd = add.clip(groupArea).contains(mx, my);
                if (overAdd) g.renderOutline(add.x, add.y, add.w, add.h, JournalOverlayArt.edgeColor());
                g.drawCenteredString(font, "+", add.centerX(), add.y + 4, JournalOverlayArt.titleColor());
                target("add:" + id, add.clip(groupArea), () -> {
                    if (!editing.contains(id)) editing.add(id);
                    preview = id;
                    grid.jump(0);
                });
            }
        }
        g.disableScissor();
        drawGrid(g, gridArea, ids(QuestChatEmotes.group(preview)), false, mx, my);
        saveButton(g, mx, my);
    }

    private void drawOrderedGroup(GuiGraphics g, String id, Rect r, boolean hot) {
        JournalOverlayArt.slab(g, r.x, r.y, r.w, r.h, 4,
                JournalOverlayArt.listSurface(id.equals(preview) || id.equals(reorder), hot));
        groupIcon(g, id, r.centerX(), r.y + 14);
        if (hot && !dragged) screen.setTooltipForNextRenderPass(label("emote_group." + id));
    }

    private static List<String> ids(List<QuestChatEmotes.Emote> emotes) {
        return emotes.stream().map(QuestChatEmotes.Emote::id).toList();
    }

    private void drawGrid(GuiGraphics g, Rect area, List<String> list, boolean add, int mx, int my) {
        int columns = Math.max(1, area.w / (fullScreen() ? 54 : 45));
        int step = area.w / columns, rowHeight = fullScreen() ? 55 : 47;
        int count = list.size() + (add ? 1 : 0);
        int rows = (count + columns - 1) / columns;
        grid.limit(Math.max(0, rows * rowHeight - area.h));
        grid.advance(ClientPreferences.get().reducedMotion);
        g.enableScissor(area.x, area.y, area.right(), area.bottom());
        int first = Math.max(0, grid.pixels() / rowHeight) * columns;
        int last = Math.min(count, (Math.max(0, grid.pixels() + area.h) / rowHeight + 1) * columns);
        var cells = new ArrayList<Cell>();
        Cell hot = null;
        for (int i = first; i < last; i++) {
            Rect r = new Rect(area.x + i % columns * step + 2, area.y + i / columns * rowHeight - grid.pixels() + 2,
                    step - 4, rowHeight - 5);
            Rect hit = r.clip(area);
            if (hit == null) continue;
            String emote = i == list.size() ? null : list.get(i);
            boolean upload = emote == null && group.equals(ClientChatEmotes.GROUP);
            String id = emote == null ? upload ? "upload-emote" : "edit-favorites" : "emote:" + emote;
            var cell = new Cell(id, r, emote);
            cells.add(cell);
            if (!dragged && hit.contains(mx, my)) hot = cell;
            if (emote == null) target(id, hit,
                    upload ? ClientChatEmotes::choosePng : () -> switchPanel(Panel.FAVORITES));
            else if (panel == Panel.FAVORITES) target(id, hit, () -> toggleFavorite(emote));
            else if (panel == Panel.EMOTES) targets.add(new Target(id, hit, () -> {
                screen.sendChatEmote(emote);
            }, () -> screen.saveChatEmote(emote)));
        }
        long now = System.nanoTime();
        int duration = AnimatedQuestScreen.animationMillis();
        if (hot != null && !hot.id.equals(hoverId)) {
            hover.target(false, now, 0);
            hoverId = hot.id;
        }
        hover.target(hot != null, now, duration);
        Cell raised = null;
        for (var cell : cells) {
            if (cell.id.equals(hoverId) && hover.eased() > 0) raised = cell;
            else drawCell(g, cell, 0);
        }
        if (raised != null) drawCell(g, raised, hover.eased());
        if (hot != null) {
            var emote = hot.emote == null ? null : QuestChatEmotes.byId(hot.emote);
            var tooltip = emote != null ? emote.description() : label(hot.emote != null ? "emote_group.custom"
                    : hot.id.equals("upload-emote") ? "import_emote" : "edit_favorites");
            screen.setTooltipForNextRenderPass(tooltip);
        }
        g.disableScissor();
    }

    private void drawCell(GuiGraphics g, Cell cell, float amount) {
        Rect r = cell.rect;
        int expand = Math.round(amount * 2);
        int number = cell.emote != null && panel == Panel.FAVORITES ? editing.indexOf(cell.emote) + 1 : 0;
        JournalOverlayArt.slab(g, r.x - expand, r.y - expand, r.w + 2 * expand, r.h + 2 * expand, 4,
                JournalOverlayArt.listSurface(number > 0, amount > 0));
        if (amount > 0) g.renderOutline(r.x - expand, r.y - expand, r.w + 2 * expand, r.h + 2 * expand,
                JournalOverlayArt.faded(JournalOverlayArt.titleColor(), amount));
        Component name;
        if (cell.emote == null) {
            JournalNavButton.drawIcon(g, "add", r.centerX() - 6, r.y + 10, 12, JournalOverlayArt.titleColor());
            name = label(cell.id.equals("upload-emote") ? "import_emote_short" : "add_favorites");
        } else {
            var emote = QuestChatEmotes.byId(cell.emote);
            int size = (fullScreen() ? 34 : 28) + Math.round(amount * 4);
            QuestChatEmotes.drawImage(g, font, cell.emote, r.centerX() - size / 2, r.y + 2, size, 1F);
            name = emote == null ? label("emote_group.custom") : emote.name();
        }
        drawFit(g, name, r.x + 3, r.bottom() - 11, r.w - 6, JournalOverlayArt.TEXT);
        if (number > 0) {
            String badge = Integer.toString(number);
            int x = r.right() - 5 - font.width(badge);
            JournalOverlayArt.slab(g, x - 2, r.y + 2, font.width(badge) + 4, 12, 2, JournalOverlayArt.headerColor());
            g.drawString(font, badge, x, r.y + 4, JournalOverlayArt.titleColor(), false);
        }
    }

    private void groupIcon(GuiGraphics g, String id, int x, int y) {
        if (id.equals(ClientChatEmotes.GROUP)) {
            JournalNavButton.drawIcon(g, "add", x - 6, y - 6, 12, JournalOverlayArt.titleColor());
            return;
        }
        if (!id.equals(FAVORITES)) {
            QuestChatEmotes.drawImage(g, font, QuestChatEmotes.group(id).getFirst().id(), x - 11, y - 11, 22, 1F);
            return;
        }
        int color = JournalOverlayArt.accent();
        g.fill(x - 6, y - 4, x - 1, y - 2, color);
        g.fill(x + 1, y - 4, x + 6, y - 2, color);
        g.fill(x - 7, y - 2, x + 7, y + 1, color);
        g.fill(x - 5, y + 1, x + 5, y + 3, color);
        g.fill(x - 3, y + 3, x + 3, y + 5, color);
        g.fill(x - 1, y + 5, x + 1, y + 6, color);
    }

    private void heading(GuiGraphics g, Component title) {
        drawFit(g, title.copy().withStyle(ChatFormatting.BOLD), bounds.x + 10, bounds.y + 8,
                bounds.w - 42, JournalOverlayArt.titleColor());
        JournalOverlayArt.rail(g, bounds.x + 8, bounds.y + 20, bounds.right() - 8);
    }

    private void drawFit(GuiGraphics g, Component text, int x, int y, int width, int color) {
        g.drawString(font, net.minecraft.locale.Language.getInstance().getVisualOrder(font.substrByWidth(text, width)),
                x, y, color, false);
    }

    private void saveButton(GuiGraphics g, int mx, int my) {
        action(g, mx, my, "save", label("save_emotes"), new Rect(bounds.right() - 109, bounds.bottom() - 29, 96, 22),
                true, this::save);
    }

    private void toggleFavorite(String id) {
        if (editing.remove(id)) return;
        if (editing.size() < QuestChatEmotes.FAVORITE_LIMIT) editing.add(id);
        else XeroTips.show(label("favorite_limit", QuestChatEmotes.FAVORITE_LIMIT));
    }

    private void save() {
        var current = ClientPreferences.snapshot(ClientPreferences.get());
        var draft = current.deepCopy();
        var favorites = new com.google.gson.JsonArray();
        favoriteDraft.forEach(favorites::add);
        var groups = new com.google.gson.JsonArray();
        groupDraft.forEach(groups::add);
        draft.add("chatFavoriteEmotes", favorites);
        draft.add("chatEmoteGroups", groups);
        if (!ClientPreferences.saveSettings(current, draft, List.of("chatFavoriteEmotes", "chatEmoteGroups"))) {
            XeroTips.show(label("emote_save_failed"));
            return;
        }
        if (panel == Panel.FAVORITES || !groupDraft.contains(group) && !group.equals(ClientChatEmotes.GROUP)) group = FAVORITES;
        switchPanel(Panel.EMOTES);
    }

    private void action(GuiGraphics g, int mx, int my, String id, Component text, Rect r, boolean primary, Runnable run) {
        drawAction(g, mx, my, id, text, r, primary);
        target(id, r, run);
    }

    private void drawAction(GuiGraphics g, int mx, int my, String id, Component text, Rect r, boolean primary) {
        boolean hot = r.contains(mx, my) && !dragged;
        int color = JournalOverlayArt.actionSurface(primary, hot, hot && pressed != null && pressed.id.equals(id));
        JournalOverlayArt.slab(g, r.x, r.y, r.w, r.h, 4, color);
        if (hot) g.renderOutline(r.x, r.y, r.w, r.h, JournalOverlayArt.edgeColor());
        int w = Math.min(font.width(text), r.w - 8);
        drawFit(g, text, r.centerX() - w / 2, r.y + (r.h - 8) / 2, w, JournalOverlayArt.actionText(primary, color));
        if (hot && w < font.width(text)) screen.setTooltipForNextRenderPass(text);
    }

    private void iconAction(GuiGraphics g, int mx, int my, String id, Component title, String icon, Rect r, Runnable run) {
        boolean hot = r.contains(mx, my) && !dragged;
        JournalOverlayArt.slab(g, r.x, r.y, r.w, r.h, 4, JournalOverlayArt.actionSurface(false, hot, false));
        JournalNavButton.drawIcon(g, icon, r.centerX() - 6, r.y + (r.h - 12) / 2, 12, JournalOverlayArt.titleColor());
        if (hot) screen.setTooltipForNextRenderPass(title);
        target(id, r, run);
    }

    private void target(String id, Rect rect, Runnable run) {
        targets.add(new Target(id, rect, run, null));
    }

    private Target hit(double x, double y, int button) {
        for (int i = targets.size() - 1; i >= 0; i--) {
            Target t = targets.get(i);
            if (t.rect.contains(x, y) && (button == 0 || button == 1 && t.secondary != null)) return t;
        }
        return null;
    }

    boolean press(double x, double y, int button) {
        pressed = hit(x, y, button);
        if (panel == null && pressed == null) return false;
        captured = true;
        pressedButton = button;
        startX = x;
        startY = y;
        if (button == 0) {
            dragScroll = scrollAt(x, y);
            if (dragScroll != null) startScroll = dragScroll.position();
            if (pressed != null && pressed.id.startsWith("order:")) reorder = pressed.id.substring(6);
        }
        return true;
    }

    boolean drag(double x, double y, int button) {
        if (!captured) return open();
        if (button != 0) return true;
        if (!dragged && Math.hypot(x - startX, y - startY) >= 4) {
            dragged = true;
            if (dragScroll != null) dragScroll.begin();
        }
        if (!dragged) return true;
        reorderX = x;
        if (dragScroll != null) {
            double next = startScroll + (horizontal(dragScroll) ? startX - x : startY - y);
            dragScroll.drag(ClientPreferences.get().reducedMotion ? Math.clamp(next, 0, dragScroll.maximum()) : next);
        }
        if (reorder != null && orderArea != null && orderArea.contains(x, y)) {
            int index = Math.clamp((int) ((x - orderArea.x) * QuestChatEmotes.GROUPS.size() / orderArea.w),
                    0, editing.size() - 1);
            if (editing.indexOf(reorder) != index) {
                editing.remove(reorder);
                editing.add(index, reorder);
            }
        }
        return true;
    }

    boolean release(double x, double y, int button) {
        if (!captured) return open();
        if (button != pressedButton) return true;
        Target was = pressed;
        Target current = hit(x, y, button);
        boolean click = !dragged;
        boolean outside = open() && bounds != null && !bounds.contains(startX, startY) && !bounds.contains(x, y);
        pressed = null;
        resetDrag(dragged);
        if (click && was != null && current != null && was.id.equals(current.id)) {
            if (button == 0) current.run.run();
            else current.secondary.run();
        } else if (click && button == 0 && outside && was == null) dismiss();
        return true;
    }

    private void resetDrag(boolean moved) {
        if (dragScroll != null && dragged) dragScroll.release(moved);
        dragScroll = null;
        reorder = null;
        dragged = captured = false;
    }

    void dismiss() {
        switchPanel(fullScreen() ? Panel.EMOTES : null);
    }

    void keyPressed(int key) {
        if (key == GLFW.GLFW_KEY_ESCAPE) dismiss();
        else if (fullScreen()) {
            if (key == GLFW.GLFW_KEY_Q) switchPanel(Panel.GROUPS);
            else if (key == GLFW.GLFW_KEY_E) switchPanel(Panel.FAVORITES);
        }
    }

    private boolean horizontal(ElasticScroll scroll) {
        return scroll == tabs || scroll == editorTabs;
    }

    private ElasticScroll scrollAt(double x, double y) {
        if (tabArea != null && tabArea.contains(x, y)) return fullScreen() ? editorTabs : tabs;
        if (gridArea != null && gridArea.contains(x, y)) return grid;
        if (groupArea != null && groupArea.contains(x, y)) return groupList;
        return null;
    }

    void scroll(double x, double y, double horizontal, double vertical) {
        var scroll = scrollAt(x, y);
        if (scroll != null) scroll.wheel((horizontal(scroll) && horizontal != 0 ? horizontal : vertical) * 34);
    }

    private record Cell(String id, Rect rect, String emote) {}
    private record Target(String id, Rect rect, Runnable run, Runnable secondary) {}
    private record Rect(int x, int y, int w, int h) {
        int right() { return x + w; }
        int bottom() { return y + h; }
        int centerX() { return x + w / 2; }
        boolean contains(double px, double py) { return px >= x && px < right() && py >= y && py < bottom(); }
        Rect clip(Rect other) {
            int left = Math.max(x, other.x), top = Math.max(y, other.y);
            int right = Math.min(right(), other.right()), bottom = Math.min(bottom(), other.bottom());
            return right > left && bottom > top ? new Rect(left, top, right - left, bottom - top) : null;
        }
    }
}
