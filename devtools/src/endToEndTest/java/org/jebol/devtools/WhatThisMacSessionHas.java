package org.jebol.devtools;

import org.jebol.testing.Needs;
import org.jebol.testing.RequirementCheck;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;

public final class WhatThisMacSessionHas implements RequirementCheck {

    private static final String SESSION_WITH_A_WINDOW_SERVER = "Aqua";

    @Override
    public Set<Needs> answers() {
        return EnumSet.of(Needs.NO_WINDOW_SERVER);
    }

    @Override
    public Optional<String> shortfall(Needs need) {
        String session = readLaunchdSession();
        return session.equals(SESSION_WITH_A_WINDOW_SERVER)
                ? Optional.of("this runs in the signed-in " + session + " session, which has a window server;"
                        + " ci try-mac --outside-session runs it outside")
                : Optional.empty();
    }

    @Override
    public boolean requirementsMustBeMet() {
        return Boolean.getBoolean("jebol.requirementsMustBeMet");
    }

    private static String readLaunchdSession() {
        try {
            Process asking = new ProcessBuilder("launchctl", "managername").redirectErrorStream(true).start();
            String answer = new String(asking.getInputStream().readAllBytes(), StandardCharsets.UTF_8).strip();
            asking.waitFor();
            return answer;
        } catch (IOException unasked) {
            return "unknown";
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return "unknown";
        }
    }
}
