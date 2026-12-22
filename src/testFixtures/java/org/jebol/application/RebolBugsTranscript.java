package org.jebol.application;

import org.jebol.domain.host.ClipboardPort;
import org.jebol.domain.host.HostService;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

public final class RebolBugsTranscript {

    public static final String SEPARATOR = " | ";

    private RebolBugsTranscript() {
    }

    private static final class AnEmptyClipboard implements ClipboardPort {

        @Override
        public Optional<String> read() {
            return Optional.of("");
        }

        @Override
        public boolean write(String text) {
            return true;
        }
    }

    public static boolean needsCiphersPart(String label) {
        return label.startsWith("aes-128-ccm") || label.startsWith("chacha");
    }

    public static Map<String, String> recordedOnRebol() throws IOException {
        return readTranscript(readResource("probes.txt"));
    }

    public static Map<String, String> recordedOnFixedRebol() throws IOException {
        return readTranscript(readResource("probes-fixed.txt"));
    }

    public static Map<String, String> printedHere(Path root) throws IOException {
        TextFiles.write(root.resolve("probes.r3"), readResource("probes.r3"));
        StringBuilder printed = new StringBuilder();
        Interpreter interpreter = Interpreter.createOn(
                AnInterpreter.standardPorts()
                        .withFiles(LetsGoOfHeldFiles.rootFileSystem(root))
                        .withClipboard(new AnEmptyClipboard()),
                printed::append,
                Bounds.standard()
                        .grant(HostService.FILES)
                        .grant(HostService.WORKING_DIRECTORY)
                        .grant(HostService.CLIPBOARD)
                        .grant(HostService.CONSOLE)
                        .grant(HostService.NETWORK)
                        .grant(HostService.WINDOWS)
                        .withoutTimeLimit());
        interpreter.run("do %probes.r3");
        return readTranscript(printed.toString());
    }

    private static String readResource(String name) throws IOException {
        try (InputStream in = RebolBugsTranscript.class.getResourceAsStream("/r3-bugs/" + name)) {
            if (in == null) {
                throw new IllegalStateException("/r3-bugs/" + name + " is not on the class path");
            }
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }

    private static Map<String, String> readTranscript(String text) {
        Map<String, String> answers = new LinkedHashMap<>();
        for (String line : text.split("\\R")) {
            int split = line.indexOf(SEPARATOR);
            if (split > 0) {
                answers.put(line.substring(0, split), line.substring(split + SEPARATOR.length()));
            }
        }
        return answers;
    }
}
