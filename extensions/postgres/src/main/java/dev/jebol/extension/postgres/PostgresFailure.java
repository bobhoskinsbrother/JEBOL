package dev.jebol.extension.postgres;

import org.postgresql.util.PSQLException;
import org.postgresql.util.ServerErrorMessage;

import java.sql.SQLException;
import java.time.Duration;
import java.util.Optional;

final class PostgresFailure extends RuntimeException {

    static final String CANNOT_CONNECT = "08001";
    static final String CONNECTION_CLOSED = "08003";
    static final String CONNECTION_LOST = "08006";
    static final String PROTOCOL_VIOLATION = "08P01";
    static final String QUERY_CANCELLED = "57014";

    private static final long serialVersionUID = 1L;

    private static final String PREFIX = "[POSTGRES] ";

    private static final String NO_STATE = "XX000";

    private static final int STATE_LENGTH = 5;

    private static final String NO_ANSWER_IN_TIME = "no answer within ";

    private final String state;

    private final String reason;

    private final transient Optional<ServerErrorMessage> fields;

    private PostgresFailure(String prefix, String state, String reason, Optional<ServerErrorMessage> fields) {
        super(prefix + reason);
        this.state = state;
        this.reason = reason;
        this.fields = fields;
    }

    static PostgresFailure of(String state, String message) {
        return new PostgresFailure(PREFIX + state + " ", state, message, Optional.empty());
    }

    static PostgresFailure from(SQLException failed) {
        Optional<ServerErrorMessage> fields = failed instanceof PSQLException reported
                ? Optional.ofNullable(reported.getServerErrorMessage())
                : Optional.empty();
        String state = Optional.ofNullable(failed.getSQLState())
                .filter(given -> given.length() == STATE_LENGTH).orElse(NO_STATE);
        String message = fields.map(ServerErrorMessage::getMessage).orElse(failed.getMessage());
        return new PostgresFailure(PREFIX + state + " ", state, message, fields);
    }

    static PostgresFailure cannotConnect(String why) {
        return of(CANNOT_CONNECT, why);
    }

    static PostgresFailure withoutState(String message) {
        return new PostgresFailure("", NO_STATE, message, Optional.empty());
    }

    static PostgresFailure timedOut(Duration limit) {
        return of(QUERY_CANCELLED, NO_ANSWER_IN_TIME + limit.toSeconds() + " seconds, so the query was cancelled");
    }

    boolean isCancelled() {
        return state.equals(QUERY_CANCELLED);
    }

    boolean isTimeout() {
        return fields.isEmpty() && isCancelled() && reason.startsWith(NO_ANSWER_IN_TIME);
    }

    String reason() {
        return reason;
    }

    String state() {
        return state;
    }

    Optional<ServerErrorMessage> fields() {
        return fields;
    }
}
