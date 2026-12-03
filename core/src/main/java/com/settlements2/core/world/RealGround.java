/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

/**
 * The land of the chunk being built, as the world generator actually made it (in game: read from the chunk, logs,
 * leaves, plants and snow not counted as ground, M4-6). Only the chunk's own columns are asked for.
 */
public interface RealGround {
   /** Y of the top block of the ground (the bed under water). */
   int ground(int x, int z);

   /** Whether the column has water over its ground. */
   boolean water(int x, int z);

   /** Whether the column's water is a river's (it is never filled: it runs on through the settlement). */
   default boolean river(int x, int z) {
      return false;
   }
}
