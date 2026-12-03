/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;

/**
 * The 39th list's 1k.5 (the user, 2026-11-14: "the minimum distance between same type of settlements should apply to
 * pillager and pirate settlements too"): over an atlas of plains and one of a coast, two pillagers' or pirates' sites of
 * one kind stand as far apart as two large settlements do (Atlas.LARGE_APART times their reaches), and how many of each
 * kind stand.
 */
class SameKindApartTest {
   @Test
   void pillagerAndPirateSitesOfAKindApart() {
      List<String> close = new ArrayList<>();
      Map<String, Integer> counts = new TreeMap<>();
      for (SyntheticTerrain.Kind kind : new SyntheticTerrain.Kind[] {SyntheticTerrain.Kind.PLAINS, SyntheticTerrain.Kind.COAST}) {
         SyntheticTerrain land = new SyntheticTerrain(kind, 5, 4200.0);
         Atlas.Options o = new Atlas.Options();
         o.half = 4000.0;
         List<Atlas.Site> sites = Atlas.plan(land, 42L, o).sites;
         for (Atlas.Site s : sites) {
            counts.merge(kind + " " + s.tier().id, 1, Integer::sum);
         }

         for (int i = 0; i < sites.size(); i++) {
            for (int j = i + 1; j < sites.size(); j++) {
               Atlas.Site a = sites.get(i);
               Atlas.Site b = sites.get(j);
               if (a.tier() != b.tier() || !a.tier().pillager) {
                  continue;
               }

               double d = Math.hypot(a.x() - b.x(), a.z() - b.z());
               double need = Atlas.LARGE_APART * (a.reach() + b.reach());
               if (d < need - 1.0) {
                  close.add(String.format("%s %s %.0f apart, %.0f wanted", kind, a.tier().id, d, need));
               }
            }
         }
      }

      System.out.println("SameKindApartTest: " + counts + "; too close " + close.size() + ": " + close);
      assertTrue(close.isEmpty(), close.size() + " pairs too close: " + close);
   }
}
