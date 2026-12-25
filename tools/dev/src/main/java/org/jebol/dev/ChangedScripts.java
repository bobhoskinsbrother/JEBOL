package org.jebol.dev;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Function;

final class ChangedScripts {

    private final Function<String, Optional<String>> findProblem;
    private final Consumer<String> say;
    private final Consumer<String> showProblem;
    private final Runnable startAgain;
    private final Map<String, String> broken = new LinkedHashMap<>();

    ChangedScripts(Function<String, Optional<String>> findProblem, Consumer<String> say,
                   Consumer<String> showProblem, Runnable startAgain) {
        this.findProblem = findProblem;
        this.say = say;
        this.showProblem = showProblem;
        this.startAgain = startAgain;
    }

    static String describe(List<String> names) {
        return "changed: " + String.join(", ", names);
    }

    synchronized void filesChanged(List<String> names) {
        say.accept(describe(names));
        broken.keySet().removeIf(name -> !names.contains(name) && findProblem.apply(name).isEmpty());
        broken.keySet().stream().filter(name -> !names.contains(name))
                .forEach(name -> say.accept(name + " still does not load, so nothing was started again."));
        names.forEach(this::check);
        if (broken.isEmpty()) {
            startAgain.run();
        }
    }

    synchronized void checkEntry(String name) {
        findProblem.apply(name).ifPresent(problem -> broken.put(name, problem));
    }

    private void check(String name) {
        Optional<String> problem = findProblem.apply(name);
        if (problem.isPresent()) {
            broken.put(name, problem.get());
            showProblem.accept(name + " does not load, so nothing was started again:\n" + problem.get());
        } else {
            broken.remove(name);
        }
    }

    synchronized List<String> listProblems() {
        return broken.entrySet().stream()
                .map(each -> each.getKey() + " does not load:\n" + each.getValue()).toList();
    }
}
