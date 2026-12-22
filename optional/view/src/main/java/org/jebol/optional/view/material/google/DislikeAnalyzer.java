/*
 * Copyright 2022 Google LLC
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

public final class DislikeAnalyzer {

  private DislikeAnalyzer() {
    throw new UnsupportedOperationException();
  }

  public static boolean isDisliked(Hct hct) {
    final boolean huePasses = Math.round(hct.getHue()) >= 90.0 && Math.round(hct.getHue()) <= 111.0;
    final boolean chromaPasses = Math.round(hct.getChroma()) > 16.0;
    final boolean tonePasses = Math.round(hct.getTone()) < 65.0;

    return huePasses && chromaPasses && tonePasses;
  }

  public static Hct fixIfDisliked(Hct hct) {
    if (isDisliked(hct)) {
      return Hct.from(hct.getHue(), hct.getChroma(), 70.0);
    }

    return hct;
  }
}
