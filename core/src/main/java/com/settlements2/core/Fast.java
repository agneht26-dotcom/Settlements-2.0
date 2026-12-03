/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core;

/**
 * Quick maths for the planners' and builders' hot loops (the performance pass, the user's pick of 2026-11-25, "Fast
 * distances"; docs/perf/profiles-2026-11-25.md): on Java 21 {@link Math#hypot} is FdLibm's pure-Java routine, guarded
 * against overflow and underflow, and it took 30-45% of the CPU in the smoke runs. Our lengths are blocks, never near
 * those limits.
 */
public final class Fast {
   private Fast() {
   }

   /** The length of (x, y): {@code Math.sqrt(x * x + y * y)}, within an ulp or so of {@link Math#hypot}. */
   public static double hypot(double x, double y) {
      return Math.sqrt(x * x + y * y);
   }
}
