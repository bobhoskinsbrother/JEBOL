package dev.jebol.application;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(120)
class TheServiceChecksItsClientsRequestsTest {

    @TempDir
    Path scratch;

    private TheDevtoolsApp app;

    @BeforeEach
    void startService() {
        app = TheDevtoolsApp.copiedInto(scratch).load("service.reb");
        app.answerTo("""
                owner-inbox: copy []
                llm-inbox: copy []
                request-name: 'unknown
                record-message: func [inbox message] [
                    either integer? first message [
                        unless messages/is-answer request-name message [cause-error 'user 'message "Invalid answer"]
                    ] [
                        unless messages/is-event message [cause-error 'user 'message "Invalid event"]
                    ]
                    append/only inbox message
                ]
                send-owner: func [message] [record-message owner-inbox message]
                send-llm: func [message] [record-message llm-inbox message]
                owner-client: service/connect "Window" 'all :send-owner
                llm-client: service/connect "Claude Code" [run debug] :send-llm
                submit: func [client request [block!]] [
                    request-name: either word? request/2 [request/2] ['unknown]
                    service/take-message client messages/write-message request
                ]
                """);
    }

    @Test
    @DisplayName("a client receives the protocol version, its permissions and its initial app state")
    void aClientReceivesItsInitialState() {
        assertTrue("""
                all [
                    parse owner-inbox [
                        into ['service-version 'release string! 'messages integer!]
                        into ['permissions 'all]
                        into ['recent-apps into [end]]
                        into ['current-app 'none]
                    ]
                    owner-inbox/1/5 = messages/version
                    equal? llm-inbox/1 owner-inbox/1
                    equal? llm-inbox/2 [permissions [run debug]]
                    equal? llm-inbox/3 owner-inbox/3
                    equal? llm-inbox/4 [current-app none]
                ]
                """);
    }

    @Test
    @DisplayName("unreadable or unnumbered messages are rejected without being evaluated")
    void unreadableMessagesAreRejected() {
        assertTrue("""
                was-done: no
                clear owner-inbox
                service/take-message owner-client {[1 stop-service] was-done: yes}
                service/take-message owner-client {[stop-service]}
                all [
                    not was-done
                    parse owner-inbox [2 into ['message-rejected 'reason string!]]
                ]
                """);
    }

    @Test
    @DisplayName("unknown requests and bad arguments fail under their own request numbers")
    void badRequestsFailUnderTheirOwnNumbers() {
        assertTrue("""
                was-done: no
                clear owner-inbox
                submit owner-client [71 fly]
                submit owner-client [72 stop-service (was-done: yes)]
                submit owner-client [73]
                all [
                    not was-done
                    3 = length? owner-inbox
                    equal? owner-inbox/1 [71 failed reason {there is no request fly}]
                    equal? owner-inbox/2 [72 failed reason {stop-service does not take these arguments}]
                    owner-inbox/3/1 = 73
                    owner-inbox/3/2 = 'failed
                ]
                """);
    }

    @Test
    @DisplayName("a restricted client cannot stop the service or request an ability it lacks")
    void restrictedClientsCannotUseOtherAbilities() {
        assertTrue("""
                clear llm-inbox
                submit llm-client [81 stop-service]
                submit llm-client [82 evaluate-code {1 + 1}]
                all [
                    4 = length? owner-inbox
                    equal? llm-inbox [
                        [81 failed reason {stop-service requires owner permission}]
                        [82 failed reason {evaluate-code requires code permission}]
                    ]
                ]
                """);
    }

    @Test
    @DisplayName("a disconnected client cannot stop the service and receives no further events")
    void disconnectedClientsCannotSendOrReceive() {
        assertTrue("""
                clear owner-inbox
                clear llm-inbox
                service/disconnect owner-client
                submit owner-client [84 stop-service]
                remained-running: not service/stopped?
                other-owner: service/connect "Terminal" 'all :send-owner
                submit other-owner [85 stop-service]
                all [
                    remained-running
                    6 = length? owner-inbox
                    parse llm-inbox [into ['service-stopped 'reason string!]]
                ]
                """);
    }

    @Test
    @DisplayName("an owner's stop request succeeds before all connected clients are told the service stopped")
    void anOwnerCanStopTheService() {
        assertTrue("""
                clear owner-inbox
                clear llm-inbox
                submit owner-client [91 stop-service]
                submit owner-client [92 stop-service]
                all [
                    equal? owner-inbox [
                        [91 succeeded]
                        [service-stopped reason {stop-service was requested}]
                        [92 failed reason {the service has stopped}]
                    ]
                    equal? llm-inbox reduce [owner-inbox/2]
                ]
                """);
    }

    private void assertTrue(String source) {
        String result = app.answerTo("true? do [" + source + "]");
        assertThat(result).withFailMessage(() -> app.answerTo("""
                mold reduce [owner-inbox llm-inbox]
                """)).isEqualTo("#(true)");
    }
}
