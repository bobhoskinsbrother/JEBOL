package org.jebol.dev;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

final class OpenPages {

    private static final String START_AGAIN = "event: start-again\ndata: changed\n\n";
    private static final String PROBLEM = "event: problem\ndata: ";
    private static final String NEXT_LINE = "\ndata: ";
    private static final String END = "\n\n";

    private final String server = UUID.randomUUID().toString();
    private final List<String> problems = new ArrayList<>();
    private int starts;

    synchronized String currentStart() {
        return server + "-" + starts;
    }

    synchronized void startAgain() {
        starts++;
        problems.clear();
        notifyAll();
    }

    synchronized void showProblem(String problem) {
        problems.add(problem);
        notifyAll();
    }

    void tell(String start, OutputStream page) throws IOException, InterruptedException {
        int shown = 0;
        for (Optional<String> problem = awaitProblem(start, shown); problem.isPresent();
             problem = awaitProblem(start, shown)) {
            write(page, PROBLEM + String.join(NEXT_LINE, problem.get().lines().toList()) + END);
            shown++;
        }
        write(page, START_AGAIN);
    }

    private synchronized Optional<String> awaitProblem(String start, int shown) throws InterruptedException {
        while (start.equals(currentStart()) && shown == problems.size()) {
            wait();
        }
        return start.equals(currentStart()) ? Optional.of(problems.get(shown)) : Optional.empty();
    }

    private static void write(OutputStream page, String event) throws IOException {
        page.write(event.getBytes(StandardCharsets.UTF_8));
        page.flush();
    }
}
