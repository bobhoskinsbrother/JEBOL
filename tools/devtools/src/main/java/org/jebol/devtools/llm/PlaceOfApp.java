package org.jebol.devtools.llm;

import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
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

    List<String> commandToRun(List<String> devtools, Path folder, Optional<String> device) {
        List<String> command = new ArrayList<>(devtools);
        command.addAll(List.of("run", "--debug-port", "0", runSwitch));
        device.ifPresent(named -> command.addAll(List.of("--device", named)));
        command.add(folder.toString());
        return command;
    }

    boolean isOpenedByUser() {
        return this == PAGE;
    }

    Duration longestStart() {
        return longestStart;
    }
}
