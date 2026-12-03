/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * The castle way's foot (the user's screenshot "needs a propper ramp wen the eleveation changes", 2026-11-06, -204740
 * 171 549604 in New World (95): the castle's avenue ends at the top of its platform's stone bank, the town's hedged path
 * at its foot, no way between; picks of 2026-11-19, docs/picks/terrace-stairs-2026-11-19.json): from inside each castle
 * way's foot to CastleWay.PAST past it, no step of two or more (a ditch of the castle's lot between the way and the street).
 */
class CastleWayDitchTest {
   @Test
   void waysWalkOnIntoTown() {
      StringBuilder bad = new StringBuilder();
      int ways = 0;
      CastleWalls.prebuiltHere(true);
      try {
         for (Tier tier : new Tier[]{Tier.CAPITAL, Tier.CITY}) {
            for (SyntheticTerrain.Kind kind : new SyntheticTerrain.Kind[]{SyntheticTerrain.Kind.HILLS, SyntheticTerrain.Kind.HILLTOP, SyntheticTerrain.Kind.RIDGE_SPUR}) {
               for (int seed = 1; seed <= 2; seed++) {
                  SyntheticTerrain land = new SyntheticTerrain(kind, seed, 1200.0);
                  var settled = SettlementPlanner.builtIn().plan(land, 0, 0, tier, seed);
                  BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
                  RealGround real = new RealGround() {
                     public int ground(int x, int z) { return (int)Math.round(land.height(x + 0.5, z + 0.5)); }
                     public boolean water(int x, int z) { return land.water(x + 0.5, z + 0.5); }
                  };
                  String town = tier.id + "-" + kind.name().toLowerCase() + "-" + seed;
                  Map<Long, ChunkWork> chunks = new HashMap<>();
                  for (GroundPlan.Way w : build.ground.ways()) {
                     if (w.inside()) {
                        continue;
                     }

                     ways++;
                     if (System.getenv("S2_DITCH_DUMP") != null) {
                        dump("foot-" + town + "-" + (int)w.gx() + "_" + (int)w.gz(), build, real, chunks, (int)Math.floor(w.gx() + w.ox() * w.length()), (int)Math.floor(w.gz() + w.oz() * w.length()));
                     }
                     // (Across the way's width, the divider to the kerb, from inside its foot out into the town.)
                     for (double side : new double[]{-3.0, 0.0, 3.0, 6.0}) {
                        int[] last = null;
                        for (double out = w.length() - 3.0; out <= w.length() + CastleWay.PAST + 1.0; out += 1.0) {
                           double px = w.gx() + w.ox() * out + w.uz() * 0 + w.ux() * side;
                           double pz = w.gz() + w.oz() * out + w.uz() * side;
                           int x = (int)Math.floor(px);
                           int z = (int)Math.floor(pz);
                           ChunkWork work = chunks.computeIfAbsent(((long)Math.floorDiv(x, 16) << 32) ^ (Math.floorDiv(z, 16) & 0xffffffffL),
                              k -> build.chunk(Math.floorDiv(x, 16), Math.floorDiv(z, 16), real));
                           int[] here = column(work, x, z);
                           // (A town lot ahead of the foot stands on its own terrace: a street's bank, not the way's foot.)
                           if (here == null || townLot(build, x, z)) {
                              break;
                           }

                           if (last != null && (last[0] != x || last[1] != z)) {
                              int rise = Math.abs(here[2] - last[2]);
                              if (rise >= 2 && bad.length() < 3000) {
                                 bad.append(String.format("%n  %s way at %d %d: foot %d (end %.1f), out %.1f side %.0f: %d %d %d -> %d %d %d (%s -> %s, step %s)", town,
                                    (int)w.gx(), (int)w.gz(), (int)Math.round(w.end()), w.length(), out, side, last[0], last[2], last[1], x, here[2], z,
                                    Material.values()[last[3]], Material.values()[here[3]], step(work, chunks, last, here)) + " [" + what(build, here[0], here[1]) + "]");
                              }
                           }

                           last = here;
                        }
                     }
                  }
               }
            }
         }
      } finally {
         CastleWalls.prebuiltHere(false);
      }

      System.out.println("CastleWayDitchTest: " + ways + " ways" + bad);
      org.junit.jupiter.api.Assertions.assertTrue(ways >= 10, ways + " ways");
      org.junit.jupiter.api.Assertions.assertTrue(bad.length() == 0, "a step of two or more at a castle way's foot:" + bad);
   }

   /** With S2_DITCH_DUMP: a 32 x 32 window round a way's foot, for tools/claude/terrace_sample.py to render. */
   private static void dump(String name, BuildPlan build, RealGround real, Map<Long, ChunkWork> chunks, int fx, int fz) {
      StringBuilder cols = new StringBuilder();
      StringBuilder blocks = new StringBuilder();
      int fy = 0;
      for (int cx = Math.floorDiv(fx - 16, 16); cx <= Math.floorDiv(fx + 16, 16); cx++) {
         for (int cz = Math.floorDiv(fz - 16, 16); cz <= Math.floorDiv(fz + 16, 16); cz++) {
            int ccx = cx;
            int ccz = cz;
            ChunkWork work = chunks.computeIfAbsent(((long)cx << 32) ^ (cz & 0xffffffffL), k -> build.chunk(ccx, ccz, real));
            for (ChunkWork.Column c : work.columns) {
               if (Math.abs(c.x() - fx) <= 16 && Math.abs(c.z() - fz) <= 16) {
                  cols.append("C ").append(c.x()).append(' ').append(c.y()).append(' ').append(c.z()).append(' ').append(c.top()).append('\n');
                  fy = c.x() == fx && c.z() == fz ? c.y() : fy;
               }
            }

            for (ChunkWork.Block k : work.blocks) {
               if (Math.abs(k.x() - fx) <= 16 && Math.abs(k.z() - fz) <= 16) {
                  blocks.append("B ").append(k.x()).append(' ').append(k.y()).append(' ').append(k.z()).append(' ').append(k.material()).append(' ')
                     .append(k.shape()).append(' ').append(k.facing()).append('\n');
               }
            }
         }
      }

      try {
         java.nio.file.Files.createDirectories(java.nio.file.Path.of("build", "terrace-samples"));
         java.nio.file.Files.writeString(java.nio.file.Path.of("build", "terrace-samples", name + ".txt"), "# sample " + fx + " " + fy + " " + fz + "\n" + cols + blocks);
      } catch (java.io.IOException e) {
         throw new RuntimeException(e);
      }
   }

   /** Whether block x, z lies on a lot of the town's, not the castle's. */
   private static boolean townLot(BuildPlan build, int x, int z) {
      for (var p : build.plan.plots()) {
         if (!"castle".equals(p.ward()) && Shapes.inside(p.outline(), x + 0.5, z + 0.5)) {
            return true;
         }
      }

      return false;
   }

   /** What the plan has at a block (for the failure's text). */
   private static String what(BuildPlan build, int x, int z) {
      double px = x + 0.5;
      double pz = z + 0.5;
      StringBuilder s = new StringBuilder("kind " + build.ground.kind(px, pz) + " ramp " + build.ground.ramp(px, pz) + " past " + (CastleWay.past(build.ground, px, pz) != null));
      for (var p : build.plan.plots()) {
         if (com.settlements2.core.world.Shapes.inside(p.outline(), px, pz)) {
            s.append(" plot ").append(p.use()).append('/').append(p.ward()).append(p.footprint() != null && Shapes.inside(p.footprint(), px, pz) ? " on its footprint" : "");
         }
      }

      return s.toString();
   }

   /** A column's {x, z, height, top} in its chunk's work, or null. */
   private static int[] column(ChunkWork work, int x, int z) {
      for (ChunkWork.Column c : work.columns) {
         if (c.x() == x && c.z() == z) {
            return new int[]{x, z, c.y(), c.top().ordinal()};
         }
      }

      return null;
   }

   /** The step blocks (stairs or slabs) on the two columns, as text. */
   private static String step(ChunkWork work, Map<Long, ChunkWork> chunks, int[] a, int[] b) {
      StringBuilder s = new StringBuilder();
      for (ChunkWork w : chunks.values()) {
         for (ChunkWork.Block k : w.blocks) {
            if ((k.x() == a[0] && k.z() == a[1] || k.x() == b[0] && k.z() == b[1]) && (k.shape() == Material.Shape.STAIRS || k.shape() == Material.Shape.SLAB)) {
               s.append(k.material()).append('@').append(k.y()).append(' ');
            }
         }
      }

      return s.length() == 0 ? "none" : s.toString().trim();
   }
}
