package org.jebol.extension.postgres;

import org.jebol.application.Command;
import org.postgresql.core.NativeQuery;
import org.postgresql.core.Oid;
import org.postgresql.core.ParameterList;
import org.postgresql.core.Query;
import org.postgresql.core.QueryExecutor;
import org.postgresql.core.SqlCommand;

import java.lang.ref.Cleaner;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

final class PostgresDatabase implements AutoCloseable {

    private static final Cleaner FORGOTTEN = Cleaner.create();

    private static final String NULL_CHARACTER_REFUSED = "22021";

    private final PostgresSession session;

    private final PostgresAddress address;

    private final SchemeRequests requests;

    PostgresDatabase(PostgresSession session, PostgresAddress address) {
        this.session = session;
        this.address = address;
        this.requests = new SchemeRequests(session);
        FORGOTTEN.register(this, session::closeWithoutWaiting);
    }

    SchemeRequests requests() {
        return requests;
    }

    PostgresAddress address() {
        return address;
    }

    boolean isClosed() {
        return session.isClosed();
    }

    boolean isEncrypted() {
        return session.isEncrypted();
    }

    QueryExecutor engine() {
        return session.engine();
    }

    void close(Command call) {
        session.close(call);
    }

    @Override
    public void close() {
        session.closeWithoutWaiting();
    }

    QueryAnswer runScript(Command call, String sql) {
        refuseNullCharacter(sql);
        return session.ask(call, address.queryLimit(), engine ->
                QueryAnswer.run(engine, engine.wrap(List.of(new NativeQuery(sql, SqlCommand.BLANK))), null,
                        QueryExecutor.QUERY_EXECUTE_AS_SIMPLE));
    }

    int countParameters(String sql) {
        return SqlParameters.countIn(sql, isClosed() || engine().getStandardConformingStrings());
    }

    List<QueryAnswer.Result> runUnprepared(Command call, String sql, int parameterCount, List<List<Optional<String>>> sets) {
        refuseNullCharacter(sql);
        return session.ask(call, address.queryLimit(), engine -> {
            Query query = makeQuery(engine, sql, parameterCount);
            try {
                return runEachSet(engine, query, sets, sets.size() == 1 ? QueryExecutor.QUERY_ONESHOT : 0);
            } finally {
                query.close();
            }
        });
    }

    PostgresStatement prepare(Command call, String sql) {
        refuseNullCharacter(sql);
        int parameterCount = countParameters(sql);
        return session.ask(call, address.queryLimit(), engine -> {
            Query query = makeQuery(engine, sql, parameterCount);
            QueryAnswer.Result described = QueryAnswer.run(engine, query,
                    fillParameters(query, Optional.empty()), QueryExecutor.QUERY_DESCRIBE_ONLY).onlyResult();
            return new PostgresStatement(this, sql, parameterCount, query,
                    described.columns().map(columns -> described.columnNames()));
        });
    }

    List<QueryAnswer.Result> runPrepared(Command call, Query query, List<List<Optional<String>>> sets) {
        return session.ask(call, address.queryLimit(), engine -> runEachSet(engine, query, sets, 0));
    }

    void release(Query query) {
        session.tidy(engine -> {
            query.close();
            return null;
        });
    }

    private static List<QueryAnswer.Result> runEachSet(QueryExecutor engine, Query query,
                                                       List<List<Optional<String>>> sets, int flags)
            throws SQLException {
        List<QueryAnswer.Result> results = new ArrayList<>(sets.size());
        for (List<Optional<String>> set : sets) {
            results.add(QueryAnswer.run(engine, query, fillParameters(query, Optional.of(set)), flags).onlyResult());
        }
        return results;
    }

    private static Query makeQuery(QueryExecutor engine, String sql, int parameterCount) {
        return engine.wrap(List.of(new NativeQuery(sql, new int[parameterCount], false, SqlCommand.BLANK)));
    }

    private static ParameterList fillParameters(Query query, Optional<List<Optional<String>>> set) throws SQLException {
        ParameterList parameters = query.createParameterList();
        int at = 1;
        for (Optional<String> value : set.orElse(List.of())) {
            if (value.isPresent()) {
                parameters.setStringParameter(at, value.get(), Oid.UNSPECIFIED);
            } else {
                parameters.setNull(at, Oid.UNSPECIFIED);
            }
            at++;
        }
        return parameters;
    }

    private static void refuseNullCharacter(String sql) {
        if (sql.indexOf('\0') >= 0) {
            throw PostgresFailure.of(NULL_CHARACTER_REFUSED, "a query holds no null character");
        }
    }
}
