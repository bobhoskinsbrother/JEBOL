package org.jebol.dev;

import org.jebol.debug.dap.EditorsLine;
import org.jebol.debug.dap.RunElsewhere;

import java.io.IOException;
import java.io.OutputStream;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.LinkedBlockingQueue;

final class EditorsPages {

    private static final String MESSAGE = "data: ";
    private static final String BEGIN = "event: begin\ndata: ready\n\n";
    private static final String END = "\n\n";

    private final RunElsewhere run;
    private final String folder;
    private final Set<String> given = ConcurrentHashMap.newKeySet();
    private final Map<String, OpenPage> open = new ConcurrentHashMap<>();

    EditorsPages(RunElsewhere run, List<String> namesOfFolder) {
        this.run = run;
        this.folder = URLEncoder.encode(String.join("\n", namesOfFolder), StandardCharsets.UTF_8).replace("+", "%20");
    }

    String folder() {
        return folder;
    }

    String identifyNextPage() {
        String page = UUID.randomUUID().toString();
        given.add(page);
        return page;
    }

    boolean awaits(String page) {
        return given.contains(page);
    }

    void tell(String page, OutputStream stream) throws IOException, InterruptedException {
        if (!given.remove(page)) {
            return;
        }
        OpenPage opened = new OpenPage();
        open.put(page, opened);
        try {
            run.opened(opened);
            opened.waiting.add(BEGIN);
            while (true) {
                stream.write(opened.waiting.take().getBytes(StandardCharsets.UTF_8));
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
        Optional.ofNullable(open.remove(page)).ifPresent(run::closed);
    }

    private static final class OpenPage implements EditorsLine {

        private final BlockingQueue<String> waiting = new LinkedBlockingQueue<>();

        @Override
        public void send(String message) {
            waiting.add(MESSAGE + message + END);
        }
    }
}
