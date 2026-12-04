package xtdpotato.xero_quest_journal.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.glfw.GLFW;
import xtdpotato.xero_quest_journal.core.network.AdventureTimeNetwork;
import xtdpotato.xero_quest_journal.core.network.AdventureTimeNetwork.State;

import static xtdpotato.xero_quest_journal.core.network.AdventureTimeNetwork.*;
import static xtdpotato.xero_quest_journal.core.runtime.AdventureTime.clock;
import static xtdpotato.xero_quest_journal.core.runtime.AdventureTime.label;

public final class AdventureTimeScreen extends AnimatedQuestScreen {
    private static final double TURN = Math.PI * 2;
    private static final int SNAP = 25;
    private static final long SECOND = 1_000_000_000L;
    private static final int CAMERA_MILLIS = 1000;
    private static final int[] DIAL_SPECTRUM = {
            0xFFFF827D, 0xFFFFB672, 0xFFFFE585, 0xFF9CE18B, 0xFF69D8D8, 0xFF82AFFF, 0xFFD6A0FF
    };
    private static State state;
    private static double fromTime;
    private static long receivedAt;
    private static int dismissedId;
    private static final UiMotion cameraMotion = new UiMotion(false, System.nanoTime());

    private final AdventureProfileScreen parent;
    private StyledButton confirm, approve, decline;
    private long target = Long.MIN_VALUE;
    private long submitted, nextSound;
    private int localVote;
    private int previousHurt;
    private boolean draggingDial;
    private double dialTicks, lastAngle;
    private int canceledId;
    private boolean cinematic;

    AdventureTimeScreen(AdventureProfileScreen parent) {
        super(label("title"));
        this.parent = parent;
        command("status");
    }

    static void receive(Minecraft game) {
        State next = AdventureTimeNetwork.take();
        if (game.level == null) {
            state = null;
            dismissedId = 0;
            cameraMotion.target(false, System.nanoTime(), 0);
            return;
        }
        if (next == null) return;
        long now = System.nanoTime();
        boolean newVote = next.phase() == VOTE && (state == null || next.id() != state.id());
        fromTime = state != null && state.id() == next.id() && state.phase() == RUNNING
                ? Math.min(displayedTime(game, now), next.current()) : next.current();
        receivedAt = now;
        state = next;
        if (newVote && next.canVote())
            game.gui.setOverlayMessage(label("vote_notice", next.requester()), false);
    }

    private static double displayedTime(Minecraft game, long now) {
        if (state == null || state.phase() != RUNNING) return game.level == null ? 0 : game.level.getDayTime();
        return Mth.lerp(Math.clamp((now - receivedAt) / 100_000_000.0, 0, 1), fromTime, state.current());
    }

    public record CameraView(Vec3 position, float pitch) {}

    public static CameraView camera(Entity entity, Vec3 position, float pitch) {
        var game = Minecraft.getInstance();
        if (entity != game.player) return null;
        long now = System.nanoTime();
        boolean raising = game.screen instanceof AdventureTimeScreen screen && !screen.isClosing()
                && state != null && state.phase() == RUNNING && state.owner();
        int duration = ClientPreferences.get().reducedMotion ? 0 : CAMERA_MILLIS;
        if (cameraMotion.visible() != raising || duration == 0) cameraMotion.target(raising, now, duration);
        else cameraMotion.advance(now, duration);
        if (cameraMotion.position() <= 0) return null;
        double smooth = cameraMotion.eased();
        return new CameraView(position.lerp(new Vec3(entity.getX(), 320, entity.getZ()), smooth),
                Mth.lerp((float) smooth, pitch, 12));
    }

    static boolean hidesHands() { return cameraMotion.visible() || cameraMotion.position() > 0; }

    private int panelWidth() { return Math.min(340, Math.min(width - 12, Math.max(174, width * 53 / 100))); }
    private int left() { return width - panelWidth(); }
    private int centerX() { return left() + panelWidth() / 2; }
    private int centerY() { return height / 2 + 8; }
    private int radius() { return Math.max(12, Math.min(85, Math.min(panelWidth() / 2 - 20, (height - 158) / 2))); }
    @Override protected boolean isModalScreen() { return true; }
    @Override protected boolean modalFadeOnly() { return true; }
    @Override protected int modalHorizontalTravel() { return panelWidth(); }
    @Override protected int exitAnimationMillis() {
        return cinematic && !ClientPreferences.get().reducedMotion ? CAMERA_MILLIS : super.exitAnimationMillis();
    }
    @Override protected int popupScrimColor() { return phase() == RUNNING ? 0x15131620 : 0x48131620; }
    @Override protected Viewport popupBounds() { return viewport(left(), 0, width, height); }
    @Override public boolean isPauseScreen() { return false; }

    @Override protected void renderModalBackground(GuiGraphics g, float delta) {
        if (parent != null && !cinematic)
            parent.render(g, -10000, -10000, delta);
    }

    @Override protected void init() {
        var styles = ButtonStyleSheet.load();
        addRenderableWidget(new EditorIconButton(width - 32, 8, Component.translatable("gui.back"), this::onClose,
                styles, "adventure-time-close", "close").plated());
        confirm = addRenderableWidget(JournalOverlayArt.action(centerX() - 62, height - 35, 124,
                label("confirm"), this::confirmTarget, styles, "adventure-time-confirm", true));
        approve = addRenderableWidget(JournalOverlayArt.action(centerX() - 96, height - 35, 90,
                label("yes"), () -> vote(true), styles, "adventure-time-yes", true));
        decline = addRenderableWidget(JournalOverlayArt.action(centerX() + 6, height - 35, 90,
                label("no"), () -> vote(false), styles, "adventure-time-no", false));
        previousHurt = minecraft.player == null ? 0 : minecraft.player.hurtTime;
        updateButtons();
    }

    private int phase() { return state == null ? IDLE : state.phase(); }
    private boolean supported() {
        var connection = minecraft.getConnection();
        return connection != null && connection.hasChannel(State.TYPE.id());
    }
    private boolean editable() {
        return phase() != VOTE && phase() != RUNNING && supported()
                && System.nanoTime() >= submitted;
    }

    private void updateButtons() {
        if (confirm == null) return;
        boolean selected = editable() && target > worldTime() && !isClosing();
        confirm.active = confirm.visible = selected;
        boolean ballot = phase() == VOTE && state.canVote() && localVote != state.id() && !isClosing();
        approve.active = approve.visible = ballot;
        decline.active = decline.visible = ballot;
    }

    private long worldTime() { return minecraft.level == null ? 0 : minecraft.level.getDayTime(); }

    private void confirmTarget() {
        if (!editable() || target <= worldTime()) return;
        command("request " + target);
        submitted = System.nanoTime() + SECOND;
        target = Long.MIN_VALUE;
        updateButtons();
    }

    private void vote(boolean yes) {
        if (phase() != VOTE || !state.canVote() || localVote == state.id()) return;
        localVote = state.id();
        command("vote " + state.id() + (yes ? " yes" : " no"));
        updateButtons();
    }

    private static void command(String arguments) {
        var connection = Minecraft.getInstance().getConnection();
        if (connection != null && connection.hasChannel(State.TYPE.id()))
            connection.sendCommand("xero_quest time " + arguments);
    }

    @Override public void onClose() {
        if (editable() || phase() == VOTE || phase() == RUNNING || !supported()) {
            cancelOwnedSession();
            draggingDial = false;
            closeTo(parent);
        }
    }

    @Override public void removed() {
        cancelOwnedSession();
        draggingDial = false;
        super.removed();
    }

    private void cancelOwnedSession() {
        if ((phase() == VOTE || phase() == RUNNING) && state.owner() && canceledId != state.id()) {
            canceledId = state.id();
            command("cancel " + state.id());
        }
    }

    @Override public void tick() {
        if (minecraft.player == null) return;
        if (phase() == RUNNING && state.owner()) cinematic = true;
        int hurt = minecraft.player.hurtTime;
        if ((hurt > previousHurt || !minecraft.player.isAlive()) && !isClosing()) onClose();
        previousHurt = hurt;
        if (state != null && state.owner() && state.id() != dismissedId
                && (phase() == INTERRUPTED || phase() == FINISHED && cinematic)) {
            dismissedId = state.id();
            closeTo(parent);
        }
        if (phase() != RUNNING || !state.owner() || isClosing()) {
            nextSound = 0;
        } else {
            long now = System.nanoTime();
            if (nextSound == 0) nextSound = now + SECOND;
            else if (now >= nextSound) {
                nextSound += (1 + (now - nextSound) / SECOND) * SECOND;
                var prefs = ClientPreferences.get();
                var sound = switch (prefs.timeTickSound) {
                    case "note" -> SoundEvents.NOTE_BLOCK_HAT.value();
                    case "off" -> null;
                    default -> SoundEvents.UI_BUTTON_CLICK.value();
                };
                if (sound != null && prefs.timeTickVolume > 0)
                    minecraft.getSoundManager().play(SimpleSoundInstance.forUI(sound, 1F, prefs.timeTickVolume / 100F));
            }
        }
        updateButtons();
    }

    private double angle(double x, double y) {
        return Math.atan2(x - centerX(), centerY() - y);
    }

    @Override public boolean mouseClicked(double x, double y, int button) {
        double distance = Math.hypot(x - centerX(), y - centerY());
        if (button == 0 && !inputBlocked() && editable() && distance >= 9 && distance <= radius() + 7) {
            draggingDial = true;
            dialTicks = Math.max(worldTime(), target);
            lastAngle = angle(x, y);
            return true;
        }
        return super.mouseClicked(x, y, button);
    }

    @Override public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        if (button == 0 && draggingDial) {
            if (editable() && Math.hypot(x - centerX(), y - centerY()) >= 9) {
                double angle = angle(x, y);
                dialTicks += Math.IEEEremainder(angle - lastAngle, TURN) * DAY / TURN;
                lastAngle = angle;
                long now = worldTime();
                dialTicks = Math.clamp(dialTicks, now, now + LIMIT);
                setTarget(Math.round(dialTicks / SNAP) * SNAP);
            }
            return true;
        }
        return super.mouseDragged(x, y, button, dx, dy);
    }

    @Override public boolean mouseReleased(double x, double y, int button) {
        if (button == 0 && draggingDial) {
            draggingDial = false;
            return true;
        }
        return super.mouseReleased(x, y, button);
    }

    @Override public boolean keyPressed(int key, int scan, int modifiers) {
        if (!inputBlocked() && editable() && (key == GLFW.GLFW_KEY_LEFT || key == GLFW.GLFW_KEY_RIGHT)) {
            setTarget(Math.max(worldTime(), target) + (key == GLFW.GLFW_KEY_LEFT ? -500 : 500));
            return true;
        }
        return super.keyPressed(key, scan, modifiers);
    }

    private void setTarget(long value) {
        long now = worldTime();
        target = Math.clamp(value, now, now + LIMIT);
        updateButtons();
    }

    @Override protected void renderContents(GuiGraphics g, int mx, int my, float delta) {
        long now = System.nanoTime();
        int x = left(), center = centerX(), y = centerY(), radius = radius();
        int accent = JournalOverlayArt.accent(), panel = JournalOverlayArt.panelColor();
        int phase = phase();
        double current = displayedTime(minecraft, now);
        long selected = (phase == VOTE || phase == RUNNING) ? state.target() : Math.max(worldTime(), target);
        g.fillGradient(x, 0, width, height, panel,
                JournalOverlayArt.faded(panel, phase == RUNNING ? .88F : .94F));
        g.fill(x, 0, x + 1, height, JournalOverlayArt.edgeColor());
        g.drawCenteredString(font, getTitle(), center, 16, JournalOverlayArt.titleColor());
        drawTime(g, center - panelWidth() / 4, 48, label("current"), clock((long) current));
        drawTime(g, center + panelWidth() / 4, 48, label("target"), clock(selected));
        long days = Math.floorDiv(selected + 6000L, DAY) - Math.floorDiv((long) current + 6000L, DAY);
        g.drawCenteredString(font, days <= 0 ? label("today") : label("days", days),
                center + panelWidth() / 4, 77, JournalOverlayArt.mutedText());
        drawDial(g, center, y, radius, current, selected, accent, panel);

        Component message = !supported() ? label("unsupported") : switch (phase) {
            case VOTE -> label("votes", state.yes(), state.no(), state.voters(), state.seconds());
            case RUNNING -> label("running");
            case FINISHED -> target > worldTime() ? Component.empty() : label("finished");
            case TIED -> target > worldTime() ? Component.empty() : label("tied");
            case REJECTED -> target > worldTime() ? Component.empty() : label("rejected");
            case INTERRUPTED -> target > worldTime() ? Component.empty() : label("interrupted");
            case UNAVAILABLE -> target > worldTime() ? Component.empty() : label("unavailable");
            default -> selected - current >= LIMIT - SNAP ? label("limit") : Component.empty();
        };
        g.drawCenteredString(font, message, center, height - 53, JournalOverlayArt.mutedText());
        super.renderContents(g, mx, my, delta);
    }

    private void drawTime(GuiGraphics g, int x, int y, Component caption, String value) {
        g.drawCenteredString(font, caption, x, y, JournalOverlayArt.mutedText());
        g.pose().pushPose();
        g.pose().translate(x, y + 13, 0);
        g.pose().scale(1.5F, 1.5F, 1);
        g.drawCenteredString(font, Component.literal(value).withStyle(net.minecraft.ChatFormatting.BOLD),
                0, 0, JournalOverlayArt.titleColor());
        g.pose().popPose();
    }

    private void drawDial(GuiGraphics g, int x, int y, int r, double current, long selected, int accent, int panel) {
        disc(g, x, y, r + 5, JournalOverlayArt.edgeColor());
        disc(g, x, y, r + 3, JournalOverlayArt.headerColor());
        disc(g, x, y, r - 4, JournalOverlayArt.mix(panel, 0xFF0E1620, .44F));
        // The two semicircles distinguish daylight from night even on monochrome palettes.
        for (int row = -r + 5; row < 0; row++) {
            int span = (int) Math.sqrt((r - 4) * (r - 4) - row * row);
            g.fill(x - span, y + row, x + span + 1, y + row + 1, JournalOverlayArt.mix(panel, accent, .17F));
        }
        double start = rotation(current);
        double sweep = Math.clamp((selected - current) / DAY, 0, 1) * TURN;
        if (sweep > 0) {
            int samples = Math.max(1, (int) Math.ceil(sweep * (r - 5) / 1.5));
            for (int i = 0; i <= samples; i++) {
                double fraction = (double) i / samples;
                dot(g, x, y, r - 5, start + sweep * fraction, 3, spectrum(fraction));
            }
        }
        for (int hour = 0; hour < 24; hour++) {
            boolean cardinal = hour % 6 == 0;
            dot(g, x, y, r - 1, hour * TURN / 24, cardinal ? 4 : 2,
                    cardinal ? JournalOverlayArt.titleColor() : JournalOverlayArt.mutedText());
        }
        if (r >= 34) {
            int d = r - 18, color = JournalOverlayArt.mutedText();
            g.drawCenteredString(font, "12", x, y - d - 4, color);
            g.drawCenteredString(font, "18", x + d, y - 4, color);
            g.drawCenteredString(font, "00", x, y + d - 4, color);
            g.drawCenteredString(font, "06", x - d, y - 4, color);
        }
        if (sweep > 0 && phase() != RUNNING) hand(g, x, y, r * 3 / 5, start, JournalOverlayArt.mutedText(), 2);
        hand(g, x, y, r - 10, phase() == RUNNING ? start : rotation(selected), accent, 3);
        disc(g, x, y, 5, JournalOverlayArt.titleColor());
        disc(g, x, y, 2, panel);
    }

    private static double rotation(double ticks) {
        double turns = (ticks - 6000) / DAY;
        return (turns - Math.floor(turns)) * TURN;
    }

    private static int spectrum(double fraction) {
        double index = fraction * (DIAL_SPECTRUM.length - 1);
        int stop = Math.min((int) index, DIAL_SPECTRUM.length - 2);
        return JournalOverlayArt.mix(DIAL_SPECTRUM[stop], DIAL_SPECTRUM[stop + 1], (float) (index - stop));
    }

    private static void hand(GuiGraphics g, int x, int y, int length, double angle, int color, int size) {
        for (int step = 0; step <= length; step++)
            dot(g, x, y, step, angle, size, color);
        dot(g, x, y, length, angle, size + 3, color);
    }

    private static void dot(GuiGraphics g, int x, int y, int distance, double angle, int size, int color) {
        int px = x + (int) Math.round(distance * Math.sin(angle)) - size / 2;
        int py = y - (int) Math.round(distance * Math.cos(angle)) - size / 2;
        g.fill(px, py, px + size, py + size, color);
    }

    private static void disc(GuiGraphics g, int x, int y, int radius, int color) {
        for (int dy = -radius; dy <= radius; dy++) {
            int span = (int) Math.sqrt(radius * radius - dy * dy);
            g.fill(x - span, y + dy, x + span + 1, y + dy + 1, color);
        }
    }
}
