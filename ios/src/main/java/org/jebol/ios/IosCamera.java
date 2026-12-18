package org.jebol.ios;

import org.jebol.domain.host.CameraDevice;
import org.jebol.domain.host.CameraFacing;
import org.jebol.domain.host.CameraFrames;
import org.jebol.domain.host.CameraMode;
import org.jebol.domain.host.CameraPort;
import org.jebol.domain.host.CameraRequest;
import org.jebol.domain.host.CameraStream;
import org.jebol.domain.host.FrameSize;
import org.jebol.domain.host.NewestFrame;
import org.jebol.domain.host.PausePort;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

final class IosCamera implements CameraPort {

    private static final String NO_APP = "no app is on screen to film through";

    private final NativeQuestions questions;
    private final CameraHub hub;

    IosCamera(NativeQuestions questions, CameraHub hub) {
        this.questions = questions;
        this.hub = hub;
    }

    @Override
    public List<CameraDevice> cameras() {
        String listed = askHost(NativeQuestions.CAMERA_LIST, "").text();
        List<CameraDevice> cameras = new ArrayList<>();
        for (String line : listed.split("\n")) {
            String[] fields = line.split("\t");
            if (fields.length == 3) {
                cameras.add(new CameraDevice(Integer.parseInt(fields[0]), fields[1],
                        CameraFacing.valueOf(fields[2].toUpperCase(Locale.ROOT))));
            }
        }
        return cameras;
    }

    @Override
    public CameraStream open(CameraRequest asked, CameraFrames frames) {
        CameraDevice camera = asked.choose(cameras()).orElseThrow(NoSuchCamera::new);
        int stream = hub.startStream(frames);
        CameraMode mode;
        try {
            mode = readMode(askHost(NativeQuestions.CAMERA_OPEN, String.join("\n", String.valueOf(stream),
                    String.valueOf(camera.id()),
                    String.valueOf(asked.size().map(FrameSize::width).orElse(0)),
                    String.valueOf(asked.size().map(FrameSize::height).orElse(0)),
                    asked.rate().isPresent() ? String.valueOf(asked.rate().getAsDouble()) : "0")).text());
        } catch (RuntimeException refused) {
            hub.stopStream(stream);
            throw refused;
        }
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
                if (hub.stopStream(stream)) {
                    questions.ask(NativeQuestions.CAMERA_STOP, String.valueOf(stream));
                }
            }
        };
    }

    @Override
    public NewestFrame newestFrame(PausePort pause) {
        return NewestFrame.throughPause(settling(), System::nanoTime, pause);
    }

    private NativeQuestions.Answer askHost(int kind, String question) {
        NativeQuestions.Answer answer = questions.ask(kind, question).orElseThrow(() -> new Unreachable(NO_APP));
        return switch (answer.status()) {
            case GIVEN -> answer;
            case NOTHING -> throw new RefusedByUser();
            case REFUSED -> throw new Unreachable(answer.text());
            case TIMED_OUT -> throw new Unreachable("the camera did not answer in time");
        };
    }

    private static CameraMode readMode(String spelt) {
        String[] fields = spelt.trim().split(" ");
        if (fields.length != 3) {
            throw new Unreachable("the camera's mode could not be read: " + spelt);
        }
        return new CameraMode(new FrameSize(Integer.parseInt(fields[0]), Integer.parseInt(fields[1])),
                Double.parseDouble(fields[2]));
    }
}
