package dev.jebol.domain.render;

@FunctionalInterface
public interface TextMeasurement {

    TextExtent textExtent(TextRun run);
}
