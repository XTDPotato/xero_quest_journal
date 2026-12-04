package xtdpotato.xero_quest_journal.client;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import static xtdpotato.xero_quest_journal.client.QuestSettingsIcons.Glyph.*;

/** Shared editor for synchronized transform tracks. Scrubbing never changes a keyframe. */
abstract class AnimationTimelineScreen extends AnimatedQuestScreen {
    private static final String[] FIELDS = {"time", "scale", "opacity", "move_x", "move_y", "rotation"};
    protected final Screen parent;
    protected final ButtonStyleSheet styles = ButtonStyleSheet.load();
    private final List<PopupAnimationProfile.Keyframe> frames = new ArrayList<>();
    private final Deque<Clip> undo = new ArrayDeque<>(), redo = new ArrayDeque<>();
    private final String[] values = new String[FIELDS.length];
    private final EditBox[] inputs = new EditBox[FIELDS.length];
    private int selected;
    private double playhead, playbackOffset;
    private boolean scrubbing, playing, repeatPreview;
    private int millis;
    private Clip baseline, beforeDrag;
    private int draggingFrame = -1;
    private int dragProperty = -1;
    private boolean movingPreview;
    private long playbackStarted;
    private String error = "";
    private StyledButton play, loop, undoButton, redoButton;
    private EditBox durationInput;
    private String durationValue;
    private final String prefix;

    record Clip(int millis, PopupAnimationProfile profile) {
        Clip {
            if (millis < 100 || millis > 2000 || profile == null) throw new IllegalArgumentException("Invalid animation clip");
        }
    }

    AnimationTimelineScreen(Screen parent, Component title, String prefix, Clip initial) {
        super(title);
        this.parent = parent;
        this.prefix = prefix;
        loadClip(initial);
    }

    protected final void loadClip(Clip clip) {
        baseline = clip;
        undo.clear();
        redo.clear();
        restore(clip);
        selected = frames.size() - 1;
        loadFields();
        playhead = 1;
        error = "";
    }

    private static Component label(String key, Object... args) { return QuestConfigScreen.text(key, args); }
    protected static Component animation(String key, Object... args) { return label("animation." + key, args); }
    protected int gutter() { return width >= 800 ? Math.min(290, width / 3) : 0; }
    private int panelWidth() { return Math.min(740, width - gutter() - 16); }
    private int panelHeight() { return Math.min(482, height - 12); }
    private int left() { return gutter() + (width - gutter() - panelWidth()) / 2; }
    private int top() { return (height - panelHeight()) / 2; }
    protected final int contentX() { return left() + 10; }
    protected final int contentRight() { return left() + panelWidth() - 10; }
    protected final int headerY() { return top() + 5; }
    private boolean splitPreview() { return height < 350 && panelWidth() >= 410; }
    private int previewRight() { return splitPreview() ? contentX() + (contentRight() - contentX()) / 3 : contentRight(); }
    private int timelineLeft() { return splitPreview() ? previewRight() + 8 : contentX(); }
    private int trackLeft() { return timelineLeft() + 77; }
    private int trackRight() { return contentRight() - 5; }
    private int laneHeight() { return height >= 350 ? 16 : splitPreview() ? 12 : 10; }
    private int trackY() { return controlsTop() - 8 - 5 * laneHeight(); }
    private int seekY() { return trackY() - laneHeight() - 3; }
    private int controlsTop() { return top() + panelHeight() - 111; }
    private int footerY() { return top() + panelHeight() - 30; }
    private int fieldWidth() { return (contentRight() - contentX() - 12) / 3; }
    private int fieldX(int column) { return contentX() + column * (fieldWidth() + 6); }
    private int fieldY(int row) { return controlsTop() + row * 23; }
    private int previewTop() { return top() + 32; }
    private int previewBottom() { return splitPreview() ? controlsTop() - 10 : Math.max(previewTop() + 1, seekY() - 14); }

    @Override protected boolean isModalScreen() { return true; }
    @Override protected Viewport popupBounds() {
        return viewport(left(), top(), left() + panelWidth(), top() + panelHeight());
    }
    @Override protected Viewport modalScrimBounds() { return viewport(left(), 0, width, height); }
    @Override protected boolean preserveTrackingHudBehind() { return true; }

    @Override protected final void init() {
        setFocused(null);
        clearWidgets();
        for (int i = 0; i < FIELDS.length; i++) {
            int index = i;
            int column = fieldX(i % 3), inset = fieldInset();
            var box = new EditBox(font, column + inset, fieldY(i / 3), fieldWidth() - inset, 18,
                    animation(FIELDS[i]));
            box.setMaxLength(32);
            box.setValue(values[i]);
            box.setEditable(i != 0 || !endpoint());
            if (i == 0 && endpoint()) box.setTooltip(Tooltip.create(animation("fixed_endpoint")));
            box.setResponder(value -> {
                values[index] = value;
                error = "";
                updateHistoryButtons();
            });
            inputs[i] = addRenderableWidget(box);
        }

        int x = contentX();
        durationInput = addRenderableWidget(new EditBox(font, contentRight() - 39, headerY() + 2, 39, 18,
                animation("duration")));
        durationInput.setMaxLength(4);
        durationInput.setValue(durationValue);
        durationInput.setResponder(value -> {
            durationValue = value;
            error = "";
            updateHistoryButtons();
        });
        durationInput.setTooltip(Tooltip.create(animation("duration")));
        addClipChooser();

        int actionsY = controlsTop() + 46;
        int toolWidth = 24;
        int easingWidth = contentRight() - x - 7 * (toolWidth + 4);
        var easing = new StyledChoiceButton<>(x, actionsY, easingWidth, 22,
                animation("easing"), List.of("smooth", "linear", "ease_in", "ease_out"),
                selectedFrame().easing(), value -> animation("easing." + value), value -> {
                    if (commitFields()) {
                        remember(currentClip());
                        frames.set(selected, selectedFrame().easing(value));
                        playhead = selectedFrame().time();
                    } else init();
                }, styles, prefix + "-easing");
        easing.active = selected > 0;
        easing.setTooltip(Tooltip.create(animation("easing")));
        addRenderableWidget(easing.defaultCss(QuestConfigScreen.CONTROL_CSS));
        x += easingWidth + 4;
        command(x, actionsY, toolWidth, animation("previous_frame"), () -> select(selected - 1),
                prefix + "-previous-keyframe", PREVIOUS_FRAME).active = selected > 0;
        x += toolWidth + 4;
        command(x, actionsY, toolWidth, animation("next_frame"), () -> select(selected + 1),
                prefix + "-next-keyframe", NEXT_FRAME).active = selected < frames.size() - 1;
        x += toolWidth + 4;
        command(x, actionsY, toolWidth, animation("add_keyframe"), this::addKeyframe,
                prefix + "-add-keyframe", ADD_FRAME).active = frames.size() < PopupAnimationProfile.MAX_KEYFRAMES;
        x += toolWidth + 4;
        command(x, actionsY, toolWidth, animation("remove_keyframe"), this::removeKeyframe,
                prefix + "-remove-keyframe", REMOVE_FRAME).active = !endpoint();
        x += toolWidth + 4;
        undoButton = command(x, actionsY, toolWidth, animation("undo"), () -> history(undo, redo), prefix + "-undo", UNDO);
        x += toolWidth + 4;
        redoButton = command(x, actionsY, toolWidth, animation("redo"), () -> history(redo, undo), prefix + "-redo", REDO);
        x += toolWidth + 4;
        command(x, actionsY, toolWidth, animation("reset"), this::resetClip, prefix + "-reset", RESET_TAB);
        updateHistoryButtons();

        int buttonWidth = Math.min(104, (contentRight() - contentX() - 12) / 4);
        x = contentX();
        play = addRenderableWidget(QuestSettingsIcons.command(x, footerY(), buttonWidth, playLabel(),
                this::togglePreview, styles, prefix + "-animation-preview", () -> playing ? PAUSE : PLAY));
        loop = command(x + buttonWidth + 4, footerY(), buttonWidth, animation("repeat"),
                () -> { repeatPreview = !repeatPreview; loop.setSelectionHighlighted(repeatPreview); },
                prefix + "-animation-loop", LOOP);
        loop.setSelectionHighlighted(repeatPreview);
        String accent = String.format("#%06X", JournalOverlayArt.accent() & 0xFFFFFF);
        loop.extraCss("button:selected { border-color: " + accent + "; border-width:2px; }");
        command(contentRight() - 2 * buttonWidth - 4, footerY(), buttonWidth, Component.translatable("gui.cancel"),
                this::onClose, prefix + "-animation-cancel", CANCEL);
        command(contentRight() - buttonWidth, footerY(), buttonWidth,
                label(parent instanceof QuestConfigScreen || parent instanceof HudNotificationLayoutScreen ? "apply" : "save"),
                this::save, prefix + "-animation-save", SAVE);
    }

    protected void addClipChooser() {}
    protected int chooserWidth() { return 0; }
    protected abstract Clip defaultClip();
    protected abstract boolean saveClip(Clip clip);
    protected boolean otherClipsChanged() { return false; }
    protected boolean canEdit() { return true; }
    protected final Clip currentClip() { return new Clip(millis, currentProfile()); }
    private int fieldInset() { return Math.min(72, fieldWidth() * 3 / 5); }

    private StyledButton command(int x, int y, int width, Component label, Runnable action, String id,
                                 QuestSettingsIcons.Glyph glyph) {
        return addRenderableWidget(QuestSettingsIcons.command(x, y, width, label, action, styles, id, glyph));
    }

    private PopupAnimationProfile.Keyframe selectedFrame() { return frames.get(selected); }
    private boolean endpoint() { return selected == 0 || selected == frames.size() - 1; }

    private String timeText(double time) { return Double.toString(time * millis); }

    private void loadFields() {
        var key = selectedFrame();
        values[0] = timeText(key.time());
        values[1] = Double.toString(key.scale());
        values[2] = Double.toString(key.opacity());
        values[3] = Double.toString(key.x());
        values[4] = Double.toString(key.y());
        values[5] = Double.toString(key.rotation());
    }

    protected final boolean commitFields() {
        try {
            int duration = Integer.parseInt(durationValue.strip());
            if (duration < 100 || duration > 2000) throw new IllegalArgumentException();
            // Duration changes retime the whole curve. The time field stays in current milliseconds.
            double time = endpoint() ? selectedFrame().time()
                    : values[0].equals(timeText(selectedFrame().time())) ? selectedFrame().time()
                    : Double.parseDouble(values[0].strip()) / duration;
            if ((selected > 0 && time <= frames.get(selected - 1).time())
                    || (selected + 1 < frames.size() && time >= frames.get(selected + 1).time()))
                throw new IllegalArgumentException();
            var frame = new PopupAnimationProfile.Keyframe(time, Double.parseDouble(values[1]),
                    Double.parseDouble(values[3]), Double.parseDouble(values[4]),
                    Double.parseDouble(values[5]), Double.parseDouble(values[2]), selectedFrame().easing());
            if (!frame.equals(selectedFrame()) || millis != duration) remember(currentClip());
            millis = duration;
            frames.set(selected, frame);
            syncFields();
            String normalizedDuration = Integer.toString(millis);
            if (!durationValue.equals(normalizedDuration)) durationInput.setValue(normalizedDuration);
            updateHistoryButtons();
            error = "";
            return true;
        } catch (IllegalArgumentException invalid) {
            error = "invalid_keyframe";
            return false;
        }
    }

    private void syncFields() {
        loadFields();
        for (int i = 0; i < inputs.length; i++) {
            if (!inputs[i].getValue().equals(values[i])) inputs[i].setValue(values[i]);
        }
    }

    private void restore(Clip clip) {
        frames.clear();
        frames.addAll(clip.profile().keyframes());
        millis = clip.millis();
        durationValue = Integer.toString(millis);
        selected = Math.min(selected, frames.size() - 1);
        playhead = selectedFrame().time();
        playing = false;
        loadFields();
    }

    private void remember(Clip previous) {
        undo.push(previous);
        if (undo.size() > 64) undo.removeLast();
        redo.clear();
        updateHistoryButtons();
    }

    private void updateHistoryButtons() {
        if (undoButton == null || redoButton == null) return;
        undoButton.active = !undo.isEmpty() || pendingInput();
        redoButton.active = !redo.isEmpty();
    }

    private void history(Deque<Clip> from, Deque<Clip> to) {
        if (from == undo && !commitFields()) {
            restore(currentClip());
            error = "";
            init();
            return;
        }
        if (from.isEmpty()) return;
        to.push(currentClip());
        restore(from.pop());
        error = "";
        init();
    }

    private void resetClip() {
        var defaults = defaultClip();
        if (!currentClip().equals(defaults)) remember(currentClip());
        restore(defaults);
        error = "";
        init();
    }

    private void select(int index) {
        if (index < 0 || index >= frames.size() || !commitFields()) return;
        selectFrame(index);
    }

    private void selectFrame(int index) {
        playing = false;
        selected = index;
        loadFields();
        playhead = selectedFrame().time();
        init();
    }

    private void addKeyframe() {
        if (commitFields()) insertKeyframe(true);
    }

    private boolean insertKeyframe(boolean recordHistory) {
        if (frames.size() >= PopupAnimationProfile.MAX_KEYFRAMES) return false;
        int next = 1;
        while (next < frames.size() - 1 && frames.get(next).time() < playhead) next++;
        if (playhead == frames.get(next).time() && next < frames.size() - 1) next++;
        double before = frames.get(next - 1).time(), after = frames.get(next).time();
        double time = playhead > before && playhead < after ? playhead : (before + after) / 2;
        if (time <= before || time >= after) {
            error = "no_timeline_room";
            return false;
        }
        var transform = currentProfile().sample(time);
        if (recordHistory) remember(currentClip());
        frames.add(next, new PopupAnimationProfile.Keyframe(time, transform.scale(), transform.x(),
                transform.y(), transform.rotation(), transform.opacity(), "smooth"));
        selectFrame(next);
        return true;
    }

    private void removeKeyframe() {
        if (endpoint()) return;
        remember(currentClip());
        frames.remove(selected);
        error = "";
        selectFrame(Math.min(selected, frames.size() - 1));
    }

    private PopupAnimationProfile currentProfile() { return new PopupAnimationProfile(frames); }

    private void togglePreview() {
        if (playing) playing = false;
        else {
            if (!commitFields()) return;
            playbackOffset = playhead >= 1 ? 0 : playhead;
            playbackStarted = System.nanoTime();
            playing = true;
        }
        refreshPlayButton();
    }

    private Component playLabel() {
        return animation(playing ? "pause_preview" : "play_preview");
    }

    private void refreshPlayButton() {
        play.setMessage(playLabel());
        play.setTooltip(Tooltip.create(playLabel()));
    }

    @Override public void tick() {
        if (!canEdit() && !isClosing()) closeTo(parent);
        updatePlayback();
    }

    private void updatePlayback() {
        if (!playing) return;
        double progress = playbackOffset + (System.nanoTime() - playbackStarted) / 1_000_000.0 / millis;
        playhead = repeatPreview ? progress % 1 : Math.min(1, progress);
        if (!repeatPreview && progress >= 1) {
            playing = false;
            refreshPlayButton();
        }
    }

    private void save() {
        if (!canEdit() || !commitFields()) return;
        playing = false;
        refreshPlayButton();
        if (!saveClip(currentClip())) {
            error = "save_failed";
            return;
        }
        closeTo(parent);
    }

    private int timelineX(double time) { return trackLeft() + (int) Math.round((trackRight() - trackLeft()) * time); }
    private double timelineTime(double x) { return Math.clamp((x - trackLeft()) / (trackRight() - trackLeft()), 0, 1); }

    @Override protected void renderContents(GuiGraphics g, int mouseX, int mouseY, float delta) {
        updatePlayback();
        int x = contentX(), right = contentRight();
        int accent = JournalOverlayArt.accent(), heading = JournalOverlayArt.titleColor();
        JournalOverlayArt.panel(g, left(), top(), panelWidth(), panelHeight());
        JournalOverlayArt.header(g, left(), top(), panelWidth(), 28);
        drawText(g, title, x, top() + 11, right - x - 64 - chooserWidth(), heading);
        g.drawString(font, "ms", right - 54, top() + 11, heading, false);

        int previewRight = previewRight(), previewWidth = previewRight - x, previewHeight = previewBottom() - previewTop();
        int stage = JournalOverlayArt.mix(JournalOverlayArt.panelColor(), 0xFF101218, .44F);
        g.fill(x, previewTop(), previewRight, previewBottom(), stage);
        g.renderOutline(x, previewTop(), previewWidth, previewHeight, JournalOverlayArt.edgeColor());
        g.enableScissor(x + 1, previewTop() + 1, previewRight - 1, previewBottom() - 1);
        int grid = JournalOverlayArt.mix(stage, JournalOverlayArt.edgeColor(), .27F);
        for (int line = x + previewWidth / 2 % 16; line < previewRight; line += 16)
            g.fill(line, previewTop(), line + 1, previewBottom(), grid);
        for (int line = previewTop() + previewHeight / 2 % 16; line < previewBottom(); line += 16)
            g.fill(x, line, previewRight, line + 1, grid);
        try {
            drawPreview(g, x, previewTop(), previewWidth, previewHeight, currentProfile().sample(playhead), playhead);
        } finally {
            g.disableScissor();
        }
        drawText(g, animation("preview_sample"), x + 5, previewTop() + 5, previewWidth / 2, heading);
        var time = Component.literal(Math.round(playhead * millis) + " / " + millis + " ms");
        var frame = animation("frame", selected + 1, frames.size());
        if (splitPreview()) drawText(g, frame, timelineLeft() + 4, previewTop() + 5, contentRight() - timelineLeft() - 8, heading);
        else drawText(g, frame, x + 5, previewBottom() - 14, previewWidth / 2, heading);
        g.drawString(font, time, previewRight - font.width(time) - 5, previewTop() + 5, heading, false);

        int timelineLeft = timelineLeft();
        drawText(g, animation("timeline"), timelineLeft + 4, seekY() - 6, trackLeft() - timelineLeft - 6, heading);
        int edge = JournalOverlayArt.edgeColor();
        g.fill(trackLeft(), seekY() + 4, trackRight() + 1, seekY() + 5, edge);
        for (int tick = 0; tick <= 4; tick++) {
            int tx = timelineX(tick / 4.0);
            String marker = Math.round(millis * tick / 4F) + "";
            int textX = Math.clamp(tx - font.width(marker) / 2, trackLeft(), right - font.width(marker));
            g.drawString(font, marker, textX, seekY() - 7, heading, false);
            g.fill(tx, seekY() + 3, tx + 1, laneY(5) + laneHeight() / 2 + 1, edge);
        }
        for (int i = 0; i < FIELDS.length; i++) drawLane(g, i, timelineLeft, accent, stage);
        int px = timelineX(playhead);
        g.fill(px, seekY() + 6, px + 1, laneY(5) + laneHeight() / 2 + 1, heading);
        g.fill(px - 3, seekY() + 5, px + 4, seekY() + 7, heading);

        for (int i = 0; i < FIELDS.length; i++)
            drawText(g, animation(FIELDS[i]), fieldX(i % 3), fieldY(i / 3) + 5,
                    fieldInset() - 4, JournalOverlayArt.TEXT);
        if (!error.isEmpty()) {
            int errorY = splitPreview() ? previewTop() : previewBottom() - 16;
            int errorX = splitPreview() ? timelineLeft : x;
            g.fill(errorX + 2, errorY, right - 2, errorY + 14, stage);
            drawText(g, animation(error), errorX + 6, errorY + 3, right - errorX - 12, 0xFFFF9B8F);
        }
        super.renderContents(g, mouseX, mouseY, delta);
        if (!hasChoicePopup() && mouseX >= trackLeft() - 5 && mouseX <= trackRight() + 5) {
            int lane = (int) Math.floor((mouseY - trackY() + laneHeight() / 2.0) / laneHeight());
            if (mouseY >= seekY() - 6 && mouseY <= seekY() + 6)
                g.renderTooltip(font, animation("scrub"), mouseX, mouseY);
            else if (lane > 0 && lane < FIELDS.length && frameAt(mouseX) >= 0)
                g.renderTooltip(font, animation("drag_value"), mouseX, mouseY);
        }
    }

    private int laneY(int lane) { return trackY() + lane * laneHeight(); }

    private void drawLane(GuiGraphics g, int lane, int x, int accent, int stage) {
        int y = laneY(lane);
        if (lane % 2 == 0) g.fill(x, y - laneHeight() / 2, contentRight(), y + laneHeight() / 2,
                stage & 0xFFFFFF | 0x50000000);
        String text = lane == 0 ? animation("keyframes").getString() : animation(FIELDS[lane]).getString();
        g.drawString(font, font.plainSubstrByWidth(text, trackLeft() - x - 8), x + 4, y - 4, JournalOverlayArt.TEXT, false);
        g.fill(trackLeft(), y, trackRight() + 1, y + 1, JournalOverlayArt.edgeColor());
        for (int i = 0; i < frames.size(); i++)
            if (i != selected) marker(g, i, y, lane == 0 ? 3 : 2, JournalOverlayArt.TEXT);
        marker(g, selected, y, lane == 0 ? 4 : 3, accent);
    }

    private void marker(GuiGraphics g, int index, int y, int size, int color) {
        int x = timelineX(frames.get(index).time());
        for (int dy = -size; dy <= size; dy++) {
            int radius = size - Math.abs(dy);
            g.fill(x - radius, y + dy, x + radius + 1, y + dy + 1, color);
        }
    }

    private void drawText(GuiGraphics g, Component text, int x, int y, int width, int color) {
        g.drawString(font, font.plainSubstrByWidth(text.getString(), width), x, y, color, false);
    }

    protected void drawPreview(GuiGraphics g, int x, int y, int w, int h,
                               PopupAnimationProfile.Transform transform, double progress) {
        int alpha = (int) Math.round(transform.opacity() * 255);
        if (alpha <= 3 || transform.scale() == 0) return;
        int opacity = alpha << 24;
        int halfWidth = Math.min(105, w / 3), halfHeight = Math.min(30, h / 3);
        g.pose().pushPose();
        g.pose().translate(x + w / 2.0 + transform.x(), y + h / 2.0 + transform.y(), 0);
        g.pose().mulPose(com.mojang.math.Axis.ZP.rotationDegrees((float) transform.rotation()));
        g.pose().scale((float) transform.scale(), (float) transform.scale(), 1);
        JournalOverlayArt.slab(g, -halfWidth, -halfHeight, halfWidth * 2, halfHeight * 2,
                6, opacity | (JournalOverlayArt.edgeColor() & 0xFFFFFF));
        JournalOverlayArt.slab(g, -halfWidth + 1, -halfHeight + 1, halfWidth * 2 - 2, halfHeight * 2 - 2,
                5, opacity | (JournalOverlayArt.headerColor() & 0xFFFFFF));
        g.drawCenteredString(font, previewTitle(), 0, -4, opacity | 0x00F1EDE5);
        g.pose().popPose();
    }
    protected Component previewTitle() { return animation("preview_sample"); }

    @Override public boolean keyPressed(int key, int scan, int modifiers) {
        if (inputBlocked()) return true;
        if (hasChoicePopup()) return super.keyPressed(key, scan, modifiers);
        if ((modifiers & GLFW.GLFW_MOD_CONTROL) != 0) {
            if (key == GLFW.GLFW_KEY_S) { save(); return true; }
            if (key == GLFW.GLFW_KEY_Z) { history(undo, redo); return true; }
            if (key == GLFW.GLFW_KEY_Y) { history(redo, undo); return true; }
        }
        if (getFocused() instanceof EditBox && (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER)) {
            if (commitFields()) playhead = selectedFrame().time();
            return true;
        }
        if (getFocused() == null) {
            if (key == GLFW.GLFW_KEY_SPACE) { togglePreview(); return true; }
            if (key == GLFW.GLFW_KEY_DELETE) { removeKeyframe(); return true; }
            if (key == GLFW.GLFW_KEY_LEFT) { select(selected - 1); return true; }
            if (key == GLFW.GLFW_KEY_RIGHT) { select(selected + 1); return true; }
        }
        return super.keyPressed(key, scan, modifiers);
    }

    @Override public boolean mouseClicked(double x, double y, int button) {
        if (inputBlocked()) return true;
        if (button != 0 || hasChoicePopup()) return super.mouseClicked(x, y, button);
        if (handleOutsidePress(x, y, button)) return true;
        if (x >= contentX() && x < previewRight() && y >= previewTop() && y < previewBottom()) {
            if (!commitFields()) return true;
            pausePreview();
            setFocused(null);
            beforeDrag = currentClip();
            movingPreview = true;
            return true;
        }
        if (x < trackLeft() - 5 || x > trackRight() + 5) return super.mouseClicked(x, y, button);
        if (y >= seekY() - 8 && y < trackY() - laneHeight() / 2.0) {
            setFocused(null);
            pausePreview();
            if (!commitFields()) return true;
            scrubbing = true;
            playhead = timelineTime(x);
            return true;
        }
        int lane = (int) Math.floor((y - trackY() + laneHeight() / 2.0) / laneHeight());
        if (lane < 0 || lane >= FIELDS.length) return super.mouseClicked(x, y, button);
        int nearest = frameAt(x);
        if (nearest >= 0 && commitFields()) {
            selectFrame(nearest);
            beforeDrag = currentClip();
            draggingFrame = nearest;
            dragProperty = lane;
        } else if (nearest < 0 && commitFields()) {
            setFocused(null);
            pausePreview();
            scrubbing = true;
            playhead = timelineTime(x);
        }
        return true;
    }

    private int frameAt(double x) {
        int nearest = -1;
        double best = 7;
        for (int i = 0; i < frames.size(); i++) {
            double distance = Math.abs(x - timelineX(frames.get(i).time()));
            if (distance < best || (distance == best && i == selected)) {
                best = distance;
                nearest = i;
            }
        }
        return nearest;
    }

    @Override public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        if (button != 0 || (!scrubbing && draggingFrame < 0 && !movingPreview))
            return super.mouseDragged(x, y, button, dx, dy);
        if (movingPreview) {
            if (selectedFrame().time() != playhead) {
                int existing = -1;
                for (int i = 0; i < frames.size(); i++) if (frames.get(i).time() == playhead) existing = i;
                if (existing >= 0) selectFrame(existing);
                else if (!insertKeyframe(false)) return true;
            }
            var key = selectedFrame();
            frames.set(selected, key.x(Math.clamp(key.x() + dx, -256, 256)).y(Math.clamp(key.y() + dy, -256, 256)));
            syncFields();
            return true;
        }
        double time = timelineTime(x);
        if (draggingFrame >= 0) {
            if (dragProperty > 0) {
                var frame = selectedFrame();
                frames.set(selected, switch (dragProperty) {
                    case 1 -> frame.scale(Math.clamp(frame.scale() - dy / 50, 0, 2.5));
                    case 2 -> frame.opacity(Math.clamp(frame.opacity() - dy / 50, 0, 1));
                    case 3 -> frame.x(Math.clamp(frame.x() - dy, -256, 256));
                    case 4 -> frame.y(Math.clamp(frame.y() - dy, -256, 256));
                    default -> frame.rotation(Math.clamp(frame.rotation() - dy * 2, -360, 360));
                });
                time = frame.time();
            } else if (!endpoint()) {
                var frame = selectedFrame();
                double before = Math.nextUp(frames.get(draggingFrame - 1).time());
                double after = Math.nextDown(frames.get(draggingFrame + 1).time());
                time = before <= after ? Math.clamp(time, before, after) : frame.time();
                frames.set(draggingFrame, frame.at(time));
            } else time = selectedFrame().time();
            syncFields();
        }
        playhead = time;
        return true;
    }

    @Override public boolean mouseReleased(double x, double y, int button) {
        if (button == 0 && (scrubbing || draggingFrame >= 0 || movingPreview)) {
            if (beforeDrag != null && !beforeDrag.equals(currentClip())) remember(beforeDrag);
            beforeDrag = null;
            scrubbing = false;
            draggingFrame = -1;
            movingPreview = false;
            return true;
        }
        return super.mouseReleased(x, y, button);
    }

    @Override public void onClose() {
        pausePreview();
        if (pendingInput() || !currentClip().equals(baseline) || otherClipsChanged())
            minecraft.setScreen(new QuestConfirmScreen(this, label("discard_prompt"), label("discard"), () -> closeTo(parent)));
        else closeTo(parent);
    }

    private boolean pendingInput() {
        if (!durationValue.equals(Integer.toString(millis))) return true;
        for (int i = 0; i < values.length; i++) if (!values[i].equals(fieldValue(i))) return true;
        return false;
    }

    private String fieldValue(int index) {
        var frame = selectedFrame();
        return switch (index) {
            case 0 -> timeText(frame.time());
            case 1 -> Double.toString(frame.scale());
            case 2 -> Double.toString(frame.opacity());
            case 3 -> Double.toString(frame.x());
            case 4 -> Double.toString(frame.y());
            default -> Double.toString(frame.rotation());
        };
    }

    private void pausePreview() {
        if (playing) {
            playing = false;
            refreshPlayButton();
        }
    }

    @Override public void renderBackground(GuiGraphics g, int x, int y, float delta) {}
    @Override public boolean isPauseScreen() { return false; }

    @Override protected void renderModalBackground(GuiGraphics g, float delta) {
        if (parent instanceof AnimatedQuestScreen animated) animated.renderContents(g, -10000, -10000, delta);
        else if (parent != null) parent.render(g, -10000, -10000, delta);
    }
}
