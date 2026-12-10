package com.buildplanner;

import static org.junit.Assert.*;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.SwingUtilities;
import org.junit.Test;

public class UpdateNoticeTest
{
    /** Stands in for RuneLite's per-profile config: one map per profile. */
    private static final class Profiles
    {
        final Map<String, String> a = new HashMap<>(), b = new HashMap<>();
        Map<String, String> active = a;
        UpdateNotice notice(String version)
        { return new UpdateNotice(version, () -> active.get("lastSeen"), v -> active.put("lastSeen", v)); }
    }

    @Test public void showsOnceAfterAnUpgradeAndOnlyExplicitCloseRecordsIt()
    {
        Profiles p = new Profiles(); p.a.put("lastSeen", "0.1.9-beta");
        UpdateNotice n = p.notice("0.1.10-beta");
        assertTrue(n.shouldShowOnOpen());
        n.markShown();
        assertFalse("Reopening the sidebar in the same session does not stack windows", n.shouldShowOnOpen());
        assertEquals("Showing it does not mark it as seen", "0.1.9-beta", p.a.get("lastSeen"));
        n.acknowledge();
        assertEquals("0.1.10-beta", p.a.get("lastSeen"));
        assertFalse("Next client start stays quiet", p.notice("0.1.10-beta").shouldShowOnOpen());
    }

    @Test public void freshAndCurrentProfiles()
    {
        Profiles p = new Profiles();
        assertTrue("No saved version: shown", p.notice("0.1.10-beta").shouldShowOnOpen());
        p.a.put("lastSeen", "0.1.10-beta");
        UpdateNotice current = p.notice("0.1.10-beta");
        assertFalse(current.shouldShowOnOpen()); assertFalse(current.shouldMentionInChat());
    }

    @Test public void clientClosedBeforeWindowClosedShowsAgainNextSession()
    {
        Profiles p = new Profiles(); p.a.put("lastSeen", "0.1.9-beta");
        UpdateNotice first = p.notice("0.1.10-beta"); first.markShown();
        assertTrue("Client closed before the window was closed: next session shows it again",
            p.notice("0.1.10-beta").shouldShowOnOpen());
    }

    @Test public void eachProfileHasItsOwnAcknowledgement()
    {
        Profiles p = new Profiles(); p.a.put("lastSeen", "0.1.9-beta"); p.b.put("lastSeen", "0.1.9-beta");
        UpdateNotice n = p.notice("0.1.10-beta");
        n.markShown(); n.markMentionedInChat(); n.acknowledge();
        p.active = p.b; n.profileChanged();
        assertTrue(n.shouldShowOnOpen()); assertTrue(n.shouldMentionInChat());
        assertEquals("0.1.9-beta", p.b.get("lastSeen"));
        p.active = p.a; n.profileChanged();
        assertFalse(n.shouldShowOnOpen());
    }

    @Test public void chatLineOncePerSessionAndDoesNotAcknowledge()
    {
        Profiles p = new Profiles(); p.a.put("lastSeen", "0.1.9-beta");
        UpdateNotice n = p.notice("0.1.10-beta");
        assertTrue(n.shouldMentionInChat()); n.markMentionedInChat();
        assertFalse("World hop or relog does not repeat it", n.shouldMentionInChat());
        assertTrue("Sidebar window still appears", n.shouldShowOnOpen());
        assertEquals("0.1.9-beta", p.a.get("lastSeen"));
        String line = BuildPlannerPlugin.updateChatLine("0.1.10-beta");
        assertTrue(line.contains("0.1.10-beta")); assertTrue(line.contains("Open Build Planner"));
    }

    @Test public void titleTreatsSavedProjectsAsReturningPlayers()
    {
        assertEquals("Build Planner updated to 0.1.10-beta", Announcement.title("0.1.9-beta", false, "0.1.10-beta"));
        assertEquals("Build Planner updated to 0.1.10-beta", Announcement.title(null, true, "0.1.10-beta"));
        assertEquals("Welcome to Build Planner 0.1.10-beta", Announcement.title(null, false, "0.1.10-beta"));
    }

    @Test public void parserReadsSectionsBulletsAndLines()
    {
        Announcement a = Announcement.parse("# New\n- one\n-  two \n\n# Help\nPlain line\n");
        assertEquals(2, a.sections.size());
        assertEquals("New", a.sections.get(0).heading);
        assertEquals(java.util.List.of("one", "two"), a.sections.get(0).bullets);
        assertEquals(java.util.List.of("Plain line"), a.sections.get(1).lines);
        assertTrue(Announcement.parse("").sections.isEmpty());
    }

    @Test public void bundledMessageIsShortAndCoversWhatJasonAskedFor()
    {
        Announcement a = Announcement.load();
        StringBuilder all = new StringBuilder(); int items = 0;
        for (Announcement.Section s : a.sections) {
            all.append(s.heading).append('\n'); items += s.bullets.size() + s.lines.size();
            s.bullets.forEach(x -> all.append(x).append('\n')); s.lines.forEach(x -> all.append(x).append('\n'));
        }
        String text = all.toString();
        assertTrue("Short: no wall of text", items <= 10 && text.length() < 900);
        assertTrue(text.contains("off by default"));
        assertTrue(text.contains("on-screen checklist"));
        assertTrue(text.contains("Coming next"));
        assertTrue(text.contains("XP planning"));
        assertFalse("Separate plugins are not announced here", text.contains("Gathering Goals"));
        assertTrue(text.contains("Info tab"));
        assertTrue(text.contains("GitHub"));
        assertTrue("Changelog names the same version", ReleaseInfo.changes().startsWith(ReleaseInfo.version()));
    }

    @Test public void dialogButtonsTurnOnChecklistOrJustClose() throws Exception
    {
        SwingUtilities.invokeAndWait(() -> {
            AtomicInteger on = new AtomicInteger(), done = new AtomicInteger();
            javax.swing.JPanel c = UpdateDialog.content("Build Planner updated to x", Announcement.load(),
                on::incrementAndGet, done::incrementAndGet);
            JButton turnOn = (JButton) find(c, "updateTurnOn"), ok = (JButton) find(c, "updateGotIt");
            assertTrue(turnOn.isEnabled()); assertEquals("Turn on checklist", turnOn.getText());
            turnOn.doClick(); assertEquals(1, on.get()); assertEquals(0, done.get());
            ok.doClick(); assertEquals(1, done.get());

            javax.swing.JPanel already = UpdateDialog.content("t", Announcement.load(), null, () -> {});
            JButton disabled = (JButton) find(already, "updateTurnOn");
            assertFalse(disabled.isEnabled()); assertEquals("Checklist is on", disabled.getText());
            assertTrue(labels(c).contains("Suggestions &amp; bug reports") || labels(c).contains("Info tab"));
        });
    }

    private static java.awt.Component find(java.awt.Component c, String name)
    {
        if (name.equals(c.getName())) return c;
        if (c instanceof java.awt.Container)
            for (java.awt.Component k : ((java.awt.Container) c).getComponents()) {
                java.awt.Component f = find(k, name); if (f != null) return f;
            }
        return null;
    }
    private static String labels(java.awt.Component c)
    {
        StringBuilder b = new StringBuilder();
        if (c instanceof JLabel) b.append(((JLabel) c).getText());
        if (c instanceof java.awt.Container) for (java.awt.Component k : ((java.awt.Container) c).getComponents()) b.append(labels(k));
        return b.toString();
    }
}
