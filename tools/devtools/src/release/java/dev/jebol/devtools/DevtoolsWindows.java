package dev.jebol.devtools;

import java.util.List;

final class DevtoolsWindows extends PackageWindows {

    private final DevtoolsRelease release;

    DevtoolsWindows(Workshop workshop, DevtoolsRelease release) {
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
}
