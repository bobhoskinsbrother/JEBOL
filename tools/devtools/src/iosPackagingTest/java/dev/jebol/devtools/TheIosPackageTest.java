package dev.jebol.devtools;

import org.gradle.testkit.runner.BuildResult;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(900)
class TheIosPackageTest {

    private static final String APP = "build/jebol/ios/package/com.example.notes-1.2.3-debug.app";

    @TempDir
    static Path shared;

    private static AnAppBuild complete;
    private static BuildResult made;

    @BeforeAll
    static void packageTheCompleteApp() {
        complete = AnAppBuild.of(ATestApp.completeRequiring(shared.resolve("complete"), ""));
        made = complete.run("packageIos");
    }

    private static Path app() {
        return complete.directory().resolve(APP);
    }

    private static String run(String... command) throws IOException, InterruptedException {
        Process running = new ProcessBuilder(command).redirectErrorStream(true).start();
        String output = new String(running.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        assertThat(running.waitFor()).as(String.join(" ", command) + "\n" + output).isZero();
        return output;
    }

    private static String plistValue(String key) throws IOException, InterruptedException {
        return run("plutil", "-extract", key, "raw", "-o", "-", app().resolve("Info.plist").toString()).strip();
    }

    @Test
    @DisplayName("a dev build is a simulator app carrying the identity, the version and build, and the name from app.reb")
    void theAppCarriesTheDeclaration() throws Exception {
        assertThat(plistValue("CFBundleIdentifier")).isEqualTo("com.example.notes");
        assertThat(plistValue("CFBundleShortVersionString")).isEqualTo("1.2.3");
        assertThat(plistValue("CFBundleVersion")).isEqualTo("7");
        assertThat(plistValue("CFBundleDisplayName")).isEqualTo("Notes");
        assertThat(run("plutil", "-extract", "DTPlatformName", "raw", "-o", "-",
                app().resolve("Info.plist").toString()).strip()).isEqualTo("iphonesimulator");
        assertThat(made.getOutput()).contains("built for the simulator");
    }

    @Test
    @DisplayName("the app carries its own scripts with app.json, the runtime framework with its font, and its icons")
    void theAppCarriesItsScriptsRuntimeAndIcons() throws Exception {
        assertThat(app().resolve("jebol-app/main.reb")).isRegularFile();
        String described = Files.readString(app().resolve("jebol-app/app.json"));
        assertThat(described).contains("main.reb").contains("0.120.215");
        assertThat(app().resolve("Frameworks/JebolRuntime.framework/JebolRuntime")).isRegularFile();
        assertThat(app().resolve("Frameworks/JebolRuntime.framework/NotoSans-Regular.ttf")).isRegularFile();
        for (String icon : List.of("AppIcon60x60@2x.png", "AppIcon60x60@3x.png", "AppIcon76x76@2x~ipad.png",
                "AppIcon83.5x83.5@2x~ipad.png")) {
            assertThat(app().resolve(icon)).isRegularFile();
        }
        assertThat(run("otool", "-L", app().resolve("App").toString()))
                .contains("@rpath/JebolRuntime.framework/JebolRuntime");
    }

    @Test
    @DisplayName("the app holds the licences of JEBOL, of the work in it and of its fonts")
    void holdsItsLicences() {
        for (String licence : List.of("JEBOL-LICENSE.txt", "JEBOL-NOTICE.txt", "NotoSans-OFL.txt")) {
            assertThat(app().resolve("jebol-app/jebol-licences").resolve(licence)).isNotEmptyFile();
        }
    }

    @Test
    @DisplayName("an app that says product: core links the smaller runtime")
    void aCoreAppLinksTheSmallerRuntime(@TempDir Path directory) throws IOException {
        AnAppBuild core = AnAppBuild.of(ATestApp.smallestIn(directory)
                .withAppReb(ATestApp.SMALLEST_APP_REB + "product: core\n"));
        core.run("packageIos");

        String runtime = "Frameworks/JebolRuntime.framework/JebolRuntime";
        assertThat(Files.size(core.directory().resolve(APP).resolve(runtime)))
                .isPositive()
                .isLessThan(Files.size(app().resolve(runtime)));
    }

    @Test
    @DisplayName("each use app.reb declares becomes the string iOS asks with, and background refresh is permitted under the app's own identity")
    void eachUseBecomesItsUsageString() throws Exception {
        assertThat(plistValue("NSCameraUsageDescription")).isEqualTo("Notes attaches a photo to a note");
        assertThat(run("plutil", "-p", app().resolve("Info.plist").toString()))
                .doesNotContain("NSLocationWhenInUseUsageDescription")
                .contains("com.example.notes.refresh")
                .contains("com.example.notes.continued.*");
    }

    @Test
    @DisplayName("jebol-devtools.jar alone writes an app and packages it, with no Gradle of the app's own")
    void theJarAlonePackages(@TempDir Path directory) throws Exception {
        TheDevtoolsJar devtools = TheDevtoolsJar.aloneIn(directory.resolve("downloads"));
        devtools.run(directory, "new", "my-notes", "--ios");

        String said = devtools.run(directory.resolve("my-notes"), "package");

        Path made = directory.toRealPath()
                .resolve("my-notes/build/jebol/ios/package/com.example.mynotes-1.0.0-debug.app");
        assertThat(said).contains("made " + made);
        assertThat(made.resolve("jebol-app/main.reb")).isRegularFile();
    }

    @Test
    @DisplayName("a release build with no Apple developer team named refuses, saying where to name one")
    void aReleaseWithNoTeamRefuses(@TempDir Path directory) {
        BuildResult refused = AnAppBuild.of(ATestApp.smallestIn(directory)).fail("packageIos", "-Pjebol.release=true");

        assertThat(refused.getOutput())
                .contains("a release build is signed by your own Apple developer team")
                .contains(IosSigning.FILE)
                .contains(IosSigning.TEAM_VARIABLE);
    }

    @Test
    @DisplayName("the generated ios/ project holds no shared value: the identity stays in app.reb")
    void theProjectHoldsNoSharedValue() throws IOException {
        for (String file : List.of("ios/App.xcodeproj/project.pbxproj", "ios/Info.plist", "ios/Sources/App.swift")) {
            assertThat(Files.readString(complete.directory().resolve(file))).as(file).doesNotContain("com.example.notes");
        }
    }
}
