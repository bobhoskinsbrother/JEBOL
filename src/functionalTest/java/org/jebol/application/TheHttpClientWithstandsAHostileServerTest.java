package org.jebol.application;

import org.jebol.domain.host.HostService;
import org.jebol.domain.host.OutputPort;
import org.jebol.tcp.ACannedPeer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.zip.GZIPOutputStream;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(120)
class TheHttpClientWithstandsAHostileServerTest {

    private static final int REDIRECTS_ALLOWED = 10;

    private final ACannedPeer peer = new ACannedPeer();
    private final Interpreter interpreter = Interpreter.createOn(
            AnInterpreter.standardPorts().withNetwork(peer),
            OutputPort.discard(),
            Bounds.standard()
                    .withTimeLimit(Duration.ofSeconds(60))
                    .grant(HostService.NETWORK)
                    .grant(HostService.CLOCK));

    private String run(String source) {
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    private String errorFrom(String source) {
        return run("select try [" + source + "] 'arg1");
    }

    private static String page(String headers, String body) {
        return "HTTP/1.1 200 OK\r\n" + headers + "Content-Length: " + body.length() + "\r\n\r\n" + body;
    }

    private static String redirectTo(String address) {
        return "HTTP/1.1 302 Found\r\nLocation: " + address
                + "\r\nContent-Length: 0\r\nConnection: close\r\n\r\n";
    }

    private String request(int number) {
        return peer.whatItWasSent().get(number - 1);
    }

    @Nested
    @DisplayName("a reply is read only so far")
    class AReplyIsReadOnlySoFar {

        private static final String TOO_LONG = "longer than max-content";

        private void takeNoMoreThan(int bytes) {
            run("system/schemes/http/spec/max-content: " + bytes);
        }

        @Test
        @DisplayName("a header of more than max-header bytes is refused, whether or not it ever ends")
        void refusesALongHeader() {
            peer.willReply("HTTP/1.1 200 OK\r\nX-Long: " + "a".repeat(40_000)).willReply("a".repeat(40_000));
            assertThat(errorFrom("read http://long.example/")).contains("longer than max-header");

            peer.willReply(page("X-Long: " + "a".repeat(70_000) + "\r\n", "fine"));
            assertThat(errorFrom("read http://whole.example/")).contains("longer than max-header");
        }

        @Test
        @DisplayName("a header just under max-header bytes is read")
        void readsAHeaderJustUnderTheLimit() {
            peer.willReply(page("X-Long: " + "a".repeat(65_000) + "\r\n", "fine"));

            assertThat(run("to string! read http://under.example/")).contains("fine");
        }

        @Test
        @DisplayName("a body declared longer than max-content is refused before it arrives")
        void refusesADeclaredLength() {
            takeNoMoreThan(1000);
            peer.willReply("HTTP/1.1 200 OK\r\nContent-Length: 1001\r\n\r\nstart");

            assertThat(errorFrom("read http://declared.example/")).contains(TOO_LONG);
        }

        @Test
        @DisplayName("a body of max-content bytes exactly is read")
        void readsABodyOfExactlyTheLimit() {
            takeNoMoreThan(1000);
            peer.willReply(page("", "a".repeat(1000)));

            assertThat(run("length? read/binary http://exact.example/")).isEqualTo("1000");
        }

        @Test
        @DisplayName("a body that declares no length is refused once it passes max-content")
        void refusesAnEndlessBody() {
            takeNoMoreThan(1000);
            peer.willReply("HTTP/1.1 200 OK\r\n\r\n").willReply("a".repeat(600)).willReply("a".repeat(600));

            assertThat(errorFrom("read http://endless.example/")).contains(TOO_LONG);
        }

        @Test
        @DisplayName("chunks are counted together, and one that declares too much is refused before it arrives")
        void refusesTooManyChunks() {
            takeNoMoreThan(1000);
            String chunk = "258\r\n" + "a".repeat(600) + "\r\n";
            peer.willReply("HTTP/1.1 200 OK\r\nTransfer-Encoding: chunked\r\n\r\n").willReply(chunk).willReply(chunk);
            assertThat(errorFrom("read http://chunks.example/")).contains(TOO_LONG);

            peer.willReply("HTTP/1.1 200 OK\r\nTransfer-Encoding: chunked\r\n\r\n7FFFFFFF\r\nabc");
            assertThat(errorFrom("read http://chunk.example/")).contains(TOO_LONG);
        }

        @ParameterizedTest(name = "a size of <{0}>")
        @ValueSource(strings = {"FFFFFFFFFFFFFFFF", "FFFFFFFFFFFFFFFFF", "-5", "zz", ""})
        @DisplayName("a chunk whose size is not a size is refused")
        void refusesAChunkOfNoSize(String size) {
            peer.willReply("HTTP/1.1 200 OK\r\nTransfer-Encoding: chunked\r\n\r\n" + size + "\r\nabc\r\n0\r\n\r\n");

            assertThat(errorFrom("read http://size.example/")).containsAnyOf("Invalid chunk", TOO_LONG);
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"-5", "five", "5.5", "99999999999999999999"})
        @DisplayName("a length that is not a number of bytes is refused")
        void refusesALengthThatIsNone(String length) {
            peer.willReply("HTTP/1.1 200 OK\r\nContent-Length: " + length + "\r\n\r\nabcde");

            assertThat(errorFrom("read http://length.example/")).containsAnyOf("Invalid Content-Length", TOO_LONG);
        }

        @Test
        @DisplayName("two lengths that differ are refused, and the same one twice is taken")
        void refusesTwoLengths() {
            peer.willReply("HTTP/1.1 200 OK\r\nContent-Length: 5\r\nContent-Length: 3\r\n\r\nabcde");
            assertThat(errorFrom("read http://lengths.example/")).contains("Invalid Content-Length");

            peer.willReply("HTTP/1.1 200 OK\r\nContent-Length: 5\r\nContent-Length: 5\r\n\r\nabcde");
            assertThat(run("to string! read http://lengths.example/")).contains("abcde");
        }

        @Test
        @DisplayName("a compressed body that unpacks to more than max-content is refused")
        void refusesABodyThatUnpacksTooFar() throws IOException {
            takeNoMoreThan(1000);
            peer.willReply(page("Content-Encoding: gzip\r\n", gzip("a".repeat(100_000))));
            assertThat(errorFrom("read http://bomb.example/")).contains(TOO_LONG);

            peer.willReply(page("Content-Encoding: gzip\r\n", gzip("a".repeat(1000))));
            assertThat(run("length? read http://exact.example/")).isEqualTo("1000");
        }

        private static String gzip(String text) throws IOException {
            ByteArrayOutputStream packed = new ByteArrayOutputStream();
            try (GZIPOutputStream packing = new GZIPOutputStream(packed)) {
                packing.write(text.getBytes(StandardCharsets.ISO_8859_1));
            }
            return new String(packed.toByteArray(), StandardCharsets.ISO_8859_1);
        }

        @Test
        @DisplayName("a reply that is not http is a protocol error")
        void refusesWhatIsNotHttp() {
            peer.willReply("garbage\r\nA: b\r\n\r\nabc");

            assertThat(errorFrom("read http://garbage.example/")).contains("Not an HTTP reply");
        }
    }

    @Nested
    @DisplayName("interim replies")
    class InterimReplies {

        private static final String CONTINUE = "HTTP/1.1 100 Continue\r\n\r\n";

        @Test
        @DisplayName("one that arrives with the reply it goes before is passed over")
        void passesOverOne() {
            peer.willReply(CONTINUE + page("", "fine"));

            assertThat(run("to string! read http://interim.example/")).contains("fine");
        }

        @Test
        @DisplayName("a server that sends nothing else is refused")
        void refusesNothingElse() {
            peer.willReply(CONTINUE.repeat(50));

            assertThat(errorFrom("read http://interim.example/")).contains("Too many interim replies");
        }
    }

    @Nested
    @DisplayName("chunks may be cut anywhere")
    class ChunksMayBeCutAnywhere {

        @Test
        @DisplayName("a chunked body that arrives one byte at a time is the body")
        void readsAByteAtATime() {
            peer.willReply("HTTP/1.1 200 OK\r\nTransfer-Encoding: chunked\r\n\r\n");
            "5\r\nhello\r\n6\r\n world\r\n0\r\nX-After: yes\r\n\r\n".chars()
                    .forEach(letter -> peer.willReply(String.valueOf((char) letter)));

            assertThat(run("to string! read http://drip.example/")).contains("hello world");
        }
    }

    @Nested
    @DisplayName("a redirect")
    class ARedirect {

        @Test
        @DisplayName("a server that always redirects is asked no more often than http-redirects allows")
        void stopsALoop() {
            for (int time = 0; time < 5 * REDIRECTS_ALLOWED; time++) {
                peer.willReply(redirectTo("http://again.example/"));
            }

            assertThat(errorFrom("system/options/http-redirects: " + REDIRECTS_ALLOWED
                    + " read http://again.example/")).contains("Too many redirections");
            assertThat(peer.whatItWasSent()).hasSize(REDIRECTS_ALLOWED + 1);
        }

        @Test
        @DisplayName("to another host is not sent what the script gave the first one")
        void leavesCredentialsBehind() {
            peer.willReply(redirectTo("http://other.example/")).willReply(page("", "fine"));

            assertThat(run("""
                    to string! write http://first.example/ [
                        GET [Authorization: "Bearer SECRET" X-Api-Key: "KEY" Cookie: "s=1" Accept-Language: "mi"]
                    ]""")).contains("fine");
            assertThat(request(1)).contains("Authorization: Bearer SECRET", "X-Api-Key: KEY", "Cookie: s=1");
            assertThat(request(2)).contains("Host: other.example\r\n", "Accept-Language: mi")
                    .doesNotContain("SECRET", "KEY", "s=1");
        }

        @ParameterizedTest(name = "from {0} to {1}")
        @CsvSource({
                "http://one.example/, http://one.example:8080/",
                "http://one.example/, http://sub.one.example/"})
        @DisplayName("to another port or a name under the first is to another server")
        void countsAPortAndASubdomainAsAnother(String from, String to) {
            peer.willReply(redirectTo(to)).willReply(page("", "fine"));

            run("write " + from + " [GET [Authorization: {Bearer SECRET}]]");

            assertThat(peer.whatItWasSent()).hasSize(2);
            assertThat(request(2)).doesNotContain("SECRET");
        }

        @Test
        @DisplayName("to the same server keeps what the script gave it")
        void keepsCredentialsAtTheSameServer() {
            peer.willReply(redirectTo("http://one.example/two")).willReply(page("", "fine"));

            run("write http://one.example/ [GET [Authorization: {Bearer SECRET}]]");

            assertThat(request(2)).startsWith("GET /two HTTP/1.1").contains("Bearer SECRET");
        }

        @Test
        @DisplayName("over a connection kept open is answered by its own reply, not by what was left of the first")
        void readsTheSecondReplyOnTheSameConnection() {
            peer.willReply("HTTP/1.1 302 Found\r\nLocation: /two\r\nContent-Length: 5\r\n"
                            + "Connection: keep-alive\r\n\r\nmovedHTTP/1.1 200 OK\r\nContent-Length: 4\r\n\r\nevil")
                    .willReply(page("", "fine"));

            assertThat(run("to string! read http://one.example/")).contains("fine");
            assertThat(request(2)).startsWith("GET /two HTTP/1.1");
        }

        @Test
        @DisplayName("names the port in the Host it asks")
        void namesThePort() {
            peer.willReply(redirectTo("http://one.example:8080/two")).willReply(page("", "fine"));

            run("read http://one.example/");

            assertThat(request(2)).contains("Host: one.example:8080\r\n");
        }

        @Test
        @DisplayName("the body of a page cannot redirect, for its lines are no header")
        void readsNoHeaderOutOfTheBody() {
            peer.willReply("HTTP/1.1 302 Found\r\nContent-Length: 35\r\n\r\nLocation: http://other.example/\r\n\r\n");

            run("try [read http://body.example/]");

            assertThat(peer.whatItWasSent()).hasSize(1);
        }
    }

    @Nested
    @DisplayName("a line break adds nothing to a request")
    class ALineBreakAddsNothing {

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {
                "[X-A: {v^M^/Injected: yes}]",
                "[X-A: {v^/Injected: yes}]",
                "[X-A: {v^MInjected: yes}]",
                "[X-A: {v^@}]",
                "[X=A: {v}]"})
        @DisplayName("in a header's value it is refused, as is a name that is no header's, and nothing is sent")
        void refusesOneInAHeader(String headers) {
            peer.willReply(page("", "fine"));

            assertThat(errorFrom("write http://header.example/ reduce ['GET " + headers + "]"))
                    .contains("Invalid header");
            assertThat(peer.whatItWasSent()).isEmpty();
        }

        @Test
        @DisplayName("cannot be in the method, which has to be one word of a method's letters, and nothing is sent")
        void refusesWhatIsNoMethod() {
            peer.willReply(page("", "fine"));

            assertThat(run("error? try [to word! {GET / HTTP/1.1^M^/Injected:}]")).isEqualTo("#(true)");
            assertThat(errorFrom("write http://method.example/ [GET=1]")).contains("Invalid method");
            assertThat(peer.whatItWasSent()).isEmpty();
        }

        @Test
        @DisplayName("in the address it is escaped")
        void escapesOneInTheAddress() {
            peer.willReply(page("", "fine"));

            run("read to url! {http://path.example/a^M^/Injected: yes?q=^M^/Injected: yes}");

            assertThat(request(1).lines()).noneMatch(line -> line.startsWith("Injected"));
        }
    }

    @Nested
    @DisplayName("a cookie goes only where it belongs")
    class ACookieGoesOnlyWhereItBelongs {

        private void setAt(String address, String... cookies) {
            StringBuilder headers = new StringBuilder();
            for (String cookie : cookies) {
                headers.append("Set-Cookie: ").append(cookie).append("\r\n");
            }
            peer.willReply(page(headers.toString(), "fine"));
            run("read " + address);
        }

        private String cookiesSentTo(String address) {
            peer.willReply(page("", "fine"));
            run("read " + address);
            return request(peer.whatItWasSent().size()).lines()
                    .filter(line -> line.startsWith("Cookie: "))
                    .map(line -> line.substring("Cookie: ".length()))
                    .findFirst().orElse("none");
        }

        @Test
        @DisplayName("every Set-Cookie header of a reply is kept")
        void keepsEachOfTwo() {
            setAt("http://two.example/", "a=1", "b=2");

            assertThat(cookiesSentTo("http://two.example/")).isEqualTo("a=1; b=2");
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"s=1; Secure", "s=1; secure", "s=1;Secure", "s=1; Domain=here_.example; Secure"})
        @DisplayName("one marked Secure and set over http is not kept")
        void doesNotKeepASecureOneSetInTheClear(String cookie) {
            setAt("http://here.example/", cookie);

            assertThat(cookiesSentTo("http://here.example/")).isEqualTo("none");
        }

        @Test
        @DisplayName("one marked Secure is sent over https alone")
        void sendsASecureOneOverHttpsAlone() {
            run("set-cookies/secure {here.example} {s=1; Secure}");

            assertThat(cookiesSentTo("http://here.example/")).isEqualTo("none");
            assertThat(run("get-cookies/secure {here.example} {/}")).contains("s=1");
        }

        @ParameterizedTest(name = "{0}: {1}")
        @CsvSource({
                "/private, s=1",
                "/private/, s=1",
                "/private/page, s=1",
                "/, none",
                "/privately, none",
                "/other/private, none"})
        @DisplayName("one with a Path is sent under that path alone")
        void followsThePath(String path, String sent) {
            setAt("http://path.example/", "s=1; Path=/private");

            assertThat(cookiesSentTo("http://path.example" + path)).isEqualTo(sent);
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"bank.example", ".bank.example", "example", ".example", "evil.shop.example", "op.example"})
        @DisplayName("one for a Domain its server is not in is not kept")
        void refusesAnothersDomain(String domain) {
            setAt("http://shop.example/", "s=evil; Domain=" + domain);

            assertThat(cookiesSentTo("http://shop.example/")).isEqualTo("none");
            assertThat(cookiesSentTo("http://bank.example/")).isEqualTo("none");
            assertThat(cookiesSentTo("http://evil.shop.example/")).isEqualTo("none");
        }

        @Test
        @DisplayName("one for its own domain goes to that domain and the names under it")
        void takesItsOwnDomain() {
            setAt("http://www.shop1.example/", "s=1; Domain=shop1.example");

            assertThat(cookiesSentTo("http://shop1.example/")).isEqualTo("s=1");
            assertThat(cookiesSentTo("http://api.shop1.example/")).isEqualTo("s=1");
            assertThat(cookiesSentTo("http://other.example/")).isEqualTo("none");
        }

        @Test
        @DisplayName("one without a Domain goes to its own host alone")
        void staysAtItsHost() {
            setAt("http://shop.example/", "s=1");

            assertThat(cookiesSentTo("http://shop.example/any/page")).isEqualTo("s=1");
            assertThat(cookiesSentTo("http://www.shop.example/")).isEqualTo("none");
        }

        @ParameterizedTest(name = "{0}")
        @ValueSource(strings = {"s=; Max-Age=0", "s=; Max-Age=-1", "s=; Expires=Thu, 01 Jan 1970 00:00:00 GMT"})
        @DisplayName("one its server ends is gone")
        void forgetsWhatHasEnded(String ending) {
            setAt("http://end.example/", "s=1");
            setAt("http://end.example/", ending);

            assertThat(cookiesSentTo("http://end.example/")).isEqualTo("none");
        }

        @Test
        @DisplayName("a page's text cannot set one")
        void readsNoneOutOfTheBody() {
            peer.willReply(page("", "text\r\nSet-Cookie: s=evil\r\n"));
            run("read http://body.example/");

            assertThat(cookiesSentTo("http://body.example/")).isEqualTo("none");
        }

        @Test
        @DisplayName("none follows a redirect to another host, and that host's own are sent")
        void doesNotFollowARedirect() {
            setAt("http://first.example/", "f=1");
            setAt("http://other.example/", "o=2");
            peer.willReply(redirectTo("http://other.example/")).willReply(page("", "fine"));

            run("read http://first.example/");

            assertThat(request(3)).contains("Cookie: f=1\r\n");
            assertThat(request(4)).contains("Cookie: o=2\r\n").doesNotContain("f=1");
        }
    }
}
