package org.jebol.ios;

import org.jebol.domain.host.LocationMoves;
import org.jebol.domain.host.LocationPort;
import org.jebol.domain.host.LocationRequest;
import org.jebol.domain.host.LocationWatch;
import org.jebol.domain.host.Position;

import java.time.Duration;

final class IosLocation implements LocationPort {

    private static final String NO_APP = "no app is on screen to ask the user where they are";

    private final NativeQuestions questions;
    private final LocationHub hub;

    IosLocation(NativeQuestions questions, LocationHub hub) {
        this.questions = questions;
        this.hub = hub;
    }

    @Override
    public Position read(LocationRequest asked, Duration timeout) {
        NativeQuestions.Answer answer = askHost(NativeQuestions.LOCATION_READ,
                spell(asked) + "\n" + timeout.toMillis());
        return LocationHub.readPosition(answer.text())
                .orElseThrow(() -> new Unreachable("the host's position could not be read: " + answer.text()));
    }

    @Override
    public LocationWatch watch(LocationRequest asked, LocationMoves moves) {
        int watch = hub.startWatch(moves);
        try {
            askHost(NativeQuestions.LOCATION_WATCH, watch + "\n" + spell(asked));
        } catch (RuntimeException refused) {
            hub.stopWatch(watch);
            throw refused;
        }
        return () -> {
            if (hub.stopWatch(watch)) {
                questions.ask(NativeQuestions.LOCATION_STOP, String.valueOf(watch));
            }
        };
    }

    private NativeQuestions.Answer askHost(int kind, String question) {
        NativeQuestions.Answer answer = questions.ask(kind, question)
                .orElseThrow(() -> new Unreachable(NO_APP));
        return switch (answer.status()) {
            case GIVEN -> answer;
            case NOTHING -> throw new RefusedByUser();
            case REFUSED -> throw new Unreachable(answer.text());
            case TIMED_OUT -> throw new TimedOut();
        };
    }

    private static String spell(LocationRequest asked) {
        return asked.precision().word() + "\n" + (asked.always() ? "always" : "in-use");
    }
}
