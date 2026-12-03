package xtdpotato.xero_quest_journal.core.network;

import com.google.gson.Gson;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import xtdpotato.xero_quest_journal.XeroQuestJournal;
import xtdpotato.xero_quest_journal.core.io.QuestBooks;
import xtdpotato.xero_quest_journal.core.io.QuestGenerator;
import xtdpotato.xero_quest_journal.core.mailbox.MailboxRuntime;
import xtdpotato.xero_quest_journal.core.model.QuestDefinition;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

public final class QuestBookNetwork {
    public static final int LIST = 0, PREVIEW = 1, CREATE = 2, RENAME = 3, DELETE = 4, WORLD = 5, SERVER = 6;
    public static final int OPEN = 7;
    private static final int CHUNK_SIZE = 180_000;
    private static final Gson GSON = new Gson();
    private static final Map<ServerPlayer, String> sentBook = new WeakHashMap<>();

    public record Library(String active, String created, List<QuestBooks.Book> books, List<String> removable) {}
    public record Preview(List<QuestDefinition> tasks, Map<String, String> membership) {}

    private QuestBookNetwork() {}

    public static boolean canManage(ServerPlayer player) {
        return QuestGenerationNetwork.allowed(player)
                && player.getPersistentData().getBoolean(MailboxRuntime.EDIT_MODE_KEY);
    }

    static void register(PayloadRegistrar registrar) {
        var optional = registrar.optional();
        optional.playToServer(Request.TYPE, Request.CODEC, QuestBookNetwork::handle);
        optional.playToClient(Reply.TYPE, Reply.CODEC,
                (payload, context) -> xtdpotato.xero_quest_journal.client.QuestBookScreen.receive(payload));
        optional.playToClient(Active.TYPE, Active.CODEC, (payload, context) -> QuestClientInbox.accept(payload));
    }

    private static void handle(Request request, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player)) return;
        if (request.action() == OPEN) {
            if (!QuestBooks.activeId().equals(sentBook.get(player))) push(player);
            return;
        }
        if (!canManage(player)) {
            reply(request, context, "permission", "");
            return;
        }
        try {
            String selected = request.id();
            String created = "";
            if (request.action() >= CREATE && QuestGenerator.running()) {
                reply(request, context, "busy", "");
                return;
            }
            switch (request.action()) {
                case LIST -> {}
                case PREVIEW -> {
                    var scan = QuestBooks.preview(selected);
                    if (!scan.problems().isEmpty()) {
                        reply(request, context, "invalid_book", "");
                        return;
                    }
                    var names = new java.util.HashMap<String, String>();
                    for (var group : scan.groups()) names.put(group.id(), group.name());
                    var membership = new java.util.HashMap<String, String>();
                    scan.membership().forEach((id, group) -> membership.put(id, names.getOrDefault(group, "")));
                    reply(request, context, "preview", GSON.toJson(new Preview(
                            scan.quests().stream().map(QuestDefinition::display).toList(), membership)));
                    return;
                }
                case CREATE -> created = QuestBooks.create(request.name());
                case RENAME -> QuestBooks.rename(selected, request.name());
                case DELETE -> {
                    if (!QuestBooks.canDelete(selected)) {
                        reply(request, context, "protected_book", "");
                        return;
                    }
                    QuestBooks.delete(selected);
                }
                case WORLD, SERVER -> {
                    if (!QuestBooks.select(player.server, selected, request.action() == SERVER, request.push())) {
                        reply(request, context, "invalid_book", "");
                        return;
                    }
                    for (ServerPlayer target : player.server.getPlayerList().getPlayers()) {
                        if (target == player || request.push()) push(target);
                    }
                    reply(request, context, "selected", "");
                    return;
                }
                default -> throw new IllegalArgumentException("Unknown quest book action");
            }
            var books = QuestBooks.list();
            reply(request, context, "library", GSON.toJson(new Library(QuestBooks.activeId(), created, books,
                    books.stream().map(QuestBooks.Book::id).filter(QuestBooks::canDelete).toList())));
        } catch (Exception failure) {
            XeroQuestJournal.LOGGER.warn("Quest book operation {} failed", request.action(), failure);
            reply(request, context, "failed", "");
        }
    }

    public static void joined(ServerPlayer player) {
        if (QuestBooks.enabled() && QuestBooks.push()) push(player);
    }

    static boolean allowsBackgroundSync(ServerPlayer player) {
        return !QuestBooks.enabled() || QuestBooks.push()
                || QuestBooks.activeId().equals(sentBook.get(player))
                || !GuideNoteNetwork.hasChannel(player, Active.TYPE);
    }

    static boolean readyForBookAction(ServerPlayer player) {
        if (!QuestBooks.enabled() || !GuideNoteNetwork.hasChannel(player, Active.TYPE)
                || QuestBooks.activeId().equals(sentBook.get(player))) return true;
        push(player);
        return false;
    }

    private static void push(ServerPlayer player) {
        if (!GuideNoteNetwork.hasChannel(player, QuestNetwork.CatalogPayload.TYPE)) return;
        try {
            syncActive(player, true, true);
            QuestNetwork.pushQuestBook(player);
        } catch (RuntimeException failure) {
            XeroQuestJournal.LOGGER.warn("Could not synchronize quest book with {}", player.getGameProfile().getName(),
                    failure);
        }
    }

    static void syncActive(ServerPlayer player, boolean sendAnecdotes, boolean force) {
        if (!QuestBooks.enabled()) return;
        String book = QuestBooks.activeId();
        if (book.equals(sentBook.put(player, book)) && !force) return;
        if (GuideNoteNetwork.hasChannel(player, Active.TYPE))
            PacketDistributor.sendToPlayer(player, new Active(book));
        if (sendAnecdotes || QuestBooks.push()) AnecdoteNetwork.sendSnapshot(player);
    }

    private static void reply(Request request, IPayloadContext context, String status, String data) {
        if (data.length() > QuestCatalog.MAX_CATALOG_CHARACTERS) {
            reply(request, context, "too_large", "");
            return;
        }
        var chunks = new ArrayList<String>();
        for (int start = 0; start < data.length();) {
            int end = Math.min(data.length(), start + CHUNK_SIZE);
            if (end < data.length() && Character.isHighSurrogate(data.charAt(end - 1))) end--;
            chunks.add(data.substring(start, end));
            start = end;
        }
        if (chunks.isEmpty()) chunks.add("");
        for (int index = 0; index < chunks.size(); index++) {
            context.reply(new Reply(request.sequence(), status, index, chunks.size(), chunks.get(index)));
        }
    }

    private static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> type(String id) {
        return new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(XeroQuestJournal.MOD_ID, id));
    }

    public record Request(long sequence, int action, String id, String name, boolean push)
            implements CustomPacketPayload {
        public static final Type<Request> TYPE = QuestBookNetwork.type("quest_book_request");
        public static final StreamCodec<RegistryFriendlyByteBuf, Request> CODEC = new StreamCodec<>() {
            @Override public Request decode(RegistryFriendlyByteBuf buffer) {
                return new Request(buffer.readLong(), buffer.readUnsignedByte(), buffer.readUtf(48),
                        buffer.readUtf(64), buffer.readBoolean());
            }
            @Override public void encode(RegistryFriendlyByteBuf buffer, Request value) {
                buffer.writeLong(value.sequence());
                buffer.writeByte(value.action());
                buffer.writeUtf(value.id(), 48);
                buffer.writeUtf(value.name(), 64);
                buffer.writeBoolean(value.push());
            }
        };
        @Override public Type<Request> type() { return TYPE; }
    }

    public record Reply(long sequence, String status, int index, int count, String data)
            implements CustomPacketPayload {
        public static final Type<Reply> TYPE = QuestBookNetwork.type("quest_book_reply");
        public static final StreamCodec<RegistryFriendlyByteBuf, Reply> CODEC = new StreamCodec<>() {
            @Override public Reply decode(RegistryFriendlyByteBuf buffer) {
                return new Reply(buffer.readLong(), buffer.readUtf(24), buffer.readVarInt(), buffer.readVarInt(),
                        buffer.readUtf(CHUNK_SIZE));
            }
            @Override public void encode(RegistryFriendlyByteBuf buffer, Reply value) {
                buffer.writeLong(value.sequence());
                buffer.writeUtf(value.status(), 24);
                buffer.writeVarInt(value.index());
                buffer.writeVarInt(value.count());
                buffer.writeUtf(value.data(), CHUNK_SIZE);
            }
        };
        @Override public Type<Reply> type() { return TYPE; }
    }

    public record Active(String id) implements CustomPacketPayload {
        public static final Type<Active> TYPE = QuestBookNetwork.type("quest_book_active");
        public static final StreamCodec<RegistryFriendlyByteBuf, Active> CODEC = new StreamCodec<>() {
            @Override public Active decode(RegistryFriendlyByteBuf buffer) {
                return new Active(buffer.readUtf(48));
            }
            @Override public void encode(RegistryFriendlyByteBuf buffer, Active value) {
                buffer.writeUtf(value.id(), 48);
            }
        };
        @Override public Type<Active> type() { return TYPE; }
    }
}
