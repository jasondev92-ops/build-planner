package com.buildplanner;

/** Splits changes.txt into this version's notes and the notes for earlier versions. */
final class ReleaseNotes
{
    /** [0] = this version's bullets (without the version line), [1] = everything from "Previously in" on. */
    static String[] split(String changes)
    {
        String text = changes.strip();
        int earlier = text.indexOf("\nPreviously in");
        String current = earlier < 0 ? text : text.substring(0, earlier).strip();
        String rest = earlier < 0 ? "" : text.substring(earlier).strip();
        int firstLine = current.indexOf('\n');
        if (firstLine > 0 && !current.substring(0, firstLine).contains(" ")) current = current.substring(firstLine).strip();
        return new String[]{current, rest};
    }
    private ReleaseNotes() { }
}
