/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticWorld;
import com.settlements2.core.terrain.TerrainSource;
import org.junit.jupiter.api.Test;

/**
 * LIST-40 1n.14 (the user: "make settlements not generate on ftf beaches and coastlines, unless its a ocean settlement like
 * harbour or pirate cove, etc."; their pick "All of it, 16 back"): with Atlas.COAST on, no site's land (its whole reach,
 * fields included; a market town's or bigger only where its walls may come, Atlas.riverRing, the user's pick "Only the
 * walls checked" of 2026-11-29) has a beach or the sea within Atlas.COAST_BACK of it, read here every few blocks over it,
 * but a pirates' cove and the sea sites, the villagers' towns let by the sea as harbours; a sea site is planned as a
 * harbour. With it off the same land has sites there. A synthetic world's pools of the sea's kind narrower than the
 * atlas's grid are counted apart (SEA_SAMPLES).
 */
class AtlasCoastTest {
   private static final int SEA = 63;
   /** How wide the beach is, inland of the water's edge (blocks). */
   private static final double BEACH = 40.0;

   /** Plains with the sea to the south of a winding shore along x, a beach along it. */
   private static final class Coast implements TerrainSource {
      /** How far south of the shore (x, z) lies: over 0 the sea, from -BEACH to 0 the beach. */
      static double past(double x, double z) {
         return z - (600.0 + 250.0 * Math.sin(x / 700.0) + 120.0 * Math.sin(x / 233.0 + 1.0));
      }

      @Override
      public double height(double x, double z) {
         double d = past(x, z);
         return d > 0.0 ? SEA - 4.0 - Math.min(16.0, d / 10.0) : SEA + 2.0 + Math.min(8.0, -d / 20.0) + Math.sin(x / 90.0) * Math.cos(z / 110.0);
      }

      @Override
      public int seaLevel() {
         return SEA;
      }

      @Override
      public double waterSurface(double x, double z) {
         return past(x, z) > 0.0 ? SEA : Double.NaN;
      }

      @Override
      public boolean ocean(double x, double z) {
         return past(x, z) > 0.0;
      }

      @Override
      public boolean beach(double x, double z) {
         double d = past(x, z);
         return d <= 0.0 && d > -BEACH;
      }
   }

   /**
    * The sea: at least this many of the 441 samples of the 320-block square round a point of it (about 100 x 100 blocks of
    * sea). A pool of the sea's kind smaller than that (the synthetic world's ocean is any land well under the sea level: a
    * hollow 67 blocks across) slips between the atlas's samples, every Atlas.CELL blocks; such pools are counted apart.
    */
   private static final int SEA_SAMPLES = 44;

   /** Whether open water of the sea's kind at (x, z) is part of a sea, not a pool (SEA_SAMPLES). */
   private static boolean aSea(TerrainSource t, double x, double z) {
      int wet = 0;
      for (double a = -160.0; a <= 160.0; a += 16.0) {
         for (double b = -160.0; b <= 160.0; b += 16.0) {
            wet += t.ocean(x + a, z + b) && t.water(x + a, z + b) ? 1 : 0;
         }
      }

      return wet >= SEA_SAMPLES;
   }

   /**
    * Whether a site's land, and COAST_BACK round it, has the sea or a beach, read every `step` blocks: 1 the coast, 2 only
    * a pool of the sea's kind (SEA_SAMPLES), 0 neither.
    */
   private static int nearCoast(TerrainSource t, Atlas.Site s, double step) {
      double r = (Atlas.RIVER_TIERS.contains(s.tier()) ? Atlas.riverRing(s.tier()) : s.reach() * s.tier().landFactor()) + Atlas.COAST_BACK;
      int pool = 0;
      for (double dx = -r; dx <= r; dx += step) {
         for (double dz = -r; dz <= r; dz += step) {
            if (dx * dx + dz * dz <= r * r) {
               double x = s.x() + dx;
               double z = s.z() + dz;
               if (t.beach(x, z)) {
                  return 1;
               }

               if (t.ocean(x, z) && t.water(x, z)) {
                  if (aSea(t, x, z)) {
                     return 1;
                  }

                  pool = 2;
               }
            }
         }
      }

      return pool;
   }

   /** Whether open sea lies within `reach` of the site, read every 8 blocks (the harbour's own test, not the atlas's rings). */
   private static boolean seaWithin(TerrainSource t, Atlas.Site s, double reach) {
      for (double dx = -reach; dx <= reach; dx += 8.0) {
         for (double dz = -reach; dz <= reach; dz += 8.0) {
            if (dx * dx + dz * dz <= reach * reach && t.ocean(s.x() + dx, s.z() + dz) && t.water(s.x() + dx, s.z() + dz)) {
               return true;
            }
         }
      }

      return false;
   }

   /** {sites, market towns and up, sites by the coast (not coves or sea sites), sea sites, sites by a pool only}. */
   private static int[] count(TerrainSource t, Atlas atlas, double step, String what) {
      int[] c = new int[5];
      for (Atlas.Site s : atlas.sites) {
         c[0]++;
         c[1] += !s.tier().pillager && s.tier().ordinal() >= Tier.MARKET_TOWN.ordinal() ? 1 : 0;
         int near = s.sea() || s.tier() == Tier.COVE ? 0 : nearCoast(t, s, step);
         if (s.sea()) {
            c[3]++;
         } else if (near > 0) {
            c[near == 1 ? 2 : 4]++;
            System.out.println("AtlasCoastTest: " + what + ": " + s.tier() + " " + s.id() + " at " + (int)s.x() + ", " + (int)s.z() + (near == 1 ? " by the coast" : " by a pool"));
         }
      }

      return c;
   }

   private static Atlas plan(TerrainSource t, long seed, double half, boolean coast) {
      Atlas.Options o = new Atlas.Options();
      o.half = half;
      Atlas.COAST.set(coast);
      try {
         return Atlas.plan(t, seed, o);
      } finally {
         Atlas.COAST.remove();
      }
   }

   @Test
   void noSiteOnTheCoastButHarbours() {
      TerrainSource coast = new Coast();
      Atlas off = plan(coast, 7L, 2000.0, false);
      Atlas on = plan(coast, 7L, 2000.0, true);
      int[] before = count(coast, off, 8.0, "off");
      int[] after = count(coast, on, 8.0, "on");
      System.out.printf("AtlasCoastTest: the coast: off %d sites (%d market towns and up), %d by the coast; on %d sites (%d market towns and up), %d by the coast, %d sea sites%n",
         before[0], before[1], before[2], after[0], after[1], after[2], after[3]);
      assertTrue(before[0] > 10, "only " + before[0] + " sites");
      assertTrue(before[2] > 0, "no site by the coast even with the rule off: the test shows nothing");
      assertEquals(0, after[2], after[2] + " sites by the coast");

      Atlas.Site harbour = null;
      for (Atlas.Site s : on.sites) {
         if (s.sea()) {
            assertTrue(!s.tier().pillager && s.tier().walled(), s.tier() + " " + s.id() + " a sea site");
            double reach = Atlas.harbourReach(s.tier(), s.seed());
            assertTrue(seaWithin(coast, s, reach), s.tier() + " " + s.id() + " a sea site with no sea within " + (int)reach);
            harbour = harbour == null || s.tier().ordinal() < harbour.tier().ordinal() ? s : harbour;
         }
      }

      // (A sea site planned as the game plans it, SettlementPlanner.builtIn(sea): the harbour.)
      if (harbour != null) {
         var planned = SettlementPlanner.builtIn(true).plan(coast, harbour.x(), harbour.z(), harbour.tier(), harbour.seed());
         String layout = planned.city() != null ? planned.city().recipe().path() : "a village";
         var rolled = SettlementPlanner.builtIn(false).plan(coast, harbour.x(), harbour.z(), harbour.tier(), harbour.seed());
         System.out.println("AtlasCoastTest: sea site " + harbour.tier() + " " + harbour.id() + " planned as " + layout + " (rolled: "
            + (rolled.city() != null ? rolled.city().recipe().path() : "a village") + ")");
         assertEquals("harbour", layout, "a sea site's layout");
      }

      // (A whole world of seas and lakes: how many settlements are left.)
      TerrainSource world = new SyntheticWorld(5L);
      int[] worldOff = count(world, plan(world, 5L, 4000.0, false), 16.0, "world off");
      int[] worldOn = count(world, plan(world, 5L, 4000.0, true), 16.0, "world on");
      System.out.printf("AtlasCoastTest: the world: off %d sites (%d market towns and up), %d by the coast, %d by a pool only; on %d sites (%d market towns and up), %d by the coast, %d by a pool only, %d sea sites%n",
         worldOff[0], worldOff[1], worldOff[2], worldOff[4], worldOn[0], worldOn[1], worldOn[2], worldOn[4], worldOn[3]);
      assertEquals(0, worldOn[2], worldOn[2] + " sites of the world by the coast");
   }

   @Test
   void seaSitesAreSaved() {
      Atlas atlas = plan(new Coast(), 7L, 2000.0, true);
      Atlas.Options o = new Atlas.Options();
      o.half = 2000.0;
      Atlas back = Atlas.decode(atlas.encode(o), o);
      assertEquals(atlas.sites, back.sites, "the same sites, the sea sites too");
   }
}
