package dev.jebol.devtools;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class EachExtensionSaysWhereItIsAvailableTest {

    private static final List<String> NEEDING_NO_LIBRARY = List.of("blend2d", "blurhash", "brotli", "bzip2", "deflate",
            "easing", "mathpresso", "zlib-ng", "zstd");

    @ParameterizedTest
    @EnumSource(names = {"LINUX", "MACOS", "WINDOWS"})
    @DisplayName("a desktop has all twelve")
    void aDesktopHasAll(Platform desktop) {
        assertThat(KnownExtensions.names()).hasSize(12).allMatch(name -> KnownExtensions.isAvailable(name, desktop));
    }

    @Test
    @DisplayName("the web has all but postgres and vault, Android sqlite alone, and iOS none")
    void theOthersHaveFewer() {
        assertThat(KnownExtensions.names()).filteredOn(name -> KnownExtensions.isAvailable(name, Platform.WEB))
                .containsExactlyInAnyOrderElementsOf(KnownExtensions.names().stream()
                        .filter(name -> !List.of("postgres", "vault").contains(name)).toList())
                .containsAll(NEEDING_NO_LIBRARY);
        assertThat(KnownExtensions.names()).filteredOn(name -> KnownExtensions.isAvailable(name, Platform.ANDROID))
                .containsExactly("sqlite");
        assertThat(KnownExtensions.names()).noneMatch(name -> KnownExtensions.isAvailable(name, Platform.IOS));
    }

    @Test
    @DisplayName("each one a platform cannot have is named with the platforms that can, and one it can have is not")
    void theMissingAreNamed() {
        assertThat(KnownExtensions.explainMissing(List.of("sqlite", "postgres", "brotli"), Platform.ANDROID))
                .containsExactly(
                        "requires: postgres is not available on Android, only on Linux, macOS and Windows",
                        "requires: brotli is not available on Android, only on the web, Linux, macOS and Windows");
        assertThat(KnownExtensions.explainMissing(List.of("sqlite"), Platform.IOS)).containsExactly(
                "requires: sqlite is not available on iOS, only on the web, Android, Linux, macOS and Windows");
        assertThat(KnownExtensions.explainMissing(List.of("sqlite", "postgres"), Platform.LINUX)).isEmpty();
    }
}
