package dev.jebol.devtools;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;

record DevtoolsRelease(Path modulesToLink) {

    private static final List<String> USED_BY_THE_TOOLS = List.of("java.sql", "java.net.http", "java.instrument",
            "java.management", "java.naming", "jdk.compiler", "jdk.jlink", "jdk.jpackage", "jdk.unsupported");

    DevtoolsRelease {
        if (!Files.isRegularFile(modulesToLink.resolve("java.base.jmod"))) {
            throw new PackagingRefused("the app carries a Java that makes others, which is linked from Java's jmods, and "
                    + modulesToLink + " has none. Temurin gives them out as a download of their own, to unpack into the Java's folder");
        }
    }

    static AppDeclaration declareWithBuild(AppDeclaration declaration) {
        return declaration.withVersion(declaration.version() + "." + declaration.build());
    }

    List<String> linkOptions() {
        String modules = String.join(",", Stream.concat(DesktopPackage.RUNTIME_MODULES.stream(),
                USED_BY_THE_TOOLS.stream()).toList());
        return List.of("--module-path", modulesToLink.toString(), "--add-modules", modules,
                "--generate-linkable-runtime", "--strip-java-debug-attributes");
    }
}
