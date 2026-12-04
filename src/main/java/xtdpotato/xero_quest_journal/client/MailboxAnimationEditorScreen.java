package xtdpotato.xero_quest_journal.client;

import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import xtdpotato.xero_quest_journal.core.mailbox.MailboxRuntime;

public final class MailboxAnimationEditorScreen extends AnimationTimelineScreen {
    private final MailboxAnimationStore.Config draft;
    private final MailboxAnimationStore.Config original;
    private String event = "favorite";
    private StyledButton sample;
    private int sampleWidth;

    public MailboxAnimationEditorScreen(Screen parent) {
        this(parent, MailboxAnimationStore.copy(parent instanceof QuestConfigScreen settings && settings.draft().mailbox != null
                ? settings.draft().mailbox : MailboxAnimationStore.get()));
    }

    private MailboxAnimationEditorScreen(Screen parent, MailboxAnimationStore.Config config) {
        super(parent, text("title"), "mail", MailboxAnimationStore.timeline(config, "favorite"));
        draft = config;
        original = MailboxAnimationStore.copy(config);
    }

    private static Component text(String key) {
        return Component.translatable("screen.xero_quest_journal.mailbox.animation." + key);
    }

    @Override protected int gutter() { return 0; }
    @Override protected int chooserWidth() { return Math.min(226, (contentRight() - contentX()) / 2); }
    @Override protected boolean canEdit() { return ClientEditMode.enabled(); }
    @Override protected Clip defaultClip() { return MailboxAnimationStore.defaultTimeline(event); }
    @Override protected boolean otherClipsChanged() { return !draft.timelines.equals(original.timelines); }

    @Override protected void addClipChooser() {
        var picker = new StyledChoiceButton<>(contentRight() - 61 - chooserWidth(), headerY(), chooserWidth(), 22,
                text("event"), MailboxAnimationStore.EVENTS, event, key -> text("event." + key), this::choose,
                styles, "mail-animation-event").searchable();
        addRenderableWidget(picker.defaultCss(QuestConfigScreen.CONTROL_CSS));
    }

    private void choose(String next) {
        if (event.equals(next)) return;
        if (commitFields()) {
            stage(currentClip());
            event = next;
            sample = null;
            loadClip(MailboxAnimationStore.timeline(draft, event));
        }
        init();
    }

    private void stage(Clip clip) {
        if (clip.equals(MailboxAnimationStore.timeline(original, event))) {
            var startingValue = original.timelines.get(event);
            if (startingValue == null) draft.timelines.remove(event);
            else draft.timelines.put(event, startingValue);
        } else draft.timelines.put(event, clip);
    }

    @Override protected boolean saveClip(Clip clip) {
        stage(clip);
        if (parent instanceof QuestConfigScreen settings) {
            settings.draft().mailbox = draft;
            settings.markChanged();
            return true;
        }
        return MailboxAnimationStore.save(draft);
    }

    @Override protected void drawPreview(GuiGraphics g, int x, int y, int w, int h,
                                         PopupAnimationProfile.Transform transform, double progress) {
        int cx = x + w / 2, cy = y + h / 2 + 4;
        if (event.equals("notice")) {
            int width = Math.min(w - 16, Math.round(MailboxAnimationStore.scalar("notice", "width", 250, 80, 1600)));
            int height = Math.round(MailboxAnimationStore.scalar("notice", "height", 30, 18, 100));
            MailArrivalToast.drawAnimatedBanner(g, cx - width / 2, cy - height / 2, width, height, transform);
            return;
        }
        if (event.equals("new_badge")) {
            MailRowButton.drawAnimatedBadge(g, cx - 10, cy - 10, 20, transform, 1);
            return;
        }
        int width = Math.min(w - 24, 224);
        if (sample == null || sampleWidth != width) {
            sample = createSample(width);
            sampleWidth = width;
        }
        sample.setX(cx - sample.getWidth() / 2);
        sample.setY(cy - sample.getHeight() / 2);
        if (event.equals("row_hover") && sample instanceof MailRowButton row)
            row.previewBorder((float) transform.opacity());
        else sample.previewMotion(transform);
        if (sample instanceof MailFavoriteButton star) star.previewEvent(event, progress);
        if (event.endsWith("_click")) sample.previewClick(progress);
        boolean hovered = event.equals("hover") || event.endsWith("_hover");
        sample.render(g, hovered ? cx : -1000, hovered ? cy : -1000, 0);
    }

    private StyledButton createSample(int width) {
        if (event.startsWith("row_")) {
            var mail = new MailboxRuntime.View("preview", text("sample_sender").getString(),
                    text("sample_subject").getString(), "", 0, 0, false, false, List.of());
            var row = new MailRowButton(0, 0, width, 42, mail, ignored -> {}, styles);
            row.setSelectionHighlighted(event.equals("row_selected"));
            return row;
        }
        if (List.of("favorite", "unfavorite", "hover", "press").contains(event))
            return new MailFavoriteButton(0, 0, 28, !event.equals("unfavorite"), ignored -> {}, styles);
        String action = event.substring(0, event.lastIndexOf('_'));
        String glyph = switch (action) {
            case "claim", "claim_all" -> "mail_claim";
            case "delete", "delete_read" -> "delete";
            case "close" -> "mail_close";
            case "cancel" -> "cancel_choice";
            case "confirm" -> "confirm_choice";
            default -> "mail_envelope";
        };
        boolean icon = action.equals("close") || action.equals("edit") || action.equals("compose");
        return new MailboxActionButton(0, 0, icon ? 24 : Math.min(width, 156), 24,
                text("event." + event), ignored -> {}, styles,
                action.equals("edit") ? "mail-edit-animations" : "mail-" + action,
                icon ? JournalNavButton.Kind.ICON : JournalNavButton.Kind.ACTION, glyph, action);
    }
}
