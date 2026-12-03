package xtdpotato.xero_quest_journal.client;

import com.mojang.math.Axis;
import net.minecraft.client.gui.GuiGraphics;

final class MailboxMotion {
    static final PopupAnimationProfile.Transform IDENTITY = new PopupAnimationProfile.Transform(1, 0, 0, 0, 1);

    private MailboxMotion() {}

    static double progress(String event, long started, long now) {
        if (started == 0 || AnimatedQuestScreen.animationMillis() == 0) return 1;
        return Math.clamp((now - started) / (MailboxAnimationStore.timeline(event).millis() * 1_000_000.0), 0, 1);
    }

    static PopupAnimationProfile.Transform sample(String event, double progress) {
        return MailboxAnimationStore.timeline(event).profile().sample(progress);
    }

    static PopupAnimationProfile.Transform combine(PopupAnimationProfile.Transform a, PopupAnimationProfile.Transform b) {
        if (a == IDENTITY) return b;
        if (b == IDENTITY) return a;
        return new PopupAnimationProfile.Transform(a.scale() * b.scale(), a.x() + b.x(), a.y() + b.y(),
                a.rotation() + b.rotation(), a.opacity() * b.opacity());
    }

    static void push(GuiGraphics graphics, double centerX, double centerY, PopupAnimationProfile.Transform value) {
        graphics.pose().pushPose();
        graphics.pose().translate(centerX + value.x(), centerY + value.y(), 0);
        graphics.pose().mulPose(Axis.ZP.rotationDegrees((float) value.rotation()));
        graphics.pose().scale((float) value.scale(), (float) value.scale(), 1);
        graphics.pose().translate(-centerX, -centerY, 0);
    }

    static final class Phase {
        private double value;
        private long lastFrame;

        PopupAnimationProfile.Transform move(String event, boolean active, long now) {
            double target = active ? 1 : 0;
            if (AnimatedQuestScreen.animationMillis() == 0) {
                value = target;
                lastFrame = now;
                return IDENTITY;
            }
            var clip = MailboxAnimationStore.timeline(event);
            double step = lastFrame == 0 ? 0 : Math.clamp((now - lastFrame) / (clip.millis() * 1_000_000.0), 0, 1);
            lastFrame = now;
            value = active ? Math.min(target, value + step) : Math.max(target, value - step);
            return value == 0 && !active ? IDENTITY : clip.profile().sample(value);
        }

        void copyFrom(Phase previous) {
            value = previous.value;
            lastFrame = previous.lastFrame;
        }
    }
}
