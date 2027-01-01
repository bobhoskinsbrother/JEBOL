package dev.jebol.devtools;

import java.nio.file.Path;
import java.util.List;

public final class JebolPackages {

    private JebolPackages() {
    }

    public static void main(String[] arguments) {
        String manager = arguments[0];
        Path declared = Path.of(arguments[1]);
        Path command = Path.of(arguments[2]);
        String version = arguments[3];
        Workshop workshop = new Workshop(declared, Path.of(arguments[4]), true,
                () -> Path.of(System.getProperty("java.home")), List::of, new OwnPrograms(), System.out::println,
                System.err::println);
        try {
            make(manager, new JebolContents(workshop.readDeclaration().withVersion(version), command), workshop);
        } catch (PackagingRefused refused) {
            System.err.println(refused.getMessage());
            System.exit(1);
        }
    }

    private static void make(String manager, JebolContents jebol, Workshop workshop) {
        switch (manager) {
            case "brew" -> new PackageBrew(workshop).make(jebol);
            case "apt" -> new PackageApt(workshop).make(jebol);
            case "winget" -> new JebolForWinget(workshop).make(jebol);
            default -> throw new PackagingRefused("no package manager is called " + manager);
        }
    }
}
