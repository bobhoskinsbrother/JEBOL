package dev.jebol.devtools;

import dev.jebol.domain.host.GuiLook;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public record AppDeclaration(
        Path directory,
        String title,
        String identity,
        String version,
        int build,
        Path icon,
        String summary,
        String publisher,
        String contact,
        Optional<String> website,
        Category category,
        Colour colour,
        Optional<Colour> declaredColour,
        GuiLook look,
        Map<Service, String> uses,
        List<String> requires,
        Product product,
        ReachOfFiles files,
        String entry,
        Optional<Path> iconForeground,
        Optional<String> command,
        Optional<String> downloads,
        Optional<String> repository,
        Optional<String> licence) {

    AppDeclaration withVersion(String released) {
        return new AppDeclaration(directory, title, identity, released, build, icon, summary, publisher, contact, website,
                category, colour, declaredColour, look, uses, requires, product, files, entry, iconForeground, command,
                downloads, repository, licence);
    }
}
