/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The parterres (LIST-34 1f.13, "better gardens and properly connected hedges in front of the castle", and 1f.4,
 * "gardens and hedges around mansion, and rich,fancy,noble strctures"; the pick "Formal parterre"): the castle gate
 * gardens and the rich landmarks' yards have box-hedged beds (or a hedged border round the building where the yard is
 * narrow), and every hedge block is joined side to side to another (never only corner to corner).
 */
class ParterreTest {
   /** A garden's roles over a box: {beds' blocks, box hedge, clipped bushes, loose hedge blocks}. */
   private static int[] count(java.util.function.IntBinaryOperator role, double[] box, List<String> loose, String at) {
      int[] n = new int[4];
      for (int x = (int)Math.floor(box[0]); x <= (int)Math.ceil(box[2]); x++) {
         for (int z = (int)Math.floor(box[1]); z <= (int)Math.ceil(box[3]); z++) {
            int r = role.applyAsInt(x, z);
            if (r != Garden.BOX && r != Garden.TOPIARY) {
               n[0] += r == Garden.BED ? 1 : 0;
               continue;
            }

            n[r == Garden.BOX ? 1 : 2]++;
            int joined = 0;
            int beds = 0;
            for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
               int o = role.applyAsInt(x + d[0], z + d[1]);
               joined += o == Garden.BOX || o == Garden.TOPIARY ? 1 : 0;
               beds += o == Garden.BED ? 1 : 0;
            }

            // (A bed's middle bush stands among its flowers; a border's hedge ends at its gaps with one joined.)
            if (joined == 0 && beds < 4 && !(r == Garden.TOPIARY && lawn(role, x, z))) {
               n[3]++;
               if (loose.size() < 12) {
                  StringBuilder around = new StringBuilder();
                  for (int dz = -1; dz <= 1; dz++) {
                     for (int dx = -1; dx <= 1; dx++) {
                        around.append(role.applyAsInt(x + dx, z + dz)).append(dx == 1 ? "/" : ",");
                     }
                  }

                  loose.add(at + " " + x + "," + z + " (" + joined + " joined; round it " + around + ")");
               }
            }
         }
      }

      return n;
   }

   /** A rich landmark's garden from above (build/claude/renders/parterre/): its roles by colour, the building grey. */
   private static void draw(Garden g, CityPlan.Plot plot, String name) {
      double[] b = Shapes.box(plot.outline());
      int s = 8;
      int w = (int)Math.ceil(b[2] - b[0]) + 2;
      int h = (int)Math.ceil(b[3] - b[1]) + 2;
      java.awt.image.BufferedImage img = new java.awt.image.BufferedImage(w * s, h * s, java.awt.image.BufferedImage.TYPE_INT_RGB);
      for (int i = 0; i < w; i++) {
         for (int j = 0; j < h; j++) {
            int x = (int)Math.floor(b[0]) + i;
            int z = (int)Math.floor(b[1]) + j;
            double px = x + 0.5;
            double pz = z + 0.5;
            int c;
            if (!Shapes.inside(plot.outline(), px, pz)) {
               c = 0x303030;
            } else if (plot.footprint() != null && Shapes.inside(plot.footprint(), px, pz)) {
               c = 0x9a9a9a;
            } else if (g.trunk(x, z) != null) {
               c = 0x6b4a2b;
            } else {
               int r = g.role(x, z);
               c = switch (r) {
                  case Garden.PATH -> 0xc8bfa8;
                  case Garden.BED -> 0xe0a0d0;
                  case Garden.BOX -> 0x2f6b2f;
                  case Garden.TOPIARY -> 0x14401a;
                  case Garden.HEDGE -> 0x3d7d3d;
                  case Garden.BASIN -> 0x3060d0;
                  case Garden.RIM, Garden.SPOUT -> 0x707070;
                  default -> 0x6fae4f;
               };
            }

            for (int a = 0; a < s; a++) {
               for (int d = 0; d < s; d++) {
                  img.setRGB(i * s + a, j * s + d, a == 0 || d == 0 ? (c & 0xfefefe) >> 1 : c);
               }
            }
         }
      }

      try {
         java.io.File dir = new java.io.File("build/claude/renders/parterre");
         dir.mkdirs();
         javax.imageio.ImageIO.write(img, "png", new java.io.File(dir, name + ".png"));
      } catch (java.io.IOException e) {
         throw new java.io.UncheckedIOException(e);
      }
   }

   /** Whether a block's four sides are lawn (a lawn bed's middle bush). */
   private static boolean lawn(java.util.function.IntBinaryOperator role, int x, int z) {
      return role.applyAsInt(x + 1, z) == Garden.YARD && role.applyAsInt(x - 1, z) == Garden.YARD && role.applyAsInt(x, z + 1) == Garden.YARD
         && role.applyAsInt(x, z - 1) == Garden.YARD;
   }

   @Test
   void castleGateGardens() {
      CastleWalls.prebuiltHere(true);
      List<String> loose = new ArrayList<>();
      int courts = 0;
      int withBeds = 0;
      int box = 0;
      try {
         for (String at : new String[]{"capital-plains-2", "market_town-plains-2", "market_town-hills-1", "town-plains-3", "city-plains-1", "town-hills-2"}) {
            String[] p = at.split("-");
            SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.valueOf(p[1].toUpperCase()), Integer.parseInt(p[2]), 1000.0);
            var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, Tier.byId(p[0]), Integer.parseInt(p[2]));
            BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
            for (Castles c : build.castles()) {
               List<double[]> outer = null;
               for (CityPlan.Wall w : build.plan.walls()) {
                  if ("outer".equals(w.kind())) {
                     outer = w.line();
                  }
               }

               Forecourt court = Forecourt.of(c, build.plan, build.ground, build.walls, outer, build.style.climate());
               double[] b = Shapes.box(c.line);
               double[] around = {b[0] - 90, b[1] - 90, b[2] + 90, b[3] + 90};
               int[] n = count(court::role, around, loose, at);
               courts++;
               withBeds += n[0] > 0 ? 1 : 0;
               box += n[1] + n[2];
               System.out.println("ParterreTest " + at + ": bed blocks " + n[0] + ", box hedge " + n[1] + ", clipped bushes " + n[2] + ", loose " + n[3]);
            }
         }
      } finally {
         CastleWalls.prebuiltHere(false);
      }

      loose.forEach(l -> System.out.println("ParterreTest loose " + l));
      assertTrue(loose.isEmpty(), loose.size() + " loose hedge blocks: " + loose);
      assertTrue(withBeds * 2 >= courts, withBeds + " of " + courts + " castle gate gardens with a parterre");
      assertTrue(box > 0, "box hedges");
   }

   @Test
   void richGardens() {
      List<String> loose = new ArrayList<>();
      int yards = 0;
      int withBeds = 0;
      for (Tier tier : new Tier[]{Tier.TOWN, Tier.CITY, Tier.CAPITAL}) {
         for (int seed = 1; seed <= 3; seed++) {
            SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, seed, 1000.0);
            CityPlan plan = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed).blocks();
            for (CityPlan.Plot plot : plan.plots()) {
               if (plot.landmark() == null || !Garden.FORMAL.contains(plot.landmark()) || !Garden.wanted(plot, plan.tier())) {
                  continue;
               }

               Garden g = Garden.of(plot, plan.tier(), Style.Climate.TEMPERATE, List.of());
               String at = tier + " " + seed + " " + plot.landmark();
               int[] n = count(g::role, Shapes.box(plot.outline()), loose, at);
               if (yards < 8) {
                  draw(g, plot, at.replace(' ', '-'));
               }

               yards++;
               withBeds += n[0] > 0 ? 1 : 0;
               System.out.println("ParterreTest " + at + ": bed blocks " + n[0] + ", box hedge " + n[1] + ", clipped bushes " + n[2] + ", loose " + n[3]);
            }
         }
      }

      loose.forEach(l -> System.out.println("ParterreTest loose " + l));
      assertTrue(loose.isEmpty(), loose.size() + " loose hedge blocks: " + loose);
      assertTrue(yards >= 3, yards + " rich landmarks' gardens");
      assertTrue(withBeds * 3 >= yards, withBeds + " of " + yards + " rich landmarks' gardens with a parterre");
   }
}
