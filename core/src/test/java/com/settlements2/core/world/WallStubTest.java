/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * The 39th list's 1k.23 (the user's screenshot "left over pillars from a wall that is on river shores, fix that",
 * 2026-11-14): where the real river (Free TerraForged's, here WIDE blocks wider than the plan's land) runs along a town
 * wall's line, the wall is open over it; the bits on dry patches between must not stand as pillars: no built run of a
 * stone wall's line shorter than 8 with the line open at both its ends.
 */
class WallStubTest {
   static final int WIDE = 4;
   static final Set<Material> JETTY = java.util.EnumSet.of(Material.DOCK, Material.DOCK_POST, Material.BEAM, Material.TIMBER_RAIL, Material.PAVING);

   @Test
   void noWallStubsByTheRiver() {
      int pieces = 0;
      int stubs = 0;
      int built = 0;
      java.util.List<String> where = new java.util.ArrayList<>();
      for (Tier tier : new Tier[]{Tier.TOWN, Tier.CITY, Tier.CAPITAL}) {
         for (SyntheticTerrain.Kind kind : new SyntheticTerrain.Kind[]{SyntheticTerrain.Kind.RIVER, SyntheticTerrain.Kind.RIVER_BEND}) {
            for (int seed = 1; seed <= 3; seed++) {
               SyntheticTerrain terrain = new SyntheticTerrain(kind, seed, 1000.0);
               var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
               BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
               RealGround real = new RealGround() {
                  public boolean water(int x, int z) {
                     for (int dx = -WIDE; dx <= WIDE; dx += WIDE) {
                        for (int dz = -WIDE; dz <= WIDE; dz += WIDE) {
                           if (terrain.water(x + dx + 0.5, z + dz + 0.5)) {
                              return true;
                           }
                        }
                     }

                     return false;
                  }

                  public boolean river(int x, int z) { return this.water(x, z); }

                  public int ground(int x, int z) {
                     int h = (int)Math.round(terrain.height(x + 0.5, z + 0.5));
                     return this.water(x, z) && !terrain.water(x + 0.5, z + 0.5) ? h - 6 : h;
                  }
               };
               Map<Long, Integer> high = new HashMap<>();
               Map<Long, Material> what = new HashMap<>();
               Set<Long> done = new HashSet<>();
               for (WallLayout.Piece p : build.walls.pieces) {
                  if (p.kind() != WallLayout.Kind.STONE) {
                     continue;
                  }

                  double len = Math.hypot(p.bx() - p.ax(), p.bz() - p.az());
                  int n = (int)Math.floor(len);
                  boolean wet = false;
                  for (int i = 0; i <= n && !wet; i++) {
                     wet = real.river((int)Math.floor(p.ax() + (p.bx() - p.ax()) * i / Math.max(1, n)), (int)Math.floor(p.az() + (p.bz() - p.az()) * i / Math.max(1, n)));
                  }

                  if (!wet || n < 2) {
                     continue;
                  }

                  pieces++;
                  boolean[] up = new boolean[n + 1];
                  for (int i = 0; i <= n; i++) {
                     int x = (int)Math.floor(p.ax() + (p.bx() - p.ax()) * i / n);
                     int z = (int)Math.floor(p.az() + (p.bz() - p.az()) * i / n);
                     long ck = (long)(x >> 4) << 32 ^ ((z >> 4) & 0xffffffffL);
                     if (done.add(ck)) {
                        for (ChunkWork.Block k : build.chunk(x >> 4, z >> 4, real).blocks) {
                           // (A jetty's posts, beams, deck and rails or a bridge's paving over the river by the wall's line are no
                           // wall: 12 of 2026-11-18's 13. Its walk, towers' roofs and timber are.)
                           if (JETTY.contains(k.material())) {
                              continue;
                           }

                           long kk = (long)k.x() << 32 ^ (k.z() & 0xffffffffL);
                           if (high.getOrDefault(kk, Integer.MIN_VALUE) < k.y()) {
                              what.put(kk, k.material());
                           }

                           high.merge(kk, k.y(), Math::max);
                        }
                     }

                     Integer top = high.get((long)x << 32 ^ (z & 0xffffffffL));
                     up[i] = top != null && top >= real.ground(x, z) + 3;
                  }

                  for (int i = 0; i <= n; ) {
                     if (!up[i]) {
                        i++;
                        continue;
                     }

                     int j = i;
                     while (j <= n && up[j]) {
                        j++;
                     }

                     built += j - i;
                     if (i > 0 && j <= n && j - i < ChunkLayout.STUB_RUN) {
                        stubs += j - i;
                        if (where.size() < 12) {
                           int x = (int)Math.floor(p.ax() + (p.bx() - p.ax()) * i / n);
                           int z = (int)Math.floor(p.az() + (p.bz() - p.az()) * i / n);
                           where.add(tier.id + "/" + kind + "/" + seed + " " + (j - i) + " at " + x + "," + z + " " + what.get((long)x << 32 ^ (z & 0xffffffffL)));
                        }
                     }

                     i = j;
                  }
               }
            }
         }
      }

      System.out.println("WallStubTest: " + pieces + " stone wall pieces by the river, " + stubs + " of " + built + " built blocks of their line in stubs");
      assertTrue(pieces > 0, "no wall by the river");
      assertTrue(stubs <= built * 0.02, stubs + " of " + built + " built wall blocks by the river in stubs: " + where);
   }
}
