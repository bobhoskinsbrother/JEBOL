package dev.jebol.ios;

import dev.jebol.domain.host.LocationMoves;
import dev.jebol.domain.host.LocationPrecision;
import dev.jebol.domain.host.Position;

import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;

final class LocationHub {

    private static final String NO_ALTITUDE = "none";
    private static final int POSITION_FIELDS = 6;

    private final Map<Integer, LocationMoves> watching = new HashMap<>();
    private int lastWatch;

    int startWatch(LocationMoves moves) {
        lastWatch = lastWatch == Integer.MAX_VALUE ? 1 : lastWatch + 1;
        watching.put(lastWatch, moves);
        return lastWatch;
    }

    boolean stopWatch(int watch) {
        return watching.remove(watch) != null;
    }

    void stopEveryWatch() {
        watching.clear();
    }

    void moved(String heard) {
        String[] fields = heard.split(" ", 2);
        if (fields.length < 2) {
            return;
        }
        findWatch(fields[0]).ifPresent(moves -> readPosition(fields[1]).ifPresent(moves::moved));
    }

    void lost(String heard) {
        String[] fields = heard.split(" ", 2);
        Optional<Integer> watch = readNumber(fields[0]);
        watch.map(watching::remove).ifPresent(moves -> moves.lost(fields.length > 1 ? fields[1] : ""));
    }

    static Optional<Position> readPosition(String spelt) {
        String[] fields = spelt.trim().split(" ");
        if (fields.length != POSITION_FIELDS) {
            return Optional.empty();
        }
        try {
            OptionalDouble altitude = fields[3].equals(NO_ALTITUDE)
                    ? OptionalDouble.empty()
                    : OptionalDouble.of(Double.parseDouble(fields[3]));
            ZonedDateTime time = ZonedDateTime.ofInstant(Instant.ofEpochMilli(Long.parseLong(fields[4])),
                    ZoneId.systemDefault());
            LocationPrecision precision = fields[5].equals(LocationPrecision.FINE.word())
                    ? LocationPrecision.FINE
                    : LocationPrecision.COARSE;
            return Optional.of(new Position(Double.parseDouble(fields[0]), Double.parseDouble(fields[1]),
                    Double.parseDouble(fields[2]), altitude, time, precision));
        } catch (NumberFormatException unreadable) {
            return Optional.empty();
        }
    }

    private Optional<LocationMoves> findWatch(String written) {
        return readNumber(written).map(watching::get);
    }

    private static Optional<Integer> readNumber(String written) {
        try {
            return Optional.of(Integer.parseInt(written));
        } catch (NumberFormatException notANumber) {
            return Optional.empty();
        }
    }
}
