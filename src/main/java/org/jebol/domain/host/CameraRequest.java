package org.jebol.domain.host;

import org.jebol.domain.value.Lists;

import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;

public record CameraRequest(Choice choice, int number, Optional<FrameSize> size, OptionalDouble rate) {

    public enum Choice {
        FIRST,
        NUMBERED,
        FACING_FRONT,
        FACING_BACK
    }

    private static final String FRONT = "front";
    private static final String BACK = "back";

    public static final CameraRequest FIRST_CAMERA =
            new CameraRequest(Choice.FIRST, 1, Optional.empty(), OptionalDouble.empty());

    public static Optional<CameraRequest> fromWords(List<String> words) {
        if (words.isEmpty()) {
            return Optional.of(FIRST_CAMERA);
        }
        if (words.size() > 1) {
            return Optional.empty();
        }
        String word = Lists.first(words);
        return switch (word) {
            case FRONT -> Optional.of(requestFor(Choice.FACING_FRONT, 1));
            case BACK -> Optional.of(requestFor(Choice.FACING_BACK, 1));
            default -> parsePositiveNumber(word).map(number -> requestFor(Choice.NUMBERED, number));
        };
    }

    private static CameraRequest requestFor(Choice choice, int number) {
        return new CameraRequest(choice, number, Optional.empty(), OptionalDouble.empty());
    }

    private static Optional<Integer> parsePositiveNumber(String word) {
        if (word.isEmpty() || word.length() > 4 || !word.chars().allMatch(Character::isDigit)) {
            return Optional.empty();
        }
        int number = Integer.parseInt(word);
        return number < 1 ? Optional.empty() : Optional.of(number);
    }

    public CameraRequest withSize(FrameSize asked) {
        return new CameraRequest(choice, number, Optional.of(asked), rate);
    }

    public CameraRequest withRate(double asked) {
        return new CameraRequest(choice, number, size, OptionalDouble.of(asked));
    }

    public Optional<CameraDevice> choose(List<CameraDevice> cameras) {
        return switch (choice) {
            case FIRST -> cameras.stream().findFirst();
            case NUMBERED -> cameras.stream().filter(camera -> camera.id() == number).findFirst();
            case FACING_FRONT -> cameras.stream().filter(camera -> camera.facing() == CameraFacing.FRONT).findFirst();
            case FACING_BACK -> cameras.stream().filter(camera -> camera.facing() == CameraFacing.BACK).findFirst();
        };
    }
}
