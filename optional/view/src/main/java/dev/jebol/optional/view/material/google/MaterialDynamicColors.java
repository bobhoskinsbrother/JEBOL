/*
 * Copyright 2023 Google LLC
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

import java.util.Arrays;
import java.util.List;
import java.util.function.Supplier;

public final class MaterialDynamicColors {

  private static final ColorSpec colorSpec = new ColorSpec2021();

  public DynamicColor highestSurface(DynamicScheme s) {
    return colorSpec.highestSurface(s);
  }

  public DynamicColor primaryPaletteKeyColor() {
    return colorSpec.primaryPaletteKeyColor();
  }

  public DynamicColor secondaryPaletteKeyColor() {
    return colorSpec.secondaryPaletteKeyColor();
  }

  public DynamicColor tertiaryPaletteKeyColor() {
    return colorSpec.tertiaryPaletteKeyColor();
  }

  public DynamicColor neutralPaletteKeyColor() {
    return colorSpec.neutralPaletteKeyColor();
  }

  public DynamicColor neutralVariantPaletteKeyColor() {
    return colorSpec.neutralVariantPaletteKeyColor();
  }

  public DynamicColor errorPaletteKeyColor() {
    return colorSpec.errorPaletteKeyColor();
  }

  public DynamicColor background() {
    return colorSpec.background();
  }

  public DynamicColor onBackground() {
    return colorSpec.onBackground();
  }

  public DynamicColor surface() {
    return colorSpec.surface();
  }

  public DynamicColor surfaceDim() {
    return colorSpec.surfaceDim();
  }

  public DynamicColor surfaceBright() {
    return colorSpec.surfaceBright();
  }

  public DynamicColor surfaceContainerLowest() {
    return colorSpec.surfaceContainerLowest();
  }

  public DynamicColor surfaceContainerLow() {
    return colorSpec.surfaceContainerLow();
  }

  public DynamicColor surfaceContainer() {
    return colorSpec.surfaceContainer();
  }

  public DynamicColor surfaceContainerHigh() {
    return colorSpec.surfaceContainerHigh();
  }

  public DynamicColor surfaceContainerHighest() {
    return colorSpec.surfaceContainerHighest();
  }

  public DynamicColor onSurface() {
    return colorSpec.onSurface();
  }

  public DynamicColor surfaceVariant() {
    return colorSpec.surfaceVariant();
  }

  public DynamicColor onSurfaceVariant() {
    return colorSpec.onSurfaceVariant();
  }

  public DynamicColor inverseSurface() {
    return colorSpec.inverseSurface();
  }

  public DynamicColor inverseOnSurface() {
    return colorSpec.inverseOnSurface();
  }

  public DynamicColor outline() {
    return colorSpec.outline();
  }

  public DynamicColor outlineVariant() {
    return colorSpec.outlineVariant();
  }

  public DynamicColor shadow() {
    return colorSpec.shadow();
  }

  public DynamicColor scrim() {
    return colorSpec.scrim();
  }

  public DynamicColor surfaceTint() {
    return colorSpec.surfaceTint();
  }

  public DynamicColor primary() {
    return colorSpec.primary();
  }

  public DynamicColor primaryDim() {
    return colorSpec.primaryDim();
  }

  public DynamicColor onPrimary() {
    return colorSpec.onPrimary();
  }

  public DynamicColor primaryContainer() {
    return colorSpec.primaryContainer();
  }

  public DynamicColor onPrimaryContainer() {
    return colorSpec.onPrimaryContainer();
  }

  public DynamicColor inversePrimary() {
    return colorSpec.inversePrimary();
  }

  public DynamicColor primaryFixed() {
    return colorSpec.primaryFixed();
  }

  public DynamicColor primaryFixedDim() {
    return colorSpec.primaryFixedDim();
  }

  public DynamicColor onPrimaryFixed() {
    return colorSpec.onPrimaryFixed();
  }

  public DynamicColor onPrimaryFixedVariant() {
    return colorSpec.onPrimaryFixedVariant();
  }

  public DynamicColor secondary() {
    return colorSpec.secondary();
  }

  public DynamicColor secondaryDim() {
    return colorSpec.secondaryDim();
  }

  public DynamicColor onSecondary() {
    return colorSpec.onSecondary();
  }

  public DynamicColor secondaryContainer() {
    return colorSpec.secondaryContainer();
  }

  public DynamicColor onSecondaryContainer() {
    return colorSpec.onSecondaryContainer();
  }

  public DynamicColor secondaryFixed() {
    return colorSpec.secondaryFixed();
  }

  public DynamicColor secondaryFixedDim() {
    return colorSpec.secondaryFixedDim();
  }

  public DynamicColor onSecondaryFixed() {
    return colorSpec.onSecondaryFixed();
  }

  public DynamicColor onSecondaryFixedVariant() {
    return colorSpec.onSecondaryFixedVariant();
  }

  public DynamicColor tertiary() {
    return colorSpec.tertiary();
  }

  public DynamicColor tertiaryDim() {
    return colorSpec.tertiaryDim();
  }

  public DynamicColor onTertiary() {
    return colorSpec.onTertiary();
  }

  public DynamicColor tertiaryContainer() {
    return colorSpec.tertiaryContainer();
  }

  public DynamicColor onTertiaryContainer() {
    return colorSpec.onTertiaryContainer();
  }

  public DynamicColor tertiaryFixed() {
    return colorSpec.tertiaryFixed();
  }

  public DynamicColor tertiaryFixedDim() {
    return colorSpec.tertiaryFixedDim();
  }

  public DynamicColor onTertiaryFixed() {
    return colorSpec.onTertiaryFixed();
  }

  public DynamicColor onTertiaryFixedVariant() {
    return colorSpec.onTertiaryFixedVariant();
  }

  public DynamicColor error() {
    return colorSpec.error();
  }

  public DynamicColor errorDim() {
    return colorSpec.errorDim();
  }

  public DynamicColor onError() {
    return colorSpec.onError();
  }

  public DynamicColor errorContainer() {
    return colorSpec.errorContainer();
  }

  public DynamicColor onErrorContainer() {
    return colorSpec.onErrorContainer();
  }

  public DynamicColor controlActivated() {
    return colorSpec.controlActivated();
  }

  public DynamicColor controlNormal() {
    return colorSpec.controlNormal();
  }

  public DynamicColor controlHighlight() {
    return colorSpec.controlHighlight();
  }

  public DynamicColor textPrimaryInverse() {
    return colorSpec.textPrimaryInverse();
  }

  public DynamicColor textSecondaryAndTertiaryInverse() {
    return colorSpec.textSecondaryAndTertiaryInverse();
  }

  public DynamicColor textPrimaryInverseDisableOnly() {
    return colorSpec.textPrimaryInverseDisableOnly();
  }

  public DynamicColor textSecondaryAndTertiaryInverseDisabled() {
    return colorSpec.textSecondaryAndTertiaryInverseDisabled();
  }

  public DynamicColor textHintInverse() {
    return colorSpec.textHintInverse();
  }

  public final List<Supplier<DynamicColor>> allDynamicColors() {
    return Arrays.asList(
        this::primaryPaletteKeyColor,
        this::secondaryPaletteKeyColor,
        this::tertiaryPaletteKeyColor,
        this::neutralPaletteKeyColor,
        this::neutralVariantPaletteKeyColor,
        this::errorPaletteKeyColor,
        this::background,
        this::onBackground,
        this::surface,
        this::surfaceDim,
        this::surfaceBright,
        this::surfaceContainerLowest,
        this::surfaceContainerLow,
        this::surfaceContainer,
        this::surfaceContainerHigh,
        this::surfaceContainerHighest,
        this::onSurface,
        this::surfaceVariant,
        this::onSurfaceVariant,
        this::outline,
        this::outlineVariant,
        this::inverseSurface,
        this::inverseOnSurface,
        this::shadow,
        this::scrim,
        this::surfaceTint,
        this::primary,
        this::primaryDim,
        this::onPrimary,
        this::primaryContainer,
        this::onPrimaryContainer,
        this::primaryFixed,
        this::primaryFixedDim,
        this::onPrimaryFixed,
        this::onPrimaryFixedVariant,
        this::inversePrimary,
        this::secondary,
        this::secondaryDim,
        this::onSecondary,
        this::secondaryContainer,
        this::onSecondaryContainer,
        this::secondaryFixed,
        this::secondaryFixedDim,
        this::onSecondaryFixed,
        this::onSecondaryFixedVariant,
        this::tertiary,
        this::tertiaryDim,
        this::onTertiary,
        this::tertiaryContainer,
        this::onTertiaryContainer,
        this::tertiaryFixed,
        this::tertiaryFixedDim,
        this::onTertiaryFixed,
        this::onTertiaryFixedVariant,
        this::error,
        this::errorDim,
        this::onError,
        this::errorContainer,
        this::onErrorContainer,
        this::controlActivated,
        this::controlNormal,
        this::controlHighlight,
        this::textPrimaryInverse,
        this::textSecondaryAndTertiaryInverse,
        this::textPrimaryInverseDisableOnly,
        this::textSecondaryAndTertiaryInverseDisabled,
        this::textHintInverse);
  }
}
