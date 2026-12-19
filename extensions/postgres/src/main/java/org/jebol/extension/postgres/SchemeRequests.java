package org.jebol.extension.postgres;

import org.jebol.application.Command;
import org.jebol.domain.value.IntegerValue;
import org.jebol.domain.value.StringValue;
import org.jebol.domain.value.Value;
import org.postgresql.PGNotification;
import org.postgresql.core.Field;
import org.postgresql.core.NativeQuery;
import org.postgresql.core.Oid;
import org.postgresql.core.ParameterList;
import org.postgresql.core.Query;
import org.postgresql.core.QueryExecutor;
import org.postgresql.core.ResultCursor;
import org.postgresql.core.SqlCommand;
import org.postgresql.core.TransactionState;

import java.sql.SQLException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;

final class SchemeRequests {

    private static final String NAME_IS_TAKEN = "42P05";

    private static final String NAME_IS_UNKNOWN = "26000";

    private static final String CURSOR_IS_UNKNOWN = "34000";

    private static final String NULL_CHARACTER_REFUSED = "22021";

    sealed interface Arrival permits Answered, Notified {
    }

    record Answered(long request, boolean last, QueryAnswer answer) implements Arrival {
    }

    record Notified(List<Value> about) implements Arrival {
    }

    private record Prepared(Query query, List<Integer> types) {
    }

    private record OpenCursor(Query query, List<Field> columns, Optional<ResultCursor> rest, boolean endedWithStatement) {

        OpenCursor movedTo(Optional<ResultCursor> place) {
            return new OpenCursor(query, columns, place, endedWithStatement);
        }
    }

    private final PostgresSession session;

    private final Map<String, Prepared> prepared = new HashMap<>();

    private final Map<String, OpenCursor> cursors = new HashMap<>();

    private final Queue<Arrival> arrivals = new ConcurrentLinkedQueue<>();

    private final Queue<WorkerJob<Void>> unfinished = new ConcurrentLinkedQueue<>();

    SchemeRequests(PostgresSession session) {
        this.session = session;
    }

    QueryAnswer perform(Command call, SchemeForm form, Duration limit) {
        return session.ask(call, Optional.of(limit), engine -> answer(engine, form));
    }

    void performLater(SchemeForm form, long request, Runnable wakePort) {
        WorkerJob<Void>[] self = newHolder();
        self[0] = new WorkerJob<>(() -> {
            if (form.kind().equals("stream")) {
                stream(form, request, wakePort, self[0]);
            } else {
                deliver(new Answered(request, true, answer(session.engine(), form)), wakePort);
            }
            return null;
        }, () -> {
            unfinished.remove(self[0]);
            if (self[0].answer().isCompletedExceptionally()) {
                deliver(new Answered(request, true, QueryAnswer.failed(WorkerJob.cancelledByUser())), wakePort);
            }
        });
        unfinished.add(self[0]);
        session.enqueue(self[0]);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static WorkerJob<Void>[] newHolder() {
        return new WorkerJob[1];
    }

    private void deliver(Arrival arrival, Runnable wakePort) {
        arrivals.add(arrival);
        wakePort.run();
    }

    List<Arrival> takeArrivals() {
        List<Arrival> taken = new ArrayList<>();
        for (Arrival next = arrivals.poll(); next != null; next = arrivals.poll()) {
            taken.add(next);
        }
        session.scriptsTurn().lookAgain();
        return taken;
    }

    boolean cancelRunning() {
        WorkerJob<Void> running = unfinished.peek();
        if (running == null || session.isClosed()) {
            return false;
        }
        session.cancel(running);
        session.scriptsTurn().lookAgain();
        return true;
    }

    void watch(Command call, Runnable wakePort) {
        session.watch(notifications -> {
            notifications.forEach(each -> arrivals.add(new Notified(describe(each))));
            wakePort.run();
        });
        session.ask(call, Optional.empty(), engine -> null);
    }

    private static List<Value> describe(PGNotification notification) {
        return List.of(IntegerValue.of(notification.getPID()), StringValue.of(notification.getName()),
                StringValue.of(notification.getParameter()));
    }

    private void stream(SchemeForm form, long request, Runnable wakePort, WorkerJob<Void> job) throws SQLException {
        QueryExecutor engine = session.engine();
        int rows = form.count(1);
        boolean ownTransaction = engine.getTransactionState() == TransactionState.IDLE;
        Query query = makeQuery(engine, form.text(0), 0);
        QueryAnswer part = QueryAnswer.runInParts(engine, query, query.createParameterList(), rows, ownTransaction);
        List<Field> columns = part.columns();
        while (part.cursor().isPresent() && part.failure().isEmpty()) {
            ResultCursor rest = part.cursor().get();
            deliver(new Answered(request, false, part), wakePort);
            session.scriptsTurn().awaitUnlessHurried(() -> arrivals.isEmpty() || job.isCancelled());
            part = job.isCancelled()
                    ? QueryAnswer.failed(WorkerJob.cancelledByUser())
                    : QueryAnswer.fetch(engine, rest, rows, columns);
        }
        query.close();
        if (ownTransaction && engine.getTransactionState() != TransactionState.IDLE) {
            QueryAnswer ending = runSimple(engine, part.failure().isPresent() ? "ROLLBACK" : "COMMIT");
            if (part.failure().isEmpty() && ending.failure().isPresent()) {
                part = ending;
            }
        }
        deliver(new Answered(request, true, part), wakePort);
    }

    private static QueryAnswer runSimple(QueryExecutor engine, String sql) {
        return QueryAnswer.run(engine, engine.wrap(List.of(new NativeQuery(sql, SqlCommand.BLANK))), null,
                QueryExecutor.QUERY_EXECUTE_AS_SIMPLE);
    }

    private QueryAnswer answer(QueryExecutor engine, SchemeForm form) throws SQLException {
        return switch (form.kind()) {
            case "query" -> holdsNullCharacter(form.text(0))
                    ? refuseNullCharacter()
                    : runSimple(engine, form.text(0));
            case "exec" -> runUnnamed(engine, form.text(0), form.values(1));
            case "prepare" -> prepare(engine, form.text(0), form.text(1), form.types(2));
            case "execute" -> execute(engine, form.text(0), form.values(1));
            case "deallocate" -> deallocate(form.text(0));
            case "cursor" -> openCursor(engine, form);
            case "fetch" -> fetch(engine, form.text(0), form.count(1));
            case "close-cursor" -> closeCursor(form.text(0));
            default -> QueryAnswer.empty();
        };
    }

    private static boolean holdsNullCharacter(String sql) {
        return sql.indexOf('\0') >= 0;
    }

    private static QueryAnswer refuseNullCharacter() {
        return fail(NULL_CHARACTER_REFUSED, "a query holds no null character");
    }

    private static QueryAnswer fail(String state, String message) {
        return QueryAnswer.failed(PostgresFailure.of(state, message));
    }

    private static QueryAnswer runUnnamed(QueryExecutor engine, String sql, List<Optional<String>> values)
            throws SQLException {
        if (holdsNullCharacter(sql)) {
            return refuseNullCharacter();
        }
        Query query = makeQuery(engine, sql, values.size());
        return QueryAnswer.run(engine, query, fill(query, values, List.of()), QueryExecutor.QUERY_ONESHOT);
    }

    private QueryAnswer prepare(QueryExecutor engine, String name, String sql, List<Integer> types)
            throws SQLException {
        if (holdsNullCharacter(sql)) {
            return refuseNullCharacter();
        }
        if (prepared.containsKey(name)) {
            return fail(NAME_IS_TAKEN, "prepared statement \"" + name + "\" already exists");
        }
        int parameterCount = SqlParameters.countIn(sql, engine.getStandardConformingStrings());
        Query query = makeQuery(engine, sql, parameterCount);
        QueryAnswer described = QueryAnswer.run(engine, query, fill(query, nothingFor(parameterCount), types),
                QueryExecutor.QUERY_DESCRIBE_ONLY);
        if (described.failure().isPresent()) {
            return described;
        }
        prepared.put(name, new Prepared(query, types));
        return QueryAnswer.empty();
    }

    private static List<Optional<String>> nothingFor(int parameterCount) {
        List<Optional<String>> nothing = new ArrayList<>();
        while (nothing.size() < parameterCount) {
            nothing.add(Optional.empty());
        }
        return nothing;
    }

    private QueryAnswer execute(QueryExecutor engine, String name, List<Optional<String>> values)
            throws SQLException {
        Prepared statement = prepared.get(name);
        if (statement == null) {
            return fail(NAME_IS_UNKNOWN, "prepared statement \"" + name + "\" does not exist");
        }
        int wanted = statement.query().createParameterList().getParameterCount();
        if (wanted != values.size()) {
            return fail(PostgresFailure.PROTOCOL_VIOLATION, "bind message supplies " + values.size()
                    + " parameters, but prepared statement \"" + name + "\" requires " + wanted);
        }
        return QueryAnswer.run(engine, statement.query(), fill(statement.query(), values, statement.types()), 0);
    }

    private QueryAnswer deallocate(String name) {
        Optional.ofNullable(prepared.remove(name)).ifPresent(statement -> statement.query().close());
        return QueryAnswer.empty();
    }

    private QueryAnswer openCursor(QueryExecutor engine, SchemeForm form) throws SQLException {
        String name = form.text(0);
        if (holdsNullCharacter(form.text(1))) {
            return refuseNullCharacter();
        }
        if (cursors.containsKey(name)) {
            return fail(NAME_IS_TAKEN, "prepared statement \"stmt-" + name + "\" already exists");
        }
        List<Optional<String>> values = form.values(2);
        Query query = makeQuery(engine, form.text(1), values.size());
        boolean endsWithStatement = engine.getTransactionState() == TransactionState.IDLE;
        QueryAnswer part = QueryAnswer.runInParts(engine, query, fill(query, values, List.of()), form.count(3), false);
        if (part.failure().isEmpty()) {
            cursors.put(name, new OpenCursor(query, part.columns(), part.cursor(), endsWithStatement));
        }
        return part;
    }

    private QueryAnswer fetch(QueryExecutor engine, String name, int rows) {
        OpenCursor cursor = cursors.get(name);
        if (cursor == null || cursor.endedWithStatement()) {
            return fail(CURSOR_IS_UNKNOWN, "portal \"cur-" + name + "\" does not exist");
        }
        if (cursor.rest().isEmpty()) {
            return QueryAnswer.exhausted(cursor.columns());
        }
        QueryAnswer part = QueryAnswer.fetch(engine, cursor.rest().get(), rows, cursor.columns());
        if (part.failure().isEmpty()) {
            cursors.put(name, cursor.movedTo(part.cursor()));
        }
        return part;
    }

    private QueryAnswer closeCursor(String name) {
        Optional.ofNullable(cursors.remove(name)).ifPresent(cursor -> {
            cursor.rest().ifPresent(ResultCursor::close);
            cursor.query().close();
        });
        return QueryAnswer.empty();
    }

    private static Query makeQuery(QueryExecutor engine, String sql, int parameterCount) {
        return engine.wrap(List.of(new NativeQuery(sql, new int[parameterCount], false, SqlCommand.BLANK)));
    }

    private static ParameterList fill(Query query, List<Optional<String>> values, List<Integer> types)
            throws SQLException {
        ParameterList parameters = query.createParameterList();
        for (int at = 0; at < values.size(); at++) {
            int type = at < types.size() ? types.get(at) : Oid.UNSPECIFIED;
            if (values.get(at).isPresent()) {
                parameters.setStringParameter(at + 1, values.get(at).get(), type);
            } else {
                parameters.setNull(at + 1, type);
            }
        }
        return parameters;
    }
}
