package xtdpotato.xero_quest_journal.client;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.advancements.AdvancementsScreen;
import net.minecraft.client.gui.screens.achievement.StatsScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.neoforged.neoforge.network.PacketDistributor;
import xtdpotato.xero_quest_journal.core.network.AdventureProfileNetwork;
import xtdpotato.xero_quest_journal.core.network.QuestClientInbox;
import xtdpotato.xero_quest_journal.core.runtime.AdventureProfiles;
import xtdpotato.xero_quest_journal.core.runtime.AdventureProfiles.View;
import xtdpotato.xero_quest_journal.core.runtime.AdventureProgress;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static xtdpotato.xero_quest_journal.client.AdventureMenuButton.Icon.*;

final class AdventureProfileScreen extends AnimatedQuestScreen {
    private static final String PREFIX = "screen.xero_quest_journal.profile.";
    private static final int NICKNAME = 0xFF7BDD82, REMARK = 0xFF8EC8FF;
    private static final int[] MATERIAL_COLORS = {0, 0xFF56BA75, 0xFFB274E3, 0xFFDFA147, 0xFF59B2D3};
    private static final int[] MATERIAL_SHADOWS = {0, 0xFF317F50, 0xFF6A3D94, 0xFF96652E, 0xFF386A93};
    private static long nextToken;
    private final Screen parent;
    private final UUID target;
    private final String account;
    private final boolean own, online, drawer;
    private final ClientQuestPlayers faces = new ClientQuestPlayers();
    private View profile;
    private String status = "";
    private long token;
    private int poll, signatureScroll, tileScroll, tileScrollMax;

    AdventureProfileScreen(Screen parent, UUID target, String account, boolean own, boolean online) {
        super(text(own ? "main_menu" : "title"));
        this.parent = parent;
        this.target = target;
        this.account = account;
        this.own = own;
        this.online = online;
        drawer = own && (parent == null || parent instanceof InventoryScreen || parent instanceof CreativeModeInventoryScreen);
    }

    static AdventureProfileScreen mainMenu(Minecraft game, Screen parent) {
        var player = game.player.getGameProfile();
        return new AdventureProfileScreen(parent, player.getId(), player.getName(), true, true);
    }

    static net.minecraft.network.chat.MutableComponent text(String key, Object... args) {
        return Component.translatable(PREFIX + key, args);
    }

    static boolean supported(Minecraft game) {
        var connection = game.getConnection();
        return connection != null && connection.hasChannel(AdventureProfileNetwork.Request.TYPE.id())
                && connection.hasChannel(AdventureProfileNetwork.State.TYPE.id());
    }

    private int panelWidth() { return drawer ? width * 3 / 8 : Math.min(478, width - 20); }
    private int panelHeight() { return drawer ? height : Math.min(252, height - 18); }
    private int left() { return drawer ? 30 : (width - panelWidth()) / 2; }
    private int top() { return drawer ? 0 : (height - panelHeight()) / 2; }
    private int right() { return drawer ? Math.min(width, panelWidth()) : left() + panelWidth(); }
    private int bottom() { return drawer ? height / 3 : top() + panelHeight(); }
    private int split() { return left() + (right() - left()) * 37 / 100; }
    private int detailsLeft() { return split() + 10; }
    private int detailsRight() { return right() - (own ? 24 : 16); }
    private int rankY() { return top() + Math.min(101, bottom() - top() - 136); }
    private int worldY() { return rankY() + 60; }
    private int rewardWidth() {
        return Math.min(detailsRight() - detailsLeft(), Math.max(112, font.width(text("redeem")) + 34));
    }
    private int signatureY() { return top() + (own ? 61 : 67); }
    private int signatureHeight() { return own ? rankY() - signatureY() - 3 : bottom() - top() - 120; }
    private int drawerInset() { return left() + 7; }
    private int drawerEnd() { return right() - 7; }
    private boolean compactDrawer() { return bottom() < 105 || panelWidth() < 178; }
    private int drawerWorldY() { return bottom() - 27; }
    private int drawerIdentityY() { return compactDrawer() ? 30 : 34; }
    private int railMiddle() { return height / 2 - 36; }
    private int gridEnd() {
        return height - (profile != null && profile.units() > 0 ? 45 : status.isBlank() ? 4 : 17);
    }

    @Override protected boolean isModalScreen() { return true; }
    @Override protected boolean modalFadeOnly() { return true; }
    @Override protected int modalHorizontalTravel() { return drawer ? -right() : 0; }
    @Override public boolean isPauseScreen() { return false; }
    @Override protected Viewport popupBounds() {
        return drawer ? viewport(0, 0, right(), height) : viewport(left(), top(), right(), bottom());
    }
    @Override protected void renderModalBackground(GuiGraphics g, float delta) {
        if (parent != null) parent.render(g, -10000, -10000, delta);
    }
    @Override public void onClose() { closeTo(parent); }

    @Override protected void init() {
        build();
        if (token == 0) refreshProfile();
    }

    @Override public void tick() {
        super.tick();
        if (isClosing()) return;
        if (drawer && modPublisher != ClientModTransfer.canPublish()) build();
        var state = QuestClientInbox.takeAdventureProfile();
        if (state != null && state.token() == token) {
            if (!state.result().isBlank()) status = state.result();
            var previous = profile;
            profile = state.view();
            if (previous == null || !profile.signature().equals(previous.signature())) signatureScroll = 0;
            if (!profile.equals(previous) || !state.result().isBlank()) build();
        }
        if (++poll >= 30) {
            poll = 0;
            refreshProfile();
            if (profile != null && own && profile.adjustAfter() != 0
                    && Math.abs(System.currentTimeMillis() - profile.adjustAfter()) < 1550) build();
        }
    }

    private void refreshProfile() { request(AdventureProfileNetwork.VIEW, "", "", 0); }
    void appearanceChanged() { refreshProfile(); }
    xtdpotato.xero_quest_journal.core.runtime.AdventureLooks.Appearance currentAppearance() {
        return profile == null ? new xtdpotato.xero_quest_journal.core.runtime.AdventureLooks.Appearance("", "", "")
                : profile.appearance();
    }

    private void request(int action, String nickname, String signature, int option) {
        if (!supported(minecraft)) return;
        PacketDistributor.sendToServer(new AdventureProfileNetwork.Request(token = ++nextToken, target, action,
                nickname, signature, option));
        poll = 0;
    }

    private void open(Page page) { minecraft.setScreen(new Sheet(this, page)); }

    private void build() {
        clearWidgets();
        var styles = ButtonStyleSheet.load();
        if (drawer) {
            buildDrawer(styles);
            return;
        }
        var close = new EditorIconButton(right() - 32, top() + 6, text("close"), this::onClose,
                styles, "adventure-close", "close").plated();
        addRenderableWidget(close);
        addRenderableWidget(new EditorIconButton(left() + 10, bottom() - 32, text("copy_id"), () -> {
            minecraft.keyboardHandler.setClipboard(account);
            status = "copied";
        }, styles, "adventure-copy", "copy_reference").plated());
        if (!own || profile == null) return;
        addRenderableWidget(new EditorIconButton(right() - (drawer ? 32 : 60), top() + 6, text("edit"),
                () -> open(Page.MENU), styles, "adventure-edit", "edit").plated());
        addRenderableWidget(new EditorIconButton(detailsRight() - 27, worldY() + 2, text("world_level"),
                () -> open(Page.WORLD), styles, "adventure-world", "adventure_info").plated());
        if (profile.units() > 0) {
            int actionWidth = rewardWidth();
            addRenderableWidget(JournalOverlayArt.action(detailsRight() - actionWidth, bottom() - 36, actionWidth,
                    text("redeem"), () -> request(AdventureProfileNetwork.REDEEM, "", "", 0),
                    styles, "adventure-redeem", true, "gift"));
        }
    }

    private boolean modPublisher;

    private void buildDrawer(ButtonStyleSheet styles) {
        rail(styles, 6, "close", Component.translatable("gui.back"), BACK, this::onClose);
        modPublisher = ClientModTransfer.canPublish();
        int middle = modPublisher ? Math.min(railMiddle(), height - 145) : railMiddle();
        rail(styles, Math.max(30, middle), "camera", text("camera"),
                CAMERA, () -> minecraft.setScreen(new AdventureCameraScreen(this, false)));
        rail(styles, Math.max(30, middle) + 29, "mail", text("tile_mail"), MAIL, this::openMailbox);
        rail(styles, Math.max(30, middle) + 58, "time", text("time"), TIME,
                () -> minecraft.setScreen(new AdventureTimeScreen(this)));
        if (modPublisher)
            rail(styles, height - 58, "mod-transfer", ClientModTransfer.text("title"), MOD_TRANSFER,
                    () -> minecraft.setScreen(new ModDistributionScreen(this)));
        rail(styles, height - 29, "settings", text("game_menu"), SETTINGS, () -> closeTo(new PauseScreen(true)));
        addRenderableWidget(new EditorIconButton(right() - 54, 2, text("copy_id"), () -> {
            minecraft.keyboardHandler.setClipboard(account);
            status = "copied";
            build();
        }, styles, "adventure-copy", "copy_reference").plated());
        if (profile != null) {
            addRenderableWidget(new EditorIconButton(right() - 28, 2, text("edit"), () -> open(Page.MENU),
                    styles, "adventure-edit", "edit").plated());
            addRenderableWidget(new EditorIconButton(drawerEnd() - 24, drawerWorldY(), text("world_level"),
                    () -> open(Page.WORLD), styles, "adventure-world", "adventure_info").plated());
            if (profile.units() > 0) {
                int actionWidth = Math.min(drawerEnd() - drawerInset(),
                        Math.max(112, font.width(text("redeem")) + 28));
                if (actionWidth >= font.width(text("redeem")) + 24) {
                    addRenderableWidget(JournalOverlayArt.action(drawerEnd() - actionWidth, height - 31,
                            actionWidth, text("redeem"), () -> request(AdventureProfileNetwork.REDEEM, "", "", 0),
                            styles, "adventure-redeem", true, "gift"));
                } else {
                    addRenderableWidget(new EditorIconButton(drawerEnd() - 24, height - 31, text("redeem"),
                            () -> request(AdventureProfileNetwork.REDEEM, "", "", 0),
                            styles, "adventure-redeem", "gift").plated());
                }
            }
        }
        buildTiles(styles);
    }

    private void rail(ButtonStyleSheet styles, int y, String id, Component label, AdventureMenuButton.Icon icon,
                      Runnable action) {
        addRenderableWidget(new AdventureMenuButton(3, y, 24, label, action, styles,
                "adventure-" + id, AdventureMenuButton.Face.RAIL, icon));
    }

    private void openMailbox() {
        ClientMailbox.request();
        minecraft.setScreen(new MailboxScreen(this));
    }

    private void buildTiles(ButtonStyleSheet styles) {
        var tiles = new ArrayList<Tile>(List.of(
                new Tile("quests", QUEST, () -> minecraft.setScreen(ClientPreferences.openDefault(this))),
                new Tile("inventory", BAG, this::openInventory),
                new Tile("advancements", ADVANCEMENTS, () ->
                        minecraft.setScreen(new AdvancementsScreen(minecraft.getConnection().getAdvancements()))),
                new Tile("journey", JOURNEY, () -> minecraft.setScreen(new JourneyScreen(this))),
                new Tile("notes", NOTES, () -> minecraft.setScreen(new GuideNotesScreen(this))),
                new Tile("anecdotes", ANECDOTES, () -> {
                    AnecdoteClientState.request();
                    minecraft.setScreen(new AnecdoteScreen(this));
                }),
                new Tile("rank", RANK, () -> minecraft.setScreen(new QuestRankScreen(this, faces))),
                new Tile("stats", STATS, () -> minecraft.setScreen(new StatsScreen(this, minecraft.player.getStats())))
        ));
        if (ClientQuestChat.supported(minecraft))
            tiles.add(new Tile("chat", CHAT, () -> minecraft.setScreen(new QuestChatScreen())));
        if (OptionalMapBridge.hasMap("xaeroworldmap"))
            tiles.add(new Tile("xaero", XAERO, () -> openMap("xaeroworldmap")));
        if (OptionalMapBridge.hasMap("journeymap"))
            tiles.add(new Tile("journeymap", JOURNEYMAP, () -> openMap("journeymap")));

        int gap = 8, available = drawerEnd() - drawerInset() - 8;
        int columns = available >= 166 ? 4 : available >= 110 ? 3 : 2;
        int cell = Math.min(64, (available - (columns - 1) * gap) / columns);
        if (cell < 20) return;
        int rows = (tiles.size() + columns - 1) / columns;
        int startY = bottom() + 9;
        int visible = Math.max(1, (gridEnd() - startY + gap - 3) / (cell + gap));
        tileScrollMax = Math.max(0, rows - visible);
        tileScroll = Math.clamp(tileScroll, 0, tileScrollMax);
        int startX = (left() + right() - columns * cell - (columns - 1) * gap) / 2;
        for (int i = tileScroll * columns; i < Math.min(tiles.size(), (tileScroll + visible) * columns); i++) {
            var tile = tiles.get(i);
            int y = startY + (i / columns - tileScroll) * (cell + gap);
            if (y + cell + 2 > gridEnd()) break;
            addRenderableWidget(new AdventureMenuButton(startX + (i % columns) * (cell + gap), y, cell,
                    text("tile_" + tile.id), tile.action, styles, "adventure-tile-" + tile.id,
                    AdventureMenuButton.Face.TILE, tile.icon));
        }
    }

    private void openInventory() {
        closeTo(parent != null ? parent : new InventoryScreen(minecraft.player));
    }

    private void openMap(String map) {
        OptionalMapBridge.openAfterClose(this, map, null);
        closeTo(null);
    }

    private record Tile(String id, AdventureMenuButton.Icon icon, Runnable action) {}

    @Override protected void renderContents(GuiGraphics g, int mouseX, int mouseY, float delta) {
        int x = left(), y = top(), w = right() - left(), h = bottom() - y;
        if (drawer) {
            renderDrawer(g, mouseX, mouseY);
            super.renderContents(g, mouseX, mouseY, delta);
            return;
        }
        JournalOverlayArt.panel(g, x, y, w, h);
        JournalOverlayArt.header(g, x + 5, y + 5, w - 10, 27);
        g.drawString(font, getTitle().copy().withStyle(ChatFormatting.BOLD), x + 15, y + 14,
                JournalOverlayArt.titleColor(), false);

        int card = profile == null ? 0 : profile.card();
        card(g, x + 11, y + 39, own ? w - 24 : split() - x - 18,
                own ? Math.max(1, h - 90) : Math.min(132, h - 100), card);
        int center = (x + split()) / 2;
        int size = Math.min(48, Math.max(24, h - 139));
        int avatarX = center - size / 2, avatarY = y + 49;
        JournalOverlayArt.slab(g, avatarX - 4, avatarY - 4, size + 8, size + 8, 4, JournalOverlayArt.panelColor());
        if (profile == null) faces.drawFace(g, target, avatarX, avatarY, size, 1);
        else AdventurePortrait.draw(g, faces, target, profile.appearance(), avatarX, avatarY, size);
        String nickname = profile == null ? "" : profile.nickname();
        int nameY = avatarY + size + 8;
        centered(g, Component.literal(nickname.isBlank() ? account : nickname).withStyle(ChatFormatting.BOLD),
                center, nameY, split() - x - 24, nickname.isBlank() ? 0xFFF6F7F8 : NICKNAME);
        if (!nickname.isBlank()) centered(g, Component.literal(account), center, nameY + 12,
                split() - x - 24, 0xFFE0E7EC);
        String note = ClientPreferences.get().questPlayerNotes.getOrDefault(target.toString(), "");
        if (!own && !note.isBlank()) centered(g, text("remark", note), center, nameY + 25, split() - x - 24, REMARK);
        if (!own) {
            int stageY = bottom() - 94;
            int leftWidth = split() - x - 20;
            metric(g, x + 11, stageY, leftWidth, 20, text("rank"),
                    profile == null ? "?" : Integer.toString(profile.rank()), 0);
            metric(g, x + 11, stageY + 24, leftWidth, 20, text("world_level"),
                    profile == null ? "?" : Integer.toString(profile.worldLevel()), 0);
            centered(g, text(online ? "online" : "offline"), center + 11, bottom() - 23,
                    leftWidth - 25, online ? NICKNAME : JournalOverlayArt.mutedText());
        }

        int rightX = detailsLeft(), rightW = detailsRight() - rightX;
        if (profile == null) {
            centered(g, text(supported(minecraft) ? "loading" : "unavailable"), rightX + rightW / 2, y + 81,
                    rightW, JournalOverlayArt.mutedText());
        } else if (own) {
            int signatureY = y + 47;
            g.drawString(font, text("signature").withStyle(ChatFormatting.BOLD), rightX, signatureY,
                    JournalOverlayArt.titleColor(), false);
            signature(g, rightX, signatureY(), rightW);
            int metricY = rankY();
            metric(g, rightX, metricY, rightW, 54, text("rank"), Integer.toString(profile.rank()), 0);
            String xp = profile.xp() + " / " + (profile.rank() == AdventureProgress.MAX_RANK
                    ? AdventureProgress.MAX_XP : AdventureProgress.threshold(profile.rank() + 1));
            g.drawString(font, text("xp"), rightX + 9, metricY + 21, JournalOverlayArt.mutedText(), false);
            g.drawString(font, xp, rightX + 9, metricY + 32, JournalOverlayArt.titleColor(), false);
            int high = AdventureProgress.threshold(profile.rank() + 1), low = AdventureProgress.threshold(profile.rank());
            float progress = profile.rank() == AdventureProgress.MAX_RANK ? 1
                    : Math.clamp((profile.xp() - low) / (float) (high - low), 0, 1);
            g.fill(rightX + 9, metricY + 44, rightX + rightW - 9, metricY + 48, JournalOverlayArt.headerColor());
            g.fill(rightX + 10, metricY + 45, rightX + 10 + Math.round((rightW - 20) * progress), metricY + 47,
                    JournalOverlayArt.accent());
            metric(g, rightX, worldY(), rightW, 28, text("world_level"), Integer.toString(profile.worldLevel()), 32);
            if (profile.nextStage() > 0) {
                Component gate = text(profile.nextStage() == AdventureProgress.MAX_STAGE ? "optional_stage" : "stage",
                        profile.nextStage(), AdventureProgress.gate(profile.nextStage()));
                int lineY = worldY() + 33;
                for (var line : font.split(gate, rightW)) {
                    if (lineY + font.lineHeight > bottom() - 44) break;
                    g.drawString(font, line, rightX, lineY, JournalOverlayArt.mutedText(), false);
                    lineY += 11;
                }
            }
            if (profile.units() > 0) {
                var units = text("units", profile.units());
                int gapWidth = rightW - rewardWidth() - 10;
                draw(g, units, rightX, bottom() - (font.width(units) <= gapWidth ? 28 : 49),
                        rightW, JournalOverlayArt.titleColor());
            }
        } else {
            JournalOverlayArt.header(g, rightX, y + 40, rightW, 20);
            g.drawString(font, text("signature").withStyle(ChatFormatting.BOLD), rightX + 8, y + 46,
                    JournalOverlayArt.titleColor(), false);
            signature(g, rightX + 8, signatureY(), rightW - 16);
            card(g, rightX, bottom() - 46, rightW, 21, card);
            g.drawString(font, text("card_" + card).withStyle(ChatFormatting.BOLD), rightX + 8, bottom() - 39,
                    0xFFF8F9FA, true);
        }
        if (!status.isBlank()) draw(g, text(status), left() + 38, bottom() - 21,
                own ? split() - left() - 40 : right() - left() - 53, JournalOverlayArt.titleColor());
        super.renderContents(g, mouseX, mouseY, delta);
    }

    private void renderDrawer(GuiGraphics g, int mx, int my) {
        int x = drawerInset(), end = drawerEnd(), w = end - x;
        int identityY = drawerIdentityY(), worldY = drawerWorldY();
        boolean compact = compactDrawer();
        int surface = JournalOverlayArt.titleColor(), muted = JournalOverlayArt.mutedText();
        g.fill(0, 0, right(), height, JournalOverlayArt.panelColor());
        g.fill(0, 0, left(), height, JournalOverlayArt.headerColor());
        g.fill(left() - 1, 0, left(), height, JournalOverlayArt.edgeColor());
        g.fill(right() - 1, 0, right(), height, JournalOverlayArt.edgeColor());
        int parchment = JournalOverlayArt.mix(0xFFF0E8D3, JournalOverlayArt.titleColor(), .45F);
        g.fillGradient(left(), bottom(), right() - 1, height, parchment,
                JournalOverlayArt.mix(parchment, JournalOverlayArt.accent(), .18F));
        g.fill(left(), bottom(), right() - 1, bottom() + 1, JournalOverlayArt.edgeColor());
        JournalOverlayArt.header(g, left() + 2, 2, right() - left() - 4, 24);
        draw(g, getTitle().copy().withStyle(ChatFormatting.BOLD), x, 10, right() - 58 - x, surface);

        card(g, x, identityY - 4, w, bottom() - identityY + 4, profile == null ? 0 : profile.card());
        int avatarSize = compact ? 12 : 24, avatarX = x + 5;
        if (profile == null) faces.drawFace(g, target, avatarX, identityY, avatarSize, 1);
        else AdventurePortrait.draw(g, faces, target, profile.appearance(), avatarX, identityY, avatarSize);
        String nickname = profile == null ? "" : profile.nickname();
        int nameX = avatarX + avatarSize + 5;
        int nameWidth = end - 5 - nameX;
        if (compact) {
            draw(g, Component.literal(nickname.isBlank() ? account : nickname).withStyle(ChatFormatting.BOLD),
                    nameX, identityY + 1, nameWidth, nickname.isBlank() ? JournalOverlayArt.TEXT : NICKNAME);
        } else {
            var name = Component.literal(nickname.isBlank() ? account : nickname).withStyle(ChatFormatting.BOLD);
            g.pose().pushPose();
            g.pose().translate(nameX, identityY, 0);
            g.pose().scale(1.25F, 1.25F, 1);
            draw(g, name, 0, 0, (int) (nameWidth / 1.25F), nickname.isBlank() ? JournalOverlayArt.TEXT : NICKNAME);
            g.pose().popPose();
        }
        Component signature = profile == null ? text(supported(minecraft) ? "loading" : "unavailable")
                : signatureText();
        int captionY = identityY + (compact ? 12 : 14);
        if (!nickname.isBlank() && !compact) {
            draw(g, Component.literal(account), nameX, captionY, nameWidth, JournalOverlayArt.TEXT);
            captionY += 11;
        }
        if (!compact) {
            draw(g, signaturePreview(signature), nameX, captionY, nameWidth, muted);
        }
        if (mx >= nameX && mx < end && my >= identityY && my < (compact ? captionY : captionY + font.lineHeight)) {
            var lines = new ArrayList<>(font.split(nickname.isBlank() ? Component.literal(account)
                    : Component.literal(nickname + "\n" + account), Math.max(70, w)));
            lines.addAll(font.split(signature, Math.max(70, w)));
            g.renderTooltip(font, lines, mx, my);
        }
        if (profile == null) return;

        int identityHeight = compact ? avatarSize : Math.max(avatarSize, captionY - identityY + font.lineHeight);
        int rankY = Math.max(identityY + identityHeight + 1, worldY - 28), rankHeight = worldY - rankY - 2;
        int high = AdventureProgress.threshold(profile.rank() + 1), low = AdventureProgress.threshold(profile.rank());
        float progress = profile.rank() == AdventureProgress.MAX_RANK ? 1
                : Math.clamp((profile.xp() - low) / (float) (high - low), 0, 1);
        String xp = profile.xp() + " / " + high;
        if (rankHeight >= 8) {
            int rank = profile.rank();
            var value = Component.literal(Integer.toString(rank)).withStyle(ChatFormatting.BOLD);
            int valueX = end - 10 - font.width(value), lineY = rankY + (rankHeight >= 23 ? 2 : 0);
            JournalOverlayArt.rounded(g, x + 3, rankY, w - 6, rankHeight, 5, JournalOverlayArt.CONTROL_PLATE);
            draw(g, text("rank").withStyle(ChatFormatting.BOLD), x + 10, lineY, valueX - x - 13, surface);
            g.drawString(font, value, valueX, lineY, surface, false);
            if (rankHeight >= 19) {
                draw(g, Component.literal(xp), x + 12, rankY + (rankHeight >= 23 ? 12 : 9), w - 24, muted);
            }
            if (rankHeight >= 21) {
                int barY = worldY - 4;
                g.fill(x + 12, barY, end - 12, barY + 1, JournalOverlayArt.headerColor());
                g.fill(x + 12, barY, x + 12 + Math.round((w - 24) * progress), barY + 1,
                        JournalOverlayArt.accent());
            }
            if (mx >= x && mx < end && my >= rankY && my < worldY - 2)
                g.renderTooltip(font, text("xp").append(" ").append(xp), mx, my);
        }
        int worldReserved = 23;
        var worldLabel = text("world_level");
        if (w < 110) worldLabel = text("world_short");
        metric(g, x + 3, worldY, w - 6, 24, worldLabel, Integer.toString(profile.worldLevel()), worldReserved);
        if (profile.units() > 0 || !status.isBlank()) {
            int footerInk = JournalOverlayArt.panelColor();
            draw(g, text(status.isBlank() ? "units" : status, profile.units()), x,
                    height - (profile.units() > 0 ? 43 : 14), w, footerInk);
        }
    }

    private void metric(GuiGraphics g, int x, int y, int w, int h, Component label, String value, int reserved) {
        JournalOverlayArt.rounded(g, x, y, w, h, 5, JournalOverlayArt.CONTROL_PLATE);
        int baseline = y + (h == 54 ? 8 : (h - font.lineHeight) / 2);
        var amount = Component.literal(value).withStyle(ChatFormatting.BOLD);
        int valueX = x + w - 9 - reserved - font.width(amount);
        draw(g, label.copy().withStyle(ChatFormatting.BOLD), x + 9, baseline, valueX - x - 16,
                JournalOverlayArt.titleColor());
        g.drawString(font, amount, valueX, baseline, JournalOverlayArt.titleColor(), false);
    }

    private java.util.List<net.minecraft.util.FormattedCharSequence> signatureLines(int width) {
        return font.split(signatureText(), Math.max(1, width - 7));
    }

    private Component signatureText() {
        return profile.signature().isBlank() ? text("no_signature") : QuestRichText.parse(profile.signature(), Style.EMPTY);
    }

    private static Component signaturePreview(Component signature) {
        var preview = Component.empty();
        signature.visit((style, part) -> {
            String inline = part.replaceAll("\\R|\\t", " ").replaceAll("\\p{Cc}", "");
            if (!inline.isEmpty()) preview.append(Component.literal(inline).setStyle(style));
            return java.util.Optional.empty();
        }, Style.EMPTY);
        return preview;
    }

    private void signature(GuiGraphics g, int x, int y, int w) {
        var lines = signatureLines(w);
        int visible = Math.max(1, signatureHeight() / 11);
        int end = Math.max(0, lines.size() - visible);
        signatureScroll = Math.clamp(signatureScroll, 0, end);
        for (int index = 0; index < Math.min(lines.size(), visible); index++)
            g.drawString(font, lines.get(signatureScroll + index), x, y + index * 11, JournalOverlayArt.mutedText(), false);
        if (end > 0) {
            int track = visible * 11;
            int thumb = Math.max(4, track * visible / lines.size());
            int thumbY = y + (track - thumb) * signatureScroll / end;
            g.fill(x + w - 2, y, x + w, y + track, JournalOverlayArt.edgeColor());
            g.fill(x + w - 2, thumbY, x + w, thumbY + thumb, JournalOverlayArt.titleColor());
        }
    }

    @Override public boolean mouseScrolled(double x, double y, double horizontal, double distance) {
        if (drawer && !inputBlocked() && x >= left() && x < right() && y >= bottom() && y < gridEnd()
                && tileScrollMax > 0 && distance != 0) {
            int next = Math.clamp(tileScroll + (distance > 0 ? -1 : 1), 0, tileScrollMax);
            if (next != tileScroll) {
                tileScroll = next;
                build();
            }
            return true;
        }
        if (!inputBlocked() && profile != null && x >= detailsLeft() && x < detailsRight()
                && y >= signatureY() && y < signatureY() + signatureHeight() && distance != 0) {
            int width = detailsRight() - detailsLeft() - (own ? 0 : 16);
            int max = Math.max(0, signatureLines(width).size() - Math.max(1, signatureHeight() / 11));
            if (max > 0) {
                signatureScroll = Math.clamp(signatureScroll + (distance > 0 ? -1 : 1), 0, max);
                return true;
            }
        }
        return super.mouseScrolled(x, y, horizontal, distance);
    }

    private void centered(GuiGraphics g, Component value, int x, int y, int w, int color) {
        draw(g, value, x - Math.min(font.width(value), w) / 2, y, w, color);
    }

    private void draw(GuiGraphics g, Component value, int x, int y, int w, int color) {
        if (w <= 0) return;
        if (font.width(value) <= w) g.drawString(font, value, x, y, color, true);
        else if (w >= font.width("...")) {
            var prefix = font.substrByWidth(value, w - font.width("..."));
            g.drawString(font, net.minecraft.locale.Language.getInstance().getVisualOrder(prefix), x, y, color, true);
            g.drawString(font, "...", x + font.width(prefix), y, color, true);
        }
    }

    private static void card(GuiGraphics g, int x, int y, int w, int h, int card) {
        int accent = card == 0 ? JournalOverlayArt.accent() : MATERIAL_COLORS[card];
        int shadow = card == 0 ? JournalOverlayArt.headerColor() : MATERIAL_SHADOWS[card];
        int surface = JournalOverlayArt.mix(JournalOverlayArt.panelColor(), shadow, .6F);
        JournalOverlayArt.slab(g, x, y, w, h, 5, surface);
        int speck = JournalOverlayArt.mix(surface, accent, .38F);
        for (int i = 0; i < 24; i++) {
            int px = x + 5 + Math.floorMod(i * 37 + card * 11, Math.max(1, w - 14));
            int py = y + 5 + Math.floorMod(i * 19 + 7, Math.max(1, h - 13));
            g.fill(px, py, px + (i % 3 == 0 ? 4 : 2), py + 2, speck);
        }
        g.fill(x + 5, y + h - 4, x + w - 5, y + h - 2, accent);
    }

    private enum Page { MENU, EDIT, NICKNAME, SIGNATURE, AVATAR, CARD, WORLD, ADJUST }

    private static final class Sheet extends AnimatedQuestScreen {
        private final AdventureProfileScreen owner;
        private final Page page;
        private final View original;
        private EditBox nicknameField;
        private SmoothTextBox signatureField;
        private String nickname, signature;
        private int card;
        private boolean full;

        Sheet(AdventureProfileScreen owner, Page page) {
            super(text(switch (page) {
                case MENU, EDIT -> "edit";
                case WORLD -> "world_level";
                case ADJUST -> "adjust";
                default -> page.name().toLowerCase(java.util.Locale.ROOT);
            }));
            this.owner = owner;
            this.page = page;
            original = owner.profile;
            nickname = original.nickname();
            signature = original.signature();
            card = original.card();
        }

        private int panelWidth() { return Math.min(full ? width - 12 : page == Page.MENU ? 198 : 372, width - 12); }
        private int panelHeight() {
            int preferred = switch (page) {
                case NICKNAME -> 114;
                case SIGNATURE, EDIT, WORLD -> 212;
                case MENU, ADJUST -> 188;
                case CARD, AVATAR -> 184;
            };
            return Math.min(full ? height - 12 : preferred, height - 12);
        }
        private int left() { return (width - panelWidth()) / 2; }
        private int top() { return (height - panelHeight()) / 2; }
        private int right() { return left() + panelWidth(); }
        private int bottom() { return top() + panelHeight(); }
        @Override public boolean isPauseScreen() { return false; }
        @Override protected boolean isModalScreen() { return true; }
        @Override protected boolean modalFadeOnly() { return true; }
        @Override protected Viewport popupBounds() { return viewport(left(), top(), right(), bottom()); }
        @Override protected void renderModalBackground(GuiGraphics g, float delta) { owner.render(g, -10000, -10000, delta); }
        @Override public void onClose() {
            closeTo(page == Page.ADJUST ? new Sheet(owner, Page.WORLD) : owner);
        }

        @Override protected void init() {
            readDraft();
            clearWidgets();
            nicknameField = null;
            signatureField = null;
            var styles = ButtonStyleSheet.load();
            int x = left(), y = top(), w = panelWidth();
            addRenderableWidget(new EditorIconButton(right() - 31, y + 6, text("close"), this::onClose,
                    styles, "adventure-sheet-close", "close").plated());
            if (page == Page.MENU) {
                Page[] modes = {Page.EDIT, Page.AVATAR, Page.CARD, Page.NICKNAME, Page.SIGNATURE};
                String[] icons = {"edit", "adventure_avatar", "overview", "bold", "adventure_signature"};
                for (int i = 0; i < modes.length; i++) {
                    var mode = modes[i];
                    addRenderableWidget(JournalOverlayArt.action(x + 17, y + 37 + i * 28, w - 34,
                            text(mode.name().toLowerCase(java.util.Locale.ROOT)),
                            () -> minecraft.setScreen(mode == Page.AVATAR ? new AdventureLookScreen(owner, this)
                                    : new Sheet(owner, mode)), styles, "adventure-" + mode, false, icons[i]));
                }
                return;
            }
            if (page == Page.WORLD) {
                int usable = w - 28;
                if (original.nextStage() > 0) {
                    var breakthrough = addRenderableWidget(JournalOverlayArt.action(x + 14, bottom() - 66, usable,
                            text("breakthrough"), () -> {
                                owner.request(AdventureProfileNetwork.BREAKTHROUGH, "", "", 0);
                                closeTo(owner);
                            }, styles, "adventure-breakthrough", true));
                    breakthrough.active = original.ready();
                }
                if (original.naturalLevel() >= 3) {
                    var adjust = addRenderableWidget(JournalOverlayArt.action(x + 14, bottom() - 36, usable,
                            text(original.worldLevel() < original.naturalLevel() ? "restore" : "lower"),
                            () -> minecraft.setScreen(new Sheet(owner, Page.ADJUST)), styles, "adventure-adjust", false, "edit"));
                    adjust.active = System.currentTimeMillis() >= original.adjustAfter();
                }
                return;
            }
            if (page == Page.NICKNAME || page == Page.EDIT) {
                nicknameField = addRenderableWidget(new EditBox(font, x + 14, y + 48, w - 28, 20, text("nickname")));
                nicknameField.setMaxLength(64);
                nicknameField.setValue(nickname);
                setInitialFocus(nicknameField);
            }
            if (page == Page.SIGNATURE || page == Page.EDIT) {
                int fieldY = y + (page == Page.EDIT ? 83 : 39);
                signatureField = addRenderableWidget(new SmoothTextBox(font, x + 14, fieldY, w - 28,
                        Math.max(21, bottom() - 50 - fieldY), text("signature"), text("no_signature")));
                signatureField.setCharacterLimit(600);
                signatureField.setValue(signature);
                if (page == Page.SIGNATURE) {
                    setInitialFocus(signatureField);
                    addRenderableWidget(new EditorIconButton(right() - 58, y + 6, text("fullscreen"), () -> {
                        full = !full;
                        init();
                    }, styles, "adventure-fullscreen", "expand").dark());
                }
            }
            if (page == Page.CARD) buildCards(styles);
            int actionWidth = (w - 34) / 2;
            addRenderableWidget(JournalOverlayArt.action(x + 14, bottom() - 36, actionWidth, text("cancel"),
                    this::onClose, styles, "adventure-cancel", false));
            var confirm = addRenderableWidget(JournalOverlayArt.action(right() - 14 - actionWidth, bottom() - 36,
                    actionWidth, text("confirm"), this::submit, styles, "adventure-confirm", true));
            if (nicknameField != null || signatureField != null) {
                Runnable update = () -> {
                    readDraft();
                    confirm.active = count(nickname) <= 32 && count(signature) <= 300;
                };
                if (nicknameField != null) nicknameField.setResponder(value -> update.run());
                if (signatureField != null) signatureField.setValueListener(value -> update.run());
                update.run();
            }
        }

        private void buildCards(ButtonStyleSheet styles) {
            int cols = 3;
            int cell = (panelWidth() - 28) / cols;
            for (int index = 0; index < AdventureProfiles.CARD_COUNT; index++) {
                final int option = index;
                int x = left() + 14 + (index % cols) * cell, y = top() + 39 + (index / cols) * 48;
                var label = text("card_" + option);
                var button = new StyledButton(x, y, cell - 4, 43, label, ignored -> {
                    card = option;
                }, styles, "adventure-option-" + option, "overlay-action") {
                    @Override protected void renderSurface(GuiGraphics g, ButtonStyle style, int background, int border) {
                        boolean selected = card == option;
                        JournalOverlayArt.slab(g, getX(), getY(), getWidth(), getHeight(), 4,
                                JournalOverlayArt.actionSurface(selected, isHoveredOrFocused(), pressed()));
                    }
                    @Override protected void renderContent(GuiGraphics g, ButtonStyle style, int color) {
                        card(g, getX() + 4, getY() + 4, getWidth() - 8, 23, option);
                        owner.centered(g, label, getX() + getWidth() / 2, getY() + 30,
                                getWidth() - 5, 0xFFFFFFFF);
                    }
                };
                addRenderableWidget(button);
            }
        }

        private void readDraft() {
            if (nicknameField != null) nickname = nicknameField.getValue();
            if (signatureField != null) signature = signatureField.getValue();
        }

        private static int count(String value) { return value.codePointCount(0, value.length()); }

        private void submit() {
            readDraft();
            if (count(nickname) > 32 || count(signature) > 300) return;
            if (page == Page.ADJUST)
                owner.request(AdventureProfileNetwork.ADJUST, "", "", original.worldLevel());
            else owner.request(AdventureProfileNetwork.EDIT, nickname, signature, card);
            closeTo(owner);
        }

        @Override protected void renderContents(GuiGraphics g, int mx, int my, float delta) {
            int x = left(), y = top(), w = panelWidth();
            JournalOverlayArt.panel(g, x, y, w, panelHeight());
            JournalOverlayArt.header(g, x + 5, y + 5, w - 10, 27);
            g.drawString(font, getTitle().copy().withStyle(ChatFormatting.BOLD), x + 14, y + 14,
                    JournalOverlayArt.titleColor(), false);
            if (nicknameField != null)
                g.drawString(font, text("nickname"), x + 14, y + 36, JournalOverlayArt.mutedText(), false);
            if (page == Page.EDIT)
                g.drawString(font, text("signature"), x + 14, y + 72, JournalOverlayArt.mutedText(), false);
            if (signatureField != null)
                g.drawString(font, count(signature) + " / 300", right() - 61, bottom() - 46,
                        count(signature) > 300 ? 0xFFFF8E83 : JournalOverlayArt.mutedText(), false);
            if (page == Page.WORLD) {
                int line = y + 40;
                line = body(g, text("world_rule", original.worldLevel(), original.naturalLevel()), line, 2);
                if (original.nextStage() != 0) {
                    int stage = original.nextStage();
                    line = body(g, text(stage == AdventureProgress.MAX_STAGE ? "optional_stage" : "stage",
                            stage, AdventureProgress.gate(stage)), line + 4, 2);
                    line = body(g, text("stage_quest", original.quest()), line + 2, 2);
                }
                if (original.naturalLevel() >= 3)
                    body(g, text(original.adjustAfter() > System.currentTimeMillis() ? "cooldown_active" : "cooldown_rule"),
                            line + 4, 2);
            } else if (page == Page.ADJUST) {
                int current = original.worldLevel();
                int after = current < original.naturalLevel() ? original.naturalLevel() : current - 1;
                owner.centered(g, text("current"), x + w / 4, y + 45, w / 2 - 10, JournalOverlayArt.mutedText());
                owner.centered(g, text("after"), x + w * 3 / 4, y + 45, w / 2 - 10, JournalOverlayArt.mutedText());
                g.pose().pushPose();
                g.pose().translate(x + w / 2F, y + 73, 0);
                g.pose().scale(2, 2, 1);
                owner.centered(g, Component.literal(Integer.toString(current)), -w / 8, 0, 24, 0xFFFFFFFF);
                owner.centered(g, Component.literal("\u2192"), 0, 0, 24, JournalOverlayArt.titleColor());
                owner.centered(g, Component.literal(Integer.toString(after)), w / 8, 0, 24, JournalOverlayArt.accent());
                g.pose().popPose();
                body(g, text("cooldown_rule"), y + 105, 3);
            }
            super.renderContents(g, mx, my, delta);
        }

        private int body(GuiGraphics g, Component value, int y, int limit) {
            var lines = font.split(value, panelWidth() - 28);
            for (int i = 0; i < Math.min(limit, lines.size()); i++) {
                g.drawString(font, lines.get(i), left() + 14, y, JournalOverlayArt.mutedText(), false);
                y += 11;
            }
            return y;
        }
    }
}
