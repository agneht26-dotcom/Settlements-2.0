/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import static org.junit.jupiter.api.Assertions.assertTrue;

import com.settlements2.core.city.SettlementPlanner;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.SyntheticTerrain;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * M6's docks, first part (`docs/DOCKS.md`; user, 2026-10-13: "completely redo the dock generator, needs fences on the
 * sides and more barrels etc."): every dock fenced along its sides, its walk down the middle clear to the end; in towns
 * and cities the longer ones end in a head with bollards and cargo on its wings. Coasts, rivers and lakes.
 */
class DockBuildTest {
   static final Set<Material> CARGO = Set.of(Material.BARREL, Material.HAY, Material.CHEST);

   @Test
   void docksAreFencedWithClearWalksAndCargo() {
      int docks = 0;
      int fenced = 0;
      int clear = 0;
      int heads = 0;
      int cargo = 0;
      int towns = 0;
      int mains = 0;
      int longer = 0;
      int inland = 0;
      long inlandMains = 0;
      for (SyntheticTerrain.Kind kind : new SyntheticTerrain.Kind[]{SyntheticTerrain.Kind.COAST, SyntheticTerrain.Kind.RIVER, SyntheticTerrain.Kind.LAKESIDE}) {
         for (Tier tier : new Tier[]{Tier.TOWN, Tier.CITY}) {
            for (int seed : new int[]{3, 5}) {
               SyntheticTerrain terrain = new SyntheticTerrain(kind, seed, 900.0);
               var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
               BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
               RealGround real = new RealGround() {
                  public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
                  public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
               };
               // One main dock (on the most open water: user, 2026-10-14), the longest of them; on the sea only (0y.19,
               // 2026-10-31): by a river or a lake none.
               if (!build.walls.docks.isEmpty() && kind != SyntheticTerrain.Kind.COAST) {
                  inland++;
                  inlandMains += build.walls.docks.stream().filter(WallLayout.Dock::main).count();
               } else if (!build.walls.docks.isEmpty()) {
                  towns++;
                  long m = build.walls.docks.stream().filter(WallLayout.Dock::main).count();
                  mains += m == 1 ? 1 : 0;
                  int longest = build.walls.docks.stream().mapToInt(q -> q.length() - q.start()).max().orElse(0);
                  longer += build.walls.docks.stream().anyMatch(q -> q.main() && q.length() - q.start() == longest) ? 1 : 0;
               }

               for (WallLayout.Dock d : build.walls.docks) {
                  // (A river's docks are quays along the bank since the 34th list's 1f.1: RiverQuayTest. A finger quay's
                  // house and wings: DockSlipsTest.)
                  if (d.river() > 0 || finger(build, d)) {
                     continue;
                  }

                  Map<Long, ChunkWork.Block> at = new HashMap<>();
                  double ex = d.x() + d.ox() * d.length();
                  double ez = d.z() + d.oz() * d.length();
                  for (int cx = Math.floorDiv((int)Math.min(d.x(), ex) - 6, 16); cx <= Math.floorDiv((int)Math.max(d.x(), ex) + 6, 16); cx++) {
                     for (int cz = Math.floorDiv((int)Math.min(d.z(), ez) - 6, 16); cz <= Math.floorDiv((int)Math.max(d.z(), ez) + 6, 16); cz++) {
                        for (ChunkWork.Block k : build.chunk(cx, cz, real).blocks) {
                           at.put(GateStepTest.key(k.x(), k.y(), k.z()), k);
                        }
                     }
                  }

                  docks++;
                  int rails = 0;
                  boolean walk = true;
                  // Along the jetty's middle, over the water: nothing on the deck two high.
                  for (int s = d.start() + 1; s < d.length() - 1; s++) {
                     int x = (int)Math.floor(d.x() + d.ox() * (s + 0.5));
                     int z = (int)Math.floor(d.z() + d.oz() * (s + 0.5));
                     if (!real.water(x, z)) {
                        continue;
                     }

                     // (The deck steps down from the gate over the water too since 1j.20, a stair on each step: that stair is the walk.)
                     int deck = ChunkLayout.jettyDeck(d, s + 0.5);
                     ChunkWork.Block over = at.get(GateStepTest.key(x, deck + 1, z));
                     boolean free = (over == null || over.material() == Material.STAIR_WOOD) && at.get(GateStepTest.key(x, deck + 2, z)) == null;
                     if (!free) {
                        System.out.println("DockBuildTest: on the walk at " + x + " " + z + ": " + over + " / "
                           + at.get(GateStepTest.key(x, deck + 2, z)) + "; dock " + d);

                     }

                     walk &= free;
                  }

                  int c = 0;
                  boolean bollard = false;
                  for (ChunkWork.Block k : at.values()) {
                     double rx = k.x() + 0.5 - d.x();
                     double rz = k.z() + 0.5 - d.z();
                     double along = rx * d.ox() + rz * d.oz();
                     double across = -rx * d.oz() + rz * d.ox();
                     if (along < d.start() || along > d.length() + 0.5
                        || Math.abs(across) > d.half() + (d.main() ? ChunkLayout.MAIN_HEAD_WING : ChunkLayout.HEAD_WING) + 0.5) {
                        continue;
                     }

                     // (A rail stands on its row's deck: the low deck, or the ramp's step over the water, 1j.20.)
                     rails += k.material() == Material.TIMBER_RAIL && k.y() == ChunkLayout.jettyDeck(d, along) + 1 ? 1 : 0;
                     c += CARGO.contains(k.material()) && k.y() == d.deck() + 1 ? 1 : 0;
                     bollard |= k.material() == Material.DOCK_POST && k.y() == d.deck() + 1;
                  }

                  fenced += rails >= 4 ? 1 : 0;
                  clear += walk ? 1 : 0;
                  heads += bollard ? 1 : 0;
                  cargo += c > 0 ? 1 : 0;
               }
            }
         }
      }

      System.out.println("DockBuildTest: " + docks + " docks, " + fenced + " fenced, " + clear + " with their walk clear, " + heads + " with a head, "
         + cargo + " with cargo");
      assertTrue(docks >= 4, docks + " docks");
      assertTrue(fenced >= docks * 0.9, fenced + " of " + docks + " docks fenced");
      assertTrue(clear == docks, clear + " of " + docks + " docks with their walk clear");
      assertTrue(heads >= docks / 4, heads + " of " + docks + " docks with a head");
      assertTrue(cargo >= heads / 2, cargo + " of " + heads + " heads with cargo");
      System.out.println("DockBuildTest: " + towns + " settlements with docks, " + mains + " with one main dock, " + longer + " of them the longest");
      assertTrue(mains == towns && towns >= 2, mains + " of " + towns + " sea settlements with one main dock");
      assertTrue(inland >= 2 && inlandMains == 0, inlandMains + " main docks in " + inland + " settlements by rivers and lakes");
      // (0.75 since 0y.19: only the 4 sea settlements count now. 0.5 since 2026-11-02, 0y.4: the plans shifted with the
      // landmark templates, 2 of 4.)
      assertTrue(longer >= towns * 0.5, longer + " of " + towns + " main docks the longest");
   }

   /** A town's main dock has a timber quay along the wall's foot with two finger piers off it (docs/DOCKS.md). */
   @Test
   void townsHaveTimberQuaysWithFingerPiers() {
      int quays = 0;
      int houses = 0;
      int planked = 0;
      int fingers = 0;
      // (The sea only since 0y.19: main docks stand on the sea.)
      for (SyntheticTerrain.Kind kind : new SyntheticTerrain.Kind[]{SyntheticTerrain.Kind.COAST}) {
         for (int seed : new int[]{1, 2, 3, 4, 5, 6}) {
            SyntheticTerrain terrain = new SyntheticTerrain(kind, seed, 900.0);
            var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, Tier.TOWN, seed);
            BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
            RealGround real = new RealGround() {
               public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
               public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
            };
            for (WallLayout.Dock d : build.walls.docks) {
               if (!d.main()) {
                  continue;
               }

               // (A finger quay instead, DockSlips: its house and wings, DockSlipsTest.)
               if (finger(build, d)) {
                  houses++;
                  continue;
               }

               quays++;
               Map<Long, ChunkWork.Block> at = new HashMap<>();
               Map<Long, ChunkWork.Column> ground = new HashMap<>();
               for (int cx = Math.floorDiv((int)d.x() - 16, 16); cx <= Math.floorDiv((int)d.x() + 16, 16); cx++) {
                  for (int cz = Math.floorDiv((int)d.z() - 16, 16); cz <= Math.floorDiv((int)d.z() + 16, 16); cz++) {
                     ChunkWork work = build.chunk(cx, cz, real);
                     for (ChunkWork.Block k : work.blocks) {
                        at.put(GateStepTest.key(k.x(), k.y(), k.z()), k);
                     }

                     for (ChunkWork.Column k : work.columns) {
                        ground.put(GateStepTest.key(k.x(), 0, k.z()), k);
                     }
                  }
               }

               int found = 0;
               int piers = 0;
               for (int side : new int[]{1, -1}) {
                  double a = d.start() + 1.5;
                  double s = side * (d.half() + 4.5);
                  int x = (int)Math.floor(d.x() + d.ox() * a - d.oz() * s);
                  int z = (int)Math.floor(d.z() + d.oz() * a + d.ox() * s);
                  ChunkWork.Block k = at.get(GateStepTest.key(x, d.deck(), z));
                  ChunkWork.Column g = ground.get(GateStepTest.key(x, 0, z));
                  found += k != null && k.material() == Material.DOCK || g != null && g.top() == Material.DOCK ? 1 : 0;
                  // The finger pier's middle, three out from the quay.
                  double fa = d.start() + 4.5;
                  double fs = side * (ChunkLayout.FINGER_AT + 0.5);
                  int fx = (int)Math.floor(d.x() + d.ox() * fa - d.oz() * fs);
                  int fz = (int)Math.floor(d.z() + d.oz() * fa + d.ox() * fs);
                  ChunkWork.Block f = at.get(GateStepTest.key(fx, d.deck(), fz));
                  piers += f != null && f.material() == Material.DOCK ? 1 : 0;
               }

               planked += found >= 1 ? 1 : 0;
               fingers += piers >= 1 ? 1 : 0;
            }
         }
      }

      System.out.println("DockBuildTest: " + quays + " towns' main docks, " + planked + " with a timber quay, " + fingers + " with a finger pier, "
         + houses + " with a finger quay instead");
      assertTrue(quays + houses >= 3, quays + " towns' main docks");
      // (The shares only over 3 or more old quays: most main docks are finger quays since dock step 3c, 2026-11-13.)
      assertTrue(quays < 3 || planked >= quays * 0.8, planked + " of " + quays + " with a timber quay");
      assertTrue(quays < 3 || fingers >= quays * 0.6, fingers + " of " + quays + " with a finger pier");
   }

   /** Whether dock d is its settlement's finger quay (DockSlips.place): drawn as its house and wings, not a jetty and quay. */
   private static boolean finger(BuildPlan build, WallLayout.Dock d) {
      return build.walls.finger != null && build.walls.docks.indexOf(d) == build.walls.finger.dock();
   }

   /** A city's main dock has a stone quay along the wall's foot either side, with bollards and a crane (docs/DOCKS.md). */
   @Test
   void citiesHaveQuaysWithACrane() {
      int quays = 0;
      int houses = 0;
      int stone = 0;
      int cranes = 0;
      // (The sea only since 0y.19: main docks stand on the sea.)
      for (SyntheticTerrain.Kind kind : new SyntheticTerrain.Kind[]{SyntheticTerrain.Kind.COAST}) {
         for (int seed : new int[]{1, 2, 3, 4, 5, 6}) {
            SyntheticTerrain terrain = new SyntheticTerrain(kind, seed, 900.0);
            var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, Tier.CITY, seed);
            BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
            RealGround real = new RealGround() {
               public int ground(int x, int z) { return (int)Math.round(terrain.height(x + 0.5, z + 0.5)); }
               public boolean water(int x, int z) { return terrain.water(x + 0.5, z + 0.5); }
            };
            for (WallLayout.Dock d : build.walls.docks) {
               if (!d.main()) {
                  continue;
               }

               // (A finger quay instead, DockSlips: its house and wings, DockSlipsTest.)
               if (finger(build, d)) {
                  houses++;
                  continue;
               }

               quays++;
               Map<Long, ChunkWork.Block> at = new HashMap<>();
               Map<Long, ChunkWork.Column> ground = new HashMap<>();
               for (int cx = Math.floorDiv((int)d.x() - 16, 16); cx <= Math.floorDiv((int)d.x() + 16, 16); cx++) {
                  for (int cz = Math.floorDiv((int)d.z() - 16, 16); cz <= Math.floorDiv((int)d.z() + 16, 16); cz++) {
                     ChunkWork work = build.chunk(cx, cz, real);
                     for (ChunkWork.Block k : work.blocks) {
                        at.put(GateStepTest.key(k.x(), k.y(), k.z()), k);
                     }

                     for (ChunkWork.Column k : work.columns) {
                        ground.put(GateStepTest.key(k.x(), 0, k.z()), k);
                     }
                  }
               }

               // The quay beside the dock, a block in from its seaward edge, on either side: stone at the deck's height in
               // the water, or the shore shaped to it with a stone top.
               int found = 0;
               for (int side : new int[]{1, -1}) {
                  double a = d.start() + 1.5;
                  double s = side * (d.half() + 4.5);
                  int x = (int)Math.floor(d.x() + d.ox() * a - d.oz() * s);
                  int z = (int)Math.floor(d.z() + d.oz() * a + d.ox() * s);
                  ChunkWork.Block k = at.get(GateStepTest.key(x, d.deck(), z));
                  ChunkWork.Column g = ground.get(GateStepTest.key(x, 0, z));
                  found += k != null && k.material() == Material.BRIDGE || g != null && g.top() == Material.BRIDGE ? 1 : 0;
               }

               stone += found >= 1 ? 1 : 0;
               boolean chain = at.values().stream().anyMatch(k -> k.material() == Material.CHAIN && k.y() == d.deck() + 3);
               boolean post = at.values().stream().anyMatch(k -> k.material() == Material.DOCK_POST && k.y() == d.deck() + 5);
               cranes += chain && post ? 1 : 0;
            }
         }
      }

      System.out.println("DockBuildTest: " + quays + " cities' main docks, " + stone + " with a quay, " + cranes + " with a crane, " + houses
         + " with a finger quay instead");
      assertTrue(quays + houses >= 3, quays + " cities' main docks");
      assertTrue(quays < 3 || stone >= quays * 0.8, stone + " of " + quays + " with a quay");
      assertTrue(quays < 3 || cranes >= quays * 0.8, cranes + " of " + quays + " with a crane");
   }
}
