package dev.jebol.adapter.host;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.awt.Color;
import java.awt.image.BufferedImage;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class JebolIconFromTheSourceTest {

    private final JebolIcon icon = new JebolIcon();

    private Color readTheColourAt(BufferedImage drawn, int across, int down) {
        return new Color(drawn.getRGB(across, down), true);
    }

    @ParameterizedTest(name = "drawn at {0} it is {0} square")
    @ValueSource(ints = {1, 16, 32, 512})
    @DisplayName("it is drawn square, at the size asked for")
    void isSquare(int size) {
        BufferedImage drawn = icon.drawAt(size);

        assertThat(drawn.getWidth()).isEqualTo(size);
        assertThat(drawn.getHeight()).isEqualTo(size);
    }

    @ParameterizedTest(name = "a size of {0} is refused")
    @ValueSource(ints = {0, -1})
    @DisplayName("a size of nothing or less is refused, as there is no picture to draw")
    void refusesASizeOfNothing(int size) {
        assertThatThrownBy(() -> icon.drawAt(size)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("its corners are see-through, so it sits in the dock as a rounded tile")
    void leavesTheCornersSeeThrough() {
        BufferedImage drawn = icon.drawAt(256);

        assertThat(readTheColourAt(drawn, 0, 0).getAlpha()).isZero();
        assertThat(readTheColourAt(drawn, 255, 0).getAlpha()).isZero();
        assertThat(readTheColourAt(drawn, 0, 255).getAlpha()).isZero();
        assertThat(readTheColourAt(drawn, 255, 255).getAlpha()).isZero();
    }

    @Test
    @DisplayName("its middle is solid")
    void fillsTheMiddle() {
        assertThat(readTheColourAt(icon.drawAt(256), 128, 40).getAlpha()).isEqualTo(255);
    }

    @ParameterizedTest(name = "drawn at {0}")
    @ValueSource(ints = {32, 256, 512})
    @DisplayName("it is the O of the logo: a white dot in a white ring, on black, the same in every direction")
    void isTheLogosO(int size) {
        BufferedImage drawn = icon.drawAt(size);
        int middle = size / 2;
        int gap = (int) (size * 0.2);
        int ring = (int) (size * 0.29);
        int tile = (int) (size * 0.38);

        assertThat(readTheColourAt(drawn, middle, middle)).isEqualTo(Color.WHITE);
        for (int[] direction : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
            assertThat(readTheColourFrom(drawn, middle, direction, gap)).isEqualTo(Color.BLACK);
            assertThat(readTheColourFrom(drawn, middle, direction, ring)).isEqualTo(Color.WHITE);
            assertThat(readTheColourFrom(drawn, middle, direction, tile)).isEqualTo(Color.BLACK);
        }
    }

    private Color readTheColourFrom(BufferedImage drawn, int middle, int[] direction, int distance) {
        return readTheColourAt(drawn, middle + direction[0] * distance, middle + direction[1] * distance);
    }

    @Test
    @DisplayName("drawn twice it is the same picture, so the dock and the title bar agree")
    void drawsTheSameEachTime() {
        BufferedImage once = icon.drawAt(64);
        BufferedImage again = icon.drawAt(64);
        for (int down = 0; down < 64; down++) {
            for (int across = 0; across < 64; across++) {
                assertThat(again.getRGB(across, down)).isEqualTo(once.getRGB(across, down));
            }
        }
    }

    @Test
    @DisplayName("the application's name is JEBOL")
    void namesTheApplicationJebol() {
        assertThat(JebolIcon.APPLICATION_NAME).isEqualTo("JEBOL");
    }
}
