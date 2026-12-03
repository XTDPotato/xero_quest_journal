package xtdpotato.xero_quest_journal.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

final class PopupAnimationEditorScreen extends AnimationTimelineScreen {
    private final boolean taskToast;

    PopupAnimationEditorScreen(Screen parent) { this(parent, false); }

    PopupAnimationEditorScreen(Screen parent, boolean taskToast) {
        super(parent, QuestConfigScreen.text(taskToast ? "task_toast_animation.title" : "animation.title"),
                "popup", initial(parent, taskToast));
        this.taskToast = taskToast;
    }

    private static Clip initial(Screen parent, boolean taskToast) {
        var preferences = QuestConfigScreen.preferencesFor(parent);
        if (parent instanceof HudNotificationLayoutScreen hud)
            return new Clip(hud.animationDuration(), hud.animation());
        return new Clip(taskToast ? preferences.taskToastAnimationMillis() : preferences.popupAnimationMillis,
                taskToast ? preferences.taskToastAnimation : preferences.popupAnimation);
    }

    @Override protected Clip defaultClip() {
        return new Clip(ClientPreferences.DEFAULT_POPUP_ANIMATION_MILLIS, PopupAnimationProfile.defaults());
    }

    @Override protected Component previewTitle() {
        return animation(taskToast ? "sample_task" : "sample_popup");
    }

    @Override protected boolean saveClip(Clip clip) {
        if (parent instanceof HudNotificationLayoutScreen hud) {
            hud.setAnimation(clip.profile(), clip.millis());
            return true;
        }
        var preferences = QuestConfigScreen.preferencesFor(parent);
        var previous = taskToast ? preferences.taskToastAnimation : preferences.popupAnimation;
        int oldMillis = taskToast ? preferences.taskToastAnimationMillis : preferences.popupAnimationMillis;
        if (taskToast) {
            preferences.taskToastAnimation = clip.profile();
            preferences.taskToastAnimationMillis = clip.millis();
        } else {
            preferences.popupAnimation = clip.profile();
            preferences.popupAnimationMillis = clip.millis();
        }
        if (parent instanceof QuestConfigScreen settings) {
            settings.markChanged();
            return true;
        }
        if (preferences.save()) return true;
        if (taskToast) {
            preferences.taskToastAnimation = previous;
            preferences.taskToastAnimationMillis = oldMillis;
        } else {
            preferences.popupAnimation = previous;
            preferences.popupAnimationMillis = oldMillis;
        }
        return false;
    }

    @Override protected boolean preserveTrackingHudBehind() { return true; }

    @Override protected void renderModalBackground(GuiGraphics g, float delta) {
        super.renderModalBackground(g, delta);
        QuestHudRenderer.render(g);
    }
}
