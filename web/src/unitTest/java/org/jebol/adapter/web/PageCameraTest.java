package org.jebol.adapter.web;

import org.jebol.domain.host.CameraDevice;
import org.jebol.domain.host.CameraFacing;
import org.jebol.domain.host.CameraFrame;
import org.jebol.domain.host.CameraFrames;
import org.jebol.domain.host.CameraMode;
import org.jebol.domain.host.CameraPort;
import org.jebol.domain.host.CameraRequest;
import org.jebol.domain.host.CameraStream;
import org.jebol.domain.host.FrameSize;
import org.jebol.domain.host.NewestFrame;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PageCameraTest {

    private static final String RED_PIXEL = "/wAA/w==";
    private static final String BLUE_PIXEL = "AAD//w==";
    private static final CameraFrame RED = new CameraFrame(new FrameSize(1, 1),
            new byte[]{(byte) 255, 0, 0, (byte) 255});
    private static final CameraFrame BLUE = new CameraFrame(new FrameSize(1, 1),
            new byte[]{0, 0, (byte) 255, (byte) 255});

    private final AScriptedPage page = new AScriptedPage();
    private final PageCamera camera = new PageCamera(page);

    private static final class Heard implements CameraFrames {

        private final List<String> heard = new ArrayList<>();

        @Override
        public void arrived(CameraFrame frame) {
            heard.add(frame.equals(RED) ? "red" : frame.equals(BLUE) ? "blue" : "other");
        }

        @Override
        public void lost(String because) {
            heard.add("lost " + because);
        }
    }

    private static CameraRequest frontAt(int width, int height, double rate) {
        return CameraRequest.fromWords(List.of("front")).orElseThrow()
                .withSize(new FrameSize(width, height)).withRate(rate);
    }

    @Test
    @DisplayName("the cameras are the page's, numbered from one in its order, with their facing")
    void listsCameras() {
        page.answering("""
                {"ask":1,"answer":"given","cameras":[{"name":"Front camera","facing":"front"},{"name":"camera 2","facing":"external"}]}""");

        assertThat(camera.cameras()).containsExactly(
                new CameraDevice(1, "Front camera", CameraFacing.FRONT),
                new CameraDevice(2, "camera 2", CameraFacing.EXTERNAL));
        assertThat(page.writeLastAsk()).isEqualTo("""
                {"type":"ask","ask":1,"kind":"camera-list","gesture":false}""");
    }

    @Test
    @DisplayName("a browser with no camera API lists none")
    void noCameraApi() {
        page.answering("""
                {"ask":1,"answer":"refused","why":"this browser has no camera"}""");

        assertThat(camera.cameras()).isEmpty();
    }

    @Test
    @DisplayName("a still asks the page once for the camera, the size and rate, the timeout and the settling")
    void stillAsksOnce() {
        page.answering("""
                {"ask":1,"answer":"given","width":1,"height":1,"octets":"/wAA/w=="}""");

        assertThat(camera.still(frontAt(640, 480, 15), Duration.ofSeconds(30))).isEqualTo(RED);
        assertThat(page.writeLastAsk()).isEqualTo("""
                {"type":"ask","ask":1,"kind":"camera-still","gesture":false,"choice":"front","number":1,\
                "width":640,"height":480,"rate":15.0,"timeout":30000,"settling":500}""");
    }

    @Test
    @DisplayName("a request with no size or rate asks for 1280x720 at 30, and a numbered one says its number")
    void defaultsAndNumber() {
        page.answering("""
                {"ask":1,"answer":"given","width":1,"height":1,"octets":"/wAA/w=="}""");

        camera.still(CameraRequest.fromWords(List.of("2")).orElseThrow(), Duration.ofSeconds(1));

        assertThat(page.writeLastAsk()).isEqualTo("""
                {"type":"ask","ask":1,"kind":"camera-still","gesture":false,"choice":"numbered","number":2,\
                "width":1280,"height":720,"rate":30.0,"timeout":1000,"settling":500}""");
    }

    @Test
    @DisplayName("the page's refusals become the port's: the user's, no such camera, in use, a timeout and the rest")
    void refusals() {
        page.answering(
                """
                {"ask":1,"answer":"declined"}""",
                """
                {"ask":2,"answer":"refused","why":"there is no such camera"}""",
                """
                {"ask":3,"answer":"refused","why":"the camera is in use"}""",
                """
                {"ask":4,"answer":"given","timedOut":"yes"}""",
                """
                {"ask":5,"answer":"refused","why":"there is no camera"}""");

        assertThatThrownBy(() -> camera.still(CameraRequest.FIRST_CAMERA, Duration.ofSeconds(1)))
                .isInstanceOf(CameraPort.RefusedByUser.class);
        assertThatThrownBy(() -> camera.still(CameraRequest.FIRST_CAMERA, Duration.ofSeconds(1)))
                .isInstanceOf(CameraPort.NoSuchCamera.class);
        assertThatThrownBy(() -> camera.open(CameraRequest.FIRST_CAMERA, new Heard()))
                .isInstanceOf(CameraPort.InUse.class);
        assertThatThrownBy(() -> camera.still(CameraRequest.FIRST_CAMERA, Duration.ofSeconds(1)))
                .isInstanceOf(NewestFrame.TimedOut.class);
        assertThatThrownBy(() -> camera.still(CameraRequest.FIRST_CAMERA, Duration.ofSeconds(1)))
                .isInstanceOf(CameraPort.Unreachable.class)
                .hasMessage(CameraPort.NO_CAMERA);
    }

    @Test
    @DisplayName("open gives the camera and mode the page chose, and its first frame at once")
    void opens() {
        page.answering("""
                {"ask":1,"answer":"given","stream":7,"id":2,"name":"Fake","facing":"back",\
                "width":1,"height":1,"rate":"29.97","octets":"/wAA/w=="}""");
        Heard heard = new Heard();

        CameraStream stream = camera.open(frontAt(1, 1, 30), heard);

        assertThat(page.kindsAsked()).containsExactly("camera-open");
        assertThat(stream.camera()).isEqualTo(new CameraDevice(2, "Fake", CameraFacing.BACK));
        assertThat(stream.mode()).isEqualTo(new CameraMode(new FrameSize(1, 1), 29.97));
        assertThat(heard.heard).containsExactly("red");
    }

    @Test
    @DisplayName("each frame the page sends is heard, then the page is told to send the next")
    void framesThenNext() {
        page.answering(
                """
                {"ask":1,"answer":"given","stream":7,"id":1,"name":"Fake","facing":"external",\
                "width":1,"height":1,"rate":"30","octets":"/wAA/w=="}""",
                """
                {"ask":2,"answer":"given"}""");
        Heard heard = new Heard();
        camera.open(CameraRequest.FIRST_CAMERA, heard);

        camera.take(new PageEvent("""
                {"type":"camera-frame","stream":7,"width":1,"height":1,"octets":"%s"}""".formatted(BLUE_PIXEL)));

        assertThat(heard.heard).containsExactly("red", "blue");
        assertThat(page.writeLastAsk()).isEqualTo("""
                {"type":"ask","ask":2,"kind":"camera-next","gesture":false,"stream":7}""");
    }

    @Test
    @DisplayName("a frame or loss for a stream that is not open is ignored")
    void strangerIgnored() {
        camera.take(new PageEvent("""
                {"type":"camera-frame","stream":9,"width":1,"height":1,"octets":"%s"}""".formatted(RED_PIXEL)));
        camera.take(new PageEvent("""
                {"type":"camera-lost","stream":9,"why":"gone"}"""));

        assertThat(page.wasAskedNothing()).isTrue();
    }

    @Test
    @DisplayName("a stream the page loses is lost once with the page's reason, and stop then asks nothing")
    void lost() {
        page.answering("""
                {"ask":1,"answer":"given","stream":7,"id":1,"name":"Fake","facing":"external",\
                "width":1,"height":1,"rate":"30","octets":"/wAA/w=="}""");
        Heard heard = new Heard();
        CameraStream stream = camera.open(CameraRequest.FIRST_CAMERA, heard);

        camera.take(new PageEvent("""
                {"type":"camera-lost","stream":7,"why":"the camera was unplugged"}"""));
        camera.take(new PageEvent("""
                {"type":"camera-lost","stream":7,"why":"the camera was unplugged"}"""));
        stream.stop();

        assertThat(heard.heard).containsExactly("red", "lost the camera was unplugged");
        assertThat(page.kindsAsked()).containsExactly("camera-open");
    }

    @Test
    @DisplayName("stop tells the page to stop that stream, once")
    void stops() {
        page.answering(
                """
                {"ask":1,"answer":"given","stream":7,"id":1,"name":"Fake","facing":"external",\
                "width":1,"height":1,"rate":"30","octets":"/wAA/w=="}""",
                """
                {"ask":2,"answer":"given"}""");
        CameraStream stream = camera.open(CameraRequest.FIRST_CAMERA, new Heard());

        stream.stop();
        stream.stop();

        assertThat(page.kindsAsked()).containsExactly("camera-open", "camera-stop");
        assertThat(page.writeLastAsk()).contains("""
                "stream":7}""");
        assertThat(page.hasAnswersLeft()).isFalse();
    }
}
