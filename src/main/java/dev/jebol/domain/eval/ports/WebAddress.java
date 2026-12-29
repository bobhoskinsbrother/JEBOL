package dev.jebol.domain.eval.ports;

import dev.jebol.domain.value.UrlValue;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class WebAddress {

    private static final char DELETE = 0x7F;
    private static final Pattern SCHEME_AND_SERVER = Pattern.compile("(?i)^(https?|wss?):[/\\\\]*([^/\\\\?#]*)");
    private static final Pattern WRITTEN_PORT = Pattern.compile(":\\d+$");

    private WebAddress() {
    }

    static UrlValue asTcpAddress(String url) {
        Matcher read = SCHEME_AND_SERVER.matcher(removeCharactersBrowsersPassOver(url));
        if (!read.find()) {
            return UrlValue.of(url);
        }
        String server = read.group(2);
        String host = server.substring(server.lastIndexOf('@') + 1).toLowerCase(Locale.ROOT);
        boolean isSecure = read.group(1).equalsIgnoreCase("https") || read.group(1).equalsIgnoreCase("wss");
        return UrlValue.of("tcp://" + host
                + (WRITTEN_PORT.matcher(host).find() ? "" : isSecure ? ":443" : ":80"));
    }

    private static String removeCharactersBrowsersPassOver(String url) {
        StringBuilder kept = new StringBuilder(url.length());
        for (int at = 0; at < url.length(); at++) {
            char letter = url.charAt(at);
            if (letter > ' ' && letter != DELETE) {
                kept.append(letter);
            }
        }
        return kept.toString();
    }
}
