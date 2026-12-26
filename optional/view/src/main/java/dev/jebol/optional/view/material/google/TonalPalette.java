/*
 * Copyright 2021 Google LLC
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
// Changed by JEBOL from material-color-utilities e7dd2e6b54aa: see scripts/import-material-colour.py.

package dev.jebol.optional.view.material.google;

import java.util.HashMap;
import java.util.Map;

public final class TonalPalette {
  Map<Integer, Integer> cache;
  Hct keyColor;
  double hue;
  double chroma;

  public static TonalPalette fromInt(int argb) {
    return fromHct(Hct.fromInt(argb));
  }

  public static TonalPalette fromHct(Hct hct) {
    return new TonalPalette(hct.getHue(), hct.getChroma(), hct);
  }

  public static TonalPalette fromHueAndChroma(double hue, double chroma) {
    final Hct keyColor = new KeyColor(hue, chroma).create();
    return new TonalPalette(hue, chroma, keyColor);
  }

  private TonalPalette(double hue, double chroma, Hct keyColor) {
    cache = new HashMap<>();
    this.hue = hue;
    this.chroma = chroma;
    this.keyColor = keyColor;
  }

  public int tone(int tone) {
    Integer color = cache.get(tone);
    if (color == null) {
      if (tone == 99 && Hct.isYellow(this.hue)) {
        color = averageArgb(this.tone(98), this.tone(100));
      } else {
        color = Hct.from(this.hue, this.chroma, tone).toInt();
      }
      cache.put(tone, color);
    }
    return color;
  }

  public Hct getHct(double tone) {
    if (tone == 99.0 && Hct.isYellow(hue)) {
      return Hct.fromInt(tone(99));
    }
    return Hct.from(this.hue, this.chroma, tone);
  }

  public double getChroma() {
    return this.chroma;
  }

  public double getHue() {
    return this.hue;
  }

  public Hct getKeyColor() {
    return this.keyColor;
  }

  private int averageArgb(int argb1, int argb2) {
    int red1 = (argb1 >>> 16) & 0xff;
    int green1 = (argb1 >>> 8) & 0xff;
    int blue1 = argb1 & 0xff;
    int red2 = (argb2 >>> 16) & 0xff;
    int green2 = (argb2 >>> 8) & 0xff;
    int blue2 = argb2 & 0xff;
    int red = Math.round((red1 + red2) / 2f);
    int green = Math.round((green1 + green2) / 2f);
    int blue = Math.round((blue1 + blue2) / 2f);
    return (255 << 24 | (red & 255) << 16 | (green & 255) << 8 | (blue & 255)) >>> 0;
  }

  private static final class KeyColor {
    private final double hue;
    private final double requestedChroma;

    private final Map<Integer, Double> chromaCache = new HashMap<>();
    private static final double MAX_CHROMA_VALUE = 200.0;

    public KeyColor(double hue, double requestedChroma) {
      this.hue = hue;
      this.requestedChroma = requestedChroma;
    }

    public Hct create() {

      final int pivotTone = 50;
      final int toneStepSize = 1;

      final double epsilon = 0.01;

      int lowerTone = 0;
      int upperTone = 100;
      while (lowerTone < upperTone) {
        final int midTone = (lowerTone + upperTone) / 2;
        boolean isAscending = maxChroma(midTone) < maxChroma(midTone + toneStepSize);
        boolean sufficientChroma = maxChroma(midTone) >= requestedChroma - epsilon;

        if (sufficientChroma) {

          if (Math.abs(lowerTone - pivotTone) < Math.abs(upperTone - pivotTone)) {
            upperTone = midTone;
          } else {
            if (lowerTone == midTone) {
              return Hct.from(this.hue, this.requestedChroma, lowerTone);
            }
            lowerTone = midTone;
          }
        } else {

          if (isAscending) {
            lowerTone = midTone + toneStepSize;
          } else {

            upperTone = midTone;
          }
        }
      }

      return Hct.from(this.hue, this.requestedChroma, lowerTone);
    }

    private double maxChroma(int tone) {
      if (chromaCache.get(tone) == null) {
        Double newChroma = Hct.from(hue, MAX_CHROMA_VALUE, tone).getChroma();
        if (newChroma != null) {
          chromaCache.put(tone, newChroma);
        }
      }
      return chromaCache.get(tone);
    }
  }
}
