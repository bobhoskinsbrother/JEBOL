package org.jebol.domain.host;

import java.util.Optional;
import java.util.UUID;

public record Notification(String key, String title, Optional<String> body) {

    private static final String TAGGED = "t";
    private static final String UNTAGGED = "u";

    public Notification {
        if (key == null || key.isEmpty() || title == null || title.isEmpty() || body == null) {
            throw new IllegalArgumentException("a notification has a key and a title");
        }
    }

    public static String keyForTag(String tag) {
        return TAGGED + tag;
    }

    public static String keyForUntagged() {
        return UNTAGGED + UUID.randomUUID();
    }

    public static Optional<String> tagIn(String key) {
        return key.startsWith(TAGGED) ? Optional.of(key.substring(TAGGED.length())) : Optional.empty();
    }
}
