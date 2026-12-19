package org.jebol.extension.postgres;

import org.postgresql.util.PSQLException;
import org.postgresql.util.ServerErrorMessage;

import java.sql.SQLException;
import java.util.Optional;

final class PostgresFailure extends RuntimeException {

    static final String CANNOT_CONNECT = "08001";
    static final String CONNECTION_CLOSED = "08003";
    static final String CONNECTION_LOST = "08006";
    static final String QUERY_CANCELLED = "57014";

    private static final long serialVersionUID = 1L;

    private static final String PREFIX = "[POSTGRES] ";

    private static final String NO_STATE = "XX000";

    private static final int STATE_LENGTH = 5;

    private final String state;

    private final transient Optional<ServerErrorMessage> fields;

    private PostgresFailure(String message, String state, Optional<ServerErrorMessage> fields) {
        super(message);
        this.state = state;
        this.fields = fields;
    }

    static PostgresFailure of(String state, String message) {
        return new PostgresFailure(PREFIX + state + " " + message, state, Optional.empty());
    }

    static PostgresFailure from(SQLException failed) {
        Optional<ServerErrorMessage> fields = failed instanceof PSQLException reported
                ? Optional.ofNullable(reported.getServerErrorMessage())
                : Optional.empty();
        String state = Optional.ofNullable(failed.getSQLState())
                .filter(given -> given.length() == STATE_LENGTH).orElse(NO_STATE);
        String message = fields.map(ServerErrorMessage::getMessage).orElse(failed.getMessage());
        return new PostgresFailure(PREFIX + state + " " + message, state, fields);
    }

    static PostgresFailure cannotConnect(String why) {
        return of(CANNOT_CONNECT, why);
    }

    static PostgresFailure withoutState(String message) {
        return new PostgresFailure(message, NO_STATE, Optional.empty());
    }

    String state() {
        return state;
    }

    Optional<ServerErrorMessage> fields() {
        return fields;
    }
}
