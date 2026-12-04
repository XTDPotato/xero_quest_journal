package xtdpotato.xero_quest_journal;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import xtdpotato.xero_quest_journal.core.QuestCommand;
import xtdpotato.xero_quest_journal.core.QuestConfig;
import xtdpotato.xero_quest_journal.core.io.QuestRepository;
import xtdpotato.xero_quest_journal.core.io.QuestBooks;
import xtdpotato.xero_quest_journal.core.network.QuestNetwork;
import xtdpotato.xero_quest_journal.platform.PlatformServices;
import xtdpotato.xero_quest_journal.platform.neoforge.NeoForgePlatform;

@Mod(XeroQuestJournal.MOD_ID)
public final class XeroQuestJournalNeoForge {
    public XeroQuestJournalNeoForge(IEventBus modBus) {
        PlatformServices.install(new NeoForgePlatform());
        xtdpotato.xero_quest_journal.core.runtime.QuestSceneBlocks.register(modBus);
        QuestBooks.enable();
        QuestRankSelector.register();
        QuestConfig.ensureDefaults();
        QuestRepository.reload();
        modBus.addListener(QuestNetwork::register);
        NeoForge.EVENT_BUS.addListener(this::registerCommands);
        NeoForge.EVENT_BUS.addListener(this::startQuestBook);
        NeoForge.EVENT_BUS.addListener(this::profileDisplayName);
    }

    private void registerCommands(RegisterCommandsEvent event) {
        QuestCommand.register(event.getDispatcher());
    }

    private void startQuestBook(ServerStartedEvent event) {
        QuestBooks.worldStarted(event.getServer());
    }

    private void profileDisplayName(net.neoforged.neoforge.event.entity.player.PlayerEvent.NameFormat event) {
        if (!(event.getEntity() instanceof net.minecraft.server.level.ServerPlayer player)) return;
        String nickname = xtdpotato.xero_quest_journal.core.runtime.AdventureProfiles.get(player.server)
                .nickname(player.getUUID());
        if (!nickname.isBlank()) event.setDisplayname(net.minecraft.network.chat.Component.literal(nickname)
                .withStyle(net.minecraft.ChatFormatting.GREEN));
    }
}
