package org.jebol.domain.host;

public interface LocationMoves {

    void moved(Position position);

    void lost(String because);
}
