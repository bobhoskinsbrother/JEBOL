package dev.jebol.extension.postgres;

import dev.jebol.application.Command;
import dev.jebol.domain.value.Value;
import org.postgresql.core.Query;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.List;
import java.util.Optional;

final class PostgresStatement {

    private final PostgresDatabase database;

    private final String sql;

    private final int parameterCount;

    private final Query query;

    private final Optional<List<String>> columns;

    private List<Optional<String>> bound;

    private Optional<Deque<List<Value>>> unread = Optional.empty();

    private boolean finalized;

    PostgresStatement(PostgresDatabase database, String sql, int parameterCount, Query query,
                      Optional<List<String>> columns) {
        this.database = database;
        this.sql = sql;
        this.parameterCount = parameterCount;
        this.query = query;
        this.columns = columns;
        this.bound = Collections.nCopies(parameterCount, Optional.empty());
    }

    PostgresDatabase database() {
        return database;
    }

    String sql() {
        return sql;
    }

    int parameterCount() {
        return parameterCount;
    }

    Optional<List<String>> columns() {
        return columns;
    }

    boolean isFinalized() {
        return finalized;
    }

    void bind(List<Optional<String>> values) {
        bound = values;
    }

    List<QueryAnswer.Result> runEachSet(Command call, List<List<Optional<String>>> sets) {
        return database.runPrepared(call, query, sets);
    }

    Optional<List<Value>> step(Command call, long count) {
        if (columns.isEmpty()) {
            runEachSet(call, List.of(bound));
            return Optional.empty();
        }
        if (unread.isEmpty()) {
            QueryAnswer.Result result = runEachSet(call, List.of(bound)).getFirst();
            unread = Optional.of(new ArrayDeque<>(result.rows().stream().map(result::readRow).toList()));
        }
        Deque<List<Value>> rows = unread.get();
        if (rows.isEmpty()) {
            return Optional.empty();
        }
        List<Value> taken = new ArrayList<>();
        for (long row = 0; !rows.isEmpty() && (count < 1 || row < count); row++) {
            taken.addAll(rows.removeFirst());
        }
        return Optional.of(taken);
    }

    void reset() {
        unread = Optional.empty();
    }

    void finish() {
        finalized = true;
        unread = Optional.empty();
        database.release(query);
    }
}
