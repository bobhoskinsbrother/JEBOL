package dev.jebol.devtools;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

record StartProgram(AppDeclaration declaration, Launched launched, int javaVersion, String needed) {

    private static final String SOURCE = "StartJava.cs";
    private static final String COMPILER = "Microsoft.NET\\Framework64\\v4.0.30319\\csc.exe";

    void compile(Path icon, Path target, Workshop workshop) {
        Path compiler = Path.of(System.getenv().getOrDefault("SystemRoot", "C:\\Windows"), COMPILER);
        if (!Files.isRegularFile(compiler)) {
            throw new PackagingRefused("this needs the C# compiler Windows has in " + compiler + ", which is not there");
        }
        try {
            Path folder = Files.createDirectories(target.toAbsolutePath().getParent());
            Path source = Files.createTempFile("jebol-start-java", ".cs");
            try {
                Files.writeString(source, write());
                workshop.run(List.of(compiler.toString(), "/nologo", "/warnaserror", "/optimize", "/utf8output",
                        "/codepage:65001", "/target:exe", "/win32icon:" + icon, "/out:" + target, source.toString()),
                        folder, Map.of(), "the program that starts Java was not compiled");
            } finally {
                Files.delete(source);
            }
        } catch (IOException unwritten) {
            throw new UncheckedIOException(unwritten);
        }
    }

    String write() {
        String source = readSource();
        for (Map.Entry<String, String> each : Map.of(
                "title", declaration.title(),
                "summary", declaration.summary(),
                "publisher", declaration.publisher(),
                "version", declaration.version(),
                "command", declaration.command().orElseThrow(),
                "java", Integer.toString(javaVersion),
                "needed", needed,
                "options", String.join(" ", launched.options()),
                "mainClass", launched.mainClass()).entrySet()) {
            source = source.replace("${" + each.getKey() + "}", each.getValue().replace("\"", "\"\""));
        }
        return source;
    }

    private static String readSource() {
        try (InputStream carried = StartProgram.class.getResourceAsStream(SOURCE)) {
            return new String(carried.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException unread) {
            throw new UncheckedIOException(unread);
        }
    }
}
