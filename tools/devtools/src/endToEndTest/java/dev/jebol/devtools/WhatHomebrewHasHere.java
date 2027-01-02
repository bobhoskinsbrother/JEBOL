package dev.jebol.devtools;

import dev.jebol.testing.Needs;
import dev.jebol.testing.RequirementCheck;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;

public final class WhatHomebrewHasHere implements RequirementCheck {

    private static final Path HOMEBREW = Path.of("/opt/homebrew");
    private static final String JAVA = "openjdk@" + JavaRequired.VERSION;

    @Override
    public Set<Needs> answers() {
        return EnumSet.of(Needs.HOMEBREW_WITH_JAVA);
    }

    @Override
    public Optional<String> shortfall(Needs need) {
        if (!Files.isExecutable(HOMEBREW.resolve("bin/brew"))) {
            return Optional.of("there is no Homebrew in " + HOMEBREW);
        }
        return Files.isDirectory(HOMEBREW.resolve("opt/" + JAVA))
                ? Optional.empty() : Optional.of("Homebrew has no " + JAVA + "; brew install " + JAVA + " installs it");
    }

    @Override
    public boolean requirementsMustBeMet() {
        return Boolean.getBoolean("jebol.requirementsMustBeMet");
    }
}
