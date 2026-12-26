package dev.jebol.devtools.llm;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AnAppsAiSettingsAreKeptWithItTest {

    private static final List<String> DEVTOOLS = List.of("/jdk/bin/java", "-jar", "/tools/jebol-devtools.jar");

    @TempDir
    Path app;

    @Test
    @DisplayName("an app nobody has chosen for refuses nothing to the LLM that a person connected")
    void refusesNothingUnlessChosen() {
        AiSettings settings = AiSettings.readFrom(app);

        assertThat(AiSettings.isChosenFor(app)).isFalse();
        for (Ability each : Ability.values()) {
            assertThat(settings.explainRefusal(each)).isEmpty();
        }
    }

    @Test
    @DisplayName("what is chosen is written in the app's folder, to be read by a person too, and read back")
    void keepsWhatIsChosen() throws IOException {
        AiSettings chosen = new AiSettings(true, EnumSet.of(Ability.USE, Ability.RUN));

        chosen.writeTo(app);

        assertThat(app.resolve(".jebol/ai.json")).hasContent("""
                {
                  "on": true,
                  "allowed": [
                    "run",
                    "use"
                  ]
                }
                """);
        assertThat(AiSettings.readFrom(app)).isEqualTo(chosen);
        assertThat(chosen.explainRefusal(Ability.USE)).isEmpty();
        assertThat(chosen.explainRefusal(Ability.DEBUG).orElseThrow()).startsWith("debugging it is turned off");
    }

    @Test
    @DisplayName("turned off, every ability is refused with where it is turned on")
    void refusesAllWhenOff() {
        AiSettings off = new AiSettings(false, EnumSet.allOf(Ability.class));

        for (Ability each : Ability.values()) {
            assertThat(off.explainRefusal(each).orElseThrow())
                    .contains("AI is turned off for this app", "dev tools' window", "ai --on");
        }
    }

    @Test
    @DisplayName("settings that cannot be read allow nothing, with why")
    void allowsNothingUnread() throws IOException {
        Files.createDirectories(app.resolve(".jebol"));
        Files.writeString(app.resolve(AiSettings.FILE), "{");

        assertThatThrownBy(() -> AiSettings.readFrom(app)).hasMessageContaining("nothing is allowed");
    }

    @Test
    @DisplayName("an ability named by a newer version of the dev tools is passed over")
    void passesOverUnknownAbilities() throws IOException {
        Files.createDirectories(app.resolve(".jebol"));
        Files.writeString(app.resolve(AiSettings.FILE), """
                {"on":true,"allowed":["fly","run"]}""");

        assertThat(AiSettings.readFrom(app).allowed()).isEqualTo(Set.of(Ability.RUN));
    }

    @Test
    @DisplayName("the file that connects an LLM names Java and the jar")
    void writesTheConnectingFile() {
        assertThat(ConnectingFile.in(app).explainWhyNotWritten(DEVTOOLS)).isEmpty();

        assertThat(app.resolve(".mcp.json")).hasContent("""
                {
                  "mcpServers": {
                    "jebol": {
                      "command": "/jdk/bin/java",
                      "args": [
                        "-jar",
                        "/tools/jebol-devtools.jar",
                        "mcp"
                      ]
                    }
                  }
                }
                """);
    }

    @Test
    @DisplayName("the other servers in that file stay, and one that connects already is not written again")
    void keepsOtherServers() throws IOException {
        Path file = Files.writeString(app.resolve(".mcp.json"), """
                {"mcpServers":{"other":{"command":"other","env":{}}},"more":[1,true]}""");

        ConnectingFile.in(app).explainWhyNotWritten(DEVTOOLS);

        assertThat(Files.readString(file)).contains("other", "env", "more", "jebol-devtools.jar");
        String asOneLine = Files.readString(file).replaceAll("\\s+", "");
        Files.writeString(file, asOneLine);
        ConnectingFile.in(app).explainWhyNotWritten(DEVTOOLS);
        assertThat(file).hasContent(asOneLine);
    }

    @Test
    @DisplayName("one that cannot be read is left as it is, and what it needs is told")
    void leavesWhatItCannotRead() throws IOException {
        Path file = Files.writeString(app.resolve(".mcp.json"), "{ // mine");

        assertThat(ConnectingFile.in(app).explainWhyNotWritten(DEVTOOLS).orElseThrow())
                .contains("was left as it is", "jebol-devtools.jar");
        assertThat(file).hasContent("{ // mine");
    }
}
