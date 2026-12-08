package com.boot.agent.guardrail.internal;

import java.text.Normalizer;
import java.util.regex.Pattern;

/**
 * Normalizes text (NFKC + strips zero-width/invisible characters + collapses whitespace)
 * before guardrail matching so obfuscated prompt injections cannot slip past.
 */
final class TextNormalizer {

    private static final Pattern INVISIBLE =
            Pattern.compile("[\\u200B-\\u200F\\u202A-\\u202E\\u2060\\uFEFF\\u00AD]");
    private static final Pattern WHITESPACE = Pattern.compile("\\s+");

    private TextNormalizer() {
    }

    static String normalize(String text) {
        if (text == null || text.isEmpty()) return "";
        String n = Normalizer.normalize(text, Normalizer.Form.NFKC);
        n = INVISIBLE.matcher(n).replaceAll("");
        return WHITESPACE.matcher(n).replaceAll(" ").trim();
    }
}
