package dev.jebol.adapter.android;

import android.content.Context;
import android.content.pm.ApplicationInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.drawable.AdaptiveIconDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.Icon;

final class NotificationIcon {

    private static final int PIXELS = 96;
    private static final int PIXELS_OUTSIDE_THE_MASK = (int) (PIXELS * AdaptiveIconDrawable.getExtraInsetFraction());

    private NotificationIcon() {
    }

    static Icon choose(Context context, int whenAppHasNone) {
        ApplicationInfo app = context.getApplicationInfo();
        if (app.icon == 0) {
            return Icon.createWithResource(context, whenAppHasNone);
        }
        if (app.loadIcon(context.getPackageManager()) instanceof AdaptiveIconDrawable adaptive
                && adaptive.getMonochrome() != null) {
            return Icon.createWithBitmap(draw(adaptive.getMonochrome()));
        }
        return Icon.createWithResource(context, app.icon);
    }

    private static Bitmap draw(Drawable oneColour) {
        Bitmap drawn = Bitmap.createBitmap(PIXELS, PIXELS, Bitmap.Config.ARGB_8888);
        oneColour.setBounds(-PIXELS_OUTSIDE_THE_MASK, -PIXELS_OUTSIDE_THE_MASK,
                PIXELS + PIXELS_OUTSIDE_THE_MASK, PIXELS + PIXELS_OUTSIDE_THE_MASK);
        oneColour.draw(new Canvas(drawn));
        return drawn;
    }
}
