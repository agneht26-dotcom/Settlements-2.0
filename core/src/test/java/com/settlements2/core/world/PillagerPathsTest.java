/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The 39th list's 1k.9 (the user, 2026-11-14: "trim extra settlement path for all pillager settlements"): each pillager
 * site's street cells against its streets and lots, and its doors still reaching a street (1k.7 did the outposts,
 * OutpostTest).
 */
class PillagerPathsTest {
   static final Tier[] SITES = {Tier.SCOUT_CAMP, Tier.WAR_CAMP, Tier.FORTRESS, Tier.CITADEL};

   @Test
   void pillagerSitesStreetsAndDoors() {
      List<String> fails = new ArrayList<>();
      for (Tier tier : SITES) {
         int streets = 0, ground = 0, joined = 0, lost = 0, placed = 0, unplaced = 0, houses = 0;
         java.util.Map<String, Integer> missing = new java.util.TreeMap<>();
         for (int seed = 1; seed <= 2; seed++) {
            SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, seed, 1200.0);
            var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
            BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
            GroundPlan g = build.ground;
            for (int i = 0; i < g.nx; i++) {
               for (int j = 0; j < g.nz; j++) {
                  int k = g.cellKind(i, j);
                  streets += k == GroundPlan.STREET ? 1 : 0;
                  ground += k == GroundPlan.STREET || k == GroundPlan.LOT ? 1 : 0;
               }
            }

            StructureDoorPathTest.Built w = StructureDoorPathTest.built(tier, seed);
            for (var e : w.build().prebuilt.entrySet()) {
               if (e.getKey() >= 0) {
                  String lm = w.build().plan.plots().get(e.getKey()).landmark();
                  if (e.getValue().isPresent()) {
                     placed++;
                  } else {
                     unplaced++;
                     missing.merge(String.valueOf(lm), 1, Integer::sum);
                  }
               }
            }
            houses += w.build().doors.size();
            for (StructureDoorPathTest.Door d : w.doors()) {
               if (StructureDoorPathTest.reaches(w, d) != null) {
                  joined++;
               } else {
                  lost++;
               }
            }
         }

         double share = 100.0 * streets / Math.max(1, ground);
         System.out.println(String.format("PillagerPathsTest %s: street cells %.1f%% of its streets and lots (%d of %d), doors joined %d, not %d; templates placed %d, not %d %s, house doors %d",
            tier.id, share, streets, ground, joined, lost, placed, unplaced, missing, houses));
         // (Before 1k.9 the streets were 70% (scout camps), 63% (war camps), 35% (fortresses), 39% (citadels); after it the
         // fortresses' 22% and the citadels' 33%, their open ground lawn (GroundPlan); the camps keep their rings, their only
         // ways in. Doors lost before and after: fortresses 3 of 79, citadels 16 of 178.)
         double most = tier == Tier.FORTRESS ? 26.0 : tier == Tier.CITADEL ? 40.0 /* (36 before 1k.4 halved its buildings: 36.8%) */ : tier == Tier.WAR_CAMP ? 65.0 : 72.0;
         if (share > most) {
            fails.add(String.format("%s: streets %.1f%% of its streets and lots, over %.0f%%", tier.id, share, most));
         }

         if (unplaced > 0) {
            fails.add(tier.id + ": " + unplaced + " buildings with no room " + missing);
         }

         if (lost > (joined + lost) * 0.10) {
            fails.add(tier.id + ": " + lost + " of " + (joined + lost) + " doors with no path to a street");
         }
      }

      assertTrue(fails.isEmpty(), fails.toString());
   }
}
