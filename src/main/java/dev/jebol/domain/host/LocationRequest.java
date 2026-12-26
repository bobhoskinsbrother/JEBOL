package dev.jebol.domain.host;

import dev.jebol.domain.value.Lists;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public record LocationRequest(LocationPrecision precision, boolean always) {

    private static final String ALWAYS = "always";

    public static Optional<LocationRequest> fromWords(List<String> words) {
        List<String> left = new ArrayList<>(words);
        boolean always = !left.isEmpty() && Lists.last(left).equals(ALWAYS);
        if (always) {
            left.remove(left.size() - 1);
        }
        if (left.isEmpty()) {
            return Optional.of(new LocationRequest(LocationPrecision.COARSE, always));
        }
        if (left.size() > 1) {
            return Optional.empty();
        }
        for (LocationPrecision precision : LocationPrecision.values()) {
            if (precision.word().equals(Lists.first(left))) {
                return Optional.of(new LocationRequest(precision, always));
            }
        }
        return Optional.empty();
    }

    public boolean isMoreThan(LocationRequest allowed) {
        return precision.compareTo(allowed.precision) > 0 || always && !allowed.always;
    }
}
