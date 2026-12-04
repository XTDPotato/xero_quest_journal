package xtdpotato.xero_quest_journal.core.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;
import xtdpotato.xero_quest_journal.XeroQuestJournal;
import xtdpotato.xero_quest_journal.core.QuestConfig;
import xtdpotato.xero_quest_journal.core.io.QuestChatEmoteFiles;

import javax.imageio.ImageIO;
import javax.imageio.stream.MemoryCacheImageInputStream;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.WeakHashMap;

public final class QuestChatEmoteNetwork {
    private static final int MAX_ASSETS = 4096;
    private static final WeakHashMap<ServerPlayer, long[]> LIMITS = new WeakHashMap<>();

    private QuestChatEmoteNetwork() {}

    static void register(PayloadRegistrar registrar) {
        registrar.playToServer(Request.TYPE, Request.CODEC, QuestChatEmoteNetwork::handle);
        registrar.playToClient(Reply.TYPE, Reply.CODEC, (reply, context) -> QuestClientInbox.accept(reply));
    }

    private static Path directory() { return QuestConfig.root().resolve("chat_history/emotes"); }

    static boolean available(String text) {
        for (String id : QuestChatEmoteFiles.references(text))
            if (!Files.isRegularFile(directory().resolve(id + ".png"))) return false;
        return true;
    }

    static boolean availableId(String id) {
        return QuestChatEmoteCatalog.BUILT_IN_IDS.contains(id)
                || QuestChatEmoteFiles.validId(id) && Files.isRegularFile(directory().resolve(id + ".png"));
    }

    private static void handle(Request request, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player) || !GuideNoteNetwork.hasChannel(player, Reply.TYPE)
                || !QuestChatEmoteFiles.validId(request.id)) return;
        long now = System.nanoTime();
        long[] rate = LIMITS.computeIfAbsent(player, ignored -> new long[3]);
        boolean upload = request.data.length != 0;
        if (now - rate[0] >= 1_000_000_000L) {
            rate[0] = now;
            rate[1] = rate[2] = 0;
        }
        if (upload ? ++rate[1] > 8 : ++rate[2] > 24) return;
        try {
            byte[] existing = QuestChatEmoteFiles.read(directory(), request.id);
            if (upload && existing.length == 0) {
                if (!validUpload(request)) {
                    context.reply(new Reply(request.id, false, new byte[0]));
                    return;
                }
                QuestChatEmoteFiles.write(directory(), request.id, request.data);
                existing = request.data;
            }
            context.reply(new Reply(request.id, existing.length != 0, upload ? new byte[0] : existing));
        } catch (IOException | RuntimeException failure) {
            context.reply(new Reply(request.id, false, new byte[0]));
        }
    }

    private static boolean validUpload(Request request) throws IOException {
        if (!QuestChatEmoteFiles.validData(request.id, request.data)) return false;
        if (Files.isDirectory(directory())) {
            try (var files = Files.list(directory())) {
                if (files.filter(path -> path.getFileName().toString().endsWith(".png")).limit(MAX_ASSETS).count()
                        >= MAX_ASSETS) return false;
            }
        }
        try (var stream = new MemoryCacheImageInputStream(new ByteArrayInputStream(request.data))) {
            var readers = ImageIO.getImageReadersByFormatName("PNG");
            if (!readers.hasNext()) return false;
            var reader = readers.next();
            try {
                reader.setInput(stream, true, true);
                var image = reader.read(0);
                if (image == null) return false;
                image.flush();
                return true;
            } finally {
                reader.dispose();
            }
        }
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(XeroQuestJournal.MOD_ID, path);
    }

    public record Request(String id, byte[] data) implements CustomPacketPayload {
        public static final Type<Request> TYPE = new Type<>(QuestChatEmoteNetwork.id("chat_emote_request"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Request> CODEC = StreamCodec.of((buf, request) -> {
            buf.writeUtf(request.id, 64);
            buf.writeByteArray(request.data);
        }, buf -> new Request(buf.readUtf(64), buf.readByteArray(QuestChatEmoteFiles.MAX_BYTES)));
        @Override public Type<Request> type() { return TYPE; }
    }

    public record Reply(String id, boolean available, byte[] data) implements CustomPacketPayload {
        public static final Type<Reply> TYPE = new Type<>(QuestChatEmoteNetwork.id("chat_emote_reply"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Reply> CODEC = StreamCodec.of((buf, reply) -> {
            buf.writeUtf(reply.id, 64);
            buf.writeBoolean(reply.available);
            buf.writeByteArray(reply.data);
        }, buf -> new Reply(buf.readUtf(64), buf.readBoolean(), buf.readByteArray(QuestChatEmoteFiles.MAX_BYTES)));
        @Override public Type<Reply> type() { return TYPE; }
    }
}
