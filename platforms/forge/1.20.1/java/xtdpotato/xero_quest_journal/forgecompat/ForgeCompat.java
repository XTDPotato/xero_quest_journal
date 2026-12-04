package xtdpotato.xero_quest_journal.forgecompat;

import java.util.List;
import java.util.Collection;
import java.util.Map;
import java.util.AbstractMap;

public final class ForgeCompat {
    private ForgeCompat() {
    }

    public static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    public static long clamp(long value, long min, long max) {
        return Math.max(min, Math.min(max, value));
    }

    public static double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }

    public static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }

    public static int right(net.minecraft.client.gui.components.AbstractWidget widget) {
        return widget.getX() + widget.getWidth();
    }

    public static int bottom(net.minecraft.client.gui.components.AbstractWidget widget) {
        return widget.getY() + widget.getHeight();
    }

    public static ForgeCheckboxBuilder checkbox(net.minecraft.network.chat.Component label,
                                                net.minecraft.client.gui.Font font) {
        return new ForgeCheckboxBuilder(label, font);
    }

    public static <T> T last(List<T> values) {
        return values.get(values.size() - 1);
    }

    public static <T> T removeFirst(Collection<T> values) {
        var iterator = values.iterator();
        T value = iterator.next();
        iterator.remove();
        return value;
    }

    public static <K, V> Map.Entry<K, V> pollFirstEntry(Map<K, V> values) {
        if (values.isEmpty()) return null;
        var iterator = values.entrySet().iterator();
        var entry = new AbstractMap.SimpleImmutableEntry<>(iterator.next());
        iterator.remove();
        return entry;
    }
}
