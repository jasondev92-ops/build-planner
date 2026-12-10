package com.buildplanner;

import com.google.gson.Gson;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import javax.inject.Inject;
import javax.swing.*;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.ProfileChanged;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.ui.ClientToolbar;
import net.runelite.client.ui.NavigationButton;
import net.runelite.client.ui.PluginPanel;
import net.runelite.client.util.LinkBrowser;

@PluginDescriptor(name = "Build Planner", description = "Search Sailing and house recipes and plan materials", tags = {"construction", "sailing", "recipes", "materials", "planner"})
public final class BuildPlannerPlugin extends Plugin
{
    static final String GROUP = "buildplanner";
    static final String STATE = "projectsV1";
    @Inject private ClientToolbar toolbar;
    @Inject private ConfigManager config;
    @Inject private Gson gson;
    @Inject private net.runelite.client.game.ItemManager itemManager;
    @Inject private net.runelite.api.Client client;
    @Inject private net.runelite.client.config.RuneLiteConfig runeLiteConfig;
    @Inject private net.runelite.client.ui.overlay.OverlayManager overlayManager;
    @Inject private BuildBankOverlay bankOverlay;
    @Inject private ProjectChecklistOverlay checklistOverlay;
    @Inject private BuildPlannerConfig pluginConfig;
    @Inject private net.runelite.client.chat.ChatMessageManager chatMessages;
    static final String LAST_SEEN_VERSION = "lastSeenVersion";
    // Reads the active profile's value each time, so switching profiles is handled automatically.
    private final UpdateNotice updateNotice = new UpdateNotice(ReleaseInfo.version(),
        () -> config.getConfiguration(GROUP, LAST_SEEN_VERSION),
        version -> config.setConfiguration(GROUP, LAST_SEEN_VERSION, version));
    private volatile ChecklistModel checklist = ChecklistModel.EMPTY;
    private Planner planner;
    private volatile java.util.Set<Integer> bankItems = java.util.Set.of();
    private int construction = -1, sailing = -1;
    private volatile LiveSupplies live;

    @com.google.inject.Provides
    BuildPlannerConfig provideConfig(ConfigManager manager) { return manager.getConfig(BuildPlannerConfig.class); }
    java.util.Set<Integer> bankItems() { return bankItems; }
    ChecklistModel checklist() { return checklist; }
    private void publishPlan(Planner planner)
    {
        bankItems = requiredItemIds(planner, materialMappings);
        refreshChecklist();
    }
    /** EDT only: rebuilds the overlay's read-only model from the same numbers the List tab uses. */
    private void refreshChecklist()
    {
        Planner current = planner;
        if (current == null || materialMappings == null) { checklist = ChecklistModel.EMPTY; return; }
        Planner.Project project = current.current();
        java.util.List<Supplies.Row> rows = materialMappings.calculate(current.materials(), project.manualCounts, snapshot);
        checklist = ChecklistModel.build(project, rows, materialMappings.items,
            pluginConfig.checklistHideFinished(), pluginConfig.checklistRows());
    }
    // Overlay Shift+right-click actions arrive on the client thread; planner and Swing work moves to the EDT.
    void openPanel() { SwingUtilities.invokeLater(() -> { if (navigation != null) toolbar.openPanel(navigation); }); }
    void selectNextProject() { SwingUtilities.invokeLater(() -> { if (view != null) view.selectNextProject(); }); }
    void toggleCompactChecklist()
    { config.setConfiguration(GROUP, BuildPlannerConfig.CHECKLIST_COMPACT, !pluginConfig.checklistCompact()); }
    void hideChecklist() { config.setConfiguration(GROUP, BuildPlannerConfig.SHOW_CHECKLIST, false); }
    @Subscribe public void onConfigChanged(net.runelite.client.events.ConfigChanged event)
    {
        if (!GROUP.equals(event.getGroup())) return;
        String key = event.getKey();
        SwingUtilities.invokeLater(() -> {
            refreshChecklist();
            if ("highlightBank".equals(key) && view != null) view.bankHighlightChanged();
            if (BuildPlannerConfig.TEXT_SIZE.equals(key) || BuildPlannerConfig.FONT_STYLE.equals(key)) applyTextSettings(true);
            if (BuildPlannerConfig.SHOW_UPDATE_MESSAGE_NOW.equals(key) && pluginConfig.showUpdateMessageNow()) {
                // A one-shot switch: untick it, then show the message.
                config.setConfiguration(GROUP, BuildPlannerConfig.SHOW_UPDATE_MESSAGE_NOW, false);
                showUpdate();
            }
        });
    }
    static java.util.Set<Integer> requiredItemIds(Planner planner, Supplies mappings)
    {
        java.util.Set<Integer> ids = new java.util.HashSet<>();
        for (Planner.Material m : planner.materials())
            for (int id : mappings.items.getOrDefault(m.name, new int[0])) ids.add(id);
        return java.util.Set.copyOf(ids);
    }
    private PlannerView view;
    private Supplies.Snapshot snapshot = Supplies.Snapshot.empty();
    private NavigationButton navigation;
    private PluginPanel panel;
    private Catalogue catalogue;
    private Supplies materialMappings;

    @Override protected void startUp() throws Exception
    {
        catalogue = Catalogue.load(gson);
        materialMappings = new Supplies(gson);
        LiveSupplies[] holder = new LiveSupplies[1];
        holder[0] = new LiveSupplies(client, itemManager, runeLiteConfig, new Supplies(gson), next ->
            SwingUtilities.invokeLater(() -> {
                if (live != holder[0]) return;
                snapshot = next;
                if (view != null) view.updateSupplies(next);
                refreshChecklist();
            }));
        live = holder[0];
        overlayManager.add(bankOverlay);
        overlayManager.add(checklistOverlay);
        Runnable init = () -> {
            applyTextSettings(false);
            panel = new PluginPanel(false)
            {
                private static final long serialVersionUID = 1L;
                // Called by RuneLite on the EDT whenever the Build Planner sidebar is opened.
                @Override public void onActivate() { showUpdateIfNew(); }
            };
            panel.setLayout(new BorderLayout());
            try { mount(catalogue); }
            catch (RuntimeException failure) { showRecovery(catalogue); }
            navigation = NavigationButton.builder().tooltip("Build Planner").icon(icon()).priority(8).panel(panel).build();
            toolbar.addNavigation(navigation);
        };
        if (SwingUtilities.isEventDispatchThread()) init.run(); else SwingUtilities.invokeAndWait(init);
    }

    /** EDT only. Shows the one-time update window the first time the sidebar opens after an update. */
    private void showUpdateIfNew()
    {
        if (!pluginConfig.showUpdateMessages() || !updateNotice.shouldShowOnOpen()) return;
        updateNotice.markShown();
        openUpdateWindow(true);
    }
    /** EDT only. Reopens this version's message on request (settings or Info); never changes what was recorded as seen. */
    private void showUpdate() { openUpdateWindow(false); }
    private final OneWindow<JDialog> updateWindow = new OneWindow<>(JDialog::isDisplayable, JDialog::toFront);
    private void openUpdateWindow(boolean automatic)
    {
        updateWindow.open(() -> makeUpdateWindow(automatic));
    }
    static Runnable onUpdateClosed(boolean automatic, UpdateNotice notice) { return automatic ? notice::acknowledge : () -> { }; }
    private JDialog makeUpdateWindow(boolean automatic)
    {
        String title = Announcement.title(config.getConfiguration(GROUP, LAST_SEEN_VERSION),
            config.getConfiguration(GROUP, STATE) != null, ReleaseInfo.version());
        Runnable turnOn = pluginConfig.showChecklist() ? null
            : () -> config.setConfiguration(GROUP, BuildPlannerConfig.SHOW_CHECKLIST, true);
        // Beside the sidebar when it is open, otherwise in the middle of the game window.
        java.awt.Component near = panel != null && panel.isShowing() ? panel : client.getCanvas();
        // Only the automatic message records the version as seen; reopening it by hand changes nothing.
        Runnable closed = onUpdateClosed(automatic, updateNotice);
        return UpdateDialog.show(near, title, Announcement.load(), turnOn, closed);
    }

    @Subscribe public void onProfileChanged(ProfileChanged event)
    {
        updateNotice.profileChanged();
        SwingUtilities.invokeLater(() -> {
            if (panel == null) return;
            applyTextSettings(false); // each RuneLite profile has its own Text size and Font
            try { mount(catalogue); }
            catch (RuntimeException failure) { showRecovery(catalogue); }
        });
    }

    /** EDT only. Uses the Text size and Font settings; rebuilds the open sidebar so it picks them up. */
    private void applyTextSettings(boolean rebuild)
    {
        SidebarStyle.use(pluginConfig.textSize(), pluginConfig.fontStyle());
        if (!rebuild || panel == null || view == null) return;
        int tab = view.selectedTab();
        try { mount(catalogue); view.selectTab(tab); }
        catch (RuntimeException failure) { showRecovery(catalogue); }
    }

    private void mount(Catalogue catalogue)
    {
        Planner planner = Planner.decode(catalogue, gson, config.getConfiguration(GROUP, STATE));
        this.planner = planner;
        panel.removeAll();
        view = new PlannerView(gson, catalogue, planner,
            () -> { config.setConfiguration(GROUP, STATE, planner.encode(gson)); publishPlan(planner); }, LinkBrowser::browse,
            (recipe, ready) -> loadItemImage(recipe.iconItemId, ready),
            this::loadItemImage);
        view.bankHighlight(pluginConfig::highlightBank, on -> config.setConfiguration(GROUP, "highlightBank", on));
        view.onShowUpdate(this::showUpdate);
        publishPlan(planner);
        view.updateLevels(construction, sailing);
        view.updateSupplies(snapshot);
        panel.add(view, BorderLayout.CENTER);
        panel.revalidate(); panel.repaint();
    }

    /** Game icon for an item; the callback runs once RuneLite has loaded it (or with null if unavailable). */
    private void loadItemImage(int itemId, java.util.function.Consumer<BufferedImage> ready)
    {
        net.runelite.client.util.AsyncBufferedImage image = itemManager.getImage(itemId);
        if (image == null) ready.accept(null);
        else image.onLoaded(() -> ready.accept(image));
    }

    private void showRecovery(Catalogue catalogue)
    {
        view = null; planner = null; bankItems = java.util.Set.of(); checklist = ChecklistModel.EMPTY;
        panel.removeAll();
        JTextArea message = new JTextArea("Your saved project data could not be loaded. It has not been overwritten. You can disable this plugin to preserve it, or back it up and start a fresh planner below.");
        message.setLineWrap(true); message.setWrapStyleWord(true); message.setEditable(false);
        panel.add(message, BorderLayout.CENTER);
        JButton reset = new JButton("Back up & reset");
        reset.addActionListener(e -> {
            if (JOptionPane.showConfirmDialog(panel, "Back up saved data and reset the planner?", "Recover planner", JOptionPane.YES_NO_OPTION) != JOptionPane.YES_OPTION) return;
            String raw = config.getConfiguration(GROUP, STATE);
            if (raw != null) config.setConfiguration(GROUP, "recoveryBackup" + System.currentTimeMillis(), raw);
            config.unsetConfiguration(GROUP, STATE); mount(catalogue);
        });
        panel.add(reset, BorderLayout.SOUTH);
    }

    @Override protected void shutDown() throws Exception
    {
        live = null; bankItems = java.util.Set.of(); checklist = ChecklistModel.EMPTY;
        overlayManager.remove(bankOverlay);
        overlayManager.remove(checklistOverlay);
        Runnable stop = () -> {
            view = null; planner = null; snapshot = Supplies.Snapshot.empty(); construction = -1; sailing = -1;
            if (navigation != null) toolbar.removeNavigation(navigation);
            navigation = null; panel = null;
        };
        if (SwingUtilities.isEventDispatchThread()) stop.run(); else SwingUtilities.invokeAndWait(stop);
    }

    @Subscribe public void onItemContainerChanged(net.runelite.api.events.ItemContainerChanged event)
    { LiveSupplies current=live; if (current!=null) current.containerChanged(event); }
    @Subscribe public void onGameTick(net.runelite.api.events.GameTick event)
    {
        LiveSupplies current=live; if (current==null) return;
        current.tick();
        boolean loggedIn = client.getGameState() == net.runelite.api.GameState.LOGGED_IN;
        publishLevels(current, loggedIn ? client.getBoostedSkillLevel(net.runelite.api.Skill.CONSTRUCTION) : -1,
            loggedIn ? client.getBoostedSkillLevel(net.runelite.api.Skill.SAILING) : -1);
    }
    private void publishLevels(LiveSupplies source, int con, int sail)
    {
        SwingUtilities.invokeLater(() -> {
            if (live != source) return;
            construction = con; sailing = sail;
            if (view != null) view.updateLevels(con, sail);
        });
    }
    @Subscribe public void onGameStateChanged(net.runelite.api.events.GameStateChanged event)
    {
        if (event.getGameState()==net.runelite.api.GameState.LOGGED_IN && pluginConfig.showUpdateMessages()
            && updateNotice.shouldMentionInChat()) {
            updateNotice.markMentionedInChat();
            chatMessages.queue(net.runelite.client.chat.QueuedMessage.builder()
                .type(net.runelite.api.ChatMessageType.GAMEMESSAGE)
                .runeLiteFormattedMessage(updateChatLine(ReleaseInfo.version()))
                .build());
        }
        LiveSupplies current=live; if (current!=null) {
        current.stateChanged(event.getGameState());
        if (event.getGameState()!=net.runelite.api.GameState.LOGGED_IN) publishLevels(current,-1,-1);
    } }

    static String updateChatLine(String version)
    {
        return "<col=ff981f>Build Planner was updated to " + version
            + ".</col> Open Build Planner in the sidebar to see what's new.";
    }

    private static BufferedImage icon()
    {
        BufferedImage image = new BufferedImage(24, 24, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = image.createGraphics();
        g.setColor(new Color(208, 178, 112)); g.fillRoundRect(3, 2, 18, 20, 3, 3);
        g.setColor(new Color(43, 57, 58)); g.fillRect(6, 5, 12, 14);
        g.setColor(new Color(208, 178, 112));
        for (int y = 8; y < 18; y += 4) g.fillRect(8, y, 8, 1);
        g.dispose(); return image;
    }
}
