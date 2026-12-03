package xtdpotato.xero_quest_journal.client;

import java.util.List;
import java.util.Locale;
import net.minecraft.network.chat.Component;

enum JournalPalette {
    CLASSIC(0x424A5C, 0x292E36, 0x363D4A, 0xF2D29A),
    NIGHT(0x141823, 0x1C2230, 0x272E40, 0xB9CCFD),
    FOREST(0x26362C, 0x242E28, 0x354A39, 0xBCE39D),
    DEEP_OCEAN(0x183744, 0x243A45, 0x304B54, 0x9FE5DF),
    NETHER(0x3D2630, 0x38272C, 0x513039, 0xF9B295),
    AMETHYST(0x382F47, 0x322B40, 0x493C54, 0xDFC2FC),
    SNOW(0x34434B, 0x303E47, 0x3D5260, 0xE2F3F4),
    COPPER(0x41362C, 0x382F28, 0x504033, 0xFFD19E);

    static final List<JournalPalette> PRESETS = List.of(values());
    private final String id = name().toLowerCase(Locale.ROOT);
    final int background, panel, header, accent;

    JournalPalette(int background, int panel, int header, int accent) {
        this.background = background | 0xFF000000;
        this.panel = panel | 0xFF000000;
        this.header = header | 0xFF000000;
        this.accent = accent | 0xFF000000;
    }

    String id() { return id; }
    Component label() { return QuestConfigScreen.text("palette." + id); }

    static JournalPalette byId(String id) {
        for (JournalPalette preset : PRESETS) if (preset.id.equals(id)) return preset;
        return CLASSIC;
    }

    static JournalPalette current() { return ClientPreferences.get().palette(); }

    int resolve(String key, int fallback) {
        int rgb = switch (key) {
            case "background" -> background;
            case "panel" -> panel;
            case "header" -> header;
            case "accent" -> accent;
            default -> fallback;
        };
        if (this == CLASSIC) {
            String configured = ClientQuestProgress.uiTheme().get(key);
            rgb = ButtonStyle.parseColor(configured, fallback);
        }
        return colorWithAlpha(rgb, fallback);
    }

    ButtonStyle style(ButtonStyle original, int state) {
        if (this == CLASSIC) return original;
        boolean selected = (state & 16) != 0;
        boolean inactive = (state & 4) != 0;
        float amount = inactive ? .03F : (state & 2) != 0 ? .12F : selected ? .29F : (state & 9) != 0 ? .22F : .08F;
        int surface = JournalOverlayArt.mix(header, accent, amount);
        int edge = JournalOverlayArt.mix(header, accent, inactive ? .23F : (state & 25) != 0 ? .8F : .48F);
        int text = inactive ? 0xFFB5B9C1 : selected ? accent : JournalOverlayArt.TEXT;
        return new ButtonStyle(colorWithAlpha(surface, original.backgroundColor()),
                colorWithAlpha(edge, original.borderColor()), original.borderWidth(),
                colorWithAlpha(text, original.textColor()), original.opacity(), original.padding(), original.textShadow());
    }

    static int colorWithAlpha(int rgb, int alphaFrom) {
        return alphaFrom & 0xFF000000 | rgb & 0x00FFFFFF;
    }
}
