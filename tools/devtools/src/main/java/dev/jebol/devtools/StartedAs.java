package dev.jebol.devtools;

import java.nio.file.Path;
import java.util.List;

record StartedAs(String inUsage, String typed, Path jar, List<String> programForLlm) {

    static final String DEVTOOLS_JAR = "java -jar jebol-devtools.jar";
    static final String JEBOL = "jebol";

    static StartedAs jar(String java, Path jar) {
        String named = jar.toString();
        return new StartedAs(DEVTOOLS_JAR, "java -jar " + (named.contains(" ") ? '"' + named + '"' : named), jar,
                List.of(java, "-jar", named));
    }

    static StartedAs jebol(Path jar) {
        return new StartedAs(JEBOL, JEBOL, jar, List.of(JEBOL));
    }
}
