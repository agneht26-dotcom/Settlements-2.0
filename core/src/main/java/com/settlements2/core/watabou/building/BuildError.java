/*
 * Settlements 2 - Java port of watabou's TownGeneratorOS (Medieval Fantasy City Generator).
 * Original: https://github.com/watabou/TownGeneratorOS (c) watabou, GPL-3.0.
 * Modified for Settlements 2 in 2026: translated from Haxe to Java and changed (the changes are marked "S2:").
 * This port is licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.watabou.building;

/** A city that came out wrong (bad citadel, no gates, a street that cannot be routed): it is generated again. */
public final class BuildError extends RuntimeException {
   public BuildError(String message) {
      super(message, null, false, false);
   }
}
