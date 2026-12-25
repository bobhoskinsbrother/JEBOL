package org.jebol.devtools;

import java.io.IOException;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;

public record IosSigning(String team, String exportMethod) {

    public static final String FILE = "ios-signing.properties";
    public static final String TEAM_VARIABLE = "JEBOL_IOS_TEAM";
    public static final String EXPORT_METHOD_VARIABLE = "JEBOL_IOS_EXPORT_METHOD";
    public static final String DEFAULT_EXPORT_METHOD = "release-testing";

    public static Optional<IosSigning> read(Path appDirectory, Map<String, String> environment) {
        Properties written = new Properties();
        Path file = appDirectory.resolve(FILE);
        if (Files.isRegularFile(file)) {
            try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                written.load(reader);
            } catch (IOException unreadable) {
                throw new UncheckedIOException(unreadable);
            }
        }
        Optional<String> team = given(environment.get(TEAM_VARIABLE)).or(() -> given(written.getProperty("team")));
        String method = given(environment.get(EXPORT_METHOD_VARIABLE))
                .or(() -> given(written.getProperty("exportMethod")))
                .orElse(DEFAULT_EXPORT_METHOD);
        return team.map(own -> new IosSigning(own, method));
    }

    private static Optional<String> given(String value) {
        return Optional.ofNullable(value).map(String::strip).filter(text -> !text.isEmpty());
    }
}
