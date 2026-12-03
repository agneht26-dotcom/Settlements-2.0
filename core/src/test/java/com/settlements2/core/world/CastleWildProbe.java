/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The user's 32nd list, 1d.9 ("trees from dark forest biome getting placed inside castle walls") and the 29th's 1a.24:
 * in the world the biome's trees are left out on a settlement's ground (Decoration.blocked: its kind not NATURAL, or its
 * weight over 0.01). This counts, per castle, the columns its template owns (Castles.owns) that the ground plan leaves
 * as natural land, where the world would grow its trees. A probe (`gradlew :core:castleBench --tests "*CastleWildProbe" -Ps2.dump=wild`), not a test.
 */
class CastleWildProbe {
   @Test
   @Tag("bench")
   void wild() {
      if (!"wild".equals(System.getProperty("s2.dump"))) {
         return;
      }

      CastleWalls.prebuiltHere(true);
      java.util.List<String> ats = new java.util.ArrayList<>();
      for (String tier : new String[]{"capital", "city"}) {
         for (String kind : new String[]{"plains", "hills", "river", "coast"}) {
            for (int seed = 1; seed <= 3; seed++) {
               ats.add(tier + "-" + kind + "-" + seed);
            }
         }
      }

      for (String at : ats) {
         String[] p = at.split("-");
         SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.valueOf(p[1].toUpperCase()), Integer.parseInt(p[2]), 1000.0);
         var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, Tier.byId(p[0]), Integer.parseInt(p[2]));
         BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
         for (Castles c : build.castles()) {
            double[] box = Shapes.box(c.line);
            int owned = 0;
            int open = 0;
            int[] kinds = new int[5];
            for (int x = (int)box[0] - 40; x <= (int)box[2] + 40; x++) {
               for (int z = (int)box[1] - 40; z <= (int)box[3] + 40; z++) {
                  if (!c.owns(x, z)) {
                     continue;
                  }

                  owned++;
                  double px = x + 0.5;
                  double pz = z + 0.5;
                  GroundPlan g = build.ground;
                  boolean covered = g.covers(px, pz);
                  byte k = covered ? g.kind(px, pz) : GroundPlan.NATURAL;
                  kinds[k]++;
                  if (!covered || k == GroundPlan.NATURAL && g.weight(px, pz) <= 0.01) {
                     open++;
                  }
               }
            }

            System.out.println("CastleWildProbe " + at + " " + (c.placing == null ? "-" : c.placing.variant()) + " castle at " + Math.round((box[0] + box[2]) / 2) + "," + Math.round((box[1] + box[3]) / 2)
               + ": owned columns " + owned + ", open to wild trees " + open + "; kinds natural " + kinds[0] + " street " + kinds[1] + " lot " + kinds[2]
               + " farm " + kinds[3] + " water " + kinds[4]);
         }
      }
   }
}
