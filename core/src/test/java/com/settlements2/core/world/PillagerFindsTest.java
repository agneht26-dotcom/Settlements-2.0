/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.PillagerKinds;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.Set;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;

/**
 * `/s2 pillagers <building>` finds every pillagers' building a site has (the user, 2026-11-04: "add a command to find
 * pillager structures specificaly"): each lot of Gemini's templates, by a kind the command suggests.
 */
class PillagerFindsTest {
   @Test
   void everyBuildingLotIsFoundByItsKind() {
      for (Tier tier : new Tier[]{Tier.SCOUT_CAMP, Tier.WAR_CAMP, Tier.FORTRESS, Tier.CITADEL}) {
         SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, 1, 1000.0);
         var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, 1);
         BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
         int lots = 0;
         for (CityPlan.Plot p : build.plan.plots()) {
            if (p.landmark() != null && p.landmark().startsWith("pillager_") && p.outline().size() >= 3) {
               lots++;
            }
         }

         var all = Finds.pillagerBuildings(build, null);
         Set<String> kinds = new TreeSet<>();
         for (Finds.Find f : all) {
            kinds.add(f.kind());
            assertTrue(Finds.PILLAGER_BUILDINGS.contains(f.kind()), tier + ": a kind the command does not suggest, " + f.kind());
         }

         System.out.println("PillagerFindsTest: " + tier + " " + lots + " lots, found " + all.size() + ": " + kinds);
         assertEquals(lots, all.size(), tier + ": every pillager_ lot is found");
         assertTrue(lots > 0, tier + ": the site has buildings");
         for (String kind : kinds) {
            assertTrue(Finds.pillagerBuildings(build, kind).stream().allMatch(f -> f.kind().equals(kind)), kind + " alone");
         }
      }

      assertTrue(Finds.PILLAGER_BUILDINGS.contains("evoker_tower") && Finds.PILLAGER_BUILDINGS.contains("captain_mansion")
         && Finds.PILLAGER_BUILDINGS.contains("warlords_fort"), "the kinds: " + Finds.PILLAGER_BUILDINGS);
      assertTrue(PillagerKinds.placed().stream().noneMatch(k -> k == PillagerKinds.SPIKED_GATEHOUSE), "the spiked gatehouse is not placed yet");
   }
}
