package org.jebol.adapter.web;

import org.jebol.application.ListedFiles;
import org.teavm.jso.JSBody;
import org.teavm.jso.core.JSArrayReader;
import org.teavm.jso.core.JSString;
import org.teavm.jso.typedarrays.Int8Array;

import java.util.ArrayList;
import java.util.List;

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

    @JSBody(script = "return Array.from(jebolAppFiles.keys());")
    private static native JSArrayReader<JSString> listNames();

    @JSBody(params = "name", script = "return jebolAppFiles.get(name);")
    private static native Int8Array readContents(String name);
}
