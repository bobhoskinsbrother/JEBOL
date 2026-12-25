package org.jebol.dev;

import org.jebol.domain.host.HostService;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

enum GivenAccess {
    READ(HostService.FILES, HostService.WORKING_DIRECTORY),
    WRITE(HostService.FILES, HostService.WORKING_DIRECTORY),
    CLOCK(HostService.CLOCK),
    NETWORK(HostService.NETWORK, HostService.WEB, HostService.CERTIFICATES);

    private final Set<HostService> services;

    GivenAccess(HostService... services) {
        this.services = Set.of(services);
    }

    Set<HostService> services() {
        return services;
    }

    static GivenAccess named(String word) {
        return Arrays.stream(values()).filter(each -> each.word().equals(word)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException(
                        word + " cannot be given to a script: what can be is " + String.join(", ", words())));
    }

    private static List<String> words() {
        return Arrays.stream(values()).map(GivenAccess::word).collect(Collectors.toList());
    }

    private String word() {
        return name().toLowerCase(Locale.ROOT);
    }
}
