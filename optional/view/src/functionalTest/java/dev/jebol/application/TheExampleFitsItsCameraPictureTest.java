package dev.jebol.application;

import dev.jebol.domain.host.HostService;
import dev.jebol.domain.host.OutputPort;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Objects;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(60)
class TheExampleFitsItsCameraPictureTest {

    private static final String CAMERA_VIEW = "/examples/an-app-of-ones-own/camera-view.reb";

    private final RecordingScreen screen = RecordingScreen.measure(1024, 768);

    private Interpreter showingCameraView() throws IOException {
        Interpreter interpreter = Interpreter.createOn(
                AnInterpreter.standardPorts().withScreen(screen),
                OutputPort.discard(),
                Bounds.standard()
                        .grant(HostService.WINDOWS)
                        .withTimeLimit(Duration.ofSeconds(50)));
        answerTo(interpreter, carriedSource(CAMERA_VIEW));
        answerTo(interpreter, """
                window: view/no-wait [camera-view 640x480]
                wait [gui-event-port 0]
                styled: func [gob style /local found] [
                    foreach sub any [gob/pane []] [
                        if all [object? sub/data style = select sub/data 'style] [return sub/data]
                        if found: styled sub style [return found]
                    ]
                    none
                ]
                view-face: styled window 'camera-view
                fitted: func [wide high] [
                    show-picture view-face make image! as-pair wide high
                    reduce [
                        to pair! round view-face/facets/fit-from
                        to pair! round view-face/facets/fit-to
                    ]
                ]
                """);
        return interpreter;
    }

    private static String carriedSource(String resource) throws IOException {
        try (InputStream carried = TheExampleFitsItsCameraPictureTest.class.getResourceAsStream(resource)) {
            return new String(Objects.requireNonNull(carried, resource).readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static String answerTo(Interpreter interpreter, String source) {
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    @Test
    @DisplayName("a 1280x720 frame, wider than the 638x478 inside the edge, fills its width and is centred down")
    void aWideFrameFillsTheWidth() throws IOException {
        assertThat(answerTo(showingCameraView(), "fitted 1280 720")).isEqualTo("[0x60 638x418]");
    }

    @Test
    @DisplayName("a 480x640 frame, taller than the box, fills its height and is centred across")
    void aTallFrameFillsTheHeight() throws IOException {
        assertThat(answerTo(showingCameraView(), "fitted 480 640")).isEqualTo("[140x0 498x478]");
    }

    @Test
    @DisplayName("a 320x240 frame, smaller than the box, is drawn larger to fill it")
    void aSmallFrameIsDrawnLarger() throws IOException {
        assertThat(answerTo(showingCameraView(), "fitted 320 240")).isEqualTo("[0x0 638x478]");
    }

    @Test
    @DisplayName("the face's draw block stretches the frame between those two corners, which DELECT puts after image's eight optional slots")
    void theDrawBlockUsesTheCorners() throws IOException {
        Interpreter interpreter = showingCameraView();
        answerTo(interpreter, "fitted 1280 720");

        assertThat(answerTo(interpreter, """
                drawn: find view-face/gob/draw 'image
                reduce [drawn/2/size drawn/10 = view-face/facets/fit-from drawn/11 = view-face/facets/fit-to]"""))
                .isEqualTo("[1280x720 #(true) #(true)]");
    }

    @Test
    @DisplayName("a pinch zooms the frame about the fingers, inside the face, as the image style it comes from does")
    void aPinchZoomsTheFrame() throws IOException {
        Interpreter interpreter = showingCameraView();
        answerTo(interpreter, """
                fitted 1280 720
                do-style view-face 'on-zoom context [data: 2.0  offset: 100x50]""");

        assertThat(answerTo(interpreter, """
                drawn: view-face/gob/draw
                reduce [select drawn 'translate  copy/part next find drawn 'scale 2  pick find drawn 'clip 3]"""))
                .isEqualTo("[-100x-50 [2.0 2.0] 638x478]");
    }
}
