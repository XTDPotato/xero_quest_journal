package xtdpotato.xero_quest_journal.core;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.commands.arguments.ResourceLocationArgument;
import net.minecraft.network.chat.Component;
import xtdpotato.xero_quest_journal.core.io.QuestRepository;
import xtdpotato.xero_quest_journal.core.runtime.AdventureProfiles;
import xtdpotato.xero_quest_journal.core.runtime.AdventureLooks;
import xtdpotato.xero_quest_journal.core.runtime.AdventureProgress;
import xtdpotato.xero_quest_journal.core.runtime.QuestRewards;

final class AdventureCommands {
    private AdventureCommands() {}

    static LiteralArgumentBuilder<CommandSourceStack> create() {
        return Commands.literal("adventure")
                .then(looks("avatar", false))
                .then(looks("frame", true))
                .then(Commands.literal("redeem").executes(context ->
                        AdventureProfiles.get(context.getSource().getServer())
                                .redeem(context.getSource().getPlayerOrException()) ? 1 : 0))
                .then(Commands.literal("xp").requires(source -> source.hasPermission(2))
                        .then(change("add", Integer.MAX_VALUE))
                        .then(change("set", AdventureProgress.MAX_XP)))
                .then(change("rank", AdventureProgress.MAX_RANK).requires(source -> source.hasPermission(2)))
                .then(Commands.literal("bind").requires(source -> source.hasPermission(2))
                        .then(Commands.argument("stage", IntegerArgumentType.integer(1, AdventureProgress.MAX_STAGE))
                                .then(Commands.argument("quest", StringArgumentType.word()).executes(context -> {
                                    String quest = StringArgumentType.getString(context, "quest");
                                    if (quest.length() > 256 || QuestRepository.find(quest) == null) {
                                        context.getSource().sendFailure(Component.translatable("screen.xero_quest_journal.profile.missing_quest"));
                                        return 0;
                                    }
                                    var data = AdventureProfiles.get(context.getSource().getServer());
                                    data.bind(IntegerArgumentType.getInteger(context, "stage"), quest);
                                    for (var player : context.getSource().getServer().getPlayerList().getPlayers())
                                        data.refresh(player, false);
                                    return changed(context.getSource(), 1);
                                }))))
                .then(Commands.literal("overflow").requires(source -> source.hasPermission(2))
                        .then(Commands.argument("table", StringArgumentType.word()).executes(context -> {
                            String key = StringArgumentType.getString(context, "table");
                            var table = QuestRewards.lootTable(key);
                            if (table == null || table.entries().stream().noneMatch(entry -> entry.enabled()
                                    && entry.weight() > 0 && entry.type().equals("item"))) {
                                context.getSource().sendFailure(Component.translatable("screen.xero_quest_journal.profile.redeem_failed"));
                                return 0;
                            }
                            AdventureProfiles.get(context.getSource().getServer()).setOverflowTable(key);
                            return changed(context.getSource(), 1);
                        })));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> looks(String name, boolean frame) {
        return Commands.literal(name).requires(source -> source.hasPermission(2))
                .then(Commands.literal("add").then(Commands.argument("id", StringArgumentType.word())
                        .then(Commands.argument("icon", ResourceLocationArgument.id())
                                .then(Commands.argument("name", StringArgumentType.string())
                                        .executes(ctx -> addLook(ctx, frame, false))
                                        .then(Commands.argument("unlocked", BoolArgumentType.bool())
                                                .executes(ctx -> addLook(ctx, frame, BoolArgumentType.getBool(ctx, "unlocked"))))))))
                .then(changeAccess("unlock", frame, true))
                .then(changeAccess("lock", frame, false));
    }

    private static int addLook(com.mojang.brigadier.context.CommandContext<CommandSourceStack> ctx, boolean frame,
                               boolean unlocked) {
        var source = ctx.getSource();
        var looks = AdventureProfiles.get(source.getServer()).looks();
        var entry = new AdventureLooks.Entry(StringArgumentType.getString(ctx, "id"), frame,
                StringArgumentType.getString(ctx, "name"), ResourceLocationArgument.getId(ctx, "icon").toString(),
                "", looks.choices(new java.util.UUID(0, 0)).size(), unlocked);
        return looks.put(entry, true) ? changed(source, 1) : lookFailed(source);
    }

    private static LiteralArgumentBuilder<CommandSourceStack> changeAccess(String operation, boolean frame,
                                                                            boolean unlocked) {
        return Commands.literal(operation).then(Commands.argument("players", EntityArgument.players())
                .then(Commands.argument("id", StringArgumentType.word()).suggests((ctx, builder) -> {
                    AdventureProfiles.get(ctx.getSource().getServer()).looks().choices(new java.util.UUID(0, 0))
                            .stream().map(AdventureLooks.Choice::entry).filter(entry -> entry.frame() == frame)
                            .map(AdventureLooks.Entry::id).filter(id -> id.startsWith(builder.getRemaining()))
                            .forEach(builder::suggest);
                    return builder.buildFuture();
                }).executes(ctx -> {
                    var source = ctx.getSource();
                    var looks = AdventureProfiles.get(source.getServer()).looks();
                    String id = StringArgumentType.getString(ctx, "id");
                    var entry = looks.entry(id);
                    if (entry == null || entry.frame() != frame) return lookFailed(source);
                    var players = EntityArgument.getPlayers(ctx, "players");
                    for (var player : players) looks.access(player.getUUID(), id, unlocked);
                    return changed(source, players.size());
                })));
    }

    private static int lookFailed(CommandSourceStack source) {
        source.sendFailure(Component.translatable("screen.xero_quest_journal.profile.look_failed"));
        return 0;
    }

    private static LiteralArgumentBuilder<CommandSourceStack> change(String operation, int max) {
        return Commands.literal(operation).then(Commands.argument("players", EntityArgument.players())
                .then(Commands.argument("value", IntegerArgumentType.integer(operation.equals("set") ? 0 : 1, max))
                        .executes(context -> {
                            var players = EntityArgument.getPlayers(context, "players");
                            int value = IntegerArgumentType.getInteger(context, "value");
                            var profiles = AdventureProfiles.get(context.getSource().getServer());
                            for (var player : players) {
                                switch (operation) {
                                    case "add" -> profiles.addXp(player, value);
                                    case "set" -> profiles.setXp(player, value);
                                    case "rank" -> profiles.setRank(player, value);
                                    default -> throw new IllegalArgumentException(operation);
                                }
                            }
                            return changed(context.getSource(), players.size());
                        })));
    }

    private static int changed(CommandSourceStack source, int count) {
        source.sendSuccess(() -> Component.translatable("screen.xero_quest_journal.profile.command_updated", count), true);
        return count;
    }
}
