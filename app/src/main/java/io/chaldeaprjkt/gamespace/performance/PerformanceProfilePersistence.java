/*
 * SPDX-FileCopyrightText: 2026 crDroid Android Project
 * SPDX-License-Identifier: Apache-2.0
 */

package io.chaldeaprjkt.gamespace.performance;

import lineageos.performance.PerformanceProfile;

/**
 * Versioned persistence mapping that rejects unknown values and migrates legacy GameManager IDs.
 */
public final class PerformanceProfilePersistence {
  public static final String PREFIX = "v2:";

  private PerformanceProfilePersistence() {}

  public static String encode(int profile) {
    if (!PerformancePolicyClient.isKnownProfile(profile)) {
      throw new IllegalArgumentException("Unknown performance profile " + profile);
    }
    return PREFIX + profile;
  }

  public static Integer decode(String value) {
    if (value == null) {
      return null;
    }
    if (value.startsWith(PREFIX)) {
      try {
        int profile = Integer.parseInt(value.substring(PREFIX.length()));
        return PerformancePolicyClient.isKnownProfile(profile) ? profile : null;
      } catch (NumberFormatException e) {
        return null;
      }
    }
    switch (value) {
      case "1":
        return PerformanceProfile.STANDARD;
      case "2":
        return PerformanceProfile.PERFORMANCE;
      case "3":
        return PerformanceProfile.BATTERY;
      default:
        return null;
    }
  }
}
