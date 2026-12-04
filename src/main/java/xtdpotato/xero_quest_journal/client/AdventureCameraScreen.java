package xtdpotato.xero_quest_journal.client;

import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.glfw.GLFW;
import xtdpotato.xero_quest_journal.core.network.AdventureProfileNetwork;
import xtdpotato.xero_quest_journal.core.network.QuestClientInbox;
import xtdpotato.xero_quest_journal.core.runtime.AdventureLooks;

import java.nio.file.Files;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

import static xtdpotato.xero_quest_journal.client.AdventureProfileScreen.text;

public final class AdventureCameraScreen extends AnimatedQuestScreen {
    private static final String[] TABS = {"lens", "pose", "face"};
    private static final String[][] MODES = {{"stand", "think", "hips"}, {"neutral", "wink", "confident"}};
    private static final int TAB_MIN_X = 42, TAB_MIN_Y = 10, PANEL_WIDTH = 184, PANEL_TOP = 40;
    private static final int LENS_HEIGHT = 106, CHOICES_HEIGHT = 84;
    private static final DateTimeFormatter FILE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH.mm.ss_SSS");
    private final Screen parent;
    private final boolean portraitMode;
    private final ButtonStyleSheet styles = ButtonStyleSheet.load();
    private final ClientQuestPlayers faces = new ClientQuestPlayers();
    private final UiMotion controls = new UiMotion(false, System.nanoTime());
    private int tab = -1, pose, face;
    private boolean started, previousHideGui, hidden, faceCamera = true, hideSelf, hideName;
    private boolean orbit, movingTabs, capture;
    private double dragX, dragY;
    private float yaw, pitch, distance = 3.2F, offsetX, offsetY;
    private Vec3 anchor;
    private String photo = "", status = "";
    private long uploadToken, statusUntil;

    AdventureCameraScreen(Screen parent, boolean portraitMode) {
        super(text("camera"));
        this.parent = parent;
        this.portraitMode = portraitMode;
    }

    static AdventureCameraScreen current() {
        var game = Minecraft.getInstance();
        return game.screen instanceof AdventureCameraScreen camera && camera.started && game.player != null
                ? camera : null;
    }

    public record View(Vec3 position, float yaw, float pitch) {}

    public static View viewFor(LivingEntity entity) {
        var camera = current();
        var game = Minecraft.getInstance();
        if (camera == null || entity != game.player || camera.anchor == null) return null;
        var right = Vec3.directionFromRotation(0, camera.yaw + 90);
        var focus = camera.anchor.add(right.scale(camera.offsetX)).add(0, camera.offsetY, 0);
        var dir = Vec3.directionFromRotation(camera.pitch, camera.yaw);
        var position = focus.subtract(dir.scale(camera.distance));
        var hit = game.level.clip(new ClipContext(focus, position, ClipContext.Block.VISUAL,
                ClipContext.Fluid.NONE, entity));
        if (hit.getType() != HitResult.Type.MISS) {
            double limit = Math.max(.18, focus.distanceTo(hit.getLocation()) - .12);
            position = focus.subtract(dir.scale(limit));
        }
        return new View(position, camera.yaw, camera.pitch);
    }

    public static void shapePlayer(PlayerModel<?> model, LivingEntity entity) {
        var camera = current();
        if (camera == null || entity != Minecraft.getInstance().player) return;
        if (camera.faceCamera) {
            model.head.yRot = Mth.wrapDegrees(camera.yaw + 180 - entity.yBodyRot) * Mth.DEG_TO_RAD;
            model.head.xRot = -camera.pitch * Mth.DEG_TO_RAD * .55F;
        }
        if (camera.pose == 1) {
            model.rightArm.xRot = -1.6F;
            model.rightArm.yRot = -.34F;
            model.rightArm.zRot = .34F;
            model.leftArm.xRot = -.42F;
            model.head.zRot = -.12F;
        } else if (camera.pose == 2) {
            model.rightArm.xRot = -.35F;
            model.leftArm.xRot = -.35F;
            model.rightArm.zRot = .42F;
            model.leftArm.zRot = -.42F;
        }
        if (camera.face == 1) {
            model.head.xRot -= .12F;
            model.head.zRot -= .22F;
        } else if (camera.face == 2) {
            model.head.xRot -= .23F;
            model.head.zRot += .16F;
        }
        model.hat.copyFrom(model.head);
        model.rightSleeve.copyFrom(model.rightArm);
        model.leftSleeve.copyFrom(model.leftArm);
    }

    static int expressionFor(AbstractClientPlayer player) {
        var camera = current();
        return camera != null && !camera.hideSelf && player == Minecraft.getInstance().player ? camera.face : 0;
    }

    boolean hidesPlayer() { return hideSelf; }
    boolean hidesName() { return hideName; }
    @Override public boolean isPauseScreen() { return false; }
    @Override protected boolean isModalScreen() { return true; }
    @Override protected boolean modalFadeOnly() { return true; }
    @Override protected boolean dismissOnClickOutside() { return false; }
    @Override protected int popupScrimColor() { return 0; }
    @Override public void onClose() { orbit = movingTabs = false; closeTo(parent); }

    @Override protected void init() {
        if (minecraft.player == null) return;
        if (!started) {
            previousHideGui = minecraft.options.hideGui;
            minecraft.options.hideGui = true;
            started = true;
            resetView();
        }
        rebuild();
    }

    @Override public void removed() {
        if (started && minecraft != null) minecraft.options.hideGui = previousHideGui;
        if (movingTabs) ClientPreferences.get().save();
        started = orbit = movingTabs = false;
        super.removed();
    }

    @Override public void tick() {
        super.tick();
        if (minecraft.player == null || minecraft.level == null) {
            minecraft.setScreen(null);
            return;
        }
        if (uploadToken != 0) {
            var result = QuestClientInbox.takeAdventureLook();
            if (result != null && result.token() == uploadToken) {
                uploadToken = 0;
                notice(result.result());
                if (parent instanceof AdventureProfileScreen profile && result.result().equals("saved"))
                    profile.appearanceChanged();
                rebuild();
            }
        }
        if (isClosing() || !minecraft.isWindowActive()) return;
        long window = minecraft.getWindow().getWindow();
        float speed = .045F * distance;
        if (GLFW.glfwGetKey(window, GLFW.GLFW_KEY_A) == GLFW.GLFW_PRESS) offsetX -= speed;
        if (GLFW.glfwGetKey(window, GLFW.GLFW_KEY_D) == GLFW.GLFW_PRESS) offsetX += speed;
        if (GLFW.glfwGetKey(window, GLFW.GLFW_KEY_W) == GLFW.GLFW_PRESS) offsetY += speed;
        if (GLFW.glfwGetKey(window, GLFW.GLFW_KEY_S) == GLFW.GLFW_PRESS) offsetY -= speed;
        offsetX = Math.clamp(offsetX, -2F, 2F);
        offsetY = Math.clamp(offsetY, -1.5F, 2F);
    }

    private void resetView() {
        if (minecraft.player == null) return;
        anchor = minecraft.player.getEyePosition().add(0, -.38, 0);
        yaw = Mth.wrapDegrees(minecraft.player.getYRot() + 180);
        pitch = 7F;
        distance = portraitMode ? 2.15F : 3.2F;
        offsetX = offsetY = 0;
    }

    private int maxTabX() { return Math.max(0, width - TAB_MIN_X - PANEL_WIDTH - 42); }
    private int maxTabY() { return Math.max(0, height - TAB_MIN_Y - PANEL_TOP - LENS_HEIGHT - 85); }
    private int tabX() { return TAB_MIN_X + Math.clamp(ClientPreferences.get().photoTabsXPercent, 0, 100) * maxTabX() / 100; }
    private int tabY() { return TAB_MIN_Y + Math.clamp(ClientPreferences.get().photoTabsYPercent, 0, 100) * maxTabY() / 100; }
    private int panelHeight() { return tab == 0 ? LENS_HEIGHT : CHOICES_HEIGHT; }

    private void switchTab(int next) {
        tab = tab == next ? -1 : next;
        controls.target(false, System.nanoTime(), 0);
        controls.target(true, System.nanoTime(), popupAnimationMillis());
        rebuild();
    }

    private void rebuild() {
        clearWidgets();
        if (hidden) return;
        int left = tabX(), top = tabY();
        for (int i = 0; i < TABS.length; i++) {
            int next = i;
            var key = text("camera_" + TABS[i]);
            addRenderableWidget(new EditorIconButton(left + i * 31, top, key, () -> switchTab(next),
                    styles, "camera-tab-" + i, "photo_" + TABS[i]).plated());
        }
        addRenderableWidget(new EditorIconButton(left + 93, top, text("camera_move"), () -> {
            var settings = ClientPreferences.get();
            settings.photoTabsXPercent = settings.photoTabsYPercent = 0;
            settings.save();
            rebuild();
        }, styles, "camera-move", "photo_move").plated());
        button(width - 35, 10, "close", "photo_close", this::onClose);
        button(10, height / 2 - 42, "camera_zoom_in", "photo_plus", () -> zoom(-.4));
        button(10, height / 2 + 19, "camera_zoom_out", "photo_minus", () -> zoom(.4));
        button(width - 93, height - 35, "camera_reset", "photo_reset", this::resetView);
        button(width - 64, height - 35, "camera_hide", "photo_hide", this::toggleUi);
        button(width - 35, height - 35, "camera_shutter", "photo_camera", () -> capture = true);
        int panelTop = top + PANEL_TOP;
        if (tab == 0) {
            toggle(left + 6, panelTop + 21, "camera_facing", faceCamera, () -> faceCamera = !faceCamera);
            toggle(left + 6, panelTop + 48, "camera_self", hideSelf, () -> hideSelf = !hideSelf);
            toggle(left + 6, panelTop + 75, "camera_privacy", hideName, () -> hideName = !hideName);
        } else if (tab > 0) {
            for (int i = 0; i < 3; i++) {
                int choice = i;
                String mode = MODES[tab - 1][i];
                var button = new StyledButton(left + 6 + i * 59, panelTop + 22, 54, 55, text("camera_" + mode),
                        ignored -> { if (tab == 1) pose = choice; else face = choice; }, styles, "camera-" + mode, "overlay-action") {
                    @Override protected void renderSurface(GuiGraphics g, ButtonStyle style, int background, int border) {
                        boolean selected = (tab == 1 ? pose : face) == choice;
                        JournalOverlayArt.rounded(g, getX(), getY(), getWidth(), getHeight(), 5,
                                JournalOverlayArt.listSurface(selected, isHoveredOrFocused()));
                        if (selected) g.renderOutline(getX() + 1, getY() + 1, getWidth() - 2,
                                getHeight() - 2, JournalOverlayArt.titleColor());
                    }
                    @Override protected void renderContent(GuiGraphics g, ButtonStyle style, int color) {
                        PhotoIcons.draw(g, "photo_" + mode, getX() + 19, getY() + 7, 16, JournalOverlayArt.titleColor());
                        var lines = font.split(getMessage(), getWidth() - 4);
                        int top = getY() + (lines.size() == 1 ? 37 : 32);
                        for (int i = 0; i < Math.min(2, lines.size()); i++) {
                            var line = lines.get(i);
                            g.drawString(font, line, getX() + (getWidth() - font.width(line)) / 2,
                                    top + i * 9, JournalOverlayArt.titleColor(), false);
                        }
                    }
                };
                button.setTooltip(Tooltip.create(button.getMessage()));
                addRenderableWidget(button);
            }
        }
        if (!photo.isEmpty() && AdventureLookScreen.supported(minecraft)) {
            var use = JournalOverlayArt.action(width - 259, height - 35, 159, text("camera_use"),
                    this::applyPhoto, styles, "camera-use", true);
            use.active = uploadToken == 0;
            addRenderableWidget(use);
        }
    }

    private void toggle(int x, int y, String label, boolean value, Runnable change) {
        addRenderableWidget(new StyledButton(x, y, PANEL_WIDTH - 12, 24, text(label), ignored -> {
            change.run();
            rebuild();
        }, styles, "camera-" + label, "overlay-action") {
            @Override protected void renderSurface(GuiGraphics g, ButtonStyle style, int background, int border) {
                JournalOverlayArt.rounded(g, x, y, getWidth(), getHeight(), 4, isHoveredOrFocused()
                        ? JournalOverlayArt.listSurface(false, true) : JournalOverlayArt.CONTROL_PLATE);
            }
            @Override protected void renderContent(GuiGraphics g, ButtonStyle style, int color) {
                g.drawString(font, getMessage(), x + 7, y + 8, JournalOverlayArt.titleColor(), false);
                int track = x + getWidth() - 32;
                JournalOverlayArt.rounded(g, track, y + 6, 26, 12, 6, value ? JournalOverlayArt.accent()
                        : JournalOverlayArt.panelColor());
                JournalOverlayArt.rounded(g, track + (value ? 15 : 2), y + 8, 8, 8, 4,
                        value ? JournalOverlayArt.panelColor() : JournalOverlayArt.mutedText());
            }
        });
    }

    private void button(int x, int y, String key, String icon, Runnable action) {
        addRenderableWidget(new EditorIconButton(x, y, text(key), action, styles, "camera-" + key, icon).plated());
    }

    private void notice(String key) {
        status = key;
        statusUntil = System.nanoTime() + 3_000_000_000L;
    }

    private void applyPhoto() {
        if (photo.isEmpty() || !AdventureLookScreen.supported(minecraft)) return;
        if (parent instanceof AdventureLookScreen look) {
            look.upload(photo);
            closeTo(look);
        } else {
            uploadToken = AdventureLookScreen.send(AdventureProfileNetwork.PHOTO, "", false, photo, null);
            rebuild();
        }
    }

    private void zoom(double change) { distance = Math.clamp((float) (distance + change), .65F, 6F); }

    private void toggleUi() {
        if (movingTabs) ClientPreferences.get().save();
        hidden = !hidden;
        orbit = movingTabs = false;
        rebuild();
    }

    @Override protected void renderModalBackground(GuiGraphics g, float delta) {
        g.flush();
        if (capture) {
            capture = false;
            var image = Screenshot.takeScreenshot(minecraft.getMainRenderTarget());
            photo = AdventurePortrait.crop(image);
            if (portraitMode) {
                image.close();
                notice("camera_captured");
            } else {
                var file = minecraft.gameDirectory.toPath().resolve("screenshots").resolve(
                        "xero_" + FILE_TIME.format(LocalDateTime.now()) + ".png");
                Util.ioPool().execute(() -> {
                    try (image) {
                        Files.createDirectories(file.getParent());
                        image.writeToFile(file);
                        minecraft.execute(() -> notice("camera_saved"));
                    } catch (Exception ex) {
                        minecraft.execute(() -> notice("camera_failed"));
                    }
                });
            }
            rebuild();
        }
    }

    @Override protected void renderContents(GuiGraphics g, int mx, int my, float delta) {
        if (hidden) return;
        int left = tabX(), top = tabY();
        int color = JournalOverlayArt.titleColor();
        if (tab >= 0) {
            controls.advance(System.nanoTime(), popupAnimationMillis());
            float opacity = controls.eased();
            JournalOverlayArt.rounded(g, left, top + PANEL_TOP, PANEL_WIDTH, panelHeight(), 6,
                    JournalOverlayArt.faded(JournalOverlayArt.headerColor(), opacity * .92F));
            g.drawString(font, text("camera_" + TABS[tab]).withStyle(ChatFormatting.BOLD), left + 9, top + PANEL_TOP + 7,
                    JournalOverlayArt.faded(color, opacity), false);
            int start = left + tab * 31;
            g.fill(start + 5, top + 22, start + 19, top + 23, color);
        }
        for (int i = 0; i < 3; i++) g.drawCenteredString(font, "F" + (i + 1), left + i * 31 + 12, top + 28,
                JournalOverlayArt.mutedText());
        if (!hideName && minecraft.player != null) {
            String account = minecraft.player.getName().getString();
            g.drawString(font, account, width - (photo.isEmpty() ? 13 : 47) - font.width(account),
                    height - 53, 0xFFECECEC, true);
        }
        int track = height / 2 - 17;
        g.fill(21, track, 23, track + 34, JournalOverlayArt.mutedText());
        int knob = track + (int) ((distance - .65F) * 34 / 5.35F);
        JournalOverlayArt.rounded(g, 18, knob - 3, 8, 7, 3, color);
        if (portraitMode) {
            int half = Math.min(width, height) * 32 / 100;
            int l = width / 2 - half, t = height / 2 - half;
            int r = width / 2 + half, b = height / 2 + half;
            for (int x : new int[]{l, r - 11}) for (int y : new int[]{t, b - 11}) {
                int dx = x == l ? l : r - 1, dy = y == t ? t : b - 1;
                g.fill(x, dy, x + 11, dy + 1, color);
                g.fill(dx, y, dx + 1, y + 11, color);
            }
        }
        if (System.nanoTime() < statusUntil)
            g.drawString(font, text(status), 10, height - 64, color, true);
        if (!photo.isEmpty()) {
            AdventurePortrait.draw(g, faces, minecraft.player.getUUID(), new AdventureLooks.Appearance(
                    AdventureLooks.PHOTO, "", photo), width - 40, height - 83, 32);
        }
        super.renderContents(g, mx, my, delta);
    }

    @Override public boolean mouseClicked(double x, double y, int button) {
        if (inputBlocked()) return true;
        if (button == 2) { resetView(); return true; }
        if (!hidden && button == 0 && x >= tabX() + 93 && x < tabX() + 117 && y >= tabY() && y < tabY() + 24) {
            movingTabs = true;
            dragX = x - tabX();
            dragY = y - tabY();
            return true;
        }
        if (super.mouseClicked(x, y, button)) return true;
        if (button == 0 || button == 1) {
            if (!hidden && tab >= 0 && x >= tabX() && x < tabX() + PANEL_WIDTH
                    && y >= tabY() + PANEL_TOP && y < tabY() + PANEL_TOP + panelHeight()) return true;
            orbit = true;
            return true;
        }
        return false;
    }

    @Override public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        if (movingTabs && button == 0) {
            var settings = ClientPreferences.get();
            settings.photoTabsXPercent = (int) Math.round(Math.clamp((x - dragX - TAB_MIN_X) / Math.max(1, maxTabX()), 0, 1) * 100);
            settings.photoTabsYPercent = (int) Math.round(Math.clamp((y - dragY - TAB_MIN_Y) / Math.max(1, maxTabY()), 0, 1) * 100);
            rebuild();
            return true;
        }
        if (orbit) {
            yaw = Mth.wrapDegrees(yaw - (float) dx * .8F);
            pitch = Math.clamp(pitch + (float) dy * .72F, -80F, 80F);
            return true;
        }
        return super.mouseDragged(x, y, button, dx, dy);
    }

    @Override public boolean mouseReleased(double x, double y, int button) {
        if (movingTabs && button == 0) {
            movingTabs = false;
            ClientPreferences.get().save();
            return true;
        }
        if (orbit) { orbit = false; return true; }
        return super.mouseReleased(x, y, button);
    }

    @Override public boolean mouseScrolled(double x, double y, double h, double v) {
        if (!inputBlocked()) zoom(-v * .32);
        return true;
    }

    @Override public boolean keyPressed(int key, int scan, int mods) {
        if (inputBlocked()) return true;
        if (key == GLFW.GLFW_KEY_H && Screen.hasControlDown()) { toggleUi(); return true; }
        if (key >= GLFW.GLFW_KEY_F1 && key <= GLFW.GLFW_KEY_F3) {
            if (hidden) toggleUi();
            switchTab(key - GLFW.GLFW_KEY_F1);
            return true;
        }
        if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) { capture = true; return true; }
        return super.keyPressed(key, scan, mods);
    }

}
