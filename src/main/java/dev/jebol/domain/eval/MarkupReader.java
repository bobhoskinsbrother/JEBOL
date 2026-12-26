package dev.jebol.domain.eval;

import dev.jebol.domain.value.StringValue;
import dev.jebol.domain.value.TagValue;
import dev.jebol.domain.value.Value;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

final class MarkupReader {

    private static final String SYMBOLS_OPENING_TAG = "!&*/=?^`|~";

    private static final String OPENS_COMMENT = "!--";

    private static final String CLOSES_COMMENT = "-->";

    private static final int LEAST_ROOM_FOR_COMMENT = 7;

    private static final int FIRST_OCTET_PAST_ASCII = 0x80;

    private final byte[] octets;

    private final List<Value> parts = new ArrayList<>();

    private int next;

    private int partStart;

    MarkupReader(byte[] octets) {
        this.octets = octets.clone();
    }

    List<Value> readParts() {
        while (advanceToTag()) {
            addText();
            next++;
            partStart = next;
            skipComment();
            if (advanceToTagEnd()) {
                addTag();
            }
        }
        addText();
        return parts;
    }

    private boolean advanceToTag() {
        while (next < octets.length && !(octets[next] == '<' && opensTag(next + 1))) {
            next++;
        }
        return next < octets.length;
    }

    private boolean opensTag(int at) {
        if (at >= octets.length) {
            return false;
        }
        int octet = Byte.toUnsignedInt(octets[at]);
        return octet >= FIRST_OCTET_PAST_ASCII
                || Character.isLetter(octet)
                || SYMBOLS_OPENING_TAG.indexOf(octet) >= 0;
    }

    private void skipComment() {
        if (octets.length - next < LEAST_ROOM_FOR_COMMENT || !standsAt(next, OPENS_COMMENT)) {
            return;
        }
        next += OPENS_COMMENT.length();
        while (octets.length - next >= CLOSES_COMMENT.length() - 1 && !standsAt(next, CLOSES_COMMENT)) {
            next++;
        }
        if (standsAt(next, CLOSES_COMMENT)) {
            next += CLOSES_COMMENT.length() - 1;
        }
    }

    private boolean standsAt(int from, String expected) {
        if (from + expected.length() > octets.length) {
            return false;
        }
        for (int at = 0; at < expected.length(); at++) {
            if (octets[from + at] != expected.charAt(at)) {
                return false;
            }
        }
        return true;
    }

    private boolean advanceToTagEnd() {
        while (next < octets.length && octets[next] != '>') {
            if (octets[next] == '"' || octets[next] == '\'') {
                skipQuoted(octets[next]);
            }
            next++;
        }
        return next < octets.length;
    }

    private void skipQuoted(byte quote) {
        next++;
        while (next < octets.length && octets[next] != quote) {
            next++;
        }
    }

    private void addTag() {
        parts.add(TagValue.of(textUpToHere()));
        next++;
        partStart = next;
    }

    private void addText() {
        next = Math.min(next, octets.length);
        if (next > partStart) {
            parts.add(StringValue.of(textUpToHere()));
            partStart = next;
        }
    }

    private String textUpToHere() {
        return new String(octets, partStart, next - partStart, StandardCharsets.UTF_8);
    }
}
