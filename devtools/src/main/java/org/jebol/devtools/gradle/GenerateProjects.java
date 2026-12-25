package org.jebol.devtools.gradle;

import org.gradle.api.tasks.TaskAction;
import org.jebol.devtools.Platform;
import org.jebol.devtools.Workshop;

public abstract class GenerateProjects extends AppTask {

    @TaskAction
    public void generateEach() {
        Workshop workshop = workshop();
        workshop.readDeclaration();
        for (Platform platform : Platform.values()) {
            workshop.generate(platform);
        }
    }
}
