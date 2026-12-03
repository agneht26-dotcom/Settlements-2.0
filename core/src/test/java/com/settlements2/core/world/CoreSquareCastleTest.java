// Settlements 2, a Minecraft mod. Copyright (C) 2026 the Settlements 2 authors.
// This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public
// License as published by the Free Software Foundation, version 3 of the License. It comes WITHOUT ANY WARRANTY; see the GNU General Public License (LICENSE) for more details.

package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Core's one town castle fits every town (the user's pick of 2026-11-12, `docs/picks/castle-check-2026-11-12.json`:
 * "no just adjust the walls so the towns square small (the one i initialy choose) will fit"): the market towns whose
 * castle land was too narrow for a square (COAST 3, HILLS 3, LAKESIDE 2 in the castle probe: a castle wall with no castle
 * building) and the one whose square's gate looked away from the town (HILLS 2) get town-square-small, its gate toward
 * the town.
 */
class CoreSquareCastleTest {
   @Test
   void everyMarketTownGetsTheSquareCastle() {
      List<String> bad = new ArrayList<>();
      String[][] towns = {{"COAST", "3"}, {"HILLS", "3"}, {"LAKESIDE", "2"}, {"HILLS", "2"}};
      CastleWalls.prebuiltHere(true);
      try {
         for (String[] t : towns) {
            SyntheticTerrain.Kind kind = SyntheticTerrain.Kind.valueOf(t[0]);
            int seed = Integer.parseInt(t[1]);
            StringBuilder trace = new StringBuilder();
            CastleWalls.TRACE.set(trace);
            CastleTemplate.SHORT.remove();
            CityPlan plan;
            BuildPlan build;
            Double shortBy;
            try {
               var settled = SettlementPlanner.builtIn().plan(new SyntheticTerrain(kind, seed, 1000.0), 0, 0, Tier.MARKET_TOWN, seed);
               plan = settled.blocks();
               build = BuildPlan.of(plan, settled.land());
               shortBy = CastleTemplate.SHORT.get();
            } finally {
               CastleWalls.TRACE.remove();
               CastleTemplate.SHORT.remove();
            }

            System.out.println("CoreSquareCastleTest " + kind + " " + seed + " trace:\n" + trace);
            if (build.castles().isEmpty()) {
               bad.add(kind + " " + seed + ": no castle");
            }

            if (shortBy != null) {
               // (No template fitted its land: the smallest taken, overhanging it.)
               bad.add(kind + " " + seed + String.format(": its castle overhangs its land by %.1f", shortBy));
            }
            for (Castles c : build.castles()) {
               if (c.shell == null || c.placing == null) {
                  bad.add(kind + " " + seed + ": no castle building");
                  continue;
               }

               PolygonCastle p = c.shell.c;
               double dx = plan.centreX() - p.cx;
               double dz = plan.centreZ() - p.cz;
               int[][] ways = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
               int[] w = ways[Math.floorMod(p.front, 4)];
               double cos = (w[0] * dx + w[1] * dz) / Math.max(1e-9, Math.hypot(dx, dz));
               System.out.println("CoreSquareCastleTest " + kind + " " + seed + ": " + c.placing.variant() + String.format(", gate cos %.2f", cos));
               if (!"town-square-small".equals(c.placing.variant())) {
                  bad.add(kind + " " + seed + ": " + c.placing.variant());
               }

               if (cos < 0.0) {
                  bad.add(kind + " " + seed + String.format(": the gate looks away from the town (cos %.2f)", cos));
               }
            }
         }
      } finally {
         CastleWalls.prebuiltHere(false);
      }

      assertTrue(bad.isEmpty(), String.join("; ", bad));
   }
}
