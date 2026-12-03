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
 * 1m.79 (the user's screenshot of 2026-11-20 at -197917, 547503, city #22's shepherd: "wasted area around this structure,
 * trim them from template or trim the space given according to the structure"; their pick of 2026-11-23, A,
 * docs/picks/shepherd-lot-2026-11-23.json): a farmstead's lot (the farmer's, the shepherd's) is its building and a yard
 * round it, the rest of it fields. Each lot's open ground, the blocks more than ChunkLayout.FARM_YARD + 1 off what its
 * template built and a block in from its edge, is mostly farmland; nothing is sown within a block of the building.
 */
class FarmsteadFieldsTest {
   private static long key(int x, int z) {
      return ((long)x << 32) ^ (z & 0xffffffffL);
   }

   @Test
   void farmsteadLotsAreBuildingYardAndFields() {
      check(java.util.Set.of("farmer", "shepherd"), new Object[][]{{Tier.TOWN, SyntheticTerrain.Kind.PLAINS, 1}, {Tier.TOWN, SyntheticTerrain.Kind.HILLS, 2},
         {Tier.CITY, SyntheticTerrain.Kind.PLAINS, 2}, {Tier.CITY, SyntheticTerrain.Kind.HILLS, 1}}, "FarmsteadFieldsTest");
   }

   /** Over `cases` (tier, terrain, seed), every lot of the `kinds` built from a template: its open ground mostly sown. */
   static void check(java.util.Set<String> kinds, Object[][] cases, String name) {
      check(kinds, cases, name, 0, 1.0);
   }

   /**
    * As above, and when `ring` > 0 the land round each lot, 1 to `ring` blocks off its edge: of its dry blocks at most
    * `bareMost` bare grass on no plot at all (1m.80: the open ground the planners kept round a windmill, fields kept off it).
    */
   static void check(java.util.Set<String> kinds, Object[][] cases, String name, int ring, double bareMost) {
      int lots = 0;
      int open = 0;
      int sown = 0;
      int round = 0;
      int bare = 0;
      StringBuilder faults = new StringBuilder();
      StringBuilder out = new StringBuilder(name + ":" + System.lineSeparator());
      for (Object[] cs : cases) {
         Tier tier = (Tier)cs[0];
         SyntheticTerrain.Kind kind = (SyntheticTerrain.Kind)cs[1];
         int seed = (Integer)cs[2];
         SyntheticTerrain land = new SyntheticTerrain(kind, seed, 1000.0);
         var settled = SettlementPlanner.builtIn().plan(land, 0, 0, tier, seed);
         CityPlan plan = settled.blocks();
         BuildPlan build = BuildPlan.of(plan, settled.land());
         RealGround real = CastleTemplateTest.real(land);
         for (CityPlan.Plot p : plan.plots()) {
            if (p.landmark() == null || !kinds.contains(p.landmark()) || p.footprint() == null) {
               continue;
            }

            double[] b = Shapes.box(p.outline());
            Map<Long, ChunkWork.Column> cols = new HashMap<>();
            Map<Long, List<ChunkWork.Block>> above = new HashMap<>();
            List<ChunkWork.Template> templates = new ArrayList<>();
            for (int cx = Math.floorDiv((int)Math.floor(b[0]) - ring, 16); cx <= Math.floorDiv((int)Math.ceil(b[2]) + ring, 16); cx++) {
               for (int cz = Math.floorDiv((int)Math.floor(b[1]) - ring, 16); cz <= Math.floorDiv((int)Math.ceil(b[3]) + ring, 16); cz++) {
                  ChunkWork w = build.chunk(cx, cz, real);
                  for (ChunkWork.Column c : w.columns) {
                     cols.put(key(c.x(), c.z()), c);
                  }

                  for (ChunkWork.Block k : w.blocks) {
                     above.computeIfAbsent(key(k.x(), k.z()), q -> new ArrayList<>()).add(k);
                  }

                  templates.addAll(w.templates);
               }
            }

            // What the template built on the lot: the prebuilt template whose box's middle is on the lot (each chunk lists it).
            int bx0 = Integer.MAX_VALUE, bz0 = Integer.MAX_VALUE, bx1 = Integer.MIN_VALUE, bz1 = Integer.MIN_VALUE;
            ChunkWork.Template millT = null;
            for (ChunkWork.Template t : templates) {
               if (t.prebuilt() && Shapes.inside(p.outline(), t.x() + t.w() / 2.0, t.z() + t.d() / 2.0)) {
                  millT = t;
                  bx0 = t.x();
                  bz0 = t.z();
                  bx1 = t.x() + t.w() - 1;
                  bz1 = t.z() + t.d() - 1;
               }
            }

            if (bx0 == Integer.MAX_VALUE) {
               continue;
            }

            // (1o.1, the user's pick of 2026-12-01, docs/picks/windmill-fields-2026-12-01.json, "Crops up to the mill": a windmill's walls
            // stand in the ring's fields with a 1-block grass edge round them, and the FARM_YARD of 1m.79 no longer applies to windmills;
            // the farmsteads keep it.)
            String millId = millT == null ? null : millT.id().replaceAll("#.*$", "");
            Prebuilt.Entry millE = !"windmill".equals(p.landmark()) ? null : Prebuilt.ALL.stream().filter(q -> q.id().equals(millId)).findFirst().orElse(null);
            lots++;
            int o = 0;
            int s = 0;
            int grass = 0;
            for (int x = (int)Math.floor(b[0]); x < b[2]; x++) {
               for (int z = (int)Math.floor(b[1]); z < b[3]; z++) {
                  double px = x + 0.5, pz = z + 0.5;
                  ChunkWork.Column c = cols.get(key(x, z));
                  if (c == null || !Shapes.inside(p.outline(), px, pz) || Shapes.edge(px, pz, p.outline()) < 1.0) {
                     continue;
                  }

                  int dx = Math.max(0, Math.max(bx0 - x, x - bx1));
                  int dz = Math.max(0, Math.max(bz0 - z, z - bz1));
                  int off = Math.max(dx, dz);
                  boolean crop = c.top() == Material.FARMLAND;
                  boolean walls = millE != null && Prebuilt.nearBase(millE, millT.rotation(), millT.x(), millT.z(), x, z, 1);
                  if (millE != null ? walls && crop : off >= 1 && off <= 1 && crop) {
                     faults.append(" sown by the ").append(p.landmark()).append(" at ").append(x).append(",").append(z).append(";");
                  }

                  if (millE != null ? !walls : off > ChunkLayout.FARM_YARD + 1) {
                     o++;
                     s += crop || c.top() == Material.WATER || c.top() == Material.DIRT_PATH ? 1 : 0;
                     grass += c.top() == Material.GRASS ? 1 : 0;
                  }
               }
            }

            open += o;
            sown += s;
            out.append(String.format("  %s %s %d: %s lot at %.0f, %.0f, %.0f x %.0f, built %d x %d, open %d, sown %d (%.0f%%), grass %d%n", tier.id, kind, seed, p.landmark(),
               b[0], b[1], b[2] - b[0], b[3] - b[1], bx1 - bx0 + 1, bz1 - bz0 + 1, o, s, o == 0 ? 0.0 : 100.0 * s / o, grass));
            if (ring > 0) {
               // The plots near enough to own a block of the ring.
               List<CityPlan.Plot> near = new ArrayList<>();
               for (CityPlan.Plot q : plan.plots()) {
                  double[] qb = Shapes.box(q.outline());
                  if (q != p && qb[0] <= b[2] + ring && qb[2] >= b[0] - ring && qb[1] <= b[3] + ring && qb[3] >= b[1] - ring) {
                     near.add(q);
                  }
               }

               int r = 0;
               int g = 0;
               Map<String, Integer> grassOn = new java.util.TreeMap<>();
               for (int x = (int)Math.floor(b[0]) - ring; x < b[2] + ring; x++) {
                  for (int z = (int)Math.floor(b[1]) - ring; z < b[3] + ring; z++) {
                     double px = x + 0.5, pz = z + 0.5;
                     ChunkWork.Column c = cols.get(key(x, z));
                     if (c == null || c.top() == Material.WATER || Shapes.inside(p.outline(), px, pz)) {
                        continue;
                     }

                     double e = Shapes.edge(px, pz, p.outline());
                     if (e < 1.0 || e > ring) {
                        continue;
                     }

                     r++;
                     String owner = null;
                     for (CityPlan.Plot q : near) {
                        owner = owner == null && Shapes.inside(q.outline(), px, pz) ? q.use() + (q.landmark() == null ? "" : " " + q.landmark()) : owner;
                     }

                     g += owner == null && c.top() == Material.GRASS ? 1 : 0;
                     if (owner != null && c.top() == Material.GRASS) {
                        grassOn.merge(owner, 1, Integer::sum);
                     }
                  }
               }

               round += r;
               bare += g;
               out.append(String.format("    round it (%d blocks): %d, bare grass on no plot %d (%.0f%%), grass on plots %s%n", ring, r, g, r == 0 ? 0.0 : 100.0 * g / r, grassOn));
            }
         }
      }

      out.append("lots ").append(lots).append(", open ").append(open).append(", sown ").append(sown);
      if (ring > 0) {
         out.append(", round them ").append(round).append(", bare ").append(bare);
      }

      System.out.println(out);
      assertTrue(faults.isEmpty(), faults.length() > 2000 ? faults.substring(0, 2000) : faults.toString());
      assertTrue(lots > 0, "no lot of " + kinds + " built");
      assertTrue(sown >= open * 0.6, "farmsteads' open ground sown: " + sown + " of " + open);
      assertTrue(bare <= round * bareMost, "bare grass round the lots: " + bare + " of " + round);
   }
}
