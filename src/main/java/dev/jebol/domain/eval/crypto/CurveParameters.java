package dev.jebol.domain.eval.crypto;

public record CurveParameters(String name, String prime, String coefficientA, String coefficientB,
        String generatorX, String generatorY, String order) {
}
