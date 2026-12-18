/*
 * Copyright @exteraGram, 2022-2026
 * Licensed under the GNU GPL v. 3 or later, with the additional terms
 * in ADDITIONAL_TERMS.md at the root of the repository.
 */

package com.exteragram.messenger.translator;

import java.util.Objects;

/**
 * Process-local display choice and request generation for a single message.
 * Access this state on the UI thread. The owner supplies a version containing
 * the source snapshot, content kind, provider and language configuration.
 */
public final class InlineTranslationState {
    public static final int FOLLOW = 0;
    public static final int TRANSLATED = 1;
    public static final int ORIGINAL = 2;

    public int mode = FOLLOW;
    public String version;
    public long generation;
    public boolean loading;

    /** Returns a new request token, or -1 when this version is already loading. */
    public long begin(String version) {
        Objects.requireNonNull(version, "version");
        if (loading && Objects.equals(this.version, version)) {
            return -1;
        }
        this.version = version;
        loading = true;
        // Loading is a temporary display condition, not an explicit original
        // choice. The owner renders original while loading. A successful older
        // translation must no longer apply to a changed request version.
        if (mode == TRANSLATED) {
            mode = FOLLOW;
        }
        return ++generation;
    }

    /** Commits only the still-active request for the exact source/configuration. */
    public boolean complete(long token, String version) {
        if (!isCurrent(token, version)) {
            return false;
        }
        mode = TRANSLATED;
        loading = false;
        return true;
    }

    /** Stops only the active failed request without overwriting the user's choice. */
    public boolean fail(long token, String version) {
        if (!isCurrent(token, version)) {
            return false;
        }
        loading = false;
        return true;
    }

    /** An explicit original choice also rejects responses already in flight. */
    public void showOriginal() {
        ++generation;
        mode = ORIGINAL;
        loading = false;
    }

    /** Invalidates work while preserving an explicit choice to show original. */
    public void invalidate() {
        ++generation;
        if (mode != ORIGINAL) {
            mode = FOLLOW;
        }
        version = null;
        loading = false;
    }

    public boolean isCurrent(long token, String version) {
        return token > 0 && loading && generation == token && Objects.equals(this.version, version);
    }
}
