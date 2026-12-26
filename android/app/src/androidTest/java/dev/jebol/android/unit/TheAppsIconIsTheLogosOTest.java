package dev.jebol.android.unit;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.Drawable;

import androidx.test.platform.app.InstrumentationRegistry;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class TheAppsIconIsTheLogosOTest {

    private static final int SIZE = 216;
    private static final int GAP = 42;
    private static final int RING = 66;
    private static final int TILE = 90;

    private final Context context = InstrumentationRegistry.getInstrumentation().getTargetContext();
    private final Drawable icon = context.getApplicationInfo().loadIcon(context.getPackageManager());

    @Test
    @DisplayName("the app's icon is a white dot in a white ring, on black")
    void drawsTheO() {
        Bitmap drawn = draw(icon);

        assertThat(colourAt(drawn, 0)).isEqualTo(Color.WHITE);
        assertThat(colourAt(drawn, GAP)).isEqualTo(Color.BLACK);
        assertThat(colourAt(drawn, RING)).isEqualTo(Color.WHITE);
        assertThat(colourAt(drawn, TILE)).isEqualTo(Color.BLACK);
    }

    @Test
    @DisplayName("and it has the one-colour form Android tints, which is see-through round the ring and the dot")
    void hasAOneColourForm() {
        assertThat(icon).isInstanceOf(AdaptiveIconDrawable.class);
        Drawable oneColour = ((AdaptiveIconDrawable) icon).getMonochrome();

        assertThat(oneColour).isNotNull();
        Bitmap drawn = draw(oneColour);
        assertThat(Color.alpha(colourAt(drawn, 0))).isEqualTo(255);
        assertThat(Color.alpha(colourAt(drawn, SIZE / 2 - 1))).isZero();
    }

    private static Bitmap draw(Drawable drawable) {
        Bitmap drawn = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888);
        drawable.setBounds(0, 0, SIZE, SIZE);
        drawable.draw(new Canvas(drawn));
        return drawn;
    }

    private static int colourAt(Bitmap drawn, int fromTheMiddle) {
        return drawn.getPixel(SIZE / 2 + fromTheMiddle, SIZE / 2);
    }
}
