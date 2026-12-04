package xtdpotato.xero_quest_journal.client;

import java.util.List;
import java.util.ArrayDeque;
import java.util.Deque;
import java.math.BigDecimal;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import xtdpotato.xero_quest_journal.core.model.*;
import org.lwjgl.glfw.GLFW;

/** A four-column stamp book. The right page always shows progress and the milestone reward. */
public final class AnecdoteRewardsScreen extends AnimatedQuestScreen {
    private static final int NO_FOCUS = -1, FOCUS_CLAIM = -2, FOCUS_CLOSE = -3, FOCUS_EDIT = -4;
    private static final int WATERMARK_X = 325, WATERMARK_Y = 368;
    private static final int WATERMARK_WIDTH = 170, WATERMARK_HEIGHT = 109;
    private record RewardHit(QuestDefinition.Reward reward, int x, int y, int width, int height) {
        boolean contains(double px, double py) {
            return px >= x && px < x + width && py >= y && py < y + height;
        }
    }
    private final Screen parent;
    private final AnecdoteRewardAnimation stamps;
    private final SmoothScroll rewardScroll = new SmoothScroll();
    private List<RewardHit> rewardHits = List.of();
    private List<QuestDefinition.Reward> stripRewards = List.of();
    private Viewport rewardStrip = viewport(0, 0, 0, 0);
    private List<AnecdoteSnapshot.Completed> visible = List.of();
    private int acknowledged;
    private boolean rewardPressed, closePressed, outsidePressed, pressedEdit, waitingClaim;
    private boolean stripPressed, stripDragged;
    private int pressedRewardIndex = -1;
    private int focusedReward = NO_FOCUS;
    private double pressX, pressY, pressScroll;
    private int lastMouseX = Integer.MIN_VALUE, lastMouseY = Integer.MIN_VALUE;
    private boolean keyboardFocus;
    private boolean layoutEditing, layoutDragging;
    private boolean savingLayout;
    private long layoutSentAt;
    private String layoutOwnerId = "";
    private AnecdoteRewardLayout initialLayout;
    private String layoutError = "";
    private String selectedControl = "ticket";
    private double layoutGrabX, layoutGrabY;
    private AnecdoteRewardLayout rewardLayoutDraft = AnecdoteRewardLayout.defaults();
    private AnecdoteRewardLayout dragLayoutBefore;
    private final Deque<AnecdoteRewardLayout> layoutUndo = new ArrayDeque<>(), layoutRedo = new ArrayDeque<>();
    private EditBox layoutXInput, layoutYInput, layoutScaleInput;
    private AnecdoteRewardLayout numericEditBefore;
    private boolean syncingLayoutInputs;
    private long claimSentAt;
    private int left, top, widthPage, heightPage;
    private static final int CANVAS_W = 1000, CANVAS_H = 570;
    private static final int TITLE_TOP = -22;
    private static final int TICKET_SOURCE_WIDTH = 768, TICKET_CROP = 258, TICKET_LEFT_SLICE = 300;
    private static final int TICKET_SOURCE_DIVIDER = 580, TICKET_EXTRA_CROP = 28;
    private static final float TICKET_SCALE = 400F / TICKET_SOURCE_WIDTH;
    private static final AnecdoteRewardLayout.Control DEFAULT_CLAIM = AnecdoteRewardLayout.defaults().claim();

    private record TicketGeometry(int x, int y, int leftWidth, int rightWidth, int divider, int height) {
        int width() { return leftWidth + rightWidth; }
        int right() { return x + width(); }
    }

    public AnecdoteRewardsScreen(Screen parent) {
        super(Component.translatable("screen.xero_quest_journal.anecdote.rewards"));
        this.parent = parent;
        visible = AnecdoteRewardPage.ordered(AnecdoteClientState.snapshot().completed());
        var unread = AnecdoteClientState.snapshot().newCompletions();
        int baseline = visible.size();
        for (int i = 0; i < visible.size(); i++) if (unread.contains(key(visible.get(i)))) { baseline = i; break; }
        stamps = new AnecdoteRewardAnimation(baseline);
        acknowledged = baseline;
    }
    private static String key(AnecdoteSnapshot.Completed record) { return record.entryId() + "/" + record.recordId(); }
    private Component text(String key, Object... args) {
        return Component.translatable("screen.xero_quest_journal.anecdote." + key, args);
    }
    @Override protected void init() {
        if (parent != null && (parent.width != width || parent.height != height))
            parent.resize(minecraft, width, height);
        clearWidgets();
        layoutXInput = layoutYInput = layoutScaleInput = null;
        commitNumericEdit();
        if (layoutDragging && dragLayoutBefore != null && !dragLayoutBefore.equals(rewardLayoutDraft)) {
            layoutUndo.push(dragLayoutBefore);
            layoutRedo.clear();
        }
        layoutDragging = false;
        dragLayoutBefore = null;
        clearPointerPress();
        rewardHits = List.of();
        layout();
    }
    private double scale() {
        Viewport book = parent instanceof AnecdoteScreen chronicle ? chronicle.bookBounds()
                : viewport(8, 22, width - 8, height - 8);
        return Math.max(.01, Math.min((book.right() - book.left()) * .98 / CANVAS_W,
                (book.bottom() - book.top()) * .98 / CANVAS_H));
    }
    private void layout() {
        widthPage = (int) Math.round(CANVAS_W * scale()); heightPage = (int) Math.round(CANVAS_H * scale());
        left = (width - widthPage) / 2;
        Viewport book = parent instanceof AnecdoteScreen chronicle ? chronicle.bookBounds()
                : viewport(0, 0, width, height);
        int centeredTop = (book.top() + book.bottom() - heightPage) / 2;
        top = Math.clamp(centeredTop, (int) Math.ceil(-TITLE_TOP * scale()), Math.max(
                (int) Math.ceil(-TITLE_TOP * scale()), height - heightPage));
    }
    private double localX(double x) { return (x - left) / scale(); }
    private double localY(double y) { return (y - top) / scale(); }
    private boolean closeAt(double x, double y) { return x >= 955 && x < 999 && y >= 20 && y < 64; }
    private boolean rewardAt(double x, double y) {
        var layout = activeLayout();
        return claimBounds(layout, ticketGeometry(layout.ticket())).contains(x, y);
    }
    private int rewardIndexAt(double x, double y) {
        if (!rewardStrip.contains(x, y)) return -1;
        for (int i = 0; i < rewardHits.size(); i++) if (rewardHits.get(i).contains(x, y)) return i;
        return -1;
    }
    private void drawEditEntry(GuiGraphics g, boolean focused) {
        if (!canEditLayout() || layoutEditing) return;
        drawEditTool(g, 904, 78, "edit", true);
        if (focused) g.renderOutline(903, 77, 22, 22, 0xFFE2AE54);
    }
    private String claimable() {
        var claimed = AnecdoteClientState.snapshot().claimedRewards();
        for (int i = 0; i < visible.size() / 10; i++) {
            String batch = AnecdoteRewardPage.batchId(visible, i);
            if (!claimed.contains(batch)) return batch;
        }
        return "";
    }
    private AnecdoteDefinition rewardEntry() {
        int index = visible.isEmpty() ? -1 : Math.min(visible.size() - 1, (visible.size() / 10) * 10 + 9);
        String batch = claimable();
        if (!batch.isBlank()) for (int i = 0; i < visible.size() / 10; i++)
            if (AnecdoteRewardPage.batchId(visible, i).equals(batch)) { index = i * 10 + 9; break; }
        if (index >= 0) return AnecdoteClientState.find(visible.get(index).entryId()).orElse(null);
        if (parent instanceof AnecdoteScreen chronicle)
            return AnecdoteClientState.find(chronicle.selectedEntryId()).orElse(null);
        return null;
    }
    private boolean canEditLayout() {
        return ClientEditMode.enabled() && minecraft.player != null && minecraft.player.hasPermissions(2);
    }
    private AnecdoteRewardLayout activeLayout() {
        if (layoutEditing) return rewardLayoutDraft;
        var entry = rewardEntry();
        return entry == null ? AnecdoteRewardLayout.defaults() : entry.rewardLayout();
    }
    private List<QuestDefinition.Reward> rewards() {
        var entry = rewardEntry();
        return entry == null ? AnecdoteDefinition.defaultRewards() : entry.rewards();
    }

    @Override protected void renderContents(GuiGraphics g, int mx, int my, float delta) {
        layout();
        visible = AnecdoteRewardPage.ordered(AnecdoteClientState.snapshot().completed());
        long now = System.nanoTime();
        stamps.target(visible.size()); stamps.advance(now, ClientPreferences.get().reducedMotion);
        if (stamps.displayed() > acknowledged) {
            var read = visible.subList(Math.min(acknowledged, visible.size()), Math.min(stamps.displayed(), visible.size()))
                    .stream().map(AnecdoteRewardsScreen::key).toList();
            AnecdoteClientState.markRewardRecordsRead(read); acknowledged = stamps.displayed();
        }
        if (waitingClaim && !AnecdoteClientState.lastResult().isBlank()) {
            waitingClaim = false;
            if (!AnecdoteClientState.lastResult().equals("claimed"))
                XeroTips.show(Component.translatable("screen.xero_quest_journal.action." + AnecdoteClientState.lastResult()));
        }
        if (waitingClaim && now - claimSentAt > 5_000_000_000L) waitingClaim = false;
        if (savingLayout && (!AnecdoteClientState.lastResult().isBlank() || now - layoutSentAt > 5_000_000_000L)) {
            String result = AnecdoteClientState.lastResult();
            AnecdoteClientState.clearResult();
            savingLayout = false;
            if (result.equals("saved")) {
                var entry = rewardEntry();
                rewardLayoutDraft = entry == null ? AnecdoteRewardLayout.defaults() : entry.rewardLayout();
                layoutEditing = false;
                removeLayoutInputs();
                layoutUndo.clear();
                layoutRedo.clear();
                layoutError = "";
            } else {
                layoutEditing = true;
                layoutError = text("save_error").getString();
            }
        }
        if (!layoutEditing) {
            var entry = rewardEntry();
            rewardLayoutDraft = entry == null ? AnecdoteRewardLayout.defaults() : entry.rewardLayout();
        }
        updateLayoutInputs();
        commitNumericEditIfBlurred();
        backdrop(g, 0x00000000);
        if (mx >= 0 && my >= 0 && (mx != lastMouseX || my != lastMouseY)) {
            keyboardFocus = false;
            lastMouseX = mx;
            lastMouseY = my;
        }
        g.pose().pushPose();
        g.pose().translate(left, top, 0);
        g.pose().scale((float) scale(), (float) scale(), 1);
        JournalOverlayArt.panel(g, 12, 16, 966, 536);
        JournalOverlayArt.header(g, 12, 16, 966, 48);
        JournalNavButton.drawIcon(g, "category_anecdotes", 42, 23, 32, JournalOverlayArt.accent());
        centered(g, text("rewards").copy().withStyle(net.minecraft.ChatFormatting.BOLD),
                216, 30, 2.1F, JournalOverlayArt.titleColor());
        g.fill(575, 78, 577, 524, JournalOverlayArt.edgeColor());
        drawStickers(g, now);
        drawRecordPanel(g, mx, my);
        boolean closeFocused = hasFocus(FOCUS_CLOSE);
        JournalOverlayArt.slab(g, 958, 24, 36, 36, 6, JournalOverlayArt.actionSurface(false, closeFocused, false));
        JournalNavButton.drawIcon(g, "close", 965, 31, 22, JournalOverlayArt.titleColor());
        if (closeFocused) g.renderOutline(958, 24, 36, 36, JournalOverlayArt.accent());
        g.pose().popPose();
        super.renderContents(g, mx, my, delta);
    }
    private void drawStickers(GuiGraphics g, long now) {
        int pageStart = stamps.page() * 10;
        float clear = stamps.clear(now);
        g.setColor(1, 1, 1, .4F);
        image(g, "exploration_imprint", WATERMARK_X, WATERMARK_Y,
                WATERMARK_WIDTH, WATERMARK_HEIGHT, 790, 505);
        g.setColor(1, 1, 1, 1);
        for (int i = 0; i < 10; i++) {
            int x = 57 + (i % 4) * 122, y = 100 + (i / 4) * 137;
            g.pose().pushPose();
            g.pose().translate(x + 48, y + 48, 0);
            float clearScale = 1 - clear * .8F;
            g.pose().scale(clearScale, clearScale, 1);
            g.pose().translate(-48, -48, 0);
            g.setColor(1, 1, 1, 1 - clear);
            image(g, "sticker_empty", 0, 0, 96, 96, 192, 192);
            g.setColor(1, 1, 1, 1);
            int index = pageStart + i;
            boolean occupied = index < stamps.displayed() || index == stamps.entering();
            if (occupied && index < visible.size()) {
                var completed = visible.get(index);
                var entry = AnecdoteClientState.find(completed.entryId()).orElse(null);
                var record = entry == null ? null : entry.records().stream()
                        .filter(value -> value.id().equals(completed.recordId())).findFirst().orElse(null);
                String icon = record != null && !record.completedIcon().isBlank() ? record.completedIcon()
                        : entry == null ? "" : entry.icon();
                float progress = index == stamps.entering() ? stamps.stamp(now) : 1;
                float grow = 1.5F - .5F * (1 - (float) Math.pow(1 - progress, 3));
                g.pose().pushPose(); g.pose().translate(48, 48, 210); g.pose().scale(grow, grow, 1);
                if (icon.isBlank()) JournalNavButton.drawIcon(g, "category_anecdotes", -36, -36, 72, JournalOverlayArt.accent());
                else QuestIcons.render(g, icon, -36, -36, 72, 72, (1 - clear) * progress);
                g.flush(); g.pose().popPose();
            }
            g.pose().popPose();
        }
    }
    private void drawRecordPanel(GuiGraphics g, int mouseX, int mouseY) {
        if (layoutEditing) {
            drawLayoutProperties(g);
        } else {
            centered(g, text("rewards.record_heading").copy().withStyle(net.minecraft.ChatFormatting.BOLD),
                    770, 73, 1.9F, JournalOverlayArt.titleColor());
            JournalOverlayArt.slab(g, 632, 119, 276, 138, 18, JournalOverlayArt.edgeColor());
            JournalOverlayArt.slab(g, 635, 122, 270, 132, 16, JournalOverlayArt.headerColor());
            centered(g, Component.literal(stamps.countOnPage() + "/10").withStyle(net.minecraft.ChatFormatting.BOLD),
                    770, 176, 2.8F, JournalOverlayArt.titleColor());
            int lineY = 284;
            int bottom = Math.min(416, (int) Math.floor(activeLayout().ticket().y()) - 10);
            g.enableScissor(screenX(600), screenY(lineY), screenX(953), screenY(Math.max(lineY, bottom)));
            for (var line : font.split(text("rewards.progress_description", stamps.countOnPage()).copy()
                    .withStyle(net.minecraft.ChatFormatting.BOLD), 217)) {
                g.pose().pushPose(); g.pose().translate(600, lineY, 0); g.pose().scale(1.5F, 1.5F, 1);
                g.drawString(font, line, 0, 0, JournalOverlayArt.TEXT, false); g.pose().popPose(); lineY += 19;
            }
            g.disableScissor();
            drawEditEntry(g, hasFocus(FOCUS_EDIT));
        }
        var controls = activeLayout();
        var ticket = ticketGeometry(controls.ticket());
        drawRewardTicket(g, ticket);
        drawRewardStrip(g, mouseX, mouseY, controls.items(), ticket.x(), ticket.y(), ticket.divider(), ticket.height());
        boolean available = !claimable().isBlank() && !waitingClaim;
        var claim = claimBounds(controls, ticket);
        int claimX = claim.left(), claimY = claim.top(), claimSize = claim.right() - claimX;
        int claimSurface = available ? JournalOverlayArt.actionSurface(true, hasFocus(FOCUS_CLAIM), rewardPressed)
                : JournalOverlayArt.panelColor();
        JournalOverlayArt.slab(g, claimX, claimY, claimSize, claimSize, claimSize / 5, claimSurface);
        if (available && hasFocus(FOCUS_CLAIM))
            g.renderOutline(claimX - 1, claimY - 1, claimSize + 2, claimSize + 2, JournalOverlayArt.accent());
        int iconSize = Math.round(claimSize * (33F / 49F));
        int iconInset = (claimSize - iconSize) / 2;
        JournalNavButton.drawIcon(g, "gift", claimX + iconInset, claimY + iconInset, iconSize,
                available ? JournalOverlayArt.actionText(true, claimSurface) : JournalOverlayArt.mutedText());
        if (layoutEditing) drawLayoutEditor(g, ticket, claim);
    }
    private int screenX(int x) { return left + (int) Math.round(x * scale()); }
    private int screenY(int y) { return top + (int) Math.round(y * scale()); }

    private void drawRewardStrip(GuiGraphics g, int mouseX, int mouseY,
                                 AnecdoteRewardLayout.Control items, int ticketX, int ticketY,
                                 int divider, int ticketHeight) {
        var nextRewards = rewards().stream().filter(QuestDefinition.Reward::displayed).toList();
        if (!stripRewards.equals(nextRewards)) {
            stripRewards = nextRewards;
            rewardScroll.jump(0);
            clearPointerPress();
            focusedReward = NO_FOCUS;
        }
        int end = divider - 6;
        int maxCardHeight = Math.max(1, ticketHeight - 17);
        float itemScale = Math.min((float) items.scale(), Math.min(
                maxCardHeight / (float) RewardCardRenderer.HEIGHT,
                Math.max(1, end - ticketX - 10) / (float) RewardCardRenderer.WIDTH));
        int cardWidth = Math.round(RewardCardRenderer.WIDTH * itemScale);
        int cardHeight = RewardCardRenderer.scaledHeight(itemScale);
        int step = Math.round(RewardCardRenderer.COLUMN_STEP * itemScale) + 4;
        int start = Math.clamp((int) Math.round(items.x()), ticketX + 8, end - cardWidth);
        int y = Math.clamp((int) Math.round(items.y()) + 6, ticketY + 5, ticketY + ticketHeight - cardHeight - 8);
        rewardStrip = viewport(start - 2, y - 2, end + 2, y + cardHeight + 3);
        int available = end - start;
        int content = stripRewards.isEmpty() ? 0 : (stripRewards.size() - 1) * step + cardWidth;
        rewardScroll.limit(Math.max(0, content - available));
        if (ClientPreferences.get().reducedMotion) rewardScroll.jump(rewardScroll.target());
        else rewardScroll.advance();
        var hits = new java.util.ArrayList<RewardHit>(stripRewards.size());
        for (int i = 0; i < stripRewards.size(); i++)
            hits.add(new RewardHit(stripRewards.get(i), start + i * step - rewardScroll.pixels(), y, cardWidth, cardHeight));
        rewardHits = List.copyOf(hits);
        int hovered = rewardIndexAt(localX(mouseX), localY(mouseY));
        if (!keyboardFocus && !stripPressed && mouseX >= 0 && mouseY >= 0) {
            double x = localX(mouseX), localY = localY(mouseY);
            focusedReward = hovered >= 0 ? hovered
                    : closeAt(x, localY) ? FOCUS_CLOSE
                    : editAt(x, localY) ? FOCUS_EDIT
                    : rewardAt(x, localY) && !claimable().isBlank() && !waitingClaim ? FOCUS_CLAIM : NO_FOCUS;
        }
        g.enableScissor(screenX(rewardStrip.left()), screenY(rewardStrip.top()),
                screenX(rewardStrip.right()), screenY(rewardStrip.bottom()));
        for (int i = 0; i < rewardHits.size(); i++) {
            var hit = rewardHits.get(i);
            if (hit.x() + cardWidth <= rewardStrip.left() || hit.x() >= rewardStrip.right()) continue;
            var reward = hit.reward();
            boolean focus = !layoutEditing && !stripDragged && !inputBlocked()
                    && (keyboardFocus ? focusedReward == i : hovered == i);
            RewardCardRenderer.render(g, font, QuestRewardsScreen.icon(reward.type(), reward.item()),
                    reward.count(), RewardCardRenderer.displayQuality(reward), reward.background(),
                    hit.x(), hit.y(), itemScale, 1, false, focus);
        }
        g.disableScissor();
    }
    private static TicketGeometry ticketGeometry(AnecdoteRewardLayout.Control control) {
        float textureScale = TICKET_SCALE * (float) control.scale();
        int x = (int) Math.round(control.x()) + Math.round(TICKET_EXTRA_CROP * textureScale / 2);
        int y = (int) Math.round(control.y());
        int leftWidth = Math.round(TICKET_LEFT_SLICE * textureScale);
        int rightSource = TICKET_LEFT_SLICE + TICKET_CROP;
        int rightWidth = Math.round((TICKET_SOURCE_WIDTH - rightSource) * textureScale);
        int divider = x + leftWidth + Math.round((TICKET_SOURCE_DIVIDER - rightSource) * textureScale);
        return new TicketGeometry(x, y, leftWidth, rightWidth, divider, Math.round(72 * (float) control.scale()));
    }
    private Viewport claimBounds(AnecdoteRewardLayout layout, TicketGeometry ticket) {
        var claim = layout.claim();
        int size = Math.round(49 * (float) claim.scale());
        int x = (int) Math.round(claim.x()), y = (int) Math.round(claim.y());
        // The legacy default stores absolute coordinates. Anchor it to the drawn compartment.
        if (claim.x() == DEFAULT_CLAIM.x() && claim.y() == DEFAULT_CLAIM.y()) {
            size = Math.min(size, Math.min(ticket.right() - ticket.divider(), ticket.height()) - 4);
            x = (ticket.divider() + ticket.right() - size) / 2;
            y = ticket.y() + (ticket.height() - size) / 2;
        }
        return viewport(x, y, x + size, y + size);
    }
    private static void drawRewardTicket(GuiGraphics g, TicketGeometry ticket) {
        JournalOverlayArt.slab(g, ticket.x(), ticket.y(), ticket.width(), ticket.height(), 12, JournalOverlayArt.edgeColor());
        JournalOverlayArt.slab(g, ticket.x() + 2, ticket.y() + 2, ticket.width() - 4, ticket.height() - 4,
                10, JournalOverlayArt.headerColor());
        g.fill(ticket.divider(), ticket.y() + 6, ticket.divider() + 2, ticket.y() + ticket.height() - 6,
                JournalOverlayArt.edgeColor());
    }
    private void drawLayoutEditor(GuiGraphics g, TicketGeometry ticket, Viewport claim) {
        drawEditChip(g, 600, 78, 70, text("reward_layout.ticket"), "ticket", selectedControl);
        drawEditChip(g, 674, 78, 70, text("reward_layout.items"), "items", selectedControl);
        drawEditChip(g, 748, 78, 70, text("reward_layout.claim"), "claim", selectedControl);
        drawEditChip(g, 822, 78, 54, text(savingLayout ? "reward_layout.saving" : "reward_layout.save"), "save", "");
        drawEditChip(g, 880, 78, 54, text("reward_layout.cancel"), "cancel", "");
        drawEditTool(g, 600, 104, "undo", !layoutUndo.isEmpty());
        drawEditTool(g, 624, 104, "redo", !layoutRedo.isEmpty());
        drawEditTool(g, 648, 104, "refresh", true);
        if (selectedControl.equals("ticket"))
            g.renderOutline(ticket.x() - 2, ticket.y() - 2, ticket.width() + 4, ticket.height() + 4, 0xFF54D8B0);
        else if (selectedControl.equals("items")) {
            g.renderOutline(rewardStrip.left(), rewardStrip.top(), rewardStrip.right() - rewardStrip.left(),
                    rewardStrip.bottom() - rewardStrip.top(), 0xFF54D8B0);
        } else if (selectedControl.equals("claim")) {
            g.renderOutline(claim.left() - 3, claim.top() - 3, claim.right() - claim.left() + 6,
                    claim.bottom() - claim.top() + 6, 0xFF54D8B0);
        }
        centered(g, text("reward_layout.hint"), 785, 132, .75F, 0xFF378E77);
        if (!layoutError.isBlank()) centered(g, Component.literal(layoutError), 785, 118, .8F, 0xFFB94D4D);
    }
    private void drawLayoutProperties(GuiGraphics g) {
        centered(g, text("reward_layout.precision"), 770, 154, 1.1F, 0xFF55586A);
        g.drawString(font, text("reward_layout.x"), 605, 182, 0xFF646272, false);
        g.drawString(font, text("reward_layout.y"), 605, 218, 0xFF646272, false);
        g.drawString(font, text("reward_layout.size"), 605, 254, 0xFF646272, false);
    }
    private void drawEditChip(GuiGraphics g, int x, int y, int w,
                              Component label, String id, String selected) {
        int color = id.equals(selected) ? 0xFF38866F : 0xFF455568;
        g.fill(x, y, x + w, y + 19, color);
        g.renderOutline(x, y, w, 19, id.equals(selected) ? 0xFFBDE9D5 : 0xFF9CB0BD);
        g.drawCenteredString(font, font.plainSubstrByWidth(label.getString(), w - 4),
                x + w / 2, y + 5, 0xFFFFFFFF);
    }
    private static void drawEditTool(GuiGraphics g, int x, int y, String icon, boolean enabled) {
        g.fill(x, y, x + 20, y + 20, enabled ? 0xFF455568 : 0xFF3B4248);
        g.renderOutline(x, y, 20, 20, enabled ? 0xFF9CB0BD : 0xFF62686B);
        JournalNavButton.drawIcon(g, icon, x + 3, y + 3, 14,
                enabled ? 0xFFE8F1EF : 0xFF8D928E);
    }
    private void saveRewardLayout() {
        if (savingLayout) return;
        commitNumericEdit();
        var entry = AnecdoteClientState.find(layoutOwnerId).orElse(null);
        if (entry == null) { layoutError = text("reward_layout.no_entry").getString(); return; }
        AnecdoteClientState.clearResult();
        try { AnecdoteClientState.save(entry.withRewardLayout(rewardLayoutDraft)); }
        catch (RuntimeException failure) { layoutError = text("save_error").getString(); return; }
        savingLayout = true;
        layoutSentAt = System.nanoTime();
        removeLayoutInputs();
        layoutDragging = false;
        layoutError = "";
    }
    private void rememberLayout() {
        if (layoutUndo.isEmpty() || !layoutUndo.peek().equals(rewardLayoutDraft))
            layoutUndo.push(rewardLayoutDraft);
        while (layoutUndo.size() > 64) layoutUndo.removeLast();
        layoutRedo.clear();
    }
    private void restoreLayout(Deque<AnecdoteRewardLayout> from, Deque<AnecdoteRewardLayout> to) {
        if (!layoutEditing || savingLayout || from.isEmpty()) return;
        commitNumericEdit();
        to.push(rewardLayoutDraft);
        rewardLayoutDraft = from.pop();
        layoutDragging = false;
        syncLayoutInputValues();
    }
    private void selectLayoutControl(String id) {
        commitNumericEditIfBlurred();
        if (layoutInputFocused()) setFocused(null);
        selectedControl = id;
        syncLayoutInputValues();
    }
    private void updateLayoutInputs() {
        if (!layoutEditing || savingLayout) {
            removeLayoutInputs();
            return;
        }
        if (layoutXInput == null) {
            layoutXInput = addRenderableWidget(numericInput("x"));
            layoutYInput = addRenderableWidget(numericInput("y"));
            layoutScaleInput = addRenderableWidget(numericInput("size"));
            syncLayoutInputValues();
        }
        positionLayoutInput(layoutXInput, 690, 174, 125, 20);
        positionLayoutInput(layoutYInput, 690, 210, 125, 20);
        positionLayoutInput(layoutScaleInput, 690, 246, 125, 20);
        syncLayoutInputValues();
    }
    private EditBox numericInput(String field) {
        var input = new EditBox(font, 0, 0, 96, 20, text("reward_layout." + field));
        input.setMaxLength(16);
        input.setFilter(value -> value.matches("-?\\d*(\\.\\d*)?"));
        input.setResponder(value -> applyNumericInput(field, value));
        return input;
    }
    private void positionLayoutInput(EditBox input, int x, int y, int w, int h) {
        double scale = scale();
        input.setX(left + (int) Math.round(x * scale));
        input.setY(top + (int) Math.round(y * scale));
        input.setWidth(Math.max(38, (int) Math.round(w * scale)));
    }
    private void applyNumericInput(String field, String raw) {
        if (syncingLayoutInputs || raw.isBlank() || raw.equals("-") || raw.equals(".") || raw.equals("-.")) return;
        double value;
        try {
            value = Double.parseDouble(raw);
        } catch (NumberFormatException invalid) {
            return;
        }
        if (!Double.isFinite(value)) return;
        var control = rewardLayoutDraft.control(selectedControl);
        switch (field) {
            case "x" -> {
                if (value < -1000 || value > 2000) return;
                updateNumericDraft(control.move(value, control.y()));
            }
            case "y" -> {
                if (value < -1000 || value > 2000) return;
                updateNumericDraft(control.move(control.x(), value));
            }
            case "size" -> {
                if (value < .4 || value > 2.5) return;
                updateNumericDraft(control.resize(value));
            }
            default -> { }
        }
    }
    private void updateNumericDraft(AnecdoteRewardLayout.Control next) {
        if (numericEditBefore == null) numericEditBefore = rewardLayoutDraft;
        rewardLayoutDraft = rewardLayoutDraft.withControl(selectedControl, next);
    }
    private void syncLayoutInputValues() {
        if (layoutXInput == null) return;
        var control = rewardLayoutDraft.control(selectedControl);
        syncingLayoutInputs = true;
        try {
            if (!layoutXInput.isFocused()) layoutXInput.setValue(numberText(control.x()));
            if (!layoutYInput.isFocused()) layoutYInput.setValue(numberText(control.y()));
            if (!layoutScaleInput.isFocused()) layoutScaleInput.setValue(numberText(control.scale()));
        } finally {
            syncingLayoutInputs = false;
        }
    }
    private static String numberText(double value) {
        return BigDecimal.valueOf(value).stripTrailingZeros().toPlainString();
    }
    private boolean layoutInputFocused() {
        return layoutXInput != null && (layoutXInput.isFocused() || layoutYInput.isFocused()
                || layoutScaleInput.isFocused());
    }
    private void commitNumericEditIfBlurred() {
        if (numericEditBefore != null && !layoutInputFocused()) commitNumericEdit();
    }
    private void commitNumericEdit() {
        if (numericEditBefore == null) return;
        if (!numericEditBefore.equals(rewardLayoutDraft)) {
            layoutUndo.push(numericEditBefore);
            while (layoutUndo.size() > 64) layoutUndo.removeLast();
            layoutRedo.clear();
        }
        numericEditBefore = null;
    }
    private void removeLayoutInputs() {
        if (layoutXInput != null) removeWidget(layoutXInput);
        if (layoutYInput != null) removeWidget(layoutYInput);
        if (layoutScaleInput != null) removeWidget(layoutScaleInput);
        layoutXInput = layoutYInput = layoutScaleInput = null;
        numericEditBefore = null;
    }
    private boolean isLayoutInput(double x, double y) {
        return layoutXInput != null && (layoutXInput.isMouseOver(x, y)
                || layoutYInput.isMouseOver(x, y) || layoutScaleInput.isMouseOver(x, y));
    }
    private String controlAt(double x, double y) {
        var layout = activeLayout();
        var ticket = ticketGeometry(layout.ticket());
        if (claimBounds(layout, ticket).contains(x, y)) return "claim";
        if (rewardStrip.contains(x, y)) return "items";
        if (x >= ticket.x() && x < ticket.right() && y >= ticket.y() && y < ticket.y() + ticket.height())
            return "ticket";
        return "";
    }
    private void beginLayoutDrag(double x, double y, String controlId) {
        commitNumericEditIfBlurred();
        selectLayoutControl(controlId);
        dragLayoutBefore = rewardLayoutDraft;
        var control = rewardLayoutDraft.control(controlId);
        if (controlId.equals("claim")) {
            var bounds = claimBounds(rewardLayoutDraft, ticketGeometry(rewardLayoutDraft.ticket()));
            layoutGrabX = x - bounds.left();
            layoutGrabY = y - bounds.top();
        } else {
            layoutGrabX = x - control.x();
            layoutGrabY = y - control.y();
        }
        layoutDragging = true;
    }
    private void moveLayoutControl(double x, double y) {
        var control = rewardLayoutDraft.control(selectedControl);
        var ticket = ticketGeometry(rewardLayoutDraft.ticket());
        double minX = 560, minY = 390, maxX, maxY;
        if (selectedControl.equals("ticket")) {
            maxX = 970 - ticket.width() - (ticket.x() - control.x());
            maxY = 530 - ticket.height();
        } else if (selectedControl.equals("claim")) {
            double size = 49 * control.scale();
            minX = ticket.divider();
            maxX = ticket.right() - size - 5;
            minY = ticket.y() + 2;
            maxY = ticket.y() + ticket.height() - size - 2;
        } else {
            double groupWidth = rewardHits.isEmpty() ? 34 * control.scale() : rewardHits.getFirst().width();
            double groupHeight = rewardHits.stream().mapToInt(hit -> hit.height()).max().orElse(42);
            minX = ticket.x() + 6;
            maxX = ticket.divider() - groupWidth - 6;
            minY = ticket.y() + 2;
            maxY = ticket.y() + ticket.height() - groupHeight - 2;
        }
        double nextX = x - layoutGrabX, nextY = y - layoutGrabY;
        boolean snap = !shiftDown();
        nextX = snapCoordinate(nextX, snap);
        nextY = snapCoordinate(nextY, snap);
        var moved = control.move(Math.clamp(nextX, minX, Math.max(minX, maxX)),
                Math.clamp(nextY, minY, Math.max(minY, maxY)));
        rewardLayoutDraft = rewardLayoutDraft.withControl(selectedControl, moved);
        syncLayoutInputValues();
    }
    private boolean shiftDown() {
        long window = minecraft.getWindow().getWindow();
        return GLFW.glfwGetKey(window, GLFW.GLFW_KEY_LEFT_SHIFT) == GLFW.GLFW_PRESS
                || GLFW.glfwGetKey(window, GLFW.GLFW_KEY_RIGHT_SHIFT) == GLFW.GLFW_PRESS;
    }
    private static double snapCoordinate(double value, boolean snap) {
        return snap ? Math.rint(value / 8.0) * 8.0 : value;
    }
    private static void image(GuiGraphics g, String name, int x, int y, int w, int h, int tw, int th) {
        g.flush();
        com.mojang.blaze3d.systems.RenderSystem.enableBlend();
        com.mojang.blaze3d.systems.RenderSystem.defaultBlendFunc();
        g.blit(ResourceLocation.fromNamespaceAndPath("xero_quest_journal", "textures/gui/anecdote/" + name + ".png"),
                x, y, w, h, 0, 0, tw, th, tw, th);
    }
    private void centered(GuiGraphics g, Component text, int center, int y, float scale, int color) {
        g.pose().pushPose(); g.pose().translate(center, y, 220); g.pose().scale(scale, scale, 1);
        g.drawString(font, text, -font.width(text) / 2, 0, color, false); g.pose().popPose();
    }
    private boolean editAt(double x, double y) {
        return canEditLayout() && x >= 904 && x < 924 && y >= 78 && y < 98;
    }
    private void editLayout() {
        var entry = rewardEntry();
        if (!canEditLayout() || entry == null || waitingClaim || savingLayout) return;
        layoutOwnerId = entry.id();
        initialLayout = rewardLayoutDraft = entry.rewardLayout();
        layoutUndo.clear();
        layoutRedo.clear();
        layoutEditing = true;
        selectLayoutControl("ticket");
    }
    private void cancelLayout() {
        commitNumericEdit();
        if (!rewardLayoutDraft.equals(initialLayout))
            minecraft.setScreen(new QuestConfirmScreen(this, text("discard"), this::discardLayout));
        else discardLayout();
    }
    private void discardLayout() {
        layoutEditing = false;
        removeLayoutInputs();
        layoutDragging = false;
        rewardLayoutDraft = initialLayout;
        layoutError = "";
    }
    private boolean hasFocus(int focus) {
        return !layoutEditing && !inputBlocked() && focusedReward == focus;
    }
    @Override public boolean mouseClicked(double x, double y, int button) {
        if (inputBlocked() || savingLayout) return true;
        if (button != 0) return true;
        clearPointerPress();
        pressX = x;
        pressY = y;
        if (!layoutEditing && !containsBook(x, y)) {
            outsidePressed = true;
            return true;
        }
        if (layoutEditing && button == 0 && isLayoutInput(x, y))
            return super.mouseClicked(x, y, button);
        double lx = localX(x), ly = localY(y);
        if (!layoutEditing && editAt(lx, ly)) {
            pressedEdit = true;
            return true;
        }
        if (button == 0 && layoutEditing && !savingLayout) {
            if (ly >= 78 && ly < 97) {
                if (lx >= 600 && lx < 670) selectLayoutControl("ticket");
                else if (lx >= 674 && lx < 744) selectLayoutControl("items");
                else if (lx >= 748 && lx < 818) selectLayoutControl("claim");
                else if (lx >= 822 && lx < 876) saveRewardLayout();
                else if (lx >= 880 && lx < 934) cancelLayout();
                return true;
            }
            if (ly >= 102 && ly < 124) {
                if (lx >= 600 && lx < 622) restoreLayout(layoutUndo, layoutRedo);
                else if (lx >= 624 && lx < 646) restoreLayout(layoutRedo, layoutUndo);
                else if (lx >= 648 && lx < 670) {
                    rememberLayout();
                    rewardLayoutDraft = rewardLayoutDraft.withControl(selectedControl,
                            AnecdoteRewardLayout.defaults().control(selectedControl));
                    syncLayoutInputValues();
                }
                return true;
            }
            String hit = controlAt(lx, ly);
            if (!hit.isBlank()) {
                beginLayoutDrag(lx, ly, hit);
                return true;
            }
            return true;
        }
        closePressed = closeAt(lx, ly);
        rewardPressed = rewardAt(lx, ly) && !claimable().isBlank() && !waitingClaim;
        if (!closePressed && !rewardPressed && rewardStrip.contains(lx, ly)) {
            stripPressed = true;
            pressedRewardIndex = rewardIndexAt(lx, ly);
            pressScroll = rewardScroll.position();
            rewardScroll.freeze();
            focusedReward = pressedRewardIndex;
            keyboardFocus = false;
        }
        return true;
    }
    @Override public boolean mouseReleased(double x, double y, int button) {
        if (inputBlocked()) {
            clearPointerPress();
            return true;
        }
        if (button == 0 && layoutEditing && isLayoutInput(x, y))
            return super.mouseReleased(x, y, button);
        if (button == 0 && layoutEditing && layoutDragging) {
            if (dragLayoutBefore != null && !dragLayoutBefore.equals(rewardLayoutDraft)) {
                layoutUndo.push(dragLayoutBefore);
                while (layoutUndo.size() > 64) layoutUndo.removeLast();
                layoutRedo.clear();
            }
            dragLayoutBefore = null;
            layoutDragging = false;
            return true;
        }
        if (button == 0) {
            double lx = localX(x), ly = localY(y);
            boolean clicked = !stripDragged && Math.hypot(x - pressX, y - pressY) <= 4;
            boolean dismiss = clicked && (closePressed && closeAt(lx, ly)
                    || outsidePressed && !containsBook(x, y));
            boolean edit = clicked && pressedEdit && editAt(lx, ly);
            boolean claim = clicked && rewardPressed && rewardAt(lx, ly);
            int inspect = clicked && stripPressed && pressedRewardIndex == rewardIndexAt(lx, ly)
                    ? pressedRewardIndex : -1;
            clearPointerPress();
            if (dismiss) onClose();
            else if (edit) editLayout();
            else if (claim) claimReward();
            else if (inspect >= 0) inspectReward(inspect);
            return true;
        }
        return super.mouseReleased(x, y, button);
    }
    private boolean containsBook(double x, double y) {
        double lx = localX(x), ly = localY(y);
        return viewport(12, 16, 978, 552).contains(lx, ly) || closeAt(lx, ly)
                || viewport(44, TITLE_TOP, 366, 68).contains(lx, ly);
    }
    private void clearPointerPress() {
        rewardPressed = closePressed = outsidePressed = stripPressed = stripDragged = pressedEdit = false;
        pressedRewardIndex = -1;
    }
    private void claimReward() {
        String batch = claimable();
        if (batch.isBlank() || waitingClaim) return;
        waitingClaim = true;
        claimSentAt = System.nanoTime();
        AnecdoteClientState.clearResult();
        AnecdoteClientState.claimReward(batch);
    }
    private void inspectReward(int index) {
        var reward = stripRewards.get(index);
        minecraft.setScreen(reward.type().equals("loot") || reward.type().equals("loot_choice")
                ? LootTablePopupScreen.inspect(this, reward) : new QuestRewardPopupScreen(this, reward));
    }
    @Override public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        if (inputBlocked() || savingLayout) return true;
        if (layoutEditing && layoutDragging && button == 0) {
            moveLayoutControl(localX(x), localY(y));
            return true;
        }
        if (button == 0 && (stripPressed || closePressed || rewardPressed || outsidePressed || pressedEdit)) {
            if (Math.hypot(x - pressX, y - pressY) > 4) stripDragged = true;
            if (stripPressed && stripDragged) rewardScroll.jump(pressScroll + (pressX - x) / scale());
            return true;
        }
        return super.mouseDragged(x, y, button, dx, dy);
    }
    @Override public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        if (inputBlocked() || savingLayout) return true;
        if (layoutEditing && !savingLayout && vertical != 0) {
            var control = rewardLayoutDraft.control(selectedControl);
            rememberLayout();
            double amount = control.scale() < 1 ? .05 : .1;
            double next = Math.clamp(control.scale() + Math.signum(vertical) * amount, .4, 2.5);
            rewardLayoutDraft = rewardLayoutDraft.withControl(selectedControl, control.resize(next));
            return true;
        }
        if (rewardStrip.contains(localX(x), localY(y)) && (vertical != 0 || horizontal != 0)) {
            if (stripPressed) stripDragged = true;
            focusedReward = NO_FOCUS;
            keyboardFocus = false;
            rewardScroll.wheel((horizontal != 0 ? -horizontal : vertical) * 46);
        }
        return true;
    }
    @Override public boolean keyPressed(int key, int scanCode, int modifiers) {
        if (isClosing() || savingLayout) return true;
        if (layoutEditing && key == GLFW.GLFW_KEY_ESCAPE) {
            if (layoutInputFocused()) {
                setFocused(null);
                commitNumericEdit();
                return true;
            }
            cancelLayout();
            return true;
        }
        if (layoutEditing && (modifiers & org.lwjgl.glfw.GLFW.GLFW_MOD_CONTROL) != 0) {
            if (key == GLFW.GLFW_KEY_S) { saveRewardLayout(); return true; }
            if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_Z) {
                if (layoutInputFocused()) { setFocused(null); commitNumericEdit(); }
                restoreLayout(layoutUndo, layoutRedo); return true;
            }
            if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_Y) {
                if (layoutInputFocused()) { setFocused(null); commitNumericEdit(); }
                restoreLayout(layoutRedo, layoutUndo); return true;
            }
        }
        if (layoutEditing) return super.keyPressed(key, scanCode, modifiers);
        if (key == GLFW.GLFW_KEY_ESCAPE) { onClose(); return true; }
        if (inputBlocked()) return true;
        if (key == GLFW.GLFW_KEY_TAB) {
            var targets = new java.util.ArrayList<Integer>();
            for (int i = 0; i < stripRewards.size(); i++) targets.add(i);
            if (!waitingClaim && !claimable().isBlank()) targets.add(FOCUS_CLAIM);
            if (canEditLayout() && rewardEntry() != null) targets.add(FOCUS_EDIT);
            targets.add(FOCUS_CLOSE);
            int step = (modifiers & GLFW.GLFW_MOD_SHIFT) != 0 ? -1 : 1;
            int index = targets.indexOf(focusedReward);
            focusReward(targets.get(index < 0 ? step < 0 ? targets.size() - 1 : 0
                    : Math.floorMod(index + step, targets.size())));
            return true;
        }
        if (!stripRewards.isEmpty() && (key == GLFW.GLFW_KEY_LEFT || key == GLFW.GLFW_KEY_RIGHT)) {
            int step = key == GLFW.GLFW_KEY_LEFT ? -1 : 1;
            int next = focusedReward < 0 ? step < 0 ? stripRewards.size() - 1 : 0
                    : Math.floorMod(focusedReward + step, stripRewards.size());
            focusReward(next);
            return true;
        }
        if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER || key == GLFW.GLFW_KEY_SPACE) {
            if (stripPressed || pressedEdit || rewardPressed || closePressed || outsidePressed) return true;
            if (focusedReward == FOCUS_CLAIM) claimReward();
            else if (focusedReward == FOCUS_CLOSE) onClose();
            else if (focusedReward == FOCUS_EDIT) editLayout();
            else if (focusedReward >= 0 && focusedReward < rewardHits.size()) {
                var hit = rewardHits.get(focusedReward);
                if (keyboardFocus || hit.x() + hit.width() > rewardStrip.left() && hit.x() < rewardStrip.right())
                    inspectReward(focusedReward);
            }
            return true;
        }
        return super.keyPressed(key, scanCode, modifiers);
    }
    private void focusReward(int index) {
        if (stripPressed || index >= rewardHits.size()) return;
        focusedReward = index;
        keyboardFocus = true;
        if (index < 0) return;
        var hit = rewardHits.get(index);
        int start = rewardStrip.left() + 2, end = rewardStrip.right() - 2;
        if (hit.x() < start) rewardScroll.jump(rewardScroll.position() + hit.x() - start);
        else if (hit.x() + hit.width() > end)
            rewardScroll.jump(rewardScroll.position() + hit.x() + hit.width() - end);
    }
    @Override protected boolean isModalScreen() { return true; }
    @Override protected void renderModalBackground(GuiGraphics graphics, float delta) {
        if (parent instanceof AnimatedQuestScreen animated)
            animated.renderContents(graphics, -10000, -10000, delta);
        else if (parent != null) parent.render(graphics, -10000, -10000, delta);
    }
    @Override protected Viewport popupBounds() {
        layout();
        return viewport(left, screenY(TITLE_TOP), left + widthPage, top + heightPage);
    }
    @Override protected int popupScrimColor() { return 0x780D1019; }
    @Override public void onClose() {
        if (isClosing() || savingLayout) return;
        if (layoutEditing) { cancelLayout(); return; }
        clearPointerPress();
        closeTo(parent);
    }
    @Override public boolean isPauseScreen() { return false; }
}
