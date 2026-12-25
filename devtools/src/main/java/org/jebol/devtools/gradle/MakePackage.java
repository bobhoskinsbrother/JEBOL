package org.jebol.devtools.gradle;

import org.gradle.api.provider.Property;
import org.gradle.api.tasks.Internal;
import org.gradle.api.tasks.TaskAction;
import org.jebol.devtools.Packaging;

public abstract class MakePackage extends AppTask {

    @Internal
    public abstract Property<Packaging> getPackaging();

    @TaskAction
    public void make() {
        getPackaging().get().in(workshop()).make();
    }
}
