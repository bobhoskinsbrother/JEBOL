package org.jebol.optional.midi;

import org.jebol.application.OptionalLibraryFile;

public final class MidiLibraryFile implements OptionalLibraryFile {

    @Override
    public String fileName() {
        return "sys-ports-midi.reb";
    }

    @Override
    public String loadsAfter() {
        return "sys-start.reb";
    }
}
