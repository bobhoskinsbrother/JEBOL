package org.jebol.devtools;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardWatchEventKinds;
import java.nio.file.WatchKey;
import java.nio.file.WatchService;
import java.time.Duration;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

final class MacAccessibility {

    private static final String PRESSER = "press-in-a-process.swift";
    private static final String WATCHING = "watching";
    private static final String FINISHED = "status";
    private static final Duration COMPILING = Duration.ofSeconds(120);
    private static final int PRESSED = 0;
    private static final int ABSENT = 3;
    private static final int UNTRUSTED = 4;
    private static final String RUN_THE_PRESSER = """
            cd "$1" && xcrun swift press.swift "$2" "$3" "$4" "$5" "$6" > said.txt 2>&1
            echo $? > status.part
            mv status.part status
            """;
    private static final String JOB = """
            <?xml version="1.0" encoding="UTF-8"?>
            <!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
            <plist version="1.0"><dict>
            <key>Label</key><string>%s</string>
            <key>RunAtLoad</key><true/>
            <key>ProgramArguments</key><array>%s</array>
            </dict></plist>
            """;

    record Pressed(String what) {
    }

    final class Pressing {

        private final Path work;
        private final String job;
        private final String wanted;
        private final Duration patience;

        private Pressing(Path work, String job, String wanted, Duration patience) {
            this.work = work;
            this.job = job;
            this.wanted = wanted;
            this.patience = patience;
        }

        void go() throws IOException {
            Files.writeString(work.resolve("go"), "");
        }

        void abandonIfUnfinished() throws IOException, InterruptedException {
            if (Files.exists(work)) {
                launchctl("bootout", job);
                removeFolder(work);
            }
        }

        Pressed pressed() throws IOException, InterruptedException {
            Answer answer = finish();
            if (answer.status() != PRESSED) {
                throw new AssertionError("nothing in " + process + " said " + wanted + ": " + answer.said());
            }
            return new Pressed(answer.said());
        }

        Optional<Pressed> pressedIfShown() throws IOException, InterruptedException {
            Answer answer = finish();
            return answer.status() == PRESSED ? Optional.of(new Pressed(answer.said())) : Optional.empty();
        }

        private Answer finish() throws IOException, InterruptedException {
            try {
                awaitFile(work, FINISHED, patience.plus(COMPILING));
            } finally {
                launchctl("bootout", job);
            }
            int status = Integer.parseInt(Files.readString(work.resolve(FINISHED)).strip());
            String said = Files.readString(work.resolve("said.txt"), StandardCharsets.UTF_8).strip();
            removeFolder(work);
            if (status == UNTRUSTED) {
                throw new AssertionError("Accessibility for /bin/bash, given once at the Mac in System Settings,"
                        + " Privacy and Security, Device Control and Data Access, is missing");
            }
            if (status != PRESSED && status != ABSENT) {
                throw new IllegalStateException("the presser stopped with " + status + ": " + said);
            }
            return new Answer(status, said.replaceFirst("^pressed ", ""));
        }
    }

    private record Answer(int status, String said) {
    }

    private final String process;

    private MacAccessibility(String process) {
        this.process = process;
    }

    static MacAccessibility in(String process) {
        return new MacAccessibility(process);
    }

    Pressing startPressingContaining(String wanted, Duration patience) throws IOException, InterruptedException {
        return start(wanted, "containing", patience, "now");
    }

    Pressing startPressingContainingWhenTold(String wanted, Duration patience)
            throws IOException, InterruptedException {
        return start(wanted, "containing", patience, "when-told");
    }

    Pressing startPressingNamed(String wanted, Duration patience) throws IOException, InterruptedException {
        return start(wanted, "exactly", patience, "now");
    }

    private Pressing start(String wanted, String how, Duration patience, String when)
            throws IOException, InterruptedException {
        Path work = Files.createTempDirectory("jebol-press");
        try (InputStream presser = MacAccessibility.class.getResourceAsStream(PRESSER)) {
            Files.write(work.resolve("press.swift"), presser.readAllBytes());
        }
        String label = "org.jebol.devtools.press." + UUID.randomUUID();
        List<String> arguments = List.of("/bin/bash", "-c", RUN_THE_PRESSER, "press", work.toString(), process,
                wanted, how, String.valueOf(patience.toSeconds()), when);
        Path plist = work.resolve(label + ".plist");
        Files.writeString(plist, JOB.formatted(label,
                String.join("", arguments.stream().map(MacAccessibility::plistString).toList())));
        String domain = "gui/" + Files.getAttribute(work, "unix:uid");
        launchctl("bootstrap", domain, plist.toString());
        Pressing pressing = new Pressing(work, domain + "/" + label, wanted, patience);
        try {
            awaitFile(work, WATCHING, COMPILING);
        } catch (AssertionError notWatching) {
            launchctl("bootout", domain + "/" + label);
            throw notWatching;
        }
        return pressing;
    }

    private static void awaitFile(Path work, String name, Duration patience) throws IOException, InterruptedException {
        try (WatchService watching = FileSystems.getDefault().newWatchService()) {
            work.register(watching, StandardWatchEventKinds.ENTRY_CREATE);
            long giveUpAt = System.nanoTime() + patience.toNanos();
            while (!Files.exists(work.resolve(name)) && !Files.exists(work.resolve(FINISHED))) {
                WatchKey changed = watching.poll(giveUpAt - System.nanoTime(), TimeUnit.NANOSECONDS);
                if (changed == null) {
                    throw new AssertionError("the presser wrote no " + name + " within " + patience);
                }
                changed.pollEvents();
                changed.reset();
            }
        }
    }

    private static void removeFolder(Path folder) throws IOException {
        try (Stream<Path> walked = Files.walk(folder)) {
            for (Path each : walked.sorted(Comparator.reverseOrder()).toList()) {
                Files.delete(each);
            }
        }
    }

    private static String plistString(String text) {
        return "<string>" + text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;") + "</string>";
    }

    private static void launchctl(String... arguments) throws IOException, InterruptedException {
        Process running = new ProcessBuilder(Stream.concat(Stream.of("launchctl"), Arrays.stream(arguments)).toList())
                .redirectErrorStream(true).start();
        String said = new String(running.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        if (running.waitFor() != 0 && "bootstrap".equals(arguments[0])) {
            throw new IllegalStateException("launchctl " + String.join(" ", arguments) + ": " + said);
        }
    }
}
