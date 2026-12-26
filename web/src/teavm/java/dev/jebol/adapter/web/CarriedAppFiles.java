package dev.jebol.adapter.web;

import dev.jebol.application.ListedFiles;
import org.teavm.jso.JSBody;
import org.teavm.jso.core.JSArrayReader;
import org.teavm.jso.core.JSString;
import org.teavm.jso.typedarrays.Int8Array;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

final class CarriedAppFiles {

    private CarriedAppFiles() {
    }

    static ListedFiles fetchedByWorker() {
        JSArrayReader<JSString> fetched = listNames();
        List<String> names = new ArrayList<>();
        for (int at = 0; at < fetched.getLength(); at++) {
            names.add(fetched.get(at).stringValue());
        }
        return ListedFiles.of(names, name -> BrowserStore.asBytes(readContents(name)));
    }

    static Optional<String> readText(String name) {
        return Optional.ofNullable(readContents(name))
                .map(contents -> new String(BrowserStore.asBytes(contents), StandardCharsets.UTF_8));
    }

    @JSBody(script = "return Array.from(jebolAppFiles.keys());")
    private static native JSArrayReader<JSString> listNames();

    @JSBody(params = "name", script = "return jebolAppFiles.get(name) || null;")
    private static native Int8Array readContents(String name);
}
