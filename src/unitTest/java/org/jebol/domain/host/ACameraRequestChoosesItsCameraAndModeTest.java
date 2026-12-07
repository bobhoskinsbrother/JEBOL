package org.jebol.domain.host;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ACameraRequestChoosesItsCameraAndModeTest {

    private static final CameraDevice LAPTOP = new CameraDevice(1, "Integrated", CameraFacing.EXTERNAL);
    private static final CameraDevice SELFIE = new CameraDevice(2, "Selfie", CameraFacing.FRONT);
    private static final CameraDevice MAIN = new CameraDevice(3, "Main", CameraFacing.BACK);
    private static final CameraDevice WIDE = new CameraDevice(4, "Wide", CameraFacing.BACK);
    private static final List<CameraDevice> FOUR = List.of(LAPTOP, SELFIE, MAIN, WIDE);

    private static CameraRequest named(String... words) {
        return CameraRequest.fromWords(List.of(words)).orElseThrow();
    }

    @Nested
    @DisplayName("the word after the scheme")
    class TheWord {

        @Test
        @DisplayName("no word is the system's first camera")
        void noWord() {
            assertThat(named().choose(FOUR)).contains(LAPTOP);
        }

        @Test
        @DisplayName("a number is the camera at that place in the list, counted from 1")
        void number() {
            assertThat(named("1").choose(FOUR)).contains(LAPTOP);
            assertThat(named("3").choose(FOUR)).contains(MAIN);
        }

        @Test
        @DisplayName("front and back are the first camera facing that way")
        void facing() {
            assertThat(named("front").choose(FOUR)).contains(SELFIE);
            assertThat(named("back").choose(FOUR)).contains(MAIN);
        }

        @Test
        @DisplayName("a camera the machine does not have is chosen as nothing")
        void absent() {
            assertThat(named("5").choose(FOUR)).isEmpty();
            assertThat(named("front").choose(List.of(LAPTOP, MAIN))).isEmpty();
            assertThat(named().choose(List.of())).isEmpty();
        }

        @Test
        @DisplayName("zero, a negative, another word or two words are no request at all")
        void otherWords() {
            for (List<String> words : List.of(List.of("0"), List.of("-1"), List.of("side"), List.of("2", "front"),
                    List.of("front", "back"), List.of("1.5"), List.of("99999"))) {
                assertThat(CameraRequest.fromWords(words)).as(words.toString()).isEmpty();
            }
        }
    }

    @Nested
    @DisplayName("the nearest mode")
    class TheNearestMode {

        private static final List<CameraMode> WEBCAM = List.of(
                new CameraMode(new FrameSize(640, 480), 30),
                new CameraMode(new FrameSize(640, 480), 15),
                new CameraMode(new FrameSize(1280, 720), 30),
                new CameraMode(new FrameSize(1280, 720), 10),
                new CameraMode(new FrameSize(1920, 1080), 5));

        @Test
        @DisplayName("nothing asked is the mode nearest 1280x720 at 30 a second")
        void nothingAsked() {
            assertThat(CameraMode.chooseNearest(WEBCAM, named()))
                    .isEqualTo(new CameraMode(new FrameSize(1280, 720), 30));
        }

        @Test
        @DisplayName("a size the camera has is given, and the rate is chosen among that size's modes")
        void exactSize() {
            assertThat(CameraMode.chooseNearest(WEBCAM, named().withSize(new FrameSize(1920, 1080)).withRate(30)))
                    .isEqualTo(new CameraMode(new FrameSize(1920, 1080), 5));
            assertThat(CameraMode.chooseNearest(WEBCAM, named().withSize(new FrameSize(640, 480)).withRate(12)))
                    .isEqualTo(new CameraMode(new FrameSize(640, 480), 15));
        }

        @Test
        @DisplayName("a size it lacks is the one nearest in area")
        void nearestArea() {
            assertThat(CameraMode.chooseNearest(WEBCAM, named().withSize(new FrameSize(800, 600))).size())
                    .isEqualTo(new FrameSize(640, 480));
            assertThat(CameraMode.chooseNearest(WEBCAM, named().withSize(new FrameSize(4000, 3000))).size())
                    .isEqualTo(new FrameSize(1920, 1080));
        }

        @Test
        @DisplayName("two sizes as near in area are told apart by width")
        void equalAreas() {
            List<CameraMode> twoShapes = List.of(new CameraMode(new FrameSize(400, 100), 30),
                    new CameraMode(new FrameSize(100, 400), 30));
            assertThat(CameraMode.chooseNearest(twoShapes, named().withSize(new FrameSize(150, 266))).size())
                    .isEqualTo(new FrameSize(100, 400));
        }

        @Test
        @DisplayName("two rates as near are told apart by the faster")
        void equalRates() {
            List<CameraMode> twoRates = List.of(new CameraMode(new FrameSize(640, 480), 20),
                    new CameraMode(new FrameSize(640, 480), 40));
            assertThat(CameraMode.chooseNearest(twoRates, named().withSize(new FrameSize(640, 480))).rate())
                    .isEqualTo(40);
        }

        @Test
        @DisplayName("a camera with no modes has nothing to give")
        void noModes() {
            assertThatThrownBy(() -> CameraMode.chooseNearest(List.of(), named()))
                    .isInstanceOf(IllegalArgumentException.class);
        }
    }

    @Test
    @DisplayName("a request keeps its camera when a size and rate are added to it")
    void keepsItsCamera() {
        CameraRequest asked = named("front").withSize(new FrameSize(320, 240)).withRate(15);
        assertThat(asked.choose(FOUR)).contains(SELFIE);
        assertThat(asked.size()).isEqualTo(Optional.of(new FrameSize(320, 240)));
        assertThat(asked.rate().getAsDouble()).isEqualTo(15);
    }
}
