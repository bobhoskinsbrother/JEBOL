package dev.jebol.dev;

import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class PhoneLog {

    private static final Pattern LINE =
            Pattern.compile("\\s*(\\d+\\.\\d+)\\s+(\\d+)\\s+\\d+\\s+\\d+\\s+[A-Z]\\s+\\S+\\s*: (.*)");

    private final String user;
    private String readUpTo;
    private int heardThen;
    private int heardBefore;

    PhoneLog(String user, String from) {
        this.user = user;
        this.readUpTo = from;
    }

    String resume() {
        heardBefore = heardThen;
        heardThen = 0;
        return readUpTo;
    }

    Optional<String> hear(String line) {
        Matcher written = LINE.matcher(line);
        if (!written.matches() || !written.group(2).equals(user)) {
            return Optional.empty();
        }
        if (!written.group(1).equals(readUpTo)) {
            readUpTo = written.group(1);
            heardThen = 0;
            heardBefore = 0;
        }
        heardThen++;
        return heardThen > heardBefore ? Optional.of(written.group(3)) : Optional.empty();
    }
}
