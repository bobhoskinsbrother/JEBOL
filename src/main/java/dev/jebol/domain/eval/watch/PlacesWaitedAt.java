package dev.jebol.domain.eval.watch;

import dev.jebol.domain.eval.Evaluator;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class PlacesWaitedAt {

    private record Place(String file, int line, int position) {
    }

    private final Evaluator evaluator;
    private final Set<List<Place>> waitedAt = new HashSet<>();

    public PlacesWaitedAt(Evaluator evaluator) {
        this.evaluator = evaluator;
    }

    public boolean comesBack() {
        List<Place> here = listOpenPlaces();
        return !here.isEmpty() && !waitedAt.add(here);
    }

    private List<Place> listOpenPlaces() {
        List<Place> places = new ArrayList<>();
        evaluator.visitOpenBlocksInnermostFirst(open -> {
            if (open.hasPlace()) {
                places.add(new Place(open.file(), open.line(), open.position()));
            }
            return true;
        });
        return places;
    }
}
