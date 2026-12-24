package org.jebol.domain.value;

import java.util.Arrays;
import java.util.function.IntPredicate;

final class TextTrim {

    private static final int ESCAPE = 27;
    private static final int TAB_WIDTH = 4;
    private static final int NOWHERE = -1;

    private final int[] text;
    private int[] kept;
    private int length;

    private TextTrim(int[] text) {
        this.text = text;
        this.kept = new int[text.length + 1];
    }

    static int[] trim(int[] text, Trimming trimming) {
        TextTrim trim = new TextTrim(text);
        if (trimming.everywhere() || trimming.ofGivenCharacters()) {
            trim.dropEach(trimming.unwantedLetters());
        } else if (trimming.ofCommonIndent()) {
            trim.dropCommonIndent();
            if (trimming.isTailRequested()) {
                trim.dropTrailingWhite();
            }
        } else if (trimming.intoOneLine()) {
            trim.joinLines();
        } else {
            trim.dropAtEnds(trimming.isHeadRequested(), trimming.isTailRequested());
        }
        return Arrays.copyOf(trim.kept, trim.length);
    }

    private static boolean isWhite(int letter) {
        return letter > 0 && letter <= ' ' && letter != ESCAPE;
    }

    private static boolean isSpace(int letter) {
        return letter == ' ' || letter == '\t';
    }

    private void keep(int letter) {
        if (length == kept.length) {
            kept = Arrays.copyOf(kept, length + length / 2 + 1);
        }
        kept[length] = letter;
        length++;
    }

    private void dropEach(IntPredicate unwanted) {
        for (int letter : text) {
            if (!unwanted.test(letter)) {
                keep(letter);
            }
        }
    }

    private void joinLines() {
        boolean spacePending = false;
        for (int letter : text) {
            if (isWhite(letter)) {
                spacePending = length > 0;
            } else {
                if (spacePending) {
                    keep(' ');
                }
                spacePending = false;
                keep(letter);
            }
        }
    }

    private void dropTrailingWhite() {
        while (length > 0 && isWhite(kept[length - 1])) {
            length--;
        }
    }

    private void dropAtEnds(boolean headAsked, boolean tailAsked) {
        int from = 0;
        int to = text.length;
        boolean endedWithLineFeed = false;
        if (headAsked || !tailAsked) {
            while (from < to && isWhite(text[from])) {
                from++;
            }
        }
        if (tailAsked || !headAsked) {
            while (from < to && isWhite(text[to - 1])) {
                to--;
                endedWithLineFeed |= text[to] == '\n';
            }
        }
        if (headAsked || tailAsked) {
            for (int at = from; at < to; at++) {
                keep(text[at]);
            }
            return;
        }
        dropAtEndsOfEachLine(from, to);
        if (endedWithLineFeed) {
            keep('\n');
        }
    }

    private void dropAtEndsOfEachLine(int from, int to) {
        boolean atLineStart = false;
        int spacesFrom = NOWHERE;
        for (int at = from; at < to; at++) {
            int letter = text[at];
            if (isSpace(letter)) {
                if (atLineStart) {
                    continue;
                }
                spacesFrom = spacesFrom == NOWHERE ? length : spacesFrom;
            } else {
                atLineStart = letter == '\n';
                if (atLineStart && spacesFrom != NOWHERE) {
                    length = spacesFrom;
                }
                spacesFrom = NOWHERE;
            }
            keep(letter);
        }
    }

    private void dropCommonIndent() {
        int at = 0;
        int lineStart = 0;
        while (at < text.length && isWhite(text[at])) {
            at++;
            lineStart = text[at - 1] == '\n' ? at : lineStart;
        }
        int indent = 0;
        for (int blank = lineStart; blank < at; blank++) {
            indent = widenIndent(indent, text[blank]);
        }
        while (at < text.length) {
            at = keepLineWithoutIndent(at, indent);
        }
    }

    private int keepLineWithoutIndent(int lineStart, int indent) {
        int at = lineStart;
        int width = 0;
        while (at < text.length && width < indent && isSpace(text[at])) {
            width = widenIndent(width, text[at]);
            at++;
        }
        for (int extra = indent; extra < width; extra++) {
            keep(' ');
        }
        while (at < text.length) {
            keep(text[at]);
            at++;
            if (text[at - 1] == '\n') {
                break;
            }
        }
        return at;
    }

    private static int widenIndent(int width, int blank) {
        return blank == ' ' ? width + 1 : (width + TAB_WIDTH) & -TAB_WIDTH;
    }
}
