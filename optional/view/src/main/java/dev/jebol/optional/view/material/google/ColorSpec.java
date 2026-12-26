/*
 * Copyright 2025 Google LLC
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

import dev.jebol.optional.view.material.google.DynamicScheme.Platform;
import java.util.Optional;

public interface ColorSpec {

  public enum SpecVersion {
    SPEC_2021,
    SPEC_2025,
    SPEC_2026,
  }

  public DynamicColor primaryPaletteKeyColor();

  public DynamicColor secondaryPaletteKeyColor();

  public DynamicColor tertiaryPaletteKeyColor();

  public DynamicColor neutralPaletteKeyColor();

  public DynamicColor neutralVariantPaletteKeyColor();

  public DynamicColor errorPaletteKeyColor();

  public DynamicColor background();

  public DynamicColor onBackground();

  public DynamicColor surface();

  public DynamicColor surfaceDim();

  public DynamicColor surfaceBright();

  public DynamicColor surfaceContainerLowest();

  public DynamicColor surfaceContainerLow();

  public DynamicColor surfaceContainer();

  public DynamicColor surfaceContainerHigh();

  public DynamicColor surfaceContainerHighest();

  public DynamicColor onSurface();

  public DynamicColor surfaceVariant();

  public DynamicColor onSurfaceVariant();

  public DynamicColor inverseSurface();

  public DynamicColor inverseOnSurface();

  public DynamicColor outline();

  public DynamicColor outlineVariant();

  public DynamicColor shadow();

  public DynamicColor scrim();

  public DynamicColor surfaceTint();

  public DynamicColor primary();

  public DynamicColor primaryDim();

  public DynamicColor onPrimary();

  public DynamicColor primaryContainer();

  public DynamicColor onPrimaryContainer();

  public DynamicColor inversePrimary();

  public DynamicColor secondary();

  public DynamicColor secondaryDim();

  public DynamicColor onSecondary();

  public DynamicColor secondaryContainer();

  public DynamicColor onSecondaryContainer();

  public DynamicColor tertiary();

  public DynamicColor tertiaryDim();

  public DynamicColor onTertiary();

  public DynamicColor tertiaryContainer();

  public DynamicColor onTertiaryContainer();

  public DynamicColor error();

  public DynamicColor errorDim();

  public DynamicColor onError();

  public DynamicColor errorContainer();

  public DynamicColor onErrorContainer();

  public DynamicColor primaryFixed();

  public DynamicColor primaryFixedDim();

  public DynamicColor onPrimaryFixed();

  public DynamicColor onPrimaryFixedVariant();

  public DynamicColor secondaryFixed();

  public DynamicColor secondaryFixedDim();

  public DynamicColor onSecondaryFixed();

  public DynamicColor onSecondaryFixedVariant();

  public DynamicColor tertiaryFixed();

  public DynamicColor tertiaryFixedDim();

  public DynamicColor onTertiaryFixed();

  public DynamicColor onTertiaryFixedVariant();

  public DynamicColor controlActivated();

  public DynamicColor controlNormal();

  public DynamicColor controlHighlight();

  public DynamicColor textPrimaryInverse();

  public DynamicColor textSecondaryAndTertiaryInverse();

  public DynamicColor textPrimaryInverseDisableOnly();

  public DynamicColor textSecondaryAndTertiaryInverseDisabled();

  public DynamicColor textHintInverse();

  public DynamicColor highestSurface(DynamicScheme s);

  Hct getHct(DynamicScheme scheme, DynamicColor color);

  double getTone(DynamicScheme scheme, DynamicColor color);

  public TonalPalette getPrimaryPalette(
      Variant variant, Hct sourceColorHct, boolean isDark, Platform platform, double contrastLevel);

  public TonalPalette getSecondaryPalette(
      Variant variant, Hct sourceColorHct, boolean isDark, Platform platform, double contrastLevel);

  public TonalPalette getTertiaryPalette(
      Variant variant, Hct sourceColorHct, boolean isDark, Platform platform, double contrastLevel);

  public TonalPalette getNeutralPalette(
      Variant variant, Hct sourceColorHct, boolean isDark, Platform platform, double contrastLevel);

  public TonalPalette getNeutralVariantPalette(
      Variant variant, Hct sourceColorHct, boolean isDark, Platform platform, double contrastLevel);

  public Optional<TonalPalette> getErrorPalette(
      Variant variant, Hct sourceColorHct, boolean isDark, Platform platform, double contrastLevel);
}
