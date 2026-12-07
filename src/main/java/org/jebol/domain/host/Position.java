package org.jebol.domain.host;

import java.time.ZonedDateTime;
import java.util.OptionalDouble;

public record Position(double latitude, double longitude, double accuracy, OptionalDouble altitude,
                       ZonedDateTime time, LocationPrecision precision) {
}
