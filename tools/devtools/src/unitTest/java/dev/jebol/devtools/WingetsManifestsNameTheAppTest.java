package dev.jebol.devtools;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class WingetsManifestsNameTheAppTest {

    private static final String CHECKSUM = "0a1b2c";
    private static final String UPGRADE_CODE = "0f1e2d3c-4b5a-6978-8796-a5b4c3d2e1f0";
    private static final String ADDRESS = "https://example.com/notes/v1.2.3/notes-cli-1.2.3-x64.msi";

    @TempDir
    Path directory;

    private WingetManifests manifestsOf(String appReb) {
        ATestApp app = ATestApp.completeIn(directory).withAppReb(appReb);
        AppReb.Reading read = AppReb.read(app.directory());
        assertThat(read).isInstanceOf(AppReb.Declared.class);
        return new WingetManifests(((AppReb.Declared) read).declaration(), ADDRESS, CHECKSUM, UPGRADE_CODE, "x64",
                List.of());
    }

    private WingetManifests manifests() {
        return manifestsOf(ATestApp.COMPLETE_APP_REB + """
                command: notes-cli
                licence: "MIT"
                """);
    }

    private WingetManifests manifestsBy(String publisher, String title) {
        return manifestsOf(ATestApp.COMPLETE_APP_REB.replace("""
                "Example Ltd"
                """, "{" + publisher + "}\n").replace("""
                "Notes"
                """, "{" + title + "}\n") + "command: notes-cli\nlicence: {MIT}\n");
    }

    @Test
    @DisplayName("the package is the publisher's name and the app's, and its folder is where Microsoft's repository keeps it")
    void namesThePackage() {
        assertThat(manifests().identifier()).isEqualTo("ExampleLtd.Notes");
        assertThat(manifests().folder()).isEqualTo("manifests/e/ExampleLtd/Notes/1.2.3");
    }

    @Test
    @DisplayName("a package that needs others names them for WinGet to install first, and one that needs none says nothing of them")
    void namesWhatItNeeds() {
        WingetManifests alone = manifests();
        WingetManifests needing = new WingetManifests(alone.declaration(), ADDRESS, CHECKSUM, UPGRADE_CODE, "x64",
                List.of("Example.One", "Example.Two"));

        assertThat(needing.installer()).contains("""
                Dependencies:
                  PackageDependencies:
                  - PackageIdentifier: "Example.One"
                  - PackageIdentifier: "Example.Two"
                Installers:
                """);
        assertThat(alone.installer()).doesNotContain("Dependencies");
    }

    @ParameterizedTest(name = "{0} by {1} is {2}")
    @CsvSource(delimiter = '|', value = {
            "Notes & More: 2 | O'Neil, Smith | ONeilSmith.NotesMore2",
            "Überblick       | Müller GmbH   | MüllerGmbH.Überblick",
            "***             | Example Ltd   | ExampleLtd.notes-cli"})
    @DisplayName("what a package's name may not have is left out, and an app with nothing left has its command's")
    void leavesOutWhatANameMayNotHave(String title, String publisher, String identifier) {
        assertThat(manifestsBy(publisher, title).identifier()).isEqualTo(identifier);
    }

    @Test
    @DisplayName("each part of a package's name is at most 32 characters")
    void partsAreShortEnough() {
        assertThat(manifestsBy("A".repeat(40), "Notes").identifier()).isEqualTo("A".repeat(32) + ".Notes");
    }

    @Test
    @DisplayName("the installer is for one user, and is known to Windows by the command's name and its upgrade code")
    void namesTheInstaller() {
        assertThat(manifests().installer()).isEqualTo("""
                # yaml-language-server: $schema=https://aka.ms/winget-manifest.installer.1.10.0.schema.json
                PackageIdentifier: "ExampleLtd.Notes"
                PackageVersion: "1.2.3"
                InstallerType: wix
                Scope: user
                UpgradeBehavior: install
                Commands:
                - "notes-cli"
                AppsAndFeaturesEntries:
                - DisplayName: "notes-cli"
                  Publisher: "Example Ltd"
                  UpgradeCode: "{0F1E2D3C-4B5A-6978-8796-A5B4C3D2E1F0}"
                Installers:
                - Architecture: x64
                  InstallerUrl: "https://example.com/notes/v1.2.3/notes-cli-1.2.3-x64.msi"
                  InstallerSha256: 0A1B2C
                ManifestType: installer
                ManifestVersion: 1.10.0
                """);
    }

    @Test
    @DisplayName("what a person is shown is the app's own, and the command finds it too")
    void saysWhatTheAppIs() {
        assertThat(manifests().locale()).isEqualTo("""
                # yaml-language-server: $schema=https://aka.ms/winget-manifest.defaultLocale.1.10.0.schema.json
                PackageIdentifier: "ExampleLtd.Notes"
                PackageVersion: "1.2.3"
                PackageLocale: en-US
                Publisher: "Example Ltd"
                PackageName: "Notes"
                PackageUrl: "https://example.com/notes"
                License: "MIT"
                ShortDescription: "Quick notes that sync nowhere"
                Moniker: "notes-cli"
                ManifestType: defaultLocale
                ManifestVersion: 1.10.0
                """);
    }

    @Test
    @DisplayName("the version's manifest names the others' language")
    void namesTheVersion() {
        assertThat(manifests().version()).isEqualTo("""
                # yaml-language-server: $schema=https://aka.ms/winget-manifest.version.1.10.0.schema.json
                PackageIdentifier: "ExampleLtd.Notes"
                PackageVersion: "1.2.3"
                DefaultLocale: en-US
                ManifestType: version
                ManifestVersion: 1.10.0
                """);
    }
}
