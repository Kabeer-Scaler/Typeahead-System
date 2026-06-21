package com.typeahead.util;

import java.text.Normalizer;
import java.util.Locale;

public final class QueryNormalizer {
    private QueryNormalizer() {}

    public static String normalize(String value) {
        if (value == null) {
            return "";
        }
        String ascii = Normalizer.normalize(value, Normalizer.Form.NFKD)
                .replaceAll("\\p{M}", "");
        return ascii.toLowerCase(Locale.ROOT)
                .replace('_', ' ')
                .replaceAll("[^a-z0-9 +#.-]", " ")
                .replaceAll("\\s+", " ")
                .trim();
    }

    public static String display(String value) {
        if (value == null) {
            return "";
        }
        return value.replace('_', ' ').replaceAll("\\s+", " ").trim();
    }
}