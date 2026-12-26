package dev.jebol.devtools;

import org.gradle.testkit.runner.BuildResult;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class EachPlatformsProjectIsGeneratedOnceTest {

    @TempDir
    Path directory;

    @Test
    @DisplayName("generateProjects writes a project for each platform into the app's directory, each with its own files folder")
    void eachPlatformGetsAProject() {
        AnAppBuild build = AnAppBuild.of(ATestApp.smallestIn(directory));

        build.run("generateProjects");

        for (String platform : new String[]{"web", "android", "ios", "linux", "macos", "windows"}) {
            assertThat(directory.resolve(platform)).isDirectory();
            assertThat(directory.resolve(platform).resolve("files")).isDirectory();
        }
        assertThat(directory.resolve("web/index.html")).isRegularFile();
        assertThat(directory.resolve("web/manifest.webmanifest")).isRegularFile();
        assertThat(directory.resolve("linux/app.desktop")).isRegularFile();
        assertThat(directory.resolve("macos/Info.plist")).isRegularFile();
        assertThat(directory.resolve("windows/os-condition.wxf")).isRegularFile();
        assertThat(directory.resolve("ios/App.xcodeproj/project.pbxproj")).isRegularFile();
        assertThat(directory.resolve("ios/App.xcodeproj/xcshareddata/xcschemes/App.xcscheme")).isRegularFile();
        assertThat(directory.resolve("ios/Sources/App.swift")).isRegularFile();
        assertThat(directory.resolve("ios/carry-jebol.sh")).isRegularFile();
    }

    @Test
    @DisplayName("the iOS project builds JebolRuntime's scene, and reads its Info.plist, runtime and app from the folder the build tools give it")
    void theIosProjectReadsItsWorkFolder() {
        AnAppBuild build = AnAppBuild.of(ATestApp.smallestIn(directory));

        build.run("generateProjects");

        assertThat(build.read("ios/Sources/App.swift")).contains("JebolRuntime.install()").contains("JebolScene()");
        assertThat(build.read("ios/App.xcodeproj/project.pbxproj"))
                .contains("$(JEBOL_WORK)/Info.plist")
                .contains("$(JEBOL_WORK)/runtime/$(PLATFORM_NAME)")
                .contains("carry-jebol.sh");
        assertThat(build.read("ios/Info.plist"))
                .contains("${jebol.identity}.refresh")
                .contains("${jebol.iosUsageStrings}")
                .doesNotContain("com.example.notes");
    }

    @Test
    @DisplayName("the iOS project's carry script is valid bash, and outside the build tools it stops saying what builds it")
    void theCarryScriptIsValidAndNeedsItsWorkFolder() throws Exception {
        AnAppBuild.of(ATestApp.smallestIn(directory)).run("generateProjects");
        Path script = directory.resolve("ios/carry-jebol.sh");

        Process checked = new ProcessBuilder("bash", "-n", script.toString()).redirectErrorStream(true).start();
        String checking = new String(checked.getInputStream().readAllBytes());
        assertThat(checked.waitFor()).as(checking).isZero();
        ProcessBuilder outside = new ProcessBuilder("bash", script.toString()).redirectErrorStream(true);
        outside.environment().remove("JEBOL_WORK");
        Process ran = outside.start();
        String said = new String(ran.getInputStream().readAllBytes());
        assertThat(ran.waitFor()).isEqualTo(1);
        assertThat(said).contains("built by jebol-devtools");
    }

    @Test
    @DisplayName("the Windows installer's Start-menu shortcut carries the app's identity as its AppUserModelID, which jpackage cannot set")
    void theWindowsShortcutCarriesTheIdentity() {
        AnAppBuild build = AnAppBuild.of(ATestApp.smallestIn(directory));

        build.run("generateProjects");

        assertThat(build.read("windows/os-condition.wxf"))
                .contains("""
                        <ShortcutProperty Key="System.AppUserModel.ID" Value="${jebol.identity}"/>""")
                .contains("ProgramMenuFolder")
                .contains("""
                        <ComponentGroup Id="FragmentOsCondition">""");
        assertThat(build.read("windows/overrides.wxi"))
                .contains("<?undef JpInstallerVersion?>")
                .contains("""
                        <?define JpInstallerVersion="500"?>""");
    }

    @Test
    @DisplayName("the Windows uninstaller removes the AppUserModelID and the activator the app registered as it ran")
    void theWindowsUninstallerRemovesTheRegistration() {
        AnAppBuild build = AnAppBuild.of(ATestApp.smallestIn(directory));

        build.run("generateProjects");

        assertThat(build.read("windows/os-condition.wxf"))
                .contains("""
                        <RemoveRegistryKey Id="JebolAppUserModelIdRemoved" Root="HKCU" \
                        Key="Software\\Classes\\AppUserModelId\\${jebol.identity}" Action="removeOnUninstall"/>""")
                .contains("""
                        <RemoveRegistryKey Id="JebolToastActivatorRemoved" Root="HKCU" \
                        Key="Software\\Classes\\CLSID\\${jebol.activator}" Action="removeOnUninstall"/>""");
    }

    @Test
    @DisplayName("a project that is there is the developer's: generating again leaves an edited one exactly as it was")
    void anEditedProjectIsLeftAlone() throws Exception {
        AnAppBuild build = AnAppBuild.of(ATestApp.smallestIn(directory));
        build.run("generateProjects");
        Files.writeString(directory.resolve("web/index.html"), "<p>mine</p>");
        Files.delete(directory.resolve("linux/app.desktop"));

        build.run("generateProjects");

        assertThat(directory.resolve("web/index.html")).hasContent("<p>mine</p>");
        assertThat(directory.resolve("linux/app.desktop")).doesNotExist();
    }

    @Test
    @DisplayName("a generated project holds no shared value: the title, the identity and the version stay placeholders")
    void aProjectHoldsNoSharedValue() {
        AnAppBuild build = AnAppBuild.of(ATestApp.smallestIn(directory));

        build.run("generateProjects");

        assertThat(build.read("web/manifest.webmanifest")).contains("${jebol.title}").doesNotContain("Notes");
        assertThat(build.read("macos/Info.plist")).contains("${jebol.identity}").doesNotContain("com.example.notes");
    }

    @Test
    @DisplayName("a wrong app.reb is reported whole, and nothing is generated")
    void aWrongAppRebGeneratesNothing() {
        AnAppBuild build = AnAppBuild.of(ATestApp.smallestIn(directory).withAppReb("""
                title: "Notes"
                id: notes
                version: 1.2.3
                """));

        BuildResult failed = build.fail("generateProjects");

        assertThat(failed.getOutput())
                .contains("id: expected a word of two or more dotted parts, like com.example.notes")
                .contains("build: expected an integer!")
                .contains("icon: expected a file! naming a square PNG of at least 1024 pixels")
                .contains("contact: expected an email!");
        assertThat(directory.resolve("web")).doesNotExist();
    }
}
