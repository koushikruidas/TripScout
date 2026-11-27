package com.tripscout.shared;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

public final class Texts {
    private static final Pattern SPACE = Pattern.compile("\\s+");

    private Texts() {}

    /** Collapses whitespace only; used for verbatim quote matching. */
    public static String squash(String s) {
        return s == null ? "" : SPACE.matcher(s).replaceAll(" ").strip();
    }

    /** NFC, lower-case, single-spaced; used for aliases and search input. */
    public static String normalise(String s) {
        return squash(Normalizer.normalize(s == null ? "" : s, Normalizer.Form.NFC)).toLowerCase(Locale.ROOT);
    }

    public static String slug(String s) {
        return normalise(s).replaceAll("[^a-z0-9]+", "-").replaceAll("^-|-$", "");
    }
}
