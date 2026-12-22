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

package org.jebol.optional.view.material.google;

import org.jebol.optional.view.material.google.ColorSpec.SpecVersion;

public final class ColorSpecs {

  private static final ColorSpec SPEC_2021 = new ColorSpec2021();

  public static final ColorSpec get() {
    return get(SpecVersion.SPEC_2021);
  }

  public static final ColorSpec get(SpecVersion specVersion) {
    return get(specVersion, false);
  }

  public static final ColorSpec get(SpecVersion specVersion, boolean isExtendedFidelity) {
    return SPEC_2021;
  }

  private ColorSpecs() {}
}
