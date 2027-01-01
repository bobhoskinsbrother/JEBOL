package dev.jebol.devtools;

import java.nio.file.Path;
import java.util.List;

final class DevtoolsDeb extends PackageDeb {

    private static final String USED_BY_JPACKAGE = "fakeroot";

    private final DevtoolsRelease release;

    DevtoolsDeb(Workshop workshop, DevtoolsRelease release) {
        super(workshop);
        this.release = release;
    }

    @Override
    protected AppDeclaration readDeclaration() {
        return DevtoolsRelease.declareWithBuild(super.readDeclaration());
    }

    @Override
    protected List<String> linkOptions(AppDeclaration declaration) {
        return release.linkOptions();
    }

    @Override
    protected List<List<String>> platformArgumentSets(AppDeclaration declaration, Path resources) {
        return super.platformArgumentSets(declaration, resources).stream()
                .map(arguments -> joined(arguments, List.of("--linux-package-deps", USED_BY_JPACKAGE))).toList();
    }
}
