package dev.jebol.dev;

import dev.jebol.debug.dap.EditorsLine;
import dev.jebol.debug.dap.RunElsewhere;

import java.io.IOException;
import java.io.OutputStream;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

final class EditorsPages {

    private static final String MESSAGE = "data: ";
    private static final String BEGIN = "event: begin\ndata: ready\n\n";
    private static final String END = "\n\n";

    private static final String GONE = "gone";
    private static final String STILL_HERE = ":" + END;
    private static final long SECONDS_BETWEEN_BEATS = 1;

    private record Given(int start, boolean saysGoodbye) {
    }

    private final RunElsewhere run;
    private final List<String> namesOfFolder;
    private final Map<String, Given> awaited = new ConcurrentHashMap<>();
    private final Map<String, OpenPage> open = new ConcurrentHashMap<>();

    EditorsPages(RunElsewhere run, List<String> namesOfFolder) {
        this.run = run;
        this.namesOfFolder = namesOfFolder;
    }

    String folder() {
        return URLEncoder.encode(String.join("\n", namesOfFolder), StandardCharsets.UTF_8).replace("+", "%20");
    }

    String introduceNextPage() {
        return identifyNext(false) + "\n" + String.join("\n", namesOfFolder);
    }

    void closeAll() {
        List.copyOf(open.keySet()).forEach(this::close);
    }

    String identifyNextPage() {
        return identifyNext(true);
    }

    private String identifyNext(boolean saysGoodbye) {
        String page = UUID.randomUUID().toString();
        awaited.put(page, new Given(run.newestStart(), saysGoodbye));
        return page;
    }

    boolean awaits(String page) {
        return awaited.containsKey(page);
    }

    void tell(String page, OutputStream stream) throws IOException, InterruptedException {
        Given given = awaited.remove(page);
        if (given == null) {
            return;
        }
        OpenPage opened = new OpenPage();
        open.put(page, opened);
        try {
            run.opened(opened, given.start());
            opened.waiting.add(BEGIN);
            for (String next = opened.takeNext(); !next.equals(GONE); next = opened.takeNext()) {
                stream.write(next.getBytes(StandardCharsets.UTF_8));
                stream.flush();
            }
        } catch (IOException stoppedListening) {
            if (given.saysGoodbye()) {
                Optional.ofNullable(open.remove(page)).ifPresent(run::lost);
            }
            throw stoppedListening;
        } finally {
            close(page);
        }
    }

    boolean hear(String page, String said) {
        Optional<OpenPage> speaking = Optional.ofNullable(open.get(page));
        if (said.isEmpty()) {
            close(page);
        } else {
            speaking.ifPresent(line -> run.hear(line, said));
        }
        return speaking.isPresent();
    }

    private void close(String page) {
        Optional.ofNullable(open.remove(page)).ifPresent(closed -> {
            run.closed(closed);
            closed.waiting.add(GONE);
        });
    }

    private static final class OpenPage implements EditorsLine {

        private final BlockingQueue<String> waiting = new LinkedBlockingQueue<>();

        private String takeNext() throws InterruptedException {
            return Optional.ofNullable(waiting.poll(SECONDS_BETWEEN_BEATS, TimeUnit.SECONDS)).orElse(STILL_HERE);
        }

        @Override
        public void send(String message) {
            waiting.add(MESSAGE + message + END);
        }
    }
}
