package xtdpotato.xero_quest_journal.client;

import com.mojang.blaze3d.font.GlyphInfo;
import com.mojang.blaze3d.font.SheetGlyphInfo;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.font.glyphs.BakedGlyph;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.util.tinyfd.TinyFileDialogs;
import xtdpotato.xero_quest_journal.core.QuestConfig;
import xtdpotato.xero_quest_journal.core.io.QuestChatEmoteFiles;
import xtdpotato.xero_quest_journal.core.network.QuestChatEmoteNetwork;
import xtdpotato.xero_quest_journal.core.network.QuestClientInbox;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

import static xtdpotato.xero_quest_journal.client.QuestChatScreen.label;
import static xtdpotato.xero_quest_journal.core.io.QuestChatEmoteFiles.SIDE;

public final class ClientChatEmotes {
    private static final int FIRST = 0xF000, GLYPH_LIMIT = 1024;
    private static final int SOURCE_BYTES = 32 * 1024 * 1024;
    private static final long RETRY = 3_000_000_000L;
    static final String GROUP = "custom";
    private static final HashMap<String, Character> glyphIds = new HashMap<>();
    private static final List<CustomGlyph> glyphs = new ArrayList<>();
    private static final LinkedHashMap<String, ResourceLocation> textures = new LinkedHashMap<>(64, .75F, true);
    private static final LinkedHashSet<String> checkedDisk = new LinkedHashSet<>();
    private static final LinkedHashSet<String> wanted = new LinkedHashSet<>();
    private static final LinkedHashMap<String, Long> pendingDownloads = new LinkedHashMap<>();
    private static final LinkedHashMap<String, Long> pendingUploads = new LinkedHashMap<>();
    private static final LinkedHashSet<String> availableOnServer = new LinkedHashSet<>();
    private static ClientPacketListener connection;
    private static long nextDownload;
    private static boolean importing;

    private ClientChatEmotes() {}

    private static Path directory() { return QuestConfig.root().resolve("chat_emotes"); }

    static boolean supported() {
        var listener = Minecraft.getInstance().getConnection();
        return listener != null && listener.hasChannel(QuestChatEmoteNetwork.Request.TYPE.id())
                && listener.hasChannel(QuestChatEmoteNetwork.Reply.TYPE.id());
    }

    static void tick(Minecraft game) {
        if (connection != game.getConnection()) {
            connection = game.getConnection();
            while (QuestClientInbox.takeChatEmote() != null) {}
            wanted.clear();
            pendingDownloads.clear();
            pendingUploads.clear();
            availableOnServer.clear();
            nextDownload = 0;
        }
        boolean changed = false;
        QuestChatEmoteNetwork.Reply reply;
        while ((reply = QuestClientInbox.takeChatEmote()) != null) {
            if (!QuestChatEmoteFiles.validId(reply.id())) continue;
            if (reply.data().length != 0) {
                if (pendingDownloads.remove(reply.id()) == null || !QuestChatEmoteFiles.validData(reply.id(), reply.data()))
                    continue;
                availableOnServer.add(reply.id());
                try {
                    cache(reply.id(), reply.data());
                    changed = true;
                } catch (IOException failure) {
                    XeroTips.show(label("emote_save_failed"));
                }
            } else if (pendingUploads.remove(reply.id()) != null && !reply.available()) {
                XeroTips.show(label("emote_upload_failed"));
            } else if (reply.available()) {
                availableOnServer.add(reply.id());
            }
        }
        if (changed) {
            if (game.screen instanceof QuestChatScreen chat) chat.layoutTranscript();
            QuestChatHud.refreshEmotes();
        }
        long now = System.nanoTime();
        pendingUploads.values().removeIf(time -> now - time >= RETRY);
        pendingDownloads.values().removeIf(time -> now - time >= RETRY);
        if (supported() && !wanted.isEmpty() && now >= nextDownload) {
            nextDownload = now + 55_000_000L;
            String id = wanted.removeFirst();
            pendingDownloads.put(id, now);
            while (pendingDownloads.size() > 512) pendingDownloads.pollFirstEntry();
            PacketDistributor.sendToServer(new QuestChatEmoteNetwork.Request(id, new byte[0]));
        }
    }

    static char glyph(String id) {
        if (!QuestChatEmoteFiles.validId(id)) return 0;
        Character existing = glyphIds.get(id);
        if (existing != null) return existing;
        if (glyphs.size() >= GLYPH_LIMIT) return 0;
        if (checkedDisk.add(id)) {
            while (checkedDisk.size() > 2048) checkedDisk.removeFirst();
            try {
                byte[] bytes = QuestChatEmoteFiles.read(directory(), id);
                if (bytes.length != 0) return register(id, bytes);
            } catch (IOException ignored) {
            }
        }
        if (!pendingDownloads.containsKey(id) && wanted.size() < 512) wanted.add(id);
        return 0;
    }

    static String id(char glyph) {
        var data = dynamicGlyph(glyph);
        return data == null ? null : data.id;
    }

    static boolean draw(GuiGraphics graphics, String id, int x, int y, int side, float opacity) {
        var manager = Minecraft.getInstance().getTextureManager();
        var texture = textures.get(id);
        if (texture == null) {
            var data = dynamicGlyph(glyph(id));
            if (data == null) return false;
            try {
                texture = manager.register("xero_chat_emote", new DynamicTexture(NativeImage.read(data.data)));
            } catch (IOException invalid) {
                return false;
            }
            textures.put(id, texture);
            if (textures.size() > 128) manager.release(textures.pollFirstEntry().getValue());
        }
        VanillaChatEmoteArt.beginBlend(graphics);
        graphics.setColor(1, 1, 1, opacity);
        graphics.blit(texture, x, y, side, side, 0, 0, SIDE, SIDE, SIDE, SIDE);
        VanillaChatEmoteArt.endBlend(graphics);
        return true;
    }

    public static CustomGlyph dynamicGlyph(int codePoint) {
        int index = codePoint - FIRST;
        return index < 0 || index >= glyphs.size() ? null : glyphs.get(index);
    }

    private static char register(String id, byte[] data) {
        Character existing = glyphIds.get(id);
        if (existing != null) return existing;
        if (glyphs.size() >= GLYPH_LIMIT) return 0;
        char next = (char) (FIRST + glyphs.size());
        glyphs.add(new CustomGlyph(id, data));
        glyphIds.put(id, next);
        return next;
    }

    private static void cache(String id, byte[] data) throws IOException {
        register(id, data);
        QuestChatEmoteFiles.write(directory(), id, data);
    }

    static boolean prepareSend(String text) {
        List<String> references = QuestChatEmoteFiles.references(text);
        if (references.isEmpty()) return true;
        if (!supported()) return false;
        boolean ready = true;
        for (String id : references) {
            if (availableOnServer.contains(id)) continue;
            ready = false;
            if (!pendingUploads.containsKey(id) && pendingUploads.size() < 8) {
                char symbol = glyph(id);
                var art = dynamicGlyph(symbol);
                if (art != null) upload(id, art.data);
            }
        }
        return ready;
    }

    private static void upload(String id, byte[] data) {
        if (!supported() || availableOnServer.contains(id) || pendingUploads.containsKey(id)
                || pendingUploads.size() >= 8) return;
        pendingUploads.put(id, System.nanoTime());
        PacketDistributor.sendToServer(new QuestChatEmoteNetwork.Request(id, data));
    }

    static void choosePng() {
        if (importing) return;
        String file;
        try (var stack = MemoryStack.stackPush()) {
            file = TinyFileDialogs.tinyfd_openFileDialog(label("import_emote").getString(), "",
                    stack.pointers(stack.UTF8("*.png")), "PNG", false);
        }
        if (file != null) importPng(Path.of(file));
    }

    static void importPng(Path file) {
        if (importing) return;
        importing = true;
        CompletableFuture.supplyAsync(() -> {
            try {
                byte[] bytes = normalize(file);
                QuestChatEmoteFiles.write(directory(), QuestChatEmoteFiles.id(bytes), bytes);
                return bytes;
            } catch (IOException | RuntimeException invalid) {
                return null;
            }
        }).thenAccept(bytes -> Minecraft.getInstance().execute(() -> {
            importing = false;
            if (bytes == null) {
                XeroTips.show(label("emote_invalid_png"));
                return;
            }
            String id = QuestChatEmoteFiles.id(bytes);
            if (register(id, bytes) == 0 || !saveCustom(id)) {
                XeroTips.show(label("emote_save_failed"));
                return;
            }
            upload(id, bytes);
        }));
    }

    private static byte[] normalize(Path file) throws IOException {
        byte[] bytes;
        try (var source = Files.newInputStream(file)) {
            bytes = source.readNBytes(SOURCE_BYTES + 1);
        }
        if (bytes.length > SOURCE_BYTES || !QuestChatEmoteFiles.png(bytes, 32768, 32_000_000L))
            throw new IOException("Invalid source PNG");
        try (var image = NativeImage.read(bytes); var result = new NativeImage(SIDE, SIDE, true)) {
            float scale = SIDE / (float) Math.max(image.getWidth(), image.getHeight());
            int width = Math.max(1, Math.round(image.getWidth() * scale));
            int height = Math.max(1, Math.round(image.getHeight() * scale));
            int x = (SIDE - width) / 2, y = (SIDE - height) / 2;
            for (int iy = 0; iy < height; iy++) {
                for (int ix = 0; ix < width; ix++) {
                    int sx = (int) ((ix + .5) * image.getWidth() / width);
                    int sy = (int) ((iy + .5) * image.getHeight() / height);
                    result.setPixelRGBA(x + ix, y + iy, image.getPixelRGBA(sx, sy));
                }
            }
            return result.asByteArray();
        }
    }

    static boolean saveCustom(String id) {
        return QuestChatEmotes.addPreference("chatCustomEmotes", ClientPreferences.get().chatCustomEmotes,
                id, GLYPH_LIMIT);
    }

    public record CustomGlyph(String id, byte[] data) implements GlyphInfo {
        @Override public float getAdvance() { return 10; }

        @Override public BakedGlyph bake(Function<SheetGlyphInfo, BakedGlyph> stitch) {
            try (var image = NativeImage.read(data)) {
                return stitch.apply(new SheetGlyphInfo() {
                    @Override public int getPixelWidth() { return image.getWidth(); }
                    @Override public int getPixelHeight() { return image.getHeight(); }
                    @Override public float getOversample() { return SIDE / 9F; }
                    @Override public boolean isColored() { return true; }
                    @Override public void upload(int x, int y) { image.upload(0, x, y, false); }
                });
            } catch (IOException | RuntimeException failure) {
                return net.minecraft.client.gui.font.glyphs.SpecialGlyphs.MISSING.bake(stitch);
            }
        }
    }
}
