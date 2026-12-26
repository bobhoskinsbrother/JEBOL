package dev.jebol.application;

import dev.jebol.adapter.host.ClasspathFiles;
import dev.jebol.adapter.host.FileSystemPort;
import dev.jebol.domain.host.FilePort;
import dev.jebol.domain.render.Colour;
import dev.jebol.domain.render.DefaultFontRenderer;
import dev.jebol.domain.render.FontFamily;
import dev.jebol.domain.render.TestFont;
import dev.jebol.domain.render.TextExtent;
import dev.jebol.domain.render.TextRun;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.data.Offset.offset;

class DefaultFontTest {

    private static final String WHERE_THE_CARRIED_FONT_SITS =
            "/dev/jebol/fonts/NotoSans-Regular.ttf";

    @Test
    @DisplayName("the bytes come from the port, so a build carrying another font measures differently")
    void readsThroughThePort(@TempDir Path build) throws IOException {
        DefaultFont font = DefaultFont.readFrom(aBuildWhoseFontIs(build, TestFont.bytes()));

        assertThat(font.renderer().familyName()).isEqualTo("Test Sans");
        assertThat(extentOf(font.renderer(), "AB", 12).wide()).isCloseTo(9.6, offset(1e-9));
        assertThat(extentOf(font.renderer(), "AB", 12).wide())
                .isNotCloseTo(extentOf(carriedFont(), "AB", 12).wide(), offset(1e-3));
    }

    @Test
    @DisplayName("the font this build carries reads, and says which family it is")
    void readsTheCarriedFont() {
        assertThat(DefaultFont.readFrom(new ClasspathFiles()).renderer().familyName())
                .isEqualTo("Noto Sans");
    }

    @Test
    @DisplayName("a fixed-width run is measured by the fixed-width font the build carries: every character as wide as the next")
    void measuresAFixedWidthRunInItsOwnFont() {
        DefaultFont font = DefaultFont.readFrom(new ClasspathFiles());

        assertThat(widthOf(font, "iiii", FontFamily.FIXED_WIDTH)).isPositive()
                .isEqualTo(widthOf(font, "WWWW", FontFamily.FIXED_WIDTH))
                .isEqualTo(widthOf(font, "a é", FontFamily.FIXED_WIDTH) * 4 / 3, offset(1e-9));
        assertThat(widthOf(font, "iiii", FontFamily.PROPORTIONAL))
                .isLessThan(widthOf(font, "WWWW", FontFamily.PROPORTIONAL));
    }

    @Test
    @DisplayName("the two fonts' bytes are handed out apart, each a font of its own")
    void handsOutEachFontsBytes() {
        DefaultFont font = DefaultFont.readFrom(new ClasspathFiles());

        assertThat(DefaultFontRenderer.readFrom(font.readFontBytes(FontFamily.PROPORTIONAL)).familyName())
                .isEqualTo("Noto Sans");
        assertThat(DefaultFontRenderer.readFrom(font.readFontBytes(FontFamily.FIXED_WIDTH)).familyName())
                .isEqualTo("Noto Sans Mono");
    }

    private static double widthOf(DefaultFont font, String text, FontFamily family) {
        return font.measurement().textExtent(
                new TextRun(text, Colour.BLACK, 12, false, false, 0, family)).wide();
    }

    @Test
    @DisplayName("a port with no font behind it fails the read, naming the font the build promises")
    void refusesAMissingFont() {
        assertThatThrownBy(() -> DefaultFont.readFrom(FilePort.none()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining(WHERE_THE_CARRIED_FONT_SITS);
    }

    @Test
    @DisplayName("the bytes are handed out as a copy, so changing one cannot spoil the next")
    void handsOutCopies(@TempDir Path build) throws IOException {
        DefaultFont font = DefaultFont.readFrom(aBuildWhoseFontIs(build, TestFont.bytes()));

        font.readFontBytes(FontFamily.PROPORTIONAL)[1] = 0;

        assertThat(font.readFontBytes(FontFamily.PROPORTIONAL)[1]).isNotZero();
    }

    private static FilePort aBuildWhoseFontIs(Path build, byte[] fontBytes) throws IOException {
        Path where = build.resolve(WHERE_THE_CARRIED_FONT_SITS.substring(1));
        Files.createDirectories(where.getParent());
        Files.write(where, fontBytes);
        return FileSystemPort.rootFileSystem(build);
    }

    private static DefaultFontRenderer carriedFont() {
        return DefaultFont.readFrom(new ClasspathFiles()).renderer();
    }

    private static TextExtent extentOf(DefaultFontRenderer font, String text, double size) {
        return font.measure().textExtent(
                new TextRun(text, Colour.BLACK, size, false, false));
    }
}
