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
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * 1m.77 (the user's screenshot of 2026-11-20, "the terrain around castles getting house structure is working, but not good
 * looking, so add farm fileds as well"; their picks of 2026-11-23, B and "Bigger houses + fields",
 * docs/picks/castle-fields-2026-11-23.json): the castle ward's houses are town houses of two storeys or more on a 9 x 10
 * footprint, and its other spare ground is the demesne, fields of north-south strips keyed on the world's x (a dirt path
 * every seventh column, a water row on the third), farmland and crops, nothing built on them, off the castle.
 * 1o.19 (the user, 2026-12-01: "the area around castle that is within the wall shouldnt get the new farm fields, instead give
 * them the old gardens and hedges"): inside the town's walls there is no demesne field, only the old kitchen gardens.
 */
class CastleFieldsTest {
   private static long key(int x, int z) {
      return ((long)x << 32) ^ (z & 0xffffffffL);
   }

   @Test
   void demesneFieldsAndTownHouses() {
      CastleWalls.prebuiltHere(true);
      try {
         check();
      } finally {
         CastleWalls.prebuiltHere(false);
      }
   }

   private void check() {
      int fieldsSeen = 0;
      int houses = 0;
      int gardens = 0;
      int crops = 0;
      StringBuilder faults = new StringBuilder();
      StringBuilder out = new StringBuilder("CastleFieldsTest:" + System.lineSeparator());
      Object[][] cases = {{Tier.TOWN, SyntheticTerrain.Kind.PLAINS, 1}, {Tier.CITY, SyntheticTerrain.Kind.HILLS, 2}};
      for (Object[] cs : cases) {
         Tier tier = (Tier)cs[0];
         SyntheticTerrain.Kind kind = (SyntheticTerrain.Kind)cs[1];
         int seed = (Integer)cs[2];
         SyntheticTerrain land = new SyntheticTerrain(kind, seed, 1000.0);
         var settled = SettlementPlanner.builtIn().plan(land, 0, 0, tier, seed);
         CityPlan plan = settled.blocks();
         List<List<double[]>> castles = new ArrayList<>();
         for (CityPlan.Wall w : plan.walls()) {
            if ("castle".equals(w.kind())) {
               castles.add(w.line());
            }
         }

         List<CityPlan.Plot> fields = new ArrayList<>();
         int h = 0;
         for (CityPlan.Plot p : plan.plots()) {
            if (LotGarden.DEMESNE.equals(p.ward())) {
               fields.add(p);
               // 1o.19 (the user's new rule, not a relaxed test): no demesne field inside the town's walls.
               double[] m = Shapes.centre(p.outline());
               for (CityPlan.Wall w : plan.walls()) {
                  if ("outer".equals(w.kind()) && w.line().size() >= 3 && Shapes.inside(w.line(), m[0], m[1])) {
                     faults.append(" a demesne field inside the wall at ").append((int)m[0]).append(",").append((int)m[1]).append(";");
                  }
               }
            } else if ("garden".equals(p.use()) && p.outline() != null && "craftsmen".equals(p.ward())) {
               double[] o = Shapes.box(p.outline());
               if (o[2] - o[0] == CastleSpare.LOT_W && o[3] - o[1] == CastleSpare.LOT_D) {
                  gardens++;
               }
            } else if ("house".equals(p.use()) && p.footprint() != null && p.footprint().size() == 4 && p.landmark() == null) {
               double[] b = Shapes.box(p.footprint());
               double w = b[2] - b[0];
               double d = b[3] - b[1];
               boolean spare = w == CastleSpare.HOUSE_W && d == CastleSpare.HOUSE_D || w == CastleSpare.HOUSE_D && d == CastleSpare.HOUSE_W;
               double[] o = Shapes.box(p.outline());
               spare &= o[2] - o[0] == CastleSpare.LOT_W && o[3] - o[1] == CastleSpare.LOT_D;
               if (spare) {
                  h++;
                  if (p.storeys() < 2) {
                     faults.append(" a ward house of ").append(p.storeys()).append(" storey;");
                  }
               }
            }
         }

         // The fields' blocks as the game sets them.
         BuildPlan build = BuildPlan.of(plan, settled.land());
         RealGround real = new RealGround() {
            public int ground(int gx, int gz) {
               return (int)Math.round(land.height(gx + 0.5, gz + 0.5));
            }

            public boolean water(int gx, int gz) {
               return land.water(gx + 0.5, gz + 0.5);
            }
         };
         Map<Long, ChunkWork.Column> cols = new HashMap<>();
         Map<Long, List<ChunkWork.Block>> above = new HashMap<>();
         java.util.Set<Long> done = new java.util.HashSet<>();
         for (CityPlan.Plot f : fields) {
            double[] b = Shapes.box(f.outline());
            for (int cx = Math.floorDiv((int)b[0], 16); cx <= Math.floorDiv((int)Math.ceil(b[2]), 16); cx++) {
               for (int cz = Math.floorDiv((int)b[1], 16); cz <= Math.floorDiv((int)Math.ceil(b[3]), 16); cz++) {
                  if (!done.add(key(cx, cz))) {
                     continue;
                  }

                  ChunkWork w = build.chunk(cx, cz, real);
                  for (ChunkWork.Column c : w.columns) {
                     cols.put(key(c.x(), c.z()), c);
                  }

                  for (ChunkWork.Block k : w.blocks) {
                     above.computeIfAbsent(key(k.x(), k.z()), q -> new ArrayList<>()).add(k);
                  }
               }
            }
         }

         int farmland = 0;
         int c0 = 0;
         int paths = 0;
         int water = 0;
         int moat = 0;
         for (CityPlan.Plot f : fields) {
            // (A field in the town moat's way is left grass, as every lot there: BuildPlan.moatPlots; only outside the wall.)
            if (build.moatPlots.contains(plan.plots().indexOf(f))) {
               moat++;
               double[] m = Shapes.centre(f.outline());
               for (CityPlan.Wall w : plan.walls()) {
                  if ("outer".equals(w.kind()) && Shapes.inside(w.line(), m[0], m[1])) {
                     faults.append(" a field inside the wall in the moat's way;");
                  }
               }

               continue;
            }

            double[] b = Shapes.box(f.outline());
            int lo = Integer.MAX_VALUE;
            int hi = Integer.MIN_VALUE;
            for (int x = (int)b[0]; x < b[2]; x++) {
               for (int z = (int)b[1]; z < b[3]; z++) {
                  double e = Shapes.edge(x + 0.5, z + 0.5, f.outline());
                  for (var c : castles) {
                     if (Shapes.inside(c, x + 0.5, z + 0.5) || Shapes.edge(x + 0.5, z + 0.5, c) < CastleSpare.OFF_CASTLE - 1.0) {
                        faults.append(" field at ").append(x).append(",").append(z).append(" by the castle;");
                     }
                  }

                  ChunkWork.Column c = cols.get(key(x, z));
                  if (c == null || e < 1.0) {
                     continue;
                  }

                  lo = Math.min(lo, c.y());
                  hi = Math.max(hi, c.y());
                  int k = Math.floorMod(x, LotGarden.STRIP_PERIOD);
                  if (c.top() == Material.FARMLAND) {
                     farmland++;
                  } else if (c.top() == Material.DIRT_PATH) {
                     paths++;
                     if (k != LotGarden.STRIP_PERIOD - 1) {
                        faults.append(" a path off the strips' line at ").append(x).append(",").append(z).append(";");
                     }
                  } else if (c.top() == Material.WATER) {
                     water++;
                     if (k != 2) {
                        faults.append(" water off the row at ").append(x).append(",").append(z).append(";");
                     }
                  }

                  for (ChunkWork.Block k2 : above.getOrDefault(key(x, z), List.of())) {
                     if (k2.y() > c.y() && k2.material() != Material.CROP && k2.material() != Material.AIR) {
                        String near = "";
                        double best = Double.MAX_VALUE;
                        for (CityPlan.Wall w : plan.walls()) {
                           double dd = Shapes.polyline(x + 0.5, z + 0.5, w.line());
                           if (dd < best) {
                              best = dd;
                              near = w.kind();
                           }
                        }

                        faults.append(" ").append(k2.material()).append(" built on the field at ").append(x).append(",").append(z).append(" (top ")
                           .append(c.top()).append(" y ").append(c.y()).append(", block y ").append(k2.y()).append(", nearest wall ").append(near)
                           .append(String.format(" %.1f", best)).append(", land water ").append(land.water(x + 0.5, z + 0.5)).append(", ")
                           .append(settled.land().water(x + 0.5, z + 0.5)).append(");");
                        break;
                     } else if (k2.material() == Material.CROP && k2.y() == c.y() + 1) {
                        c0++;
                     }
                  }
               }
            }

            if (hi - lo > 1) {
               faults.append(" a field's ground spread ").append(hi - lo).append(";");
            }
         }

         fieldsSeen += fields.size();
         houses += h;
         crops += c0;
         out.append(tier.id).append(" ").append(kind).append(" ").append(seed).append(": ").append(fields.size()).append(" fields, ").append(h)
.append(" town houses, ").append(gardens).append(" gardens so far (").append(moat).append(" fields in the moat's way); farmland ").append(farmland).append(", crops ").append(c0).append(", path ").append(paths).append(", water ")
            .append(water).append(System.lineSeparator());
      }

      System.out.println(out);
      assertTrue(faults.isEmpty(), faults.length() > 2000 ? faults.substring(0, 2000) : faults.toString());
      assertTrue(houses > 0 && gardens > 0, "fields " + fieldsSeen + ", houses " + houses + ", gardens " + gardens);
   }
}
