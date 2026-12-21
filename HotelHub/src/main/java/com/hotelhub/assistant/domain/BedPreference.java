package com.hotelhub.assistant.domain;

import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

/** Same two filters as the guest booking page. A room can offer both. */
public enum BedPreference {
    SINGLE("giuong\\s+don|single|twin"),
    DOUBLE("giuong\\s+doi|double|queen|king");

    private static final Pattern MARKS = Pattern.compile("\\p{M}+");
    private final Pattern words;

    BedPreference(String terms) {
        this.words = Pattern.compile("\\b(?:" + terms + ")\\b");
    }

    public boolean matches(String configuration) {
        if (configuration == null) return false;
        String normalized = Normalizer.normalize(configuration.toLowerCase(Locale.ROOT), Normalizer.Form.NFD);
        return words.matcher(MARKS.matcher(normalized).replaceAll("").replace('đ', 'd')).find();
    }
}
