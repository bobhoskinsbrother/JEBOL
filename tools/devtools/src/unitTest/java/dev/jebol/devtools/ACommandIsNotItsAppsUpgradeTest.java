package dev.jebol.devtools;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;

class ACommandIsNotItsAppsUpgradeTest {

    @TempDir
    Path directory;

    private AppDeclaration declare(String appReb) {
        return ((AppReb.Declared) AppReb.read(ATestApp.completeIn(directory).withAppReb(appReb).directory())).declaration();
    }

    @Test
    @DisplayName("an app and its command have two upgrade codes, so Windows keeps both when a user installs both")
    void hasItsOwnCode() {
        AppDeclaration declaration = declare(ATestApp.COMPLETE_APP_REB);

        assertThat(PackageWinget.commandUpgradeCode(declaration)).isNotEqualTo(PackageWindows.upgradeCode(declaration));
    }

    @Test
    @DisplayName("a command's next version has the same upgrade code")
    void keepsItsCode() {
        String first = PackageWinget.commandUpgradeCode(declare(ATestApp.COMPLETE_APP_REB));
        String next = PackageWinget.commandUpgradeCode(
                declare(ATestApp.COMPLETE_APP_REB.replace("1.2.3", "1.3.0").replace("7", "8")));

        assertThat(next).isEqualTo(first);
    }

    @Test
    @DisplayName("a command named as its app is has a folder of its own, where removing one leaves the other")
    void hasItsOwnFolder() {
        AppDeclaration declaration = declare(ATestApp.COMPLETE_APP_REB + "command: notes\n");

        assertThat(PackageWinget.installFolder(declaration)).isEqualTo("Programs\\notes")
                .isNotEqualToIgnoringCase(declaration.title());
    }
}
