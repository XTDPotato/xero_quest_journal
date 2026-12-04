package xtdpotato.xero_quest_journal.client;

import com.mojang.authlib.GameProfile;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.PlayerFaceRenderer;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.world.level.block.entity.SkullBlockEntity;
import net.neoforged.neoforge.network.PacketDistributor;
import xtdpotato.xero_quest_journal.core.network.QuestClientInbox;
import xtdpotato.xero_quest_journal.core.network.QuestPlayerNetwork;
import xtdpotato.xero_quest_journal.core.network.QuestPlayerNetwork.Player;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

final class ClientQuestPlayers {
    private static long nextToken;
    private long token, nextPoll;
    private long revision = -1;
    private String quest = "";
    private List<Player> players = List.of();
    private Map<String, List<Player>> tracked = Map.of();
    private boolean loaded;
    private final Map<UUID, CompletableFuture<Optional<GameProfile>>> profiles = new HashMap<>();

    static boolean supported(Minecraft game) {
        return game != null && game.getConnection() != null
                && game.getConnection().hasChannel(QuestPlayerNetwork.Request.TYPE.id())
                && game.getConnection().hasChannel(QuestPlayerNetwork.State.TYPE.id());
    }

    void poll(Minecraft game, String selectedQuest) {
        if (!supported(game)) return;
        long catalog = ClientQuestProgress.catalogRevision();
        if (catalog != revision || !quest.equals(selectedQuest)) {
            if (catalog != revision) tracked = Map.of();
            revision = catalog;
            quest = selectedQuest;
            token = 0;
            players = List.of();
            loaded = false;
            nextPoll = 0;
        }
        var state = QuestClientInbox.takeQuestPlayers();
        if (state != null && state.token() == token) {
            players = state.hasQuest() ? state.players() : List.of();
            Map<String, List<Player>> targets = new HashMap<>();
            for (var player : state.players())
                for (String id : player.tracked())
                    targets.computeIfAbsent(id, ignored -> new ArrayList<>()).add(player);
            tracked = targets;
            loaded = true;
        }
        long now = System.nanoTime();
        if (catalog < 0 || now < nextPoll) return;
        nextPoll = now + 1_500_000_000L;
        PacketDistributor.sendToServer(new QuestPlayerNetwork.Request(token = ++nextToken, catalog, quest));
    }

    boolean loaded() { return loaded; }
    List<Player> players() { return players; }
    List<Player> tracked(String id) { return tracked.getOrDefault(id, List.of()); }

    void drawFace(GuiGraphics graphics, Player player, int x, int y, int size, float opacity) {
        drawFace(graphics, player.id(), x, y, size, opacity);
    }

    void drawFace(GuiGraphics graphics, UUID id, int x, int y, int size, float opacity) {
        var game = Minecraft.getInstance();
        var connection = game.getConnection();
        var info = connection == null ? null : connection.getPlayerInfo(id);
        var skin = DefaultPlayerSkin.get(id);
        if (info != null) {
            skin = info.getSkin();
        } else if (id.version() == 4) {
            var profile = profiles.computeIfAbsent(id,
                    key -> SkullBlockEntity.fetchGameProfile(key).exceptionally(failure -> Optional.empty()));
            var resolved = profile.getNow(Optional.empty());
            if (resolved.isPresent()) skin = game.getSkinManager().getInsecureSkin(resolved.get());
        }
        graphics.setColor(1, 1, 1, opacity);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        try {
            PlayerFaceRenderer.draw(graphics, skin.texture(), x, y, size, true, false);
        } finally {
            RenderSystem.disableBlend();
            graphics.setColor(1, 1, 1, 1);
        }
    }
}
