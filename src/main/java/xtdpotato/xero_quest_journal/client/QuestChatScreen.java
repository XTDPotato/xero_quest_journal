package xtdpotato.xero_quest_journal.client;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.MultilineTextField;
import net.minecraft.client.gui.components.MultiLineEditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.lwjgl.glfw.GLFW;
import xtdpotato.xero_quest_journal.core.io.QuestChatHistory;
import xtdpotato.xero_quest_journal.core.io.QuestChatEmoteFiles;
import xtdpotato.xero_quest_journal.core.network.QuestChatNetwork;
import xtdpotato.xero_quest_journal.core.network.QuestChatNetwork.Line;
import xtdpotato.xero_quest_journal.core.network.QuestChatNetwork.Person;
import xtdpotato.xero_quest_journal.core.network.QuestChatNetwork.View;

import java.time.Instant;
import java.lang.reflect.Field;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.UUID;

final class QuestChatScreen extends AnimatedQuestScreen {
    private static final int HEAD = 36, ROW = 27;
    private static final int PURPLE = 0xFFD6A8F5;
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")
            .withZone(ZoneId.systemDefault());
    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneId.systemDefault());
    private final ButtonStyleSheet styles = ButtonStyleSheet.load();
    private final ClientQuestPlayers faces = new ClientQuestPlayers();
    private final QuestChatComposerTools composerTools = new QuestChatComposerTools(this);
    private final ElasticScroll conversations = new ElasticScroll(), transcript = new ElasticScroll();
    private final LinkedHashMap<UUID, UiMotion> messageHovers = new LinkedHashMap<>();
    private final LinkedHashMap<String, String> drafts = new LinkedHashMap<>();
    private final List<Hit> hits = new ArrayList<>();
    private final List<Bubble> bubbles = new ArrayList<>();
    private String channel = ClientQuestChat.initialChannel();
    private View view;
    private List<Line> lines = List.of();
    private boolean more, earlierLoaded, stickToBottom = true;
    private int transcriptHeight;
    private long flight, nextRead, deadline, serverTime, receivedTime;
    private int action;
    private boolean loadingOlder;
    private String status = "", sentDraft = "";
    private String queuedDraft;
    private String queuedEmote;
    private long assetDeadline;
    private long statusUntil;
    private SmoothTextBox composer;
    private StyledButton send, menuButton;
    private Menu menu;
    private Hit pressed;
    private int pressedButton;
    private ElasticScroll dragPane;
    private double pressX, pressY, scrollAtPress;
    private boolean dragged, composerPress;

    QuestChatScreen() {
        super(label("title"));
    }

    String channel() { return channel; }
    void refresh() { nextRead = 0; }

    static Component label(String key, Object... values) {
        return Component.translatable("screen.xero_quest_journal.chat." + key, values);
    }

    private int right() { return width * 2 / 3; }
    private int sidebar() { return Math.clamp(right() * 28 / 100, 27, 132); }
    private int bodyLeft() { return sidebar() + 4; }
    private int bodyRight() { return right() - 4; }
    private int footer() { return height - 59; }
    private boolean narrowTranscript() { return bodyRight() - bodyLeft() < 155; }

    private int teleportActionWidth() {
        int labelWidth = Math.max(font.width(label("accept")),
                Math.max(font.width(label("deny")), font.width(label("mute"))));
        return 3 * (labelWidth + 10) + 16;
    }

    @Override protected void init() {
        clearWidgets();
        var back = new EditorIconButton(7, 7, Component.translatable("gui.back"), this::onClose,
                styles, "chat-back", "back").plated();
        addRenderableWidget(back);
        menuButton = addRenderableWidget(new EditorIconButton(bodyRight() - 24, 7, label("player_menu"),
                () -> openPlayerMenu(selectedPerson(), bodyRight() - 10, HEAD - 2), styles, "chat-menu", "chat_more").plated());
        composer = addRenderableWidget(new SmoothTextBox(font, bodyLeft() + 24, footer() + 5,
                bodyRight() - bodyLeft() - 74, 35, label("compose"), label("compose")));
        composer.setCharacterLimit(QuestChatHistory.MAX_TEXT);
        composer.setValue(drafts.getOrDefault(channel, ""));
        composer.setValueListener(this::storeDraft);
        send = addRenderableWidget(new EditorIconButton(bodyRight() - 24, footer() + 10, label("send"),
                this::sendMessage, styles, "chat-send", "chat_send").plated());
        send.setTooltip(Tooltip.create(label("send")));
        setInitialFocus(composer);
        controls();
        layoutTranscript();
    }

    private void storeDraft(String value) {
        if (value.isEmpty()) drafts.remove(channel);
        else {
            if (drafts.size() >= 250 && !drafts.containsKey(channel)) drafts.pollFirstEntry();
            drafts.put(channel, value);
        }
        controls();
    }

    void insertChatDraft(String value) {
        if (!composer.active) return;
        try {
            var input = (MultilineTextField) ComposeSelection.FIELD.get(composer);
            int length = QuestChatEmotes.encode(composer.getValue()).length()
                    - QuestChatEmotes.encode(input.getSelectedText()).length() + QuestChatEmotes.encode(value).length();
            if (length > QuestChatHistory.MAX_TEXT) {
                showStatus("emote_message_limit");
                return;
            }
            input.insertText(value);
            setFocused(composer);
        } catch (IllegalAccessException exception) {
            throw new IllegalStateException("Cannot access the chat draft selection", exception);
        }
    }

    private static final class ComposeSelection {
        private static final Field FIELD = java.util.Arrays.stream(MultiLineEditBox.class.getDeclaredFields())
                .filter(field -> field.getType() == MultilineTextField.class).findFirst().orElseThrow();
        static { FIELD.setAccessible(true); }
    }

    private void controls() {
        if (send == null) return;
        boolean ready = view != null && view.channel().equals(channel) && !view.blocked()
                && !view.blockedByPeer() && !(channel.equals(QuestChatNetwork.PARTY) && view.partyId().isBlank());
        composer.active = ready;
        send.active = ready && (flight == 0 || action == QuestChatNetwork.READ) && !composer.getValue().isBlank()
                && QuestChatEmotes.encode(composer.getValue()).length() <= QuestChatHistory.MAX_TEXT;
        menuButton.visible = selectedPerson() != null;
    }

    private Person selectedPerson() {
        return view == null ? null : view.people().stream()
                .filter(person -> person.id().toString().equals(channel)).findFirst().orElse(null);
    }

    private void select(String next) {
        if (channel.equals(next) || flight != 0 && action != QuestChatNetwork.READ) return;
        channel = next;
        ClientQuestChat.remember(channel);
        ClientQuestChat.read(channel);
        menu = null;
        composerTools.close();
        queuedDraft = null;
        queuedEmote = null;
        messageHovers.clear();
        lines = List.of();
        more = earlierLoaded = false;
        flight = 0;
        stickToBottom = true;
        status = "";
        composer.setValue(drafts.getOrDefault(channel, ""));
        layoutTranscript();
        refresh();
        controls();
    }

    @Override public void tick() {
        super.tick();
        if (isClosing() || !ClientQuestChat.supported(minecraft)) return;
        long now = System.nanoTime();
        if (queuedDraft != null) {
            if (!composer.getValue().equals(queuedDraft)) queuedDraft = null;
            else if (now >= assetDeadline) {
                queuedDraft = null;
                showStatus("emote_upload_failed");
            } else if (send.active && ClientChatEmotes.prepareSend(QuestChatEmotes.encode(queuedDraft))) {
                queuedDraft = null;
                sendMessage();
            }
        }
        if (queuedEmote != null) {
            if (now >= assetDeadline) {
                queuedEmote = null;
                showStatus("emote_upload_failed");
            } else if (chatEmoteReady() && ClientChatEmotes.prepareSend(QuestChatEmotes.token(queuedEmote))) {
                String id = queuedEmote;
                queuedEmote = null;
                sendChatEmote(id);
            }
        }
        if (flight != 0 && now >= deadline) {
            flight = 0;
            if (action != QuestChatNetwork.READ) showStatus("timeout");
            controls();
        }
        if (flight == 0 && now >= nextRead) request(QuestChatNetwork.READ, "", "");
    }

    private void request(int operation, String id, String value) {
        if (!ClientQuestChat.supported(minecraft) || flight != 0 && action != QuestChatNetwork.READ) return;
        action = operation;
        loadingOlder = operation == QuestChatNetwork.READ && !id.isEmpty();
        flight = ClientQuestChat.send(operation, channel, id, value);
        long now = System.nanoTime();
        nextRead = now + 425_000_000L;
        deadline = now + 1_800_000_000L;
        controls();
    }

    void receive(QuestChatNetwork.State state) {
        if (state.token() != flight) return;
        flight = 0;
        View incoming = QuestChatNetwork.decode(state);
        if (!channel.equals(incoming.channel())) return;
        if (incoming.reset()) {
            showStatus("reset");
            XeroTips.show(label("reset"));
        } else if (!incoming.result().isEmpty()) showStatus(incoming.result());
        if (incoming.result().equals("storage") || incoming.result().equals("rate")) {
            controls();
            return;
        }
        if (action == QuestChatNetwork.READ && incoming.result().equals("unavailable")
                && !channel.equals(QuestChatNetwork.WORLD)) {
            select(QuestChatNetwork.WORLD);
            return;
        }
        if (action == QuestChatNetwork.SEND && incoming.result().isEmpty() && composer.getValue().equals(sentDraft))
            composer.setValue("");
        if (view != null && channel.equals(QuestChatNetwork.PARTY) && !view.partyId().equals(incoming.partyId())) {
            lines = List.of();
            earlierLoaded = more = false;
            stickToBottom = true;
        }
        ClientQuestChat.read(channel);
        serverTime = incoming.now();
        receivedTime = System.nanoTime();
        view = incoming;
        if (state.older()) {
            earlierLoaded = true;
            more = incoming.more();
        } else if (!earlierLoaded) more = incoming.more();

        if (state.older() || earlierLoaded && !incoming.lines().isEmpty()) {
            var messages = new LinkedHashMap<UUID, Line>();
            lines.forEach(line -> messages.put(line.message().id(), line));
            incoming.lines().forEach(line -> messages.put(line.message().id(), line));
            lines = messages.values().stream()
                    .sorted(java.util.Comparator.comparingLong((Line line) -> line.message().time())
                            .thenComparing(line -> line.message().id())).toList();
        } else {
            lines = incoming.lines();
            if (lines.isEmpty()) earlierLoaded = more = false;
        }
        layoutTranscript(state.older());
        controls();
    }

    private void showStatus(String key) {
        status = key;
        statusUntil = System.nanoTime() + 4_000_000_000L;
    }

    private void sendMessage() {
        if (!send.active) return;
        String wire = QuestChatEmotes.encode(composer.getValue());
        if (!ClientChatEmotes.prepareSend(wire)) {
            if (!ClientChatEmotes.supported()) {
                showStatus("emote_unsupported");
                return;
            }
            if (queuedDraft == null) {
                queuedDraft = composer.getValue();
                assetDeadline = System.nanoTime() + 8_000_000_000L;
            }
            showStatus("emote_uploading");
            return;
        }
        sentDraft = composer.getValue();
        stickToBottom = true;
        request(QuestChatNetwork.SEND, "", wire);
    }

    private boolean chatEmoteReady() {
        return composer.active && (flight == 0 || action == QuestChatNetwork.READ);
    }

    void sendChatEmote(String id) {
        if (!chatEmoteReady() || queuedEmote != null || queuedDraft != null) return;
        if (!ClientChatEmotes.prepareSend(QuestChatEmotes.token(id))) {
            if (!ClientChatEmotes.supported()) {
                showStatus("emote_unsupported");
                return;
            }
            queuedEmote = id;
            assetDeadline = System.nanoTime() + 8_000_000_000L;
            showStatus("emote_uploading");
            return;
        }
        status = "";
        stickToBottom = true;
        request(QuestChatNetwork.SEND_EMOTE, "", id);
    }

    private boolean recallable(Line line) {
        long now = serverTime + (System.nanoTime() - receivedTime) / 1_000_000L;
        var message = line.message();
        return message.sender().equals(minecraft.player.getUUID()) && !message.recalled()
                && (message.kind().equals("text") || message.kind().equals("emote"))
                && now - message.time() <= 120_000;
    }

    void layoutTranscript() {
        layoutTranscript(false);
    }

    private void layoutTranscript(boolean prepend) {
        if (font == null) return;
        bubbles.clear();
        int offset = more ? 24 : 0;
        long previous = Long.MIN_VALUE;
        int bodyWidth = bodyRight() - bodyLeft();
        int messageWidth = Math.max(10, Math.min(bodyWidth - 38, bodyWidth * 82 / 100));
        int actionWidth = teleportActionWidth();
        for (Line line : lines) {
            var message = line.message();
            boolean stamp = !message.recalled() && (previous == Long.MIN_VALUE || message.time() - previous >= 60_000);
            boolean image = message.kind().equals("emote");
            boolean event = message.recalled() || !image && !message.kind().equals("text") && !message.kind().equals("teleport");
            boolean self = minecraft.player != null && message.sender().equals(minecraft.player.getUUID());
            Component text = message.recalled() ? label(self ? "recalled_self" : "recalled_other")
                    : message.kind().equals("mod_transfer") ? QuestChatNetwork.modTransferText(message)
                    : image ? Component.empty() : message.kind().equals("text") ? QuestChatEmotes.text(message.text())
                    : label(message.kind().equals("teleport") ? self ? "teleport_sent" : "teleport_received"
                            : message.kind(), message.name());
            boolean decision = message.kind().equals("teleport") && !self;
            int max = event ? bodyWidth - 6 : messageWidth;
            var wrapped = font.split(text, Math.max(1, max - 10));
            int contentWidth = wrapped.stream().mapToInt(font::width).max().orElse(8);
            boolean reedit = self && message.recalled() && !image && !message.text().isBlank()
                    && !ClientPreferences.get().restoredQuestChatDraft(message.id());
            int decisionWidth = decision ? Math.min(actionWidth, max) : 0;
            int editWidth = reedit ? font.width(label("reedit")) + 14 : 0;
            int size = image && !event ? 32 : Math.min(max, Math.max(contentWidth + 10, Math.max(decisionWidth, editWidth)));
            int actionHeight = decision ? (size >= actionWidth ? 22 : 58) : 0;
            int h = image && !event ? 32 : (event ? 7 : 10) + wrapped.size() * 11 + actionHeight + (reedit ? 16 : 0);
            bubbles.add(new Bubble(line, wrapped, offset, size, h, stamp, event, self, reedit));
            offset += (event ? 2 : 16) + h + (stamp ? 17 : 0);
            if (!message.recalled()) previous = message.time();
        }
        int oldMax = (int) transcript.maximum();
        int newMax = Math.max(0, offset - Math.max(0, footer() - HEAD - 7));
        double position = transcript.position();
        transcriptHeight = offset;
        transcript.limit(newMax);
        if (dragPane == transcript && dragged) return;
        if (stickToBottom || oldMax == 0 && newMax > 0) transcript.jump(newMax);
        else if (prepend && newMax > oldMax) transcript.jump(position + newMax - oldMax);
    }

    @Override public void renderBackground(GuiGraphics graphics, int x, int y, float delta) {}
    @Override public boolean isPauseScreen() { return false; }
    @Override protected int animationFooterTop() { return footer(); }
    @Override protected Viewport outsideDismissBounds() { return viewport(0, 0, right(), height); }
    @Override protected Viewport slideOutBounds() { return outsideDismissBounds(); }
    @Override protected void dismissFromOutside() {
        menu = null;
        closeTo(null);
    }

    @Override public void onClose() {
        if (menu != null) menu = null;
        else if (composerTools.open()) composerTools.dismiss();
        else closeTo(null);
    }

    @Override protected void renderContents(GuiGraphics g, int mx, int my, float delta) {
        hits.clear();
        int end = right(), split = sidebar(), foot = footer();
        g.fill(0, 0, end, height, JournalOverlayArt.faded(JournalOverlayArt.panelColor(), .82F));
        g.fill(0, 0, split, height, JournalOverlayArt.faded(JournalOverlayArt.panelColor(), .68F));
        g.fill(0, 0, end, HEAD, JournalOverlayArt.faded(JournalOverlayArt.headerColor(), .94F));
        g.fill(split, HEAD, split + 1, height, JournalOverlayArt.edgeColor());
        g.fill(split + 1, foot, end, height, JournalOverlayArt.faded(JournalOverlayArt.panelColor(), .83F));
        JournalOverlayArt.rail(g, 7, HEAD - 2, end - 8);
        JournalOverlayArt.rail(g, bodyLeft(), foot, bodyRight());
        var person = selectedPerson();
        Component heading = person == null ? channelTitle(channel) : identity(person.id(), person.name());
        boolean separateHeaders = split >= 94;
        if (separateHeaders)
            drawTrimmed(g, getTitle().copy().withStyle(ChatFormatting.BOLD), 37, 14, split - 42,
                    JournalOverlayArt.titleColor());
        int headingX = separateHeaders ? bodyLeft() : 34;
        int titleSpace = bodyRight() - headingX - (person != null ? 27 : 0);
        drawTrimmed(g, heading.copy().withStyle(ChatFormatting.BOLD), headingX, 8, titleSpace, JournalOverlayArt.titleColor());
        if (person != null && view != null && view.channel().equals(channel) && view.blocked()) {
            drawTrimmed(g, label("blocked_suffix"), headingX, 21, titleSpace, JournalOverlayArt.mutedText());
        } else {
            Component subtitle = person == null ? separateHeaders ? label("channel") : getTitle()
                    : label(person.online() ? "online" : "offline");
            drawTrimmed(g, subtitle, headingX, 21, titleSpace, JournalOverlayArt.mutedText());
        }
        int baseX = composerTools.open() ? -10000 : mx;
        renderSidebar(g, baseX, my);
        renderTranscript(g, baseX, my);
        if (System.nanoTime() < statusUntil && !status.isEmpty()) {
            drawTrimmed(g, label(status), bodyLeft(), height - 14, bodyRight() - bodyLeft(), JournalOverlayArt.titleColor());
        } else if (view != null && view.channel().equals(channel) && (view.blocked() || view.blockedByPeer())) {
            drawTrimmed(g, label("blocked_send"), bodyLeft(), height - 14,
                    bodyRight() - bodyLeft(), JournalOverlayArt.mutedText());
        }
        super.renderContents(g, baseX, my, delta);
        composerTools.render(g, font, mx, my, bodyLeft(), bodyRight(), foot, composer.active && menu == null);
        renderMenu(g, mx, my);
    }

    private Component channelTitle(String key) {
        return switch (key) {
            case QuestChatNetwork.WORLD -> label("world");
            case QuestChatNetwork.ALL -> label("all");
            case QuestChatNetwork.PARTY -> view == null || view.partyName().isBlank() ? label("party")
                    : label("party_named", view.partyName());
            default -> label("private");
        };
    }

    private void renderSidebar(GuiGraphics g, int mx, int my) {
        int top = HEAD + 4, bottom = height - 8;
        if (bottom <= top) return;
        var people = view == null ? List.<Person>of() : view.people();
        conversations.limit(Math.max(0, (people.size() + 3) * ROW + 8 - (bottom - top)));
        conversations.advance(ClientPreferences.get().reducedMotion);
        g.enableScissor(0, top, sidebar(), bottom);
        int y = top - conversations.pixels();
        for (String key : List.of(QuestChatNetwork.WORLD, QuestChatNetwork.ALL, QuestChatNetwork.PARTY)) {
            boolean enabled = !key.equals(QuestChatNetwork.PARTY) || view != null && !view.partyId().isBlank();
            if (y + ROW > top && y < bottom)
                sidebarRow(g, mx, my, y, key, channelTitle(key), null, enabled, top, bottom);
            y += ROW;
        }
        JournalOverlayArt.rail(g, 7, y + 2, sidebar() - 7);
        y += 8;
        for (Person person : people) {
            if (y + ROW >= top && y < bottom)
                sidebarRow(g, mx, my, y, person.id().toString(), sidebarName(person),
                        person, true, top, bottom);
            y += ROW;
        }
        g.disableScissor();
    }

    private void sidebarRow(GuiGraphics g, int mx, int my, int y, String key, Component text, Person person,
                            boolean enabled, int top, int bottom) {
        int x = 5, w = sidebar() - 10;
        var hit = new Hit("select:" + key, x, Math.max(y, top), x + w, Math.min(bottom, y + ROW - 3), () -> select(key));
        boolean hover = enabled && menu == null && !dragged && hit.contains(mx, my);
        boolean selected = channel.equals(key);
        if (enabled) hits.add(hit);
        if (selected || hover) {
            JournalOverlayArt.slab(g, x, y, w, ROW - 3, 4, JournalOverlayArt.listSurface(selected, hover));
            if (selected) g.fill(x, y + 4, x + 2, y + ROW - 7, JournalOverlayArt.accent());
            if (hover) g.renderOutline(x + 1, y + 1, w - 2, ROW - 5, JournalOverlayArt.edgeColor());
        }
        boolean iconOnly = w < 53;
        int iconX = iconOnly ? x + (w - 16) / 2 : x + 6;
        if (person != null) faces.drawFace(g, person.id(), iconX, y + 4, 16, person.online() ? 1F : .5F);
        else channelIcon(g, key, iconX + 2, y + 6, enabled ? 0xFFFFFFFF : JournalOverlayArt.mutedText());
        boolean unread = ClientQuestChat.unread(key);
        if (unread) g.fill(x + w - 6, y + 3, x + w - 2, y + 7, JournalOverlayArt.accent());
        boolean offline = person != null && !person.online();
        if (iconOnly) {
            if (hover) setTooltipForNextRenderPass(person == null ? text : sidebarTooltip(person));
            return;
        }
        int textWidth = w - (unread ? 39 : 32);
        if (hover && font.width(text) > textWidth)
            setTooltipForNextRenderPass(person == null ? text : sidebarTooltip(person));
        drawTrimmed(g, text, x + 27, y + (offline ? 3 : 8), textWidth,
                !enabled || offline ? 0xFFB5B5B5 : JournalOverlayArt.TEXT);
        if (offline) drawTrimmed(g, label("offline"), x + 27, y + 13, w - 34, JournalOverlayArt.mutedText());
    }

    private Component sidebarName(Person person) {
        String note = ClientPreferences.get().questPlayerNotes.getOrDefault(person.id().toString(), "");
        if (note.isBlank()) return Component.literal(person.name());
        var title = Component.literal(note).withStyle(ChatFormatting.BOLD);
        return person.online() ? title.withColor(PURPLE & 0xFFFFFF) : title;
    }

    private Component sidebarTooltip(Person person) {
        Component id = identity(person.id(), person.name());
        return person.online() ? id : id.copy().append(" ").append(label("offline"));
    }

    static void channelIcon(GuiGraphics g, String key, int x, int y, int color) {
        switch (key) {
            case QuestChatNetwork.WORLD -> {
                g.fill(x + 2, y, x + 10, y + 2, color);
                g.fill(x, y + 2, x + 2, y + 10, color);
                g.fill(x + 10, y + 2, x + 12, y + 10, color);
                g.fill(x + 2, y + 10, x + 10, y + 12, color);
                g.fill(x + 2, y + 5, x + 10, y + 7, color);
                g.fill(x + 4, y + 2, x + 5, y + 5, color);
                g.fill(x + 7, y + 7, x + 8, y + 10, color);
            }
            case QuestChatNetwork.ALL -> {
                g.renderOutline(x, y + 1, 12, 9, color);
                g.fill(x + 2, y + 10, x + 4, y + 12, color);
                g.fill(x + 3, y + 4, x + 9, y + 6, color);
            }
            default -> JournalNavButton.drawIcon(g, "quest_players", x, y, 12, color);
        }
    }

    private void renderTranscript(GuiGraphics g, int mx, int my) {
        int left = bodyLeft(), right = bodyRight(), top = HEAD + 4, bottom = footer() - 2;
        if (bottom <= top) return;
        g.enableScissor(left, top, right, bottom);
        transcript.advance(ClientPreferences.get().reducedMotion);
        int origin = Math.max(top, bottom - transcriptHeight) - transcript.pixels();
        long now = System.nanoTime();
        int duration = animationMillis();
        for (var motion : messageHovers.values()) motion.target(false, now, duration);
        if (lines.isEmpty()) {
            Component empty = label(view == null || !view.channel().equals(channel) ? "loading" : "empty");
            var wrapped = font.split(empty, right - left - 4);
            int y = (top + bottom - wrapped.size() * 11) / 2;
            for (var row : wrapped) {
                g.drawString(font, row, (left + right - font.width(row)) / 2, y, JournalOverlayArt.mutedText(), false);
                y += 11;
            }
        }
        if (more && !lines.isEmpty()) {
            int center = (left + right) / 2;
            int buttonWidth = Math.min(102, right - left - 4);
            smallButton(g, mx, my, "older", label("older"), center - buttonWidth / 2, origin + 2, buttonWidth, top, bottom,
                    () -> request(QuestChatNetwork.READ, lines.getFirst().message().id().toString(), ""),
                    flight == 0 || action == QuestChatNetwork.READ && !loadingOlder);
        }
        for (Bubble item : bubbles) {
            int y = origin + item.offset;
            if (y > bottom || y + item.height + 35 < top) continue;
            renderBubble(g, mx, my, item, y, top, bottom, now, duration);
        }
        messageHovers.values().removeIf(motion -> motion.settled() && !motion.visible());
        g.disableScissor();
    }

    private void renderBubble(GuiGraphics g, int mx, int my, Bubble bubble, int y, int top, int bottom,
                              long now, int duration) {
        int left = bodyLeft() + 3, right = bodyRight() - 3;
        var line = bubble.line;
        var message = line.message();
        String id = message.id().toString();
        if (bubble.stamp) {
            var time = Instant.ofEpochMilli(message.time());
            String fullStamp = STAMP.format(time), stamp = narrowTranscript() ? CLOCK.format(time) : fullStamp;
            int center = (left + right) / 2, half = font.width(stamp) / 2 + 5;
            if (center - half > left)
                g.fill(left, y + 6, center - half, y + 7, JournalOverlayArt.edgeColor());
            if (center + half < right)
                g.fill(center + half, y + 6, right, y + 7, JournalOverlayArt.edgeColor());
            g.drawCenteredString(font, stamp, center, y + 2, JournalOverlayArt.mutedText());
            if (narrowTranscript() && mx >= center - half && mx < center + half
                    && my >= Math.max(top, y) && my < Math.min(bottom, y + 14))
                setTooltipForNextRenderPass(Component.literal(fullStamp));
            y += 17;
        }
        if (bubble.event) {
            int x = (left + right - bubble.width) / 2;
            int eventY = y;
            var eventHit = clipped("message:" + id, x, y, bubble.width, bubble.height, top, bottom,
                    () -> menu = new Menu("copy", null, line, x, Math.max(top, eventY)));
            if (eventHit != null) hits.add(eventHit);
            JournalOverlayArt.slab(g, x, y, bubble.width, bubble.height - 1, 4,
                    JournalOverlayArt.faded(JournalOverlayArt.headerColor(), .76F));
            drawLines(g, bubble.text, x + 5, y + 4, JournalOverlayArt.mutedText());
            if (bubble.reedit) {
                smallButton(g, mx, my, "reedit:" + id, label("reedit"), x + 3, y + bubble.height - 18,
                        bubble.width - 6, top, bottom, () -> restoreDraft(line), true);
            }
            return;
        }
        int faceX = bubble.self ? right - 22 : left + 2;
        int x = bubble.self ? faceX - 5 - bubble.width : faceX + 25;
        int bodyY = y + 12;
        int rowHeight = 6 + Math.max(21, bubble.height + 12);
        boolean self = bubble.self;
        var rowHit = clipped((self ? "recall:" : "message:") + id, left, y - 3, right - left, rowHeight,
                top, bottom, () -> {
                    if (message.kind().equals("emote")) menu = new Menu("emote:" + message.text(), null, line, x, bodyY);
                    else if (self) menu = new Menu(message.kind().equals("text") ? "message" : "copy", null, line, x, bodyY);
                    else menu = new Menu("received", personFor(message.sender(), message.name()), line, x, bodyY);
                });
        if (rowHit != null) hits.add(rowHit);
        boolean hover = menu == null && !dragged && rowHit != null && rowHit.contains(mx, my);
        UiMotion motion = messageHovers.get(message.id());
        if (hover && motion == null) {
            motion = new UiMotion(false, now);
            messageHovers.put(message.id(), motion);
        }
        if (hover) motion.target(true, now, duration);
        float highlight = motion == null ? 0 : motion.eased();
        if (highlight > 0) {
            JournalOverlayArt.slab(g, left, y - 3, right - left, rowHeight, 5,
                    JournalOverlayArt.faded(0x26FFFFFF, highlight));
            g.renderOutline(faceX - 1, bodyY, 22, 22, JournalOverlayArt.faded(0xFFFFFFFF, highlight));
        }
        Component name = identity(message.sender(), message.name());
        int nameWidth = Math.min(right - left - 27, font.width(name));
        drawTrimmed(g, name, bubble.self ? faceX - 5 - nameWidth : x, y, nameWidth,
                JournalOverlayArt.titleColor());
        faces.drawFace(g, message.sender(), faceX, bodyY + 1, 20, 1F);
        if (!bubble.self) {
            var faceHit = clipped("avatar:" + id, faceX, bodyY + 1, 20, 20, top, bottom,
                    () -> openPlayerMenu(personFor(message.sender(), message.name()), faceX + 21, bodyY));
            if (faceHit != null) hits.add(faceHit);
        }
        if (message.kind().equals("emote")) {
            QuestChatEmotes.drawImage(g, font, message.text(), x, bodyY, 32, 1F);
            return;
        }
        int color = JournalOverlayArt.mix(JournalOverlayArt.headerColor(), JournalOverlayArt.accent(),
                bubble.self ? .33F : .08F);
        JournalOverlayArt.slab(g, x, bodyY, bubble.width, bubble.height, 5, color);
        int tail = bubble.self ? x + bubble.width : x - 4;
        g.fill(tail, bodyY + 7, tail + 4, bodyY + 11, color);
        drawLines(g, bubble.text, x + 5, bodyY + 5, JournalOverlayArt.TEXT);
        if (message.kind().equals("text") && (message.text().contains("[xq:") || message.text().contains("[xqc:")))
            registerEmoteHits(bubble.text, x + 5, bodyY + 5, top, bottom, line, mx, my);
        if (message.kind().equals("teleport")) {
            if (!bubble.self) {
                boolean inline = bubble.width >= teleportActionWidth();
                int buttonY = bodyY + bubble.height - (inline ? 20 : 56);
                int unit = inline ? (bubble.width - 16) / 3 : bubble.width - 8;
                int stepX = inline ? unit + 4 : 0, stepY = inline ? 0 : 18;
                boolean actionable = line.actionable() && serverTime + (System.nanoTime() - receivedTime)
                        / 1_000_000L < message.time() + 5000 && (flight == 0 || action == QuestChatNetwork.READ);
                smallButton(g, mx, my, "accept:" + id, label("accept"), x + 4, buttonY, unit,
                        top, bottom, () -> request(QuestChatNetwork.ACCEPT, id, ""), actionable);
                smallButton(g, mx, my, "deny:" + id, label("deny"), x + 4 + stepX, buttonY + stepY, unit,
                        top, bottom, () -> request(QuestChatNetwork.DENY, id, ""), actionable);
                smallButton(g, mx, my, "mute:" + id, label("mute"), x + 4 + 2 * stepX, buttonY + 2 * stepY, unit,
                        top, bottom, () -> request(QuestChatNetwork.MUTE, id, ""), actionable);
            }
        }
    }

    private void registerEmoteHits(List<FormattedCharSequence> rows, int x, int y, int top, int bottom, Line line,
                                   int mx, int my) {
        for (int index = 0; index < rows.size(); index++) {
            int rowY = y + index * 11;
            if (rowY + 10 <= top || rowY >= bottom) continue;
            float[] offset = {x};
            rows.get(index).accept((position, style, character) -> {
                float advance = font.getSplitter().stringWidth(FormattedCharSequence.codepoint(character, style));
                int left = Math.round(offset[0]), width = Math.round(offset[0] + advance) - left;
                offset[0] += advance;
                String emote = style.getInsertion();
                if (emote == null || width <= 0) return true;
                var hit = clipped("emote:" + line.message().id() + ":" + rowY + ":" + left, left, rowY, width, 10,
                        top, bottom, () -> menu = new Menu("emote:" + emote, null, line, left, rowY));
                if (hit != null) {
                    hits.add(hit);
                    if (menu == null && hit.contains(mx, my)) {
                        var builtIn = QuestChatEmotes.byId(emote);
                        setTooltipForNextRenderPass(builtIn == null ? label("emote_group.custom") : builtIn.description());
                    }
                }
                return true;
            });
        }
    }

    void saveChatEmote(String id) {
        if (QuestChatEmoteFiles.validId(id)) {
            if (ClientChatEmotes.glyph(id) == 0) {
                XeroTips.show(label("emote_loading"));
                return;
            }
            if (!ClientChatEmotes.saveCustom(id)) {
                XeroTips.show(label("emote_save_failed"));
                return;
            }
        }
        var favorites = ClientPreferences.get().chatFavoriteEmotes;
        if (!favorites.contains(id) && favorites.size() >= QuestChatEmotes.FAVORITE_LIMIT) {
            XeroTips.show(label("favorite_limit", QuestChatEmotes.FAVORITE_LIMIT));
        } else {
            XeroTips.show(label(QuestChatEmotes.addFavorite(id) ? "emote_saved" : "emote_save_failed"));
        }
    }

    private void restoreDraft(Line line) {
        var message = line.message();
        var preferences = ClientPreferences.get();
        if (preferences.restoredQuestChatDraft(message.id())) return;
        composer.setValue(QuestChatEmotes.draft(message.text()));
        setFocused(composer);
        preferences.markQuestChatDraftRestored(message.id());
        layoutTranscript();
    }

    private void drawLines(GuiGraphics g, List<FormattedCharSequence> text, int x, int y, int color) {
        for (var row : text) {
            g.drawString(font, row, x, y, color, false);
            y += 11;
        }
    }

    private void drawTrimmed(GuiGraphics g, Component text, int x, int y, int w, int color) {
        if (w <= 0) return;
        var language = net.minecraft.locale.Language.getInstance();
        if (font.width(text) <= w) g.drawString(font, text, x, y, color, false);
        else {
            String ellipsis = "\u2026";
            var shortened = font.substrByWidth(text, Math.max(0, w - font.width(ellipsis)));
            g.drawString(font, language.getVisualOrder(shortened), x, y, color, false);
            g.drawString(font, ellipsis, x + font.width(shortened), y, color, false);
        }
    }

    private Component identity(UUID id, String name) {
        String note = ClientPreferences.get().questPlayerNotes.getOrDefault(id.toString(), "");
        String nickname = view != null
                ? view.people().stream().filter(person -> person.id().equals(id))
                        .map(person -> java.util.Objects.requireNonNullElse(person.nickname(), ""))
                        .findFirst().orElse("") : "";
        var result = Component.literal(name);
        if (!nickname.isBlank()) result.append(" \u00b7 ").append(Component.literal(nickname).withStyle(net.minecraft.ChatFormatting.GREEN));
        if (!note.isBlank()) result.append(" (").append(Component.literal(note).withColor(PURPLE & 0xFFFFFF)).append(")");
        return result;
    }

    private void openPlayerMenu(Person player, int x, int y) {
        if (player != null) menu = new Menu("player", player, null, x, y);
    }

    private Person personFor(UUID id, String name) {
        return view.people().stream().filter(person -> person.id().equals(id)).findFirst()
                .orElseGet(() -> new Person(id, name, minecraft.getConnection().getPlayerInfo(id) != null, false));
    }

    private void renderMenu(GuiGraphics g, int mx, int my) {
        Menu active = menu;
        if (active == null) return; // The base screen retains the closing menu surface.
        int w = Math.min(174, bodyRight() - 8), h = switch (active.kind) {
            case "player" -> 79;
            case "received" -> 101;
            case "copy" -> 34;
            default -> active.line != null && active.line.message().kind().equals("emote")
                    && active.line.message().sender().equals(minecraft.player.getUUID()) ? 79 : 57;
        };
        int x = Math.clamp(active.x, 5, Math.max(5, right() - w - 5));
        int targetY = active.y + h < footer() ? active.y : active.y - h + 20;
        int y = Math.clamp(targetY, 5, Math.max(5, height - h - 5));
        renderAnimatedMenu(g, "chat-context", active, viewport(x, y, x + w, y + h), () -> {
            JournalOverlayArt.panel(g, x, y, w, h);
            if (active.kind.startsWith("emote:")) {
                menuItem(g, mx, my, "save_emote", label("add_favorites"), x, y + 7, w, () -> {
                    saveChatEmote(active.kind.substring(6));
                    menu = null;
                }, true);
                copyItem(g, mx, my, active, x, y + 29, w);
                if (active.line.message().kind().equals("emote")
                        && active.line.message().sender().equals(minecraft.player.getUUID()))
                    menuItem(g, mx, my, "recall", label("recall"), x, y + 51, w, () -> {
                        menu = null;
                        request(QuestChatNetwork.RECALL, active.line.message().id().toString(), "");
                    }, recallable(active.line));
                return;
            }
            if (active.kind.equals("copy")) {
                copyItem(g, mx, my, active, x, y + 7, w);
                return;
            }
            if (active.kind.equals("message")) {
                menuItem(g, mx, my, "recall", label("recall"), x, y + 7, w, () -> {
                    menu = null;
                    request(QuestChatNetwork.RECALL, active.line.message().id().toString(), "");
                }, recallable(active.line));
                copyItem(g, mx, my, active, x, y + 29, w);
                return;
            }
            Person person = active.person;
            String peer = person.id().toString();
            boolean current = view != null && view.channel().equals(peer);
            menuItem(g, mx, my, "details", label("details"), x, y + 8, w, () -> {
                menu = null;
                boolean own = minecraft.player != null && minecraft.player.getUUID().equals(person.id());
                minecraft.setScreen(new AdventureProfileScreen(this, person.id(), person.name(), own, person.online()));
            }, true);
            menuItem(g, mx, my, "teleport", label("teleport"), x, y + 30, w,
                    () -> playerAction(peer, QuestChatNetwork.TELEPORT),
                    person.online() && !person.blocked() && (!current || !view.blockedByPeer()));
            menuItem(g, mx, my, "block", label(person.blocked() ? "unblock" : "block"), x, y + 52, w,
                    () -> playerAction(peer, QuestChatNetwork.BLOCK), true);
            if (active.line != null) copyItem(g, mx, my, active, x, y + 74, w);
        });
    }

    private void copyItem(GuiGraphics g, int mx, int my, Menu active, int x, int y, int w) {
        menuItem(g, mx, my, "copy", label("copy_message"), x, y, w, () -> {
            var message = active.line.message();
            boolean self = message.sender().equals(minecraft.player.getUUID());
            String value = message.recalled() ? label(self ? "recalled_self" : "recalled_other").getString()
                    : message.kind().equals("emote") ? QuestChatEmotes.token(message.text())
                    : message.kind().equals("text") ? message.text() : label(message.kind().equals("teleport")
                            ? self ? "teleport_sent" : "teleport_received" : message.kind(), message.name()).getString();
            minecraft.keyboardHandler.setClipboard(value);
            menu = null;
        }, true);
    }

    private void playerAction(String peer, int operation) {
        menu = null;
        if (!peer.equals(channel)) select(peer);
        if (peer.equals(channel)) request(operation, "", "");
    }

    private void menuItem(GuiGraphics g, int mx, int my, String id, Component text, int x, int y, int w,
                          Runnable run, boolean active) {
        smallButton(g, mx, my, "menu:" + id, text, x + 8, y, w - 16, 0, height, run, active);
    }

    private void smallButton(GuiGraphics g, int mx, int my, String id, Component text, int x, int y, int w,
                             int top, int bottom, Runnable run, boolean active) {
        var hit = clipped(id, x, y, w, 16, top, bottom, run);
        boolean hot = active && hit != null && hit.contains(mx, my) && (menu == null || id.startsWith("menu:"));
        if (active && hit != null) hits.add(hit);
        int color = JournalOverlayArt.actionSurface(false, hot, hot && pressed != null && pressed.id.equals(id));
        JournalOverlayArt.slab(g, x, y, w, 16, 4, JournalOverlayArt.faded(color, active ? 1F : .48F));
        int textWidth = Math.min(font.width(text), w - 6);
        if (hot && font.width(text) > w - 6) setTooltipForNextRenderPass(text);
        drawTrimmed(g, text, x + (w - textWidth) / 2, y + 4, w - 6,
                active ? JournalOverlayArt.actionText(false, color) : JournalOverlayArt.mutedText());
    }

    private static Hit clipped(String id, int x, int y, int w, int h, int top, int bottom, Runnable run) {
        if (y >= bottom || y + h <= top) return null;
        return new Hit(id, x, Math.max(y, top), x + w, Math.min(y + h, bottom), run);
    }

    private Hit hit(double x, double y, int button) {
        for (int i = hits.size() - 1; i >= 0; i--) {
            Hit hit = hits.get(i);
            if (hit.contains(x, y) && (menu == null || hit.id.startsWith("menu:"))
                    && (button == 0 || button == 1 && (hit.id.startsWith("avatar:")
                    || hit.id.startsWith("message:") || hit.id.startsWith("recall:")
                    || hit.id.startsWith("emote:")))) return hit;
        }
        return null;
    }

    @Override public boolean mouseClicked(double x, double y, int button) {
        if (inputBlocked()) return true;
        if (menu == null && composerTools.press(x, y, button)) {
            composerPress = true;
            return true;
        }
        if (handleOutsidePress(x, y, button)) return true;
        pressed = hit(x, y, button);
        pressedButton = button;
        if (button == 0 && menu == null) {
            dragPane = scrollPane(x, y);
            if (dragPane != null) {
                pressX = x;
                pressY = y;
                scrollAtPress = dragPane.position();
                dragged = false;
            }
        }
        if (pressed != null || dragPane != null) return true;
        if (menu != null) {
            menu = null;
            return true;
        }
        return super.mouseClicked(x, y, button);
    }

    @Override public boolean mouseReleased(double x, double y, int button) {
        if (composerPress) {
            boolean released = composerTools.release(x, y, button);
            composerPress = composerTools.pointerCaptured();
            return released;
        }
        if (inputBlocked() || composerTools.open()) return true;
        if (button == 0 && dragPane != null) {
            if (dragged) dragPane.release(true);
            dragPane = null;
            if (dragged) {
                dragged = false;
                pressed = null;
                return true;
            }
        }
        if (pressed != null && button == pressedButton) {
            Hit current = hit(x, y, button);
            String id = pressed.id;
            pressed = null;
            if (current != null && current.id.equals(id)) current.run.run();
            return true;
        }
        return super.mouseReleased(x, y, button);
    }

    @Override public void removed() {
        if (dragPane != null && dragged) dragPane.release(false);
        dragPane = null;
        dragged = false;
        pressed = null;
        composerTools.close();
        composerPress = false;
        messageHovers.clear();
        super.removed();
    }

    @Override public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        if (composerPress || composerTools.open()) return composerTools.drag(x, y, button);
        if (button != 0 || dragPane == null) return super.mouseDragged(x, y, button, dx, dy);
        if (!dragged && Math.hypot(x - pressX, y - pressY) >= 4) {
            dragged = true;
            pressed = null;
            dragPane.begin();
            if (dragPane == transcript) stickToBottom = false;
        }
        if (dragged) {
            double next = scrollAtPress + pressY - y;
            dragPane.drag(ClientPreferences.get().reducedMotion ? Math.clamp(next, 0, dragPane.maximum()) : next);
        }
        return true;
    }

    private ElasticScroll scrollPane(double x, double y) {
        if (x >= 0 && x < sidebar() && y >= HEAD + 4 && y < height - 8) return conversations;
        if (x >= sidebar() && x < right() && y >= HEAD + 4 && y < footer() - 2) return transcript;
        return null;
    }

    @Override public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        if (inputBlocked() || menu != null) return true;
        if (composerTools.open()) {
            composerTools.scroll(x, y, horizontal, vertical);
            return true;
        }
        ElasticScroll pane = scrollPane(x, y);
        if (pane != null) {
            pane.wheel(vertical * (pane == transcript ? 33 : 27));
            if (pane == transcript) stickToBottom = pane.target() >= pane.maximum() - 2;
            return true;
        }
        return super.mouseScrolled(x, y, horizontal, vertical);
    }

    @Override public boolean keyPressed(int key, int scan, int modifiers) {
        if (composerTools.open()) {
            if (!inputBlocked()) composerTools.keyPressed(key);
            return true;
        }
        if (!inputBlocked() && menu == null && composer.isFocused()
                && (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) && !hasShiftDown()) {
            sendMessage();
            return true;
        }
        if (!inputBlocked() && menu == null && composer.isFocused() && isPaste(key)) {
            String value = minecraft.keyboardHandler.getClipboard();
            String decoded = QuestChatEmotes.draft(value);
            if (!decoded.equals(value)) {
                insertChatDraft(decoded);
                return true;
            }
        }
        return super.keyPressed(key, scan, modifiers);
    }

    @Override public boolean charTyped(char codePoint, int modifiers) {
        return composerTools.open() || super.charTyped(codePoint, modifiers);
    }

    private record Hit(String id, int left, int top, int right, int bottom, Runnable run) {
        boolean contains(double x, double y) { return x >= left && x < right && y >= top && y < bottom; }
    }

    private record Menu(String kind, Person person, Line line, int x, int y) {}
    private record Bubble(Line line, List<FormattedCharSequence> text, int offset, int width, int height,
                          boolean stamp, boolean event, boolean self, boolean reedit) {}
}
