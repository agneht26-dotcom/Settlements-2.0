/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The plan castles' drum towers and curtain walks (the user's 28th list, 0z.23 and 0z.24): every drum on the capital's
 * outer curtain entered from the ground, from each walk that meets it, and climbed inside to its top; flights up the
 * outer walk; the city's drums the same where anything open stands beside them.
 */
class PlanTowersTest {
   @Test
   void capital() {
      PlanBuilder b = new PlanBuilder(CastlePlan.load("capital"), 0).build();
      PlanTowers t = b.towers;
      CastlePlan.Ring outer = b.p.rings.stream().max(java.util.Comparator.comparingDouble(CastlePlan.Ring::r)).orElseThrow();
      assertTrue(t.walks.containsKey(outer), "the outer curtain's top is a walk");
      int drums = 0;
      for (CastlePlan.Shape sh : b.p.shapes) {
         if (!sh.floor().equals("G") || !sh.kind().equals("tower") || sh.circle() == null) {
            continue;
         }
         double[] c = sh.circle();
         String name = "drum " + Math.round(c[0]) + "," + Math.round(c[1]);
         this.ladder(b, sh, name);
         if (edge(outer.outer(), c[0], c[1]) > c[2]) {
            continue;
         }
         drums++;
         this.foot(b, sh, name);
         List<int[]> walks = t.walkDoors.getOrDefault(sh, List.of());
         // (A corner drum joins its two walks; one by the gate, its walk and the gate's wall.)
         assertTrue(walks.size() >= (c[2] > 8.0 ? 2 : 1), name + ": doors from the walks " + walks.size());
         for (int[] w : walks) {
            assertEquals(b.base + t.walks.get(outer), w[1], name + ": a walk door at the walk's level");
         }
      }
      assertEquals(8, drums, "the outer curtain's drums");
      assertTrue(t.flights.size() >= 4, "flights up the outer walk (pick Q11, 2 front, 2 back): " + t.flights.size());
      assertTrue(t.flights.stream().filter(f -> f.get(0)[2] > 10).count() >= 2, "two flights on the front (the gate's) half");
      for (List<int[]> f : t.flights) {
         int[] top = f.get(f.size() - 1);
         assertEquals(b.base + t.walks.get(outer), top[1], "a flight's landing level with the walk");
      }
      assertTrue(b.faults.stream().noneMatch(f -> f.startsWith("a door's way blocked")), "the doors' ways: " + b.faults);
   }

   /** Hot castles' open drum tops: the stair comes up into a stair-head room (pick Q15). */
   @Test
   void hotHeads() {
      PlanBuilder b = new PlanBuilder(CastlePlan.load("capital"), 0).climate(Style.Climate.HOT).build();
      assertTrue(b.towers.heads.size() >= 4, "stair-head rooms on the open drum tops: " + b.towers.heads.size());
      assertTrue(b.faults.isEmpty(), "faults: " + b.faults);
   }

   @Test
   void city() {
      PlanBuilder b = new PlanBuilder(CastlePlan.load("city"), 0).build();
      int drums = 0;
      int feet = 0;
      for (CastlePlan.Shape sh : b.p.shapes) {
         if (sh.floor().equals("G") && sh.kind().equals("tower") && sh.circle() != null) {
            drums++;
            this.ladder(b, sh, "drum " + Math.round(sh.circle()[0]) + "," + Math.round(sh.circle()[1]));
            feet += b.towers.feet.containsKey(sh) ? 1 : 0;
         }
      }
      // (The north drum stands against the ranges' sealed corner room: it is entered from the walks.)
      assertTrue(feet >= drums - 1, "doors at the drums' feet: " + feet + " of " + drums);
      assertTrue(b.faults.stream().noneMatch(f -> f.startsWith("a door's way blocked")), "the doors' ways: " + b.faults);
   }

   /**
   * No balconies on the drums (the user, LIST-31 1c.11, "i dont like this balcony looking platform on these towers,
   * remove those as well", withdrawing "Outer towers, out" for all castles): no drum door on the city's or the capital's
   * opens onto thin air (the outside before it with nothing under it).
   */
   @Test
   void noBalconies() {
      for (String key : new String[]{"city", "capital"}) {
         for (Style.Climate climate : Style.Climate.values()) {
            PlanBuilder b = new PlanBuilder(CastlePlan.load(key), 0).climate(climate).build();
            List<String> bad = new java.util.ArrayList<>();
            int doors = 0;
            for (ChunkWork.Block k : b.blocks.values()) {
               if (k.material() != Material.DOOR_LOWER) {
                  continue;
               }

               for (CastlePlan.Shape sh : b.p.shapes) {
                  double[] c = sh.circle();
                  if (!sh.kind().equals("tower") || c == null) {
                     continue;
                  }

                  double r = Math.hypot(k.x() + 0.5 - c[0], k.z() + 0.5 - c[1]);
                  if (r < c[2] - 1.5 || r > c[2] + 0.5) {
                     continue;
                  }

                  doors++;
                  // (Its front and back only: beside it along the curve is the drum's own outside.)
                  int[][] ways = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
                  for (int[] w : new int[][]{ways[Math.floorMod(k.facing(), 4)], ways[Math.floorMod(k.facing() + 2, 4)]}) {
                     int ox = k.x() + w[0];
                     int oz = k.z() + w[1];
                     if (Math.hypot(ox + 0.5 - c[0], oz + 0.5 - c[1]) > r && empty(b.at(ox, k.y(), oz)) && empty(b.at(ox, k.y() - 1, oz))
                        && empty(b.at(ox, k.y() - 2, oz))) {
                        bad.add("a drum door onto the air at " + k.x() + " " + k.y() + " " + k.z());
                     }
                  }
               }
            }
            System.out.println("PlanTowersTest drums " + key + " " + climate + ": " + doors + " drum doors");
            assertTrue(bad.isEmpty(), key + " " + climate + ": " + bad);
         }
      }
   }

   private static boolean empty(Material m) {
      return m == null || m == Material.AIR;
   }

   /** A spot's distance to the nearest edge of an outline. */
   private static double edge(double[][] poly, double px, double pz) {
      double best = Double.MAX_VALUE;
      for (int i = 0, j = poly.length - 1; i < poly.length; j = i++) {
         double dx = poly[i][0] - poly[j][0];
         double dz = poly[i][1] - poly[j][1];
         double t = Math.max(0.0, Math.min(1.0, ((px - poly[j][0]) * dx + (pz - poly[j][1]) * dz) / (dx * dx + dz * dz)));
         best = Math.min(best, Math.hypot(px - poly[j][0] - t * dx, pz - poly[j][1] - t * dz));
      }
      return best;
   }

   /**
    * The way up a drum (0z.23, pick Q13): a stair round the wall where there is room (every drum but the capital's two
    * smallest, radius 5), out onto the top and to every floor; else a ladder.
    */
   private void ladder(PlanBuilder b, CastlePlan.Shape sh, String name) {
      TowerStair st = b.towers.stairs.get(sh);
      if (sh.circle()[2] >= 6.0) {
         assertNotNull(st, name + ": a stair round the wall");
      }
      if (st != null) {
         int rim = b.rims.get(sh);
         assertEquals(rim, (int)st.tops.get(st.tops.size() - 1), name + ": the stair out onto the top");
         for (int[] w : b.towers.walkDoors.getOrDefault(sh, List.of())) {
            boolean in = false;
            for (int[] s : PlanBuilder.SIDES) {
               for (int t = 1; t <= 6 && !in; t++) {
                  int x = w[0] + s[0] * t;
                  int z = w[2] + s[1] * t;
                  in = st.lane(x, z) >= 0 && st.reached(x, z, w[1]);
               }
            }
            assertTrue(in, name + ": the walk's door at " + w[0] + "," + w[2] + " onto the stair's floor");
         }
         return;
      }
      int[] l = b.towers.ladders.get(sh);
      assertNotNull(l, name + ": a ladder");
      assertEquals((int)b.rims.get(sh), l[2], name + ": the ladder out onto the top");
      for (int y = b.base + 1; y <= l[2]; y++) {
         assertEquals(Material.LADDER, b.at(l[0], y, l[1]), name + ": the ladder at " + y);
      }
   }

   /** A door at the foot: a door's two halves over the ground, open ground or a floor beyond. */
   private void foot(PlanBuilder b, CastlePlan.Shape sh, String name) {
      int[] f = b.towers.feet.get(sh);
      assertNotNull(f, name + ": a door at its foot");
      boolean door = false;
      for (int[] s : PlanBuilder.SIDES) {
         door |= b.at(f[0] + s[0], b.base + 1, f[2] + s[1]) == Material.DOOR_LOWER && b.at(f[0] + s[0], b.base + 2, f[2] + s[1]) == Material.DOOR_UPPER;
      }
      assertTrue(door, name + ": the door beside its way out " + f[0] + "," + f[2]);
   }
}
