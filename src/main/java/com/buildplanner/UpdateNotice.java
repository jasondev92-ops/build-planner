package com.buildplanner;

import java.util.function.Consumer;
import java.util.function.Supplier;

/**
 * Decides when the update message appears: the first time the sidebar is opened after a version
 * change (once per session and per profile) until the player closes it, plus one chat line at login.
 * Only an explicit action (Got it, Turn on checklist, or closing the window) records the version.
 */
final class UpdateNotice
{
    private final String version;
    private final Supplier<String> lastSeen;
    private final Consumer<String> remember;
    private boolean shownThisSession, chatSentThisSession;

    UpdateNotice(String version, Supplier<String> lastSeen, Consumer<String> remember)
    { this.version = version; this.lastSeen = lastSeen; this.remember = remember; }

    boolean shouldShowOnOpen() { return !shownThisSession && ReleaseInfo.isNewFor(lastSeen.get(), version); }
    void markShown() { shownThisSession = true; }
    /** One chat line per session at login, for players who have not opened the sidebar yet. Does not acknowledge. */
    boolean shouldMentionInChat() { return !chatSentThisSession && ReleaseInfo.isNewFor(lastSeen.get(), version); }
    void markMentionedInChat() { chatSentThisSession = true; }
    void acknowledge() { remember.accept(version); }
    /** A different RuneLite profile has its own acknowledgement, so it may need the message too. */
    void profileChanged() { shownThisSession = false; chatSentThisSession = false; }
}
