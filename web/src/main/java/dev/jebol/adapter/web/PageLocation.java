package dev.jebol.adapter.web;

import dev.jebol.domain.host.LocationMoves;
import dev.jebol.domain.host.LocationPort;
import dev.jebol.domain.host.LocationPrecision;
import dev.jebol.domain.host.LocationRequest;
import dev.jebol.domain.host.LocationWatch;
import dev.jebol.domain.host.Position;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.function.Function;

public final class PageLocation implements LocationPort {

    private static final String LOCATION_IS_OFF = "location is off";

    private final PageRoundTrip page;
    private final Map<Integer, LocationMoves> watching = new HashMap<>();

    public PageLocation(PageRoundTrip page) {
        this.page = page;
    }

    @Override
    public Position read(LocationRequest asked, Duration timeout) {
        PageAnswer answer = page.ask(new PageAsk("location-read", false)
                .with("fine", asked.precision() == LocationPrecision.FINE)
                .with("timeout", (int) Math.min(Integer.MAX_VALUE, timeout.toMillis())));
        requireAllowed(answer);
        if (answer.text("timedOut").isPresent()) {
            throw new TimedOut();
        }
        return positionIn(answer::text);
    }

    @Override
    public LocationWatch watch(LocationRequest asked, LocationMoves moves) {
        PageAnswer answer = page.ask(new PageAsk("location-watch", false)
                .with("fine", asked.precision() == LocationPrecision.FINE));
        requireAllowed(answer);
        int watch = answer.wholeNumber("watch").orElseThrow(() -> new Unreachable(LOCATION_IS_OFF));
        synchronized (watching) {
            watching.put(watch, moves);
        }
        answer.text("latitude").ifPresent(first -> moves.moved(positionIn(answer::text)));
        return () -> {
            synchronized (watching) {
                watching.remove(watch);
            }
            page.ask(new PageAsk("location-stop", false).with("watch", watch));
        };
    }

    void take(PageEvent said) {
        Optional<LocationMoves> moves;
        synchronized (watching) {
            moves = said.readWatch().map(watching::get);
        }
        if (moves.isEmpty()) {
            return;
        }
        if (said.isLocationMove()) {
            moves.get().moved(positionIn(said::readText));
        } else if (said.isLocationLoss()) {
            synchronized (watching) {
                said.readWatch().ifPresent(watching::remove);
            }
            moves.get().lost(LOCATION_IS_OFF);
        }
    }

    private static void requireAllowed(PageAnswer answer) {
        if (answer.isDeclined()) {
            throw new RefusedByUser();
        }
        if (answer.isRefused()) {
            throw new Unreachable(answer.why());
        }
    }

    private static Position positionIn(Function<String, Optional<String>> field) {
        double milliseconds = number(field, "time");
        return new Position(number(field, "latitude"), number(field, "longitude"), number(field, "accuracy"),
                field.apply("altitude").map(Double::parseDouble).map(OptionalDouble::of)
                        .orElseGet(OptionalDouble::empty),
                ZonedDateTime.ofInstant(Instant.ofEpochMilli((long) milliseconds), ZoneId.systemDefault()),
                LocationPrecision.FINE);
    }

    private static double number(Function<String, Optional<String>> field, String name) {
        return field.apply(name).map(Double::parseDouble).orElseThrow(() -> new Unreachable(LOCATION_IS_OFF));
    }
}
