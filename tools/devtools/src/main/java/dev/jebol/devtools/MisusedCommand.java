package dev.jebol.devtools;

final class MisusedCommand extends PackagingRefused {

    private static final long serialVersionUID = 1L;

    MisusedCommand(String because) {
        super(because);
    }

    String describeWith(String usage) {
        return getMessage().isEmpty() ? usage : getMessage() + "\n" + usage;
    }
}
