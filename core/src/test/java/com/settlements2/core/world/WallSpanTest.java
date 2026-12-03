/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * The user's 0w.61 (2026-10-18: "towers on both shores, and those towers connect ... the bridges should be few blocks
 * higher than the walls with a ramp so theres some space for ships to go under"; their pick of 2026-11-02, "B: raised
 * wall walk"): where a city's or capital's wall stops at a river, its walk crosses between the shore towers. Each span
 * has a door from its towers at its walk (where they are hollow), climbs at most a block a step, and leaves boats room under its arches.
 */
class WallSpanTest {
   @Test
   void wallWalksCrossRivers() {
      int spans = 0;
      int doors = 0;
      StringBuilder bad = new StringBuilder();
      // (Some shore towers are solid, as elsewhere on the walls (ChunkLayout.hollow finds no room for a ladder): no doors.)
      StringBuilder missing = new StringBuilder();
      for (Tier tier : new Tier[]{Tier.CITY, Tier.CAPITAL}) {
         for (int seed = 1; seed <= 3; seed++) {
            SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.RIVER, seed, 900.0);
            var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
            BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
            RealGround real = new RealGround() {
               public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
               public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
            };
            for (WallLayout.Span s : build.walls.spans) {
               spans++;
               Map<Long, Material> blocks = new HashMap<>();
               Set<Long> chunks = new HashSet<>();
               for (double t = -12.0; t <= 1.0 + Math.hypot(s.bx() - s.ax(), s.bz() - s.az()) + 12.0; t += 4.0) {
                  double len = Math.hypot(s.bx() - s.ax(), s.bz() - s.az());
                  int x = (int)Math.floor(s.ax() + (s.bx() - s.ax()) / len * t);
                  int z = (int)Math.floor(s.az() + (s.bz() - s.az()) / len * t);
                  for (int dx = -1; dx <= 1; dx++) {
                     for (int dz = -1; dz <= 1; dz++) {
                        int cx = Math.floorDiv(x, 16) + dx;
                        int cz = Math.floorDiv(z, 16) + dz;
                        if (chunks.add(((long)cx << 32) ^ (cz & 0xffffffffL))) {
                           for (ChunkWork.Block k : build.chunk(cx, cz, real).blocks) {
                              blocks.put(key(k.x(), k.y(), k.z()), k.material());
                           }
                        }
                     }
                  }
               }

               // A door on each tower's walk at its end.
               for (int end = 0; end < 2; end++) {
                  double ex = end == 0 ? s.ax() : s.bx();
                  double ez = end == 0 ? s.az() : s.bz();
                  int walk = end == 0 ? s.walkA() : s.walkB();
                  boolean found = false;
                  for (int x = (int)Math.floor(ex) - 8; x <= (int)Math.floor(ex) + 8 && !found; x++) {
                     for (int z = (int)Math.floor(ez) - 8; z <= (int)Math.floor(ez) + 8 && !found; z++) {
                        found = blocks.get(key(x, walk + 1, z)) == Material.DOOR_LOWER;
                     }
                  }

                  doors += found ? 1 : 0;
                  if (!found) {
                     missing.append(" ").append(tier).append(" ").append(seed).append(" no door at ").append(Math.round(ex)).append(",").append(Math.round(ez)).append(" y ")
                        .append(walk + 1);
                  }
               }

               // Along its middle between the towers: the walk's top a block a step at most, up to its deck (its walks' higher and
               // SPAN_RISE; a short span's ramps meet below it).
               double len = Math.hypot(s.bx() - s.ax(), s.bz() - s.az());
               double ra = 0.0;
               double rb = 0.0;
               for (WallLayout.Tower w : build.walls.towers) {
                  ra = Math.hypot(w.x() - s.ax(), w.z() - s.az()) <= 1.0 ? Math.max(ra, w.radius()) : ra;
                  rb = Math.hypot(w.x() - s.bx(), w.z() - s.bz()) <= 1.0 ? Math.max(rb, w.radius()) : rb;
               }

               int last = Integer.MIN_VALUE;
               int highest = Integer.MIN_VALUE;
               for (double t = Math.ceil(ra + 0.5); t <= len - rb - 0.5; t += 1.0) {
                  int x = (int)Math.floor(s.ax() + (s.bx() - s.ax()) / len * t);
                  int z = (int)Math.floor(s.az() + (s.bz() - s.az()) / len * t);
                  int top = Integer.MIN_VALUE;
                  for (int y = s.walkA() - 2; y <= s.deck(); y++) {
                     Material m = blocks.get(key(x, y, z));
                     top = m == Material.WALKWAY || m == Material.STAIR ? y : top;
                  }

                  if (top == Integer.MIN_VALUE) {
                     continue; // in a tower
                  }

                  highest = Math.max(highest, top);
                  if (last != Integer.MIN_VALUE && Math.abs(top - last) > 1) {
                     bad.append(" ").append(tier).append(" ").append(seed).append(" step ").append(last).append(">").append(top).append(" at ").append(x).append(",").append(z);
                  }

                  last = top;
               }

               if (highest > s.deck() || highest < Math.max(s.walkA(), s.walkB()) || s.deck() != Math.max(s.walkA(), s.walkB()) + WallLayout.SPAN_RISE) {
                  bad.append(" ").append(tier).append(" ").append(seed).append(" deck ").append(highest).append(" of ").append(s.deck());
               }

               // Boats' room: the arches' crowns at least 4 over the water.
               if (Math.min(s.walkA(), s.walkB()) - 2 - s.water() < 4) {
                  bad.append(" ").append(tier).append(" ").append(seed).append(" low over the water");
               }
            }
         }
      }

      System.out.println("WallSpanTest: " + spans + " spans, " + doors + " doors of " + 2 * spans + ";" + missing + ";" + bad);
      assertTrue(spans >= 5, spans + " spans");
      assertTrue(doors >= 0.8 * 2 * spans, doors + " doors of " + 2 * spans + ":" + missing);
      assertTrue(bad.length() == 0, bad.toString());
   }

   private static long key(int x, int y, int z) {
      return ((long)x * 73856093L) ^ ((long)y * 19349663L) ^ ((long)z * 83492791L);
   }
}
