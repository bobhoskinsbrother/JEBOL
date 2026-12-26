package dev.jebol.application;

import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.Deque;

record UrlRoot(String server, String folder) {

    private static final String KEPT_IN_NAMES = "-._~!$&'()*+,;=:@";
    private static final String HEXADECIMAL = "0123456789ABCDEF";

    static UrlRoot holding(String scriptUrl) {
        int host = scriptUrl.indexOf("://") + 3;
        int end = findEndOfPath(scriptUrl, host);
        int path = scriptUrl.indexOf('/', host);
        if (path < 0 || path >= end) {
            return new UrlRoot(scriptUrl.substring(0, end), "/");
        }
        return new UrlRoot(scriptUrl.substring(0, path),
                scriptUrl.substring(path, scriptUrl.lastIndexOf('/', end - 1) + 1));
    }

    private static int findEndOfPath(String url, int from) {
        int at = from;
        while (at < url.length() && url.charAt(at) != '?' && url.charAt(at) != '#') {
            at++;
        }
        return at;
    }

    String address(String relativePath) {
        Deque<String> segments = new ArrayDeque<>();
        addEach(folder, segments);
        for (String segment : relativePath.split("/")) {
            if (segment.equals("..")) {
                segments.pollLast();
            } else if (!segment.isEmpty() && !segment.equals(".")) {
                segments.addLast(encode(segment));
            }
        }
        return server + "/" + String.join("/", segments);
    }

    private static void addEach(String path, Deque<String> segments) {
        for (String segment : path.split("/")) {
            if (!segment.isEmpty()) {
                segments.addLast(segment);
            }
        }
    }

    private static String encode(String name) {
        StringBuilder written = new StringBuilder();
        for (byte octet : name.getBytes(StandardCharsets.UTF_8)) {
            char letter = (char) (octet & 0xFF);
            if (isKept(letter)) {
                written.append(letter);
            } else {
                written.append('%').append(HEXADECIMAL.charAt(letter >> 4)).append(HEXADECIMAL.charAt(letter & 0xF));
            }
        }
        return written.toString();
    }

    private static boolean isKept(char letter) {
        return letter >= 'a' && letter <= 'z' || letter >= 'A' && letter <= 'Z' || letter >= '0' && letter <= '9'
                || KEPT_IN_NAMES.indexOf(letter) >= 0;
    }
}
