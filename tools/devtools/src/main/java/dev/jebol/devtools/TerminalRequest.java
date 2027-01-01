package dev.jebol.devtools;

import dev.jebol.domain.read.Transcoder;
import dev.jebol.domain.value.AnyBlockValue;
import dev.jebol.domain.value.SetWordValue;
import dev.jebol.domain.value.Value;
import dev.jebol.domain.value.WordValue;

import java.io.IOException;
import java.io.InputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

final class TerminalRequest {

    private static final String REBOL = "--rebol";

    private TerminalRequest() {
    }

    static boolean hasRequest(String name) {
        return RequestNames.carried.contains(name);
    }

    static int run(String java, Path tools, Path here, String request, List<String> words, PrintStream out) {
        if (!hasRequest(request)) {
            throw new MisusedCommand("");
        }
        List<String> arguments = new ArrayList<>(List.of(here.toString(),
                words.contains(REBOL) ? "rebol" : "text", request));
        words.stream().filter(word -> !word.equals(REBOL)).forEach(arguments::add);
        return Workbench.ask(java, tools, arguments, out);
    }

    private static final class RequestNames {
        private static final Set<String> carried = read();

        private static Set<String> read() {
            try (InputStream source = Carried.class.getResourceAsStream("workbench/messages.reb")) {
                if (source == null) {
                    return Set.of();
                }
                List<Value> declared = Transcoder.transcode(new String(source.readAllBytes(), StandardCharsets.UTF_8))
                        .values().orElseThrow().remaining();
                List<Value> fields = ((AnyBlockValue) declared.getLast()).remaining();
                for (int at = 0; at + 1 < fields.size(); at++) {
                    if (fields.get(at) instanceof SetWordValue name && name.canonical().equals("requests")) {
                        List<Value> rules = ((AnyBlockValue) fields.get(at + 1)).remaining();
                        Set<String> names = new HashSet<>();
                        for (int entry = 0; entry < rules.size(); entry += 4) {
                            names.add(((WordValue) rules.get(entry)).canonical());
                        }
                        return Set.copyOf(names);
                    }
                }
                throw new IllegalStateException("the tools jar carries no service request rules");
            } catch (IOException unreadable) {
                throw new PackagingRefused("cannot read the dev tools' service request rules");
            }
        }
    }
}
