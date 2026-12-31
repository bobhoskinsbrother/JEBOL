package dev.jebol.devtools;

import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

record ManagersFields(AppDeclaration declaration) {

    enum Field {
        COMMAND(AppDeclaration::command, "command: notes", "the word that starts the app once it is installed"),
        DOWNLOADS(AppDeclaration::downloads, "downloads: https://example.com/notes/:version/",
                "where you put what is downloaded"),
        REPOSITORY(AppDeclaration::repository, "repository: https://example.com/apt/",
                "the address the app's APT repository is always at"),
        WEBSITE(AppDeclaration::website, "website: https://example.com/notes", "the app's page, which people are shown"),
        LICENCE(AppDeclaration::licence, "licence: {MIT}", "the licence the app is given out under");

        private final Function<AppDeclaration, Optional<String>> read;
        private final String example;
        private final String meaning;

        Field(Function<AppDeclaration, Optional<String>> read, String example, String meaning) {
            this.read = read;
            this.example = example;
            this.meaning = meaning;
        }
    }

    static ManagersFields require(String manager, AppDeclaration declaration, List<Field> needed) {
        List<Field> missing = needed.stream().filter(field -> field.read.apply(declaration).isEmpty()).toList();
        if (!missing.isEmpty()) {
            throw new PackagingRefused(missing.stream().map(field -> "  " + field.example + "  " + field.meaning)
                    .collect(Collectors.joining("\n", "a package for " + manager
                            + " needs more in app.reb, so nothing was made. Add, with your own:\n", "")));
        }
        return new ManagersFields(declaration);
    }

    String command() {
        return declaration.command().orElseThrow();
    }

    String addressOf(String file) {
        return asFolder(declaration.downloads().orElseThrow().replace(":version", declaration.version())) + file;
    }

    String repositoryAddress() {
        return asFolder(declaration.repository().orElseThrow());
    }

    private static String asFolder(String address) {
        return address.endsWith("/") ? address : address + "/";
    }
}
