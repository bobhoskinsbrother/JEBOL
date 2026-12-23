package org.jebol.application;

import org.jebol.adapter.host.FileSystemPort;
import org.jebol.adapter.host.JavaCertificateAuthority;
import org.jebol.domain.host.HostService;
import org.jebol.domain.host.OutputPort;
import org.jebol.tcp.ACannedPeer;
import org.jebol.testing.RunsOn;
import org.jebol.testing.TestTarget;
import org.jebol.tls.TestCertificates;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(120)
class TheMailClientsWithstandAHostileServerTest {

    private static final String SENT = "\"sent\"";
    private static final String NO_ENCRYPTION = "no encryption";
    private static final String GREETING = "220 mail.example\r\n";
    private static final String OK = "250 ok\r\n";
    private static final String SIGN_IN_OFFERED = "250-mail.example\r\n250 AUTH PLAIN LOGIN\r\n";
    private static final String GO_AHEAD = "354 go ahead\r\n";

    private final ACannedPeer peer = new ACannedPeer();
    private final Interpreter interpreter = Interpreter.createOn(
            AnInterpreter.standardPorts().withNetwork(peer).withCertificateAuthority(new JavaCertificateAuthority(
                    new TestCertificates().trustOnly("test-root"), Clock.systemUTC())),
            OutputPort.discard(),
            Bounds.standard()
                    .withTimeLimit(Duration.ofSeconds(60))
                    .grant(HostService.NETWORK)
                    .grant(HostService.CERTIFICATES)
                    .grant(HostService.CLOCK));

    private String run(String source) {
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    private String writeMail(String settings, String from, String to, String message) {
        return run(String.format("""
                outcome: try [
                    write compose [scheme: 'smtp host: "mail.example" timeout: 5 %s] compose [
                        from: (%s)
                        to: (%s)
                        message: (%s)
                    ]
                    {sent}
                ]
                either error? outcome [form outcome/arg1] [outcome]""", settings, from, to, message));
    }

    private String mailing(String message) {
        peer.willReply(GREETING).willReply(OK).willReply(OK).willReply(OK).willReply(GO_AHEAD).willReply(OK);
        return writeMail("ehlo: {me.example}", "ann@a.example", "bob@b.example", message);
    }

    private String everythingSent() {
        return String.join("", peer.whatItWasSent());
    }

    @Nested
    @DisplayName("SMTP sends what it was given, and nothing in it is taken for a command")
    class Sending {

        @Test
        @DisplayName("a mail goes to a server that wants no sign-in, and is reported as sent")
        void sendsWithoutSignIn() {
            assertThat(mailing("{Subject: hi^/^/hello}")).isEqualTo(SENT);
            assertThat(everythingSent()).isEqualTo("EHLO me.example\r\nMAIL FROM: <ann@a.example>\r\n"
                    + "RCPT TO: <bob@b.example>\r\nDATA\r\nSubject: hi\r\n\r\nhello\r\n.\r\nQUIT\r\n");
        }

        @ParameterizedTest
        @ValueSource(strings = {
                "{.^/MAIL FROM: <evil@x.example>}",
                "{^/.^/MAIL FROM: <evil@x.example>}",
                "{^M^/.^M^/MAIL FROM: <evil@x.example>}",
                "{^M.^MMAIL FROM: <evil@x.example>}",
        })
        @DisplayName("a line of one dot does not end the message, whatever ends the lines")
        void doublesLeadingDots(String message) {
            assertThat(mailing(message)).isEqualTo(SENT);
            assertThat(everythingSent())
                    .contains("..\r\nMAIL FROM: <evil@x.example>\r\n.\r\nQUIT\r\n")
                    .doesNotContain("\n.\r\nMAIL");
            assertThat(everythingSent().replace("\r\n", "")).doesNotContain("\r").doesNotContain("\n");
        }

        @Test
        @DisplayName("a message longer than one write arrives whole, and the script's own string is not changed")
        void sendsLongMessageWhole() {
            String source = "body: append/dup copy {} {.line^/} 9000 kept: copy body ";

            assertThat(run(source + "none")).isEqualTo("_");
            assertThat(mailing("body")).isEqualTo(SENT);
            assertThat(everythingSent()).contains("DATA\r\n" + "..line\r\n".repeat(9000) + ".\r\nQUIT\r\n");
            assertThat(run("equal? body kept")).isEqualTo("#(true)");
        }

        @ParameterizedTest
        @ValueSource(strings = {
                "as email! {a@b.example>^M^/DATA}",
                "as email! {a@b.example^/DATA}",
                "as email! {a@b.example> SIZE=1}",
        })
        @DisplayName("an address with a line break or an angle bracket is refused before anything is sent")
        void refusesAddressWithCommand(String address) {
            assertThat(writeMail("ehlo: {me}", address, "bob@b.example", "{hi}")).contains("address");
            assertThat(writeMail("ehlo: {me}", "ann@a.example", address, "{hi}")).contains("address");
            assertThat(everythingSent()).isEmpty();
        }

        @Test
        @DisplayName("and so is a line break in the name it greets with")
        void refusesNameWithCommand() {
            assertThat(writeMail("ehlo: {me^M^/DATA}", "ann@a.example", "bob@b.example", "{hi}")).contains("ehlo");
            assertThat(everythingSent()).isEmpty();
        }

        @Test
        @DisplayName("without a name to greet with it asks no other site for one")
        void asksNobodyForItsName() {
            peer.willReply(GREETING).willReply(OK).willReply(OK).willReply(OK).willReply(GO_AHEAD).willReply(OK);

            assertThat(writeMail("", "ann@a.example", "bob@b.example", "{hi}")).isEqualTo(SENT);
            assertThat(peer.namesLookedUp()).containsExactly("mail.example");
            assertThat(everythingSent()).startsWith("EHLO [127.0.0.1]\r\n");
        }

        @Test
        @DisplayName("a server that refuses the sender is reported as that, and not as a timeout")
        void reportsRefusal() {
            peer.willReply(GREETING).willReply(OK).willReply("550 go away\r\n");

            assertThat(writeMail("ehlo: {me}", "ann@a.example", "bob@b.example", "{hi}"))
                    .isEqualTo("\"FROM address rejected by server\"");
        }

        @Test
        @DisplayName("and so is one that closes the connection")
        void reportsClosing() {
            peer.willReply(GREETING).closingOnceAllIsSaid();

            assertThat(writeMail("ehlo: {me}", "ann@a.example", "bob@b.example", "{hi}")).contains("closed");
        }
    }

    @Nested
    @DisplayName("SMTP never sends a password in the clear unless it is told to")
    class SmtpPasswords {

        private static final String SIGN_IN = "ehlo: {me} user: {ann} pass: {secret} ";
        private static final String AS_PLAIN = "AUTH PLAIN YW5uAGFubgBzZWNyZXQ=\r\n";

        private void acceptMail() {
            peer.willReply("235 ok\r\n").willReply(OK).willReply(OK).willReply(GO_AHEAD).willReply(OK);
        }

        @Test
        @DisplayName("a server that offers no STARTTLS is not given it, and no mail is sent")
        void refusesClearPassword() {
            peer.willReply(GREETING).willReply(SIGN_IN_OFFERED);

            assertThat(writeMail(SIGN_IN, "ann@a.example", "bob@b.example", "{hi}")).contains(NO_ENCRYPTION);
            assertThat(everythingSent()).isEqualTo("EHLO me\r\n");
        }

        @Test
        @DisplayName("SMTPS begins with TLS on every port, not on 465 alone")
        void encryptsFromTheStart() {
            run("""
                    try [
                        write [scheme: 'smtps host: "mail.example" port: 2465 timeout: 2 user: "ann" pass: "secret"] [
                            from: ann@a.example to: bob@b.example message: "hi"
                        ]
                    ]""");

            assertThat(everythingSent()).startsWith("\u0016\u0003").doesNotContain("EHLO");
        }

        @Test
        @DisplayName("STARTTLS is found in a reply that comes in pieces")
        void waitsForWholeReply() {
            peer.willReply(GREETING).willReply("250-mail.example\r\n250-AUTH PL").willReply("AIN\r\n250 STARTTLS\r\n");

            writeMail(SIGN_IN, "ann@a.example", "bob@b.example", "{hi}");

            assertThat(everythingSent()).isEqualTo("EHLO me\r\nSTARTTLS\r\n");
        }

        @Test
        @DisplayName("CLEAR-TEXT in the port's spec allows it")
        void allowsWhenTold() {
            peer.willReply(GREETING).willReply(SIGN_IN_OFFERED);
            acceptMail();

            assertThat(writeMail(SIGN_IN + "clear-text: true", "ann@a.example", "bob@b.example", "{hi}"))
                    .isEqualTo(SENT);
            assertThat(everythingSent()).contains(AS_PLAIN);
        }

        @ParameterizedTest
        @ValueSource(strings = {"localhost", "127.0.0.1"})
        @DisplayName("and a server on this machine is given it")
        void allowsThisMachine(String host) {
            peer.willReply(GREETING).willReply(SIGN_IN_OFFERED);
            acceptMail();

            assertThat(writeMail(SIGN_IN + "host: {" + host + "}", "ann@a.example", "bob@b.example", "{hi}"))
                    .isEqualTo(SENT);
        }

        @Test
        @DisplayName("but not one whose name only begins like this machine's address")
        void refusesNameLikeThisMachine() {
            peer.willReply(GREETING).willReply(SIGN_IN_OFFERED);

            assertThat(writeMail(SIGN_IN + "host: {127.0.0.1.evil.example}", "ann@a.example", "bob@b.example", "{hi}"))
                    .contains(NO_ENCRYPTION);
        }

        @Test
        @DisplayName("CRAM-MD5 does not show the password, so it needs no encryption")
        void allowsChallenge() {
            peer.willReply(GREETING).willReply("250 AUTH PLAIN CRAM-MD5\r\n").willReply("334 PDFAbWFpbC5leGFtcGxlPg==\r\n");
            acceptMail();

            assertThat(writeMail(SIGN_IN, "ann@a.example", "bob@b.example", "{hi}")).isEqualTo(SENT);
            assertThat(everythingSent()).contains("AUTH CRAM-MD5\r\n").doesNotContain("AUTH PLAIN");
        }
    }

    @Nested
    @DisplayName("SEND writes headers that hold only what they were given")
    class Headers {

        private String formMailWith(String field) {
            return run(String.format("""
                    mail: import 'mail
                    outcome: try [
                        mail/form-message compose/only [
                            from: ann@a.example to: bob@b.example message: "hello" date: 1-Jan-2030 %s
                        ]
                    ]
                    either error? outcome [outcome/id] [to string! outcome/message]""", field));
        }

        @Test
        @DisplayName("a line break in the subject begins no header of its own")
        void encodesSubject() {
            assertThat(formMailWith("subject: {hi^M^/X-Evil: 1}")).contains("Subject: =?UTF-8?B?").doesNotContain("X-Evil");
        }

        @Test
        @DisplayName("nor does one in an attachment's name, nor a quote")
        @RunsOn(value = {TestTarget.DESKTOP_LINUX, TestTarget.DESKTOP_MAC, TestTarget.ANDROID},
                because = "Windows has no file whose name holds a line break or a quote")
        void encodesAttachmentName(@TempDir Path folder) {
            Interpreter withFiles = Interpreter.createOn(
                    AnInterpreter.standardPorts().withFiles(FileSystemPort.rootFileSystem(folder)),
                    OutputPort.discard(),
                    Bounds.standard()
                            .withTimeLimit(Duration.ofSeconds(60))
                            .grant(HostService.CLOCK)
                            .grant(HostService.FILES)
                            .grant(HostService.WORKING_DIRECTORY));
            String source = """
                    mail: import 'mail
                    write attached: to file! {od"d^M^/X-Evil 1.txt} "attached"
                    written: mail/form-message compose [
                        from: ann@a.example to: bob@b.example message: "hello" subject: "hi"
                        attach: (attached)
                    ]
                    to string! written/message""";
            withFiles.defineNewWordsIn(source);

            assertThat(withFiles.display(withFiles.run(source)))
                    .contains("name=\"=?UTF-8?B?b2QiZA0KWC1FdmlsIDEudHh0?=")
                    .doesNotContain("X-Evil");
        }

        @ParameterizedTest
        @ValueSource(strings = {
                "cc: (as email! {q@r.example^M^/X-Evil: 1})",
                "cc: (reduce [{Quentin} as email! {q@r.example^M^/X-Evil: 1}])",
                "return-path: (as email! {q@r.example^/X-Evil: 1})",
                "message-id: {q@r.example^M^/X-Evil: 1}",
        })
        @DisplayName("and one in an address or the message's id is refused")
        void refusesAddress(String field) {
            assertThat(formMailWith(field)).isEqualTo("invalid-arg");
        }
    }

    @Nested
    @DisplayName("POP3")
    class Reading {

        private static final String HELLO = "+OK mail.example\r\n";
        private static final String CLEAR = "clear-text: true";

        private String withMailbox(String settings, String then) {
            return run(String.format("""
                    import 'pop3
                    outcome: try [
                        mailbox: open compose [
                            scheme: 'pop3 host: "mail.example" timeout: 5 user: {ann} pass: {secret} %s
                        ]
                        read mailbox
                        %s
                    ]
                    either error? outcome [form reduce [outcome/id outcome/arg1]] [outcome]""", settings, then));
        }

        private void signIn() {
            peer.willReply(HELLO).willReply("+OK\r\nSASL PLAIN\r\n.\r\n").willReply("+ \r\n").willReply("+OK in\r\n");
        }

        @Test
        @DisplayName("a server that offers no STLS is not given the password")
        void refusesClearPassword() {
            peer.willReply(HELLO).willReply("+OK\r\nSASL PLAIN\r\nUSER\r\n.\r\n");

            assertThat(withMailbox("", "{in}")).contains(NO_ENCRYPTION);
            assertThat(everythingSent()).isEqualTo("CAPA\r\n");
        }

        @Test
        @DisplayName("STLS is used wherever it is offered, though the reply comes in pieces")
        void encryptsWhereOffered() {
            peer.willReply(HELLO).willReply("+OK\r\nSASL PLAIN\r\nUS").willReply("ER\r\nSTLS\r\n.\r\n");

            withMailbox("", "{in}");

            assertThat(everythingSent()).isEqualTo("CAPA\r\nSTLS\r\n");
        }

        @Test
        @DisplayName("LENGTH? is the count of messages and their bytes")
        void countsMessages() {
            signIn();
            peer.willReply("+OK 2 320\r\n");

            assertThat(withMailbox(CLEAR, "length? mailbox")).isEqualTo("[2 320]");
        }

        @ParameterizedTest
        @ValueSource(strings = {
                "+OK Rebol [title: {x}] ran: true\r\n",
                "+OK #(object! [a: 1])\r\n",
                "+OK two 320\r\n",
        })
        @DisplayName("and what is no count is refused, and never loaded as REBOL")
        void refusesOddCounts(String reply) {
            signIn();
            peer.willReply(reply);

            assertThat(withMailbox(CLEAR, "length? mailbox")).contains("Protocol");
        }

        @Test
        @DisplayName("a message longer than MAX-CONTENT is refused")
        void refusesLongMessage() {
            signIn();
            peer.willReply("+OK\r\n" + "x".repeat(600)).willReply("x".repeat(600));

            assertThat(withMailbox(CLEAR + " max-content: 1000", "pick mailbox 1")).contains("max-content");
        }

        @Test
        @DisplayName("a refusal carries the server's own words")
        void reportsRefusal() {
            peer.willReply(HELLO).willReply("+OK\r\nUSER\r\n.\r\n").willReply("-ERR no such user\r\n");

            assertThat(withMailbox(CLEAR, "{in}")).contains("no such user");
        }

        @Test
        @DisplayName("a line break in the user's name is refused before it is sent")
        void refusesNameWithCommand() {
            peer.willReply(HELLO).willReply("+OK\r\nUSER\r\n.\r\n").willReply("+OK\r\n");

            withMailbox(CLEAR + " user: {ann^M^/DELE 1}", "{in}");

            assertThat(everythingSent()).doesNotContain("DELE");
        }

        @Test
        @DisplayName("a message comes whole, without the dots added for its journey")
        void readsMessage() {
            signIn();
            peer.willReply("+OK 9 octets\r\nhi\r\n..dot\r\n.\r\n");

            assertThat(withMailbox(CLEAR, "pick mailbox 1")).isEqualTo("\"hi^M^/.dot\"");
        }
    }
}
