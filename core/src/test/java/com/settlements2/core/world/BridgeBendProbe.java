/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.io.File;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * How bent the towns' street bridges are (1m.44, "bridges of all type shouldnt curve"): over the water they run straight
 * from bank to bank (2026-10-15), their ramps along the street as it runs. Each bridge's furthest point off the line
 * between its ends, and off the water span's line carried on. A probe:
 *
 *    gradlew :core:castleProbe --tests "*.BridgeBendProbe"     (writes core/build/claude/bridge-bend.txt)
 */
@Tag("probe")
class BridgeBendProbe {
   @Test
   void bends() throws Exception {
      File out = new File("build/claude/bridge-bend.txt");
      out.getParentFile().mkdirs();
      try (PrintWriter w = new PrintWriter(out, StandardCharsets.UTF_8)) {
         int all = 0;
         int bent = 0;
         int badly = 0;
         for (SyntheticTerrain.Kind kind : new SyntheticTerrain.Kind[]{SyntheticTerrain.Kind.RIVER, SyntheticTerrain.Kind.RIVER_BEND}) {
            for (Tier tier : new Tier[]{Tier.VILLAGE, Tier.TOWN, Tier.CITY, Tier.CAPITAL}) {
               for (int seed = 1; seed <= 3; seed++) {
                  SyntheticTerrain terrain = new SyntheticTerrain(kind, seed, 1000.0);
                  var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
                  BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
                  for (StreetLayout.Bridge b : build.streets.bridges) {
                     List<double[]> l = b.line();
                     double[] p = l.get(0);
                     double[] q = l.get(l.size() - 1);
                     double chord = off(l, p, q);
                     // (Off the water span's own line, carried on over the ramps.)
                     double span = off(l, l.get(b.waterFrom()), l.get(b.waterTo()));
                     all++;
                     bent += span > 0.75 ? 1 : 0;
                     badly += span > 2.0 ? 1 : 0;
                     w.println(kind + " " + tier + " " + seed + ": bridge kind " + b.kind() + " " + l.size() + " points, water " + b.waterFrom() + ".." + b.waterTo()
                        + ", off its ends' line " + Math.round(chord * 10) / 10.0 + ", off its span's line " + Math.round(span * 10) / 10.0 + " at " + (int)p[0] + "," + (int)p[1]);
                  }
               }
            }
         }

         w.println("TOWN BRIDGES: " + all + ", ramps bent over 0.75 off the span's line: " + bent + ", over 2: " + badly);
      }
   }

   /** The furthest of line's points off the line through p and q. */
   static double off(List<double[]> line, double[] p, double[] q) {
      double dx = q[0] - p[0];
      double dz = q[1] - p[1];
      double len = Math.hypot(dx, dz);
      double worst = 0.0;
      for (double[] a : line) {
         double px = a[0] - p[0];
         double pz = a[1] - p[1];
         worst = Math.max(worst, len < 1e-9 ? 0.0 : Math.abs(px * dz - pz * dx) / len);
      }

      return worst;
   }
}
