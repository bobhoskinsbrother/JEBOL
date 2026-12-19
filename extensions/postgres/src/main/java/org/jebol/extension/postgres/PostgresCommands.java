package org.jebol.extension.postgres;

import org.jebol.application.Command;
import org.jebol.application.ExtensionCommand;
import org.jebol.domain.value.StringValue;
import org.jebol.domain.value.Value;
import org.postgresql.util.DriverInfo;

import java.util.List;

final class PostgresCommands {

    List<ExtensionCommand> commands() {
        return List.of(
                new ExtensionCommand("info", "{Returns info about the Postgres extension and its driver}", this::info));
    }

    private Value info(Command call) {
        return StringValue.of("driver: " + DriverInfo.DRIVER_FULL_NAME + "\n");
    }
}
