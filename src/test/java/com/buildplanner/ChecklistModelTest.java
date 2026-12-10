package com.buildplanner;

import com.google.gson.Gson;
import java.math.BigInteger;
import java.util.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class ChecklistModelTest
{
    private final Supplies supplies = new Supplies(new Gson());

    private static Supplies.Snapshot snapshot(Map<Integer,Long> bank, Map<Integer,Long> inv, Map<Integer,Long> prices)
    { return new Supplies.Snapshot(bank, inv, true, 1000, prices, Set.of(), 2000, "Test prices"); }

    private static Planner.Project project(String name, boolean manual, int[] quantities, boolean[] completed)
    {
        Planner.Project p = new Planner.Project(name);
        p.manualCounts = manual;
        for (int i = 0; i < quantities.length; i++) {
            Planner.Entry e = new Planner.Entry("x" + i, quantities[i], false);
            e.completed = completed[i];
            p.entries.add(e);
        }
        return p;
    }
    private ChecklistModel model(Planner.Project p, List<Planner.Material> needs, Supplies.Snapshot s, boolean hide, int rows)
    { return ChecklistModel.build(p, supplies.calculate(needs, p.manualCounts, s), supplies.items, hide, rows); }

    @Test public void statesFollowInventoryThenBankThenShort()
    {
        Planner.Project p = project("Gallery", false, new int[]{2}, new boolean[]{false});
        // Mahogany 8782 carried, Gold leaf 8784 only enough with bank, Magic stone 8788 short.
        ChecklistModel m = model(p, List.of(new Planner.Material("Mahogany plank", 10, 0),
                new Planner.Material("Gold leaf", 6, 0), new Planner.Material("Magic stone", 1, 0)),
            snapshot(Map.of(8784, 5L), Map.of(8782, 10L, 8784, 1L), Map.of(8788, 1_000_000L)), false, 10);
        assertEquals(List.of("Magic stone", "Gold leaf", "Mahogany plank"), names(m));
        assertEquals(ChecklistModel.State.SHORT, m.rows.get(0).state);
        assertEquals(ChecklistModel.State.BANKED, m.rows.get(1).state);
        assertEquals(ChecklistModel.State.CARRIED, m.rows.get(2).state);
        assertEquals(8784, m.rows.get(1).itemId);
        assertEquals(1, m.shortCount);
        assertEquals(BigInteger.valueOf(1_000_000), m.costToBuy);
        assertTrue(m.countsKnown);
    }

    @Test public void hideFinishedRemovesOnlyCarriedRowsButKeepsTheirProgress()
    {
        Planner.Project p = project("Gallery", false, new int[]{1}, new boolean[]{false});
        List<Planner.Material> needs = List.of(new Planner.Material("Mahogany plank", 10, 0), new Planner.Material("Gold leaf", 10, 0));
        Supplies.Snapshot s = snapshot(Map.of(), Map.of(8782, 10L), Map.of());
        ChecklistModel shown = model(p, needs, s, false, 10), hidden = model(p, needs, s, true, 10);
        assertEquals(2, shown.rows.size());
        assertEquals(List.of("Gold leaf"), names(hidden));
        assertEquals(0.5, hidden.fraction, 1e-9);
        assertEquals(shown.fraction, hidden.fraction, 1e-9);
    }

    @Test public void progressWeighsEveryMaterialEqually()
    {
        Planner.Project p = project("Gallery", false, new int[]{1}, new boolean[]{false});
        // 250/250 nails and 0/1 magic stone is halfway, not 99.6%.
        ChecklistModel m = model(p, List.of(new Planner.Material("Steel nails", 250, 0), new Planner.Material("Magic stone", 1, 0)),
            snapshot(Map.of(), Map.of(1539, 300L), Map.of()), false, 5);
        assertEquals(0.5, m.fraction, 1e-9);
    }

    @Test public void hidingReadyMaterialsKeepsBankOnlyMaterialsListed()
    {
        Planner.Project p = project("Gallery", false, new int[]{1}, new boolean[]{false});
        // Gold leaf: 6 needed, 6 owned but only 2 carried -> BANKED, must stay visible until withdrawn.
        ChecklistModel m = model(p, List.of(new Planner.Material("Gold leaf", 6, 0), new Planner.Material("Mahogany plank", 10, 0)),
            snapshot(Map.of(8784, 4L), Map.of(8784, 2L, 8782, 10L), Map.of()), true, 5);
        assertEquals(List.of("Gold leaf"), names(m));
        assertEquals(ChecklistModel.State.BANKED, m.rows.get(0).state);
        assertEquals(0, m.shortCount);
    }

    @Test public void overlayMovesButKeepsItsOwnWidths() throws Exception
    {
        BuildPlannerConfig defaults = defaults();
        ProjectChecklistOverlay overlay = new ProjectChecklistOverlay(new BuildPlannerPlugin(), defaults, null);
        assertTrue("Alt-drag moving must stay available", overlay.isMovable());
        assertFalse("Fixed widths keep compact and expanded views predictable", overlay.isResizable());
    }

    @Test public void releaseNoticeShowsOnceForTheNewVersion()
    {
        assertTrue("Players who dismissed 0.1.9 must see the new notice", ReleaseInfo.isNewFor("0.1.9-beta"));
        assertTrue("A fresh profile sees the notice", ReleaseInfo.isNewFor(null));
        assertFalse("After What's new or Dismiss it stays hidden", ReleaseInfo.isNewFor(ReleaseInfo.version()));
        assertTrue(ReleaseInfo.changes().startsWith(ReleaseInfo.version()));
        assertTrue(ReleaseInfo.changes().contains("on-screen checklist"));
    }

    @Test public void rowLimitKeepsShortestFirstAndCountsTheRest()
    {
        Planner.Project p = project("Big", false, new int[]{1}, new boolean[]{false});
        List<Planner.Material> needs = List.of(new Planner.Material("Oak plank", 100, 0),
            new Planner.Material("Teak plank", 5, 0), new Planner.Material("Mahogany plank", 50, 0));
        ChecklistModel m = model(p, needs, snapshot(Map.of(), Map.of(), Map.of()), false, 2);
        assertEquals(List.of("Oak plank", "Mahogany plank"), names(m));
        assertEquals(1, m.moreCount);
        assertEquals(3, m.shortCount);
        assertEquals(0, m.costToBuy.signum());
        assertEquals(3, m.unpricedMissing);
    }

    @Test public void unknownBankShowsNoProgressAndNoFalseShortages()
    {
        Planner.Project p = project("Gallery", false, new int[]{1}, new boolean[]{false});
        ChecklistModel m = model(p, List.of(new Planner.Material("Gold leaf", 6, 0)), Supplies.Snapshot.empty(), false, 5);
        assertFalse(m.countsKnown);
        assertTrue(m.fraction < 0);
        assertEquals(0, m.shortCount);
        assertEquals(ChecklistModel.State.UNKNOWN, m.rows.get(0).state);
    }

    @Test public void manualCountsUseSetAsideAmountsWithNoBankState()
    {
        Planner.Project p = project("Manual", true, new int[]{1}, new boolean[]{false});
        ChecklistModel m = model(p, List.of(new Planner.Material("Gold leaf", 6, 6), new Planner.Material("Magic stone", 2, 1)),
            Supplies.Snapshot.empty(), false, 5);
        assertTrue(m.countsKnown);
        assertEquals(List.of("Magic stone", "Gold leaf"), names(m));
        assertEquals(ChecklistModel.State.CARRIED, m.rows.get(1).state);
        assertEquals(1, m.shortCount);
    }

    @Test public void buildCountsUseQuantitiesAndCompletion()
    {
        Planner.Project p = project("Mixed", false, new int[]{3, 4}, new boolean[]{true, false});
        ChecklistModel m = model(p, List.of(), snapshot(Map.of(), Map.of(), Map.of()), false, 5);
        assertEquals(3, m.buildsDone);
        assertEquals(7, m.buildsTotal);
        assertTrue(m.hasUnfinishedBuilds());
        ChecklistModel none = model(project("Empty", false, new int[0], new boolean[0]), List.of(), Supplies.Snapshot.empty(), false, 5);
        assertTrue(none.hasProject());
        assertFalse(none.hasUnfinishedBuilds());
        assertFalse(ChecklistModel.EMPTY.hasProject());
        assertSame(ChecklistModel.EMPTY, ChecklistModel.build(null, List.of(), Map.of(), false, 5));
    }

    @Test public void shortGoldAmounts()
    {
        assertEquals("0", ChecklistModel.shortGp(BigInteger.ZERO));
        assertEquals("950", ChecklistModel.shortGp(BigInteger.valueOf(950)));
        assertEquals("12.5K", ChecklistModel.shortGp(BigInteger.valueOf(12_500)));
        assertEquals("1.9M", ChecklistModel.shortGp(BigInteger.valueOf(1_900_000)));
        assertEquals("1M", ChecklistModel.shortGp(BigInteger.valueOf(999_999)));
        assertEquals("250K", ChecklistModel.shortGp(BigInteger.valueOf(250_000)));
    }

    @Test public void viewMenuEntryOffersTheOtherView()
    {
        boolean[] compact = {false};
        BuildPlannerConfig defaults = defaults();
        BuildPlannerConfig config = (BuildPlannerConfig) java.lang.reflect.Proxy.newProxyInstance(
            ChecklistModelTest.class.getClassLoader(), new Class<?>[]{BuildPlannerConfig.class},
            (proxy, method, args) -> method.getName().equals("checklistCompact") ? compact[0] : method.invoke(defaults, args));
        ProjectChecklistOverlay overlay = new ProjectChecklistOverlay(new BuildPlannerPlugin(), config, null);
        assertEquals(List.of("Open", "Next project", "Switch to compact view", "Hide", "Configure"), options(overlay));
        compact[0] = true; overlay.render(null);
        assertEquals("Same place in the menu, other wording",
            List.of("Open", "Next project", "Switch to full view", "Hide", "Configure"), options(overlay));
        overlay.render(null);
        assertEquals(5, overlay.getMenuEntries().size());
        compact[0] = false; overlay.render(null);
        assertEquals("Switch to compact view", options(overlay).get(2));
    }
    private static List<String> options(ProjectChecklistOverlay o)
    {
        List<String> out = new ArrayList<>();
        o.getMenuEntries().forEach(e -> out.add(e.getOption()));
        return out;
    }

    @Test public void overlayPercentNeverRoundsUpToComplete()
    {
        assertEquals("99%", ProjectChecklistOverlay.percent(0.999));
        assertEquals("100%", ProjectChecklistOverlay.percent(1));
        assertEquals("0%", ProjectChecklistOverlay.percent(-0.5));
    }

    @Test public void savedSettingsAndOverlayNameStayStable() throws Exception
    {
        // RuneLite stores the overlay's position under its name and settings under these keys.
        assertEquals("ProjectChecklistOverlay", ProjectChecklistOverlay.class.getSimpleName());
        assertEquals("showChecklist", BuildPlannerConfig.SHOW_CHECKLIST);
        assertEquals("checklistCompact", BuildPlannerConfig.CHECKLIST_COMPACT);
        BuildPlannerConfig defaults = defaults();
        assertFalse("Checklist must be off until the player turns it on", defaults.showChecklist());
        assertFalse(defaults.checklistCompact());
        assertTrue(defaults.checklistHideFinished());
        assertEquals("Hide materials ready in inventory", BuildPlannerConfig.class.getMethod("checklistHideFinished")
            .getAnnotation(net.runelite.client.config.ConfigItem.class).name());
        assertEquals("checklistHideFinished", BuildPlannerConfig.class.getMethod("checklistHideFinished")
            .getAnnotation(net.runelite.client.config.ConfigItem.class).keyName());
        assertEquals(5, defaults.checklistRows());
    }

    /** The interface's own default values, as RuneLite would supply them before a player changes anything. */
    private static BuildPlannerConfig defaults()
    {
        return (BuildPlannerConfig) java.lang.reflect.Proxy.newProxyInstance(
            ChecklistModelTest.class.getClassLoader(), new Class<?>[]{BuildPlannerConfig.class},
            (proxy, method, args) -> java.lang.invoke.MethodHandles.privateLookupIn(BuildPlannerConfig.class, java.lang.invoke.MethodHandles.lookup())
                .unreflectSpecial(method, BuildPlannerConfig.class).bindTo(proxy).invokeWithArguments());
    }

    private static List<String> names(ChecklistModel m)
    {
        List<String> out = new ArrayList<>();
        for (ChecklistModel.Row r : m.rows) out.add(r.name);
        return out;
    }
}
