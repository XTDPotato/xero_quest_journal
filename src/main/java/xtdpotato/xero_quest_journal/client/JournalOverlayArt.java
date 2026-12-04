package xtdpotato.xero_quest_journal.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;

/** Pixel-cut silhouettes and inlaid accents for journal overlays. */
final class JournalOverlayArt {
    private static final int INK = 0xFF292E36;
    static final int CONTROL_PLATE = 0x26000000;
    static final int TEXT = 0xFFF3F0DE;

    private JournalOverlayArt() {}

    static int panelColor() { return darkThemeColor("panel", INK); }
    static int headerColor() { return darkThemeColor("header", 0xFF363D4A); }
    static int accent() { return QuestConfigScreen.accent(); }

    static int scrim(int fallback) {
        return darkThemeColor("background", fallback & 0xFF000000 | 0x181B23);
    }

    private static int darkThemeColor(String key, int fallback) {
        int color = QuestConfigScreen.themeColor(key, fallback);
        int max = Math.max(color >> 16 & 255, Math.max(color >> 8 & 255, color & 255));
        return max <= 100 ? color : color & 0xFF000000
                | (color >> 16 & 255) * 100 / max << 16
                | (color >> 8 & 255) * 100 / max << 8
                | (color & 255) * 100 / max;
    }

    static int titleColor() {
        int color = accent();
        float luma = (.2126F * (color >> 16 & 255) + .7152F * (color >> 8 & 255) + .0722F * (color & 255));
        return luma >= 195 ? color : mix(color, TEXT, .75F);
    }

    static int edgeColor() { return mix(panelColor(), accent(), .36F); }

    static int mutedText() { return mix(TEXT, headerColor(), .26F); }

    static int listSurface(boolean selected, boolean hovered) {
        return mix(headerColor(), accent(), selected ? .25F : hovered ? .12F : 0F);
    }

    static int mix(int start, int end, float amount) {
        return net.minecraft.util.FastColor.ARGB32.lerp(amount, start, end);
    }

    static int actionSurface(boolean primary, boolean hovered, boolean pressed) {
        String state = pressed ? "Pressed" : hovered ? "Hover" : "Background";
        int base = primary ? accent() : mix(headerColor(), accent(), .15F);
        if (hovered) base = mix(base, 0xFFFFFFFF, .18F);
        if (pressed) base = mix(base, 0xFF15191E, .23F);
        int regular = QuestConfigScreen.themeColor("button" + state, base);
        return primary ? QuestConfigScreen.themeColor("complete" + state, regular) : regular;
    }

    static int actionText(boolean primary, int surface) {
        float luminance = .2126F * (surface >> 16 & 255) + .7152F * (surface >> 8 & 255) + .0722F * (surface & 255);
        int regular = QuestConfigScreen.themeColor("buttonText", luminance >= 145 ? 0xFF1B1F27 : TEXT);
        return primary ? QuestConfigScreen.themeColor("completeText", regular) : regular;
    }

    static void slab(GuiGraphics g, int x, int y, int w, int h, int cut, int color) {
        int edge = Math.clamp(cut, 0, Math.max(0, (Math.min(w, h) - 1) / 2));
        int step = edge / 2;
        if (step > 0) {
            g.fill(x + edge, y, x + w - edge, y + step, color);
            g.fill(x + step, y + step, x + w - step, y + edge, color);
            g.fill(x + step, y + h - edge, x + w - step, y + h - step, color);
            g.fill(x + edge, y + h - step, x + w - edge, y + h, color);
        } else {
            edge = 0;
        }
        g.fill(x, y + edge, x + w, y + h - edge, color);
    }

    static void rounded(GuiGraphics g, int x, int y, int w, int h, int radius, int color) {
        int r = Math.clamp(radius, 0, Math.max(0, Math.min(w, h) / 2));
        if (w <= 0 || h <= 0) return;
        g.fill(x, y + r, x + w, y + h - r, color);
        for (int row = 0; row < r; row++) {
            double dy = r - row - .5;
            int inset = (int) Math.round(r - Math.sqrt(r * r - dy * dy));
            g.fill(x + inset, y + row, x + w - inset, y + row + 1, color);
            g.fill(x + inset, y + h - row - 1, x + w - inset, y + h - row, color);
        }
    }

    static void panel(GuiGraphics g, int x, int y, int w, int h) {
        panel(g, x, y, w, h, panelColor());
    }

    static void panel(GuiGraphics g, int x, int y, int w, int h, int surface) {
        slab(g, x, y + 3, w, h - 3, 10, scrim(0xD0000000));
        slab(g, x, y, w, h - 3, 10, edgeColor());
        slab(g, x + 2, y + 2, w - 4, h - 7, 8, surface);
        rail(g, x + 12, y + 2, x + w - 12);
    }

    static void rail(GuiGraphics g, int left, int y, int right) {
        if (right - left < 36) return;
        g.fill(left, y, right, y + 1, edgeColor());
    }

    static void header(GuiGraphics g, int x, int y, int w, int h) {
        // The flat bottom inside the panel leaves the existing content viewport intact.
        int themedSurface = headerColor();
        slab(g, x + 3, y + 4, w - 6, h - 4, 6, themedSurface);
        g.fill(x + 3, y + h - 6, x + w - 3, y + h, themedSurface);
        rail(g, x + 10, y + h, x + w - 10);
    }

    static void ribbon(GuiGraphics g, int x, int y, int w, int h, float opacity, boolean wide) {
        if (opacity <= 0 || w < 12 || h < 8) return;
        int cut = wide ? Math.clamp(h / 3, 4, 14) : 6;
        slab(g, x, y + 2, w, h - 2, cut, faded(scrim(0xC0000000), opacity));
        slab(g, x, y, w, h - 2, cut, faded(edgeColor(), opacity));
        slab(g, x + 1, y + 1, w - 2, h - 4, Math.max(2, cut - 1), faded(headerColor(), opacity));
        int accent = accent();
        int middle = y + (h - 2) / 2;
        if (wide) {
            int gem = Math.clamp(h / 7, 2, 6);
            MailDecor.diamond(g, x + cut + 6, middle, gem, faded(accent, opacity));
            MailDecor.diamond(g, x + w - cut - 6, middle, gem, faded(accent, opacity));
            g.fill(x + cut + 10, y + 2, x + w - cut - 10, y + 3, faded(accent, opacity * .6F));
        }
    }

    static void centeredFit(GuiGraphics g, net.minecraft.client.gui.Font font, Component label, int center,
                            int y, int width, int color) {
        int textWidth = font.width(label);
        if (width <= 0 || textWidth == 0) return;
        if (textWidth <= width) {
            g.drawString(font, label, center - textWidth / 2, y, color, false);
        } else if (textWidth * .8F <= width) {
            g.pose().pushPose();
            g.pose().translate(center, y + 1, 0);
            float scale = (float) width / textWidth;
            g.pose().scale(scale, scale, 1F);
            g.drawString(font, label, -textWidth / 2, 0, color, false);
            g.pose().popPose();
        } else {
            var line = Language.getInstance().getVisualOrder(font.substrByWidth(label, Math.max(1, width - font.width("..."))));
            int left = center - (font.width(line) + font.width("...")) / 2;
            g.drawString(font, line, left, y, color, false);
            g.drawString(font, "...", left + font.width(line), y, color, false);
        }
    }

    static int faded(int color, float opacity) {
        return Math.clamp(Math.round((color >>> 24) * opacity), 0, 255) << 24 | color & 0xFFFFFF;
    }

    static StyledButton action(int x, int y, int w, Component text, Runnable action,
                               ButtonStyleSheet styles, String id, boolean primary) {
        return action(x, y, w, text, action, styles, id, primary, primary ? "confirm" : "close");
    }

    static StyledButton action(int x, int y, int w, Component text, Runnable action,
                               ButtonStyleSheet styles, String id, boolean primary, String icon) {
        return new StyledButton(x, y, w, 24, text, ignored -> action.run(), styles, id, "overlay-action") {
            private int surface() {
                return actionSurface(primary, active && (isHovered() || isFocused()), active && pressed());
            }

            @Override protected void renderSurface(GuiGraphics g, ButtonStyle style, int background, int border) {
                float opacity = (background >>> 24) / 255F;
                slab(g, getX(), getY(), getWidth(), getHeight(), 6, faded(surface(), opacity));
                int line = faded(mix(surface(), isFocused() ? TEXT : panelColor(), .45F), opacity);
                g.fill(getX() + 6, getBottom() - 3, getRight() - 6, getBottom() - 2, line);
            }

            @Override protected void renderHoverOutline(GuiGraphics g, int color) {}

            @Override protected void renderContent(GuiGraphics g, ButtonStyle style, int color) {
                color = faded(actionText(primary, surface()), (color >>> 24) / 255F);
                var font = net.minecraft.client.Minecraft.getInstance().font;
                boolean showLabel = font.width(getMessage()) <= getWidth() - 30
                        || icon.equals("confirm") || icon.equals("close");
                int iconX = showLabel ? getX() + 8 : getX() + (getWidth() - 12) / 2;
                int iconY = getY() + 6;
                if (icon.equals("confirm")) {
                    for (int i = 0; i < 3; i++)
                        g.fill(iconX + 1 + i, iconY + 5 + i, iconX + 3 + i, iconY + 7 + i, color);
                    for (int i = 0; i < 6; i++)
                        g.fill(iconX + 4 + i, iconY + 6 - i, iconX + 6 + i, iconY + 8 - i, color);
                } else JournalNavButton.drawIcon(g, icon, iconX, iconY, 12, color);
                if (!showLabel) return;
                var label = font.substrByWidth(getMessage(), Math.max(1, getWidth() - 30));
                int areaLeft = iconX + 16, areaRight = getRight() - 6;
                g.drawString(font, Language.getInstance().getVisualOrder(label), (areaLeft + areaRight - font.width(label)) / 2,
                        getY() + (getHeight() - font.lineHeight) / 2, color, false);
            }
        };
    }
}
