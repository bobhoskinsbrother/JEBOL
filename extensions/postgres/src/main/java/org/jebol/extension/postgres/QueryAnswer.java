package org.jebol.extension.postgres;

import org.jebol.domain.value.Value;
import org.postgresql.core.Field;
import org.postgresql.core.ParameterList;
import org.postgresql.core.Query;
import org.postgresql.core.QueryExecutor;
import org.postgresql.core.ResultCursor;
import org.postgresql.core.ResultHandlerBase;
import org.postgresql.core.Tuple;
import org.postgresql.util.PSQLWarning;
import org.postgresql.util.ServerErrorMessage;

import java.sql.SQLException;
import java.sql.SQLWarning;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

final class QueryAnswer extends ResultHandlerBase {

    record Result(Optional<List<Field>> columns, List<Tuple> rows, String tag, long changed) {

        List<Value> flatten() {
            List<Value> values = new ArrayList<>();
            rows.forEach(row -> values.addAll(readRow(row)));
            return values;
        }

        List<Value> readRow(Tuple row) {
            List<Field> read = columns.orElseThrow();
            List<Value> values = new ArrayList<>(read.size());
            for (int column = 0; column < read.size(); column++) {
                values.add(PostgresValues.read(read.get(column).getOID(), row.get(column)));
            }
            return values;
        }

        List<String> columnNames() {
            return columns.orElse(List.of()).stream().map(Field::getColumnLabel).toList();
        }
    }

    private static final int EVERY_QUERY = QueryExecutor.QUERY_SUPPRESS_BEGIN
            | QueryExecutor.QUERY_NO_BINARY_TRANSFER | QueryExecutor.QUERY_BOTH_ROWS_AND_STATUS;

    private static final int NO_MAXIMUM = 0;

    private static final String NO_QUERY = "EMPTY";

    private final List<Result> results = new ArrayList<>();

    private final List<ServerErrorMessage> notices = new ArrayList<>();

    private Optional<PostgresFailure> failure = Optional.empty();

    private ResultCursor cursor;

    private List<Field> columns;

    private List<Tuple> rows = List.of();

    static QueryAnswer run(QueryExecutor engine, Query query, ParameterList parameters, int flags) {
        return collect(answer ->
                engine.execute(query, parameters, answer, NO_MAXIMUM, NO_MAXIMUM, EVERY_QUERY | flags));
    }

    static QueryAnswer runInParts(QueryExecutor engine, Query query, ParameterList parameters, int rows,
                                  boolean beginsTransaction) {
        int flags = QueryExecutor.QUERY_FORWARD_CURSOR
                | (beginsTransaction ? EVERY_QUERY & ~QueryExecutor.QUERY_SUPPRESS_BEGIN : EVERY_QUERY);
        return collect(answer -> engine.execute(query, parameters, answer, NO_MAXIMUM, rows, flags));
    }

    static QueryAnswer fetch(QueryExecutor engine, ResultCursor cursor, int rows, List<Field> columns) {
        QueryAnswer answer = collect(asked -> engine.fetch(cursor, asked, rows, false));
        answer.joinFetchedRows(columns);
        return answer;
    }

    static QueryAnswer exhausted(List<Field> columns) {
        QueryAnswer answer = new QueryAnswer();
        answer.joinFetchedRows(columns);
        return answer;
    }

    private void joinFetchedRows(List<Field> read) {
        List<Tuple> fetched = results.stream().flatMap(result -> result.rows().stream()).toList();
        results.clear();
        results.add(new Result(Optional.of(read), fetched, cursor == null ? "SELECT " + fetched.size() : "", 0));
    }

    List<Field> columns() {
        return results.stream().flatMap(result -> result.columns().stream()).flatMap(List::stream).toList();
    }

    List<Tuple> rows() {
        return results.stream().flatMap(result -> result.rows().stream()).toList();
    }

    Optional<String> tag() {
        return results.isEmpty()
                ? Optional.empty()
                : Optional.of(results.getLast().tag()).filter(tag -> !tag.isEmpty() && !tag.equals(NO_QUERY));
    }

    static QueryAnswer empty() {
        return new QueryAnswer();
    }

    static QueryAnswer failed(PostgresFailure failure) {
        QueryAnswer answer = new QueryAnswer();
        answer.failure = Optional.of(failure);
        return answer;
    }

    @FunctionalInterface
    private interface Asking {
        void ask(QueryAnswer answer) throws SQLException;
    }

    private static QueryAnswer collect(Asking asking) {
        QueryAnswer answer = new QueryAnswer();
        try {
            asking.ask(answer);
        } catch (SQLException failed) {
            answer.failure = Optional.of(PostgresFailure.from(failed));
        }
        answer.keepRowsWithoutStatus();
        return answer;
    }

    Optional<ResultCursor> cursor() {
        return Optional.ofNullable(cursor);
    }

    List<ServerErrorMessage> notices() {
        return notices;
    }

    List<Result> results() {
        return results;
    }

    Optional<PostgresFailure> failure() {
        return failure;
    }

    Result onlyResult() {
        failure.ifPresent(failed -> {
            throw failed;
        });
        return results.isEmpty() ? new Result(Optional.empty(), List.of(), "", 0) : results.getLast();
    }

    @Override
    public void handleResultRows(Query from, Field[] fields, List<Tuple> tuples, ResultCursor rest) {
        keepRowsWithoutStatus();
        cursor = rest;
        columns = List.of(fields);
        rows = tuples;
    }

    @Override
    public void handleCommandStatus(String status, long updateCount, long insertOid) {
        results.add(new Result(Optional.ofNullable(columns), rows, status, Math.max(updateCount, 0)));
        columns = null;
        rows = List.of();
    }

    @Override
    public void handleWarning(SQLWarning notice) {
        if (notice instanceof PSQLWarning sent && sent.getServerErrorMessage() != null) {
            notices.add(sent.getServerErrorMessage());
        }
    }

    private void keepRowsWithoutStatus() {
        if (columns != null) {
            handleCommandStatus("", 0, 0);
        }
    }
}
