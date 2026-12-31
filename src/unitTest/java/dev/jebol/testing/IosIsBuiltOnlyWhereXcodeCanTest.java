package dev.jebol.testing;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import static org.assertj.core.api.Assertions.assertThat;

@RunsOn(value = TestTarget.DESKTOP_LINUX, because = "it runs the build's own script over a stand-in for xcodebuild")
class IosIsBuiltOnlyWhereXcodeCanTest {

    private static final Path SCRIPT = Paths.get("ios/can-build-for-ios.sh").toAbsolutePath();

    @TempDir
    private Path programs;

    @Test
    @DisplayName("a Mac whose Xcode offers a device and a simulator to build for builds iOS")
    void buildsWithThePlatform() throws Exception {
        assertThat(exitCodeWhenXcodeSays(0, """
                \tDestinations compatible with the "JebolRuntime" scheme:
                \t\t{ platform:macOS, arch:arm64, variant:Mac Catalyst, id:00001111, name:My Mac }
                \t\t{ platform:iOS, id:dvtdevice-DVTiPhonePlaceholder-iphoneos:placeholder, name:Any iOS Device }
                \t\t{ platform:iOS Simulator, id:dvtdevice-DVTiOSDeviceSimulatorPlaceholder-iphonesimulator:placeholder, name:Any iOS Simulator Device }
                \t\t{ platform:iOS Simulator, arch:arm64, id:22223333, OS:27.2, name:iPhone 17 }

                \tDestinations incompatible with the "JebolRuntime" scheme:
                \t\t{ platform:macOS, variant:Mac Catalyst, name:Any Mac, error:Any Mac's platform doesn't match }
                """)).isZero();
    }

    @Test
    @DisplayName("a Mac whose Xcode has no iOS platform installed leaves iOS out")
    void leavesOutWithoutThePlatform() throws Exception {
        assertThat(exitCodeWhenXcodeSays(0, """
                \tIneligible destinations for the "JebolRuntime" scheme:
                \t\t{ platform:macOS, arch:x86_64h, id:00001111, name:My Mac, error:My Mac doesn't support any of JebolRuntime.framework's architectures. }
                \t\t{ platform:iOS, id:dvtdevice-DVTiPhonePlaceholder-iphoneos:placeholder, name:Any iOS Device, error:iOS 26.5 is not installed. Please download and install the platform from Xcode > Settings > Components. }
                \t\t{ platform:macOS, variant:Mac Catalyst, name:Any Mac, error:Any Mac's macOS platform doesn't match }
                """)).isNotZero();
    }

    @Test
    @DisplayName("a device to build for is not enough without a simulator, as the runtime is made for both")
    void leavesOutWithoutASimulator() throws Exception {
        assertThat(exitCodeWhenXcodeSays(0, """
                \tDestinations compatible with the "JebolRuntime" scheme:
                \t\t{ platform:iOS, id:dvtdevice-DVTiPhonePlaceholder-iphoneos:placeholder, name:Any iOS Device }
                """)).isNotZero();
    }

    @Test
    @DisplayName("an Xcode that refuses to answer leaves iOS out")
    void leavesOutWhenXcodeRefuses() throws Exception {
        assertThat(exitCodeWhenXcodeSays(69, "")).isNotZero();
    }

    @Test
    @DisplayName("the build asks before it takes iOS in")
    void buildAsksFirst() throws IOException {
        assertThat(Files.readString(Paths.get("settings.gradle.kts"))).contains("ios/can-build-for-ios.sh");
    }

    private int exitCodeWhenXcodeSays(int exitCode, String destinations) throws IOException, InterruptedException {
        Files.writeString(programs.resolve("destinations"), destinations);
        Path xcodebuild = programs.resolve("xcodebuild");
        Files.writeString(xcodebuild, """
                #!/bin/sh
                cat '%s'
                exit %d
                """.formatted(programs.resolve("destinations"), exitCode));
        assertThat(xcodebuild.toFile().setExecutable(true)).isTrue();
        assertThat(SCRIPT).isRegularFile();
        ProcessBuilder asking = new ProcessBuilder("bash", SCRIPT.toString()).redirectErrorStream(true);
        asking.environment().merge("PATH", programs.toString(), (path, first) -> first + ":" + path);
        Process asked = asking.start();
        String printed = new String(asked.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        int answer = asked.waitFor();
        assertThat(printed).isEmpty();
        return answer;
    }
}
