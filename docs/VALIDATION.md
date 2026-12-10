# 0.1.11 update — 9 December 2026

99 JUnit tests pass (`gradle test`, full dependency resolution), compiled to Java 11 bytecode against RuneLite client 1.13.10. All 84 tests from 0.1.10 still run; the ones that checked the old sidebar's wording now check the new wording for the same things (unknown/known counts, prices, manual Have all, plan materials, completion and undo, recipe row text, icon sizing). Six new tests: Plan − / + and ✕ (with save count and "N builds · N done"), upgrade subtitles, Show in bank switching the existing setting, the Automatic / Manual switch, the Info tab (What's new, every help topic, feedback link), and splitting release notes into this version and earlier ones. Review fix: typed amounts use whole numbers as long, so manual Set amount accepts 0 to 1,000,000,000,000 again (as in 0.1.10), and typed build amounts must be 1 to 1,000,000 (new test with 3,000,000,000, 0, the maximum and out-of-range values). Keyboard: the tab row and the All / Construction / Sailing and Automatic / Manual switches take Tab focus (orange outline) and change with the arrow keys (new test). Live-test fix: the update window was too small to read on a large screen; it is now wider (480px text) and uses RuneLite's own fonts at 18pt for text and buttons and 24pt for the title, instead of shrunken 11 to 12pt ones (new test). Accessibility (live-test request): new settings Text size (Small, Medium, Large, Extra large; default Medium) and Font (RuneScape or Clear), plus Show update messages and a self-unticking Show update message again, and See the update message in Info. The game font only really grows at 1.5x its 16-point design, so the RuneScape sizes are Small (0.1.11's first look), 16, 24 and 28, and the update window uses 16/24/24/32. Rows of buttons stack when their words would not fit. A new test builds every tab at all eight size/font combinations at the real 242-pixel sidebar width and fails if any button or label is cut off or runs past its parent; three more cover the setting defaults and key names, that each size is larger than the last, and the Info button. Reopening the message by hand (setting or Info) never records it as seen or resets anything, and a second request while it is open brings the same window forward instead of stacking another (two tests).

The sidebar was also rendered off-screen with RuneLite's own look and feel (RuneLiteLAF) and fonts at the real sidebar width, using RuneLite's item icons, to check every tab. No live game login was run here.

Saved data: no change to the projects key, its format, or any settings key. Show in bank writes the existing highlightBank setting.

# 0.1.11 acceptance checks

1. Open Build Planner on a profile that saw 0.1.10: the update window lists the new look; Turn on checklist and Got it work as before.
2. Find: type in search, try All / Construction / Sailing (Sailing swaps rooms for boats), each room and shortcut. Rows show pictures and level ticks after login. Long names are cut with "…" and still readable on the card. Try − / +, click the number to type one, Add to plan and Wiki.
3. Plan: − / + and typing an amount, Mark built (card folds, "✓ Built"), Undo, ✕, the fold arrow, the room filter and the "N builds · N done" line. Check an upgrade card says what to build first.
4. List: Automatic and Manual, the bank banner before opening the bank, colours against the on-screen checklist, Copy list (paste it), Show in bank on and off (also check RuneLite settings follow it), Set amount and Have all.
6. Settings: under Text and display, try each Text size and both fonts with the sidebar open; it should rebuild on the same tab with nothing cut off. Under Update messages, untick Show update messages (no window or chat line after an update), tick Show update message again (the window opens and the box unticks), and use See the update message in Info.
5. Keyboard: press Tab until the tabs or a switch shows an orange outline, then use Left and Right. Info: What's new, Earlier versions, each help topic, Suggestions & bug reports. Then switch projects and RuneLite profiles and confirm saved projects are unchanged.

# 0.1.10 update — 9 December 2026

84 JUnit tests pass (`gradle test`, full dependency resolution), compiled to Java 11 bytecode against RuneLite client 1.13.10. The 61 tests from 0.1.9 still pass, except the old sidebar-notice test, which was replaced along with that notice. 24 new tests cover the on-screen checklist model (carried/banked/short/unknown states, hiding materials ready in inventory while bank-only rows stay listed, row limit, manual counts, build counts, equal-weight progress, gp formatting), the overlay (percent rounding, the view menu entry offering the other view, movable but not resizable, stable name) and settings (checklist off by default, setting label and saved key), plus the 0.1.10-beta release notice (shown after 0.1.9 and on fresh profiles, hidden after acknowledgement). Update message (9 tests): shown once after an upgrade and on fresh profiles, not after acknowledgement; showing alone never records the version; reopening the sidebar in a session doesn't stack windows; closing the client before closing the window shows it again next session; each RuneLite profile acknowledges separately; one chat line per session that doesn't acknowledge; saved projects count as a returning player; the message parser; the bundled text is short and mentions off-by-default, the settings, 0.1.11-beta, the Info tab and GitHub; and the Turn on checklist / Got it buttons. Live-test fix: with an empty inventory the game may have no inventory container yet, so counts stayed unknown after opening the bank until an item entered the inventory; once the bank is seen, a missing inventory container now counts as empty (new test).

The overlay was also rendered off-screen with RuneLite's own fonts and overlay components to check layout. No live game login was run here.

# 0.1.10 acceptance checks

1. Update message. Use a test profile whose lastSeenVersion is 0.1.9-beta (or a test profile with it unset). Do not wipe your main settings. Log in: one orange chat line should say Build Planner was updated. Open the sidebar: the "Build Planner updated to 0.1.10-beta" window appears. Close and reopen the sidebar without closing the window: no second window. Click **Turn on checklist**: the box appears and Show checklist is ticked in settings. Restart: no window, no chat line. On another test profile, try **Got it**, Esc and × in turn. With the checklist already on, the button reads "Checklist is on" and is greyed out.
2. Turn on Show checklist. Check icons load, colours (green carried, yellow with bank, red short), cost line, compact view, rows 1–20 and Hide materials ready in inventory.
3. Move it with Alt+drag, restart, and confirm the position is kept. Hold Shift and right-click it to try every menu entry (RuneLite only shows overlay menu entries while Shift is held; a plain right-click shows the normal game menu).
4. Switch projects, edit the plan, open the bank and change your inventory: the box should follow each change. Check manual-count projects and the bank-unknown message.
5. Switch RuneLite profiles and confirm each keeps its own projects, settings and position. Re-check the 0.1.9 features for regressions.

# 0.1.9 update — 16 November 2026

61 JUnit tests pass, compiled to Java 11 bytecode against RuneLite 1.13.3. New tests exercise real Swing release-notice dismissal and acknowledgement, automatic material cards with unknown and known counts/prices, manual Have all controls, and catalogue-wide placeholder removal with functional-description spot checks. The original 57 tests still pass.

The independent source audit still covers all 960 table rows, 33 upgrade totals, 326 material names and 500 room mappings. A before/after catalogue comparison confirms only description strings changed; IDs, materials, requirements, sources, stats and dependencies are identical. Description overrides are explicit and reapplied by the catalogue generator.

Real Swing previews were inspected at 242 × 800. No live game login or full Gradle build was run here. The verification harness uses pinned RuneLite 1.13.3 dependencies; the development Gradle launcher continues to resolve latest.release. The existing launcher unchecked-varargs warning remains.

Only the separate lastSeenVersion configuration key is added. Project persistence keys and schema are unchanged; no account information or saved plans are included.

# 0.1.8 update — 15 November 2026

57 JUnit tests pass with Java 11 bytecode against RuneLite 1.13.3. New tests exercise actual Swing room selection, category reset, independent per-build materials, quantities, full upgrade chains, merged additions and completion/undo. Collapse/expand tests verify independent cards, preserved collapse state after merged additions and room filtering, and unchanged project requirements. Catalogue checks cover shared-room furniture, excluded world/Sailing recipes and the full unfiltered catalogue. The independent data audit validates 500 room mappings across 24 room types alongside the existing 960-row, 33-upgrade-total and 326-material checks.

Real Swing Plan and Find previews inspected at 242 × 800. No live-game or full Gradle run was performed here. Existing launcher unchecked-varargs warning remains. Saved-state schema, recipe IDs and configuration keys are unchanged.

# 0.1.7 update

52 tests pass. A populated saved plan restores when its profile data is supplied; null, empty and whitespace profile data each produce a separate empty My builds project with no entries or owned counts. Production resources contain only recipes, material mappings and release metadata. No personal saved plans are bundled. Removed the obsolete unreviewed notice; saved-state keys and schema are unchanged.

# 0.1.6 update

0.1.6: 51 JUnit tests pass against RuneLite 1.13.3 with Java 11 bytecode. Independent source audit accounts for all 960 rows and checks all 33 upgrade totals and 326 material mappings. Real Swing preview inspected at 242 × 800. No full Gradle dependency-resolution run or live-game run performed here; the launcher retains its existing unchecked-varargs warning.

# Validation — 22 October 2026

## Completed

- Compiled all production and test Java against the real RuneLite client/API 1.13.3 artifacts using Eclipse ECJ 3.38.0, targeting Java 11 (class-file major version 55).
- 28 JUnit tests passed on OpenJDK 17.0.20 in headless mode.
- Tests cover bundled catalogue validation, boat-specific materials, search, no-result handling, combined quantities, upgrade dependencies, missing counts, large totals, independent projects, saved-state round trips, malformed state, schema rejection, cycles, missing dependencies and actual Swing search/add controls.
- Rendered and inspected all four real Swing tabs at 242 × 800 pixels (RuneLite's panel plus scrollbar allowance). Fixed title/control clipping and wrapped-text sizing.
- All 225 IDs unique, all material quantities positive, all declared dependencies resolvable and acyclic.
- RuneLite `ProfileChanged` handling added to reload the selected configuration's projects.
- Compiled JAR includes production classes and bundled recipes only; no test classes, dependency JARs, credentials or account data.

- Search regression verifies one batched insertion when clearing a no-match query, shared renderer reuse, fixed row geometry, and repeated backspacing to the full catalogue.
- User reported the previous version successfully built via Gradle on Temurin 11, launched in game, updated material colours, and retained lists after restarting.
- The 0.1.1 search fix needs live responsiveness confirmation on the user's PC; no frame-time or input-latency measurements were taken there.

## Environment limits

The full Gradle build of this update was not run in this environment. This environment has a Java runtime but no JDK compiler, and a JDK download was unavailable. The alternate verification script uses checksum-verified ECJ and actual RuneLite dependencies; it is not a stub API compilation. This verifies Java compilation and tests, not the entire Gradle dependency graph or Plugin Hub CI.

No live game/client login by the build environment, bank reading, actual construction, Jagex Launcher integration or Plugin Hub review was performed. Headless rendering verifies component layout, not RuneLite's exact live theme or screen-height behavior.

## Local acceptance steps

1. Run `gradlew.bat test`, then `gradlew.bat run` with a JDK installed.
2. Enable/disable/re-enable the plugin; confirm only one sidebar icon appears.
3. Search for a sloop hull, helm and salvaging station; compare displayed materials with the in-game build interface.
4. Add one cargo hold and two hooks; confirm duplicate materials combine correctly.
5. Test a wardrobe/pool upgrade with and without `Build from scratch`.
6. Enter manual counts, close/reopen RuneLite and confirm persistence.
7. Switch RuneLite configuration profiles and confirm projects do not bleed into another profile.
8. Check the four tabs at your normal window size; scroll lengthy recipes and projects.
9. Copy a shopping list and open a source link.
10. Expand catalogue coverage before describing the plugin as an all-recipes encyclopedia.

## Version 0.1.2

- All 225 records have a description, an explicit game-icon ID and a specific item-page target. RuneLite 1.13.3 gameval ItemID names ground icon mappings; ambiguous flatpacks, bedroom/costume wardrobes, ship variants, and ship/house teleport focuses are mapped explicitly.
- Regression tests cover cargo capacities with each boat filter, actual Wiki button target, earlier-step control visibility, bounded proportional image scaling, and out-of-order asynchronous image completion.
- Existing recipe IDs/config keys are preserved. Saved-state round-trip and project tests still pass.
- Rendered the real panel at 242 × 800, including an oak-chair preview using the game sprite mirrored by osrsreboxed. Live game-cache rendering of all 225 icons remains a user acceptance check.
- Some specific Wiki targets are constructed from established item titles because indexed page bodies were unavailable. These have not all been HTTP/click verified. Descriptions are concise functional summaries; detailed effects are only added where supported. This is not an exhaustive item-stat database.
- Hemp trawling net Construction corrected from 70 to 65, based on its current Wiki page and the listed 7 January 2026 change.

## Version 0.1.3 — automatic supplies and price estimates

- 38 tests pass against RuneLite 1.13.3, targeting Java 11. This includes 10 new supplies tests.
- Tested all 112 material mappings, specific duplicate-name IDs, exact jewellery charges, bank+inventory totals, manual independence, generic-nail allocation, unknown bank state, missing prices, non-GE materials, and costs exceeding signed-long range.
- Exercised the actual LiveSupplies adapter with proxy RuneLite API interfaces: normalized noted items; rejected positive-quantity placeholders; waited for visible-bank observation; combined withdrawal/deposit events once per game tick; cleared quantities on account change and logout.
- Tested old-save loading, manual-count-mode persistence, and copied shopping-list consistency.
- Inspected actual Swing layout at 242 × 800 with both an unknown-bank state and clearly labelled sample prices/counts. These previews are simulated data, not an in-game bank capture.
- No authenticated RuneLite/game session is available here. Real bank visibility (including PIN, tabs and other bank plugins), price-cache availability, and live event timing remain local acceptance checks. No Plugin Hub review or full Gradle build of 0.1.3 was performed here.


## 0.1.4 beta — 23 October 2026

48 JUnit tests pass against pinned RuneLite 1.13.3 client/API using the ECJ Java 11 compiler. A clean class output directory is now used for every verification run. New tests cover completion/undo, merge limits, old save decoding, project isolation, boosted/unknown level marks, live/manual material filters, RuneLite settings metadata, planned bank item selection, and rendered overlay opt-in/placeholder behavior. Actual Swing panels rendered at 242 x 800 and inspected for layout.

Live acceptance still required: plugin gear opens its checkbox; toggle highlights immediately; selected-project changes and completion remove relevant highlights; level marks change as boosts expire; completed builds survive restart and undo restores material quantities. Check new icons and specific Wiki links. Existing 0.1.3 live success does not establish these checks.

The full Gradle graph and a real RuneLite session cannot be exercised by this headless verification script. Recipe coverage remains incomplete. The new 37 numeric recipes were checked against indexed Wiki tables; this is not an exhaustive audit.


## 0.1.5 preparation build

User confirmed all 0.1.4 features work in-game. Header wording updated; the release version is shown at the top right and in Info. Three GitHub forms prepared; feedback button awaits a verified repository URL and remains hidden until configured. No recipe data changed. Full recipe coverage and publication remain unfinished.
