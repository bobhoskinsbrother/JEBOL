package dev.jebol.devtools.llm;

import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

enum PlaceOfApp {
    HERE("here", "on this computer", "--with-editor", Duration.ofSeconds(60)),
    PAGE("page", "in a browser", "--web", Duration.ofSeconds(60)),
    ANDROID("android", "on a phone", "--android", Duration.ofSeconds(180)),
    IOS("ios", "in the simulator", "--ios", Duration.ofSeconds(180));

    private final String word;
    private final String description;
    private final String runSwitch;
    private final Duration longestStart;

    PlaceOfApp(String word, String description, String runSwitch, Duration longestStart) {
        this.word = word;
        this.description = description;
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
        if (this == HERE) {
            command.add("--screen=window");
        }
        device.ifPresent(named -> command.addAll(List.of("--device", named)));
        command.add(folder.toString());
        return command;
    }

    String describe() {
        return description;
    }

    boolean isOpenedByUser() {
        return this == PAGE;
    }

    Duration longestStart() {
        return longestStart;
    }
}
