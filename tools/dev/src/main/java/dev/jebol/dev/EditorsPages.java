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

final class EditorsPages {

    private static final String MESSAGE = "data: ";
    private static final String BEGIN = "event: begin\ndata: ready\n\n";
    private static final String END = "\n\n";

    private static final String GONE = "gone";

    private final RunElsewhere run;
    private final List<String> namesOfFolder;
    private final Map<String, Integer> startWhenGiven = new ConcurrentHashMap<>();
    private final Map<String, OpenPage> open = new ConcurrentHashMap<>();

    EditorsPages(RunElsewhere run, List<String> namesOfFolder) {
        this.run = run;
        this.namesOfFolder = namesOfFolder;
    }

    String folder() {
        return URLEncoder.encode(String.join("\n", namesOfFolder), StandardCharsets.UTF_8).replace("+", "%20");
    }

    String introduceNextPage() {
        return identifyNextPage() + "\n" + String.join("\n", namesOfFolder);
    }

    void closeAll() {
        List.copyOf(open.keySet()).forEach(this::close);
    }

    String identifyNextPage() {
        String page = UUID.randomUUID().toString();
        startWhenGiven.put(page, run.newestStart());
        return page;
    }

    boolean awaits(String page) {
        return startWhenGiven.containsKey(page);
    }

    void tell(String page, OutputStream stream) throws IOException, InterruptedException {
        Integer start = startWhenGiven.remove(page);
        if (start == null) {
            return;
        }
        OpenPage opened = new OpenPage();
        open.put(page, opened);
        try {
            run.opened(opened, start);
            opened.waiting.add(BEGIN);
            for (String next = opened.waiting.take(); !next.equals(GONE); next = opened.waiting.take()) {
                stream.write(next.getBytes(StandardCharsets.UTF_8));
                stream.flush();
            }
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

        @Override
        public void send(String message) {
            waiting.add(MESSAGE + message + END);
        }
    }
}
