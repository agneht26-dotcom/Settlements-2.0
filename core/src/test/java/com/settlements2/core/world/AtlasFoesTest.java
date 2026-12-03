/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.Territory;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * 1m.34 (the user's list of 2026-11-19 morning and their answer, docs/picks/foes-apart-2026-11-19.json): every pillagers'
 * and pirates' site's land stands Atlas.FOE_CLEAR or more from every town's, city's and capital's land (boundary to
 * boundary, Territory.CORE of the reaches) and from the royal roads' lines between the cities and capitals.
 */
class AtlasFoesTest {
   @Test
   void foesKeepClear() {
      Atlas.Options o = new Atlas.Options();
      o.half = 6000.0;
      Atlas atlas = Atlas.plan(new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, 2, o.half + 200.0), 5L, o);
      List<String> bad = new ArrayList<>();
      Map<Tier, Integer> count = new EnumMap<>(Tier.class);
      List<double[]> royal = Atlas.royalLines(atlas.sites);
      for (Atlas.Site p : atlas.sites) {
         count.merge(p.tier(), 1, Integer::sum);
         if (!p.tier().pillager) {
            continue;
         }

         for (Atlas.Site t : atlas.sites) {
            if (t.tier() != Tier.TOWN && t.tier() != Tier.CITY && t.tier() != Tier.CAPITAL) {
               continue;
            }

            double gap = Math.hypot(p.x() - t.x(), p.z() - t.z()) - Territory.CORE * (p.reach() + t.reach());
            if (gap < Atlas.foeClear(p.tier()) - 1.0) {
               bad.add(p.tier().id + " " + Math.round(gap) + " from a " + t.tier().id);
            }
         }

         for (double[] l : royal) {
            double gap = Shapes.segment(p.x(), p.z(), new double[]{l[0], l[1]}, new double[]{l[2], l[3]}) - Territory.CORE * p.reach();
            if (gap < Atlas.foeClear(p.tier()) - 1.0) {
               bad.add(p.tier().id + " " + Math.round(gap) + " from a royal road");
            }
         }
      }

      System.out.println("AtlasFoesTest: " + atlas.sites.size() + " sites " + count + ", " + royal.size() + " royal lines");
      assertTrue(atlas.sites.stream().anyMatch(s -> s.tier().pillager), "no pillagers' site at all: " + count);
      assertTrue(bad.isEmpty(), "too near: " + bad.subList(0, Math.min(10, bad.size())));
   }

   /**
    * 1m.33 (the user's "500 blocks", docs/picks/lights-docks-foes-2026-11-19.json): a road lighthouse's or dock's box near
    * a pillagers' or pirates' site's land is refused, one ROADSIDE_FOE_GAP off it allowed.
    */
   @Test
   void roadsideKeepsOffFoes() {
      Atlas.Options o = new Atlas.Options();
      o.half = 6000.0;
      Atlas atlas = Atlas.plan(new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, 2, o.half + 200.0), 5L, o);
      Atlas.Site foe = atlas.sites.stream().filter(s -> s.tier().pillager).findFirst().orElseThrow();
      double edge = Territory.CORE * foe.reach();
      double[] on = {foe.x() - 10, foe.z() - 10, foe.x() + 10, foe.z() + 10};
      double[] near = {foe.x() + edge + 400, foe.z() - 10, foe.x() + edge + 433, foe.z() + 10};
      assertTrue(atlas.nearFoe(on, Atlas.ROADSIDE_FOE_GAP), "a box on " + foe);
      assertTrue(atlas.nearFoe(near, Atlas.ROADSIDE_FOE_GAP), "a box 400 off " + foe);
      int far = 0;
      for (double a = 0; a < Math.PI * 2; a += Math.PI / 8) {
         double x = foe.x() + Math.cos(a) * (edge + Atlas.ROADSIDE_FOE_GAP + 40);
         double z = foe.z() + Math.sin(a) * (edge + Atlas.ROADSIDE_FOE_GAP + 40);
         double[] b = {x - 16, z - 16, x + 16, z + 16};
         boolean other = atlas.sites.stream().anyMatch(s -> s != foe && s.tier().pillager
            && Math.hypot(s.x() - x, s.z() - z) < Territory.CORE * s.reach() + Atlas.ROADSIDE_FOE_GAP + 40);
         far += other || !atlas.nearFoe(b, Atlas.ROADSIDE_FOE_GAP) ? 1 : 0;
      }

      assertEquals(16, far, "boxes just past the gap round " + foe);
   }

   /**
    * The coves keep only Atlas.COVE_CLEAR (the user's "Coves 500 clear", docs/picks/coves-clear-2026-11-19.json): at
    * FOE_CLEAR ten coasts kept 9 coves of 23.
    */
   @Test
   void covesKeepHalfAsClear() {
      int coves = 0;
      // (The spacing alone: the one-in-six cap of 2026-11-23, Atlas.oneInSix, takes these coasts' coves from 15 to 9 as it
      // holds their 141 foes to the 321 villagers' share; that is the ratio's work, not the clearance's.)
      Atlas.ONE_IN_SIX.set(false);
      try {
         for (long seed = 40; seed < 50; seed++) {
            Atlas.Options o = new Atlas.Options();
            o.half = 3000.0;
            Atlas atlas = Atlas.plan(new SyntheticTerrain(SyntheticTerrain.Kind.COAST, 5, 3200.0), seed, o);
            coves += (int)atlas.sites.stream().filter(s -> s.tier() == Tier.COVE).count();
         }
      } finally {
         Atlas.ONE_IN_SIX.set(true);
      }

      System.out.println("AtlasFoesTest: coves on ten coasts " + coves + " (9 at FOE_CLEAR, 23 before 1m.34)");
      assertTrue(coves >= 14, coves + " coves on ten coasts");
   }
}
