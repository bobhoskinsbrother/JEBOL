package org.jebol.domain.eval.ports;

import org.jebol.domain.value.UrlValue;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class WebAddress {

    private static final Pattern PASSED_OVER_BY_BROWSERS = Pattern.compile("[\\x00-\\x20\\x7F]+");
    private static final Pattern SCHEME_AND_SERVER = Pattern.compile("(?i)^(https?):[/\\\\]*([^/\\\\?#]*)");
    private static final Pattern WRITTEN_PORT = Pattern.compile(":\\d+$");

    private WebAddress() {
    }

    static UrlValue asTcpAddress(String url) {
        Matcher read = SCHEME_AND_SERVER.matcher(PASSED_OVER_BY_BROWSERS.matcher(url).replaceAll(""));
        if (!read.find()) {
            return UrlValue.of(url);
        }
        String server = read.group(2);
        String host = server.substring(server.lastIndexOf('@') + 1).toLowerCase(Locale.ROOT);
        boolean isSecure = read.group(1).equalsIgnoreCase("https");
        return UrlValue.of("tcp://" + host
                + (WRITTEN_PORT.matcher(host).find() ? "" : isSecure ? ":443" : ":80"));
    }
}
