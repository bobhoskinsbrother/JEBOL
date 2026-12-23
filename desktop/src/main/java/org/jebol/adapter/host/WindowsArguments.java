package org.jebol.adapter.host;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.UnaryOperator;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class WindowsArguments {

    private static final String QUOTE = "\"";

    private static final Pattern BATCH_FILE = Pattern.compile("(?i)\\.(bat|cmd)[. ]*$");
    private static final Pattern PLAIN_TO_PROGRAM = Pattern.compile("[^\\s\"]+");
    private static final Pattern PLAIN_TO_CMD = Pattern.compile("[\\w./\\\\:+@~-]+");
    private static final Pattern BACKSLASHES_BEFORE_QUOTE = Pattern.compile("(\\\\*)\"");
    private static final Pattern BACKSLASHES_AT_END = Pattern.compile("(\\\\+)$");
    private static final Pattern NEW_LINE = Pattern.compile("[\\r\\n]");

    private static final String ESCAPED_QUOTE = "\\\"";
    private static final String QUOTE_CMD_KEEPS_INSIDE = "\"\"";
    private static final String PERCENT_CMD_EXPANDS_TO_ITSELF = "%%cd:~,%";

    private WindowsArguments() {
    }

    static List<String> write(List<String> words) {
        UnaryOperator<String> writing = isBatchFile(words)
                ? WindowsArguments::writeForCmd
                : WindowsArguments::writeForProgram;
        List<String> written = new ArrayList<>(words);
        for (int at = 1; at < written.size(); at++) {
            written.set(at, writing.apply(written.get(at)));
        }
        return written;
    }

    static Optional<String> findRefusal(List<String> words) {
        return isBatchFile(words) && words.stream().skip(1).anyMatch(word -> NEW_LINE.matcher(word).find())
                ? Optional.of("a batch file cannot be given an argument with a new line in it")
                : Optional.empty();
    }

    private static boolean isBatchFile(List<String> words) {
        return BATCH_FILE.matcher(words.get(0)).find();
    }

    private static String writeForProgram(String argument) {
        return PLAIN_TO_PROGRAM.matcher(argument).matches() ? argument : quote(argument, ESCAPED_QUOTE);
    }

    private static String writeForCmd(String argument) {
        return PLAIN_TO_CMD.matcher(argument).matches()
                ? argument
                : quote(argument, QUOTE_CMD_KEEPS_INSIDE).replace("%", PERCENT_CMD_EXPANDS_TO_ITSELF);
    }

    private static String quote(String argument, String writtenQuote) {
        String inside = BACKSLASHES_BEFORE_QUOTE.matcher(argument)
                .replaceAll("$1$1" + Matcher.quoteReplacement(writtenQuote));
        return QUOTE + BACKSLASHES_AT_END.matcher(inside).replaceFirst("$1$1") + QUOTE;
    }
}
