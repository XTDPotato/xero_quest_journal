package xtdpotato.xero_quest_journal.smoke;

import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Checkbox;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.client.gui.components.MultilineTextField;
import net.minecraft.client.gui.components.Whence;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Style;
import org.lwjgl.glfw.GLFW;
import xtdpotato.xero_quest_journal.client.*;
import xtdpotato.xero_quest_journal.core.mailbox.MailClipboardCodec;
import xtdpotato.xero_quest_journal.core.mailbox.MailboxRuntime;

import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletableFuture;

final class MailBodyEditorRegression {
    private static final String RICH = "<b>Bold</b> <i>Italic</i> <u>Underlined</u> <s>Strike</s>"
            + "<br><span style=\"color:#31af62\">Green</span>\nSecond line";
    private static int stage, wait;
    private static MailComposeScreen composer;
    private static QuestTextEditorScreen rich;
    private static String baseline, beforeRich, mailId;
    private static CompletableFuture<Void> editPermission;
    private static final Path OUTPUT = Path.of("..", "build", "verification");

    static boolean tick(Minecraft game) throws Exception {
        if (--wait > 0) return false;
        wait = 8;
        switch (stage) {
            case 0 -> {
                ClientPreferences.get().reducedMotion = true;
                ClientPreferences.get().mailDraft = null;
                scale(game, 2);
                var server = game.getSingleplayerServer();
                var playerId = game.player.getUUID();
                editPermission = CompletableFuture.runAsync(() -> {
                    var player = server.getPlayerList().getPlayer(playerId);
                    try {
                        server.getCommands().getDispatcher().execute(
                                "xero_quest edit_mode " + player.getGameProfile().getName() + " true",
                                server.createCommandSourceStack());
                    } catch (com.mojang.brigadier.exceptions.CommandSyntaxException failure) {
                        throw new IllegalStateException(failure);
                    }
                    require(MailboxRuntime.canEdit(player), "Server player is missing mail author permissions");
                }, server);
                var constructor = MailComposeScreen.class.getDeclaredConstructor(MailboxScreen.class);
                constructor.setAccessible(true);
                composer = constructor.newInstance(new MailboxScreen());
                game.setScreen(composer);
                baseline = body().getValue();
                require(baseline.isEmpty() && !button("mail-body-undo").active
                        && !button("mail-body-redo").active, "Initial history should be empty");
                composer.setFocused(body());
                require(composer.charTyped('A', 0), "Body typing was not handled");
                require(body().getValue().equals("A") && button("mail-body-undo").active,
                        "Typing did not update history");
                composer.keyPressed(GLFW.GLFW_KEY_Z, 0, GLFW.GLFW_MOD_CONTROL);
                require(body().getValue().equals(baseline) && button("mail-body-redo").active,
                        "Ctrl+Z did not undo typing");
                composer.keyPressed(GLFW.GLFW_KEY_Z, 0, GLFW.GLFW_MOD_CONTROL | GLFW.GLFW_MOD_SHIFT);
                require(body().getValue().equals("A"), "Ctrl+Shift+Z did not redo typing");
                game.keyboardHandler.setClipboard(" pasted");
                // Vanilla's paste shortcut polls GLFW; exercise the same insertion path without OS input.
                var textField = MultiLineEditBox.class.getDeclaredField("textField");
                textField.setAccessible(true);
                ((net.minecraft.client.gui.components.MultilineTextField) textField.get(body()))
                        .insertText(game.keyboardHandler.getClipboard());
                require(body().getValue().equals("A pasted"), "Paste did not enter the body");
                button("mail-body-undo").onPress();
                require(body().getValue().equals("A"), "Undo button did not undo paste");
                composer.keyPressed(GLFW.GLFW_KEY_Y, 0, GLFW.GLFW_MOD_CONTROL);
                require(body().getValue().equals("A pasted"), "Ctrl+Y did not redo paste");
                composer.keyPressed(GLFW.GLFW_KEY_Z, 0, GLFW.GLFW_MOD_CONTROL);
                composer.charTyped('B', 0);
                require(body().getValue().equals("AB") && !button("mail-body-redo").active,
                        "New edit did not invalidate redo");
                ((EditBox) field(composer, "subject")).setValue("Rich mail");
                composer.setFocused((EditBox) field(composer, "subject"));
                composer.keyPressed(GLFW.GLFW_KEY_Z, 0, GLFW.GLFW_MOD_CONTROL);
                require(body().getValue().equals("AB"), "Subject shortcut changed the body");
                scale(game, 4);
            }
            case 1 -> {
                require(composer.width == 480 && composer.height == 270, "GUI scale 4 was not applied");
                require(body().getValue().equals("AB"), "Resize lost the body");
                button("mail-body-undo").onPress();
                require(body().getValue().equals("A"), "Resize lost undo history");
                button("mail-body-redo").onPress();
                require(body().getValue().equals("AB"), "Resize lost redo history");
                checkLayout();
                capture(game, "mail-compose-1920-scale4");
                beforeRich = body().getValue();
                button("mail-body-editor").onPress();
                require(game.screen instanceof QuestTextEditorScreen, "Mail did not use the task rich editor");
                rich = (QuestTextEditorScreen) game.screen;
                require(editor().getValue().equals(beforeRich), "Rich editor did not receive the body");
                for (String id : List.of("bold", "italic", "underline", "strike", "break", "color"))
                    require(button("layout.rich_" + id).visible, "Missing shared style tool: " + id);
                editor().setValue("Cancelled");
                rich.onClose();
                require(game.screen == composer && body().getValue().equals(beforeRich),
                        "Cancelling the rich editor changed the body");
                button("mail-body-editor").onPress();
                rich = (QuestTextEditorScreen) game.screen;
                editor().setValue("Text");
                button("layout.rich_bold").onPress();
                require(editor().getValue().equals("Text<b></b>"), "Shared bold tool did not work");
                editor().setValue(RICH);
                rich.keyPressed(GLFW.GLFW_KEY_Z, 0, GLFW.GLFW_MOD_CONTROL);
                require(editor().getValue().equals("Text<b></b>"), "Rich editor undo did not work");
                rich.keyPressed(GLFW.GLFW_KEY_Y, 0, GLFW.GLFW_MOD_CONTROL);
                require(editor().getValue().equals(RICH), "Rich editor redo did not work");
                editor().setValue("Alpha Beta Gamma");
                select(editor(), 6, 10);
                button("layout.rich_bold").onPress();
                require(editor().getValue().equals("Alpha <b>Beta</b> Gamma"),
                        "Bold tool did not wrap the selected text");
                require(selectedText(editor()).equals("Beta"), "Formatting did not preserve the selection");
                button("layout.rich_italic").onPress();
                require(editor().getValue().equals("Alpha <b><i>Beta</i></b> Gamma"),
                        "Italic tool did not wrap the preserved selection");
                require(selectedText(editor()).equals("Beta"), "Second format lost the selected text");
                editor().setValue("x".repeat(8192));
                button("layout.rich_bold").onPress();
                require(editor().getValue().length() == 8192, "Style tool exceeded the mail limit");
                editor().setValue(RICH);
            }
            case 2 -> {
                capture(game, "mail-body-rich-1920-scale4");
                button("rich-save").onPress();
                require(game.screen == composer && body().getValue().equals(RICH),
                        "Saving rich text did not refill the mail body");
                button("mail-body-undo").onPress();
                require(body().getValue().equals(beforeRich), "Rich save was not a single inline undo step");
                button("mail-body-undo").onPress();
                require(body().getValue().equals("A"), "Returning from rich editor lost earlier history");
                button("mail-body-redo").onPress();
                button("mail-body-redo").onPress();
                require(body().getValue().equals(RICH), "Inline redo lost rich styles");
                var content = QuestRichText.parse(RICH, Style.EMPTY);
                require(content.getString().equals("Bold Italic Underlined Strike\nGreen\nSecond line"),
                        "Styled mail parsed as raw markup");
                require(content.getSiblings().getFirst().getStyle().isBold()
                                && content.getSiblings().stream().anyMatch(s -> s.getStyle().isItalic())
                                && content.getSiblings().stream().anyMatch(s -> s.getStyle().isUnderlined())
                                && content.getSiblings().stream().anyMatch(s -> s.getStyle().isStrikethrough())
                                && content.getSiblings().stream().anyMatch(s -> s.getStyle().getColor() != null
                                && s.getStyle().getColor().getValue() == 0x31af62),
                        "Mail styles were lost");
                ((EditBox) field(composer, "recipient")).setValue(game.player.getGameProfile().getName());
                button("mail-compose-copy").onPress();
                var imported = MailClipboardCodec.parse(game.keyboardHandler.getClipboard());
                require(imported.draft().body().equals(RICH), "Portable mail lost rich markup");
                scale(game, 2);
            }
            case 3 -> {
                capture(game, "mail-compose-1920");
                require(body().getValue().equals(RICH), "Second resize lost rich body");
                checkLayout();
                var subject = (EditBox) field(composer, "subject");
                subject.setValue("");
                click(composer, button("mail-compose-send"));
                require(field(composer, "invalidWidget") == subject && field(composer, "pending") == null,
                        "Invalid subject did not block send");
                subject.setValue("Rich mail");
                click(composer, button("mail-compose-copy"));
                click(composer, button("mail-compose-cancel"));
                require((boolean) field(composer, "confirmClose"), "Cancel did not ask about the draft");
            }
            case 4 -> {
                if (!editPermission.isDone()) return false;
                editPermission.join();
                capture(game, "mail-compose-draft-1920");
                clickDraftAction(composer, 2);
                require(!(boolean) field(composer, "confirmClose") && body().getValue().equals(RICH),
                        "Continuing the draft lost mail content");
                click(composer, button("mail-compose-cancel"));
                clickDraftAction(composer, 0);
                require(game.screen instanceof MailboxScreen && ClientPreferences.get().mailDraft.body().equals(RICH),
                        "Saving the draft did not preserve the message");
                game.setScreen(composer);
                mailId = (String) field(composer, "id");
                click(composer, button("mail-compose-send"));
            }
            case 5 -> {
                if (game.screen == composer && field(composer, "pending") == null)
                    throw new AssertionError("Mail send rejected: "
                            + ((net.minecraft.network.chat.Component) field(composer, "feedback")).getString());
                if (ClientMailbox.messages().stream().noneMatch(mail -> mail.id().equals(mailId))) return false;
                require(game.screen instanceof MailboxScreen && ClientPreferences.get().mailDraft == null,
                        "Successful send did not return to inbox and clear the draft");
                var mailbox = new MailboxScreen(null, mailId);
                game.setScreen(mailbox);
                require(ClientMailbox.messages().stream().filter(mail -> mail.id().equals(mailId)).findFirst()
                        .orElseThrow().body().equals(RICH), "Delivery lost rich markup");
                var bottom = MailboxScreen.class.getDeclaredMethod("bodyBottom", MailboxRuntime.View.class);
                bottom.setAccessible(true);
                var viewport = MailboxScreen.class.getDeclaredMethod("detailViewport");
                viewport.setAccessible(true);
                Object bounds = viewport.invoke(mailbox);
                var left = bounds.getClass().getDeclaredMethod("left");
                var right = bounds.getClass().getDeclaredMethod("right");
                left.setAccessible(true); right.setAccessible(true);
                int available = (int) right.invoke(bounds) - (int) left.invoke(bounds);
                int lines = game.font.split(QuestRichText.parse(RICH, Style.EMPTY),
                        Math.max(40, (int) (available / 1.2F))).size();
                int expected = 122 + lines * ((int) Math.ceil(game.font.lineHeight * 1.2F) + 2);
                require((int) bottom.invoke(mailbox, field(mailbox, "selected")) == expected,
                        "Mailbox scroll height did not use styled text");
            }
            case 6 -> {
                capture(game, "mail-body-styled-reading-1920");
                game.setScreen(composer);
                button("mail-body-editor").onPress();
                rich = (QuestTextEditorScreen) game.screen;
            }
            case 7 -> {
                capture(game, "mail-body-rich-1920");
                return true;
            }
            default -> throw new AssertionError("Unknown mail body stage " + stage);
        }
        stage++;
        return false;
    }

    private static void checkLayout() throws Exception {
        var subject = (EditBox) field(composer, "subject");
        for (String id : List.of("mail-body-undo", "mail-body-redo", "mail-body-editor")) {
            var b = button(id);
            require(b.getX() >= body().getX() && b.getRight() <= body().getRight()
                            && b.getBottom() <= body().getY() && b.getY() >= subject.getBottom(),
                    "Body toolbar overlaps adjacent controls");
        }
        var controls = composer.children().stream().filter(AbstractWidget.class::isInstance)
                .map(AbstractWidget.class::cast).filter(widget -> widget.visible).toList();
        for (int i = 0; i < controls.size(); i++) {
            var a = controls.get(i);
            require(a.getX() >= 0 && a.getY() >= 0 && a.getRight() <= composer.width
                    && a.getBottom() <= composer.height, "A composer control is outside the viewport");
            for (var b : controls.subList(i + 1, controls.size())) {
                require(a.getRight() <= b.getX() || b.getRight() <= a.getX()
                        || a.getBottom() <= b.getY() || b.getBottom() <= a.getY(),
                        "Composer controls overlap: " + a.getMessage().getString() + " / " + b.getMessage().getString());
            }
        }
        var keepsake = controls.stream().filter(Checkbox.class::isInstance).map(Checkbox.class::cast).findFirst().orElseThrow();
        var expiry = (EditBox) field(composer, "expiry");
        click(composer, keepsake);
        require(keepsake.selected() && !expiry.active && !button("mail-compose-clock").active,
                "Keepsake did not disable expiry controls");
        click(composer, keepsake);
        require(!keepsake.selected() && expiry.active && button("mail-compose-clock").active,
                "Expiry controls stayed disabled");
    }

    static void scale(Minecraft game, int guiScale) {
        game.options.guiScale().set(guiScale);
        game.getWindow().setWindowed(1920, 1080);
        game.getWindow().setWidth(1920);
        game.getWindow().setHeight(1080);
        game.resizeDisplay();
        require(game.getMainRenderTarget().width == 1920 && game.getMainRenderTarget().height == 1080,
                "Mail regression requires a 1920x1080 framebuffer");
    }

    private static void click(Screen screen, AbstractWidget widget) {
        int x = widget.getX() + widget.getWidth() / 2, y = widget.getY() + widget.getHeight() / 2;
        screen.mouseClicked(x, y, 0);
        screen.mouseReleased(x, y, 0);
    }

    static void clickDraftAction(MailComposeScreen composer, int choice) throws Exception {
        var geometry = MailComposeScreen.class.getDeclaredMethod("draftDialog");
        geometry.setAccessible(true);
        var dialog = geometry.invoke(composer);
        var buttonX = dialog.getClass().getDeclaredMethod("buttonX", int.class);
        var buttonY = dialog.getClass().getDeclaredMethod("buttonY");
        buttonX.setAccessible(true);
        buttonY.setAccessible(true);
        int x = (int) buttonX.invoke(dialog, choice) + 15, y = (int) buttonY.invoke(dialog) + 10;
        composer.mouseClicked(x, y, 0);
        composer.mouseReleased(x, y, 0);
    }
    private static MultiLineEditBox body() throws Exception { return (MultiLineEditBox) field(composer, "body"); }
    private static MultiLineEditBox editor() throws Exception { return (MultiLineEditBox) field(rich, "editor"); }
    private static void select(MultiLineEditBox box, int start, int end) throws Exception {
        var input = (MultilineTextField) field(box, "textField");
        input.setSelecting(false);
        input.seekCursor(Whence.ABSOLUTE, start);
        input.setSelecting(true);
        input.seekCursor(Whence.ABSOLUTE, end);
        input.setSelecting(false);
    }
    private static String selectedText(MultiLineEditBox box) throws Exception {
        return ((MultilineTextField) field(box, "textField")).getSelectedText();
    }
    private static Object field(Object target, String name) throws Exception {
        Class<?> type = target.getClass();
        while (type != null) {
            try {
                var field = type.getDeclaredField(name);
                field.setAccessible(true);
                return field.get(target);
            } catch (NoSuchFieldException ignored) {
                type = type.getSuperclass();
            }
        }
        throw new NoSuchFieldException(name);
    }
    private static StyledButton button(String id) {
        Screen screen = Minecraft.getInstance().screen;
        return screen.children().stream().filter(child -> child instanceof StyledButton b && b.styleId().equals(id))
                .map(child -> (StyledButton) child).findFirst().orElseThrow();
    }
    private static void capture(Minecraft game, String name) throws Exception {
        java.nio.file.Files.createDirectories(OUTPUT);
        try (var image = Screenshot.takeScreenshot(game.getMainRenderTarget())) {
            require(image.getWidth() == 1920 && image.getHeight() == 1080,
                    "Mail screenshot must be 1920x1080");
            image.writeToFile(OUTPUT.resolve(name + ".png"));
        }
    }
    private static void require(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
}
