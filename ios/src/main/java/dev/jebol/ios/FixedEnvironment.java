package dev.jebol.ios;

import java.util.LinkedHashMap;
import java.util.Map;

import dev.jebol.domain.host.EnvironmentPort;

public final class FixedEnvironment implements EnvironmentPort {

    private final Map<String, String> keyValues = new LinkedHashMap<>(Map.of("HOME", "/", "LANG", "C.UTF-8"));

    @Override
    public String valueOf(String name) {
        return keyValues.get(name);
    }

    @Override
    public Map<String, String> readAll() {
        Map<String, String> present = new LinkedHashMap<>();
        keyValues.forEach((name, value) -> {
            if (value != null) {
                present.put(name, value);
            }
        });
        return Map.copyOf(present);
    }

    @Override
    public void assign(String name, String value) {
        keyValues.put(name, value);
    }
}
