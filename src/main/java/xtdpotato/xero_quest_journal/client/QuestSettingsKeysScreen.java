package xtdpotato.xero_quest_journal.client;

import com.mojang.blaze3d.platform.InputConstants;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import static xtdpotato.xero_quest_journal.client.QuestConfigScreen.text;
import static xtdpotato.xero_quest_journal.client.QuestSettingsIcons.Glyph.CANCEL;
import static xtdpotato.xero_quest_journal.client.QuestSettingsIcons.Glyph.SAVE;

final class QuestSettingsKeysScreen extends AnimatedQuestScreen {
    private final QuestConfigScreen parent;
    private final ButtonStyleSheet styles = ButtonStyleSheet.load();
    private final Map<KeyMapping, InputConstants.Key> changes = new LinkedHashMap<>();
    private KeyMapping capture;

    QuestSettingsKeysScreen(QuestConfigScreen parent) {
        super(text("keys"));
        this.parent = parent;
        changes.putAll(parent.draft().keys);
    }

    private int panelWidth() { return Math.min(540, width - 24); }
    private int left() { return (width - panelWidth()) / 2; }
    private int row(int index) { return 36 + index * 24; }
    private InputConstants.Key value(KeyMapping mapping) { return changes.getOrDefault(mapping, mapping.getKey()); }

    @Override protected void init() {
        setFocused(null);
        clearWidgets();
        int right = left() + panelWidth();
        for (int i = 0; i < QuestSettingsDraft.KEYS.size(); i++) {
            var mapping = QuestSettingsDraft.KEYS.get(i);
            int y = row(i);
            int w = Math.min(110, panelWidth() / 3);
            addRenderableWidget(new StyledButton(right - w, y, w, 20,
                    capture == mapping ? text("press_key") : value(mapping).getDisplayName(),
                    ignored -> { capture = mapping; init(); }, styles, "config-key-" + i))
                    .defaultCss(QuestConfigScreen.CONTROL_CSS);
        }
        addRenderableWidget(QuestSettingsIcons.command(right - 150, height - 29, 72,
                Component.translatable("gui.cancel"), this::onClose, styles, "config-keys-cancel", CANCEL));
        addRenderableWidget(QuestSettingsIcons.command(right - 72, height - 29, 72,
                text("apply"), () -> {
                    parent.draft().keys.putAll(changes);
                    parent.markChanged();
                    closeTo(parent);
                }, styles, "config-keys-apply", SAVE));
    }

    private void bind(InputConstants.Key key) {
        changes.put(capture, key);
        capture = null;
        init();
    }

    @Override public boolean keyPressed(int key, int scan, int modifiers) {
        if (inputBlocked()) return true;
        if (capture != null) {
            bind(key == GLFW.GLFW_KEY_ESCAPE ? InputConstants.UNKNOWN : InputConstants.getKey(key, scan));
            return true;
        }
        return super.keyPressed(key, scan, modifiers);
    }

    @Override public boolean mouseClicked(double x, double y, int button) {
        if (inputBlocked()) return true;
        if (capture != null) {
            bind(InputConstants.Type.MOUSE.getOrCreate(button));
            return true;
        }
        return super.mouseClicked(x, y, button);
    }

    @Override protected void renderContents(GuiGraphics g, int x, int y, float delta) {
        backdrop(g, JOURNAL_BACKDROP);
        g.fill(0, 0, width, 29, QuestConfigScreen.themeColor("header", JOURNAL_HEADER));
        g.drawString(font, title, left(), 10, QuestConfigScreen.accent(), false);
        for (int i = 0; i < QuestSettingsDraft.KEYS.size(); i++) {
            var mapping = QuestSettingsDraft.KEYS.get(i);
            var key = value(mapping);
            boolean conflict = key != InputConstants.UNKNOWN && java.util.Arrays.stream(minecraft.options.keyMappings)
                    .anyMatch(other -> other != mapping && key.equals(value(other)));
            String label = Component.translatable(mapping.getName()).getString();
            g.drawString(font, font.plainSubstrByWidth(label, panelWidth() * 2 / 3 - 10),
                    left(), row(i) + 6, conflict ? 0xFFFF9B8F : 0xFFF1EDE5, false);
        }
        super.renderContents(g, x, y, delta);
    }

    @Override public void onClose() { closeTo(parent); }
    @Override public boolean isPauseScreen() { return false; }
}
