package com.boot.agent.guardrail.internal;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Decodes URL percent-encoding and JSON Unicode escapes before guardrail matching
 * so obfuscated SSRF or path-traversal payloads cannot evade {@code TOOL_CALL} checks.
 */
final class ToolArgumentNormalizer {

    private static final Pattern UNICODE_ESCAPE = Pattern.compile("\\\\u([0-9a-fA-F]{4})");

    private ToolArgumentNormalizer() {
    }

    static String normalize(String raw) {
        if (raw == null || raw.isEmpty()) return "";
        String decoded = decodeUnicodeEscapes(raw);
        for (int pass = 0; pass < 2; pass++) {
            String next = safeUrlDecode(decoded);
            if (next.equals(decoded)) break;
            decoded = next;
        }
        return TextNormalizer.normalize(decoded);
    }

    private static String decodeUnicodeEscapes(String input) {
        Matcher matcher = UNICODE_ESCAPE.matcher(input);
        StringBuilder sb = new StringBuilder(input.length());
        while (matcher.find()) {
            char ch = (char) Integer.parseInt(matcher.group(1), 16);
            matcher.appendReplacement(sb, Matcher.quoteReplacement(String.valueOf(ch)));
        }
        matcher.appendTail(sb);
        return sb.toString().replace("\\/", "/");
    }

    private static String safeUrlDecode(String input) {
        if (input.indexOf('%') < 0) return input;
        try {
            return URLDecoder.decode(input.replace("+", "%2B"), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException ex) {
            return input;
        }
    }
}
