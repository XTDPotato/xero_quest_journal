package xtdpotato.xero_quest_journal.client;

import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;
import xtdpotato.xero_quest_journal.XeroQuestJournal;
import xtdpotato.xero_quest_journal.core.network.QuestClientInbox;
import xtdpotato.xero_quest_journal.core.network.QuestRankNetwork;
import xtdpotato.xero_quest_journal.core.network.QuestRankNetwork.Row;

import java.util.List;

final class QuestRankScreen extends AnimatedQuestScreen {
    private static final int ROW_STEP = 34, ROW_HEIGHT = 31;
    private static final ResourceLocation SUN = ResourceLocation.withDefaultNamespace("textures/environment/sun.png");
    private static final ResourceLocation MOON = ResourceLocation.withDefaultNamespace("textures/environment/moon_phases.png");
    private static final ResourceLocation STAR = ResourceLocation.fromNamespaceAndPath(XeroQuestJournal.MOD_ID,
            "textures/gui/quest_rank/star.png");
    private static final ResourceLocation CIRCLE = ResourceLocation.fromNamespaceAndPath(XeroQuestJournal.MOD_ID,
            "textures/gui/quest_rank/circle.png");
    private static final int[] RANK_COLORS = {0xFFFF787F, 0xFFFFD46C, 0xFFD89CF8, 0xFF82CCFF, 0xFF9CE47F};
    private static long nextToken;

    private final Screen parent;
    private final ClientQuestPlayers appearances;
    private final long token = ++nextToken;
    private List<Row> rows = List.of();
    private int firstRow, personal, keepalive;
    private boolean shared, pending, loaded;
    private StyledButton disclosure;

    QuestRankScreen(Screen parent, ClientQuestPlayers appearances) {
        super(text("title"));
        this.parent = parent;
        this.appearances = appearances;
    }

    static Component text(String key, Object... args) {
        return Component.translatable("screen.xero_quest_journal.rank." + key, args);
    }

    static boolean supported(Minecraft game) {
        var connection = game == null ? null : game.getConnection();
        return connection != null && connection.hasChannel(QuestRankNetwork.Request.TYPE.id())
                && connection.hasChannel(QuestRankNetwork.State.TYPE.id());
    }

    private void request(int action) {
        if (supported(minecraft)) PacketDistributor.sendToServer(new QuestRankNetwork.Request(token, action));
    }

    private int left() { return Math.max(14, (width - Math.min(660, width * 84 / 100)) / 2); }
    private int right() { return width - left(); }
    private int footer() { return height - 34; }
    private int rowsPerPage() { return Math.max(0, (footer() - 64) / ROW_STEP); }
    private int lastOffset() { return Math.max(0, rows.size() - rowsPerPage()); }

    @Override protected boolean isModalScreen() { return true; }
    @Override protected boolean modalFadeOnly() { return true; }
    @Override protected Viewport popupBounds() { return viewport(0, 0, width, height); }
    @Override protected void renderModalBackground(GuiGraphics g, float delta) {
        parent.render(g, -10000, -10000, delta);
    }
    @Override public boolean isPauseScreen() { return false; }
    @Override public void onClose() { closeTo(parent); }
    @Override public void removed() { request(QuestRankNetwork.CLOSE); }

    @Override public void tick() {
        if (++keepalive == 1 || keepalive >= 80) {
            request(QuestRankNetwork.WATCH);
            if (keepalive >= 80) keepalive = 1;
        }
        var snapshot = QuestClientInbox.takeQuestRank();
        if (snapshot == null || snapshot.token() != token) return;
        boolean rearrange = !rows.equals(snapshot.rows());
        if (rearrange && firstRow > 0 && firstRow < rows.size()) {
            var anchor = rows.get(firstRow).id();
            for (int i = 0; i < snapshot.rows().size(); i++) {
                if (snapshot.rows().get(i).id().equals(anchor)) {
                    firstRow = i;
                    break;
                }
            }
        }
        rows = snapshot.rows();
        personal = snapshot.personal();
        shared = snapshot.shared();
        pending = false;
        loaded = true;
        if (rearrange) init();
        updateDisclosure();
    }

    @Override protected void init() {
        clearWidgets();
        setFocused(null);
        var styles = ButtonStyleSheet.load();
        addRenderableWidget(new EditorIconButton(width - 34, 8, Component.translatable(
                "screen.xero_quest_journal.close"), this::onClose, styles, "rank-close", "close").dark());
        firstRow = Math.clamp(firstRow, 0, lastOffset());
        for (int i = 0; i < rowsPerPage() && firstRow + i < rows.size(); i++) {
            var row = rows.get(firstRow + i);
            addRenderableWidget(new RankRow(left(), 62 + i * ROW_STEP, right() - left(), row, styles));
        }
        int switchWidth = Math.min((right() - left()) / 2, Math.max(font.width(text("share_on")),
                font.width(text("share_off"))) + 44);
        disclosure = addRenderableWidget(new StyledButton(right() - switchWidth, footer(), switchWidth, 24,
                text("share_off"), ignored -> {
                    pending = true;
                    request(shared ? QuestRankNetwork.HIDE : QuestRankNetwork.SHARE);
                    updateDisclosure();
                }, styles, "rank-disclosure", "rank-disclosure") {
            @Override protected void renderSurface(GuiGraphics g, ButtonStyle style, int background, int border) {
                int x = getRight() - 36, y = getY() + 4;
                int edge = isHoveredOrFocused() ? JournalOverlayArt.titleColor() : JournalOverlayArt.edgeColor();
                JournalOverlayArt.slab(g, x, y, 36, 16, 4, edge);
                JournalOverlayArt.slab(g, x + 1, y + 1, 34, 14, 4,
                        shared ? JournalOverlayArt.accent() : JournalOverlayArt.headerColor());
                JournalOverlayArt.slab(g, x + (shared ? 21 : 3), y + 2, 12, 12, 4,
                        active ? JournalOverlayArt.TEXT : JournalOverlayArt.mutedText());
                if (isFocused()) g.renderOutline(getX(), getY(), getWidth(), getHeight(), edge);
            }

            @Override protected void renderHoverOutline(GuiGraphics g, int color) {}

            @Override protected void renderContent(GuiGraphics g, ButtonStyle style, int color) {
                var label = font.substrByWidth(getMessage(), Math.max(1, getWidth() - 43));
                g.drawString(font, Language.getInstance().getVisualOrder(label),
                        getRight() - 43 - font.width(label), getY() + 8, JournalOverlayArt.TEXT, false);
            }
        });
        updateDisclosure();
    }

    private void updateDisclosure() {
        if (disclosure == null) return;
        disclosure.setMessage(text(shared ? "share_on" : "share_off"));
        disclosure.active = loaded && !pending && supported(minecraft);
    }

    @Override protected void renderContents(GuiGraphics g, int mouseX, int mouseY, float delta) {
        drawBackdrop(g);
        int titleWidth = Math.max(1, (width - 76) * 4 / 5);
        var title = font.substrByWidth(getTitle().copy().withStyle(ChatFormatting.BOLD), titleWidth);
        scaled(g, Language.getInstance().getVisualOrder(title), width / 2F - font.width(title) * .625F,
                16, 1.25F, JournalOverlayArt.titleColor());
        JournalOverlayArt.slab(g, left(), 36, right() - left(), 20, 4, JournalOverlayArt.headerColor());
        g.fill(left() + 4, 36, right() - 4, 37, JournalOverlayArt.edgeColor());
        g.drawString(font, text("world"), left() + 12, 42, JournalOverlayArt.TEXT, false);
        var count = text("count");
        g.drawString(font, count, right() - 12 - font.width(count), 42, JournalOverlayArt.mutedText(), false);
        if (rows.isEmpty()) {
            g.drawCenteredString(font, text(loaded ? "empty" : "loading"), width / 2, (62 + footer()) / 2,
                    JournalOverlayArt.mutedText());
        }
        if (rowsPerPage() > 0 && lastOffset() > 0) {
            int track = rowsPerPage() * ROW_STEP - 3;
            int thumb = Math.max(12, track * rowsPerPage() / rows.size());
            int y = 62 + (track - thumb) * firstRow / lastOffset();
            g.fill(right() + 5, 62, right() + 7, 62 + track, JournalOverlayArt.headerColor());
            g.fill(right() + 5, y, right() + 7, y + thumb, JournalOverlayArt.accent());
        }
        g.fill(left(), footer() - 4, right(), footer() - 3, JournalOverlayArt.edgeColor());
        String personalLabel = !loaded ? "personal_unknown" : personal == 1 ? "personal_one" : "personal";
        var own = text(personalLabel, personal).copy().withStyle(ChatFormatting.BOLD);
        g.drawString(font, Language.getInstance().getVisualOrder(font.substrByWidth(own,
                        Math.max(1, disclosure.getX() - left() - 8))), left(), footer() + 8, JournalOverlayArt.TEXT, false);
        super.renderContents(g, mouseX, mouseY, delta);
    }

    private void drawBackdrop(GuiGraphics g) {
        int base = JournalOverlayArt.panelColor();
        int accent = JournalOverlayArt.accent();
        int ink = JournalOverlayArt.mix(base, 0xFF101215, .6F);
        int step = Math.max(1, width / 160);
        double phase = ClientPreferences.get().reducedMotion ? 0 : (Util.getMillis() % 12000L) / 12000.0 * Math.TAU;
        for (int x = 0; x < width; x += step) {
            double at = Math.TAU * x / Math.max(1, width);
            float glow = (float) (.5 + .5 * Math.sin(at - phase));
            int center = height / 2 + (int) (height * .14 * Math.sin(at * 1.5 + phase));
            int upper = JournalOverlayArt.mix(base, accent, .08F + .23F * glow);
            int lower = JournalOverlayArt.mix(base, accent, .11F + .20F * (1F - glow));
            int end = Math.min(width, x + step);
            g.fillGradient(x, 0, end, center, upper, ink);
            g.fillGradient(x, center, end, height, ink, lower);
        }
    }

    private void scaled(GuiGraphics g, net.minecraft.util.FormattedCharSequence text, float x, int y,
                        float scale, int color) {
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().scale(scale, scale, 1);
        g.drawString(font, text, 0, 0, color, false);
        g.pose().popPose();
    }

    private void drawMedal(GuiGraphics g, int rank, int x, int y) {
        switch (rank) {
            // The sky renderer blends the surrounding black glow additively. Only draw the square body here.
            case 1 -> g.blit(SUN, x + 3, y + 3, 18, 18, 12, 12, 8, 8, 32, 32);
            case 2 -> g.blit(MOON, x + 3, y + 3, 18, 18, 12, 12, 8, 8, 128, 64);
            default -> g.blit(rank == 3 ? STAR : CIRCLE, x, y, 24, 24, 0, 0, 64, 64, 64, 64);
        }
        var number = Component.literal(Integer.toString(rank)).withStyle(ChatFormatting.BOLD).getVisualOrderText();
        int numberColor = rank <= RANK_COLORS.length ? RANK_COLORS[rank - 1] : JournalOverlayArt.mutedText();
        int labelRight = x + 28, labelWidth = font.width(number) + 4;
        JournalOverlayArt.slab(g, labelRight - labelWidth, y + 16, labelWidth, 11, 2, JournalOverlayArt.panelColor());
        g.drawString(font, number, labelRight - labelWidth + 2, y + 17, numberColor, false);
    }

    private boolean scroll(int amount) {
        int next = Math.clamp(firstRow + amount, 0, lastOffset());
        if (next == firstRow) return false;
        firstRow = next;
        init();
        return true;
    }

    @Override public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        if (!inputBlocked() && vertical != 0 && y >= 60 && y < footer() && x >= left() && x < right() + 8
                && scroll(vertical > 0 ? -1 : 1)) return true;
        return super.mouseScrolled(x, y, horizontal, vertical);
    }

    @Override public boolean keyPressed(int key, int scan, int modifiers) {
        if (inputBlocked()) return true;
        return switch (key) {
            case GLFW.GLFW_KEY_PAGE_UP -> scroll(-rowsPerPage());
            case GLFW.GLFW_KEY_PAGE_DOWN -> scroll(rowsPerPage());
            case GLFW.GLFW_KEY_HOME -> scroll(-firstRow);
            case GLFW.GLFW_KEY_END -> scroll(lastOffset() - firstRow);
            default -> super.keyPressed(key, scan, modifiers);
        };
    }

    private final class RankRow extends StyledButton {
        private final Row row;

        RankRow(int x, int y, int width, Row row, ButtonStyleSheet styles) {
            super(x, y, width, ROW_HEIGHT, text("row", row.rank(), row.name(), row.count()), ignored -> {
                minecraft.keyboardHandler.setClipboard(row.name());
                XeroTips.show(QuestPlayersScreen.label("copied", row.name()));
            }, styles, "rank-row-" + row.rank(), "rank-row");
            this.row = row;
        }

        @Override protected void renderSurface(GuiGraphics g, ButtonStyle style, int background, int border) {
            JournalOverlayArt.slab(g, getX(), getY(), getWidth(), getHeight(), 4,
                    JournalOverlayArt.listSurface(row.id().equals(minecraft.player.getUUID()), false));
            if (isHoveredOrFocused())
                g.renderOutline(getX(), getY(), getWidth(), getHeight(), JournalOverlayArt.titleColor());
        }

        @Override protected void renderHoverOutline(GuiGraphics g, int color) {}

        @Override protected void renderContent(GuiGraphics g, ButtonStyle style, int color) {
            int x = getX(), y = getY();
            g.renderOutline(x + 11, y + 3, 24, 24, JournalOverlayArt.edgeColor());
            appearances.drawFace(g, row.id(), x + 12, y + 4, 22, 1F);
            var count = Component.literal(Integer.toString(row.count())).withStyle(ChatFormatting.BOLD).getVisualOrderText();
            int countX = getRight() - 12 - font.width(count);
            g.drawString(font, count, countX, y + 11, JournalOverlayArt.TEXT, false);
            int medalX = getRight() - 12 - Math.max(18, font.width(count)) - 34;
            int textX = x + 44;
            int rankOverhang = Math.max(0, font.width(Integer.toString(row.rank())) + 2 - 24);
            int nameRoom = Math.max(1, medalX - textX - rankOverhang - 6);
            drawMedal(g, row.rank(), medalX, y + 2);
            String remark = ClientPreferences.get().questPlayerNotes.getOrDefault(row.id().toString(), "");
            int nameColor = row.online() ? 0xFFFFFFFF : 0xFFADB3BD;
            if (remark.isEmpty()) {
                g.drawString(font, font.plainSubstrByWidth(row.name(), nameRoom), textX, y + 11, nameColor, false);
            } else {
                var label = font.substrByWidth(Component.literal(remark).withStyle(ChatFormatting.BOLD), nameRoom);
                g.drawString(font, Language.getInstance().getVisualOrder(label), textX, y + 6,
                        row.online() ? 0xFF8EC7FF : 0x808EC7FF, false);
                var name = font.substrByWidth(Component.literal(row.name()), (int) (nameRoom / .85F));
                scaled(g, Language.getInstance().getVisualOrder(name), textX, y + 18, .85F, nameColor);
            }
        }
    }
}
