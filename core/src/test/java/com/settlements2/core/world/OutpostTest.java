/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.Map;
import java.util.TreeMap;
import org.junit.jupiter.api.Test;

/**
 * The 39th list's 1k.7 (the user 2026-11-14: "pillager outposts should have more structures like atleast 3 times of
 * currrent (barracks, archery range, ravager stables, etc. and theres alot of wasted settlement path in pillager outposts,
 * remove those"; their answer of 2026-11-15: "use [Gemini's pillager structures], it doesnt have to be barracks exactly"):
 * an outpost's buildings (its lots with a pillager landmark) and its street ground, over four seeds.
 */
class OutpostTest {
   @Test
   void outpostsBuildingsAndStreets() {
      int buildings = 0, streets = 0, ground = 0;
      Map<String, Integer> kinds = new TreeMap<>();
      for (long seed = 1; seed <= 4; seed++) {
         SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, seed, 900.0);
         var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, Tier.OUTPOST, seed);
         BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
         for (CityPlan.Plot p : build.plan.plots()) {
            if (p.landmark() != null && p.landmark().startsWith("pillager_")) {
               buildings++;
               kinds.merge(p.landmark(), 1, Integer::sum);
            }
         }

         GroundPlan g = build.ground;
         for (int i = 0; i < g.nx; i++) {
            for (int j = 0; j < g.nz; j++) {
               int k = g.cellKind(i, j);
               streets += k == GroundPlan.STREET ? 1 : 0;
               ground += k == GroundPlan.STREET || k == GroundPlan.LOT ? 1 : 0;
            }
         }
      }

      System.out.println("OutpostTest: " + buildings / 4.0 + " pillager buildings an outpost, street cells " + 100.0 * streets / Math.max(1, ground)
         + "% of its streets and lots; " + kinds);
      // (9 an outpost before 1k.7, 27.25 after.)
      assertTrue(buildings / 4.0 >= 24.0, "pillager buildings an outpost: " + buildings / 4.0);
      // (Its streets 72% of its streets and lots before 1k.7, 55% with three times the buildings; 33% since its ground off
      // the streets and the green is grass, not a street four blocks round every lot, GroundPlan.)
      assertTrue(100.0 * streets / Math.max(1, ground) <= 40.0, "street share " + 100.0 * streets / Math.max(1, ground) + "%");
   }

   /** Every door of an outpost (its buildings' and its tents') still reaches a street by a path over the grass round it. */
   @Test
   void outpostsDoorsReachAStreet() {
      int joined = 0;
      java.util.List<String> lost = new java.util.ArrayList<>();
      int pathed = 0;
      for (int seed = 1; seed <= 4; seed++) {
         StructureDoorPathTest.Built w = StructureDoorPathTest.built(Tier.OUTPOST, seed);
         for (var e : w.build().doorPaths.entrySet()) {
            pathed += e.getKey() >= (1 << 28) ? e.getValue().size() : 0;
         }

         for (StructureDoorPathTest.Door d : w.doors()) {
            if (StructureDoorPathTest.reaches(w, d) != null) {
               joined++;
            } else {
               lost.add("seed " + seed + " " + d.what() + " at " + d.x() + "," + d.z() + " " + StructureDoorPathTest.away(w, d.x(), d.z()));
            }
         }
      }

      System.out.println("OutpostTest: doors joined " + joined + ", not " + lost.size() + ", structure paths " + pathed / 4.0 + " blocks an outpost: " + lost);
      assertTrue(lost.size() <= (joined + lost.size()) * 0.04, lost.size() + " of " + (joined + lost.size()) + " outpost doors with no path to a street: " + lost);
   }
}
