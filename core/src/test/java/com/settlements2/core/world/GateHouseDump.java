/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.io.PrintWriter;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * The spiked gatehouses' workbench (GateHouses): for each gatehouse of an outpost, a war camp and a citadel, its template
 * as set (id, corner, turns) and the blocks the builder put round it, into build/claude/gatehouses.tsv, for
 * tools/claude/gatehouse_check.py to lay the template over them and draw each one's floor plan.
 */
@Tag("bench")
class GateHouseDump {
   @Test
   void dump() throws Exception {
      java.io.File out = new java.io.File(System.getProperty("s2.renders", "build/claude/renders"), "../gatehouses.tsv");
      out.getParentFile().mkdirs();
      try (PrintWriter w = new PrintWriter(out, "UTF-8")) {
         for (Tier tier : new Tier[]{Tier.OUTPOST, Tier.WAR_CAMP, Tier.CITADEL}) {
            SyntheticTerrain terrain = new SyntheticTerrain(SyntheticTerrain.Kind.PLAINS, 1, 1000.0);
            var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, 1);
            BuildPlan b = BuildPlan.of(settled.blocks(), settled.land());
            RealGround real = new RealGround() {
               public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
               public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
            };
            int n = 0;
            for (GateHouses.House h : b.gatehouses) {
               String site = tier + "#" + n++;
               w.println("house\t" + site + "\t" + h.x0() + "\t" + h.z0() + "\t" + h.w() + "\t" + h.d() + "\t" + h.facing());
               java.util.Set<String> seen = new java.util.HashSet<>();
               for (int cx = Math.floorDiv(h.x0() - 4, 16); cx <= Math.floorDiv(h.x0() + h.w() + 3, 16); cx++) {
                  for (int cz = Math.floorDiv(h.z0() - 4, 16); cz <= Math.floorDiv(h.z0() + h.d() + 3, 16); cz++) {
                     ChunkWork work = b.chunk(cx, cz, real);
                     for (ChunkWork.Template t : work.templates) {
                        if (t.id().contains("spiked_gatehouse") && h.inside(t.x(), t.z(), 0.0) && seen.add(t.id() + t.x() + t.z())) {
                           w.println("template\t" + site + "\t" + t.id() + "\t" + t.x() + "\t" + t.y() + "\t" + t.z() + "\t" + t.rotation());
                        }
                     }

                     for (ChunkWork.Block k : work.blocks) {
                        if (h.inside(k.x(), k.z(), 4.0)) {
                           w.println("block\t" + site + "\t" + k.x() + "\t" + k.y() + "\t" + k.z() + "\t" + k.material());
                        }
                     }

                     for (ChunkWork.Column c : work.columns) {
                        if (h.inside(c.x(), c.z(), 4.0)) {
                           w.println("column\t" + site + "\t" + c.x() + "\t" + c.y() + "\t" + c.z() + "\t" + c.top());
                        }
                     }
                  }
               }
            }
         }
      }
   }
}
