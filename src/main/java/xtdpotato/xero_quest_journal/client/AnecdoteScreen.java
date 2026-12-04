package xtdpotato.xero_quest_journal.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import org.lwjgl.glfw.GLFW;
import xtdpotato.xero_quest_journal.core.model.AnecdoteDefinition;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Two-page chronicle: a smooth card index on the left and independently readable records on the right. */
public final class AnecdoteScreen extends AnimatedQuestScreen {
    private static final ResourceLocation UNREAD_BADGE = ResourceLocation.fromNamespaceAndPath(
            "xero_quest_journal", "textures/gui/anecdote/unread_badge.png");
    private record Rect(int x, int y, int width, int height) {
        boolean contains(double px, double py) {
            return px >= x && px < x + width && py >= y && py < y + height;
        }
    }
    private record RecordRow(AnecdoteDefinition.Record record, Rect bounds, Rect header) {}

    private final Screen parent;
    private final SmoothScroll cardScroll = new SmoothScroll();
    private final SmoothScroll recordScroll = new SmoothScroll();
    private List<AnecdoteDefinition> visibleEntries = List.of();
    private List<Rect> cardBounds = List.of();
    private List<RecordRow> recordRows = List.of();
    private final Map<String, Set<String>> collapsed = new HashMap<>();
    private String selectedId = "";
    private String pressedCard = "";
    private String pressedRecord = "";
    private int pressedButton = -1;
    private double pressX, pressY, dragY;
    private Rect pressedAction, focusedAction;
    private int cardFocus = -1;
    private int recordFocus = -1;
    private int pointerX = Integer.MIN_VALUE, pointerY = Integer.MIN_VALUE;
    private boolean dragCandidate, dragging;
    private long frameNanos;
    private final UiMotion pageOpen = new UiMotion(false, System.nanoTime());
    private Rect closeBounds, rewardBounds, addBounds, editBounds, recordAddBounds;
    private int bookLeft, bookTop, bookWidth, bookHeight, leftWidth, rightLeft, rightWidth;
    private int gridTop, gridBottom, cardWidth, cardHeight, cardColumns;
    private int recordsTop, recordsBottom, footerY;
    private boolean compactActions;

    public AnecdoteScreen(Screen parent) {
        super(Component.translatable("screen.xero_quest_journal.anecdote.title"));
        this.parent = parent;
    }

    @Override protected void init() {
        AnecdoteClientState.request();
        layout();
        pressedAction = focusedAction = null;
        pressedButton = -1;
        dragCandidate = dragging = false;
    }

    Viewport bookBounds() { return viewport(bookLeft, bookTop, bookLeft + bookWidth, bookTop + bookHeight); }

    private void layout() {
        int horizontalSpace = Math.max(1, width - 16);
        bookWidth = Math.max(1, Math.min(horizontalSpace, Math.round(width * .80F)));
        int topSafe = Math.min(36, Math.max(8, height / 9));
        int bottomSafe = Math.min(40, Math.max(8, height / 9));
        int availableHeight = Math.max(1, height - topSafe - bottomSafe);
        bookHeight = Math.min(availableHeight, Math.max(120, Math.round(height * .72F)));
        bookLeft = (width - bookWidth) / 2;
        bookTop = topSafe + (availableHeight - bookHeight) / 2;
        leftWidth = bookWidth / 2;
        rightLeft = bookLeft + leftWidth;
        rightWidth = bookWidth - leftWidth - Math.clamp(bookWidth / 34, 7, 24);
        int pageInset = cardPageInset();
        int pageTop = bookTop + Math.clamp(bookHeight / 14, 9, 25);
        footerY = bookTop + bookHeight - (bookHeight < 210 ? 38 : 44);
        gridTop = pageTop + 24;
        gridBottom = footerY - 8;
        cardColumns = leftWidth < 156 ? 2 : leftWidth < 218 ? 3 : 4;
        int gridWidth = Math.max(1, leftWidth - pageInset * 2 - (cardColumns - 1) * 7);
        cardWidth = Math.max(1, gridWidth / cardColumns);
        cardHeight = Math.max(1, Math.round(cardWidth * 1.25F));
        recordsTop = Math.min(pageTop + (bookHeight < 210 ? 37 : 47), footerY - 18);
        recordsBottom = footerY - 8;
        compactActions = bookWidth < 520;
        closeBounds = new Rect(bookLeft + bookWidth - 30, Math.max(4, bookTop - 26), 24, 24);
        int rewardWidth = compactActions ? 24 : font.width(text("rewards")) + 41;
        rewardBounds = new Rect(rightLeft + (rightWidth - rewardWidth) / 2, footerY + 1, rewardWidth, 22);
        int cardRight = rightLeft - pageInset;
        int editWidth = compactActions ? 24 : font.width(text("edit")) + 41;
        addBounds = new Rect(cardRight - 24, footerY + 1, 24, 22);
        editBounds = new Rect(addBounds.x() - editWidth - 5, footerY + 1, editWidth, 22);
        recordAddBounds = new Rect(rightLeft + rightWidth - recordInset() - 24, footerY + 1, 24, 22);
    }

    @Override
    protected void renderContents(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
        if (width != lastWidth || height != lastHeight) layout();
        lastWidth = width;
        lastHeight = height;
        long now = System.nanoTime();
        double seconds = frameNanos == 0 ? 1 / 60.0 : Math.min(.1, (now - frameNanos) / 1e9);
        frameNanos = now;
        pageOpen.target(true, now, ClientPreferences.get().reducedMotion ? 0 : 260);
        pageOpen.advance(now, ClientPreferences.get().reducedMotion ? 0 : 260);
        cardScroll.advance(seconds);
        recordScroll.advance(seconds);
        refreshDefinitions();
        if (mouseX >= 0 && mouseY >= 0 && (mouseX != pointerX || mouseY != pointerY)) {
            pointerX = mouseX;
            pointerY = mouseY;
            focusedAction = actionAt(mouseX, mouseY);
            cardFocus = -1;
            recordFocus = -1;
            if (overGrid(mouseX, mouseY)) for (int i = 0; i < cardBounds.size(); i++) {
                if (cardBounds.get(i).contains(mouseX, mouseY)) { cardFocus = i; break; }
            }
        }
        drawBackdrop(graphics);
        drawHeader(graphics, mouseX, mouseY);
        float open = pageOpen.eased();
        graphics.pose().pushPose();
        graphics.pose().translate(bookLeft + bookWidth / 2F, 0, 0);
        graphics.pose().scale(.06F + .94F * open, 1, 1);
        graphics.pose().translate(-(bookLeft + bookWidth / 2F), 0, 0);
        drawBook(graphics);
        drawCards(graphics, mouseX, mouseY);
        drawRecords(graphics, mouseX, mouseY);
        drawNewEntryMarkers(graphics);
        graphics.pose().popPose();
        if (open > .95F) drawFooter(graphics, mouseX, mouseY);
        super.renderContents(graphics, mouseX, mouseY, delta);
    }

    private int lastWidth = -1;
    private int lastHeight = -1;

    private void refreshDefinitions() {
        var snapshot = AnecdoteClientState.snapshot();
        boolean canEdit = ClientEditMode.enabled() && minecraft.player != null && minecraft.player.hasPermissions(2);
        visibleEntries = snapshot.entries().stream()
                .filter(entry -> AnecdoteClientState.discovered(entry.id()) || !entry.hideWhenLocked() || canEdit)
                .toList();
        if (visibleEntries.stream().noneMatch(entry -> entry.id().equals(selectedId))) {
            selectedId = visibleEntries.stream().filter(entry -> AnecdoteClientState.discovered(entry.id()))
                    .findFirst().or(() -> visibleEntries.stream().findFirst())
                    .map(AnecdoteDefinition::id).orElse("");
        }
        int rows = (visibleEntries.size() + cardColumns - 1) / cardColumns;
        cardScroll.limit(Math.max(0, rows * (cardHeight + 8) - (gridBottom - gridTop)));
        var selected = selected();
        if (!canRead(selected)) recordScroll.limit(0);
    }

    private AnecdoteDefinition selected() {
        return visibleEntries.stream().filter(entry -> entry.id().equals(selectedId)).findFirst().orElse(null);
    }
    String selectedEntryId() { return selectedId; }

    private void drawBackdrop(GuiGraphics g) {
        int background = JournalOverlayArt.scrim(0xDD000000);
        int header = JournalOverlayArt.headerColor();
        g.fillGradient(0, 0, width, height, JournalPalette.colorWithAlpha(header, 0xCC000000), background);
        for (int row = 0; row < height; row += 32)
            for (int column = (row / 32 % 2) * 16; column < width; column += 32)
                if ((column + row / 2) % 7 == 0)
                    g.fill(column, row, column + 2, row + 2, JournalOverlayArt.faded(JournalOverlayArt.accent(), .047F));
        g.fill(0, 0, width, bookTop - 18, JournalOverlayArt.faded(header, .08F));
        g.fill(0, bookTop + bookHeight + 14, width, height, JournalOverlayArt.faded(header, .14F));
    }

    private void drawHeader(GuiGraphics g, int mouseX, int mouseY) {
        JournalNavButton.drawIcon(g, "category_anecdotes", 12, 10, 22, JournalOverlayArt.accent());
        g.drawString(font, text("title").copy().withStyle(ChatFormatting.BOLD), 42, 17, JournalOverlayArt.titleColor(), false);
        drawAction(g, closeBounds, Component.empty(), "close", mouseX, mouseY, false);
    }

    private void drawFooter(GuiGraphics g, int mouseX, int mouseY) {
        int left = bookLeft + cardPageInset(), right = rightLeft + recordInset();
        g.hLine(left, rightLeft - cardPageInset(), footerY - 4, 0xFFC7AD7D);
        g.hLine(right, rightLeft + rightWidth - recordInset(), footerY - 4, 0xFFD2C5AA);
        int labelWidth = (canEdit() ? (selected() == null ? addBounds.x() : editBounds.x())
                : rightLeft - cardPageInset()) - left - 6;
        if (labelWidth > 12)
            g.drawString(font, font.plainSubstrByWidth(text("entry_count", visibleEntries.size()).getString(), labelWidth),
                    left, footerY + 8, 0xFF685C45, false);
        drawAction(g, rewardBounds, compactActions ? Component.empty() : text("rewards"),
                "gift", mouseX, mouseY, false);
        if (canEdit()) {
            drawAction(g, addBounds, Component.empty(), "add", mouseX, mouseY, false);
            if (selected() != null) {
                drawAction(g, editBounds, compactActions ? Component.empty() : text("edit"),
                        "edit", mouseX, mouseY, false);
            }
            if (canAddRecord()) drawAction(g, recordAddBounds, Component.empty(), "add", mouseX, mouseY, false);
        }
    }

    private void drawBook(GuiGraphics g) {
        AnecdoteBookArt.spread(g, bookLeft, bookTop, bookWidth, bookHeight);
        int left = bookLeft + cardPageInset();
        var label = text("index").copy().withStyle(ChatFormatting.BOLD);
        g.drawString(font, label, left, gridTop - 20, 0xFF514632, false);
        g.hLine(left, rightLeft - cardPageInset(), gridTop - 6, 0xFFC7AD7D);
    }

    private void drawCards(GuiGraphics g, int mouseX, int mouseY) {
        int contentLeft = bookLeft + cardPageInset();
        int gap = 7, stepX = cardWidth + gap, stepY = cardHeight + 8;
        var bounds = new ArrayList<Rect>(visibleEntries.size());
        g.enableScissor(bookLeft + 4, gridTop, bookLeft + leftWidth - 4, gridBottom);
        for (int index = 0; index < visibleEntries.size(); index++) {
            int col = index % cardColumns, row = index / cardColumns;
            int x = contentLeft + col * stepX;
            int y = gridTop + row * stepY - cardScroll.pixels();
            Rect rect = new Rect(x, y, cardWidth, cardHeight);
            bounds.add(rect);
            if (y + cardHeight < gridTop || y > gridBottom) continue;
            AnecdoteDefinition entry = visibleEntries.get(index);
            boolean discovered = AnecdoteClientState.discovered(entry.id());
            boolean hovered = overGrid(mouseX, mouseY) && rect.contains(mouseX, mouseY)
                    || mouseX >= 0 && index == cardFocus;
            boolean selected = entry.id().equals(selectedId);
            drawCard(g, entry, rect, discovered, selected, hovered);
        }
        g.disableScissor();
        cardBounds = List.copyOf(bounds);
        if (visibleEntries.isEmpty()) {
            centeredMessage(g, text(ClientEditMode.enabled() ? "empty_author" : "empty"),
                    bookLeft + leftWidth / 2, bookTop + bookHeight / 2,
                    leftWidth - 2 * cardPageInset(), 0xFF81775F);
        }
    }

    private int cardPageInset() {
        return Math.min(Math.max(8, Math.min(24, bookWidth / 40)),
                Math.max(4, (leftWidth - 8) / 2));
    }

    private void drawCard(GuiGraphics g, AnecdoteDefinition entry, Rect r, boolean discovered,
                          boolean selected, boolean hovered) {
        AnecdoteCardRenderer.render(g, entry.icon(), entry.cardText(), entry.cardLayout(),
                r.x(), r.y(), r.width(), r.height(), discovered);
        g.renderOutline(r.x(), r.y(), r.width(), r.height(),
                hovered ? 0xFF92662F : selected ? 0xFFB7813F : 0xFFB9A57F);
        if ((selected || hovered) && r.width() > 3 && r.height() > 3)
            g.renderOutline(r.x() + 1, r.y() + 1, r.width() - 2, r.height() - 2,
                    hovered ? 0xFFD9A651 : 0xFFE1BC6F);
        if (!discovered) {
            drawLock(g, r.x() + r.width() - 14, r.y() + 5);
        } else if (AnecdoteClientState.unread(entry.id())) {
            int size = Math.min(23, Math.max(12, r.width() / 3));
            g.pose().pushPose();
            g.pose().translate(0, 0, 220);
            g.blit(UNREAD_BADGE, r.x() + r.width() - size, r.y() + 1, size, size,
                    0, 0, 72, 72, 72, 72);
            g.pose().popPose();
        }
    }

    private int recordInset() { return Math.clamp(rightWidth / 12, 8, 24); }

    private boolean canRead(AnecdoteDefinition entry) {
        return entry != null && (AnecdoteClientState.discovered(entry.id()) || canEdit());
    }

    private boolean canAddRecord() {
        var entry = selected();
        return canEdit() && entry != null && entry.records().size() < AnecdoteDefinition.MAX_RECORDS;
    }

    private void drawRecords(GuiGraphics g, int mouseX, int mouseY) {
        AnecdoteDefinition entry = selected();
        if (entry == null || !canRead(entry)) {
            centeredMessage(g, text("undiscovered"), rightLeft + rightWidth / 2, bookTop + bookHeight / 2,
                    rightWidth - 2 * recordInset(), 0xFF9A907C);
            recordRows = List.of();
            return;
        }
        int inset = recordInset();
        int x = rightLeft + inset;
        int rowWidth = Math.max(1, rightWidth - inset * 2);
        drawRecordHeading(g, entry, x, rowWidth);
        int y = recordsTop - recordScroll.pixels();
        var rows = new ArrayList<RecordRow>();
        var closedRecords = collapsed.getOrDefault(entry.id(), Set.of());
        g.enableScissor(x, recordsTop, x + rowWidth, recordsBottom);
        for (var record : entry.records()) {
            boolean open = !closedRecords.contains(record.id());
            var titleLines = font.split(ClientQuestLanguage.text(record.title()).withStyle(ChatFormatting.BOLD),
                    Math.max(1, rowWidth - 36));
            int titleHeight = Math.max(25, titleLines.size() * (font.lineHeight + 2) + 12);
            var bodyLines = open && !record.body().isBlank()
                    ? font.split(ClientQuestLanguage.text(record.body()), Math.max(1, rowWidth - 24))
                    : List.<FormattedCharSequence>of();
            int bodyHeight = bodyLines.isEmpty() ? 0 : bodyLines.size() * (font.lineHeight + 4) + 14;
            int totalHeight = titleHeight + bodyHeight;
            Rect bounds = new Rect(x, y, rowWidth, totalHeight);
            boolean hover = overRecords(mouseX, mouseY) && bounds.contains(mouseX, mouseY)
                    || mouseX >= 0 && rows.size() == recordFocus;
            rows.add(new RecordRow(record, bounds, new Rect(x, y, rowWidth, titleHeight)));
            g.fill(x, y, x + rowWidth, y + totalHeight, 0xFFFFFAF0);
            g.fill(x, y, x + rowWidth, y + titleHeight, 0xFFEDE3CC);
            g.renderOutline(x, y, rowWidth, totalHeight, hover ? 0xFF9A692C : 0xFFD1BD96);
            if (hover) g.renderOutline(x + 1, y + 1, rowWidth - 2, totalHeight - 2, 0xFFE7B967);
            if (bodyHeight > 0) g.hLine(x + 2, x + rowWidth - 3, y + titleHeight - 1, 0xFFE4D7BB);
            for (int line = 0; line < titleLines.size(); line++)
                g.drawString(font, titleLines.get(line), x + 12, y + 7 + line * (font.lineHeight + 2),
                        0xFF413A32, false);
            drawChevron(g, x + rowWidth - 15, y + Math.min(13, titleHeight / 2), open);
            for (int line = 0; line < bodyLines.size(); line++)
                g.drawString(font, bodyLines.get(line), x + 12,
                        y + titleHeight + 8 + line * (font.lineHeight + 4), 0xFF414851, false);
            y += totalHeight + 8;
        }
        g.disableScissor();
        recordScroll.limit(Math.max(0, y + recordScroll.pixels() - recordsBottom - 8));
        recordRows = List.copyOf(rows);
        if (entry.records().isEmpty())
            centeredMessage(g, text(ClientEditMode.enabled() ? "records_empty_author" : "records_empty"),
                    rightLeft + rightWidth / 2, recordsTop + 18, rowWidth, 0xFF9A907C);
    }

    private void drawRecordHeading(GuiGraphics g, AnecdoteDefinition entry, int x, int rowWidth) {
        String value = entry.heading().isBlank() ? entry.title() : entry.heading();
        var heading = ClientQuestLanguage.text(value).withStyle(ChatFormatting.BOLD);
        float scale = bookHeight < 210 ? 1.35F : 1.7F;
        int lineWidth = Math.max(1, (int) ((rowWidth - 6) / scale));
        int lineHeight = Math.round((font.lineHeight + 2) * scale);
        var ellipsis = Component.literal("...").withStyle(ChatFormatting.BOLD).getVisualOrderText();
        var lines = font.split(heading, lineWidth);
        boolean clipped = lines.size() > 2;
        if (clipped) lines = font.split(heading, Math.max(1, lineWidth - font.width(ellipsis)));
        int count = Math.min(2, lines.size());
        int y = recordsTop - 6 - lineHeight * count;
        for (int i = 0; i < count; i++) {
            var line = lines.get(i);
            int linePixels = font.width(line);
            int displayPixels = linePixels + (clipped && i == count - 1 ? font.width(ellipsis) : 0);
            g.pose().pushPose();
            g.pose().translate(x + (rowWidth - displayPixels * scale) / 2, y, 0);
            g.pose().scale(scale, scale, 1);
            g.drawString(font, line, 0, 0, 0xFF3F443F, false);
            if (clipped && i == count - 1) g.drawString(font, ellipsis, linePixels, 0, 0xFF3F443F, false);
            g.pose().popPose();
            y += lineHeight;
        }
        MailDecor.divider(g, x, x + rowWidth - 1, recordsTop - 5, 0xFFD2C5AA);
    }

    private static void drawChevron(GuiGraphics g, int x, int y, boolean open) {
        for (int i = -3; i <= 3; i++) {
            int offset = 2 - Math.abs(i);
            int px = open ? x + i : x + offset;
            int py = open ? y + offset : y + i;
            g.fill(px, py, px + (open ? 1 : 2), py + (open ? 2 : 1), 0xFF806442);
        }
    }

    private void drawNewEntryMarkers(GuiGraphics g) {
        if (Math.abs(cardScroll.target() - cardScroll.position()) > 1) return;
        double scroll = cardScroll.position();
        boolean above = false, below = false;
        for (int index = 0; index < visibleEntries.size(); index++) {
            if (!AnecdoteClientState.unread(visibleEntries.get(index).id())) continue;
            int row = index / cardColumns;
            double top = gridTop + row * (cardHeight + 8) - scroll;
            if (top + cardHeight < gridTop) above = true;
            else if (top > gridBottom) below = true;
        }
        if (above) drawEdgeMarker(g, bookLeft + leftWidth / 2, gridTop + 2, true);
        if (below) drawEdgeMarker(g, bookLeft + leftWidth / 2, gridBottom - 14, false);
    }

    private void drawEdgeMarker(GuiGraphics g, int cx, int y, boolean upper) {
        int cy = y + 6;
        MailDecor.circle(g, cx - 9, cy - 9, 18, 0xFFF0AC35);
        g.drawString(font, "!", cx - font.width("!") / 2, cy - font.lineHeight / 2, 0xFFFFFFFF, true);
        int tipY = upper ? cy - 13 : cy + 13;
        MailDecor.diamond(g, cx, tipY, 4, 0xFFF6E7C7);
    }

    private static void drawLock(GuiGraphics g, int x, int y) {
        MailDecor.circle(g, x - 2, y - 1, 14, 0xD4A67D32);
        g.drawString(Minecraft.getInstance().font, "?", x + 2, y + 2, 0xFFFFFFFF, false);
    }

    private void drawAction(GuiGraphics g, Rect bounds, Component label, String icon,
                            int mouseX, int mouseY, boolean disabled) {
        boolean hovered = bounds.contains(mouseX, mouseY) || mouseX >= 0 && bounds == focusedAction;
        if (icon.equals("close")) {
            JournalNavButton.drawIcon(g, "close", bounds.x() + 4, bounds.y() + 4, bounds.height() - 8,
                    hovered ? 0xFFFFE1A3 : 0xFFF3E4BF);
            return;
        }
        int color = disabled ? 0x66695E4E : hovered ? 0xFFE6D4AC : 0xE9F2E9DD;
        g.fill(bounds.x(), bounds.y(), bounds.x() + bounds.width(), bounds.y() + bounds.height(), color);
        g.renderOutline(bounds.x(), bounds.y(), bounds.width(), bounds.height(),
                hovered ? 0xFFD49A48 : 0xFFBBA77D);
        if (icon.equals("add")) {
            int centerX = bounds.x() + bounds.width() / 2, centerY = bounds.y() + bounds.height() / 2;
            int plusColor = disabled ? 0xFF8A857A : 0xFF6F6047;
            g.fill(centerX - 1, centerY - 6, centerX + 2, centerY + 7, plusColor);
            g.fill(centerX - 6, centerY - 1, centerX + 7, centerY + 2, plusColor);
        } else {
            int iconSize = Math.min(bounds.height() - 6, bounds.width() - 6);
            boolean labeled = !label.getString().isEmpty();
            int iconX = bounds.x() + (labeled ? 7 : (bounds.width() - iconSize) / 2);
            JournalNavButton.drawIcon(g, icon, iconX,
                    bounds.y() + (bounds.height() - iconSize) / 2,
                    iconSize, disabled ? 0xFF8A857A : 0xFF6F6047);
            if (labeled) g.drawString(font, font.plainSubstrByWidth(label.getString(), bounds.width() - iconSize - 22),
                    iconX + iconSize + 6,
                    bounds.y() + (bounds.height() - font.lineHeight) / 2, 0xFF665B4B, false);
        }
    }

    private Component text(String key, Object... args) {
        return Component.translatable("screen.xero_quest_journal.anecdote." + key, args);
    }
    private void centered(GuiGraphics g, Component value, int center, int y, int color) {
        g.drawString(font, value, center - font.width(value) / 2, y, color, false);
    }

    private void centeredMessage(GuiGraphics graphics, Component message, int center, int y,
                                 int maxWidth, int color) {
        for (var line : font.split(message, Math.max(1, maxWidth))) {
            graphics.drawString(font, line, center - font.width(line) / 2, y, color, false);
            y += font.lineHeight + 2;
        }
    }
    private boolean overGrid(double x, double y) {
        return x >= bookLeft && x < bookLeft + leftWidth && y >= gridTop && y < gridBottom;
    }
    private boolean overRecords(double x, double y) {
        return x >= rightLeft + recordInset() && x < rightLeft + rightWidth - recordInset()
                && y >= recordsTop && y < recordsBottom;
    }
    private boolean canEdit() {
        return ClientEditMode.enabled() && minecraft.player != null && minecraft.player.hasPermissions(2);
    }
    private List<Rect> actions() {
        if (!canEdit()) return List.of(rewardBounds, closeBounds);
        return selected() == null ? List.of(addBounds, rewardBounds, closeBounds)
                : canAddRecord()
                    ? List.of(addBounds, editBounds, rewardBounds, closeBounds, recordAddBounds)
                    : List.of(addBounds, editBounds, rewardBounds, closeBounds);
    }
    private Rect actionAt(double x, double y) {
        return actions().stream().filter(action -> action.contains(x, y)).findFirst().orElse(null);
    }
    private void activate(Rect action) {
        if (action == closeBounds) onClose();
        else if (action == rewardBounds) minecraft.setScreen(new AnecdoteRewardsScreen(this));
        else if (action == addBounds) {
            String initial = text("new_entry").getString();
            var entry = new AnecdoteDefinition(AnecdoteClientState.nextId(), initial, initial, "", "", List.of(),
                    false, false, AnecdoteClientState.snapshot().entries().size());
            minecraft.setScreen(new AnecdoteEntryEditorScreen(this, entry, true));
        } else if (action == editBounds && selected() != null) {
            minecraft.setScreen(new AnecdoteEntryEditorScreen(this, selected(), false));
        } else if (action == recordAddBounds && selected() != null) {
            var editor = new AnecdoteEntryEditorScreen(this, selected(), false);
            editor.openRecords(true);
        }
    }
    private void selectCard(String id) {
        if (!selectedId.equals(id)) {
            selectedId = id;
            recordFocus = -1;
            recordScroll.jump(0);
        }
        AnecdoteClientState.markRead(id);
    }

    private void toggleRecord(String id) {
        var state = collapsed.computeIfAbsent(selectedId, ignored -> new HashSet<>());
        if (!state.remove(id)) state.add(id);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (inputBlocked()) return true;
        if (super.mouseClicked(mouseX, mouseY, button)) return true;
        boolean canEdit = canEdit();
        if (button == 0) {
            pressedAction = actionAt(mouseX, mouseY);
            if (pressedAction != null) {
                pressX = mouseX;
                pressY = mouseY;
                dragging = false;
                return true;
            }
        }
        if (overGrid(mouseX, mouseY)) {
            for (int i = 0; i < cardBounds.size(); i++) {
                Rect bounds = cardBounds.get(i);
                var entry = visibleEntries.get(i);
                if (!bounds.contains(mouseX, mouseY)) continue;
                if (button == 1 && canEdit) {
                    minecraft.setScreen(new AnecdoteEntryEditorScreen(this, entry, false));
                    return true;
                }
                if (button == 0) {
                    pressedButton = button;
                    pressedCard = entry.id();
                    pressedRecord = "";
                    pressX = mouseX;
                    pressY = dragY = mouseY;
                    dragCandidate = true;
                    dragging = false;
                    return true;
                }
            }
            if (button == 0) {
                pressedButton = button;
                pressedCard = "";
                pressX = mouseX;
                pressY = dragY = mouseY;
                dragCandidate = true;
                return true;
            }
        }
        if (overRecords(mouseX, mouseY)) {
            for (var row : recordRows) {
                if (!row.bounds().contains(mouseX, mouseY)) continue;
                if (button == 1 && canEdit) {
                    var entry = selected();
                    if (entry != null) new AnecdoteEntryEditorScreen(this, entry, false).openRecord(row.record());
                    return true;
                }
                if (button == 0) {
                    pressedButton = button;
                    pressedRecord = row.header().contains(mouseX, mouseY) ? row.record().id() : "";
                    pressedCard = "";
                    pressX = mouseX;
                    pressY = dragY = mouseY;
                    dragCandidate = true;
                    dragging = false;
                    return true;
                }
            }
        }
        return false;
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dx, double dy) {
        if (button == 0 && pressedAction != null) {
            if (Math.hypot(mouseX - pressX, mouseY - pressY) > 4) dragging = true;
            return true;
        }
        if (!dragCandidate || button != pressedButton) return super.mouseDragged(mouseX, mouseY, button, dx, dy);
        if (Math.abs(mouseY - pressY) > 4) dragging = true;
        if (dragging) {
            if (pressX < bookLeft + leftWidth) cardScroll.wheel(-(mouseY - dragY));
            else recordScroll.wheel(-(mouseY - dragY));
            dragY = mouseY;
        }
        if (Math.hypot(mouseX - pressX, mouseY - pressY) > 4) return true;
        return true;
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (button == 0 && pressedAction != null) {
            Rect action = pressedAction;
            pressedAction = null;
            if (!inputBlocked() && !dragging && Math.hypot(mouseX - pressX, mouseY - pressY) <= 4
                    && actionAt(mouseX, mouseY) == action) activate(action);
            return true;
        }
        if (button != pressedButton || !dragCandidate) return super.mouseReleased(mouseX, mouseY, button);
        String card = pressedCard;
        String record = pressedRecord;
        pressedButton = -1;
        pressedCard = pressedRecord = "";
        dragCandidate = false;
        if (dragging) {
            dragging = false;
            return true;
        }
        if (button == 0 && !card.isBlank() && overGrid(mouseX, mouseY)) {
            for (int i = 0; i < cardBounds.size(); i++) {
                if (visibleEntries.get(i).id().equals(card) && cardBounds.get(i).contains(mouseX, mouseY)) {
                    selectCard(card);
                    return true;
                }
            }
        }
        if (button == 0 && !record.isBlank() && overRecords(mouseX, mouseY)) {
            for (var row : recordRows)
                if (row.record().id().equals(record) && row.header().contains(mouseX, mouseY)) {
                    toggleRecord(record);
                    return true;
                }
        }
        return true;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontal, double vertical) {
        if (inputBlocked()) return true;
        if (mouseX >= bookLeft && mouseX < bookLeft + leftWidth && mouseY >= gridTop && mouseY < gridBottom) {
            cardScroll.wheel(vertical * 32);
            return true;
        }
        if (mouseX >= rightLeft && mouseX < rightLeft + rightWidth
                && mouseY >= recordsTop && mouseY < recordsBottom) {
            recordScroll.wheel(vertical * 32);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, horizontal, vertical);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) { onClose(); return true; }
        if (inputBlocked()) return true;
        if (keyCode == GLFW.GLFW_KEY_TAB) {
            var actions = actions();
            int index = focusedAction == null ? -1 : actions.indexOf(focusedAction);
            int step = (modifiers & GLFW.GLFW_MOD_SHIFT) != 0 ? -1 : 1;
            if (recordFocus >= 0) index = actions.size() + recordFocus;
            int count = actions.size() + recordRows.size();
            int next = index < 0 ? (step < 0 ? count - 1 : 0) : Math.floorMod(index + step, count);
            focusedAction = next < actions.size() ? actions.get(next) : null;
            recordFocus = next < actions.size() ? -1 : next - actions.size();
            if (recordFocus >= 0) {
                Rect header = recordRows.get(recordFocus).header();
                if (header.y() < recordsTop) recordScroll.jump(recordScroll.pixels() + header.y() - recordsTop);
                else if (header.y() + Math.min(header.height(), recordsBottom - recordsTop) > recordsBottom)
                    recordScroll.jump(recordScroll.pixels() + header.y() + Math.min(header.height(),
                            recordsBottom - recordsTop) - recordsBottom);
            }
            cardFocus = -1;
            return true;
        }
        int step = switch (keyCode) {
            case GLFW.GLFW_KEY_LEFT -> -1;
            case GLFW.GLFW_KEY_RIGHT -> 1;
            case GLFW.GLFW_KEY_UP -> -cardColumns;
            case GLFW.GLFW_KEY_DOWN -> cardColumns;
            default -> 0;
        };
        if (step != 0 && !visibleEntries.isEmpty()) {
            focusedAction = null;
            recordFocus = -1;
            cardFocus = cardFocus < 0 ? 0 : Math.clamp(cardFocus + step, 0, visibleEntries.size() - 1);
            int rowY = (cardFocus / cardColumns) * (cardHeight + 8);
            if (rowY < cardScroll.position()) cardScroll.jump(rowY);
            else if (rowY + cardHeight > cardScroll.position() + gridBottom - gridTop)
                cardScroll.jump(rowY + cardHeight - (gridBottom - gridTop));
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER
                || keyCode == GLFW.GLFW_KEY_SPACE) {
            if (focusedAction != null && actions().contains(focusedAction)) activate(focusedAction);
            else if (recordFocus >= 0 && recordFocus < recordRows.size())
                toggleRecord(recordRows.get(recordFocus).record().id());
            else if (cardFocus >= 0 && cardFocus < visibleEntries.size()) selectCard(visibleEntries.get(cardFocus).id());
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override public void onClose() { closeBookTo(parent); }
    @Override public boolean isPauseScreen() { return false; }
}
