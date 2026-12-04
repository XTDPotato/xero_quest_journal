package xtdpotato.xero_quest_journal.client;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Checkbox;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import xtdpotato.xero_quest_journal.core.mailbox.MailboxRuntime;
import xtdpotato.xero_quest_journal.core.mailbox.MailClipboardCodec;
import xtdpotato.xero_quest_journal.core.mailbox.MailDraft;
import xtdpotato.xero_quest_journal.core.mailbox.MailBannerTiming;
import xtdpotato.xero_quest_journal.core.model.MailNodeSettings;
import xtdpotato.xero_quest_journal.core.model.QuestDefinition;
import xtdpotato.xero_quest_journal.core.runtime.QuestRewards;

import java.util.ArrayList;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** Mail drafts share the task reward editor; delivery remains server-authoritative. */
public final class MailComposeScreen extends AnimatedQuestScreen {
    private static final int HEADER_HEIGHT = 38, FOOTER_HEIGHT = 36;
    private static final String PRIMARY_CSS = """
            button { color: #241e21; background-color: #f2d29a; border-color: #ffe5b8; border-width: 1px; }
            button:hover { color: #241e21; background-color: #ffe5b8; border-color: #fff5e1; }
            button:focus { border-color: #fff5e1; }
            button:disabled { color: #aaa7b0; background-color: #292831; border-color: #48454a; }
            """;

    private record Layout(int left, int mainWidth, int sideX, int sideWidth, int footer, int step) {
        int right() { return sideX + sideWidth; }
        int firstFieldY() { return 74; }
        int expiryY() { return firstFieldY() + step; }
        int keepsakeY() { return expiryY() + 25; }
        int rewardsY() { return keepsakeY() + 25; }
        int bannerY() { return rewardsY() + 25; }
        int bodyTop() { return firstFieldY() + step * 2 + 10; }
        int bodyBottom() { return footer - 23; }
    }

    private record DraftDialog(int left, int top, int width, int height) {
        int buttonWidth() { return (width - 36) / 3; }
        int buttonX(int index) { return left + 12 + index * (buttonWidth() + 6); }
        int buttonY() { return top + height - 34; }
        boolean contains(double x, double y) {
            return x >= left && x < left + width && y >= top && y < top + height;
        }
        int actionAt(double x, double y) {
            if (y >= buttonY() && y < buttonY() + 22) {
                for (int i = 0; i < 3; i++)
                    if (x >= buttonX(i) && x < buttonX(i) + buttonWidth()) return i;
            }
            return -2;
        }
    }

    private final MailboxScreen parent;
    private String id = "mail_" + UUID.randomUUID().toString().replace("-", "");
    private EditBox recipient, sender, subject, icon, expiry;
    private MultiLineEditBox body;
    private String recipientValue = "", senderValue = "Xero", subjectValue = "", bodyValue = "",
            iconValue = "", bannerValue = "", targetTaskId = "";
    private boolean treasured;
    private boolean gameTime;
    private String expiryValue = "30";
    private List<MailboxRuntime.Attachment> rewards = List.of();
    private Component feedback;
    private CompletableFuture<String> pending;
    private AbstractWidget invalidWidget;
    private boolean confirmClose;
    private int pressedCloseAction = -1;
    private final Deque<String> bodyUndo = new ArrayDeque<>(), bodyRedo = new ArrayDeque<>();
    private boolean restoringBody;
    private StyledButton bodyUndoButton, bodyRedoButton, bodyEditorButton;
    private StyledChoiceButton<Boolean> clock;
    private MailboxRuntime.View editingMail;
    private MailboxRuntime.View resendSource;
    private String initialExpiryValue;
    private MailBannerTiming bannerTiming = MailBannerTiming.NONE;

    public record DraftState(String id, String recipient, String sender, String subject, String body,
                             String icon, boolean treasured, List<MailboxRuntime.Attachment> rewards,
                             String expiryDays, boolean gameTime, String banner, String targetTaskId,
                             MailBannerTiming bannerTiming) {}

    MailComposeScreen(MailboxScreen parent) {
        super(text("compose"));
        this.parent = parent;
        var draft = ClientPreferences.get().mailDraft;
        if (draft != null) {
            if (draft.id() != null && draft.id().matches("[A-Za-z0-9._-]{1,128}")) id = draft.id();
            recipientValue = draft.recipient() == null ? "" : draft.recipient();
            senderValue = draft.sender() == null ? "Xero" : draft.sender();
            subjectValue = draft.subject() == null ? "" : draft.subject();
            bodyValue = draft.body() == null ? "" : draft.body();
            iconValue = draft.icon() == null ? "" : draft.icon();
            bannerValue = draft.banner() == null ? "" : draft.banner();
            targetTaskId = draft.targetTaskId() == null ? "" : draft.targetTaskId();
            bannerTiming = draft.bannerTiming() == null ? MailBannerTiming.NONE : draft.bannerTiming();
            treasured = draft.treasured();
            gameTime = draft.gameTime();
            expiryValue = draft.expiryDays() == null ? "30" : draft.expiryDays();
            rewards = draft.rewards() == null ? List.of() : List.copyOf(draft.rewards());
        }
    }

    MailComposeScreen(MailboxScreen parent, MailClipboardCodec.ImportedMail imported) {
        this(parent);
        applyDraft(imported.draft());
        recipientValue = imported.recipient();
        id = newMailId();
    }

    MailComposeScreen(MailboxScreen parent, MailboxRuntime.View mail, boolean resend) {
        this(parent);
        editingMail = resend ? null : mail;
        resendSource = resend ? mail : null;
        id = resend ? newMailId() : mail.id();
        recipientValue = mail.recipient();
        senderValue = mail.sender();
        subjectValue = mail.subject();
        bodyValue = mail.body();
        iconValue = mail.icon();
        bannerValue = mail.banner();
        targetTaskId = mail.targetTaskId();
        bannerTiming = mail.bannerTiming();
        treasured = mail.treasured();
        gameTime = mail.gameTime();
        long seconds = ClientMailbox.remainingSeconds(mail);
        expiryValue = seconds == Long.MAX_VALUE ? "0" : Long.toString(Math.max(1,
                (seconds + (gameTime ? 1200 : 86400) - 1) / (gameTime ? 1200 : 86400)));
        initialExpiryValue = expiryValue;
        rewards = mail.attachments().stream().map(a -> new MailboxRuntime.Attachment(
                a.type(), a.item(), a.count(), false, a.hidden(), a.hidePopup(),
                a.quality(), a.background())).toList();
    }

    private static Component text(String key, Object... args) {
        return Component.translatable("screen.xero_quest_journal.mailbox." + key, args);
    }

    private EditBox field(int x, int y, int width, int max, String label, String value) {
        EditBox box = new EditBox(font, x, y, width, 20, text(label));
        box.setMaxLength(max);
        box.setValue(value);
        return addRenderableWidget(box);
    }

    private Layout layout() {
        int contentWidth = Math.min(720, width - 24);
        int left = (width - contentWidth) / 2;
        int sideWidth = Math.max(125, contentWidth * 34 / 100);
        int mainWidth = contentWidth - sideWidth - 24;
        return new Layout(left, mainWidth, left + mainWidth + 24, sideWidth,
                height - FOOTER_HEIGHT, height < 300 ? 34 : 42);
    }

    private int templateWidth(Layout layout) {
        return Math.min(116, Math.max(68, (layout.right() - layout.left()) / 4));
    }

    private StyledButton command(ButtonStyleSheet styles, int x, int y, int width, int height, Component label,
                                 String id, String iconName, boolean iconOnly, boolean primary, Runnable action) {
        var button = new StyledButton(x, y, width, height, label, ignored -> action.run(), styles, id) {
            @Override protected void renderContent(GuiGraphics g, ButtonStyle style, int color) {
                int iconSize = iconName.isEmpty() ? 0 : 12;
                int gap = iconSize > 0 && !iconOnly ? 5 : 0;
                String caption = iconOnly ? "" : fit(getMessage(), getWidth() - iconSize - gap - 8);
                int iconX = getX() + (getWidth() - iconSize - gap - font.width(caption)) / 2;
                if (iconSize > 0)
                    JournalNavButton.drawIcon(g, iconName, iconX, getY() + (getHeight() - iconSize) / 2,
                            iconSize, primary || !active ? color : QuestConfigScreen.accent());
                if (!caption.isEmpty()) g.drawString(font, caption, iconX + iconSize + gap,
                        getY() + (getHeight() - font.lineHeight) / 2 + 1, color, false);
            }
        };
        button.setTooltip(Tooltip.create(label));
        button.defaultCss(QuestConfigScreen.CONTROL_CSS);
        if (primary) button.extraCss(PRIMARY_CSS);
        return addRenderableWidget(button);
    }

    private String fit(Component label, int maxWidth) {
        String value = label.getString();
        if (font.width(value) <= maxWidth) return value;
        return maxWidth < font.width("...") ? "" :
                font.plainSubstrByWidth(value, maxWidth - font.width("...")) + "...";
    }

    private void remember() {
        if (recipient == null) return;
        recipientValue = recipient.getValue();
        senderValue = sender.getValue();
        subjectValue = subject.getValue();
        iconValue = icon.getValue();
        bodyValue = body.getValue();
        if (expiry != null) expiryValue = expiry.getValue();
    }

    @Override protected void init() {
        if (!ClientEditMode.enabled()) { onClose(); return; }
        remember();
        clearWidgets();
        invalidWidget = null;
        var styles = ButtonStyleSheet.load();
        var layout = layout();
        int left = layout.left(), mainWidth = layout.mainWidth();
        int sideX = layout.sideX(), sideWidth = layout.sideWidth();
        int recipientY = layout.firstFieldY(), subjectY = recipientY + layout.step(), bodyY = layout.bodyTop();
        int closeX = layout.right() - 22;
        int templateWidth = templateWidth(layout);
        int saveTemplateX = closeX - 6 - templateWidth;
        command(styles, saveTemplateX - 6 - templateWidth, 8, templateWidth, 22, text("template_picker"),
                "mail-compose-templates", "", false, false, this::chooseTemplate);
        command(styles, saveTemplateX, 8, templateWidth, 22, text("save_template"),
                "mail-compose-save-template", "", false, false, () -> saveTemplate(false));
        command(styles, closeX, 8, 22, 22, text("cancel"), "mail-compose-close",
                "close", true, false, this::onClose);

        int recipientWidth = (mainWidth - 8) * 3 / 5;
        recipient = field(left, recipientY, recipientWidth - 24, 256,
                "recipient_label", recipientValue);
        recipient.setHint(text("recipient_self"));
        recipient.setEditable(editingMail == null);
        var pickRecipient = command(styles, left + recipientWidth - 20, recipientY, 20, 20,
                text("recipient_picker"), "mail-compose-pick-recipient", "mail_sender", true, false, this::pickRecipient);
        pickRecipient.active = editingMail == null;
        sender = field(left + recipientWidth + 8, recipientY, mainWidth - recipientWidth - 8,
                256, "sender_label", senderValue);
        subject = field(left, subjectY, mainWidth, 512, "subject_label", subjectValue);

        int bodyHeight = Math.max(16, layout.bodyBottom() - bodyY);
        body = new SmoothTextBox(font, left, bodyY, mainWidth, bodyHeight,
                text("body_label"), text("body_label"));
        body.setCharacterLimit(8192);
        body.setValue(bodyValue);
        body.setValueListener(this::bodyChanged);
        addRenderableWidget(body);
        bodyUndoButton = command(styles, left + mainWidth - 68, bodyY - 21, 20, 18,
                Component.translatable("screen.xero_quest_journal.layout.rich_undo"),
                "mail-body-undo", "undo", true, false, () -> restoreBody(bodyUndo, bodyRedo));
        bodyRedoButton = command(styles, left + mainWidth - 44, bodyY - 21, 20, 18,
                Component.translatable("screen.xero_quest_journal.layout.rich_redo"),
                "mail-body-redo", "redo", true, false, () -> restoreBody(bodyRedo, bodyUndo));
        bodyEditorButton = command(styles, left + mainWidth - 20, bodyY - 21, 20, 18,
                Component.translatable("screen.xero_quest_journal.layout.rich_editor"),
                "mail-body-editor", "expand", true, false, this::openBodyEditor);
        updateBodyTools();

        int iconY = layout.firstFieldY();
        icon = field(sideX, iconY, sideWidth - 24, 8192, "icon_label", iconValue);
        icon.setHint(text("icon_default"));
        command(styles, layout.right() - 20, iconY, 20, 20, text("icon_label"),
                "mail-compose-pick-icon", "item", true, false, () -> {
            remember();
            minecraft.setScreen(QuestScreen.pickResource(this, iconValue, false, value -> icon.setValue(value)));
        });

        int expiryWidth = sideWidth * 2 / 5;
        expiry = field(sideX, layout.expiryY(), expiryWidth, 6, "expiry_days", expiryValue);
        expiry.setTooltip(Tooltip.create(text("expiry_days")));
        clock = addRenderableWidget(new StyledChoiceButton<>(sideX + expiryWidth + 6, layout.expiryY(),
                sideWidth - expiryWidth - 6, 20, text("clock"), List.of(false, true), gameTime,
                value -> text("clock." + (value ? "game" : "real")),
                value -> gameTime = value, styles, "mail-compose-clock"));
        clock.defaultCss(QuestConfigScreen.CONTROL_CSS);
        addRenderableWidget(Checkbox.builder(text("treasured"), font).pos(sideX, layout.keepsakeY())
                .selected(treasured).onValueChange((box, value) -> {
                    treasured = value;
                    updateExpiryControls();
                }).build());
        updateExpiryControls();

        var rewardEditor = command(styles, sideX, layout.rewardsY(), sideWidth, 22, text("rewards", rewards.size()),
                "mail-compose-rewards", "gift", false, false, () -> {
            remember();
            minecraft.setScreen(QuestRewardsScreen.mail(this, rewards, values -> rewards = List.copyOf(values)));
        });
        rewardEditor.active = editingMail == null || editingMail.attachments().stream().noneMatch(
                MailboxRuntime.Attachment::claimed);
        command(styles, sideX, layout.bannerY(), sideWidth, 22, text("banner_settings"),
                "mail-compose-banner", "preview", false, false, () -> {
            remember();
            minecraft.setScreen(new MailBannerScreen(this, bannerValue, targetTaskId, bannerTiming, value -> {
                bannerValue = value.image();
                targetTaskId = value.task();
                bannerTiming = value.timing();
            }));
        });

        int buttonY = layout.footer() + 7;
        int auxWidth = Math.min(116, (layout.right() - left - 138) / 2);
        command(styles, left, buttonY, auxWidth, 22, text("copy_command"),
                "mail-compose-copy", "", false, false, this::copyCommand);
        command(styles, left + auxWidth + 6, buttonY, auxWidth, 22, text("add_to_rewards"),
                "mail-compose-add-to-rewards", "", false, false, this::addToRewards);
        command(styles, layout.right() - 126, buttonY, 52, 22, text("cancel"),
                "mail-compose-cancel", "", false, false, this::onClose);
        command(styles, layout.right() - 68, buttonY, 68, 22,
                editingMail == null ? text("send") : Component.translatable("screen.xero_quest_journal.save"),
                "mail-compose-send", editingMail == null ? "send" : "save", false, true,
                () -> { if (editingMail == null) send(); else saveMail(); });
        if (pending != null) children().stream().filter(AbstractWidget.class::isInstance)
                .map(AbstractWidget.class::cast)
                .filter(widget -> !(widget instanceof StyledButton button
                        && (button.styleId().equals("mail-compose-close") || button.styleId().equals("mail-compose-cancel"))))
                .forEach(widget -> widget.active = false);
        setInitialFocus(recipient);
    }

    private void updateExpiryControls() {
        expiry.active = clock.active = pending == null && !treasured;
    }

    private void bodyChanged(String value) {
        if (!restoringBody && !value.equals(bodyValue)) {
            bodyUndo.push(bodyValue);
            while (bodyUndo.size() > 128) bodyUndo.removeLast();
            bodyRedo.clear();
        }
        bodyValue = value;
        updateBodyTools();
    }

    private void updateBodyTools() {
        boolean editable = pending == null && !confirmClose && ClientEditMode.enabled();
        if (bodyUndoButton != null) bodyUndoButton.active = editable && !bodyUndo.isEmpty();
        if (bodyRedoButton != null) bodyRedoButton.active = editable && !bodyRedo.isEmpty();
        if (bodyEditorButton != null) bodyEditorButton.active = editable;
    }

    private void restoreBody(Deque<String> from, Deque<String> to) {
        if (pending != null || confirmClose || !ClientEditMode.enabled() || from.isEmpty()) return;
        to.push(body.getValue());
        restoringBody = true;
        try { body.setValue(from.pop()); }
        finally { restoringBody = false; }
        setFocused(body);
        updateBodyTools();
    }

    private void setBodyValue(String value) {
        if (body == null) bodyValue = value;
        else body.setValue(value);
    }

    private void openBodyEditor() {
        if (pending != null || confirmClose || !ClientEditMode.enabled()) return;
        remember();
        minecraft.setScreen(new QuestTextEditorScreen(this, bodyValue, value -> {
            if (pending == null && ClientEditMode.enabled()) setBodyValue(value);
        }, 8192));
    }

    private void chooseTemplate() {
        remember();
        var options = new ArrayList<QuestValuePickerScreen.Option>();
        for (String key : List.of("notice", "reward", "keepsake")) {
            options.add(new QuestValuePickerScreen.Option("builtin:" + key,
                    text("preset." + key).getString()));
        }
        ClientMailTemplateStore.all().forEach(draft -> options.add(new QuestValuePickerScreen.Option(
                "saved:" + draft.id(), text("saved_template", draft.subject()).getString())));
        minecraft.setScreen(new QuestValuePickerScreen(this, text("template_picker").getString(),
                "mail_templates", () -> options, "", value -> {
            if (value.startsWith("builtin:")) applyPreset(value.substring("builtin:".length()));
            else if (value.startsWith("saved:")) ClientMailTemplateStore.all().stream()
                    .filter(draft -> draft.id().equals(value.substring("saved:".length())))
                    .findFirst().ifPresent(this::applyDraft);
        }));
    }

    private void applyPreset(String preset) {
        bannerValue = "";
        targetTaskId = "";
        bannerTiming = MailBannerTiming.NONE;
        switch (preset) {
            case "notice" -> {
                senderValue = "Xero";
                subjectValue = text("preset.notice_subject").getString();
                setBodyValue(text("preset.notice_body").getString());
                iconValue = "";
                treasured = false;
                expiryValue = "30";
                gameTime = false;
                rewards = List.of();
            }
            case "reward" -> {
                senderValue = "Xero";
                subjectValue = text("preset.reward_subject").getString();
                setBodyValue(text("preset.reward_body").getString());
                iconValue = "minecraft:chest";
                treasured = false;
                expiryValue = "30";
                gameTime = false;
                rewards = List.of(new MailboxRuntime.Attachment("item", "minecraft:diamond", 3, false));
            }
            case "keepsake" -> {
                senderValue = "Xero";
                subjectValue = text("preset.keepsake_subject").getString();
                setBodyValue(text("preset.keepsake_body").getString());
                iconValue = "minecraft:book";
                treasured = true;
                expiryValue = "0";
                gameTime = false;
                rewards = List.of();
            }
            default -> { return; }
        }
        if (icon != null) icon.setValue(iconValue);
        if (sender != null) {
            sender.setValue(senderValue);
            subject.setValue(subjectValue);
            expiry.setValue(expiryValue);
        }
        feedback = null;
    }

    private void applyDraft(MailDraft draft) {
        senderValue = draft.sender();
        subjectValue = draft.subject();
        setBodyValue(draft.body());
        iconValue = draft.icon();
        bannerValue = draft.banner();
        targetTaskId = draft.targetTaskId();
        bannerTiming = draft.bannerTiming();
        treasured = draft.treasured();
        gameTime = draft.gameTime();
        expiryValue = draft.expiresIn() == 0 ? "0" : Long.toString(
                Math.max(1, draft.expiresIn() / (draft.gameTime() ? 1200L : 86400L)));
        rewards = draft.attachments();
        if (sender != null) {
            sender.setValue(senderValue);
            subject.setValue(subjectValue);
            icon.setValue(iconValue);
            expiry.setValue(expiryValue);
        }
        feedback = null;
    }

    private static String newMailId() {
        return "mail_" + UUID.randomUUID().toString().replace("-", "");
    }

    private void pickRecipient() {
        remember();
        var choices = new ArrayList<QuestValuePickerScreen.Option>();
        for (String selector : List.of("@s", "@p", "@a"))
            choices.add(new QuestValuePickerScreen.Option(selector, selector));
        if (minecraft.getConnection() != null) minecraft.getConnection().getOnlinePlayers().forEach(info ->
                choices.add(new QuestValuePickerScreen.Option(info.getProfile().getName(), info.getProfile().getName())));
        minecraft.setScreen(new QuestValuePickerScreen(this, text("recipient_picker").getString(),
                "", () -> choices, recipientValue, recipient::setValue));
    }

    private boolean valid() {
        remember();
        invalidWidget = null;
        if (recipientValue.length() > 256 || !validRecipient()) return invalid(recipient, "invalid_recipient");
        if (senderValue.length() > 256) return invalid(sender, "invalid_sender");
        if (subjectValue.isBlank() || subjectValue.length() > 512) return invalid(subject, "invalid_subject");
        if (bodyValue.isBlank() || bodyValue.length() > 8192) return invalid(body, "invalid_body");
        if (!QuestIcons.valid(iconValue)) return invalid(icon, "invalid_icon");
        if (!ClientMediaManager.validImageSource(bannerValue) && !QuestIcons.valid(bannerValue))
            return invalid(null, "invalid_banner");
        if (!targetTaskId.isBlank() && QuestScreen.questById(targetTaskId) == null)
            return invalid(null, "invalid_target_task");
        try { expirySeconds(); } catch (IllegalArgumentException invalid) { return invalid(expiry, "invalid_expiry"); }
        try {
            if (rewards.size() > 128 || rewards.stream().anyMatch(reward -> reward.type().equals("mail")
                    || !unchangedStoredReward(reward)
                    && !QuestRewards.valid(new QuestDefinition.Reward(reward.type(), reward.item(), reward.count(),
                    reward.quality(), reward.background()))))
                return invalid(null, "invalid_rewards");
        } catch (IllegalArgumentException invalid) {
            return invalid(null, "invalid_rewards");
        }
        feedback = null;
        return true;
    }

    private boolean unchangedStoredReward(MailboxRuntime.Attachment reward) {
        var source = editingMail != null ? editingMail : resendSource;
        return source != null && source.attachments().stream().anyMatch(a -> reward.equals(
                new MailboxRuntime.Attachment(a.type(), a.item(), a.count(), false, a.hidden(), a.hidePopup(),
                        a.quality(), a.background())));
    }

    private boolean validRecipient() {
        try {
            MailNodeSettings.validatePlayer(recipientValue);
            return true;
        } catch (IllegalArgumentException invalid) {
            return false;
        }
    }

    private boolean invalid(AbstractWidget widget, String key) {
        invalidWidget = widget;
        feedback = text(key);
        if (widget != null) setFocused(widget);
        return false;
    }

    private void saveTemplate(boolean addToQuestRewards) {
        if (pending != null || !valid()) return;
        if (!ClientEditMode.enabled() || minecraft.player == null || !minecraft.player.hasPermissions(2)) {
            invalid(null, "template_permission");
            return;
        }
        String savedId = id;
        pending = ClientMailbox.saveTemplate(id, senderValue, subjectValue, bodyValue, iconValue,
                treasured, expirySeconds(), gameTime, rewards, bannerValue, targetTaskId, bannerTiming);
        init();
        pending.thenAccept(result -> minecraft.execute(() -> {
            pending = null;
            if (!result.equals("template_saved")) {
                feedback = text(result.equals("permission") ? "template_permission" : "template_save_failed");
            } else {
                MailDraft draft = new MailDraft(savedId, senderValue, subjectValue, bodyValue, iconValue,
                        treasured, List.of(), rewards, expirySeconds(), gameTime, bannerValue, targetTaskId, bannerTiming);
                try {
                    ClientMailTemplateStore.save(draft);
                    feedback = addToQuestRewards ? text("template_added", savedId) : text("template_saved");
                } catch (RuntimeException failure) {
                    feedback = text("template_local_save_failed");
                }
            }
            if (minecraft.screen == this) init();
        }));
    }

    private void addToRewards() {
        saveTemplate(true);
    }

    private void send() {
        if (pending != null || !ClientEditMode.enabled() || !valid()) return;
        pending = resendSource == null
                ? ClientMailbox.send(recipientValue, id, senderValue, subjectValue, bodyValue, iconValue,
                        treasured, expirySeconds(), gameTime, rewards, bannerValue, targetTaskId, bannerTiming)
                : ClientMailbox.resend(resendSource, recipientValue, id, senderValue, subjectValue, bodyValue,
                        iconValue, treasured, expirySeconds(), gameTime, rewards, bannerValue, targetTaskId, bannerTiming);
        saveDraft();
        init();
        pending.thenAccept(result -> minecraft.execute(() -> {
            pending = null;
            if (result.equals("sent")) {
                ClientPreferences.get().mailDraft = null;
                ClientPreferences.get().save();
                ClientMailbox.request();
                if (minecraft.screen == this) closeTo(parent);
            } else {
                feedback = text("action." + result);
                if (minecraft.screen == this) init();
            }
        }));
    }

    private void saveMail() {
        if (pending != null || !ClientEditMode.enabled() || !valid()) return;
        boolean preserveExpiry = expiryValue.equals(initialExpiryValue)
                && gameTime == editingMail.gameTime() && treasured == editingMail.treasured();
        pending = ClientMailbox.edit(editingMail, senderValue, subjectValue, bodyValue, iconValue, treasured,
                expirySeconds(), gameTime, rewards, preserveExpiry, bannerValue, targetTaskId, bannerTiming);
        init();
        pending.thenAccept(result -> minecraft.execute(() -> {
            pending = null;
            if (result.equals("edited")) {
                ClientMailbox.request();
                parent.showActionMessage(result);
                if (minecraft.screen == this) closeTo(parent);
            } else {
                feedback = text("action." + result);
                if (minecraft.screen == this) init();
            }
        }));
    }

    private void copyCommand() {
        if (pending != null || !valid()) return;
        try {
            MailDraft draft = new MailDraft(editingMail == null ? id : newMailId(), senderValue, subjectValue, bodyValue, iconValue,
                    treasured, List.of(), rewards, expirySeconds(), gameTime, bannerValue, targetTaskId, bannerTiming);
            minecraft.keyboardHandler.setClipboard(MailClipboardCodec.command(recipientValue, draft));
            feedback = text("command_copied");
        } catch (IllegalArgumentException invalid) {
            feedback = text("command_too_long");
        }
    }

    private void saveDraft() {
        remember();
        ClientPreferences.get().mailDraft = new DraftState(editingMail == null ? id : newMailId(), recipientValue, senderValue,
                subjectValue, bodyValue, iconValue, treasured, rewards, expiryValue, gameTime,
                bannerValue, targetTaskId, bannerTiming);
        ClientPreferences.get().save();
    }

    private boolean hasContent() {
        return !recipientValue.isBlank() || !senderValue.equals("Xero") || !subjectValue.isBlank()
                || !bodyValue.isBlank() || !iconValue.isBlank() || treasured || !rewards.isEmpty()
                || !bannerValue.isBlank() || !targetTaskId.isBlank() || !bannerTiming.equals(MailBannerTiming.NONE)
                || !expiryValue.equals("30") || gameTime;
    }

    private long expirySeconds() {
        if (treasured) return 0;
        long days = Long.parseLong(expiryValue);
        long seconds = Math.multiplyExact(days, gameTime ? 1200L : 86400L);
        MailNodeSettings.validateValue("expiresIn", Long.toString(seconds));
        return seconds;
    }

    @Override protected void renderContents(GuiGraphics graphics, int x, int y, float delta) {
        updateBodyTools();
        var layout = layout();
        int accent = QuestConfigScreen.accent();
        int header = QuestConfigScreen.themeColor("header", JOURNAL_HEADER);
        int left = layout.left(), sideX = layout.sideX(), right = layout.right();
        int divider = JournalOverlayArt.edgeColor();
        backdrop(graphics, JournalOverlayArt.panelColor());
        graphics.fill(0, 0, width, HEADER_HEIGHT, header);
        graphics.fill(0, HEADER_HEIGHT - 1, width, HEADER_HEIGHT, divider);
        graphics.fill(0, layout.footer(), width, height, header);
        graphics.fill(0, layout.footer(), width, layout.footer() + 1, divider);
        graphics.fill(sideX - 12, 48, sideX - 11, layout.bodyBottom(), divider);
        JournalNavButton.drawIcon(graphics, "mail", left, 11, 16, accent);
        var heading = editingMail != null ? text("edit_mail") : resendSource != null ? text("resend_mail") : title;
        int titleWidth = right - left - 64 - 2 * templateWidth(layout);
        graphics.drawString(font, fit(heading, titleWidth), left + 23, 15, accent, false);
        graphics.drawString(font, text("compose.content"), left, 48, accent, false);
        graphics.drawString(font, fit(text("compose.delivery"), layout.sideWidth()), sideX, 48, accent, false);
        for (var entry : java.util.Map.of(recipient, "recipient_short", sender, "sender_label",
                subject, "subject_label", icon, "icon_label", expiry, "compose.expiry").entrySet())
            fieldLabel(graphics, entry.getKey(), entry.getValue());
        fieldLabel(graphics, clock, "clock");
        graphics.drawString(font, text("body_label"), body.getX(), body.getY() - 16, JournalOverlayArt.mutedText(), false);
        if (pending != null || feedback != null) {
            Component status = pending != null ? text("compose.waiting") : feedback;
            graphics.drawString(font, fit(status, right - left), left, layout.footer() - 15,
                    invalidWidget == null ? JournalOverlayArt.TEXT : 0xFFFFB4A8, false);
        }
        super.renderContents(graphics, x, y, delta);
        if (invalidWidget != null) {
            graphics.renderOutline(invalidWidget.getX() - 1, invalidWidget.getY() - 1,
                    invalidWidget.getWidth() + 2, invalidWidget.getHeight() + 2, 0xFFFF7676);
        }
        var dialog = draftDialog();
        renderAnimatedMenu(graphics, "confirm", confirmClose ? "confirm" : null,
                viewport(Math.max(0, dialog.left() - 14), Math.max(0, dialog.top() - 14),
                        Math.min(width, dialog.left() + dialog.width() + 14),
                        Math.min(height, dialog.top() + dialog.height() + 14)),
                JournalOverlayArt.scrim(0xCC17151A), () -> {
            graphics.pose().pushPose();
            graphics.pose().translate(0, 0, 1000);
            int dialogRight = dialog.left() + dialog.width();
            JournalOverlayArt.panel(graphics, dialog.left(), dialog.top(), dialog.width(), dialog.height());
            JournalOverlayArt.rail(graphics, dialog.left() + 12, dialog.top() + dialog.height() - 40,
                    dialogRight - 12);
            HalfScreenDialog.drawBody(graphics, font, List.of(text("save_draft_question")), width / 2,
                    dialog.top() + 14, dialog.width() - 24, dialog.height() - 52, JournalOverlayArt.TEXT);
            String[] keys = {"save_draft_yes", "save_draft_no", "cancel"};
            for (int i = 0; i < 3; i++) {
                int bx = dialog.buttonX(i), by = dialog.buttonY(), part = dialog.buttonWidth();
                boolean hover = confirmClose && dialog.actionAt(x, y) == i;
                boolean primary = i == 0;
                int surface = JournalOverlayArt.actionSurface(primary, hover, pressedCloseAction == i);
                JournalOverlayArt.slab(graphics, bx, by, part, 22, 6, surface);
                String label = fit(text(keys[i]), part - 8);
                graphics.drawString(font, label, bx + (part - font.width(label)) / 2,
                        by + 7, JournalOverlayArt.actionText(primary, surface), false);
            }
            graphics.pose().popPose();
        });
    }

    private void fieldLabel(GuiGraphics graphics, AbstractWidget field, String key) {
        graphics.drawString(font, fit(text(key), field.getWidth()), field.getX(), field.getY() - 12,
                JournalOverlayArt.mutedText(), false);
    }

    private DraftDialog draftDialog() {
        int w = Math.min(316, width - 24), h = 100;
        return new DraftDialog((width - w) / 2, (height - h) / 2, w, h);
    }

    @Override protected int animationHeaderBottom() { return HEADER_HEIGHT; }
    @Override protected int animationFooterTop() { return height - FOOTER_HEIGHT; }

    @Override public boolean mouseClicked(double x, double y, int button) {
        if (inputBlocked()) return true;
        if (confirmClose) {
            if (button == 0) pressedCloseAction = draftDialog().actionAt(x, y);
            return true;
        }
        return super.mouseClicked(x, y, button);
    }

    @Override public boolean mouseReleased(double x, double y, int button) {
        if (inputBlocked()) { pressedCloseAction = -1; return true; }
        if (button == 0 && pressedCloseAction != -1) {
            int action = pressedCloseAction;
            pressedCloseAction = -1;
            var dialog = draftDialog();
            if (action == -2) {
                if (!dialog.contains(x, y)) confirmClose = false;
                return true;
            }
            if (dialog.actionAt(x, y) != action) return true;
            if (action == 0) {
                saveDraft();
                confirmClose = false;
                closeTo(parent);
            } else if (action == 1) {
                ClientPreferences.get().mailDraft = null;
                ClientPreferences.get().save();
                confirmClose = false;
                closeTo(parent);
            } else confirmClose = false;
            return true;
        }
        return super.mouseReleased(x, y, button);
    }

    @Override public boolean keyPressed(int key, int scan, int modifiers) {
        if (inputBlocked()) return true;
        if (confirmClose) {
            if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE) confirmClose = false;
            return true;
        }
        if (getFocused() == body && (modifiers & org.lwjgl.glfw.GLFW.GLFW_MOD_CONTROL) != 0) {
            boolean redo = key == org.lwjgl.glfw.GLFW.GLFW_KEY_Y
                    || key == org.lwjgl.glfw.GLFW.GLFW_KEY_Z
                    && (modifiers & org.lwjgl.glfw.GLFW.GLFW_MOD_SHIFT) != 0;
            if (redo || key == org.lwjgl.glfw.GLFW.GLFW_KEY_Z) {
                restoreBody(redo ? bodyRedo : bodyUndo, redo ? bodyUndo : bodyRedo);
                return true;
            }
        }
        return super.keyPressed(key, scan, modifiers);
    }

    @Override public boolean charTyped(char codePoint, int modifiers) {
        return confirmClose || super.charTyped(codePoint, modifiers);
    }

    @Override public void onClose() {
        if (confirmClose) { confirmClose = false; return; }
        if (pending != null) { closeTo(parent); return; }
        remember();
        if (hasContent()) confirmClose = true;
        else closeTo(parent);
    }
    @Override public boolean isPauseScreen() { return false; }
}
