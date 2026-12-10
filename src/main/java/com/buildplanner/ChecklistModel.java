package com.buildplanner;

import java.math.BigInteger;
import java.util.*;

/**
 * Immutable snapshot of the selected project for the on-screen checklist.
 * Built on the Swing EDT from the same Planner and Supplies numbers the List tab uses;
 * the overlay only reads it on the client thread. Pure logic, testable without RuneLite.
 */
public final class ChecklistModel
{
    /** How far along one material is. Order is the on-screen sort order: what needs action first. */
    public enum State { SHORT, UNKNOWN, BANKED, CARRIED }

    public static final class Row
    {
        public final String name;
        public final int itemId;
        public final long have, required;
        public final State state;
        Row(String name, int itemId, long have, long required, State state)
        { this.name = name; this.itemId = itemId; this.have = have; this.required = required; this.state = state; }
        public long missing() { return Math.max(0, required - have); }
    }

    public static final ChecklistModel EMPTY =
        new ChecklistModel("", 0, 0, -1, List.of(), 0, 0, BigInteger.ZERO, 0, false, false);

    public final String title;
    public final int buildsDone, buildsTotal;
    /** Average share of each material already owned (every material weighted equally), 0–1; negative while counts are unknown. */
    public final double fraction;
    public final List<Row> rows;
    /** Materials still short (including those not shown because of the row limit). */
    public final int shortCount;
    /** Rows left out because of the row limit. Rows hidden as finished are not counted here. */
    public final int moreCount;
    public final BigInteger costToBuy;
    /** Missing materials with no Grand Exchange price, so the cost is a subtotal. */
    public final int unpricedMissing;
    public final boolean countsKnown, manual;

    private ChecklistModel(String title, int buildsDone, int buildsTotal, double fraction, List<Row> rows,
        int shortCount, int moreCount, BigInteger costToBuy, int unpricedMissing, boolean countsKnown, boolean manual)
    {
        this.title = title; this.buildsDone = buildsDone; this.buildsTotal = buildsTotal; this.fraction = fraction;
        this.rows = List.copyOf(rows); this.shortCount = shortCount; this.moreCount = moreCount;
        this.costToBuy = costToBuy; this.unpricedMissing = unpricedMissing;
        this.countsKnown = countsKnown; this.manual = manual;
    }

    public boolean hasProject() { return !title.isEmpty(); }
    public boolean hasUnfinishedBuilds() { return buildsDone < buildsTotal; }

    /**
     * @param project       the selected project
     * @param supplyRows    Supplies.calculate(planner.materials(), project.manualCounts, snapshot)
     * @param mappings      material name to item ids (Supplies.items), for icons
     * @param hideFinished  leave out materials already carried (or set aside, in manual mode)
     * @param maxRows       most material rows to show (at least 1)
     */
    public static ChecklistModel build(Planner.Project project, List<Supplies.Row> supplyRows,
        Map<String, int[]> mappings, boolean hideFinished, int maxRows)
    {
        if (project == null) return EMPTY;
        int done = 0, total = 0;
        for (Planner.Entry e : project.entries) {
            total = saturatedAdd(total, e.quantity);
            if (e.completed) done = saturatedAdd(done, e.quantity);
        }
        boolean manual = project.manualCounts;
        boolean known = !supplyRows.isEmpty();
        double progressSum = 0; int progressCount = 0;
        BigInteger cost = BigInteger.ZERO;
        int unpriced = 0, shortCount = 0;
        List<Row> all = new ArrayList<>();
        for (Supplies.Row s : supplyRows) {
            known &= s.countsKnown;
            State state;
            if (!s.countsKnown) state = State.UNKNOWN;
            else if (manual) state = s.owned >= s.required ? State.CARRIED : State.SHORT;
            else if (s.inventory >= s.required) state = State.CARRIED;
            else if (s.owned >= s.required) state = State.BANKED;
            else state = State.SHORT;
            if (state == State.SHORT) {
                shortCount++;
                if (s.unitPrice > 0) cost = cost.add(s.cost(s.missing)); else unpriced++;
            }
            // Each material counts equally, so 250 cheap nails cannot hide a missing magic stone.
            if (s.required > 0) { progressSum += Math.min(1.0, (double) s.owned / s.required); progressCount++; }
            if (hideFinished && state == State.CARRIED) continue;
            int[] ids = mappings.get(s.name);
            int itemId = ids == null || ids.length == 0 ? -1 : ids[0];
            all.add(new Row(s.name, itemId, s.owned, s.required, state));
        }
        all.sort(Comparator.comparing((Row r) -> r.state).thenComparing(Comparator.comparingLong(Row::missing).reversed())
            .thenComparing(r -> r.name));
        int limit = Math.max(1, maxRows);
        int more = Math.max(0, all.size() - limit);
        List<Row> shown = all.size() > limit ? all.subList(0, limit) : all;
        double fraction = !known ? -1 : progressCount == 0 ? 1 : progressSum / progressCount;
        return new ChecklistModel(project.name, done, total, fraction, shown, shortCount, more, cost, unpriced, known, manual);
    }

    /** Short gold amount for a small overlay: 950, 12.5K, 1.9M, 2.1B. */
    public static String shortGp(BigInteger amount)
    {
        if (amount.signum() <= 0) return "0";
        long n = amount.min(BigInteger.valueOf(Long.MAX_VALUE)).longValue();
        if (n < 1_000) return Long.toString(n);
        String[] units = {"K", "M", "B", "T"};
        double value = n; int unit = -1;
        while (value >= 1_000 && unit < units.length - 1) { value /= 1_000; unit++; }
        String digits = value >= 100 ? String.format(Locale.US, "%.0f", value) : String.format(Locale.US, "%.1f", value);
        if (digits.equals("1000") && unit < units.length - 1) { digits = "1"; unit++; }
        if (digits.endsWith(".0")) digits = digits.substring(0, digits.length() - 2);
        return digits + units[unit];
    }

    private static int saturatedAdd(int a, int b) { long s = (long) a + b; return s > Integer.MAX_VALUE ? Integer.MAX_VALUE : (int) s; }
    private static long saturatedAdd(long a, long b) { long s = a + b; return ((a ^ s) & (b ^ s)) < 0 ? Long.MAX_VALUE : s; }
}
