package dev.jebol.dev;

import java.util.List;

interface DebuggedOnPhone {

    List<String> foldersHere();

    int newestStart();

    void connect(int portHere);

    void connectAgain(int portHere);

    void close();
}
