/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import com.settlements2.core.terrain.TerrainSource;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * 1m.76: a street's bank (GroundPlan.bank) drawn from the blocks the game sets: the street over it on its stone-brick wall
 * and parapet, the bank at the lot's level. The densest bank of StreetBankTest's scarp towns, 24 blocks round it.
 * `./gradlew :core:castleBench --tests "*StreetBankRender"` -> `build/claude/renders/street-bank/`.
 */
@Tag("bench")
class StreetBankRender {
   @Test
   void render() throws Exception {
      File dir = new File("build/claude/renders/street-bank");
      dir.mkdirs();
      for (Tier tier : new Tier[]{Tier.CITY, Tier.TOWN}) {
         for (int seed = 1; seed <= 2; seed++) {
            int s = seed;
            SyntheticTerrain base = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, seed, 1000.0);
            TerrainSource land = new TerrainSource() {
               public double height(double x, double z) {
                  double u = s == 1 ? x - 30.0 : (x + z) / Math.sqrt(2.0) - 10.0;
                  return base.height(x, z) + (s == 1 ? 30.0 : 26.0) / (1.0 + Math.exp(-u / 1.5));
               }

               public int seaLevel() { return base.seaLevel(); }
               public double waterSurface(double x, double z) { return base.waterSurface(x, z); }
            };
            var settled = SettlementPlanner.builtIn().plan(land, 0, 0, tier, seed);
            BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
            GroundPlan g = build.ground;
            // The bank cell with the most bank cells within 8 blocks.
            int best = -1;
            double bx = 0.0;
            double bz = 0.0;
            for (int i = 0; i < g.nx; i++) {
               for (int j = 0; j < g.nz; j++) {
                  double x = g.minX + i * GroundPlan.STEP;
                  double z = g.minZ + j * GroundPlan.STEP;
                  if (Double.isNaN(g.bank(x, z))) {
                     continue;
                  }

                  int k = 0;
                  for (int a = -4; a <= 4; a++) {
                     for (int b = -4; b <= 4; b++) {
                        k += Double.isNaN(g.bank(x + a * GroundPlan.STEP, z + b * GroundPlan.STEP)) ? 0 : 1;
                     }
                  }

                  if (k > best) {
                     best = k;
                     bx = x;
                     bz = z;
                  }
               }
            }

            if (best < 0) {
               continue;
            }

            RealGround real = new RealGround() {
               public int ground(int gx, int gz) {
                  return (int)Math.round(land.height(gx + 0.5, gz + 0.5));
               }

               public boolean water(int gx, int gz) {
                  return false;
               }
            };
            int x0 = (int)bx - 12;
            int z0 = (int)bz - 12;
            int x1 = (int)bx + 12;
            int z1 = (int)bz + 12;
            List<ChunkWork.Block> blocks = new ArrayList<>();
            List<ChunkWork.Column> cols = new ArrayList<>();
            for (int cx = Math.floorDiv(x0, 16); cx <= Math.floorDiv(x1, 16); cx++) {
               for (int cz = Math.floorDiv(z0, 16); cz <= Math.floorDiv(z1, 16); cz++) {
                  ChunkWork work = build.chunk(cx, cz, real);
                  blocks.addAll(work.blocks);
                  cols.addAll(work.columns);
               }
            }

            int lo = Integer.MAX_VALUE;
            for (ChunkWork.Column c : cols) {
               if (c.x() >= x0 && c.x() <= x1 && c.z() >= z0 && c.z() <= z1) {
                  lo = Math.min(lo, c.y());
               }
            }

            int y0 = lo - 2;
            String at = tier.id + "-scarp-" + seed;
            String cap = String.format("%s: the bank at %.0f, %.0f (%d bank cells round it)", at, bx, bz, best);
            // Twice: as the game lays it, and marked (the bank's grass teal, its wall orange, the parapet red).
            for (boolean mark : new boolean[]{false, true}) {
               BenchPicture pic = new BenchPicture(x0, y0, z0, x1 - x0 + 1, 40, z1 - z0 + 1, Style.Climate.TEMPERATE);
               for (ChunkWork.Column c : cols) {
                  boolean onBank = mark && !Double.isNaN(g.bank(c.x() + 0.5, c.z() + 0.5));
                  for (int y = y0; y <= c.y(); y++) {
                     pic.set(c.x(), y, c.z(), y == c.y() && onBank ? Material.ROOF_COPPER : y == c.y() && c.top() != null ? c.top() : Material.FILL);
                  }
               }

               for (ChunkWork.Block bl : blocks) {
                  Material m = !mark ? bl.material() : bl.material() == Material.BANK_WALL ? Material.ROOF_TERRACOTTA
                     : bl.material() == Material.BANK_RAIL ? Material.BANNER : bl.material();
                  pic.set(bl.x(), bl.y(), bl.z(), m, bl.shape(), bl.facing());
               }

               String tail = mark ? "-marked" : "";
               String note = mark ? " (marked: bank teal, wall orange, parapet red)" : "";
               ImageIO.write(BenchPicture.captioned(pic.isoFine(0, 10000, 6), cap + note), "png", new File(dir, at + "-sw" + tail + ".png"));
               ImageIO.write(BenchPicture.captioned(pic.isoFine(2, 10000, 6), cap + ", from the north-east" + note), "png", new File(dir, at + "-ne" + tail + ".png"));
            }
         }
      }
   }
}
