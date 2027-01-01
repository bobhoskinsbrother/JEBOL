package dev.jebol.dev;

import dev.jebol.adapter.host.JavaHost;
import dev.jebol.application.Interpreter;
import dev.jebol.application.ScriptOutcome;

import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

final class SiteDeclaration {

    private static final String READ = "app: decode 'json written  either block? app/files [app/files] [none]";
    private static final String WRITE = """
            app/files: names
            unless empty? tests [app/tests: tests]
            also encode 'json app remove/key app 'tests""";

    private final Interpreter json = new JavaHost().create();
    private final Set<String> packaged;

    SiteDeclaration(byte[] written) {
        json.define("written", new String(written, StandardCharsets.UTF_8));
        ScriptOutcome read = json.run(READ);
        if (!read.succeeded() || !(read.asHostValue() instanceof List<?> files)) {
            throw new IllegalArgumentException("it names no files");
        }
        packaged = files.stream().map(String::valueOf).collect(Collectors.toUnmodifiableSet());
    }

    Set<String> packagedFiles() {
        return packaged;
    }

    synchronized byte[] writeNaming(Collection<String> names, Collection<String> tests) {
        json.define("names", List.copyOf(names));
        json.define("tests", List.copyOf(tests));
        return String.valueOf(json.run(WRITE).asHostValue()).getBytes(StandardCharsets.UTF_8);
    }
}
