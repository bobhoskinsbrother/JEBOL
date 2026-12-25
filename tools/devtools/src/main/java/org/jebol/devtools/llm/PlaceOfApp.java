package org.jebol.devtools.llm;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

enum PlaceOfApp {
    HERE("here", "--with-editor", Duration.ofSeconds(60)),
    PAGE("page", "--web", Duration.ofSeconds(60)),
    ANDROID("android", "--android", Duration.ofSeconds(180)),
    IOS("ios", "--ios", Duration.ofSeconds(180));

    private final String word;
    private final String runSwitch;
    private final Duration longestStart;

    PlaceOfApp(String word, String runSwitch, Duration longestStart) {
        this.word = word;
        this.runSwitch = runSwitch;
        this.longestStart = longestStart;
    }

    static String[] words() {
        return Stream.of(values()).map(place -> place.word).toArray(String[]::new);
    }

    static PlaceOfApp named(Optional<String> asked) {
        return Stream.of(values()).filter(place -> asked.equals(Optional.of(place.word))).findFirst().orElse(HERE);
    }

    List<String> chooseWith(Optional<String> device) {
        return device.map(named -> List.of(runSwitch, "--device", named)).orElse(List.of(runSwitch));
    }

    boolean isOpenedByUser() {
        return this == PAGE;
    }

    Duration longestStart() {
        return longestStart;
    }
}
