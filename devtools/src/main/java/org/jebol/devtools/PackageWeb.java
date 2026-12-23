package org.jebol.devtools;

import org.gradle.api.file.DirectoryProperty;
import org.gradle.api.tasks.Internal;
import org.gradle.api.tasks.TaskAction;

import java.nio.file.Path;

public abstract class PackageWeb extends AppTask {

    @Internal
    public abstract DirectoryProperty getSite();

    @TaskAction
    public void makeSite() {
        AppDeclaration declaration = declarationFor(Platform.WEB);
        generate(Platform.WEB);
        Path site = getSite().get().getAsFile().toPath();
        warnOfLeftOut(AppSite.make(declaration, site));
        getLogger().lifecycle("made the site in " + site);
    }
}
