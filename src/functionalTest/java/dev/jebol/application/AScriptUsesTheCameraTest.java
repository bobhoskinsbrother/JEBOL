package dev.jebol.application;

import dev.jebol.domain.host.CameraDevice;
import dev.jebol.domain.host.CameraFacing;
import dev.jebol.domain.host.CameraFrame;
import dev.jebol.domain.host.CameraFrames;
import dev.jebol.domain.host.CameraMode;
import dev.jebol.domain.host.CameraPort;
import dev.jebol.domain.host.CameraRequest;
import dev.jebol.domain.host.CameraStream;
import dev.jebol.domain.host.FrameSize;
import dev.jebol.domain.host.HostService;
import dev.jebol.domain.host.NewestFrame;
import dev.jebol.domain.host.OutputPort;
import dev.jebol.domain.host.PausePort;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

class AScriptUsesTheCameraTest {

    private static final CameraDevice WEBCAM = new CameraDevice(1, "Desk webcam", CameraFacing.EXTERNAL);
    private static final CameraDevice SELFIE = new CameraDevice(2, "Selfie", CameraFacing.FRONT);

    private static final CameraFrame RED_THEN_BLUE = frame(255, 0, 0, 0, 0, 255);
    private static final CameraFrame GREEN_THEN_WHITE = frame(0, 255, 0, 255, 255, 255);
    private static final CameraFrame BLACK_THEN_GREY = frame(0, 0, 0, 128, 128, 128);

    private static CameraFrame frame(int r1, int g1, int b1, int r2, int g2, int b2) {
        byte[] pixels = {(byte) r1, (byte) g1, (byte) b1, (byte) 255, (byte) r2, (byte) g2, (byte) b2, (byte) 255};
        return new CameraFrame(new FrameSize(2, 1), pixels);
    }

    private static final class APlatformWithCameras implements CameraPort {

        private final List<CameraRequest> opened = new ArrayList<>();
        private List<CameraDevice> cameras = List.of(WEBCAM, SELFIE);
        private List<CameraFrame> framesAsItStarts = List.of(RED_THEN_BLUE);
        private Optional<RuntimeException> refusal = Optional.empty();
        private Optional<CameraFrames> streaming = Optional.empty();
        private int stopped;

        @Override
        public List<CameraDevice> cameras() {
            return cameras;
        }

        @Override
        public Duration settling() {
            return Duration.ZERO;
        }

        @Override
        public CameraStream open(CameraRequest asked, CameraFrames frames) {
            opened.add(asked);
            refusal.ifPresent(refused -> {
                throw refused;
            });
            CameraDevice camera = asked.choose(cameras).orElseThrow(NoSuchCamera::new);
            CameraMode mode = new CameraMode(asked.size().orElse(new FrameSize(2, 1)), asked.rate().orElse(30));
            streaming = Optional.of(frames);
            framesAsItStarts.forEach(frames::arrived);
            return new CameraStream() {

                @Override
                public CameraDevice camera() {
                    return camera;
                }

                @Override
                public CameraMode mode() {
                    return mode;
                }

                @Override
                public void stop() {
                    stopped++;
                }
            };
        }

        private void deliver(CameraFrame frame) {
            streaming.orElseThrow().arrived(frame);
        }
    }

    private static final class ACameraHeardOnlyWhilePausing implements CameraPort {

        private final APlatformWithCameras camera = new APlatformWithCameras();
        private final List<PausePort> given = new ArrayList<>();

        private ACameraHeardOnlyWhilePausing() {
            camera.framesAsItStarts = List.of();
        }

        @Override
        public List<CameraDevice> cameras() {
            return camera.cameras();
        }

        @Override
        public Duration settling() {
            return Duration.ZERO;
        }

        @Override
        public CameraStream open(CameraRequest asked, CameraFrames frames) {
            return camera.open(asked, frames);
        }

        @Override
        public NewestFrame newestFrame(PausePort pause) {
            given.add(pause);
            return NewestFrame.throughPause(settling(), System::nanoTime, milliseconds -> {
                camera.deliver(GREEN_THEN_WHITE);
                return true;
            });
        }
    }

    @Nested
    @DisplayName("a camera whose frames come only while the script pauses, as on iOS")
    class HeardOnlyWhilePausing {

        @Test
        @DisplayName("read takes a still through the camera's own way of waiting, given the interpreter's pause")
        void still() {
            ACameraHeardOnlyWhilePausing platform = new ACameraHeardOnlyWhilePausing();
            assertThat(answer(grantedOn(platform), "shot: read camera:// shot/1")).isEqualTo("0.255.0.255");
            assertThat(platform.given).hasSize(1).allSatisfy(pause -> assertThat(pause).isNotNull());
            assertThat(platform.camera.stopped).isEqualTo(1);
        }

        @Test
        @DisplayName("reading an open port waits for its frame the same way")
        void openPort() {
            ACameraHeardOnlyWhilePausing platform = new ACameraHeardOnlyWhilePausing();
            assertThat(answer(grantedOn(platform), "cam: open camera:// shot: read cam close cam shot/2"))
                    .isEqualTo("255.255.255.255");
            assertThat(platform.given).hasSize(1);
        }
    }

    private static Interpreter grantedOn(CameraPort platform) {
        return Interpreter.createOn(AnInterpreter.standardPorts().withCamera(platform), OutputPort.discard(),
                Bounds.standard().grant(HostService.CAMERA));
    }

    private static String answer(Interpreter interpreter, String source) {
        interpreter.defineNewWordsIn(source);
        return interpreter.display(interpreter.run(source));
    }

    private static String errorId(Interpreter interpreter, String source) {
        return answer(interpreter, "e: try [" + source + "] e/id");
    }

    @Nested
    @DisplayName("reading a still")
    class ReadingAStill {

        @Test
        @DisplayName("read camera:// answers one image! of the frame's size and pixels")
        void readAnswersImage() {
            assertThat(answer(grantedOn(new APlatformWithCameras()), """
                    shot: read camera://
                    reduce [type? shot shot/size shot/1 shot/2]"""))
                    .isEqualTo("[#(image!) 2x1 255.0.0.255 0.0.255.255]");
        }

        @Test
        @DisplayName("read stops the camera once it has its frame")
        void readStops() {
            APlatformWithCameras platform = new APlatformWithCameras();
            answer(grantedOn(platform), "read camera://");
            assertThat(platform.stopped).isEqualTo(1);
        }

        @Test
        @DisplayName("no frame within the port's timeout is an access timeout, and the camera is stopped")
        void timeout() {
            APlatformWithCameras platform = new APlatformWithCameras();
            platform.framesAsItStarts = List.of();
            assertThat(answer(grantedOn(platform), """
                    e: try [read make port! [scheme: 'camera timeout: 0.05]]
                    reduce [e/type e/id]""")).isEqualTo("[Access timeout]");
            assertThat(platform.stopped).isEqualTo(1);
        }

        @Test
        @DisplayName("camera:// is read, never written")
        void neverWritten() {
            assertThat(errorId(grantedOn(new APlatformWithCameras()), "write camera:// 1"))
                    .isEqualTo("no-port-action");
        }
    }

    @Nested
    @DisplayName("choosing the camera, the size and the rate")
    class Choosing {

        @Test
        @DisplayName("each spelling chooses its camera")
        void eachSpelling() {
            APlatformWithCameras platform = new APlatformWithCameras();
            Interpreter interpreter = grantedOn(platform);
            for (String spelling : List.of("camera://", "camera://2", "camera:2", "camera://front", "camera:front",
                    "camera://1")) {
                answer(interpreter, "read " + spelling);
            }
            assertThat(platform.opened).extracting(request -> request.choose(platform.cameras).orElseThrow())
                    .containsExactly(WEBCAM, SELFIE, SELFIE, SELFIE, SELFIE, WEBCAM);
        }

        @Test
        @DisplayName("a spec block's host chooses the camera, and its size and rate are asked for")
        void specBlock() {
            APlatformWithCameras platform = new APlatformWithCameras();
            answer(grantedOn(platform), """
                    read [scheme: 'camera host: "front" size: 640x480 rate: 15]
                    read [scheme: 'camera size: 320x240]""");
            CameraRequest selfie = CameraRequest.fromWords(List.of("front")).orElseThrow()
                    .withSize(new FrameSize(640, 480)).withRate(15);
            CameraRequest small = CameraRequest.FIRST_CAMERA.withSize(new FrameSize(320, 240));
            assertThat(platform.opened).containsExactly(selfie, small);
        }

        @Test
        @DisplayName("any other word, a second word, zero, or a bad size or rate is an invalid spec, asking nothing")
        void invalidSpecs() {
            for (String source : List.of("read camera://side", "read camera://0", "read camera://2/front",
                    "read [scheme: 'camera size: 0x480]", "read [scheme: 'camera size: 640.5x480]",
                    "read [scheme: 'camera size: 640]", "read [scheme: 'camera rate: 0]",
                    "read [scheme: 'camera rate: {fast}]", "open camera://side")) {
                APlatformWithCameras platform = new APlatformWithCameras();
                assertThat(errorId(grantedOn(platform), source)).as(source).isEqualTo("invalid-spec");
                assertThat(platform.opened).as(source).isEmpty();
            }
        }

        @Test
        @DisplayName("a camera the machine does not have is cannot-open, saying there is no such camera")
        void noSuchCamera() {
            assertThat(answer(grantedOn(new APlatformWithCameras()), """
                    e: try [read camera://3]
                    reduce [e/id e/arg1 e/arg2]""")).isEqualTo("""
                    [cannot-open camera://3 "there is no such camera"]""");
        }

        @Test
        @DisplayName("a camera another program holds is cannot-open, saying it is in use")
        void inUse() {
            APlatformWithCameras platform = new APlatformWithCameras();
            platform.refusal = Optional.of(new CameraPort.InUse());
            assertThat(answer(grantedOn(platform), """
                    e: try [open camera://]
                    reduce [e/id e/arg2]""")).isEqualTo("""
                    [cannot-open "the camera is in use"]""");
        }
    }

    @Nested
    @DisplayName("listing the cameras")
    class Listing {

        @Test
        @DisplayName("query camera:// 'devices lists each camera's id, name and facing, in the system's order")
        void queryLists() {
            assertThat(answer(grantedOn(new APlatformWithCameras()), """
                    cams: query camera:// 'devices
                    reduce [length? cams cams/1/id cams/1/name cams/1/facing cams/2/id cams/2/name cams/2/facing]"""))
                    .isEqualTo("""
                            [2 1 "Desk webcam" external 2 "Selfie" front]""");
        }

        @Test
        @DisplayName("query with none names the fields: devices, and on an open port its camera and mode too")
        void queryNone() {
            Interpreter interpreter = grantedOn(new APlatformWithCameras());
            assertThat(answer(interpreter, "query camera:// none")).isEqualTo("[devices]");
            assertThat(answer(interpreter, "cam: open camera:// query cam none"))
                    .isEqualTo("[devices id name facing size rate]");
        }

        @Test
        @DisplayName("query on a machine with no camera lists none, and opens nothing")
        void queryWithNone() {
            APlatformWithCameras platform = new APlatformWithCameras();
            platform.cameras = List.of();
            assertThat(answer(grantedOn(platform), "query camera:// 'devices")).isEqualTo("[]");
            assertThat(platform.opened).isEmpty();
        }

        @Test
        @DisplayName("query on an open port says which camera it opened, and the size and rate it gives")
        void queryOpenPort() {
            assertThat(answer(grantedOn(new APlatformWithCameras()), """
                    cam: open [scheme: 'camera host: "2" size: 640x480 rate: 15]
                    query cam [:id :name :facing :size :rate]""")).isEqualTo("""
                    [2 "Selfie" front 640x480 15.0]""");
        }

        @Test
        @DisplayName("a field only an open port has is cannot-use on a closed one")
        void openFieldOnClosedPort() {
            assertThat(errorId(grantedOn(new APlatformWithCameras()), "query camera:// 'size"))
                    .isEqualTo("cannot-use");
        }
    }

    @Nested
    @DisplayName("a stream of frames")
    class AStream {

        private static final String LISTEN = """
                heard: copy []
                cam: open camera://
                cam/awake: func [event] [append heard to word! event/type false]
                """;

        @Test
        @DisplayName("a frame is a read event, and copy takes it as an image! of its own")
        void frameIsRead() {
            APlatformWithCameras platform = new APlatformWithCameras();
            platform.framesAsItStarts = List.of();
            Interpreter interpreter = grantedOn(platform);
            answer(interpreter, LISTEN);
            platform.deliver(RED_THEN_BLUE);
            assertThat(answer(interpreter, """
                    wait [cam 0.1]
                    shot: copy cam
                    reduce [heard shot/size shot/1]""")).isEqualTo("[[read] 2x1 255.0.0.255]");
        }

        @Test
        @DisplayName("frames are never queued: three before the script looks are one read event and copy the newest")
        void neverQueued() {
            APlatformWithCameras platform = new APlatformWithCameras();
            platform.framesAsItStarts = List.of();
            Interpreter interpreter = grantedOn(platform);
            answer(interpreter, LISTEN);
            platform.deliver(RED_THEN_BLUE);
            platform.deliver(BLACK_THEN_GREY);
            platform.deliver(GREEN_THEN_WHITE);
            assertThat(answer(interpreter, """
                    wait [cam 0.1]
                    shot: copy cam
                    reduce [heard shot/1]""")).isEqualTo("[[read] 0.255.0.255]");
        }

        @Test
        @DisplayName("a frame after the read event was handled is a read event of its own")
        void nextFrameIsNextRead() {
            APlatformWithCameras platform = new APlatformWithCameras();
            platform.framesAsItStarts = List.of();
            Interpreter interpreter = grantedOn(platform);
            answer(interpreter, LISTEN);
            platform.deliver(RED_THEN_BLUE);
            answer(interpreter, "wait [cam 0.1]");
            platform.deliver(GREEN_THEN_WHITE);
            assertThat(answer(interpreter, "wait [cam 0.1] heard")).isEqualTo("[read read]");
        }

        @Test
        @DisplayName("the copy is the script's own: the next frame does not change it")
        void copyIsOwn() {
            APlatformWithCameras platform = new APlatformWithCameras();
            Interpreter interpreter = grantedOn(platform);
            answer(interpreter, LISTEN + "first: copy cam");
            platform.deliver(GREEN_THEN_WHITE);
            assertThat(answer(interpreter, "second: copy cam reduce [first/1 second/1]"))
                    .isEqualTo("[255.0.0.255 0.255.0.255]");
        }

        @Test
        @DisplayName("copy before the first frame is none")
        void copyBeforeFirst() {
            APlatformWithCameras platform = new APlatformWithCameras();
            platform.framesAsItStarts = List.of();
            assertThat(answer(grantedOn(platform), "cam: open camera:// none? copy cam")).isEqualTo("#(true)");
        }

        @Test
        @DisplayName("read on an open port answers its newest frame and leaves the camera running")
        void readOnOpenPort() {
            APlatformWithCameras platform = new APlatformWithCameras();
            Interpreter interpreter = grantedOn(platform);
            answer(interpreter, "cam: open camera://");
            platform.deliver(GREEN_THEN_WHITE);
            assertThat(answer(interpreter, "shot: read cam reduce [shot/1 open? cam]"))
                    .isEqualTo("[0.255.0.255 #(true)]");
            assertThat(platform.stopped).isZero();
        }

        @Test
        @DisplayName("a frame is heard while the script waits on the port and the system's event port")
        void heardBesideEventPort() {
            APlatformWithCameras platform = new APlatformWithCameras();
            platform.framesAsItStarts = List.of();
            Interpreter interpreter = grantedOn(platform);
            answer(interpreter, LISTEN);
            platform.deliver(RED_THEN_BLUE);
            assertThat(answer(interpreter, "wait [system/ports/event cam 0.1] heard")).isEqualTo("[read]");
        }

        @Test
        @DisplayName("losing the camera is an error event, and the port is closed")
        void losingIsError() {
            APlatformWithCameras platform = new APlatformWithCameras();
            platform.framesAsItStarts = List.of();
            Interpreter interpreter = grantedOn(platform);
            answer(interpreter, LISTEN);
            platform.streaming.orElseThrow().lost("the camera was unplugged");
            assertThat(answer(interpreter, "wait [cam 0.1] reduce [heard open? cam]"))
                    .isEqualTo("[[error] #(false)]");
            assertThat(platform.stopped).isEqualTo(1);
        }

        @Test
        @DisplayName("close stops the camera, and open? says so")
        void closeStops() {
            APlatformWithCameras platform = new APlatformWithCameras();
            Interpreter interpreter = grantedOn(platform);
            assertThat(answer(interpreter, "cam: open camera:// open? cam")).isEqualTo("#(true)");
            assertThat(answer(interpreter, "close cam open? cam")).isEqualTo("#(false)");
            assertThat(platform.stopped).isEqualTo(1);
        }

        @Test
        @DisplayName("a frame heard just before close still reaches the handler, whose port says it is closed")
        void frameBeforeCloseArrivesClosed() {
            APlatformWithCameras platform = new APlatformWithCameras();
            platform.framesAsItStarts = List.of();
            Interpreter interpreter = grantedOn(platform);
            answer(interpreter, """
                    heard: copy []
                    cam: open camera://
                    cam/awake: func [event] [append heard reduce [to word! event/type open? event/port] false]
                    """);
            platform.deliver(RED_THEN_BLUE);
            assertThat(answer(interpreter, "close cam cam: none wait [system/ports/event 0.1] heard"))
                    .isEqualTo("[read #(false)]");
        }

        @Test
        @DisplayName("opening an open port is already-open")
        void alreadyOpen() {
            assertThat(errorId(grantedOn(new APlatformWithCameras()), "cam: open camera:// open cam"))
                    .isEqualTo("already-open");
        }
    }

    @Nested
    @DisplayName("refusing")
    class Refusing {

        @Test
        @DisplayName("without the grant nothing is asked or listed, and the answer is no-service")
        void withoutTheGrant() {
            APlatformWithCameras platform = new APlatformWithCameras();
            Interpreter interpreter = Interpreter.createOn(AnInterpreter.standardPorts().withCamera(platform),
                    OutputPort.discard(), Bounds.standard());
            assertThat(answer(interpreter, "e: try [read camera://] reduce [e/id e/arg1]"))
                    .isEqualTo("[no-service camera]");
            assertThat(errorId(interpreter, "open camera://")).isEqualTo("no-service");
            assertThat(errorId(interpreter, "query camera:// 'devices")).isEqualTo("no-service");
            assertThat(platform.opened).isEmpty();
        }

        @Test
        @DisplayName("a platform that cannot give a camera answers no-service, saying why")
        void unreachable() {
            APlatformWithCameras platform = new APlatformWithCameras();
            platform.refusal = Optional.of(new CameraPort.Unreachable(CameraPort.NO_CAMERA));
            Interpreter interpreter = grantedOn(platform);
            assertThat(errorId(interpreter, "read camera://")).isEqualTo("no-service");
            assertThat(errorId(interpreter, "open camera://")).isEqualTo("no-service");
            assertThat(answer(interpreter, "read camera://")).contains("there is no camera");
        }

        @Test
        @DisplayName("the user's refusal is cannot-open, saying the user refused")
        void userRefused() {
            APlatformWithCameras platform = new APlatformWithCameras();
            platform.refusal = Optional.of(new CameraPort.RefusedByUser());
            assertThat(answer(grantedOn(platform), """
                    e: try [read camera://front]
                    reduce [e/id e/arg1 e/arg2]""")).isEqualTo("""
                    [cannot-open camera://front "the user refused"]""");
        }

        @Test
        @DisplayName("an interpreter given no camera answers no-service, and lists none")
        void noPlatform() {
            Interpreter interpreter = Interpreter.createOn(AnInterpreter.standardPorts(), OutputPort.discard(),
                    Bounds.standard().grant(HostService.CAMERA));
            assertThat(errorId(interpreter, "read camera://")).isEqualTo("no-service");
            assertThat(answer(interpreter, "query camera:// 'devices")).isEqualTo("[]");
        }
    }
}
