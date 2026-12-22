package org.jebol.adapter.web;

import java.util.List;

record SiteExtensions(boolean limited, List<String> required) {

    private static final String ONLY_THESE = "only-extensions";

    static SiteExtensions fromArguments(List<String> arguments) {
        if (arguments.isEmpty() || !arguments.get(0).equals(ONLY_THESE)) {
            return new SiteExtensions(false, List.of());
        }
        return new SiteExtensions(true, arguments.subList(1, arguments.size()));
    }

    boolean allows(String extension) {
        return !limited || required.contains(extension);
    }
}
