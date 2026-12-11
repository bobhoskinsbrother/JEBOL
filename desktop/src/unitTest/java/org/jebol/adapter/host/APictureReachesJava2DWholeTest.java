package org.jebol.adapter.host;

import org.jebol.domain.value.ImageStorage;
import org.jebol.domain.value.ImageValue;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.awt.image.BufferedImage;

import static org.assertj.core.api.Assertions.assertThat;

class APictureReachesJava2DWholeTest {

    private static ImageValue threeByTwo() {
        byte[] pixels = {
                (byte) 255, 0, 0, (byte) 255,   0, (byte) 255, 0, (byte) 255,   0, 0, (byte) 255, (byte) 255,
                10, 20, 30, 0,   (byte) 200, (byte) 150, 100, (byte) 128,   1, 2, 3, 4,
        };
        return new ImageValue(ImageStorage.holding(3, 2, pixels), 1);
    }

    @Test
    @DisplayName("every pixel arrives at its place with its red, green, blue and opacity")
    void everyPixelArrives() {
        BufferedImage drawn = Java2DSurface.asAwtImage(threeByTwo());

        assertThat(drawn.getWidth()).isEqualTo(3);
        assertThat(drawn.getHeight()).isEqualTo(2);
        assertThat(drawn.getRGB(0, 0)).isEqualTo(0xFFFF0000);
        assertThat(drawn.getRGB(1, 0)).isEqualTo(0xFF00FF00);
        assertThat(drawn.getRGB(2, 0)).isEqualTo(0xFF0000FF);
        assertThat(drawn.getRGB(0, 1)).isEqualTo(0x000A141E);
        assertThat(drawn.getRGB(1, 1)).isEqualTo(0x80C89664);
        assertThat(drawn.getRGB(2, 1)).isEqualTo(0x04010203);
    }

    @Test
    @DisplayName("an image at a later position is drawn from there, its first pixels left clear")
    void anImageAtALaterPositionIsDrawnFromThere() {
        BufferedImage drawn = Java2DSurface.asAwtImage(threeByTwo().atIndex(2));

        assertThat(drawn.getRGB(0, 0)).isEqualTo(0xFF00FF00);
        assertThat(drawn.getRGB(1, 0)).isEqualTo(0xFF0000FF);
        assertThat(drawn.getRGB(2, 1)).isZero();
    }
}
