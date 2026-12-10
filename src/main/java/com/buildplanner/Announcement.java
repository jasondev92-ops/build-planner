package com.buildplanner;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * The short "what changed" message shown once after an update. Text lives in announcement.txt:
 * "# " starts a section, "- " a bullet ("- !" a bold bullet), any other line is a plain sentence.
 */
final class Announcement
{
    static final class Section
    {
        final String heading;
        final List<String> bullets = new ArrayList<>();
        final List<String> lines = new ArrayList<>();
        Section(String heading) { this.heading = heading; }
    }

    final List<Section> sections;
    private Announcement(List<Section> sections) { this.sections = List.copyOf(sections); }

    static Announcement load()
    {
        try (InputStream in = Announcement.class.getResourceAsStream("/com/buildplanner/announcement.txt")) {
            if (in == null) return parse("");
            return parse(new String(in.readAllBytes(), StandardCharsets.UTF_8));
        } catch (IOException e) { throw new IllegalStateException("Cannot load update announcement", e); }
    }

    static Announcement parse(String text)
    {
        List<Section> out = new ArrayList<>();
        Section current = null;
        for (String raw : text.split("\\R")) {
            String line = raw.strip();
            if (line.isEmpty()) continue;
            if (line.startsWith("# ")) { current = new Section(line.substring(2).strip()); out.add(current); continue; }
            if (current == null) { current = new Section(""); out.add(current); }
            if (line.startsWith("- ")) current.bullets.add(line.substring(2).strip());
            else current.lines.add(line);
        }
        return new Announcement(out);
    }

    /**
     * Returning players see "updated". Older versions only recorded a version when the small notice
     * was dismissed, so saved projects also count as returning. Only a truly new profile gets a welcome.
     */
    static String title(String lastSeen, boolean hasSavedProjects, String version)
    {
        boolean fresh = (lastSeen == null || lastSeen.isBlank()) && !hasSavedProjects;
        return fresh ? "Welcome to Build Planner " + version : "Build Planner updated to " + version;
    }
}
