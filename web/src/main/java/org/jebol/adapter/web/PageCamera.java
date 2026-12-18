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
import org.jebol.domain.host.PausePort;

import java.time.Duration;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.IntStream;

public final class PageCamera implements CameraPort {

    private static final String NO_SUCH_CAMERA = new NoSuchCamera().getMessage();
    private static final String IN_USE = new InUse().getMessage();

    private final PageRoundTrip page;
    private final Map<Integer, CameraFrames> streaming = new HashMap<>();

    public PageCamera(PageRoundTrip page) {
        this.page = page;
    }

    @Override
    public List<CameraDevice> cameras() {
        PageAnswer answer = page.ask(new PageAsk("camera-list", false));
        if (!answer.isGiven()) {
            return List.of();
        }
        List<PageAnswer> listed = answer.listed("cameras");
        return IntStream.range(0, listed.size())
                .mapToObj(at -> new CameraDevice(at + 1,
                        listed.get(at).text("name").orElse("camera " + (at + 1)),
                        readFacing(listed.get(at)::text)))
                .toList();
    }

    @Override
    public CameraFrame still(CameraRequest asked, Duration timeout, PausePort pause) {
        PageAnswer answer = page.ask(describe(new PageAsk("camera-still", false), asked)
                .with("timeout", (int) Math.min(Integer.MAX_VALUE, timeout.toMillis()))
                .with("settling", (int) settling().toMillis()));
        requireGiven(answer);
        if (answer.text("timedOut").isPresent()) {
            throw new NewestFrame.TimedOut();
        }
        return readFrame(answer::wholeNumber, answer.octets("octets"));
    }

    @Override
    public CameraStream open(CameraRequest asked, CameraFrames frames) {
        PageAnswer answer = page.ask(describe(new PageAsk("camera-open", false), asked));
        requireGiven(answer);
        int stream = answer.wholeNumber("stream").orElseThrow(() -> new Unreachable(NO_CAMERA));
        CameraDevice device = new CameraDevice(answer.wholeNumber("id").orElse(1),
                answer.text("name").orElse("camera"), readFacing(answer::text));
        CameraFrame first = readFrame(answer::wholeNumber, answer.octets("octets"));
        CameraMode mode = new CameraMode(first.size(),
                answer.text("rate").map(Double::parseDouble).orElse(CameraMode.RATE_UNLESS_ASKED));
        synchronized (streaming) {
            streaming.put(stream, frames);
        }
        frames.arrived(first);
        return new PageStream(stream, device, mode);
    }

    void take(PageEvent said) {
        Optional<Integer> stream = said.readStream();
        Optional<CameraFrames> frames;
        synchronized (streaming) {
            frames = stream.map(streaming::get);
            if (frames.isPresent() && said.isCameraLoss()) {
                streaming.remove(stream.get());
            }
        }
        if (frames.isEmpty()) {
            return;
        }
        if (said.isCameraFrame()) {
            frames.get().arrived(readFrame(said::readWholeNumber, said.readOctets()));
            page.ask(new PageAsk("camera-next", false).with("stream", stream.get()));
        } else if (said.isCameraLoss()) {
            frames.get().lost(said.readText("why").orElse("the camera was lost"));
        }
    }

    private final class PageStream implements CameraStream {

        private final int stream;
        private final CameraDevice device;
        private final CameraMode mode;

        PageStream(int stream, CameraDevice device, CameraMode mode) {
            this.stream = stream;
            this.device = device;
            this.mode = mode;
        }

        @Override
        public CameraDevice camera() {
            return device;
        }

        @Override
        public CameraMode mode() {
            return mode;
        }

        @Override
        public void stop() {
            boolean wasStreaming;
            synchronized (streaming) {
                wasStreaming = streaming.remove(stream) != null;
            }
            if (wasStreaming) {
                page.ask(new PageAsk("camera-stop", false).with("stream", stream));
            }
        }
    }

    private static PageAsk describe(PageAsk ask, CameraRequest asked) {
        FrameSize size = asked.size().orElse(CameraMode.SIZE_UNLESS_ASKED);
        return ask.with("choice", readChoiceWord(asked.choice()))
                .with("number", asked.number())
                .with("width", size.width())
                .with("height", size.height())
                .with("rate", asked.rate().orElse(CameraMode.RATE_UNLESS_ASKED));
    }

    private static String readChoiceWord(CameraRequest.Choice choice) {
        return switch (choice) {
            case FIRST -> "first";
            case NUMBERED -> "numbered";
            case FACING_FRONT -> "front";
            case FACING_BACK -> "back";
        };
    }

    private static CameraFacing readFacing(Function<String, Optional<String>> field) {
        return field.apply("facing")
                .flatMap(word -> Arrays.stream(CameraFacing.values())
                        .filter(facing -> facing.word().equals(word.toLowerCase(Locale.ROOT)))
                        .findFirst())
                .orElse(CameraFacing.EXTERNAL);
    }

    private static CameraFrame readFrame(Function<String, Optional<Integer>> number, Optional<byte[]> octets) {
        int width = number.apply("width").orElseThrow(() -> new Unreachable(NO_CAMERA));
        int height = number.apply("height").orElseThrow(() -> new Unreachable(NO_CAMERA));
        return new CameraFrame(new FrameSize(width, height), octets.orElseThrow(() -> new Unreachable(NO_CAMERA)));
    }

    private static void requireGiven(PageAnswer answer) {
        if (answer.isDeclined()) {
            throw new RefusedByUser();
        }
        if (answer.isRefused()) {
            String why = answer.why();
            if (why.equals(NO_SUCH_CAMERA)) {
                throw new NoSuchCamera();
            }
            if (why.equals(IN_USE)) {
                throw new InUse();
            }
            throw new Unreachable(why);
        }
    }
}
