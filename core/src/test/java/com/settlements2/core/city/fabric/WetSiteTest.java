/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.city.fabric;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.Site;
import com.settlements2.core.terrain.TerrainSource;
import com.settlements2.core.watabou.geom.Point;
import com.settlements2.core.watabou.geom.Polygon;
import org.junit.jupiter.api.Test;

/**
 * The 35th list's 1g.26 ("structures are spawning on ftf wetland terrain, it shouldnt so fix that"): an outside site
 * (Countryside.openSite: farmsteads, shipyards, mills and the rest) never takes ground with water read block by block,
 * though the coarse land reads it dry. Flat land, highest at x -30 (the best site there), a band of wetland from x -60
 * to 0 with small pools the coarse land misses: the site stands on dry land beside it.
 */
class WetSiteTest {
   static boolean pool(double x, double z) {
      return x >= -60.0 && x < 0.0 && Math.floorMod((int)Math.floor(x) * 7 + (int)Math.floor(z) * 13, 23) == 0;
   }

   @Test
   void outsideSitesShunWetland() {
      TerrainSource land = new TerrainSource() {
         public double height(double x, double z) { return 70.0 - Math.abs(x + 30.0) * 0.01 - Math.abs(z) * 0.01; }
         public int seaLevel() { return 63; }
         public double waterSurface(double x, double z) { return Double.NaN; }
         public double fineWaterSurface(double x, double z) { return Double.NaN; }
         public double openWaterSurface(double x, double z) { return pool(x, z) ? 70.0 : Double.NaN; }
      };
      double u = 2.75;
      Site site = new Site(land, null, 0.0, 0.0, u);
      Polygon area = new Polygon();
      double r = 120.0 / u;
      area.add(new Point(-r, -r));
      area.add(new Point(r, -r));
      area.add(new Point(r, r));
      area.add(new Point(-r, r));
      // (As Countryside.outside: the site chosen read block by block, searched again while it is wet.)
      Polygon[] s = null;
      int tries = 0;
      for (; tries <= Countryside.WET_TRIES; tries++) {
         s = Countryside.openSite(site, area, null, new double[][]{{19.0, 22.0}}, 0, 1.0, q -> 0.0, q -> false);
         if (s == null || Countryside.fineDry(site, s[1])) {
            break;
         }
      }
      assertNotNull(s, "a site on the dry half");
      double west = Double.MAX_VALUE;
      double east = -Double.MAX_VALUE;
      for (Point p : s[1]) {
         west = Math.min(west, site.bx(p));
         east = Math.max(east, site.bx(p));
      }

      System.out.println("WetSiteTest: the site's own ground from x " + Math.round(west) + "  to " + Math.round(east) + " (the wetland -60 to 0), " + tries + " searches again, "
         + site.openReads.get() + " blocks read");
      assertTrue(west >= 0.0 || east <= -60.0, "the site's ground " + west + " to " + east + " in the wetland");
      assertTrue(Countryside.fineDry(site, s[1]));
   }

   /** What the readings cost a whole plan: blocks read per city (each a noise column in game), printed. */
   @Test
   void readsPerPlan() {
      for (var kind : new com.settlements2.core.terrain.SyntheticTerrain.Kind[]{com.settlements2.core.terrain.SyntheticTerrain.Kind.RIVER,
         com.settlements2.core.terrain.SyntheticTerrain.Kind.LAKESIDE}) {
         var terrain = new com.settlements2.core.terrain.SyntheticTerrain(kind, 2, 1000.0);
         long t0 = System.nanoTime();
         var settled = com.settlements2.core.city.SettlementPlanner.builtIn().plan(terrain, 0, 0, com.settlements2.core.city.archetype.Tier.CITY, 2);
         long ms = (System.nanoTime() - t0) / 1_000_000;
         Site s = settled.city().site();
         System.out.println("WetSiteTest: CITY on " + kind + ": " + s.openReads.get() + " blocks read for the outside sites, " + s.wetFound.size()
            + " wet found, the plan " + ms + " ms");
         assertTrue(s.openReads.get() < 400_000, s.openReads.get() + " blocks read");
      }
   }
}
