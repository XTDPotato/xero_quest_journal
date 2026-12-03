package xtdpotato.xero_quest_journal.client;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.ChatFormatting;
import net.minecraft.locale.Language;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.lwjgl.glfw.GLFW;
import xtdpotato.xero_quest_journal.client.ScriptGuide.Category;
import xtdpotato.xero_quest_journal.client.ScriptGuide.Page;
import xtdpotato.xero_quest_journal.core.model.QuestScriptReference.Kind;

import static xtdpotato.xero_quest_journal.client.ScriptGuide.text;

final class ScriptGuideScreen extends AnimatedQuestScreen {
    private static final int ROW = 24, LINE = 13;
    private final Screen parent;
    private final ButtonStyleSheet styles = ButtonStyleSheet.load();
    private final SmoothScroll topics = new SmoothScroll(), article = new SmoothScroll();
    private final Map<Page, StyledButton> topicButtons = new LinkedHashMap<>();
    private final List<Line> lines = new ArrayList<>();
    private Category category = Category.ALL;
    private String query = "";
    private List<Page> matches = ScriptGuide.PAGES;
    private Page selected;
    private EditBox search;
    private StyledButton copy;
    private record Line(FormattedCharSequence text, int y, int color) {}
    private boolean copied;

    ScriptGuideScreen(Screen parent, Kind kind) {
        super(text("title"));
        this.parent = parent;
        selected = ScriptGuide.PAGES.stream().filter(page -> page.id().equals(ScriptGuide.initialPage(kind)))
                .findFirst().orElseThrow();
    }

    private int margin() { return Math.max(10, (width - 1030) / 2); }
    private int right() { return width - margin(); }
    private int leftWidth() { return Math.min(240, (right() - margin()) * 34 / 100); }
    private int divider() { return margin() + leftWidth(); }
    private int articleLeft() { return divider() + 12; }
    private int bodyTop() { return 80; }
    private int bottom() { return height - 40; }

    @Override protected void init() {
        clearWidgets();
        topicButtons.clear();
        int filterWidth = Math.min(148, (right() - margin()) / 3);
        search = addRenderableWidget(new EditBox(font, margin() + 1, 42,
                right() - margin() - filterWidth - 9, 22, text("search")));
        search.setMaxLength(120);
        search.setHint(text("search"));
        search.setValue(query);
        search.setResponder(value -> {
            query = value;
            refresh();
        });
        addRenderableWidget(new StyledChoiceButton<>(right() - filterWidth, 42, filterWidth, 22,
                text("filter"), Arrays.asList(Category.values()), category, ScriptGuide::label, choice -> {
                    category = choice;
                    refresh();
                }, styles, "script-guide-category"));
        for (Page page : ScriptGuide.PAGES) {
            topicButtons.put(page, addRenderableWidget(new StyledButton(margin(), bodyTop(), leftWidth() - 10, ROW - 2,
                    page.title(), ignored -> showTopic(page), styles,
                    "script-guide-topic-" + page.id(), "toolbar-button") {
                @Override protected void renderSurface(GuiGraphics g, ButtonStyle style, int background, int border) {
                    boolean selected = selectionHighlighted();
                    if (!selected && !isHoveredOrFocused()) return;
                    g.fill(getX(), getY(), getRight(), getBottom(),
                            JournalOverlayArt.listSurface(selected, isHoveredOrFocused()));
                    if (selected) g.fill(getX(), getY(), getX() + 2, getBottom(), JournalOverlayArt.accent());
                }

                @Override protected void renderContent(GuiGraphics g, ButtonStyle style, int color) {
                    var label = font.substrByWidth(getMessage(), getWidth() - 16);
                    g.drawString(font, Language.getInstance().getVisualOrder(label), getX() + 8,
                            getY() + (getHeight() - font.lineHeight) / 2, JournalOverlayArt.TEXT, false);
                }
            }));
        }
        addRenderableWidget(new ScrollRail(divider() - 8, bodyTop(), bottom() - bodyTop(), topics));
        addRenderableWidget(new ScrollRail(right() - 8, bodyTop(), bottom() - bodyTop(), article));
        addRenderableWidget(JournalOverlayArt.action(right() - 88, height - 32, 88,
                Component.translatable("gui.back"), this::onClose, styles, "script-guide-back", false));
        copy = addRenderableWidget(new StyledButton(articleLeft(), height - 32, 108, 24, text("copy"),
                ignored -> {
                    if (selected == null || selected.code().isEmpty()) return;
                    minecraft.keyboardHandler.setClipboard(selected.code());
                    copied = true;
                    copy.setMessage(text("copied"));
                }, styles, "script-guide-copy", "toolbar-button"));
        layoutArticle();
        topics.limit(matches.size() * ROW - (bottom() - bodyTop()));
        int selectedIndex = matches.indexOf(selected);
        if (selectedIndex >= 0 && (selectedIndex * ROW < topics.position()
                || (selectedIndex + 1) * ROW > topics.position() + bottom() - bodyTop()))
            topics.jump(selectedIndex * ROW);
        layoutTopics();
    }

    private void showTopic(Page page) {
        selected = page;
        copied = false;
        article.jump(0);
        layoutArticle();
        layoutTopics();
    }

    private void refresh() {
        matches = ScriptGuide.PAGES.stream().filter(page -> page.matches(category, query)).toList();
        selected = matches.contains(selected) ? selected : matches.isEmpty() ? null : matches.getFirst();
        copied = false;
        topics.limit(matches.size() * ROW - (bottom() - bodyTop()));
        topics.jump(Math.max(0, matches.indexOf(selected)) * ROW);
        article.jump(0);
        layoutArticle();
        layoutTopics();
    }

    private void layoutTopics() {
        topicButtons.forEach((page, button) -> {
            int index = matches.indexOf(page);
            int y = bodyTop() + index * ROW - topics.pixels();
            boolean shown = index >= 0 && y + ROW - 2 > bodyTop() && y < bottom();
            button.active = button.visible = shown;
            if (shown) {
                button.setY(y);
                button.setSelectionHighlighted(page == selected);
            }
        });
    }

    private int addLines(Component text, int y, int color) {
        for (var line : font.split(text, Math.max(20, right() - articleLeft() - 22))) {
            lines.add(new Line(line, y, color));
            y += LINE;
        }
        return y;
    }

    private void layoutArticle() {
        lines.clear();
        int y = 5;
        copy.active = copy.visible = selected != null && !selected.code().isEmpty();
        copy.setMessage(text(copied ? "copied" : "copy"));
        if (selected == null) {
            y = addLines(text("empty"), y, JournalOverlayArt.TEXT);
        } else {
            y = addLines(ScriptGuide.label(selected.category()), y, JournalOverlayArt.accent()) + 4;
            y = addLines(selected.title().copy().withStyle(ChatFormatting.BOLD), y, JournalOverlayArt.titleColor()) + 10;
            for (Component paragraph : selected.paragraphs())
                y = addLines(paragraph, y, JournalOverlayArt.TEXT) + 8;
            if (!selected.code().isEmpty()) {
                y = addLines(text("code").copy().withStyle(ChatFormatting.BOLD), y, JournalOverlayArt.accent()) + 3;
                for (String line : selected.code().split("\n", -1))
                    y = addLines(Component.literal(line.isEmpty() ? " " : line), y, JournalOverlayArt.TEXT);
            }
        }
        article.limit(y + 8 - (bottom() - bodyTop()));
    }

    @Override protected Viewport widgetViewport(AbstractWidget widget) {
        if (topicButtons.containsValue(widget)) return viewport(margin(), bodyTop(), divider() - 9, bottom());
        return null;
    }

    @Override protected void renderContents(GuiGraphics g, int x, int y, float delta) {
        backdrop(g, JournalOverlayArt.panelColor());
        g.fill(0, 0, width, 32, JournalOverlayArt.headerColor());
        g.drawString(font, title.copy().withStyle(ChatFormatting.BOLD), margin(), 12, JournalOverlayArt.titleColor(), false);
        JournalOverlayArt.rail(g, margin(), 33, right());
        g.fill(divider() + 2, bodyTop(), divider() + 3, bottom(), JournalOverlayArt.edgeColor());
        g.drawString(font, text("results", matches.size()), margin(), 68, JournalOverlayArt.TEXT, false);
        JournalOverlayArt.rail(g, margin(), height - 37, right());
        topics.advance();
        article.advance();
        layoutTopics();
        g.enableScissor(articleLeft(), bodyTop(), right() - 9, bottom());
        for (Line line : lines) {
            int drawY = bodyTop() + line.y() - article.pixels();
            if (drawY + LINE >= bodyTop() && drawY < bottom())
                g.drawString(font, line.text(), articleLeft(), drawY, line.color(), false);
        }
        g.disableScissor();
        super.renderContents(g, x, y, delta);
    }

    @Override public boolean mouseScrolled(double x, double y, double horizontal, double vertical) {
        if (inputBlocked() || scrollChoicePopup(x, y, horizontal, vertical)) return true;
        if (x >= margin() && x < right() && y >= bodyTop() && y < bottom()) {
            (x < divider() + 4 ? topics : article).wheel(vertical * 36);
            return true;
        }
        return super.mouseScrolled(x, y, horizontal, vertical);
    }

    @Override public boolean keyPressed(int key, int scan, int modifiers) {
        if (inputBlocked()) return true;
        if (key == GLFW.GLFW_KEY_F && hasControlDown()) {
            setFocused(search);
            search.setCursorPosition(search.getValue().length());
            search.setHighlightPos(0);
            return true;
        }
        if (!search.isFocused() && (key == GLFW.GLFW_KEY_PAGE_DOWN || key == GLFW.GLFW_KEY_PAGE_UP)) {
            article.wheel((bottom() - bodyTop()) * (key == GLFW.GLFW_KEY_PAGE_UP ? .8 : -.8));
            return true;
        }
        return super.keyPressed(key, scan, modifiers);
    }

    @Override public void onClose() { closeTo(parent); }
    @Override public boolean isPauseScreen() { return false; }
}
