/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.city;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.archetype.CityPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.city.fabric.Countryside;
import com.settlements2.core.city.fabric.Geo;
import com.settlements2.core.city.fabric.Lot;
import com.settlements2.core.terrain.SyntheticTerrain;
import com.settlements2.core.terrain.TerrainSource;
import com.settlements2.core.terrain.SyntheticTerrain.Kind;
import com.settlements2.core.watabou.building.CurtainWall;
import com.settlements2.core.watabou.building.Model;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;
import org.locationtech.jts.geom.Geometry;

/**
 * The user's 29th list, 1a.17: "animal pens should be closer to the wall, like atleast within 100 blocks, right now they
 * are like 300 blocks away and isolated from the other structures." Round towns of every walled tier on plains, hills
 * and a valley: every pen's middle within Countryside.PEN_NEAR blocks of the town's wall (its border where it has none),
 * and the towns still keep pens. And 1a.19, snow towns' pens and fields (below).
 */
class PenNearWallTest {
   @Test
   void pensStandWithinAHundredBlocksOfTheWall() {
      CityPlanner planner = CityPlanner.builtIn();
      Map<String, Integer> n = new TreeMap<>();
      StringBuilder far = new StringBuilder();
      for (Tier tier : new Tier[]{Tier.MARKET_TOWN, Tier.TOWN, Tier.CITY, Tier.CAPITAL}) {
         for (Kind kind : new Kind[]{Kind.PLAINS, Kind.HILLS, Kind.MOUNTAIN_VALLEY}) {
            for (long seed = 1; seed <= 2; seed++) {
               Model m = planner.plan(new SyntheticTerrain(kind, seed, 900.0), 0, 0, tier, seed).model();
               CurtainWall line = m.wall != null ? m.wall : m.border;
               if (line == null || line.shape == null || line.shape.size() < 3 || m.site == null) {
                  continue;
               }

               Geometry edge = Geo.of(line.shape).getBoundary();
               // (Pens round a shepherd's farmstead stand by it, wherever it is: the user's 34th list, 1f.7.)
               List<Geometry> shepherds = new ArrayList<>();
               for (Lot lot : m.fabric.lots) {
                  if ("shepherd".equals(lot.landmark) && lot.shape != null && lot.shape.size() >= 3) {
                     shepherds.add(Geo.of(lot.shape));
                  }
               }

               int pens = 0;
               for (Lot lot : m.fabric.lots) {
                  if (lot.use != Lot.Use.PASTURE || lot.shape == null || lot.shape.size() < 3) {
                     continue;
                  }

                  pens++;
                  double d = edge.distance(Geo.of(lot.shape).getCentroid()) * m.site.unit;
                  n.merge(d <= 50 ? "a: 0-50" : d <= 100 ? "b: 50-100" : d <= 200 ? "c: 100-200" : "d: over 200", 1, Integer::sum);
                  Geometry mid = Geo.of(lot.shape).getCentroid();
                  boolean byShepherd = shepherds.stream().anyMatch(s -> s.getCentroid().distance(mid) * m.site.unit <= Countryside.PEN_HUB_NEAR + 24.0);
                  if (d > Countryside.PEN_NEAR && !byShepherd) {
                     double sd = shepherds.stream().mapToDouble(sh -> sh.getCentroid().distance(mid) * m.site.unit).min().orElse(-1.0);
                     far.append(String.format(" %s %s %d: a pen %.0f from the wall (%.0f from a shepherd's, %d of them);", tier.id, kind, seed, d, sd, shepherds.size()));
                  }
               }

               n.merge(pens > 0 ? "towns with pens" : "towns without", 1, Integer::sum);
            }
         }
      }

      System.out.println("PenNearWallTest: " + n + far);
      assertTrue(far.length() == 0, "pens far from the wall " + n + far);
      assertTrue(n.getOrDefault("towns with pens", 0) >= 18, "towns keep their pens " + n);
   }

   /**
    * The user's 29th list, 1a.19: "less farmlands in snow settlement, instead more animal pens in snow settlements". The
    * same towns on the same land, once where it snows (TerrainSource.cold): more pens, fewer fields.
    */
   @Test
   void snowTownsHaveMorePensAndFewerFields() {
      CityPlanner planner = CityPlanner.builtIn();
      int[] pens = new int[2];
      int[] fields = new int[2];
      for (Tier tier : new Tier[]{Tier.TOWN, Tier.CITY}) {
         for (long seed = 1; seed <= 3; seed++) {
            for (int snow = 0; snow < 2; snow++) {
               TerrainSource land = new SyntheticTerrain(Kind.PLAINS, seed, 900.0);
               Model m = planner.plan(snow == 1 ? snowy(land) : land, 0, 0, tier, seed).model();
               for (Lot lot : m.fabric.lots) {
                  pens[snow] += lot.use == Lot.Use.PASTURE ? 1 : 0;
                  fields[snow] += lot.use == Lot.Use.FIELD ? 1 : 0;
               }
            }
         }
      }

      String told = String.format("pens %d -> %d, fields %d -> %d where it snows", pens[0], pens[1], fields[0], fields[1]);
      System.out.println("PenNearWallTest: " + told);
      assertTrue(pens[1] > pens[0] * 1.3, told);
      assertTrue(fields[1] < fields[0] * 0.8, told);
   }

   /** The land as it is, where it snows everywhere. */
   static TerrainSource snowy(TerrainSource t) {
      return new TerrainSource() {
         @Override
         public double height(double x, double z) {
            return t.height(x, z);
         }

         @Override
         public int seaLevel() {
            return t.seaLevel();
         }

         @Override
         public double waterSurface(double x, double z) {
            return t.waterSurface(x, z);
         }

         @Override
         public double[] sample(double x, double z) {
            return t.sample(x, z);
         }

         @Override
         public boolean water(double x, double z) {
            return t.water(x, z);
         }

         @Override
         public double fineWaterSurface(double x, double z) {
            return t.fineWaterSurface(x, z);
         }

         @Override
         public double openWaterSurface(double x, double z) {
            return t.openWaterSurface(x, z);
         }

         @Override
         public boolean forest(double x, double z) {
            return t.forest(x, z);
         }

         @Override
         public boolean ocean(double x, double z) {
            return t.ocean(x, z);
         }

         @Override
         public boolean frozenOcean(double x, double z) {
            return t.frozenOcean(x, z);
         }

         @Override
         public boolean cold(double x, double z) {
            return true;
         }

         @Override
         public double waterDepth(double x, double z) {
            return t.waterDepth(x, z);
         }

         @Override
         public double slope(double x, double z, double step) {
            return t.slope(x, z, step);
         }
      };
   }
}
