package dev.jebol.dev;

import dev.jebol.adapter.host.FileSystemPort;
import dev.jebol.adapter.host.JavaCertificateAuthority;
import dev.jebol.adapter.host.JavaHost;
import dev.jebol.adapter.host.JavaSecureTransport;
import dev.jebol.adapter.host.JavaSocket;
import dev.jebol.adapter.host.Uts46;
import dev.jebol.application.Bounds;
import dev.jebol.application.Interpreter;
import dev.jebol.application.ScriptOutcome;
import dev.jebol.debug.dap.Message;
import dev.jebol.domain.host.HostPorts;
import dev.jebol.domain.host.HostService;
import dev.jebol.domain.host.OutputPort;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;

record ConfinedScript(String source, String name, Path folder, Duration longest, Set<GivenAccess> given) {

    static final int MOST_PRINTED = 100_000;
    private static final long MOST_MEMORY = 256L * 1024 * 1024;

    static void answer(InputStream asked, OutputStream answer) throws IOException {
        Message told;
        try {
            told = readFrom(Message.read(new String(asked.readAllBytes(), StandardCharsets.UTF_8))).run();
        } catch (IllegalArgumentException refused) {
            told = Message.empty().with("failed", refused.getMessage());
        }
        answer.write(told.write().getBytes(StandardCharsets.UTF_8));
        answer.flush();
    }

    private static ConfinedScript readFrom(Message asked) {
        return new ConfinedScript(asked.text("source").orElseThrow(), asked.text("name").orElseThrow(),
                Path.of(asked.text("folder").orElseThrow()), Duration.ofSeconds(asked.number("seconds").orElseThrow()),
                asked.texts("given").stream().map(GivenAccess::named).collect(Collectors.toSet()));
    }

    private Message run() {
        PrintedSoFar printed = new PrintedSoFar();
        try (Interpreter interpreter = Interpreter.createOn(ports(), printed, bounds())) {
            interpreter.defineNewWordsIn(source);
            ScriptOutcome outcome = interpreter.runScript(source, name);
            return Message.empty().with("ended", outcome.conclusion().name())
                    .with("value", interpreter.display(outcome))
                    .with("printed", printed.text.toString()).with("cut", printed.isCut)
                    .with("used", nameServices(interpreter, this::isGiven))
                    .with("refused", nameServices(interpreter, service -> !isGiven(service)));
        }
    }

    private static List<String> nameServices(Interpreter interpreter, Predicate<HostService> wanted) {
        return interpreter.servicesAskedFor().stream().filter(wanted)
                .map(service -> service.name().toLowerCase(Locale.ROOT).replace('_', '-')).toList();
    }

    private boolean isGiven(HostService service) {
        return given.stream().anyMatch(access -> access.services().contains(service));
    }

    private Bounds bounds() {
        Bounds bounds = Bounds.standard().withTimeLimit(longest).withMemoryCeiling(MOST_MEMORY);
        for (HostService service : HostService.values()) {
            bounds = isGiven(service) ? bounds.grant(service) : bounds;
        }
        return bounds;
    }

    private HostPorts ports() {
        HostPorts ports = new JavaHost().ports();
        if (isGiven(HostService.FILES)) {
            FileSystemPort files = FileSystemPort.rootFileSystem(folder);
            ports = ports.withFiles(given.contains(GivenAccess.WRITE) ? files : files.readOnlyFileSystem());
        }
        return isGiven(HostService.NETWORK)
                ? ports.withNetwork(new JavaSocket(Uts46::toAsciiHostName))
                        .withSecureTransport(new JavaSecureTransport())
                        .withCertificateAuthority(new JavaCertificateAuthority())
                : ports;
    }

    private static final class PrintedSoFar implements OutputPort {

        private final StringBuilder text = new StringBuilder();
        private boolean isCut;

        @Override
        public void write(String more) {
            int room = MOST_PRINTED - text.length();
            isCut = isCut || more.length() > room;
            text.append(more, 0, Math.min(room, more.length()));
        }
    }
}
