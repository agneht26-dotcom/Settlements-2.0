/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import com.settlements2.core.terrain.TerrainSource;
import java.io.File;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Why no dock house stands in the user's worlds (1m.45, the user's list of 2026-11-20: "dockhouses are not generating"; no
 * finger quay was ever planned there, /s2 find dock_house): the synthetic coast falls to 6 deep at the shore, Free
 * TerraForged's sea a block deep for about 20 blocks out, a block deeper every 18 or so (the user's save, city #22). The
 * same coast with that shelf, each main dock's reason. A probe:
 *
 *    gradlew :core:castleProbe --tests "*.DockShelfProbe"     (writes core/build/claude/dock-shelf.txt)
 */
@Tag("probe")
class DockShelfProbe {
   /** The synthetic coast with Free TerraForged's shallow shelf under its sea (blocks out per block deeper). */
   static TerrainSource shelf(SyntheticTerrain coast, double perBlock) {
      return new TerrainSource() {
         @Override
         public double height(double x, double z) {
            double h = coast.height(x, z);
            if (h >= coast.seaLevel()) {
               return h;
            }

            // (The coast's own sea bed is SEA - 6 - out / 15: `out` blocks from the shore.)
            double out = Math.max(0.0, (coast.seaLevel() - 6.0 - h) * 15.0);
            return coast.seaLevel() - 1.0 - Math.floor(out / perBlock);
         }

         @Override
         public int seaLevel() {
            return coast.seaLevel();
         }

         @Override
         public double waterSurface(double x, double z) {
            return coast.waterSurface(x, z);
         }

         @Override
         public boolean ocean(double x, double z) {
            return coast.ocean(x, z);
         }
      };
   }

   @Test
   void shelf() throws Exception {
      File out = new File("build/claude/dock-shelf.txt");
      out.getParentFile().mkdirs();
      try (PrintWriter w = new PrintWriter(out, StandardCharsets.UTF_8)) {
         for (double perBlock : new double[]{18.0, 1000.0}) {
            int mains = 0;
            int quays = 0;
            for (Tier tier : new Tier[]{Tier.MARKET_TOWN, Tier.TOWN, Tier.CITY, Tier.CAPITAL}) {
               for (int seed = 1; seed <= 3; seed++) {
                  SyntheticTerrain coast = new SyntheticTerrain(SyntheticTerrain.Kind.COAST, seed, 1000.0);
                  TerrainSource land = perBlock > 500.0 ? coast : shelf(coast, perBlock);
                  var settled = SettlementPlanner.builtIn().plan(land, 0, 0, tier, seed);
                  BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
                  WallLayout walls = build.walls;
                  String tierId = settled.blocks().tier();
                  String arch = settled.blocks().archetype();
                  w.println((perBlock > 500.0 ? "steep " : "shelf ") + tierId + "/" + arch + " seed " + seed + ": " + walls.docks.size() + " docks, quay "
                     + (walls.finger == null ? "none" : "dock " + walls.finger.dock() + " pushed " + walls.finger.push()));
                  for (int i = 0; i < walls.docks.size(); i++) {
                     WallLayout.Dock d = walls.docks.get(i);
                     if (!d.main()) {
                        continue;
                     }

                     mains++;
                     quays += walls.finger != null && walls.finger.dock() == i ? 1 : 0;
                     w.println("   " + reason(tierId, arch, d, i, settled.land(), walls));
                  }
               }
            }

            w.println((perBlock > 500.0 ? "STEEP" : "SHELF 1 per " + perBlock) + ": " + quays + " quays at " + mains + " main docks");
         }
      }
   }

   /** Why main dock d (index i) gets no quay: the first test of DockSlips.fit each push fails, the most common. */
   static String reason(String tier, String arch, WallLayout.Dock d, int i, TerrainSource terrain, WallLayout walls) {
      String head = "main dock " + i + " way " + d.ox() + "," + d.oz() + " start " + d.start() + " length " + d.length() + " face " + d.face()
         + " floor " + d.floor() + " deck " + d.deck() + ": ";
      if (Math.abs(d.ox()) + Math.abs(d.oz()) != 1.0 || d.ox() != Math.rint(d.ox()) || d.oz() != Math.rint(d.oz())) {
         return head + "angled (not along an axis)";
      }

      DockSlips s = DockSlips.of(tier, arch, d.river());
      if (s == null) {
         return head + "no quay for the tier";
      }

      StringBuilder depths = new StringBuilder(" depth out from the start:");
      for (int r = 0; r <= 40; r += 4) {
         depths.append(' ').append(Math.round(terrain.waterDepth(DockSlips.cellX(d, d.start() + r, 0) + 0.5, DockSlips.cellZ(d, d.start() + r, 0) + 0.5)));
      }

      int land = s.landRows();
      int[] fails = new int[4];
      String fit = "none";
      for (int push = 0; push <= DockSlips.MAX_PUSH; push++) {
         int first = d.start() - land + push;
         double water = s.fits(d, terrain, first);
         if (Double.isNaN(water)) {
            fails[0]++;
            continue;
         }

         if (first < DockSlips.clear(d, (int)Math.round(water))) {
            fails[1]++;
            continue;
         }

         if (s.onWall(d, first, walls)) {
            fails[2]++;
            continue;
         }

         List<DockWings.Wing> wings = DockWings.of(s, d, first, terrain);
         boolean open = wings.stream().anyMatch(g -> g.slips().stream().anyMatch(DockWings.Piece::ok) || g.slantSlips().stream().anyMatch(DockWings.Slant::ok));
         if (!open) {
            fails[3]++;
         }

         fit = open ? "fits at push " + push : "first fitting push " + push + " has no open slip (stops there)";
         break;
      }

      // (Were it pushed on out past the first fit with no open slip: the first push with one, up to 60.)
      String further = "";
      if (!fit.startsWith("fits")) {
         further = "; pushed on: none to 60";
         for (int push = 0; push <= 60; push++) {
            int first = d.start() - land + push;
            double water = s.fits(d, terrain, first);
            if (Double.isNaN(water) || first < DockSlips.clear(d, (int)Math.round(water)) || s.onWall(d, first, walls)) {
               continue;
            }

            List<DockWings.Wing> wings = DockWings.of(s, d, first, terrain);
            long ok = wings.stream().mapToLong(g -> g.slips().stream().filter(DockWings.Piece::ok).count() + g.slantSlips().stream().filter(DockWings.Slant::ok).count()).sum();
            if (ok > 0) {
               further = "; pushed on: " + ok + " open slips at push " + push;
               break;
            }
         }
      }

      return head + fit + further + "; pushes failing: water/face " + fails[0] + ", wall clearance " + fails[1] + " (clear " + DockSlips.clear(d, 63) + "), on a wall "
         + fails[2] + ", no open slip " + fails[3] + "; house depth " + s.house.depth + ", land rows " + land + depths;
   }
}
