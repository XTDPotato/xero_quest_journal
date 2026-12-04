package xtdpotato.xero_quest_journal.core.runtime;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.protocol.game.ClientboundSetTimePacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.commands.TimeCommand;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.level.GameRules;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.FinalizeSpawnEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.MobSpawnEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import xtdpotato.xero_quest_journal.XeroQuestJournal;
import xtdpotato.xero_quest_journal.core.network.AdventureTimeNetwork.State;
import xtdpotato.xero_quest_journal.core.network.AdventureTimeNetwork;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

import static xtdpotato.xero_quest_journal.core.network.AdventureTimeNetwork.*;

@EventBusSubscriber(modid = XeroQuestJournal.MOD_ID)
public final class AdventureTime {
    private static final String COMMAND = "/xero_quest time ";
    private static final long VOTE_NANOS = 20_000_000_000L;
    private static final long CAMERA_NANOS = 1_000_000_000L;
    private static final long UPDATE_NANOS = 100_000_000L;
    private static final float ACCELERATED_RATE = 120;
    private static final Map<MinecraftServer, Session> sessions = new ConcurrentHashMap<>();
    private static final Map<MinecraftServer, Long> cooldowns = new ConcurrentHashMap<>();
    private static final AtomicInteger lastId = new AtomicInteger();

    private AdventureTime() {}

    public static LiteralArgumentBuilder<CommandSourceStack> command() {
        return Commands.literal("time").requires(source -> source.getEntity() instanceof ServerPlayer)
                .then(Commands.literal("request").then(Commands.argument("target", LongArgumentType.longArg())
                        .executes(ctx -> request(ctx.getSource().getPlayerOrException(), LongArgumentType.getLong(ctx, "target")))))
                .then(Commands.literal("vote").then(Commands.argument("id", IntegerArgumentType.integer(1))
                        .then(Commands.literal("yes").executes(ctx -> vote(ctx.getSource().getPlayerOrException(),
                                IntegerArgumentType.getInteger(ctx, "id"), true)))
                        .then(Commands.literal("no").executes(ctx -> vote(ctx.getSource().getPlayerOrException(),
                                IntegerArgumentType.getInteger(ctx, "id"), false)))))
                .then(Commands.literal("cancel").then(Commands.argument("id", IntegerArgumentType.integer(1))
                        .executes(ctx -> cancel(ctx.getSource().getPlayerOrException(), IntegerArgumentType.getInteger(ctx, "id")))))
                .then(Commands.literal("status").executes(ctx -> {
                    sendStatus(ctx.getSource().getPlayerOrException());
                    return 1;
                }));
    }

    private static int request(ServerPlayer player, long target) {
        var server = player.server;
        var rates = server.tickRateManager();
        long current = server.overworld().getDayTime();
        long now = System.nanoTime();
        if (sessions.containsKey(server)) {
            sendStatus(player);
            return 0;
        }
        if (target <= current || target - current <= 0 || target - current > LIMIT || rates.isFrozen()
                || rates.isSprinting() || now < cooldowns.getOrDefault(server, Long.MIN_VALUE)) {
            unavailable(player, target);
            return 0;
        }
        Session session = new Session(player, target, now);
        sessions.put(server, session);
        if (session.voters.size() > 1) {
            for (ServerPlayer voter : server.getPlayerList().getPlayers()) {
                if (voter == player) continue;
                voter.sendSystemMessage(label("invite", session.name, clock(target)).append(" ")
                        .append(voteLink(session.id, true)).append("  ").append(voteLink(session.id, false)));
            }
        }
        resolveVote(server, session, now);
        return 1;
    }

    private static Component voteLink(int id, boolean approve) {
        String answer = approve ? "yes" : "no";
        return label(answer).withStyle(style -> style.withColor(approve ? ChatFormatting.GREEN : ChatFormatting.RED)
                .withUnderlined(true).withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, COMMAND + "vote " + id + " " + answer)));
    }

    private static int vote(ServerPlayer player, int id, boolean approve) {
        var session = sessions.get(player.server);
        long now = System.nanoTime();
        if (session == null || session.id != id || session.phase != VOTE || now >= session.deadline
                || !session.voters.contains(player.getUUID()) || session.ballots.putIfAbsent(player.getUUID(), approve) != null) return 0;
        resolveVote(player.server, session, now);
        return 1;
    }

    private static int cancel(ServerPlayer player, int id) {
        var session = sessions.get(player.server);
        if (session == null || session.id != id || !session.owner.equals(player.getUUID())) return 0;
        finish(player.server, session, INTERRUPTED);
        return 1;
    }

    private static void resolveVote(MinecraftServer server, Session session, long now) {
        int yes = session.yes();
        int count = session.voters.size();
        if (yes > count / 2) {
            var rates = server.tickRateManager();
            long current = server.overworld().getDayTime();
            if (rates.isFrozen() || rates.isSprinting() || current >= session.target) {
                finish(server, session, UNAVAILABLE);
                return;
            }
            session.phase = RUNNING;
            session.startedAt = now;
            session.startDay = current;
            session.duration = 3_000_000_000L + (session.target - current) * 190_000L;
            session.originalRate = rates.tickrate();
            session.controlsRate = canAccelerateGameTicks(server);
            if (session.controlsRate) {
                session.appliedRate = Math.max(ACCELERATED_RATE, session.originalRate);
                rates.setTickRate(session.appliedRate);
            }
        } else if (now >= session.deadline || session.ballots.size() == count) {
            finish(server, session, yes * 2 == count ? TIED : REJECTED);
            return;
        }
        broadcast(server, session, now);
    }

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post event) {
        tick(event.getServer());
    }

    public static void tick(MinecraftServer server) {
        var session = sessions.get(server);
        if (session == null) return;
        long now = System.nanoTime();
        if (session.phase == VOTE && now >= session.deadline) {
            resolveVote(server, session, now);
            return;
        }
        if (session.phase == RUNNING) {
            var rates = server.tickRateManager();
            if (rates.isFrozen() || rates.isSprinting() || session.controlsRate && rates.tickrate() != session.appliedRate) {
                finish(server, session, INTERRUPTED);
                return;
            }
            if (session.controlsRate && !canAccelerateGameTicks(server)) {
                restoreRate(server, session);
                session.controlsRate = false;
            }
            long current = server.overworld().getDayTime();
            double progress = Math.clamp((now - session.startedAt - CAMERA_NANOS) / (double) session.duration, 0, 1);
            long step = session.startDay + Math.round((session.target - session.startDay) * progress);
            if (step > current) TimeCommand.addTime(server.createCommandSourceStack().withSuppressedOutput(), (int) (step - current));
            if (step >= session.target || current >= session.target) {
                finish(server, session, FINISHED);
                return;
            }
        }
        if (now >= session.nextUpdate) broadcast(server, session, now);
    }

    @SubscribeEvent
    public static void damage(LivingDamageEvent.Post event) {
        if (event.getNewDamage() > 0 && event.getEntity() instanceof ServerPlayer player) interruptOwner(player);
    }

    @SubscribeEvent
    public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) interruptOwner(player);
    }

    @SubscribeEvent
    public static void travel(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) interruptOwner(player);
    }

    @SubscribeEvent
    public static void stopping(ServerStoppingEvent event) {
        stop(event.getServer());
    }

    public static void stop(MinecraftServer server) {
        var session = sessions.remove(server);
        if (session != null) restoreRate(server, session);
        cooldowns.remove(server);
    }

    @SubscribeEvent
    public static void spawnPosition(MobSpawnEvent.PositionCheck event) {
        if (blockedSpawn(event, event.getSpawnType())) event.setResult(MobSpawnEvent.PositionCheck.Result.FAIL);
    }

    @SubscribeEvent
    public static void finalizeSpawn(FinalizeSpawnEvent event) {
        if (blockedSpawn(event, event.getSpawnType())) event.setSpawnCancelled(true);
    }

    private static boolean blockedSpawn(MobSpawnEvent event, MobSpawnType reason) {
        return blocksSpawn(event.getEntity(), event.getLevel().getLevel(), reason,
                event.getX(), event.getY(), event.getZ());
    }

    public static boolean blocksSpawn(net.minecraft.world.entity.Entity mob, net.minecraft.server.level.ServerLevel world,
                                      MobSpawnType reason, double x, double y, double z) {
        if (!(mob instanceof Enemy) || reason == MobSpawnType.COMMAND
                || reason == MobSpawnType.SPAWN_EGG || reason == MobSpawnType.DISPENSER) return false;
        var session = sessions.get(world.getServer());
        if (session == null || session.phase != RUNNING) return false;
        for (var player : world.players()) {
            if (!player.isSpectator() && player.distanceToSqr(x, y, z) <= 128 * 128) return true;
        }
        return false;
    }

    public static void interruptOwner(ServerPlayer player) {
        var session = sessions.get(player.server);
        if (session != null && session.owner.equals(player.getUUID())) finish(player.server, session, INTERRUPTED);
    }

    private static boolean canAccelerateGameTicks(MinecraftServer server) {
        return !server.isDedicatedServer() && !server.isPublished() && server.getPlayerList().getPlayerCount() == 1;
    }

    private static void restoreRate(MinecraftServer server, Session session) {
        if (session.controlsRate && server.tickRateManager().tickrate() == session.appliedRate)
            server.tickRateManager().setTickRate(session.originalRate);
    }

    private static void finish(MinecraftServer server, Session session, int outcome) {
        restoreRate(server, session);
        sessions.remove(server);
        long now = System.nanoTime();
        cooldowns.put(server, now + 3_000_000_000L);
        session.phase = outcome;
        broadcast(server, session, now);
        String key = switch (outcome) {
            case TIED -> "tied";
            case FINISHED -> "finished";
            case REJECTED -> "rejected";
            case UNAVAILABLE -> "unavailable";
            default -> "interrupted";
        };
        for (var player : server.getPlayerList().getPlayers()) player.sendSystemMessage(label(key));
    }

    private static void sendStatus(ServerPlayer player) {
        var session = sessions.get(player.server);
        if (session != null) AdventureTimeNetwork.send(player, session.state(player, System.nanoTime()));
        else AdventureTimeNetwork.send(player, new State(0, IDLE, "", player.server.overworld().getDayTime(),
                0, 0, 0, 0, 0, false, false));
    }

    private static void unavailable(ServerPlayer player, long target) {
        AdventureTimeNetwork.send(player, new State(0, UNAVAILABLE, "", player.server.overworld().getDayTime(),
                target, 0, 0, 0, 0, false, false));
        player.sendSystemMessage(label("unavailable"));
    }

    private static void broadcast(MinecraftServer server, Session session, long now) {
        session.nextUpdate = now + UPDATE_NANOS;
        for (var player : server.getPlayerList().getPlayers()) {
            if (session.phase == RUNNING || session.phase == FINISHED || session.phase == INTERRUPTED) {
                var level = player.serverLevel();
                player.connection.send(new ClientboundSetTimePacket(level.getGameTime(), level.getDayTime(),
                        level.getGameRules().getBoolean(GameRules.RULE_DAYLIGHT)));
            }
            AdventureTimeNetwork.send(player, session.state(player, now));
        }
    }

    public static String clock(long ticks) {
        int minutes = (int) ((Math.floorMod(ticks, DAY) + 6000L) * 60 / 1000 % 1440);
        return String.format(java.util.Locale.ROOT, "%02d:%02d", minutes / 60, minutes % 60);
    }

    public static MutableComponent label(String key, Object... args) {
        return Component.translatable("screen.xero_quest_journal.time." + key, args);
    }

    private static final class Session {
        final int id = lastId.incrementAndGet();
        final UUID owner;
        final String name;
        final long target;
        final long deadline;
        final Set<UUID> voters = new HashSet<>();
        final Map<UUID, Boolean> ballots = new HashMap<>();
        volatile int phase = VOTE;
        boolean controlsRate;
        long startDay, startedAt, duration, nextUpdate;
        float originalRate, appliedRate;

        Session(ServerPlayer player, long target, long now) {
            owner = player.getUUID();
            name = player.getGameProfile().getName();
            this.target = target;
            deadline = now + VOTE_NANOS;
            for (var voter : player.server.getPlayerList().getPlayers()) voters.add(voter.getUUID());
            ballots.put(owner, true);
        }

        int yes() {
            int count = 0;
            for (boolean approve : ballots.values()) if (approve) count++;
            return count;
        }

        State state(ServerPlayer player, long now) {
            int yes = yes();
            return new State(id, phase, name, player.server.overworld().getDayTime(), target, yes, ballots.size() - yes,
                    voters.size(), (int) Math.max(0, (deadline - now + 999_999_999L) / 1_000_000_000L),
                    owner.equals(player.getUUID()), phase == VOTE && voters.contains(player.getUUID())
                    && !ballots.containsKey(player.getUUID()));
        }
    }
}
