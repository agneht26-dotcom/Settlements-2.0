/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * 1k.27 (the user, save "New World (103)": "castle gate path getting blocked by terrace smoothing, fix that"): the street
 * ahead of a castle way's foot does not rise into a mound over the way's end (the lots' retaining slopes pulled the street
 * cells there up 5 blocks: no more than 5 above the way's end within 3 cells: the way's own slope, a block a cell, and two over), and its ground does not step more than 2 between neighbours (3 where the sample falls between grid cells).
 */
class CastleWayFootTest {
   @Test
   void castleWayFootStaysClear() {
      List<String> bad = new ArrayList<>();
      int ways = 0;
      CastleWalls.prebuiltHere(true);
      try {
         for (String tier : new String[]{"capital", "city", "town"}) {
            for (String kind : new String[]{"HILLS", "MOUNTAIN_VALLEY", "HILLTOP", "RIDGE_SPUR"}) {
               for (int seed : new int[]{3, 5, 8}) {
                  SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.valueOf(kind), seed, 1001.0);
                  var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, Tier.byId(tier), seed);
                  BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
                  for (GroundPlan.Way w : build.ground.ways()) {
                     if (w.inside()) {
                        continue;
                     }

                     ways++;
                     double prev = w.end();
                     boolean prevStreet = true;
                     double worst = 0.0;
                     double step = 0.0;
                     for (int k = 1; k <= 8; k++) {
                        double d = w.length() + k * GroundPlan.STEP;
                        double h = build.ground.target(w.gx() + w.ox() * d, w.gz() + w.oz() * d);
                        // (Only the street cells count: a lot the way runs on into stands at its own level.)
                        boolean street = build.ground.kind(w.gx() + w.ox() * d, w.gz() + w.oz() * d) == GroundPlan.STREET;
                        if (k <= 3 && street) {
                           worst = Math.max(worst, h - w.end());
                        }

                        if (street && prevStreet) {
                           step = Math.max(step, Math.abs(h - prev));
                        }

                        prevStreet = street;
                        prev = h;
                     }

                     if (worst > 5.0 || step > 3.0) {
                        bad.add(tier + "-" + kind + "-" + seed + " way at " + (int)w.gx() + "," + (int)w.gz() + ": rise " + (int)worst + ", step " + (int)step);
                     }
                  }
               }
            }
         }
      } finally {
         CastleWalls.prebuiltHere(false);
      }

      System.out.println("CastleWayFootTest: " + ways + " castle ways, " + bad.size() + " with a mound or a cliff at the foot: " + bad);
      assertEquals(0, bad.size(), bad.toString());
   }
}
