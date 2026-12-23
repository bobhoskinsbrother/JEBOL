package org.jebol.domain.eval;

import org.jebol.domain.value.ImageModification;
import org.jebol.domain.value.ImageStorage;
import org.jebol.domain.value.ImageValue;
import org.jebol.domain.value.PairValue;
import org.jebol.domain.value.Value;

import java.util.List;

public final class ImageActions extends SeriesActions {

    private final ImageValue picture;

    public ImageActions(ImageValue picture) {
        this.picture = picture;
    }

    @Override
    ImageValue held() {
        return picture;
    }

    @Override
    public Value poke(Value position, Value written) {
        int at = position instanceof PairValue
                ? (int) picture.findPositionNamedBy(position, true)
                : (int) position.asPosition();
        ImagePath.write(picture, at, written);
        return written;
    }

    @Override
    public void takeOutFrom(int oneBasedIndex, int howMany) {
        if (howMany > 0) {
            picture.storage().removeFrom(oneBasedIndex, howMany);
        }
    }

    @Override
    public Value complement() {
        ImageStorage flipped = ImageStorage.of(
                picture.storage().wide(), picture.storage().high());
        for (int pixel = 1; pixel <= picture.storage().length(); pixel++) {
            int[] channels = picture.storage().readPixelAt(pixel);
            flipped.setColourAt(pixel,
                    ~channels[0] & 0xFF, ~channels[1] & 0xFF, ~channels[2] & 0xFF);
            flipped.setAlphaAt(pixel, ~channels[3] & 0xFF);
        }
        return new ImageValue(flipped, 1);
    }


    @Override
    Value ofSameKindHolding(List<Value> items) {
        ImageValue made = ImageValue.of(items.size(), items.isEmpty() ? 0 : 1);
        for (int at = 1; at <= items.size(); at++) {
            ImagePath.write(made, at, items.get(at - 1));
        }
        return made;
    }

    @Override
    public Value append(Asked asked) {
        return modify(ImageModification.Kind.APPEND, asked);
    }

    @Override
    public Value insert(Asked asked) {
        return modify(ImageModification.Kind.INSERT, asked);
    }

    private Value modify(ImageModification.Kind kind, Asked asked) {
        return ImageModification.modify(kind, picture, asked.given(), asked.refinementsAsked().contains("only"),
                asked.partAsked(), asked.timesAsked());
    }
}
