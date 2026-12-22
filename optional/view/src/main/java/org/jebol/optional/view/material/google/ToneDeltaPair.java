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

package org.jebol.optional.view.material.google;

public final class ToneDeltaPair {

  public enum DeltaConstraint {
    EXACT,
    NEARER,
    FARTHER
  }

  private final DynamicColor roleA;

  private final DynamicColor roleB;

  private final double delta;

  private final TonePolarity polarity;

  private final boolean stayTogether;

  private final DeltaConstraint constraint;

  public ToneDeltaPair(
      DynamicColor roleA,
      DynamicColor roleB,
      double delta,
      TonePolarity polarity,
      boolean stayTogether) {
    this.roleA = roleA;
    this.roleB = roleB;
    this.delta = delta;
    this.polarity = polarity;
    this.stayTogether = stayTogether;
    this.constraint = DeltaConstraint.EXACT;
  }

  public ToneDeltaPair(
      DynamicColor roleA,
      DynamicColor roleB,
      double delta,
      TonePolarity polarity,
      DeltaConstraint constraint) {
    this.roleA = roleA;
    this.roleB = roleB;
    this.delta = delta;
    this.polarity = polarity;
    this.stayTogether = true;
    this.constraint = constraint;
  }

  public DynamicColor getRoleA() {
    return roleA;
  }

  public DynamicColor getRoleB() {
    return roleB;
  }

  public double getDelta() {
    return delta;
  }

  public TonePolarity getPolarity() {
    return polarity;
  }

  public boolean getStayTogether() {
    return stayTogether;
  }

  public DeltaConstraint getConstraint() {
    return constraint;
  }
}
