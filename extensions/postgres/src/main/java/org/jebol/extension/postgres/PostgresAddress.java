package org.jebol.extension.postgres;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

record PostgresAddress(String user, String password, String host, int port, String database, TlsMode tls,
                       Optional<List<String>> namedSignIns, Duration connectLimit, Optional<Duration> queryLimit,
                       Optional<String> applicationName, Optional<String> searchPath) {

    private static final String SCHEME = "postgres://";
    private static final String DEFAULT_USER = "postgres";
    private static final String DEFAULT_PASSWORD = "postgres";
    private static final int DEFAULT_PORT = 5432;
    private static final int LARGEST_PORT = 65_535;
    private static final Duration DEFAULT_CONNECT_LIMIT = Duration.ofSeconds(10);
    private static final String SERVER_WANTS_NO_SIGN_IN = "none";
    private static final Pattern NEEDS_NO_QUOTES = Pattern.compile("[A-Za-z0-9_$]+");
    private static final Map<String, String> DRIVERS_NAMES_FOR_SIGN_INS = Map.of(
            "scram", "scram-sha-256", "md5", "md5", "cleartext", "password");
    private static final List<String> EVERY_SIGN_IN = List.of("scram", "md5", "cleartext");
    private static final List<String> SIGN_INS_THAT_HIDE_THE_PASSWORD = List.of("scram", "md5");
    private static final Pattern THIS_MACHINE =
            Pattern.compile("localhost|::1|127(\\.\\d{1,3}){3}", Pattern.CASE_INSENSITIVE);

    static PostgresAddress parse(String url) {
        return from(Parts.split(url));
    }

    static PostgresAddress parse(String url, SignIn signIn) {
        return from(Parts.split(url).signingInWith(signIn));
    }

    static PostgresAddress fromSpec(Optional<String> user, Optional<String> password, String host, int port,
                                    String path, String query) {
        return from(new Parts(user, password, host, port, path.startsWith("/") ? path.substring(1) : path, query));
    }

    private static PostgresAddress from(Parts parts) {
        Map<String, String> options = readOptions(parts.query());
        String user = parts.user().filter(given -> !given.isEmpty()).orElse(DEFAULT_USER);
        String database = Optional.ofNullable(options.get("database"))
                .or(() -> Optional.of(parts.path()).filter(path -> !path.isEmpty()))
                .orElse(user);
        return new PostgresAddress(user, parts.password().orElse(DEFAULT_PASSWORD), parts.host(), parts.port(),
                database, TlsMode.parse(options.getOrDefault("sslmode", "")),
                readSignIns(options.get("auth")),
                readSeconds(options.get("connect-timeout")).orElse(DEFAULT_CONNECT_LIMIT),
                readSeconds(options.get("query-timeout")),
                Optional.ofNullable(options.get("application-name")),
                Optional.ofNullable(options.get("search-path")).flatMap(PostgresAddress::quoteSchemas));
    }

    static String withoutPassword(String url) {
        if (!url.startsWith(SCHEME)) {
            return url;
        }
        int end = findAuthorityEnd(url);
        int at = url.lastIndexOf('@', end - 1);
        int colon = url.indexOf(':', SCHEME.length());
        return at < SCHEME.length() || colon < 0 || colon > at
                ? url
                : url.substring(0, colon) + url.substring(at);
    }

    @Override
    public String toString() {
        return SCHEME + user + "@" + host + ":" + port + "/" + database;
    }

    private static int findAuthorityEnd(String url) {
        for (int at = SCHEME.length(); at < url.length(); at++) {
            if (url.charAt(at) == '/' || url.charAt(at) == '?') {
                return at;
            }
        }
        return url.length();
    }

    private static Map<String, String> readOptions(String query) {
        Map<String, String> options = new HashMap<>();
        for (String option : query.split("&")) {
            int equals = option.indexOf('=');
            if (equals > 0) {
                options.putIfAbsent(option.substring(0, equals).toLowerCase(Locale.ROOT).replace('_', '-'),
                        decode(option.substring(equals + 1)));
            }
        }
        return options;
    }

    private static Optional<Duration> readSeconds(String written) {
        return Optional.ofNullable(written)
                .filter(given -> given.matches("\\d{1,9}"))
                .map(Integer::parseInt)
                .filter(seconds -> seconds > 0)
                .map(Duration::ofSeconds);
    }

    private static Optional<String> quoteSchemas(String listed) {
        String quoted = Arrays.stream(listed.split(",")).map(String::strip).filter(name -> !name.isEmpty())
                .map(name -> NEEDS_NO_QUOTES.matcher(name).matches()
                        ? name
                        : '"' + name.replace("\"", "\"\"") + '"')
                .collect(Collectors.joining(", "));
        return Optional.of(quoted).filter(path -> !path.isEmpty());
    }

    private static Optional<List<String>> readSignIns(String listed) {
        return Optional.ofNullable(listed).filter(given -> !given.isBlank())
                .map(given -> Arrays.stream(given.toLowerCase(Locale.ROOT).split(","))
                        .map(String::strip).filter(DRIVERS_NAMES_FOR_SIGN_INS::containsKey).distinct().toList());
    }

    String signInsAllowed(boolean encrypted) {
        List<String> allowed = namedSignIns.orElse(
                encrypted || isOnThisMachine() ? EVERY_SIGN_IN : SIGN_INS_THAT_HIDE_THE_PASSWORD);
        return Stream.concat(allowed.stream().map(DRIVERS_NAMES_FOR_SIGN_INS::get),
                Stream.of(SERVER_WANTS_NO_SIGN_IN)).collect(Collectors.joining(","));
    }

    private boolean isOnThisMachine() {
        return THIS_MACHINE.matcher(host).matches();
    }

    private static String decode(String written) {
        try {
            return URLDecoder.decode(written.replace("+", "%2B"), StandardCharsets.UTF_8);
        } catch (IllegalArgumentException notAnEscape) {
            return written;
        }
    }

    private record Parts(Optional<String> user, Optional<String> password, String host, int port, String path,
                         String query) {

        static Parts split(String url) {
            if (!url.startsWith(SCHEME)) {
                throw PostgresFailure.cannotConnect("the address is postgres://user:password@host:port/database");
            }
            int end = findAuthorityEnd(url);
            String authority = url.substring(SCHEME.length(), end);
            int question = url.indexOf('?', end);
            String path = url.substring(end, question < 0 ? url.length() : question);
            String query = question < 0 ? "" : url.substring(question + 1);
            int at = authority.lastIndexOf('@');
            String signIn = at < 0 ? "" : authority.substring(0, at);
            int passwordAt = signIn.indexOf(':');
            String server = authority.substring(at + 1);
            int portAt = server.lastIndexOf(':');
            String host = portAt < 0 ? server : server.substring(0, portAt);
            if (host.isEmpty()) {
                throw PostgresFailure.cannotConnect("the address names no host");
            }
            return new Parts(
                    at < 0 ? Optional.empty()
                            : Optional.of(decode(passwordAt < 0 ? signIn : signIn.substring(0, passwordAt))),
                    passwordAt < 0 ? Optional.empty() : Optional.of(decode(signIn.substring(passwordAt + 1))),
                    host,
                    portAt < 0 ? DEFAULT_PORT : readPort(server.substring(portAt + 1)),
                    decode(path.startsWith("/") ? path.substring(1) : path),
                    query);
        }

        Parts signingInWith(SignIn signIn) {
            return new Parts(Optional.of(signIn.user()), Optional.of(signIn.password()), host, port, path, query);
        }

        private static int readPort(String written) {
            if (written.matches("\\d{1,5}")) {
                int port = Integer.parseInt(written);
                if (port > 0 && port <= LARGEST_PORT) {
                    return port;
                }
            }
            throw PostgresFailure.cannotConnect("the port is a number from 1 to 65535");
        }
    }
}
