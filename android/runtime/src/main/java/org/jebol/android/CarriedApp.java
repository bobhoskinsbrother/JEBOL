package org.jebol.android;

import android.content.Context;

import org.jebol.application.ListedFiles;
import org.jebol.domain.host.DeclaredApp;
import org.jebol.domain.host.FilePort;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;

public record CarriedApp(List<String> files, String entry, DeclaredApp declared, Function<String, byte[]> reader) {

    private static final String FOLDER = "/jebol-app/";

    public static CarriedApp read() {
        return parse(new String(readResource("app.json"), StandardCharsets.UTF_8));
    }

    static CarriedApp lastRun(Context context) {
        CarriedApp carried = read();
        return FetchedFiles.lastFetched(context).map(carried::withFiles).orElse(carried);
    }

    public CarriedApp withFiles(FetchedFiles fetched) {
        return new CarriedApp(fetched.names(), entry, declared, fetched::read);
    }

    public static CarriedApp parse(String described) {
        try {
            JSONObject app = new JSONObject(described);
            JSONArray listed = app.getJSONArray("files");
            List<String> named = new ArrayList<>();
            for (int at = 0; at < listed.length(); at++) {
                named.add(listed.getString(at));
            }
            return new CarriedApp(List.copyOf(named), app.getString("entry"), DeclaredApp.fromWritten(
                    app.optString("colour", null), app.optString("look", null)), CarriedApp::readResource);
        } catch (JSONException unreadable) {
            throw new IllegalStateException("the APK's app.json is not one assembleSite would write: " + described,
                    unreadable);
        }
    }

    public FilePort asFiles() {
        return ListedFiles.of(files, reader);
    }

    public Optional<String> readEntry() {
        return readText(entry);
    }

    Optional<String> readText(String name) {
        return files.contains(name)
                ? Optional.of(new String(reader.apply(name), StandardCharsets.UTF_8))
                : Optional.empty();
    }

    private static byte[] readResource(String name) {
        try (InputStream carried = CarriedApp.class.getResourceAsStream(FOLDER + name)) {
            if (carried == null) {
                throw new IllegalStateException("the APK carries no " + FOLDER + name);
            }
            return carried.readAllBytes();
        } catch (IOException unreadable) {
            throw new UncheckedIOException(unreadable);
        }
    }
}
