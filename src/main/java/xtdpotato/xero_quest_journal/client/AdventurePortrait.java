package xtdpotato.xero_quest_journal.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import xtdpotato.xero_quest_journal.core.runtime.AdventureLooks;
import xtdpotato.xero_quest_journal.core.runtime.AdventureLooks.Appearance;

import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.UUID;

final class AdventurePortrait {
    private static final int SIZE = AdventureLooks.PHOTO_SIZE;
    private static final LinkedHashMap<String, ResourceLocation> PHOTOS = new LinkedHashMap<>(8, .75F, true);
    private static int sequence;

    private AdventurePortrait() {}

    static void draw(GuiGraphics g, ClientQuestPlayers faces, UUID id, Appearance look, int x, int y, int size) {
        var avatar = look.avatar();
        if (avatar.equals(AdventureLooks.PHOTO) && !look.photo().isEmpty()) {
            var texture = texture(look.photo());
            RenderSystem.enableBlend();
            g.blit(texture, x, y, size, size, 0F, 0F, SIZE, SIZE, SIZE, SIZE);
            RenderSystem.disableBlend();
        } else if (!avatar.isEmpty()) {
            icon(g, avatar, x, y, size);
        } else {
            faces.drawFace(g, id, x, y, size, 1);
        }
        if (!look.frame().isEmpty()) {
            int margin = Math.max(2, size / 10);
            int line = JournalOverlayArt.titleColor();
            g.renderOutline(x - 1, y - 1, size + 2, size + 2, JournalOverlayArt.edgeColor());
            for (int dx : new int[]{x - 2, x + size + 2 - margin}) {
                for (int dy : new int[]{y - 2, y + size + 2 - margin})
                    g.fill(dx, dy, dx + margin, dy + margin, line);
            }
            int badge = Math.max(8, size / 3);
            icon(g, look.frame(), x + size - badge + 2, y + size - badge + 2, badge);
        }
    }

    static void icon(GuiGraphics g, String icon, int x, int y, int size) {
        var id = ResourceLocation.tryParse(icon);
        if (id == null || !BuiltInRegistries.ITEM.containsKey(id)) return;
        g.pose().pushPose();
        try {
            g.pose().translate(x, y, 0);
            g.pose().scale(size / 16F, size / 16F, 1);
            g.renderItem(new ItemStack(BuiltInRegistries.ITEM.get(id)), 0, 0);
        } finally {
            g.pose().popPose();
        }
    }

    private static ResourceLocation texture(String photo) {
        var existing = PHOTOS.get(photo);
        if (existing != null) return existing;
        var textures = Minecraft.getInstance().getTextureManager();
        if (PHOTOS.size() >= 8) textures.release(PHOTOS.pollFirstEntry().getValue());
        var pixels = Base64.getDecoder().decode(photo);
        var image = new NativeImage(SIZE, SIZE, false);
        for (int y = 0; y < SIZE; y++) {
            for (int x = 0; x < SIZE; x++) {
                int i = (y * SIZE + x) * 3;
                image.setPixelRGBA(x, y, 0xFF000000 | (pixels[i + 2] & 255) << 16 | (pixels[i + 1] & 255) << 8
                        | (pixels[i] & 255));
            }
        }
        var key = ResourceLocation.fromNamespaceAndPath("xero_quest_journal", "photo/" + sequence++);
        textures.register(key, new DynamicTexture(image));
        PHOTOS.put(photo, key);
        return key;
    }

    static String crop(NativeImage frame) {
        int side = Math.max(SIZE, Math.min(frame.getWidth(), frame.getHeight()) * 64 / 100);
        int left = (frame.getWidth() - side) / 2;
        int top = (frame.getHeight() - side) / 2;
        byte[] rgb = new byte[SIZE * SIZE * 3];
        for (int y = 0; y < SIZE; y++) {
            for (int x = 0; x < SIZE; x++) {
                int index = (y * SIZE + x) * 3;
                int red = 0, green = 0, blue = 0;
                for (int yy = 0; yy < 3; yy++) {
                    for (int xx = 0; xx < 3; xx++) {
                        int px = Math.clamp(left + (x * 3 + xx) * side / (SIZE * 3), 0, frame.getWidth() - 1);
                        int py = Math.clamp(top + (y * 3 + yy) * side / (SIZE * 3), 0, frame.getHeight() - 1);
                        int color = frame.getPixelRGBA(px, py);
                        red += color & 255;
                        green += color >> 8 & 255;
                        blue += color >> 16 & 255;
                    }
                }
                rgb[index] = (byte) (red / 9);
                rgb[index + 1] = (byte) (green / 9);
                rgb[index + 2] = (byte) (blue / 9);
            }
        }
        return Base64.getEncoder().encodeToString(rgb);
    }
}
