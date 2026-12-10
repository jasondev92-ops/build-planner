package com.buildplanner;

import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;
import net.runelite.client.config.ConfigSection;
import net.runelite.client.config.Range;

@ConfigGroup("buildplanner")
public interface BuildPlannerConfig extends Config
{
    // Key names are saved in players' RuneLite profiles. Never rename them.
    String SHOW_CHECKLIST = "showChecklist";
    String CHECKLIST_COMPACT = "checklistCompact";

    @ConfigItem(keyName = "highlightBank", name = "Automatic bank highlighting",
        description = "Highlight bank materials for unfinished builds in the selected project.", position = 0)
    default boolean highlightBank() { return false; }

    @ConfigSection(name = "On-screen checklist", description = "A small box over the game showing the selected project's materials.",
        position = 1)
    String checklistSection = "checklist";

    @ConfigItem(keyName = SHOW_CHECKLIST, name = "Show checklist",
        description = "Show the selected project's materials over the game. Hold Alt and drag to move it.",
        position = 2, section = checklistSection)
    default boolean showChecklist() { return false; }

    @ConfigItem(keyName = CHECKLIST_COMPACT, name = "Compact view",
        description = "Show only the project, overall progress and how many materials are short.",
        position = 3, section = checklistSection)
    default boolean checklistCompact() { return false; }

    // Label changed in 0.1.10; the key stays "checklistHideFinished" so saved choices carry over.
    @ConfigItem(keyName = "checklistHideFinished", name = "Hide materials ready in inventory",
        description = "Leave out a material once your inventory holds the full amount (or, in manual mode, once you have set it all aside). Materials that are only complete with your bank stay listed until you withdraw them.",
        position = 4, section = checklistSection)
    default boolean checklistHideFinished() { return true; }

    @ConfigItem(keyName = "checklistIcons", name = "Show item icons",
        description = "Show each material's item picture.", position = 5, section = checklistSection)
    default boolean checklistIcons() { return true; }

    @ConfigItem(keyName = "checklistCost", name = "Show cost still to buy",
        description = "Estimated Grand Exchange cost of the materials you are still short.",
        position = 6, section = checklistSection)
    default boolean checklistCost() { return true; }

    @Range(min = 1, max = 20)
    @ConfigItem(keyName = "checklistRows", name = "Rows to show",
        description = "Most material rows to list. Short materials are listed first.",
        position = 7, section = checklistSection)
    default int checklistRows() { return 5; }
}
