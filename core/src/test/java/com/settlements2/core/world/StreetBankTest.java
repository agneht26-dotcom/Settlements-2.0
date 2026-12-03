/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import com.settlements2.core.terrain.TerrainSource;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * 1m.76 (the user's screenshot of 2026-11-20, "the stairs generated when ground level changes are not good enough, they
 * are not connecting to the ground properly", New World (108); their pick of 2026-11-21, B, "Stone wall + flight"): a
 * street along a bank, the ground between it and the lot below was a cobbled slope of stairs ending in a face over the
 * lot. Now the bank (GroundPlan.bank) is grass at the lot's level and the street stands over it on a stone-brick wall
 * with a parapet: on scarps and hills, banks are found; every bank block lies at its bank's level, grass, with no stair or
 * slab on it; and of the street blocks two or more over a bank beside them, most carry the parapet (the rest a step, a
 * castle way or a door's landing). Also printed: where the stairs on paved ground stand (before 2026-11-24 the stairs on
 * leftover ground with a face under them were 175, 6, 150, 0, 184, 23, 232, 0 in the eight cases).
 */
class StreetBankTest {
   private static double[] nearest(double px, double pz, List<List<double[]>> lines) {
      double best = Double.MAX_VALUE;
      double[] dir = {0.0, 0.0};
      for (List<double[]> l : lines) {
         for (int i = 1; i < l.size(); i++) {
            double[] a = l.get(i - 1);
            double[] b = l.get(i);
            double d = Shapes.segment(px, pz, a, b);
            if (d < best) {
               best = d;
               double len = Math.hypot(b[0] - a[0], b[1] - a[1]);
               dir = len < 1e-9 ? new double[]{0.0, 0.0} : new double[]{(b[0] - a[0]) / len, (b[1] - a[1]) / len};
            }
         }
      }

      return new double[]{best, dir[0], dir[1]};
   }

   private static String probe(String name, TerrainSource land, Tier tier, long seed) {
      var settled = SettlementPlanner.builtIn().plan(land, 0, 0, tier, seed);
      BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
      RealGround real = new RealGround() {
         public int ground(int gx, int gz) {
            return (int)Math.round(land.height(gx + 0.5, gz + 0.5));
         }

         public boolean water(int gx, int gz) {
            return false;
         }
      };
      double[] box = {Double.MAX_VALUE, Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE};
      for (CityPlan.Plot p : build.plan.plots()) {
         if (p.outline() != null) {
            for (double[] q : p.outline()) {
               box[0] = Math.min(box[0], q[0]);
               box[1] = Math.min(box[1], q[1]);
               box[2] = Math.max(box[2], q[0]);
               box[3] = Math.max(box[3], q[1]);
            }
         }
      }

      Map<Long, ChunkWork.Column> cols = new HashMap<>();
      Map<Long, ChunkWork.Block> steps = new HashMap<>();
      Map<Long, Integer> faces = new HashMap<>();
      Map<Long, Integer> rails = new HashMap<>();
      for (int cx = Math.floorDiv((int)box[0], 16); cx <= Math.floorDiv((int)box[2], 16); cx++) {
         for (int cz = Math.floorDiv((int)box[1], 16); cz <= Math.floorDiv((int)box[3], 16); cz++) {
            ChunkWork w = build.chunk(cx, cz, real);
            for (ChunkWork.Column c : w.columns) {
               cols.put(((long)c.x() << 32) ^ (c.z() & 0xffffffffL), c);
            }

            for (ChunkWork.Block b : w.blocks) {
               long k = ((long)b.x() << 32) ^ (b.z() & 0xffffffffL);
               if (b.shape() == Material.Shape.STAIRS || b.shape() == Material.Shape.SLAB) {
                  steps.put(k, b);
               } else if (b.material() == Material.RETAINING) {
                  faces.merge(k, 1, Integer::sum);
               } else if (b.material() == Material.BANK_RAIL) {
                  rails.put(k, b.y());
               }
            }
         }
      }

      List<List<double[]>> streets = build.plan.streets();
      List<List<double[]>> ways = new java.util.ArrayList<>(streets);
      ways.addAll(build.plan.lanes());
      int onStreetAcross = 0;
      int onStreetAlong = 0;
      int leftover = 0;
      int leftoverFoot = 0;
      int cobbled = 0;
      int leftoverCobbled = 0;
      List<String> samples = new java.util.ArrayList<>();
      for (var e : cols.entrySet()) {
         ChunkWork.Column c = e.getValue();
         if (c.top() != Material.COBBLE && c.top() != Material.PAVING) {
            continue;
         }

         cobbled++;
         double[] n = nearest(c.x() + 0.5, c.z() + 0.5, ways);
         boolean off = n[0] > ChunkLayout.STREET_HALF + 0.5;
         leftoverCobbled += off ? 1 : 0;
         ChunkWork.Block s = steps.get(e.getKey());
         if (s == null || s.y() != c.y() + 1) {
            continue;
         }

         if (off) {
            leftover++;
            leftoverFoot += faces.containsKey(e.getKey()) ? 1 : 0;
            if (faces.containsKey(e.getKey()) && samples.size() < 6) {
               samples.add(String.format("%d,%d off the way %.1f", c.x(), c.z(), n[0]));
            }

            continue;
         }

         int[][] dirs = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
         if (s.facing() < 0) {
            onStreetAlong++;
            continue;
         }

         double dot = Math.abs(dirs[s.facing()][0] * n[1] + dirs[s.facing()][1] * n[2]);
         if (dot < 0.5) {
            onStreetAcross++;
         } else {
            onStreetAlong++;
         }
      }

      // The banks: their blocks, and the street blocks over them.
      int banks = 0;
      int wrong = 0;
      int paths = 0;
      int stepped = 0;
      int over = 0;
      int railed = 0;
      int[][] dirs4 = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
      // (A bank's block on a lot is the lot's: the lots are laid first.)
      java.util.function.BiFunction<Integer, Integer, Double> bankAt = (bx, bz) -> {
         double b = build.ground.bank(bx + 0.5, bz + 0.5);
         if (Double.isNaN(b)) {
            return Double.NaN;
         }

         for (CityPlan.Plot p : build.plan.plots()) {
            if (p.outline() != null && Shapes.inside(p.outline(), bx + 0.5, bz + 0.5)) {
               return Double.NaN;
            }
         }

         return b;
      };
      StringBuilder bare = new StringBuilder();
      for (var e : cols.entrySet()) {
         ChunkWork.Column c = e.getValue();
         double bank = bankAt.apply(c.x(), c.z());
         if (!Double.isNaN(bank)) {
            banks++;
            // (A side door's path may cross a bank at its level: DoorPaths; the bank keeps off lots' fronts only.)
            boolean off = c.y() != Math.round(bank);
            wrong += off ? 1 : 0;
            paths += c.top() != Material.GRASS ? 1 : 0;
            if (off && bare.length() < 400) {
               bare.append(" [").append(c.x()).append(",").append(c.z()).append(" y ").append(c.y()).append(" bank ").append(Math.round(bank)).append(" ")
                  .append(c.top()).append(" kind ").append(build.ground.kind(c.x() + 0.5, c.z() + 0.5)).append(" ramp ").append(build.ground.ramp(c.x() + 0.5, c.z() + 0.5))
                  .append(" bend ").append(build.ground.onBend(c.x() + 0.5, c.z() + 0.5)).append(" bed ").append(build.ground.bed(c.x() + 0.5, c.z() + 0.5)).append(" wall ").append(build.plan.walls().stream()
                  .mapToDouble(w -> Shapes.edge(c.x() + 0.5, c.z() + 0.5, w.line()) + (w.kind().length() * 0.0)).min().orElse(-1)).append(" pieces ")
                  .append(build.walls.pieces.stream().mapToDouble(p -> Shapes.segment(c.x() + 0.5, c.z() + 0.5, new double[]{p.ax(), p.az()}, new double[]{p.bx(), p.bz()}) - p.half()).min().orElse(-1))
                  .append("]");
            }
            ChunkWork.Block s = steps.get(e.getKey());
            stepped += s != null && s.y() == c.y() + 1 ? 1 : 0;
            continue;
         }

         if (c.top() != Material.COBBLE && c.top() != Material.PAVING && c.top() != Material.GRAVEL && c.top() != Material.DIRT_PATH) {
            continue;
         }

         boolean drop = false;
         for (int[] d : dirs4) {
            ChunkWork.Column n = cols.get(((long)(c.x() + d[0]) << 32) ^ ((c.z() + d[1]) & 0xffffffffL));
            drop |= n != null && n.y() <= c.y() - 2 && !Double.isNaN(bankAt.apply(n.x(), n.z()));
         }

         if (drop) {
            over++;
            Integer r = rails.get(e.getKey());
            ChunkWork.Block s = steps.get(e.getKey());
            boolean ok = r != null && r == c.y() + 1 || s != null && s.y() == c.y() + 1;
            railed += ok ? 1 : 0;
            if (!ok && bare.length() < 200) {
               bare.append(" ").append(c.x()).append(",").append(c.z());
            }
         }
      }

      String row = String.format("StreetBank %s: cobbled %d (%d off the ways' paving); steps on a street's paving along it %d, across it %d; "
         + "steps on leftover ground %d (%d with a face under them); RETAINING columns %d; bank blocks %d (%d off their level, %d a path, %d with a step); "
         + "street blocks over a bank %d, %d with a parapet or a step", name, cobbled, leftoverCobbled, onStreetAlong, onStreetAcross,
         leftover, leftoverFoot, faces.size(), banks, wrong, paths, stepped, over, railed) + (bare.length() > 0 ? "; no parapet at" + bare : "") + "; stairs over a face at " + samples;
      System.out.println(row);
      return row + "|" + banks + "|" + wrong + "|" + stepped + "|" + over + "|" + railed;
   }

   @Test
   void banksBesideStreets() {
      int banks = 0;
      int wrong = 0;
      int stepped = 0;
      int over = 0;
      int railed = 0;
      List<String> rows = new java.util.ArrayList<>();
      for (Tier tier : new Tier[]{Tier.TOWN, Tier.CITY}) {
         for (int seed = 1; seed <= 2; seed++) {
            int s = seed;
            SyntheticTerrain base = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, seed, 1000.0);
            // StreetClimbTest's scarps: 30 high across the town, 26 on the diagonal.
            TerrainSource scarp = new TerrainSource() {
               public double height(double x, double z) {
                  double u = s == 1 ? x - 30.0 : (x + z) / Math.sqrt(2.0) - 10.0;
                  return base.height(x, z) + (s == 1 ? 30.0 : 26.0) / (1.0 + Math.exp(-u / 1.5));
               }

               public int seaLevel() { return base.seaLevel(); }
               public double waterSurface(double x, double z) { return base.waterSurface(x, z); }
            };
            rows.add(probe(tier.id + " scarp " + seed, scarp, tier, seed));
            rows.add(probe(tier.id + " hills " + seed, new SyntheticTerrain(SyntheticTerrain.Kind.HILLS, seed, 1000.0), tier, seed));
         }
      }

      for (String r : rows) {
         String[] f = r.split("[|]");
         banks += Integer.parseInt(f[1]);
         wrong += Integer.parseInt(f[2]);
         stepped += Integer.parseInt(f[3]);
         over += Integer.parseInt(f[4]);
         railed += Integer.parseInt(f[5]);
      }

      String sum = "StreetBank: bank blocks " + banks + ", off their level " + wrong + ", with a step " + stepped + "; street blocks over a bank "
         + over + ", with a parapet or a step " + railed;
      System.out.println(sum);
      org.junit.jupiter.api.Assertions.assertTrue(banks > 0, "no bank found: " + sum);
      org.junit.jupiter.api.Assertions.assertEquals(0, wrong, sum);
      // (A stair on a bank only where a street a block over it carries a step: none up the wall.)
      org.junit.jupiter.api.Assertions.assertTrue(stepped <= banks / 10, sum);
      // (The rest of the street over a bank: a door's landing, kept open.)
      org.junit.jupiter.api.Assertions.assertTrue(railed >= over * 0.6, sum);
   }
}
