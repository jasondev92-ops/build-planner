package com.buildplanner;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.util.HashMap;
import java.util.Map;
import javax.inject.Inject;
import net.runelite.api.MenuAction;
import net.runelite.client.game.ItemManager;
import net.runelite.client.ui.overlay.OverlayMenuEntry;
import net.runelite.client.ui.overlay.OverlayPanel;
import net.runelite.client.ui.overlay.OverlayPosition;
import net.runelite.client.ui.overlay.components.LayoutableRenderableEntity;
import net.runelite.client.ui.overlay.components.LineComponent;
import net.runelite.client.ui.overlay.components.ProgressBarComponent;
import net.runelite.client.ui.overlay.components.TextComponent;

/**
 * The on-screen project checklist. Reads only the immutable ChecklistModel the plugin publishes
 * from the Swing EDT, so it never touches planner or Swing state from the client thread.
 * RuneLite saves this overlay's Alt-drag position under its name: never rename this class.
 */
public final class ProjectChecklistOverlay extends OverlayPanel
{
    static final Color TITLE = new Color(255, 152, 31);
    static final Color CARRIED = Color.GREEN;
    static final Color BANKED = Color.YELLOW;
    static final Color SHORT = new Color(255, 64, 64);
    static final Color MUTED = new Color(214, 214, 214);
    private static final Color BAR = new Color(82, 161, 82);
    private static final Color BAR_BACK = new Color(61, 54, 45);
    private static final int WIDTH = 230, COMPACT_WIDTH = 180, ICON_W = 27, ICON_H = 24;

    private final BuildPlannerPlugin plugin;
    private final BuildPlannerConfig config;
    private final ItemManager items;
    private final Map<Integer, BufferedImage> icons = new HashMap<>();
    private OverlayMenuEntry viewEntry;

    @Inject ProjectChecklistOverlay(BuildPlannerPlugin plugin, BuildPlannerConfig config, ItemManager items)
    {
        super(plugin);
        this.plugin = plugin; this.config = config; this.items = items;
        setPosition(OverlayPosition.TOP_LEFT);
        // Fixed widths keep compact and expanded views predictable. Alt-drag moving is unaffected.
        setResizable(false);
        // RuneLite adds these to the game menu only while Shift is held during the right-click.
        addMenuEntry(MenuAction.RUNELITE_OVERLAY, "Open", "Build Planner", e -> plugin.openPanel());
        addMenuEntry(MenuAction.RUNELITE_OVERLAY, "Next project", "Build Planner", e -> plugin.selectNextProject());
        viewEntry = viewEntry(config.checklistCompact());
        addMenuEntry(MenuAction.RUNELITE_OVERLAY, "Hide", "checklist", e -> plugin.hideChecklist());
        addMenuEntry(MenuAction.RUNELITE_OVERLAY_CONFIG, "Configure", "Build Planner");
    }

    /** The menu offers the view you can switch to, not the one you are already in. */
    static String viewOption(boolean compact) { return compact ? "Switch to full view" : "Switch to compact view"; }
    /** Adds the entry at the end of the menu list; syncViewEntry moves it back to its place. */
    private OverlayMenuEntry viewEntry(boolean compact)
    { return addMenuEntry(MenuAction.RUNELITE_OVERLAY, viewOption(compact), "checklist", e -> plugin.toggleCompactChecklist()); }
    /** Client thread, like the menu building that reads these entries. Keeps the entry's place in the menu. */
    private void syncViewEntry(boolean compact)
    {
        if (viewEntry.getOption().equals(viewOption(compact))) return;
        java.util.List<OverlayMenuEntry> entries = getMenuEntries();
        int at = entries.indexOf(viewEntry);
        OverlayMenuEntry next = viewEntry(compact);
        entries.remove(entries.size() - 1);
        if (at >= 0) entries.set(at, next); else entries.add(next);
        viewEntry = next;
    }

    @Override public Dimension render(Graphics2D graphics)
    {
        ChecklistModel model = plugin.checklist();
        boolean compact = config.checklistCompact();
        syncViewEntry(compact);
        if (!config.showChecklist() || !model.hasProject()) return null;
        panelComponent.setPreferredSize(new Dimension(compact ? COMPACT_WIDTH : WIDTH, 0));
        panelComponent.setGap(new Point(0, 3));
        var children = panelComponent.getChildren();

        String builds = model.buildsTotal == 0 ? "" : model.buildsDone + " / " + model.buildsTotal + " builds";
        String percent = model.fraction < 0 ? "" : percent(model.fraction);
        children.add(LineComponent.builder().left(model.title).leftColor(TITLE)
            .right(compact ? percent : builds).build());

        if (!model.hasUnfinishedBuilds()) {
            children.add(LineComponent.builder().left(model.buildsTotal == 0 ? "No builds planned" : "All builds complete")
                .leftColor(MUTED).build());
            return super.render(graphics);
        }
        if (model.fraction >= 0) children.add(bar(model.fraction, compact ? "" : percent + " of materials"));

        if (compact) {
            if (!model.countsKnown) children.add(note("Open your bank to count"));
            else if (model.shortCount == 0) children.add(colored("All materials ready", CARRIED));
            else children.add(colored(model.shortCount + (model.shortCount == 1 ? " material short" : " materials short"), SHORT));
            return super.render(graphics);
        }

        boolean icons = config.checklistIcons();
        for (ChecklistModel.Row row : model.rows) {
            String amount = row.state == ChecklistModel.State.UNKNOWN ? "? / " + fmt(row.required)
                : fmt(row.have) + " / " + fmt(row.required);
            Color color = color(row.state);
            if (icons && row.itemId >= 0) children.add(new IconLine(icon(row.itemId), row.name, amount, color));
            else children.add(LineComponent.builder().left(row.name).right(amount).rightColor(color).build());
        }
        if (model.moreCount > 0) children.add(note("+" + model.moreCount + " more in Build Planner"));
        if (!model.countsKnown) children.add(note("Open your bank once to count"));
        else if (config.checklistCost() && model.shortCount > 0) {
            String cost = model.costToBuy.signum() > 0 ? "≈ " + ChecklistModel.shortGp(model.costToBuy) + " gp" : "—";
            if (model.unpricedMissing > 0) cost += " +" + model.unpricedMissing + " unpriced";
            children.add(LineComponent.builder().left("Still to buy").right(cost).rightColor(BANKED).build());
        }
        return super.render(graphics);
    }

    static Color color(ChecklistModel.State state)
    {
        switch (state) {
            case CARRIED: return CARRIED;
            case BANKED: return BANKED;
            case SHORT: return SHORT;
            default: return MUTED;
        }
    }
    static String percent(double fraction)
    {
        double p = Math.floor(Math.max(0, Math.min(1, fraction)) * 100);
        return (int) p + "%";
    }
    private static String fmt(long n) { return String.format(java.util.Locale.US, "%,d", n); }
    private static LineComponent note(String text) { return LineComponent.builder().left(text).leftColor(MUTED).build(); }
    private static LineComponent colored(String text, Color color) { return LineComponent.builder().left(text).leftColor(color).build(); }
    private static ProgressBarComponent bar(double fraction, String label)
    {
        ProgressBarComponent bar = new ProgressBarComponent();
        bar.setMinimum(0); bar.setMaximum(100);
        bar.setValue(Math.max(0, Math.min(1, fraction)) * 100);
        bar.setForegroundColor(BAR); bar.setBackgroundColor(BAR_BACK);
        bar.setLabelDisplayMode(ProgressBarComponent.LabelDisplayMode.TEXT_ONLY);
        bar.setCenterLabel(label);
        return bar;
    }
    private BufferedImage icon(int itemId)
    {
        // ItemManager caches and fills the image asynchronously; keep our own handle so we ask once.
        return icons.computeIfAbsent(itemId, id -> items.getImage(id));
    }

    /** One material row: scaled item picture, name, and a coloured have/need amount on the right. */
    private static final class IconLine implements LayoutableRenderableEntity
    {
        private final BufferedImage image;
        private final String left, right;
        private final Color rightColor;
        private Point location = new Point();
        private Dimension size = new Dimension(WIDTH, ICON_H);
        private final Rectangle bounds = new Rectangle();
        IconLine(BufferedImage image, String left, String right, Color rightColor)
        { this.image = image; this.left = left; this.right = right; this.rightColor = rightColor; }

        @Override public Dimension render(Graphics2D g)
        {
            FontMetrics metrics = g.getFontMetrics();
            int height = Math.max(ICON_H, metrics.getHeight() + 2);
            int x = location.x, y = location.y;
            if (image != null) g.drawImage(image, x, y + (height - ICON_H) / 2, ICON_W, ICON_H, null);
            int baseline = y + (height + metrics.getAscent() - metrics.getDescent()) / 2;
            int rightWidth = metrics.stringWidth(right);
            int textX = x + ICON_W + 5, rightX = x + size.width - rightWidth;
            String name = clip(left, metrics, rightX - textX - 6);
            text(g, name, textX, baseline, Color.WHITE);
            text(g, right, rightX, baseline, rightColor);
            Dimension d = new Dimension(size.width, height);
            bounds.setBounds(x, y, d.width, d.height);
            return d;
        }
        private static void text(Graphics2D g, String s, int x, int y, Color color)
        {
            TextComponent t = new TextComponent();
            t.setText(s); t.setPosition(new Point(x, y)); t.setColor(color); t.render(g);
        }
        private static String clip(String s, FontMetrics m, int width)
        {
            if (m.stringWidth(s) <= width) return s;
            String dots = "…";
            for (int n = s.length() - 1; n > 0; n--)
                if (m.stringWidth(s.substring(0, n) + dots) <= width) return s.substring(0, n) + dots;
            return dots;
        }
        @Override public Rectangle getBounds() { return bounds; }
        @Override public void setPreferredLocation(Point p) { location = p; }
        @Override public void setPreferredSize(Dimension d) { if (d.width > 0) size = new Dimension(d.width, ICON_H); }
    }
}
