package dev.jebol.devtools;

import java.nio.file.Path;
import java.util.List;

public final class DevtoolsPackages {

    private DevtoolsPackages() {
    }

    public static void main(String[] arguments) {
        Path app = Path.of(arguments[0]);
        Path java = Path.of(System.getProperty("java.home"));
        Workshop workshop = new Workshop(app, app.resolve("build/jebol"), true,
                () -> java, List::of, new OwnPrograms(), System.out::println,
                System.err::println);
        try {
            packageFor(workshop, new DevtoolsRelease(java.resolve("jmods"))).make();
        } catch (PackagingRefused refused) {
            System.err.println(refused.getMessage());
            System.exit(1);
        }
    }

    private static AppPackage packageFor(Workshop workshop, DevtoolsRelease release) {
        return switch (Platform.runningHere()) {
            case WINDOWS -> new DevtoolsWindows(workshop, release);
            case MACOS -> new DevtoolsMac(workshop, release);
            default -> new DevtoolsDeb(workshop, release);
        };
    }
}
