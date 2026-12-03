package xtdpotato.xero_quest_journal.core.model;

import net.minecraft.resources.ResourceLocation;

public record GuideNote(String id, Tab tab, String group, String label, String icon,
                        String title, String subtitle, String body, boolean requiresUnlock) {
    public enum Tab { PEOPLE, KNOWLEDGE }

    public GuideNote(String id, Tab tab, String group, String label, String icon,
                     String title, String subtitle, String body) {
        this(id, tab, group, label, icon, title, subtitle, body, false);
    }

    public GuideNote {
        if (id == null || !id.matches("[a-z0-9_]{1,64}") || tab == null)
            throw new IllegalArgumentException("Invalid guide note identity");
        group = field(group, 96, false);
        label = field(label, 128, false);
        icon = field(icon, 256, true);
        title = field(title, 128, true);
        subtitle = field(subtitle, 256, true);
        body = field(body, 12000, true);
        if (!icon.isEmpty() && (ResourceLocation.tryParse(icon) == null || icon.contains("..")))
            throw new IllegalArgumentException("Invalid guide note image");
    }

    private static String field(String value, int limit, boolean optional) {
        value = value == null ? "" : value.strip();
        if (value.length() > limit || !optional && value.isEmpty())
            throw new IllegalArgumentException("Invalid guide note text");
        return value;
    }
}
