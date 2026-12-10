package com.buildplanner;

import static com.buildplanner.SidebarStyle.*;

import java.awt.*;
import java.awt.datatransfer.StringSelection;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import javax.swing.*;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import net.runelite.client.ui.components.IconTextField;

/**
 * The Build Planner sidebar: Find, Plan, List and Info. The same Swing panel is used by RuneLite and the
 * offline visual checks. Everything here runs on the Swing thread.
 */
public final class PlannerView extends JPanel
{
    private static final long serialVersionUID = 1L;
    private static final String[] TAB_NAMES = {"Find", "Plan", "List", "Info"};
    private static final int LEVELS_WIDTH = 120;
    /** Room for a Plan card's title between its picture and fold arrow, so long words never get cut off. */
    private static int planTitleWidth() { return CARD_WIDTH - CARD_ICON_W - control() - 44; }
    /** The result list shows up to 5 rows (3 at large text) and shrinks when fewer recipes match, leaving room for the card. */
    private void sizeResults(int matches)
    {
        if (resultScroll == null) return;
        int rows = Math.max(1, Math.min(matches, roomy() ? 3 : 5));
        Dimension size = new Dimension(190, rows * rowHeight() + 2);
        if (!size.equals(resultScroll.getPreferredSize())) { resultScroll.setPreferredSize(size); resultScroll.revalidate(); }
    }
    /** Two lines of text plus padding: recipe rows grow with the Text size setting. */
    private static int rowHeight() { return Math.max(34, 2 * line() + 8); }
    private static final int ROW_ICON_W = 27, ROW_ICON_H = 24, CARD_ICON_W = 36, CARD_ICON_H = 32, MAT_ICON_W = 22, MAT_ICON_H = 20;

    private final Catalogue catalogue;
    private final Planner planner;
    private final Runnable persist;
    private final Consumer<String> openLink;
    private final Supplies supplyCalculator;
    private final BiConsumer<Recipe, Consumer<BufferedImage>> loadPicture;
    private final BiConsumer<Integer, Consumer<BufferedImage>> loadItem;
    // Loaded pictures by "r:<recipe id>" or "i:<item id>", and who is waiting for each.
    private final Map<String, BufferedImage> pictures = new HashMap<>();
    private final Map<String, List<Runnable>> waiting = new HashMap<>();
    private final Map<String, ImageIcon> scaled = new HashMap<>();

    // Header
    private final JComboBox<Planner.Project> projects = new JComboBox<>();
    private final JLabel[] tabLabels = new JLabel[TAB_NAMES.length];
    private final JPanel tabBody = new JPanel(new CardLayout());
    private int tab;

    // Find
    private final IconTextField search = new IconTextField();
    private final Segmented category = new Segmented("All", "Construction", "Sailing");
    private final JComboBox<String> boat = new JComboBox<>(new String[]{"All boats", "Raft", "Skiff", "Sloop"});
    private final JComboBox<String> room = new JComboBox<>();
    private final JComboBox<String> shortcut = new JComboBox<>(new String[]{"All recipes", "Within my levels", "Have materials"});
    private final DefaultListModel<Recipe> results = new DefaultListModel<>();
    private final JList<Recipe> list = new JList<>(results);
    private final JLabel count = label("", small(), MUTED);
    private final JLabel picture = new JLabel("", SwingConstants.CENTER);
    private final JTextArea recipeTitle = text("", bold(), WHITE);
    private final JLabel levels = label("", small(), TEXT);
    private final JTextArea detail = text("", small(), TEXT);
    private final JPanel recipeMaterials = new Column(3);
    private final JTextArea extras = text("", small(), MUTED);
    private final JCheckBox scratch = new JCheckBox("Include earlier upgrades");
    private final SpinnerNumberModel quantity = new SpinnerNumberModel(1, 1, Planner.MAX_QUANTITY, 1);
    private final Stepper findStepper = new Stepper("findQuantity");
    private JScrollPane detailScroll, resultScroll;
    private final JButton add = primary("Add to plan");
    private final JButton wiki = button("Wiki");
    private String picturedRecipe;
    private int pictureRequest;
    private int construction = -1, sailing = -1;
    private boolean updatingResults;

    // Plan
    private final JPanel plan = new Column(8);
    private final JComboBox<String> planRoom = new JComboBox<>();
    // Presentation state only; weak keys avoid retaining removed builds or old profiles.
    private final Map<Planner.Entry, Boolean> collapsed = new java.util.WeakHashMap<>();

    // List
    private final JPanel materials = new Column(8);
    private Supplies.Snapshot supplies = Supplies.Snapshot.empty();
    private boolean materialsDirty;
    private BooleanSupplier bankHighlightOn;
    private Consumer<Boolean> setBankHighlight;
    private boolean refocusCountMode;
    private Runnable showUpdate;
    private JButton updateButton;

    private final JLabel status = label(" ", small(), MUTED);
    private boolean refreshing;

    public PlannerView(com.google.gson.Gson gson, Catalogue catalogue, Planner planner, Runnable persist, Consumer<String> openLink)
    {
        this(gson, catalogue, planner, persist, openLink, (recipe, ready) -> {});
    }

    public PlannerView(com.google.gson.Gson gson, Catalogue catalogue, Planner planner, Runnable persist, Consumer<String> openLink,
        BiConsumer<Recipe, Consumer<BufferedImage>> loadPicture)
    {
        this(gson, catalogue, planner, persist, openLink, loadPicture, (id, ready) -> {});
    }

    public PlannerView(com.google.gson.Gson gson, Catalogue catalogue, Planner planner, Runnable persist, Consumer<String> openLink,
        BiConsumer<Recipe, Consumer<BufferedImage>> loadPicture, BiConsumer<Integer, Consumer<BufferedImage>> loadItem)
    {
        this.catalogue = catalogue; this.planner = planner; this.persist = persist; this.openLink = openLink;
        this.loadPicture = loadPicture; this.loadItem = loadItem;
        this.supplyCalculator = new Supplies(gson);
        setLayout(new BorderLayout());
        setBackground(PANEL);
        setPreferredSize(new Dimension(225, 720));

        add(header(), BorderLayout.NORTH);
        tabBody.setOpaque(false);
        tabBody.add(findTab(), "Find");
        tabBody.add(scroll(plan), "Plan");
        tabBody.add(scroll(materials), "List");
        tabBody.add(scroll(infoTab()), "Info");
        add(tabBody, BorderLayout.CENTER);
        status.setFont(small());
        status.setBorder(BorderFactory.createEmptyBorder(3, 8, 4, 8));
        add(status, BorderLayout.SOUTH);
        selectTab(0);
        refreshProjects(); filter(); refreshPlan(); refreshMaterials();
    }

    // ---------------------------------------------------------------- header

    private JPanel header()
    {
        JPanel header = new Column(8);
        header.setOpaque(true); header.setBackground(CARD);
        header.setBorder(BorderFactory.createEmptyBorder(9, 8, 0, 8));
        JLabel version = label("v" + ReleaseInfo.version(), small(), MUTED);
        version.setToolTipText("Build Planner version " + ReleaseInfo.version());
        JLabel title = label("Build Planner", bold(), WHITE);
        if (!fitsInRow(FULL_WIDTH, 6, title, version)) {
            // Large text: the version gets its own line so the title is never cut off.
            header.add(title);
            header.add(version);
        } else {
            JPanel titleRow = new JPanel(new BorderLayout()); titleRow.setOpaque(false);
            titleRow.add(title, BorderLayout.CENTER);
            titleRow.add(version, BorderLayout.EAST);
            titleRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, line() + 4));
            header.add(titleRow);
        }

        JPanel projectRow = new JPanel(new BorderLayout(4, 0)); projectRow.setOpaque(false);
        projects.setToolTipText("Your projects. Each keeps its own builds and counts.");
        projectRow.add(projects, BorderLayout.CENTER);
        JPanel projectButtons = new JPanel(new GridLayout(1, 2, 4, 0)); projectButtons.setOpaque(false);
        JButton create = square("+", "New project", ORANGE);
        create.addActionListener(e -> guard(this::newProject));
        JButton more = square("⋯", "Rename or delete project", TEXT);
        JPopupMenu menu = new JPopupMenu();
        JMenuItem rename = new JMenuItem("Rename project…"); rename.addActionListener(e -> guard(this::renameProject));
        JMenuItem delete = new JMenuItem("Delete project…"); delete.addActionListener(e -> guard(this::deleteProject));
        menu.add(rename); menu.add(delete);
        more.addActionListener(e -> menu.show(more, 0, more.getHeight()));
        projectButtons.add(create); projectButtons.add(more);
        projectRow.add(projectButtons, BorderLayout.EAST);
        projects.setFont(small());
        projectRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, control()));
        header.add(projectRow);
        projects.addActionListener(e -> {
            if (!refreshing && projects.getSelectedItem() != null) {
                planner.select((Planner.Project) projects.getSelectedItem()); changed();
            }
        });

        JPanel tabRow = new JPanel(new GridLayout(1, TAB_NAMES.length)); tabRow.setOpaque(false);
        for (int i = 0; i < TAB_NAMES.length; i++) {
            int index = i;
            JLabel t = label(TAB_NAMES[i], regular(), MUTED);
            t.setName("tab:" + TAB_NAMES[i]);
            t.setHorizontalAlignment(SwingConstants.CENTER);
            t.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            t.addMouseListener(new java.awt.event.MouseAdapter() {
                @Override public void mousePressed(java.awt.event.MouseEvent e) { selectTab(index); tabRow.requestFocusInWindow(); }
            });
            tabLabels[i] = t; tabRow.add(t);
        }
        tabRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, control() + 2));
        tabRow.setName("tabRow");
        tabRow.setToolTipText("Tabs: use Left and Right to switch");
        tabRow.getAccessibleContext().setAccessibleName("Build Planner tabs");
        arrowKeys(tabRow, () -> selectTab((tab + TAB_NAMES.length - 1) % TAB_NAMES.length), () -> selectTab((tab + 1) % TAB_NAMES.length));
        focusOutline(tabRow, CARD);
        header.add(tabRow);
        return header;
    }

    void selectTab(int index)
    {
        tab = index;
        for (int i = 0; i < tabLabels.length; i++) {
            boolean on = i == index;
            tabLabels[i].setForeground(on ? WHITE : MUTED);
            tabLabels[i].setBorder(on
                ? BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(0, 0, 2, 0, ORANGE), BorderFactory.createEmptyBorder(5, 0, 4, 0))
                : BorderFactory.createEmptyBorder(5, 0, 6, 0));
        }
        ((CardLayout) tabBody.getLayout()).show(tabBody, TAB_NAMES[index]);
        if (index == 2 && materialsDirty) refreshMaterials();
    }

    // ---------------------------------------------------------------- Find

    private JPanel findTab()
    {
        JPanel find = new JPanel(new BorderLayout(0, 6));
        find.setOpaque(false);
        find.setBorder(BorderFactory.createEmptyBorder(8, 8, 0, 8));

        JPanel filters = new Column(6);
        search.setIcon(IconTextField.Icon.SEARCH);
        search.setBackground(CARD);
        search.setToolTipText("Search recipes or materials");
        search.setPreferredSize(new Dimension(100, control() + 2));
        search.setMaximumSize(new Dimension(Integer.MAX_VALUE, control() + 2));
        filters.add(search);
        category.setToolTipText("Show all recipes, house Construction only, or Sailing only. Left and Right change it.");
        category.getAccessibleContext().setAccessibleName("Recipe type");
        filters.add(category);
        room.addItem("All rooms");
        catalogue.rooms().forEach(room::addItem);
        room.setToolTipText("Filter player-owned house furniture by room. All rooms includes other Construction and Sailing recipes.");
        boat.setToolTipText("Show recipes for one boat.");
        boat.setVisible(false);
        shortcut.setToolTipText("Within my levels checks your current boosted levels. Have materials checks your counted supplies.");
        for (JComboBox<String> box : List.of(room, boat, shortcut, planRoom)) box.setFont(small());
        // Side by side normally; stacked at large text so "Within my levels" is never cut off.
        JPanel choices = new JPanel(roomy() ? new GridLayout(2, 1, 0, 4) : new GridLayout(1, 2, 4, 0)); choices.setOpaque(false);
        JPanel placeSlot = new JPanel(new CardLayout()); placeSlot.setOpaque(false);
        placeSlot.add(room, "room"); placeSlot.add(boat, "boat");
        choices.add(placeSlot); choices.add(shortcut);
        choices.setMaximumSize(new Dimension(Integer.MAX_VALUE, roomy() ? 2 * control() + 4 : control()));
        filters.add(choices);
        count.setMaximumSize(new Dimension(Integer.MAX_VALUE, line() + 2));
        filters.add(count);
        find.add(filters, BorderLayout.NORTH);

        list.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        list.setBackground(PANEL);
        // Fixed geometry avoids measuring every recipe whenever the search changes; one reused renderer.
        list.setFixedCellHeight(rowHeight());
        list.setFixedCellWidth(190);
        list.setCellRenderer(new RecipeRow());
        resultScroll = scroll(list);
        sizeResults(6);
        resultScroll.setBorder(BorderFactory.createEmptyBorder());

        JPanel card = SidebarStyle.card(6);
        JPanel head = new JPanel(new BorderLayout(8, 0)); head.setOpaque(false);
        picture.setName("recipePicture");
        Dimension pic = new Dimension(CARD_ICON_W, CARD_ICON_H);
        picture.setPreferredSize(pic); picture.setMinimumSize(pic);
        picture.setFont(small()); picture.setForeground(MUTED);
        head.add(picture, BorderLayout.WEST);
        JPanel names = new Column(0);
        names.add(recipeTitle); names.add(levels);
        head.add(names, BorderLayout.CENTER);
        card.add(head);
        detail.setName("recipeDetail");
        card.add(detail);
        JLabel materialsTitle = label("MATERIALS", small(), ORANGE);
        materialsTitle.setName("recipeMaterialsTitle");
        card.add(materialsTitle);
        recipeMaterials.setName("recipeMaterials");
        card.add(recipeMaterials);
        scratch.setFont(small()); scratch.setForeground(TEXT); scratch.setOpaque(false);
        scratch.setToolTipText("Add the materials for every earlier upgrade, starting from the first build.");
        scratch.addActionListener(e -> showRecipe());
        card.add(scratch);
        card.add(extras);
        JPanel cardHolder = new Column(0);
        cardHolder.add(card);
        detailScroll = scroll(cardHolder);

        JPanel middle = new JPanel(new BorderLayout(0, 6)); middle.setOpaque(false);
        middle.add(resultScroll, BorderLayout.NORTH);
        middle.add(detailScroll, BorderLayout.CENTER);
        find.add(middle, BorderLayout.CENTER);

        JPanel actions = new JPanel(new BorderLayout(4, 0)); actions.setOpaque(false);
        actions.setBorder(BorderFactory.createEmptyBorder(0, 0, 2, 0));
        findStepper.show(1);
        findStepper.setToolTipText("How many builds or crafting actions to add");
        findStepper.minus.addActionListener(e -> stepFind(-1));
        findStepper.plus.addActionListener(e -> stepFind(1));
        findStepper.value.addActionListener(e -> guard(() -> {
            Long n = askNumber("How many builds or actions?", (Integer) quantity.getValue(), 1, Planner.MAX_QUANTITY);
            if (n != null) { int q = n.intValue(); quantity.setValue(q); findStepper.show(q); showRecipe(); }
        }));
        add.addActionListener(e -> guard(this::addRecipe));
        wiki.setToolTipText("Open this recipe on the OSRS Wiki");
        wiki.addActionListener(e -> { if (list.getSelectedValue() != null) openLink.accept(list.getSelectedValue().source); });
        if (!fitsInRow(FULL_WIDTH, 4, findStepper, add, wiki)) {
            // Large text: amount and Wiki on one row, Add to plan full width below.
            JPanel top = new JPanel(new BorderLayout(4, 0)); top.setOpaque(false);
            top.add(findStepper, BorderLayout.WEST); top.add(wiki, BorderLayout.EAST);
            actions.setLayout(new GridLayout(2, 1, 0, 4));
            actions.add(top); actions.add(add);
            actions.setPreferredSize(new Dimension(190, 2 * control() + 6));
        } else {
            actions.add(findStepper, BorderLayout.WEST);
            actions.add(add, BorderLayout.CENTER);
            actions.add(wiki, BorderLayout.EAST);
            actions.setPreferredSize(new Dimension(190, control() + 2));
        }
        find.add(actions, BorderLayout.SOUTH);

        list.addListSelectionListener(e -> {
            if (!updatingResults && !e.getValueIsAdjusting()) { scratch.setSelected(false); showRecipe(); }
        });
        search.getDocument().addDocumentListener(new DocumentListener() {
            public void insertUpdate(DocumentEvent e) { filter(); }
            public void removeUpdate(DocumentEvent e) { filter(); }
            public void changedUpdate(DocumentEvent e) { filter(); }
        });
        shortcut.addActionListener(e -> filter());
        room.addActionListener(e -> filter());
        boat.addActionListener(e -> { filter(); });
        category.onChange(value -> {
            boolean sailingOnly = "Sailing".equals(value);
            room.setEnabled(!sailingOnly);
            if (sailingOnly) room.setSelectedIndex(0); else boat.setSelectedIndex(0);
            boat.setVisible(sailingOnly); room.setVisible(!sailingOnly);
            ((CardLayout) placeSlot.getLayout()).show(placeSlot, sailingOnly ? "boat" : "room");
            filter();
        });
        return find;
    }

    private void stepFind(int by)
    {
        int n = Math.max(1, Math.min(Planner.MAX_QUANTITY, (Integer) quantity.getValue() + by));
        quantity.setValue(n); findStepper.show(n); showRecipe();
    }

    /**
     * One reused renderer: icon, name, place, and the required level coloured by whether you have it.
     * It paints directly instead of laying out child labels, which keeps long lists fast and always sized right.
     */
    private final class RecipeRow extends JComponent implements ListCellRenderer<Recipe>
    {
        private static final long serialVersionUID = 1L;
        private Recipe recipe; private boolean selected; private ImageIcon image;
        private String levelText; private Color levelColor;
        RecipeRow() { setOpaque(true); }
        @Override public Component getListCellRendererComponent(JList<? extends Recipe> l, Recipe r, int index, boolean selected, boolean focus)
        {
            this.recipe = r; this.selected = selected;
            image = recipeIcon(r, ROW_ICON_W, ROW_ICON_H, l::repaint);
            levelText = r.sailing > 0 ? r.construction + "/" + r.sailing : Integer.toString(r.construction);
            if (construction < 0) levelColor = TEXT;
            else {
                boolean ok = construction >= r.construction && (r.sailing <= 0 || sailing >= r.sailing);
                levelColor = ok ? CARRIED : SHORT;
                if (ok) levelText += " ✓";
            }
            setToolTipText(r.label() + " — " + place(r));
            return this;
        }
        /** What the row says, for screen readers and tests. */
        String rowText() { return recipe == null ? "" : recipe.name + "\n" + place(recipe) + "\n" + levelText; }
        @Override protected void paintComponent(Graphics g)
        {
            Graphics2D g2 = (Graphics2D) g.create();
            // The pixel game font is drawn crisp; the Clear font is smoothed.
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, SidebarStyle.type().style == BuildPlannerConfig.FontStyle.CLEAR
                ? RenderingHints.VALUE_TEXT_ANTIALIAS_ON : RenderingHints.VALUE_TEXT_ANTIALIAS_OFF);
            int w = getWidth(), h = getHeight();
            g2.setColor(selected ? ROW_SELECTED : PANEL); g2.fillRect(0, 0, w, h);
            if (selected) { g2.setColor(ORANGE); g2.fillRect(0, 0, 3, h); }
            int x = 7;
            if (image != null) image.paintIcon(this, g2, x, (h - ROW_ICON_H) / 2);
            x += ROW_ICON_W + 6;
            g2.setFont(small());
            FontMetrics fm = g2.getFontMetrics();
            int levelWidth = fm.stringWidth(levelText);
            int line = fm.getHeight();
            int top = (h - 2 * line) / 2 + fm.getAscent();
            // Name gets the whole first line; place and required level share the second.
            g2.setColor(WHITE); g2.drawString(fit(recipe.name, fm, w - 6 - x), x, top);
            g2.setColor(MUTED); g2.drawString(fit(place(recipe), fm, w - 6 - levelWidth - 8 - x), x, top + line);
            g2.setColor(levelColor); g2.drawString(levelText, w - 6 - levelWidth, top + line);
            g2.dispose();
        }
    }
    private static String fit(String s, FontMetrics fm, int width)
    {
        if (fm.stringWidth(s) <= width) return s;
        String dots = "…";
        int n = s.length();
        while (n > 0 && fm.stringWidth(s.substring(0, n) + dots) > width) n--;
        return s.substring(0, n).strip() + dots;
    }

    static String place(Recipe r)
    {
        if (!r.rooms.isEmpty()) {
            if (r.rooms.size() <= 2) return String.join(", ", r.rooms);
            return r.rooms.get(0) + ", " + r.rooms.get(1) + " +" + (r.rooms.size() - 2);
        }
        if ("Sailing".equals(r.category)) return r.boat == null || "Any".equals(r.boat) ? "Sailing" : "Sailing · " + r.boat;
        return "Other construction";
    }

    private static String color(Color c) { return String.format("#%02x%02x%02x", c.getRed(), c.getGreen(), c.getBlue()); }
    private static String mark(int actual, int required)
    {
        if (actual < 0) return "<font color='" + color(MUTED) + "'>?</font>";
        return actual >= required ? "<font color='" + color(CARRIED) + "'>✓</font>" : "<font color='" + color(SHORT) + "'>✗</font>";
    }
    /** Selects the next project in the list (wrapping), as if picked from the project menu. */
    public void selectNextProject()
    {
        List<Planner.Project> all = planner.state.projects;
        if (all.size() < 2) return;
        int next = (all.indexOf(planner.current()) + 1) % all.size();
        planner.select(all.get(next)); refreshProjects(); changed();
        status.setText("Showing " + planner.current().name);
    }
    private void refreshProjects()
    {
        refreshing = true; projects.removeAllItems();
        for (Planner.Project p : planner.state.projects) projects.addItem(p);
        projects.setSelectedItem(planner.current()); refreshing = false;
    }
    private void newProject()
    {
        String name = JOptionPane.showInputDialog(this, "Project name (up to 60 characters)");
        if (name != null) { planner.create(name); refreshProjects(); changed(); }
    }
    private void renameProject()
    {
        String name = JOptionPane.showInputDialog(this, "Project name", planner.current().name);
        if (name != null) { planner.rename(name); refreshProjects(); changed(); }
    }
    private void deleteProject()
    {
        if (JOptionPane.showConfirmDialog(this, "Delete \"" + planner.current().name + "\" and its manual counts?", "Delete project",
            JOptionPane.YES_NO_OPTION) == JOptionPane.YES_OPTION)
        { planner.deleteCurrent(); refreshProjects(); changed(); }
    }

    private void filter()
    {
        String selected = list.getSelectedValue() == null ? null : list.getSelectedValue().id;
        List<Recipe> found = catalogue.search(search.getText(), category.value(), (String) boat.getSelectedItem(), (String) room.getSelectedItem());
        if (shortcut.getSelectedIndex() == 1)
            found.removeIf(r -> construction < r.construction || (r.sailing > 0 && sailing < r.sailing));
        if (shortcut.getSelectedIndex() == 2) found.removeIf(r -> !hasMaterials(r));
        updatingResults = true;
        try
        {
            results.clear();
            results.addAll(found);
            int index = 0;
            for (int i = 0; i < results.size(); i++) if (results.get(i).id.equals(selected)) index = i;
            if (!results.isEmpty()) { list.setSelectedIndex(index); list.ensureIndexIsVisible(index); }
            scratch.setSelected(false);
        }
        finally { updatingResults = false; }
        sizeResults(found.size());
        count.setText(found.size() == catalogue.size() ? found.size() + " recipes" : found.size() + " of " + catalogue.size() + " recipes");
        showRecipe();
    }

    private void showRecipe()
    {
        Recipe r = list.getSelectedValue();
        add.setEnabled(r != null); wiki.setEnabled(r != null); findStepper.setEnabled(r != null);
        boolean upgrade = r != null && r.previous != null;
        scratch.setEnabled(upgrade); scratch.setVisible(upgrade);
        recipeTitle.setText(r == null ? "No matching recipe" : r.label());
        updatePicture(r);
        showLevels(r);
        recipeMaterials.removeAll();
        if (r == null) {
            detail.setText("No matching recipe. Try a shorter name, another room, or check Info for what's covered.");
            extras.setText("");
            recipeMaterials.revalidate(); return;
        }
        StringBuilder text = new StringBuilder();
        if (r.description != null) text.append(r.description);
        if (upgrade)
        {
            text.append("\n\n");
            if (scratch.isSelected()) text.append("Includes all earlier build steps.");
            else text.append("Already built: ").append(catalogue.get(r.previous).name).append(". Only this upgrade's materials are listed.");
        }
        if (r.capacities != null) {
            text.append("\n\nStorage: ");
            String ship = (String) boat.getSelectedItem();
            List<String> parts = new ArrayList<>();
            if (r.capacities.containsKey(ship)) parts.add(ship + ": " + r.capacities.get(ship) + " slots");
            else r.capacities.forEach((name, slots) -> parts.add(name + ": " + slots + " slots"));
            text.append(String.join(" · ", parts));
        }
        if (r.stats != null) text.append("\n\n").append(r.stats);
        detail.setText(text.toString());

        planner.requirements(r.id, (Integer) quantity.getValue(), scratch.isSelected())
            .forEach((name, n) -> recipeMaterials.add(materialLine(name, n)));

        StringBuilder more = new StringBuilder();
        if (r.tools != null && !r.tools.isBlank()) more.append("Tools (kept): ").append(r.tools);
        if (r.facility != null && !r.facility.isBlank()) more.append(more.length() > 0 ? "\n" : "").append("Facility: ").append(r.facility);
        if (r.otherSkills != null && !r.otherSkills.isEmpty()) {
            List<String> skills = new ArrayList<>();
            r.otherSkills.forEach((skill, level) -> skills.add(skill + " " + level));
            more.append(more.length() > 0 ? "\n" : "").append("Also needs (not checked): ").append(String.join(", ", skills));
        }
        if (r.notes != null && !r.notes.isEmpty()) more.append(more.length() > 0 ? "\n" : "").append(r.notes);
        more.append(more.length() > 0 ? "\n" : "").append("Checked ").append(r.checked);
        extras.setText(more.toString());
        recipeMaterials.revalidate(); recipeMaterials.repaint();
    }

    /** Icon, material name, and amount on the right. Used in Find and on Plan cards. */
    private JPanel materialLine(String name, long amount)
    {
        JPanel line = new JPanel(new BorderLayout(6, 0)); line.setOpaque(false);
        line.add(itemIconLabel(name, MAT_ICON_W, MAT_ICON_H), BorderLayout.WEST);
        // Wraps instead of being cut off at large text sizes.
        line.add(text(name, small(), TEXT), BorderLayout.CENTER);
        JLabel n = label(Long.toString(amount), small(), WHITE);
        n.setHorizontalAlignment(SwingConstants.RIGHT); n.setVerticalAlignment(SwingConstants.TOP);
        line.add(n, BorderLayout.EAST);
        line.setMaximumSize(new Dimension(Integer.MAX_VALUE, Integer.MAX_VALUE));
        return line;
    }

    private boolean hasMaterials(Recipe recipe)
    {
        List<Planner.Material> needs = new ArrayList<>();
        recipe.materials.forEach((name, amount) -> needs.add(new Planner.Material(name, amount,
            planner.current().owned.getOrDefault(name, 0L))));
        return supplyCalculator.calculate(needs, planner.current().manualCounts, supplies).stream()
            .allMatch(m -> m.countsKnown && m.missing == 0);
    }
    public void updateLevels(int con, int sail)
    {
        if (construction == con && sailing == sail) return;
        construction = con; sailing = sail;
        if (shortcut.getSelectedIndex() == 1) filter(); else showLevels(list.getSelectedValue());
        list.repaint();
    }
    private void showLevels(Recipe r)
    {
        if (r == null) { levels.setText(""); return; }
        StringBuilder s = new StringBuilder("<html><div style='width:" + LEVELS_WIDTH + "px'>").append(escape(place(r))).append("<br>")
            .append(mark(construction, r.construction)).append(" Construction ").append(r.construction);
        if (r.sailing > 0) s.append("<br>").append(mark(sailing, r.sailing)).append(" Sailing ").append(r.sailing);
        levels.setText(s.append("</div></html>").toString());
        levels.setToolTipText(construction < 0 ? "Log in to check your levels." :
            "Current boosted levels: Construction " + construction + ", Sailing " + sailing + ". Other unlocks and tool bonuses are not checked.");
    }

    // ---------------------------------------------------------------- pictures

    private void updatePicture(Recipe r)
    {
        String id = r == null ? null : r.id;
        if (java.util.Objects.equals(id, picturedRecipe)) return;
        picturedRecipe = id;
        if (detailScroll != null) SwingUtilities.invokeLater(() -> detailScroll.getVerticalScrollBar().setValue(0));
        int request = ++pictureRequest;
        picture.setIcon(null);
        picture.setToolTipText(r != null && r.iconItemId <= 0 ? "Image not yet verified" : null);
        picture.setText(r != null && r.iconItemId <= 0 ? "?" : "");
        picture.setVisible(r != null);
        if (r == null || r.iconItemId <= 0) return;
        ImageIcon now = recipeIcon(r, CARD_ICON_W, CARD_ICON_H, () -> {
            if (request != pictureRequest) return;
            picture.setIcon(recipeIcon(r, CARD_ICON_W, CARD_ICON_H, null));
            picture.setToolTipText(r.name + " — game icon");
        });
        if (now != null) { picture.setIcon(now); picture.setToolTipText(r.name + " — game icon"); }
    }

    /** The recipe's game icon at the given size, or null while it loads; whenLoaded runs once it arrives. */
    private ImageIcon recipeIcon(Recipe r, int w, int h, Runnable whenLoaded)
    {
        if (r.iconItemId <= 0) return null;
        return icon("r:" + r.id, w, h, whenLoaded, ready -> loadPicture.accept(r, ready));
    }
    private ImageIcon itemIcon(int itemId, int w, int h, Runnable whenLoaded)
    {
        if (itemId <= 0) return null;
        return icon("i:" + itemId, w, h, whenLoaded, ready -> loadItem.accept(itemId, ready));
    }
    private ImageIcon icon(String key, int w, int h, Runnable whenLoaded, Consumer<Consumer<BufferedImage>> request)
    {
        BufferedImage image = pictures.get(key);
        if (image != null) return scaled.computeIfAbsent(key + "@" + w + "x" + h, k -> new ImageIcon(fitIcon(image, w, h)));
        if (whenLoaded != null) {
            boolean first = !waiting.containsKey(key);
            waiting.computeIfAbsent(key, k -> new ArrayList<>()).add(whenLoaded);
            if (first) request.accept(loaded -> SwingUtilities.invokeLater(() -> {
                List<Runnable> waiters = waiting.remove(key);
                if (loaded == null) return;
                pictures.put(key, loaded);
                if (waiters != null) waiters.forEach(Runnable::run);
            }));
        }
        return null;
    }
    /** A material's icon (first matching bank item), filled in when it loads. */
    private JLabel itemIconLabel(String material, int w, int h)
    {
        JLabel l = new JLabel();
        Dimension d = new Dimension(w, h);
        l.setPreferredSize(d); l.setMinimumSize(d); l.setMaximumSize(d);
        l.setVerticalAlignment(SwingConstants.TOP);
        int[] ids = supplyCalculator.items.get(material);
        int id = ids == null || ids.length == 0 ? -1 : ids[0];
        l.setIcon(itemIcon(id, w, h, () -> l.setIcon(itemIcon(id, w, h, null))));
        return l;
    }
    /** Scales a game icon to fit w×h without distortion, keeping pixels crisp. */
    static BufferedImage fitIcon(BufferedImage image, int w, int h)
    {
        double scale = Math.min((double) w / image.getWidth(), (double) h / image.getHeight());
        int width = Math.max(1, (int) Math.round(image.getWidth() * scale));
        int height = Math.max(1, (int) Math.round(image.getHeight() * scale));
        BufferedImage result = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = result.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
        g.drawImage(image, (w - width) / 2, (h - height) / 2, width, height, null); g.dispose(); return result;
    }

    // ---------------------------------------------------------------- actions

    private void addRecipe()
    {
        Recipe r = list.getSelectedValue(); if (r == null) return;
        planner.add(r.id, (Integer) quantity.getValue(), scratch.isSelected()); changed();
        status.setText("Added " + r.name + " to " + planner.current().name);
    }
    private void changed()
    {
        try { persist.run(); status.setText("Saved"); }
        catch (RuntimeException e) { status.setText("SAVE FAILED — keep this panel open"); throw e; }
        refreshPlan(); refreshMaterials();
        if (shortcut.getSelectedIndex() == 2) filter();
    }
    private void guard(Runnable action)
    {
        try { action.run(); }
        catch (RuntimeException ex) { JOptionPane.showMessageDialog(this, ex.getMessage(), "Build Planner", JOptionPane.ERROR_MESSAGE); }
    }
    /** Asks for a whole number in [min, max]; null if cancelled. Bad input shows a message and changes nothing. */
    private Long askNumber(String question, long current, long min, long max)
    {
        String v = JOptionPane.showInputDialog(this, question, current);
        return v == null ? null : parseAmount(v, min, max);
    }
    /**
     * Reads a typed whole number such as "1,500" within [min, max]. Uses long throughout, so manual
     * counts up to Planner.MAX_OWNED work; build amounts pass 1 and Planner.MAX_QUANTITY.
     */
    static long parseAmount(String text, long min, long max)
    {
        String digits = text == null ? "" : text.strip().replace(",", "");
        try {
            long n = Long.parseLong(digits);
            if (n >= min && n <= max) return n;
        } catch (NumberFormatException ignored) { }
        throw new IllegalArgumentException("Enter a whole number from " + String.format("%,d", min) + " to " + String.format("%,d", max) + ".");
    }

    // ---------------------------------------------------------------- Plan

    private void refreshPlan()
    {
        plan.removeAll();
        plan.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        if (planRoom.getItemCount() == 0) {
            planRoom.addItem("All rooms");
            catalogue.rooms().forEach(planRoom::addItem);
            planRoom.setToolTipText("Show planned builds for one room. The List tab always totals the whole project.");
            planRoom.addActionListener(e -> refreshPlan());
        }
        List<Planner.Entry> entries = planner.current().entries;
        long done = entries.stream().filter(e -> e.completed).count();
        JPanel top = new JPanel(new BorderLayout(6, 0)); top.setOpaque(false);
        top.add(planRoom, BorderLayout.CENTER);
        JLabel summary = label(entries.size() + (entries.size() == 1 ? " build" : " builds") + " · " + done + " done", small(), MUTED);
        summary.setName("planSummary");
        if (summary.getPreferredSize().width + 100 + 6 > FULL_WIDTH) {
            // Large text: the room filter gets the full width and the count goes underneath.
            planRoom.setMaximumSize(new Dimension(Integer.MAX_VALUE, control()));
            plan.add(planRoom);
            plan.add(summary);
        } else {
            top.add(summary, BorderLayout.EAST);
            top.setMaximumSize(new Dimension(Integer.MAX_VALUE, control()));
            plan.add(top);
        }
        int shown = 0;
        for (Planner.Entry e : entries)
        {
            Recipe r = catalogue.get(e.recipeId);
            if (!"All rooms".equals(planRoom.getSelectedItem()) && !r.rooms.contains(planRoom.getSelectedItem())) continue;
            shown++;
            plan.add(planCard(e, r));
        }
        if (shown == 0) plan.add(text(entries.isEmpty()
            ? "Your project is empty. Find a recipe, choose how many, then press Add to plan."
            : "No planned builds in this room. Choose All rooms to see your whole project.", small(), MUTED));
        plan.add(Box.createVerticalGlue()); plan.revalidate(); plan.repaint();
    }

    private JPanel planCard(Planner.Entry e, Recipe r)
    {
        JPanel card = SidebarStyle.card(6);
        card.setName("planCard:" + r.id);
        JPanel head = new JPanel(new BorderLayout(8, 0)); head.setOpaque(false);
        JLabel icon = new JLabel(); icon.setPreferredSize(new Dimension(CARD_ICON_W, CARD_ICON_H));
        icon.setIcon(recipeIcon(r, CARD_ICON_W, CARD_ICON_H, () -> icon.setIcon(recipeIcon(r, CARD_ICON_W, CARD_ICON_H, null))));
        head.add(icon, BorderLayout.WEST);
        JPanel names = new Column(0);
        JLabel title = label("<html><div style='width:" + planTitleWidth() + "px'>" + escape(r.label()) + " <font color='" + color(MUTED)
            + "'>×" + e.quantity + "</font></div></html>", bold(), e.completed ? MUTED : WHITE);
        title.setName("planTitle:" + r.id);
        names.add(title);
        String subtitle; Color subtitleColor;
        if (e.completed) { subtitle = "✓ Built"; subtitleColor = CARRIED; }
        else if (r.previous != null && !e.fromScratch) { subtitle = "Upgrade · build " + catalogue.get(r.previous).name + " first"; subtitleColor = GOLD; }
        else if (r.previous != null) { subtitle = "Includes earlier upgrades"; subtitleColor = MUTED; }
        else { subtitle = place(r); subtitleColor = MUTED; }
        JTextArea sub = text(subtitle, small(), subtitleColor); sub.setName("planSubtitle:" + r.id);
        names.add(sub);
        head.add(names, BorderLayout.CENTER);
        JButton toggle = square("▴", "Collapse or expand " + r.label(), MUTED);
        toggle.setName("planToggle:" + r.id);
        JPanel toggleHolder = new JPanel(new BorderLayout()); toggleHolder.setOpaque(false);
        toggleHolder.add(toggle, BorderLayout.NORTH);
        head.add(toggleHolder, BorderLayout.EAST);
        card.add(head);

        JPanel body = new Column(6); body.setName("planBody:" + r.id);
        JPanel required = new Column(3); required.setName("planMaterials:" + r.id);
        if (e.quantity > 1) required.add(text("Total for " + e.quantity + " builds / actions", small(), MUTED));
        planner.requirements(e.recipeId, e.quantity, e.fromScratch).forEach((name, n) -> required.add(materialLine(name, n)));
        body.add(required);

        JPanel actions = new JPanel(new BorderLayout(4, 0)); actions.setOpaque(false);
        Stepper stepper = new Stepper("planQuantity:" + r.id);
        stepper.show(e.quantity);
        stepper.setEnabled(!e.completed);
        for (JButton b : new JButton[]{stepper.minus, stepper.plus, stepper.value}) b.setEnabled(!e.completed);
        stepper.minus.setEnabled(!e.completed && e.quantity > 1);
        stepper.minus.addActionListener(a -> guard(() -> { planner.quantity(e, e.quantity - 1); changed(); }));
        stepper.plus.addActionListener(a -> guard(() -> { planner.quantity(e, e.quantity + 1); changed(); }));
        stepper.value.addActionListener(a -> guard(() -> {
            Long n = askNumber("How many of " + r.name + "?", e.quantity, 1, Planner.MAX_QUANTITY);
            if (n != null) { planner.quantity(e, n.intValue()); changed(); }
        }));
        JButton complete = button(e.completed ? "Undo" : "✓ Mark built");
        complete.setForeground(e.completed ? TEXT : CARRIED);
        complete.setToolTipText(e.completed ? "Put this build's materials back on the List" : "Done building all of these: removes their materials from the List");
        complete.addActionListener(a -> guard(() -> { planner.complete(e, !e.completed); changed(); }));
        JButton remove = square("✕", "Remove " + r.label() + " from the plan", SHORT);
        remove.setName("planRemove:" + r.id);
        remove.addActionListener(a -> guard(() -> { planner.remove(e); changed(); }));
        if (!fitsInRow(CARD_WIDTH, 4, stepper, button("✓ Mark built"), remove)) {
            // Large text: amount and remove on one row, Mark built full width below.
            JPanel top = new JPanel(new BorderLayout(4, 0)); top.setOpaque(false);
            top.add(stepper, BorderLayout.WEST); top.add(remove, BorderLayout.EAST);
            actions.setLayout(new GridLayout(2, 1, 0, 4));
            actions.add(top); actions.add(complete);
            actions.setMaximumSize(new Dimension(Integer.MAX_VALUE, 2 * control() + 4));
        } else {
            actions.add(stepper, BorderLayout.WEST);
            actions.add(complete, BorderLayout.CENTER);
            actions.add(remove, BorderLayout.EAST);
            actions.setMaximumSize(new Dimension(Integer.MAX_VALUE, control()));
        }
        body.add(actions);
        boolean hidden = collapsed.getOrDefault(e, e.completed);
        body.setVisible(!hidden);
        toggle.setText(hidden ? "▾" : "▴");
        card.add(body);
        toggle.addActionListener(a -> {
            boolean hide = body.isVisible(); collapsed.put(e, hide); body.setVisible(!hide);
            toggle.setText(hide ? "▾" : "▴");
            card.revalidate(); plan.revalidate(); plan.repaint();
        });
        return card;
    }

    /** A full-width button whose words wrap onto two lines at large text sizes instead of being cut off. */
    private static JButton wideButton(String words)
    {
        JButton b = button(words);
        if (!fitsInRow(FULL_WIDTH - 16, 0, b))
            b.setText("<html><div style='text-align:center;width:" + (FULL_WIDTH - 40) + "px'>" + escape(words) + "</div></html>");
        int h = Math.max(control() + 4, b.getPreferredSize().height + 6);
        b.setPreferredSize(new Dimension(100, h));
        b.setMaximumSize(new Dimension(Integer.MAX_VALUE, h));
        return b;
    }
    private static String escape(String s) { return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;"); }

    // ---------------------------------------------------------------- List

    /** Lets the List tab's "Show in bank" switch RuneLite's bank highlighting setting. */
    public void bankHighlight(BooleanSupplier isOn, Consumer<Boolean> set)
    {
        bankHighlightOn = isOn; setBankHighlight = set;
        refreshMaterials();
    }
    /** Call when the bank highlighting setting changed elsewhere (for example in RuneLite settings). */
    public void bankHighlightChanged() { materialsDirty = true; if (tab == 2) refreshMaterials(); }

    public void updateSupplies(Supplies.Snapshot next)
    {
        supplies = next;
        materialsDirty = true;
        // Live item changes never rebuild search controls or do work while typing in Find.
        if (tab == 2) refreshMaterials();
        if (shortcut.getSelectedIndex() == 2) filter();
    }
    private String countStatus()
    {
        if (planner.current().manualCounts) return "Manual counts · supplies set aside for this project";
        String bank = supplies.bankAt == 0 ? "Open your bank to refresh counts" : "Bank last seen " + time(supplies.bankAt);
        return bank + (supplies.inventoryKnown ? "\nInventory updates automatically" : "\nInventory unavailable until logged in");
    }
    private static String time(long millis)
    { return java.time.Instant.ofEpochMilli(millis).atZone(java.time.ZoneId.systemDefault()).format(java.time.format.DateTimeFormatter.ofPattern("HH:mm")); }
    /** Long form used in the copied shopping list (unchanged from earlier versions). */
    private String materialText(Supplies.Row m)
    {
        boolean manual = planner.current().manualCounts;
        String text = m.name + "\nNeed " + m.required + "\n";
        if (manual) text += "Have " + m.owned;
        else text += "Bank " + (supplies.bankAt == 0 ? "?" : m.bank) + "  ·  Inventory " + (supplies.inventoryKnown ? m.inventory : "?");
        text += "\n" + (m.countsKnown ? (m.missing == 0 ? "Ready" : "Missing " + m.missing) : "Missing: refresh bank/inventory");
        if (m.unitPrice > 0) {
            text += "\nEach: " + Supplies.gp(java.math.BigInteger.valueOf(m.unitPrice));
            if (m.countsKnown) text += "\nMissing cost: " + Supplies.gp(m.cost(m.missing));
        }
        if (!m.priceNote.isEmpty()) text += "\n" + m.priceNote;
        return text;
    }
    String shoppingListText()
    {
        List<Supplies.Row> rows = supplyCalculator.calculate(planner.materials(), planner.current().manualCounts, supplies);
        StringBuilder out = new StringBuilder(planner.current().name + " — Build Planner\n" + countStatus() + "\n\n");
        for (Supplies.Row r : rows) out.append(materialText(r)).append("\n\n");
        out.append(Supplies.summary(rows)).append("\n").append(supplies.priceSource).append("; estimates only.\n");
        String original = planner.shoppingList();
        out.append(original.substring(original.indexOf("\nTools and unlock")));
        return out.toString();
    }

    private void refreshMaterials()
    {
        materialsDirty = false;
        materials.removeAll();
        materials.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        boolean manual = planner.current().manualCounts;
        Segmented mode = new Segmented("Automatic", "Manual");
        mode.setName("countMode");
        mode.setToolTipText("Automatic counts your bank and inventory. Manual lets you enter what you've set aside for this project. Left and Right change it.");
        mode.getAccessibleContext().setAccessibleName("Count mode");
        mode.select(manual ? "Manual" : "Automatic");
        mode.onChange(value -> guard(() -> {
            refocusCountMode = mode.isFocusOwner();
            planner.current().manualCounts = "Manual".equals(value); changed();
        }));
        // The List is rebuilt after a change; keep keyboard focus on the switch the player was using.
        if (refocusCountMode) { refocusCountMode = false; SwingUtilities.invokeLater(mode::requestFocusInWindow); }
        materials.add(mode);

        List<Supplies.Row> rows = supplyCalculator.calculate(planner.materials(), manual, supplies);
        ChecklistModel model = ChecklistModel.build(planner.current(), rows, supplyCalculator.items, false, Math.max(1, rows.size()));
        Map<String, ChecklistModel.Row> states = new HashMap<>();
        for (ChecklistModel.Row row : model.rows) states.put(row.name, row);

        JPanel summary = SidebarStyle.card(6); summary.setName("materialSummary");
        if (rows.isEmpty()) summary.add(text("Add recipes in Find to build your shopping list.", small(), TEXT));
        else {
            summary.add(new ProgressBar(model.fraction, model.countsKnown));
            JPanel line = new JPanel(new BorderLayout(6, 0)); line.setOpaque(false);
            JLabel left;
            if (!model.countsKnown) left = label("Counts unknown", small(), MUTED);
            else if (model.shortCount == 0) left = label("All ready", small(), CARRIED);
            else left = label(model.shortCount + " short", small(), SHORT);
            line.add(left, BorderLayout.WEST);
            String cost = model.countsKnown && model.costToBuy.signum() > 0
                ? "<html>≈ <font color='" + color(BANKED) + "'>" + ChecklistModel.shortGp(model.costToBuy) + " gp</font> to buy</html>" : "";
            JLabel right = label(cost, small(), TEXT); right.setName("materialCost");
            right.setToolTipText(Supplies.summary(rows));
            line.add(right, BorderLayout.EAST);
            line.setMaximumSize(new Dimension(Integer.MAX_VALUE, line() + 2));
            summary.add(line);
        }
        JButton copy = button("Copy list");
        boolean stack = bankHighlightOn != null && setBankHighlight != null
            && !fitsInRow((CARD_WIDTH - 4) / 2, 0, button(bankHighlightOn.getAsBoolean() ? "✓ Showing in bank" : "Show in bank"));
        JPanel buttons = new JPanel(stack ? new GridLayout(0, 1, 0, 4) : new GridLayout(1, 0, 4, 0)); buttons.setOpaque(false);
        copy.setToolTipText("Copy the shopping list, with counts and prices, to paste anywhere");
        copy.addActionListener(e -> {
            Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(shoppingListText()), null);
            status.setText("Shopping list copied");
        });
        buttons.add(copy);
        if (bankHighlightOn != null && setBankHighlight != null) {
            boolean on = bankHighlightOn.getAsBoolean();
            JButton bank = button(on ? "✓ Showing in bank" : "Show in bank");
            bank.setName("showInBank");
            bank.setForeground(on ? CARRIED : TEXT);
            bank.setToolTipText(on ? "Stop highlighting this project's materials in your bank"
                : "Highlight this project's unfinished materials in your bank");
            bank.addActionListener(e -> { setBankHighlight.accept(!on); bankHighlightChanged(); refreshMaterials(); });
            buttons.add(bank);
        }
        int buttonRows = stack ? buttons.getComponentCount() : 1;
        buttons.setMaximumSize(new Dimension(Integer.MAX_VALUE, buttonRows * (control() + 4)));
        buttons.setPreferredSize(new Dimension(100, buttonRows * (control() + 4) - 4));
        summary.add(buttons);
        if (!rows.isEmpty())
            summary.add(text(supplies.priceAt > 0 ? supplies.priceSource + " · updated " + time(supplies.priceAt) : "Prices load after login",
                small(), MUTED));
        materials.add(summary);

        if (!rows.isEmpty() && !manual && supplies.bankAt == 0) {
            JPanel banner = SidebarStyle.card(0); banner.setName("bankBanner");
            banner.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(0, 3, 0, 0, GOLD),
                BorderFactory.createEmptyBorder(7, 7, 7, 7)));
            banner.add(text("Open your bank once to count your materials.", small(), WHITE));
            materials.add(banner);
        }

        JPanel cards = new Column(2);
        for (ChecklistModel.Row state : model.rows) {
            Supplies.Row m = rows.stream().filter(x -> x.name.equals(state.name)).findFirst().orElse(null);
            if (m != null) cards.add(materialCard(m, state, manual));
        }
        if (!rows.isEmpty()) materials.add(cards);
        if (!rows.isEmpty()) {
            JLabel legend = label("<html><font color='" + color(CARRIED) + "'>■</font> carried &nbsp;<font color='" + color(BANKED)
                + "'>■</font> with bank &nbsp;<font color='" + color(SHORT) + "'>■</font> short</html>", small(), TEXT);
            legend.setName("materialLegend");
            materials.add(legend);
        }
        materials.add(Box.createVerticalGlue()); materials.revalidate(); materials.repaint();
    }

    private JPanel materialCard(Supplies.Row m, ChecklistModel.Row state, boolean manual)
    {
        JPanel card = new JPanel(new BorderLayout(7, 0));
        card.setName("materialCard:" + m.name);
        card.setOpaque(true); card.setBackground(CARD);
        card.setBorder(BorderFactory.createEmptyBorder(5, 7, 5, 7));
        card.add(itemIconLabel(m.name, ROW_ICON_W, ROW_ICON_H), BorderLayout.WEST);
        JPanel middle = new Column(1);
        middle.add(text(m.name, small(), WHITE));
        List<String> details = new ArrayList<>();
        if (manual) details.add("Set aside " + m.owned);
        else details.add("Bank " + (supplies.bankAt == 0 ? "?" : m.bank) + " · Inv " + (supplies.inventoryKnown ? m.inventory : "?"));
        if (m.unitPrice > 0) details.add(Supplies.gp(java.math.BigInteger.valueOf(m.unitPrice)) + " each");
        else if (!m.priceNote.isEmpty()) details.add("Not sold on GE".equals(m.priceNote) ? "not on GE" : "no price");
        String line = String.join(" · ", details);
        if (m.countsKnown && m.missing > 0)
            line += "\nShort " + m.missing + (m.unitPrice > 0 ? " · " + Supplies.gp(m.cost(m.missing)) + " to buy" : "");
        if (!m.countsKnown && !manual) line += "\nOpen your bank to count";
        if (Supplies.ANY_NAILS.equals(m.name) && !manual) line += "\nNails reserved for fixed-metal recipes are not counted here.";
        JTextArea detailText = text(line, small(), MUTED);
        middle.add(detailText);
        if (manual) {
            JButton set = button("Set amount");
            boolean stackManual = !fitsInRow((CARD_WIDTH - ROW_ICON_W - 60) / 2, 0, set);
            JPanel buttons = new JPanel(stackManual ? new GridLayout(2, 1, 0, 4) : new GridLayout(1, 2, 4, 0)); buttons.setOpaque(false);
            set.addActionListener(e -> guard(() -> {
                Long n = askNumber("How many " + m.name + " have you set aside?", m.owned, 0, Planner.MAX_OWNED);
                if (n != null) { planner.owned(m.name, n); changed(); }
            }));
            JButton all = button("Have all");
            all.addActionListener(e -> guard(() -> { planner.owned(m.name, m.required); changed(); }));
            buttons.add(set); buttons.add(all);
            int h = stackManual ? 2 * control() + 4 : control();
            buttons.setMaximumSize(new Dimension(Integer.MAX_VALUE, h));
            buttons.setPreferredSize(new Dimension(100, h));
            middle.add(buttons);
        }
        card.add(middle, BorderLayout.CENTER);
        Color c = state.state == ChecklistModel.State.CARRIED ? CARRIED
            : state.state == ChecklistModel.State.BANKED ? BANKED
            : state.state == ChecklistModel.State.SHORT ? SHORT : MUTED;
        String have = m.countsKnown ? Long.toString(state.have) : "?";
        JLabel amount = label(have + " / " + m.required, small(), c);
        amount.setName("materialAmount:" + m.name);
        amount.setVerticalAlignment(SwingConstants.TOP);
        card.add(amount, BorderLayout.EAST);
        card.setToolTipText(materialText(m).replace("\n", " · "));
        card.setMaximumSize(new Dimension(Integer.MAX_VALUE, Integer.MAX_VALUE));
        return card;
    }

    /** The same bar as the on-screen checklist: equal weight per material. */
    private static final class ProgressBar extends JComponent
    {
        private static final long serialVersionUID = 1L;
        private final double fraction; private final boolean known;
        ProgressBar(double fraction, boolean known)
        {
            this.fraction = fraction; this.known = known;
            setName("materialProgress");
            setPreferredSize(new Dimension(100, line() + 4)); setMaximumSize(new Dimension(Integer.MAX_VALUE, line() + 4));
            setFont(small());
            setToolTipText("Equal weight per material, like the on-screen checklist");
        }
        String text() { return known ? ProjectChecklistOverlay.percent(fraction) + " of materials" : "Counts unknown"; }
        @Override protected void paintComponent(Graphics g)
        {
            Graphics2D g2 = (Graphics2D) g.create();
            int w = getWidth(), h = getHeight();
            g2.setColor(BAR_BACK); g2.fillRect(0, 0, w, h);
            if (known) { g2.setColor(BAR); g2.fillRect(0, 0, (int) Math.round(w * Math.max(0, Math.min(1, fraction))), h); }
            g2.setColor(Color.BLACK); g2.drawRect(0, 0, w - 1, h - 1);
            g2.setFont(getFont());
            FontMetrics fm = g2.getFontMetrics();
            String s = text();
            int x = (w - fm.stringWidth(s)) / 2, y = (h - fm.getHeight()) / 2 + fm.getAscent();
            g2.setColor(Color.BLACK); g2.drawString(s, x + 1, y + 1);
            g2.setColor(Color.WHITE); g2.drawString(s, x, y);
            g2.dispose();
        }
    }

    // ---------------------------------------------------------------- Info

    private JPanel infoTab()
    {
        JPanel help = new Column(8);
        help.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        String[] notes = ReleaseNotes.split(ReleaseInfo.changes());
        JPanel news = SidebarStyle.card(5); news.setName("whatsNew");
        news.add(text("What's new in " + ReleaseInfo.version(), bold(), ORANGE));
        news.add(text(notes[0], small(), TEXT));
        if (!notes[1].isEmpty()) {
            JPanel earlier = SidebarStyle.foldout("Earlier versions", text(notes[1], small(), TEXT), false, ORANGE);
            earlier.setBackground(CARD);
            earlier.getComponent(0).setFont(small());
            news.add(earlier);
        }
        help.add(news);

        JPanel topics = new Column(2);
        for (String[] topic : HELP) topics.add(foldout(topic[0], text(topic[1], small(), TEXT), false, topic[0].equals("Catalogue details") ? MUTED : WHITE));
        help.add(topics);
        JButton again = wideButton("See the update message");
        again.setName("seeUpdateMessage");
        again.setToolTipText("Open this version's update message again");
        again.addActionListener(e -> { if (showUpdate != null) showUpdate.run(); });
        again.setVisible(false);
        updateButton = again;
        help.add(again);
        if (!ReleaseInfo.feedbackUrl().isEmpty()) {
            JButton feedback = wideButton("Suggestions & bug reports");
            feedback.setName("feedback");
            feedback.setToolTipText("Opens Build Planner's GitHub page in your browser");
            feedback.addActionListener(e -> openLink.accept(ReleaseInfo.feedbackUrl()));
            help.add(feedback);
        }
        help.add(text("Build Planner only reads your game. It never clicks or plays for you.", small(), MUTED));
        return help;
    }

    static final String[][] HELP = {
        {"How counting works", "Open your bank once each session. After that, Build Planner counts your bank and inventory automatically. "
            + "Manual mode lets you enter what you've set aside for each project instead.\n\nShip cargo, pouches and other special storage aren't scanned. "
            + "Counts aren't reserved between projects. Generic house nails are listed separately from fixed-metal Sailing nails; bring extras for bending."},
        {"Prices and estimates", "Prices are cached estimates, not guaranteed offers. Costs leave out fees and tools. Materials without a "
            + "Grand Exchange price are counted separately. Coins count at face value."},
        {"Upgrades and building order", "Each card on Plan is a separate build. An upgrade card says which earlier step must already be built. "
            + "Tick Include earlier upgrades in Find to plan a whole chain from scratch. Avoid planning a full chain and its lower steps unless you mean to build both.\n\n"
            + "Mark built removes a card's materials from List; Undo puts them back. Manual counts aren't reduced automatically."},
        {"Levels and tools", "Ticks use your current boosted Construction and Sailing levels; a ? means you're not logged in. Quests, tool bonuses "
            + "such as the crystal saw, and other skills aren't checked. Bring a hammer and saw for ordinary builds, and check the Wiki page for room, "
            + "hotspot and quest requirements. Island docking requirements are in the item notes."},
        {"On-screen checklist and bank", "Turn on the on-screen checklist in Build Planner's settings, under On-screen checklist. Hold Alt and drag "
            + "it to move it. Hold Shift and right-click it for quick options.\n\nShow in bank (List tab) highlights the unfinished materials of the "
            + "selected project in your bank. It's the same as Automatic bank highlighting in settings."},
        {"Text size and update messages", "Make the text bigger or smaller in Build Planner's settings under Text and display: Text size goes from "
            + "Small to Extra large, and Font switches between the RuneScape font and a plain Clear font. The on-screen checklist follows "
            + "RuneLite's own overlay font settings.\n\nUnder Update messages you can turn off the message shown after updates, or tick "
            + "Show update message again. See the update message below opens it too."},
        {"Saving and profiles", "Projects are saved in your RuneLite profile and follow its sync settings. Development and Plugin Hub installs that "
            + "use the same profile share projects. A profile without saved planner data starts with an empty project."},
        {"Catalogue details", "921 recipe and build-action entries from the OSRS Wiki Construction experience table, including 182 Sailing entries. "
            + "All 960 source rows are accounted for: 921 recipes, 33 upgrade totals represented by chains, and six activities without material recipes. "
            + "Snapshot checked 23 October 2026.\n\n649 entries have named game-icon mappings; 272 show a ? until their image is verified. Some entries are "
            + "alternate methods or cosmetics. Quantities mean build or crafting actions, not guaranteed output counts. Crafted components aren't expanded "
            + "automatically. This covers the source table, not every recipe in the game."},
    };

    private static JScrollPane scroll(Component c)
    {
        JScrollPane s = new JScrollPane(c);
        s.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        s.setBorder(BorderFactory.createEmptyBorder());
        s.getViewport().setOpaque(false); s.setOpaque(false);
        s.getVerticalScrollBar().setUnitIncrement(16);
        s.getVerticalScrollBar().setPreferredSize(new Dimension(7, 0));
        return s;
    }

    /** Lets Info's "See the update message" button reopen this version's message. */
    public void onShowUpdate(Runnable action)
    {
        showUpdate = action;
        if (updateButton != null) updateButton.setVisible(action != null);
    }

    // ---------------------------------------------------------------- hooks for real-component UI tests

    int selectedTab() { return tab; }
    void selectPlanRoom(String name) { planRoom.setSelectedItem(name); }
    void selectRoom(String name) { room.setSelectedItem(name); }
    void selectCategory(String name) { category.select(name); }
    boolean roomFilterEnabled() { return room.isEnabled(); }
    void selectShortcut(int index) { shortcut.setSelectedIndex(index); }
    String levelText() { return levels.getText(); }
    String pictureTooltip() { return picture.getToolTipText(); }
    boolean earlierStepsVisible() { return scratch.isVisible(); }
    void selectBoat(String name) { boat.setSelectedItem(name); }
    void openSelectedWiki() { wiki.doClick(); }
    JList<Recipe> recipeList() { return list; }
    void searchFor(String text) { search.setText(text); }
    void setQuantity(int n) { quantity.setValue(n); findStepper.show(n); showRecipe(); }
    /** Description and notes plus the material lines, as the player reads them. */
    String detailText()
    {
        StringBuilder s = new StringBuilder(detail.getText()).append('\n');
        for (Component c : recipeMaterials.getComponents())
            if (c instanceof JPanel) {
                BorderLayout layout = (BorderLayout) ((JPanel) c).getLayout();
                s.append(((JLabel) layout.getLayoutComponent(BorderLayout.EAST)).getText()).append(" × ")
                    .append(((JTextArea) layout.getLayoutComponent(BorderLayout.CENTER)).getText()).append('\n');
            }
        return s.append(extras.getText()).toString();
    }
    static String rowText(Component renderer) { return ((RecipeRow) renderer).rowText(); }
    void chooseRecipe(String id) { for (int i = 0; i < results.size(); i++) if (results.get(i).id.equals(id)) list.setSelectedIndex(i); }
    void includeEarlierSteps(boolean enabled) { scratch.setSelected(enabled); showRecipe(); }
    void addSelected() { addRecipe(); }
}
