/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.city.fabric.MarketLayout;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * The market square's bunting and hitching posts (2026-11-16, the user's picks after the Gemini pictures): in the squares
 * laid in rows, strings of pennants run pole to pole across the stall aisles (the poles on the pads' free corners, the string
 * nowhere over a pad or the fountain, as long as the aisle is broad), and hitching posts stand in the lane off every pad
 * and walk.
 */
class MarketBuntingTest {
   @Test
   void buntingOverAislesAndHitchingPostsInTheLane() {
      int rows = 0;
      int withBunting = 0;
      int withHitching = 0;
      int spans = 0;
      List<String> bad = new ArrayList<>();
      Object[][] towns = {{Tier.MARKET_TOWN, 3}, {Tier.TOWN, 1}, {Tier.TOWN, 4}, {Tier.CITY, 1}, {Tier.CITY, 2}, {Tier.CAPITAL, 1}};
      for (Object[] t : towns) {
         Tier tier = (Tier)t[0];
         int seed = (Integer)t[1];
         SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, seed, 900.0);
         CityPlan plan = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed).blocks();
         for (CityPlan.Plot plot : plan.plots()) {
            if (!"market".equals(plot.landmark()) || plot.sheds().size() < MarketLayout.FEW_PADS) {
               continue;
            }

            String name = tier.id + " " + seed;
            MarketDress dress = MarketDress.of(plot.outline(), plot.sheds());
            List<int[]> pads = new ArrayList<>();
            for (int k = 0; k < plot.sheds().size(); k++) {
               double[] b = Shapes.box(plot.sheds().get(k));
               pads.add(new int[]{(int)Math.round(b[0]), (int)Math.round(b[1]), dress.front(k)});
            }

            rows++;
            withBunting += dress.bunting().isEmpty() ? 0 : 1;
            for (int[] s : dress.bunting()) {
               spans++;
               int len = Math.abs(s[2] - s[0]) + Math.abs(s[3] - s[1]);
               if (len < 4 || len > MarketLayout.AISLE + 2 || s[0] != s[2] && s[1] != s[3]) {
                  bad.add(name + ": a span of " + len + " not straight");
               }

               if (s[4] != (s[0] == s[2] ? 0 : 1)) {
                  bad.add(name + ": a span's axis");
               }

               int dx = Integer.signum(s[2] - s[0]);
               int dz = Integer.signum(s[3] - s[1]);
               for (int k = 0; k <= len; k++) {
                  int x = s[0] + dx * k;
                  int z = s[1] + dz * k;
                  boolean end = k == 0 || k == len;
                  boolean onPad = false;
                  for (int[] p : pads) {
                     onPad |= x >= p[0] && x < p[0] + 8 && z >= p[1] && z < p[1] + 8;
                  }

                  // (A pole stands on a pad's corner, free of the stall; the string's cells over the aisle only.)
                  if (end != onPad) {
                     bad.add(name + ": " + (end ? "a pole off its pad" : "a string over a pad") + " at " + x + "," + z);
                  }

                  if (dress.centre() != null && Math.max(Math.abs(x - dress.centre()[0]), Math.abs(z - dress.centre()[1])) <= MarketDress.FOUNTAIN_SIZE / 2 + 1) {
                     bad.add(name + ": a span over the fountain at " + x + "," + z);
                  }
               }
            }

            int hitching = 0;
            for (MarketDress.Prop pc : dress.props()) {
               if (!MarketDress.HITCH.equals(pc.kind())) {
                  continue;
               }

               hitching++;
               for (int x = pc.x(); x < pc.x() + pc.w(); x++) {
                  for (int z = pc.z(); z < pc.z() + pc.d(); z++) {
                     for (int[] p : pads) {
                        int[] st = MarketLayout.step(p[2]);
                        boolean onPad = x >= p[0] && x < p[0] + 8 && z >= p[1] && z < p[1] + 8;
                        // (The pad's front walk, and a block beside it.)
                        boolean walk = false;
                        for (int a = 1; a <= MarketLayout.FRONT_WALK; a++) {
                           for (int l = -1; l <= 8; l++) {
                              int wx = p[2] % 2 == 0 ? p[0] + l : st[0] > 0 ? p[0] + 7 + a : p[0] - a;
                              int wz = p[2] % 2 == 0 ? (st[1] > 0 ? p[1] + 7 + a : p[1] - a) : p[1] + l;
                              walk |= wx == x && wz == z;
                           }
                        }

                        if (onPad || walk) {
                           bad.add(name + ": a hitching post on a pad or its walk at " + x + "," + z);
                        }
                     }
                  }
               }
            }

            withHitching += hitching > 0 ? 1 : 0;
         }
      }

      System.out.println("MarketBuntingTest: " + rows + " row markets, " + withBunting + " with bunting (" + spans + " spans), " + withHitching + " with hitching posts; "
         + bad.size() + " faults " + bad.subList(0, Math.min(12, bad.size())));
      assertTrue(rows >= 2, rows + " markets in rows");
      assertTrue(withBunting * 2 >= rows, withBunting + " of " + rows + " have bunting");
      assertTrue(withHitching * 2 >= rows, withHitching + " of " + rows + " have hitching posts");
      assertTrue(bad.isEmpty(), bad.toString());
   }
}
