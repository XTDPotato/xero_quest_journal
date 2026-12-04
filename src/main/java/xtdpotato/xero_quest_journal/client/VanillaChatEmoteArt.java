package xtdpotato.xero_quest_journal.client;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;

import java.util.List;
import java.util.Map;

final class VanillaChatEmoteArt {
    private record Part(int u, int v, int w, int h, int x, int y) {}
    private record Portrait(ResourceLocation texture, int w, int h, List<Part> parts,
                            float centerX, float centerY, int span) {
        void draw(GuiGraphics g) {
            for (var p : parts) {
                g.blit(texture, p.x, p.y, p.w, p.h, p.u, p.v, p.w, p.h, w, h);
            }
        }
    }

    private static final Map<String, Portrait> FACES = Map.ofEntries(
            Map.entry("slime", mob("slime/slime", 64, 32, p(3, 19, 6, 6, -3, -3),
                    p(34, 2, 2, 2, -3, -2), p(34, 6, 2, 2, 1, -2), p(33, 9, 1, 1, 0, 1),
                    p(8, 8, 8, 8, -4, -4))),
            Map.entry("magma_cube", mob("slime/magmacube", 64, 32, p(8, 8, 8, 2, -4, -4),
                    p(32, 18, 8, 1, -4, -2), p(32, 27, 8, 1, -4, -1), p(8, 12, 8, 4, -4, 0))),
            Map.entry("frog", mob("frog/temperate_frog", 48, 48, p(9, 22, 7, 3, -3, -1),
                    p(3, 3, 3, 2, -4, -3), p(3, 8, 3, 2, 1, -3))),
            Map.entry("tadpole", mob("tadpole/tadpole", 16, 16, p(3, 3, 3, 2, -1, -1))),
            Map.entry("turtle", face("turtle/big_sea_turtle", 128, 64, 9, 6, 6, 5)),
            Map.entry("allay", face("allay/allay", 32, 32, 5, 5, 5, 5)),
            Map.entry("creeper", cube("creeper/creeper", 64, 32)),
            Map.entry("zombie", cube("zombie/zombie", 64, 64)),
            Map.entry("skeleton", cube("skeleton/skeleton", 64, 32)),
            Map.entry("spider", face("spider/spider", 64, 32, 40, 12, 8, 8)),
            Map.entry("witch", mob("witch", 64, 128, p(8, 8, 8, 10, -4, -3),
                    p(10, 74, 10, 2, -5, -5), p(7, 83, 7, 4, -3, -9), p(4, 91, 4, 4, -1, -12))),
            Map.entry("warden", face("warden/warden", 128, 128, 10, 42, 16, 16)),
            Map.entry("fox", mob("fox/fox", 48, 32, p(7, 11, 8, 6, -4, -3),
                    p(9, 2, 2, 2, -4, -5), p(16, 2, 2, 2, 2, -5), p(9, 21, 4, 2, -2, 1))),
            Map.entry("wolf", mob("wolf/wolf", 64, 32, p(4, 4, 6, 6, -3, -3),
                    p(17, 15, 2, 2, -3, -5), p(17, 15, 2, 2, 1, -5), p(4, 14, 3, 3, -1, 0))),
            Map.entry("rabbit", mob("rabbit/brown", 64, 32, p(37, 5, 5, 4, -2, -1),
                    p(53, 1, 2, 5, -2, -6), p(59, 1, 2, 5, 1, -6), p(33, 10, 1, 1, 0, 0))),
            Map.entry("horse", horse("horse/horse_brown")),
            Map.entry("donkey", horse("horse/donkey")),
            Map.entry("axolotl", mob("axolotl/axolotl_lucy", 64, 64, p(0, 40, 3, 7, -7, -4),
                    p(11, 40, 3, 7, 4, -4), p(3, 37, 8, 3, -4, -5), p(5, 6, 8, 5, -4, -2))),
            Map.entry("squid", face("squid/squid", 64, 32, 12, 12, 12, 16)),
            Map.entry("glow_squid", face("squid/glow_squid", 64, 32, 12, 12, 12, 16)),
            Map.entry("dolphin", mob("dolphin", 64, 64, p(6, 6, 8, 7, -4, -4), p(4, 17, 2, 2, -1, 1))),
            Map.entry("salmon", face("fish/salmon", 32, 32, 8, 8, 8, 5)),
            Map.entry("bee", mob("bee/bee", 64, 64, p(10, 10, 7, 7, -3, -3),
                    p(5, 3, 1, 2, -2, -5), p(5, 6, 1, 2, 2, -5))),
            Map.entry("pig", mob("pig/pig", 64, 32, p(8, 8, 8, 8, -4, -4), p(17, 17, 4, 3, -2, 0))),
            Map.entry("chicken", mob("chicken", 64, 32, p(3, 3, 4, 6, -2, -4),
                    p(16, 2, 4, 2, -2, -2), p(16, 6, 2, 2, -1, 0))),
            Map.entry("cow", mob("cow/cow", 64, 32, p(23, 1, 1, 3, -5, -5), p(23, 1, 1, 3, 4, -5),
                    p(6, 6, 8, 8, -4, -4))),
            Map.entry("sheep", mob("sheep/sheep", 64, 32, p(8, 8, 6, 6, -3, -3))),
            Map.entry("cat", cat("cat/tabby")),
            Map.entry("ocelot", cat("cat/ocelot")),
            Map.entry("panda", mob("panda/panda", 64, 64, p(53, 26, 5, 4, -8, -8), p(53, 26, 5, 4, 3, -8),
                    p(9, 15, 13, 10, -6, -5), p(47, 18, 7, 5, -3, 0))),
            Map.entry("parrot", mob("parrot/parrot_red_blue", 32, 32, p(4, 4, 2, 3, -1, -2),
                    p(12, 8, 1, 2, 0, -1), p(2, 22, 4, 5, -2, -6))),
            Map.entry("sniffer", mob("sniffer/sniffer", 192, 192, p(19, 26, 13, 18, -6, -8),
                    p(19, 66, 13, 12, -6, -1))),
            Map.entry("enderman", cube("enderman/enderman", 64, 32)),
            Map.entry("piglin", mob("piglin/piglin", 64, 64, p(43, 10, 4, 5, -8, -4), p(55, 10, 4, 5, 4, -4),
                    p(8, 8, 10, 8, -5, -4), p(32, 2, 4, 4, -2, 0), p(3, 5, 1, 2, 2, 2),
                    p(3, 1, 1, 2, -3, 2))),
            Map.entry("ghast", face("ghast/ghast", 64, 32, 16, 16, 16, 16)),
            Map.entry("blaze", cube("blaze", 64, 32)),
            Map.entry("wither", mob("wither/wither", 64, 64, p(38, 6, 6, 6, -10, 0),
                    p(38, 6, 6, 6, 4, 0), p(8, 8, 8, 8, -4, -4))),
            Map.entry("snow", cube("snow_golem", 64, 64)),
            Map.entry("polar_bear", mob("bear/polarbear", 128, 64, p(27, 1, 2, 2, -4, -5),
                    p(27, 1, 2, 2, 3, -5), p(7, 7, 7, 7, -3, -4), p(3, 47, 5, 3, -2, 0))),
            Map.entry("goat", mob("goat/goat", 64, 64, p(14, 57, 2, 7, -3, -9),
                    p(14, 57, 2, 7, 1, -9), p(3, 62, 3, 2, -5, -4), p(3, 62, 3, 2, 2, -4),
                    p(44, 56, 5, 7, -2, -3))),
            Map.entry("stray", cube("skeleton/stray", 64, 32)));

    private static final Portrait ENDERMAN_EYES = cube("enderman/enderman_eyes", 64, 32);
    private static final Portrait SPIDER_EYES = face("spider_eyes", 64, 32, 40, 12, 8, 8);
    private static final Portrait STRAY_HOOD = face("skeleton/stray_overlay", 64, 32, 8, 8, 8, 8);
    private static final Portrait ANGRY_BEE = face("bee/bee_angry", 64, 64, 10, 10, 7, 7);
    private static final Portrait ANGRY_WOLF = face("wolf/wolf_angry", 64, 32, 4, 4, 6, 6);
    private static final Portrait SHOOTING_GHAST = face("ghast/ghast_shooting", 64, 32, 16, 16, 16, 16);
    private static final ResourceLocation HEART = ResourceLocation.withDefaultNamespace("textures/particle/heart.png");
    private static final ResourceLocation ANGER = ResourceLocation.withDefaultNamespace("textures/particle/angry.png");
    private static final ResourceLocation SPARK = ResourceLocation.withDefaultNamespace("textures/particle/critical_hit.png");

    private VanillaChatEmoteArt() {}

    private static Part p(int u, int v, int w, int h, int x, int y) { return new Part(u, v, w, h, x, y); }
    private static Portrait mob(String texture, int w, int h, Part... parts) {
        int left = Integer.MAX_VALUE, top = Integer.MAX_VALUE, right = Integer.MIN_VALUE, bottom = Integer.MIN_VALUE;
        for (Part part : parts) {
            left = Math.min(left, part.x);
            top = Math.min(top, part.y);
            right = Math.max(right, part.x + part.w);
            bottom = Math.max(bottom, part.y + part.h);
        }
        return new Portrait(ResourceLocation.withDefaultNamespace("textures/entity/" + texture + ".png"), w, h,
                List.of(parts), (left + right) / 2F, (top + bottom) / 2F, Math.max(right - left, bottom - top));
    }
    private static Portrait face(String texture, int tw, int th, int u, int v, int w, int h) {
        return mob(texture, tw, th, p(u, v, w, h, -w / 2, -h / 2));
    }
    private static Portrait cube(String texture, int w, int h) { return face(texture, w, h, 8, 8, 8, 8); }
    private static Portrait cat(String texture) {
        return mob(texture, 64, 32, p(5, 5, 5, 4, -2, -2), p(2, 12, 1, 1, -2, -3),
                p(8, 12, 1, 1, 2, -3), p(2, 26, 3, 2, -1, 0));
    }
    private static Portrait horse(String texture) {
        return mob(texture, 64, 64, p(7, 20, 6, 5, -3, -4), p(5, 30, 4, 5, -2, 0),
                p(21, 17, 2, 3, -3, -7), p(21, 17, 2, 3, 1, -7));
    }

    static boolean draw(GuiGraphics g, QuestChatEmotes.Emote emote, int x, int y, int side, float opacity) {
        String species = emote.species(), expression = emote.expression();
        Portrait face = FACES.get(species);
        if (face == null) return false;
        float light = switch (expression) {
            case "sleepy" -> .70F;
            case "sad" -> .85F;
            default -> 1F;
        };
        float unit = (side * .74F) / Math.max(5, face.span);
        int cx = x + side / 2, cy = y + side / 2;
        var pose = g.pose();
        pose.pushPose();
        pose.translate(cx, cy, 0);
        if (expression.equals("wink") || expression.equals("laugh")) {
            pose.mulPose(com.mojang.math.Axis.ZP.rotationDegrees(expression.equals("wink") ? -11 : 9));
        }
        pose.scale(unit, unit, 1);
        pose.translate(-face.centerX, -face.centerY, 0);
        beginBlend(g);
        g.setColor(light, light, light, opacity);
        face.draw(g);
        if (species.equals("enderman")) ENDERMAN_EYES.draw(g);
        if (species.equals("spider")) SPIDER_EYES.draw(g);
        if (species.equals("stray")) STRAY_HOOD.draw(g);
        if (expression.equals("angry") && species.equals("bee")) ANGRY_BEE.draw(g);
        if (expression.equals("angry") && species.equals("wolf")) ANGRY_WOLF.draw(g);
        if (expression.equals("surprised") && species.equals("ghast")) SHOOTING_GHAST.draw(g);
        pose.popPose();
        g.setColor(1, 1, 1, opacity);
        int mark = Math.max(6, side / 3);
        switch (expression) {
            case "wink" -> symbol(g, SPARK, x + side - mark, y + 1, mark);
            case "laugh" -> {
                symbol(g, SPARK, x, y + 2, mark);
                symbol(g, SPARK, x + side - mark, y + side - mark, mark);
            }
            case "surprised" -> marks(g, x + side - mark + 2, y + 1, "!", 0xFFFFD06D, opacity);
            case "sad" -> g.fill(x + side - mark + 2, cy + 3, x + side - mark + 4, cy + 8,
                    JournalOverlayArt.faded(0xFF61BBFF, opacity));
            case "angry" -> symbol(g, ANGER, x + side - mark, y, mark);
            case "sleepy" -> marks(g, x + side - mark + 1, y + 1, "z", 0xFFB9D7FF, opacity);
            case "love" -> symbol(g, HEART, x + side - mark, y, mark);
            default -> {}
        }
        endBlend(g);
        return true;
    }

    static void beginBlend(GuiGraphics g) {
        g.flush();
        RenderSystem.enableBlend();
        RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
                GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
    }

    static void endBlend(GuiGraphics g) {
        g.setColor(1, 1, 1, 1);
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableBlend();
    }

    private static void symbol(GuiGraphics g, ResourceLocation texture, int x, int y, int side) {
        g.blit(texture, x, y, side, side, 0, 0, 8, 8, 8, 8);
    }

    private static void marks(GuiGraphics g, int x, int y, String text, int color, float opacity) {
        g.drawString(net.minecraft.client.Minecraft.getInstance().font, text, x, y,
                JournalOverlayArt.faded(color, opacity), true);
    }
}
