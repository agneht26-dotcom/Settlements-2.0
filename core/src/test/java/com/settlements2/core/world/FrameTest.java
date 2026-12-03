/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * The Pattern Book's T-5 and T-6 (the user's picks, 2026-10-14): close studding on rich houses' upper storeys (a stud on
 * every other block of each bay) and knee braces beside the posts just under the beams of the other houses' upper
 * storeys, each against a post. In a plains city (it has rich wards) and the plains town of HouseTest.
 */
class FrameTest {
   @Test
   void studsAndBraces() {
      int studs = 0;
      int braces = 0;
      int againstPost = 0;
      int richUpper = 0;
      int plinths = 0;
      int boxes = 0;
      int whole = 0;
      int sillsOnBoxes = 0;
      int feet = 0;
      int feetOnStreet = 0;
      StringBuilder where = new StringBuilder();
      for (Tier tier : new Tier[]{Tier.TOWN, Tier.CITY}) {
         SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, 3, 900.0);
         var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, 3);
         BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
         RealGround real = new RealGround() {
            public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
            public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
         };
         int[] b = build.bounds();
         Map<Long, ChunkWork.Block> at = new HashMap<>();
         for (int cx = Math.floorDiv(b[0], 16); cx <= Math.floorDiv(b[2], 16); cx++) {
            for (int cz = Math.floorDiv(b[1], 16); cz <= Math.floorDiv(b[3], 16); cz++) {
               for (ChunkWork.Block k : build.chunk(cx, cz, real).blocks) {
                  at.put(GateStepTest.key(k.x(), k.y(), k.z()), k);
               }
            }
         }

         for (CityPlan.Plot p : build.plan.plots()) {
            richUpper += Houses.builds(p) && Houses.RICH.contains(p.ward()) && p.storeys() > 1 ? 1 : 0;
         }

         for (ChunkWork.Block k : at.values()) {
            // A stud: a rich post between two other wall blocks of an upper storey with plaster or glass beside it.
            if (k.material() == Material.HOUSE_POST_RICH) {
               studs++;
            }

            if (k.material() == Material.PLANTER) {
               boxes++;
               ChunkWork.Block flower = at.get(GateStepTest.key(k.x(), k.y() + 1, k.z()));
               boolean front = false;
               for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                  ChunkWork.Block q = at.get(GateStepTest.key(k.x() + d[0], k.y(), k.z() + d[1]));
                  front |= q != null && q.material() == Material.BOX_FRONT;
               }

               boolean ok = flower != null && flower.material() == Material.BOX_FLOWER && front;
               whole += ok ? 1 : 0;
               if (!ok && where.length() < 900) {
                  where.append(" box ").append(k.x()).append(",").append(k.y()).append(",").append(k.z()).append(flower == null ? " no flower" : " " + flower.material())
                     .append(front ? "" : " no front");
               }
            }

            if (k.material() == Material.SILL) {
               ChunkWork.Block flower = at.get(GateStepTest.key(k.x(), k.y() + 1, k.z()));
               sillsOnBoxes += flower != null && flower.material() == Material.BOX_FLOWER ? 1 : 0;
            }

            if (k.material() == Material.PLINTH) {
               if (k.shape() == Material.Shape.FULL) {
                  plinths++;
               } else {
                  feet++;
                  // Never on a street: on some lot's own ground (its yard).
                  boolean onLot = false;
                  for (CityPlan.Plot q : build.plan.plots()) {
                     if (!onLot && Shapes.inside(q.outline(), k.x() + 0.5, k.z() + 0.5)) {
                        onLot = true;
                     }
                  }

                  feetOnStreet += onLot ? 0 : 1;
               }
            }

            if (k.material() == Material.BRACE) {
               braces++;
               int dx = k.facing() == 1 ? 1 : k.facing() == 3 ? -1 : 0;
               int dz = k.facing() == 2 ? 1 : k.facing() == 0 ? -1 : 0;
               ChunkWork.Block q = at.get(GateStepTest.key(k.x() + dx, k.y(), k.z() + dz));
               boolean ok = q != null && (q.material() == Material.HOUSE_POST || q.material() == Material.HOUSE_POST_RICH || q.material() == Material.HOUSE_POST_SHOP);
               againstPost += ok ? 1 : 0;
               if (!ok && where.length() < 900) {
                  where.append(" ").append(k.x()).append(",").append(k.y()).append(",").append(k.z()).append(" f").append(k.facing()).append(":")
                     .append(q == null ? "air" : q.material() + "/" + q.shape());
               }
            }
         }
      }

      System.out.println("FrameTest: " + richUpper + " rich houses of two storeys or more, " + studs + " rich post and stud blocks, " + braces
         + " knee braces (" + againstPost + " against a post)");
      System.out.println("FrameTest: " + plinths + " plinth blocks, " + feet + " plinth stairs at the walls' foot; " + boxes + " flower boxes (" + whole
         + " with their flower and front)");
      assertTrue(boxes >= 200, boxes + " flower boxes");
      assertTrue(whole == boxes, whole + " of " + boxes + " flower boxes whole:" + where);
      assertTrue(sillsOnBoxes == 0, sillsOnBoxes + " sills under a box's flower");
      assertTrue(plinths >= 1000, plinths + " plinth blocks");
      assertTrue(feet >= 500, feet + " plinth stairs");
      assertTrue(feetOnStreet == 0, feetOnStreet + " plinth stairs on a street");
      assertTrue(richUpper == 0 || studs >= richUpper * 20, studs + " rich post and stud blocks in " + richUpper + " rich houses");
      assertTrue(braces >= 100, braces + " knee braces");
      assertTrue(againstPost == braces, againstPost + " of " + braces + " braces against a post:" + where);
   }
}
