package dev.jebol.devtools.gradle;

import org.gradle.api.tasks.TaskAction;
import dev.jebol.devtools.Platform;
import dev.jebol.devtools.Workshop;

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
