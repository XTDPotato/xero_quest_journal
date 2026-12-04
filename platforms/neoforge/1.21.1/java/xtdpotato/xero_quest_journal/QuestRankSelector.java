package xtdpotato.xero_quest_journal;

import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import net.minecraft.advancements.critereon.MinMaxBounds;
import net.minecraft.commands.arguments.selector.options.EntitySelectorOptions;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import xtdpotato.xero_quest_journal.core.runtime.QuestRankData;

final class QuestRankSelector {
    private static final SimpleCommandExceptionType INVALID = new SimpleCommandExceptionType(
            Component.translatable("argument.xero_quest_journal.quest_rank.invalid"));

    private QuestRankSelector() {}

    static void register() {
        EntitySelectorOptions.bootStrap();
        EntitySelectorOptions.register("quest_rank", parser -> {
            var reader = parser.getReader();
            int start = reader.getCursor();
            String value = reader.readUnquotedString();
            boolean last = value.equals("n");
            MinMaxBounds.Ints range;
            if (last) {
                range = MinMaxBounds.Ints.ANY;
            } else {
                reader.setCursor(start);
                range = MinMaxBounds.Ints.fromReader(reader);
                if (range.min().orElse(1) < 1 || range.max().orElse(1) < 1) {
                    reader.setCursor(start);
                    throw INVALID.createWithContext(reader);
                }
            }
            parser.addPredicate(entity -> {
                if (!(entity instanceof ServerPlayer player)) return false;
                var data = QuestRankData.get(player.server);
                int rank = data.rank(player.getUUID());
                return rank > 0 && (last ? rank == data.standings().size() : range.matches(rank));
            });
        }, parser -> true, Component.translatable("argument.xero_quest_journal.quest_rank.description"));
    }
}
