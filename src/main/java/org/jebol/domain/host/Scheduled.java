package org.jebol.domain.host;

public record Scheduled(Firing firing, boolean isExact) {
}
