package xtdpotato.xero_quest_journal.client;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;

import java.util.List;

final class PhotoIcons {
    static final int SIZE = 16;
    private static final List<String> CAMERA_ICONS = List.of(
            "camera", "lens", "pose", "face", "move", "reset", "hide", "plus",
            "minus", "close", "stand", "think", "hips", "neutral", "wink", "confident");
    private static final ResourceLocation ATLAS = texture("camera_icons");
    private static final ResourceLocation FRAME = texture("frame");
    private static final ResourceLocation LOCK = texture("lock");

    private PhotoIcons() {}

    private static ResourceLocation texture(String name) {
        return ResourceLocation.fromNamespaceAndPath("xero_quest_journal", "textures/gui/photo/" + name + ".png");
    }

    static boolean draw(GuiGraphics g, String name, int x, int y, int size, int color) {
        if (!name.startsWith("photo_")) return false;
        String icon = name.substring(6);
        int index = CAMERA_ICONS.indexOf(icon);
        ResourceLocation image;
        int u = 0, v = 0, extent = SIZE;
        if (index >= 0) {
            image = ATLAS;
            u = index % 4 * SIZE;
            v = index / 4 * SIZE;
            extent = 64;
        } else if (icon.equals("frame")) image = FRAME;
        else if (icon.equals("lock")) image = LOCK;
        else return false;

        g.setColor((color >>> 16 & 255) / 255F, (color >>> 8 & 255) / 255F,
                (color & 255) / 255F, (color >>> 24) / 255F);
        RenderSystem.enableBlend();
        g.blit(image, x, y, size, size, u, v, SIZE, SIZE, extent, extent);
        RenderSystem.disableBlend();
        g.setColor(1, 1, 1, 1);
        return true;
    }
}
