package org.jebol.extension.vault;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class StandInVault implements AutoCloseable {

    public static final String ROLE_ID = "59d6d1ca-47bb-4e7e-a40b-8be3bc5a0ba8";

    public static final String SECRET_ID = "84896a0c-1347-aa90-a4f6-aca8b7558780";

    private static final String REFUSED = """
            {"errors":["permission denied"]}""";

    public record Asked(String method, String path, Map<String, String> headers, String body) {
    }

    public record IssuedLogin(String user, String password) {
    }

    private record Reply(int status, String json) {
    }

    private static final class Lease {

        private final String holder;
        private final long lasts;
        private final long latestEnd;
        private final boolean renewable;
        private final Runnable revoke;
        private long ends;

        private Lease(String holder, long now, Duration lasts, Duration longest, boolean renewable, Runnable revoke) {
            this.holder = holder;
            this.lasts = lasts.toSeconds();
            this.latestEnd = now + longest.toSeconds();
            this.renewable = renewable;
            this.revoke = revoke;
            this.ends = Math.min(now + this.lasts, latestEnd);
        }

        private boolean isNeverEnding() {
            return lasts == 0;
        }

        private boolean isOver(long now) {
            return !isNeverEnding() && now >= ends;
        }

        private long remaining(long now) {
            return isNeverEnding() ? 0 : ends - now;
        }

        private void renew(long now) {
            ends = Math.min(now + lasts, latestEnd);
        }
    }

    private final HttpServer server;
    private final List<Asked> asked = new ArrayList<>();
    private final Map<String, Lease> tokens = new HashMap<>();
    private final Map<String, Lease> leases = new HashMap<>();
    private final Map<String, List<String>> secrets = new HashMap<>();
    private final Map<String, Reply> canned = new HashMap<>();
    private String appRoleMount = "approle";
    private Duration appRoleLasts = Duration.ofMinutes(20);
    private Duration appRoleLongest = Duration.ofDays(30);
    private Duration loginLasts = Duration.ofHours(1);
    private Duration loginLongest = Duration.ofDays(1);
    private Function<Integer, IssuedLogin> issue = number -> new IssuedLogin("v-shop-" + number, "p@ss:w/rd%40-" + number);
    private Consumer<IssuedLogin> revoke = login -> {
    };
    private String location = "";
    private long now;
    private int issued;

    public StandInVault() {
        try {
            server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        } catch (IOException unopened) {
            throw new UncheckedIOException(unopened);
        }
        server.createContext("/", this::answer);
        server.start();
    }

    public String address() {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    public synchronized String makeToken(Duration lasts, Duration longest, boolean renewable) {
        return addToken(lasts, longest, renewable);
    }

    public synchronized void letAppRoleTokensLast(Duration lasts, Duration longest) {
        appRoleLasts = lasts;
        appRoleLongest = longest;
    }

    public synchronized void mountAppRoleAt(String mount) {
        appRoleMount = mount;
    }

    public synchronized void letLoginsLast(Duration lasts, Duration longest) {
        loginLasts = lasts;
        loginLongest = longest;
    }

    public synchronized void issueLoginsWith(Function<Integer, IssuedLogin> issuing, Consumer<IssuedLogin> revoking) {
        issue = issuing;
        revoke = revoking;
    }

    public synchronized void keepSecret(String mountAndPath, String... versionsAsJson) {
        secrets.put(mountAndPath, List.of(versionsAsJson));
    }

    public synchronized void replyTo(String path, int status, String body) {
        canned.put(path, new Reply(status, body));
    }

    public synchronized void redirectTo(String path, String elsewhere) {
        canned.put(path, new Reply(307, ""));
        location = elsewhere;
    }

    public synchronized void replyAsUsualTo(String path) {
        canned.remove(path);
    }

    public synchronized void passTime(Duration passing) {
        now += passing.toSeconds();
        tokens.values().removeIf(token -> token.isOver(now));
        List<Lease> over = leases.values().stream()
                .filter(lease -> lease.isOver(now) || !tokens.containsKey(lease.holder)).toList();
        leases.values().removeAll(over);
        over.forEach(lease -> lease.revoke.run());
    }

    public synchronized List<Asked> asked() {
        return List.copyOf(asked);
    }

    public synchronized List<String> askedFor() {
        return asked.stream().map(each -> each.method() + " " + each.path()).toList();
    }

    public synchronized void forgetWhatWasAsked() {
        asked.clear();
    }

    @Override
    public void close() {
        server.stop(0);
    }

    private String addToken(Duration lasts, Duration longest, boolean renewable) {
        String token = "hvs.token-" + (tokens.size() + asked.size() + 1);
        tokens.put(token, new Lease(token, now, lasts, longest, renewable, () -> {
        }));
        return token;
    }

    private void answer(HttpExchange exchange) throws IOException {
        try (exchange) {
            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            Map<String, String> headers = new HashMap<>();
            exchange.getRequestHeaders().forEach((name, values) -> headers.put(name.toLowerCase(), values.getFirst()));
            Asked request = new Asked(exchange.getRequestMethod(), exchange.getRequestURI().toString(), headers, body);
            Reply reply = replyTo(request);
            byte[] octets = reply.json().getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            if (reply.status() == 307) {
                exchange.getResponseHeaders().add("Location", location);
            }
            exchange.sendResponseHeaders(reply.status(), octets.length == 0 ? -1 : octets.length);
            if (octets.length > 0) {
                exchange.getResponseBody().write(octets);
            }
        }
    }

    private synchronized Reply replyTo(Asked request) {
        asked.add(request);
        String path = request.path().substring("/v1/".length());
        Reply prepared = canned.get(path);
        if (prepared != null) {
            return prepared;
        }
        if (path.equals("auth/" + appRoleMount + "/login")) {
            return signIn(request);
        }
        Lease token = tokens.get(request.headers().getOrDefault("x-vault-token", ""));
        if (token == null) {
            return new Reply(403, REFUSED);
        }
        return switch (request.method() + " " + path.split("/")[0]) {
            case "GET auth" -> new Reply(200, """
                    {"data":{"ttl":%d,"renewable":%b}}""".formatted(token.remaining(now), token.renewable));
            case "POST auth" -> renewToken(token);
            case "POST sys" -> renewLease(request.body());
            case "GET database", "GET shop-database" -> leaseLogin(path, token);
            case "GET secret", "GET kv" -> readSecret(path);
            default -> new Reply(404, """
                    {"errors":[]}""");
        };
    }

    private Reply signIn(Asked request) {
        if (!find("role_id", request.body()).equals(ROLE_ID) || !find("secret_id", request.body()).equals(SECRET_ID)) {
            return new Reply(400, """
                    {"errors":["invalid role or secret ID"]}""");
        }
        return new Reply(200, describe(addToken(appRoleLasts, appRoleLongest, true)));
    }

    private Reply renewToken(Lease token) {
        if (!token.renewable) {
            return new Reply(400, """
                    {"errors":["lease is not renewable"]}""");
        }
        token.renew(now);
        return new Reply(200, describe(token.holder));
    }

    private String describe(String token) {
        Lease lease = tokens.get(token);
        return """
                {"auth":{"client_token":"%s","lease_duration":%d,"renewable":%b}}"""
                .formatted(token, lease.remaining(now), lease.renewable);
    }

    private Reply leaseLogin(String path, Lease token) {
        String role = path.substring(path.lastIndexOf('/') + 1);
        if (!role.equals("shop-app")) {
            return new Reply(400, """
                    {"errors":["unknown role: %s"]}""".formatted(role));
        }
        IssuedLogin login = issue.apply(++issued);
        String id = path + "/" + issued;
        Lease lease = new Lease(token.holder, now, loginLasts, loginLongest, true, () -> revoke.accept(login));
        leases.put(id, lease);
        return new Reply(200, """
                {"lease_id":"%s","renewable":true,"lease_duration":%d,"data":{"username":"%s","password":"%s"}}"""
                .formatted(id, lease.remaining(now), login.user(), login.password()));
    }

    private Reply renewLease(String body) {
        String id = find("lease_id", body);
        Lease lease = leases.get(id);
        if (lease == null) {
            return new Reply(400, """
                    {"errors":["lease not found"]}""");
        }
        lease.renew(now);
        return new Reply(200, """
                {"lease_id":"%s","renewable":true,"lease_duration":%d}""".formatted(id, lease.remaining(now)));
    }

    private Reply readSecret(String asked) {
        String path = asked.split("[?]")[0];
        List<String> versions = Optional.ofNullable(secrets.get(path.replaceFirst("/data/", "/"))).orElse(List.of());
        int wanted = asked.contains("?version=")
                ? Integer.parseInt(asked.substring(asked.indexOf('=') + 1))
                : versions.size();
        if (wanted < 1 || wanted > versions.size()) {
            return new Reply(404, """
                    {"errors":[]}""");
        }
        String data = versions.get(wanted - 1);
        return new Reply(data.equals("null") ? 404 : 200, """
                {"data":{"data":%s,"metadata":{"version":%d,"destroyed":false}}}""".formatted(data, wanted));
    }

    private static String find(String key, String json) {
        Matcher found = Pattern.compile("\"" + key + "\"\\s*:\\s*\"([^\"]*)\"").matcher(json);
        return found.find() ? found.group(1) : "";
    }
}
