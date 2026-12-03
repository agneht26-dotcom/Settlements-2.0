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
import org.junit.jupiter.api.Test;

/**
 * The castles (the user's picks of 2026-10-18, CK-1 to CK-7): every castle ward gets ranges along its walls with a great
 * hall, a kitchen, a lord's chamber, a chapel, stables, a smithy, barracks and stores, each room with its door onto the
 * court; a keep or a Bergfried in the court; a well; nothing built on the wall's walk.
 */
class CastleBuildTest {
   /**
    * Step F (the user's picks of 2026-10-20, docs/picks/castle-f.json): a cleared ward's garrison along its walls,
    * lean-to, stone below and timber above: its rooms by kind, their doors and name boards, nothing on the walk or on
    * the castle building, no glass beside a door.
    */
   /**
    * Each horse walled into its own stall (the user, 2026-10-20: "there should be some fences or something between horses
    * separating them"; "each horse's stall walled off completely"): from each horse's block, walking the stable's floor
    * (under its loft, two blocks of room, every block but a lantern or a carpet in the way, the gates shut), how many
    * reach a block beside another horse.
    */
   static int horsesMeeting(BuildPlan build, int c, Castles castle, int r) {
      Map<Long, Material> at = new HashMap<>();
      for (ChunkWork.Block b : build.castleBlocks(c, r)) {
         at.put(CastleShellTest.key(b.x(), b.y(), b.z()), b.material());
      }

      int y = castle.base + 1;
      java.util.List<int[]> horses = new java.util.ArrayList<>();
      for (ChunkWork.Thing t : castle.roomThings(r)) {
         if (t.kind() == ChunkWork.Thing.ANIMAL && t.item() == ChunkWork.Thing.HORSE) {
            horses.add(new int[]{t.x(), t.z()});
         }
      }

      java.util.function.BiPredicate<Integer, Integer> open = (x, z) -> {
         if (at.get(CastleShellTest.key(x, castle.base + 4, z)) != Material.HOUSE_FLOOR) {
            return false;
         }

         for (int k = y; k <= y + 1; k++) {
            Material m = at.get(CastleShellTest.key(x, k, z));
            if (m != null && m != Material.LANTERN_HANGING && m != Material.CARPET && m != Material.AIR) {
               return false;
            }
         }

         return true;
      };
      int meeting = 0;
      for (int[] h : horses) {
         java.util.Set<Long> seen = new java.util.HashSet<>();
         java.util.ArrayDeque<int[]> todo = new java.util.ArrayDeque<>();
         todo.add(h);
         seen.add(CastleShellTest.key(h[0], 0, h[1]));
         boolean met = false;
         while (!todo.isEmpty() && !met) {
            int[] p = todo.poll();
            for (int[] o : horses) {
               met |= o != h && Math.abs(o[0] - p[0]) + Math.abs(o[1] - p[1]) <= 1;
            }

            for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
               int qx = p[0] + d[0];
               int qz = p[1] + d[1];
               if (seen.size() < 4000 && open.test(qx, qz) && seen.add(CastleShellTest.key(qx, 0, qz))) {
                  todo.add(new int[]{qx, qz});
               }
            }
         }

         meeting += met ? 1 : 0;
      }

      return meeting;
   }

   static void garrison(BuildPlan build, int c, Castles castle, Map<String, Integer> n) {
      java.util.Set<Integer> kinds = new java.util.HashSet<>();
      for (int r = 0; r < castle.rooms.size(); r++) {
         kinds.add(castle.rooms.get(r).kind());
         n.merge("g " + Castles.ROOM_NAMES[castle.rooms.get(r).kind()], 1, Integer::sum);
         n.merge("g rooms", 1, Integer::sum);
         Map<Long, Material> at = new HashMap<>();
         int doors = 0;
         for (ChunkWork.Block b : build.castleBlocks(c, r)) {
            at.put(CastleShellTest.key(b.x(), b.y(), b.z()), b.material());
            doors += b.material() == Material.DOOR_LOWER ? 1 : 0;
            n.merge("g " + b.material().name(), 1, Integer::sum);
            if (b.y() >= castle.walk && castle.edge(b.x() + 0.5, b.z() + 0.5) < castle.half - 0.5) {
               n.merge("g on the walk", 1, Integer::sum);
            }

            if (castle.building != null && Shapes.inside(java.util.Arrays.asList(castle.building.outer), b.x() + 0.5, b.z() + 0.5)) {
               n.merge("g on the building", 1, Integer::sum);
            }
         }

         for (Map.Entry<Long, Material> e : at.entrySet()) {
            if (e.getValue() != Material.DOOR_LOWER && e.getValue() != Material.DOOR_UPPER) {
               continue;
            }

            long k = e.getKey();
            int x = (int)(k >> 40);
            int y = (int)((k >> 20) & 0xFFFFF);
            int z = (int)(k & 0xFFFFF);
            y = y >= 1 << 19 ? y - (1 << 20) : y;
            z = z >= 1 << 19 ? z - (1 << 20) : z;
            for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
               if (at.get(CastleShellTest.key(x + d[0], y, z + d[1])) == Material.WINDOW) {
                  n.merge("g glass beside a door", 1, Integer::sum);
               }
            }
         }

         // (A capital's gate lodge, PN-5: its door and two balcony doors on its upper floor, each before a railed deck.)
         if (castle.rooms.get(r).kind() == Castles.LODGE) {
            int high = 0;
            int rails = 0;
            for (Map.Entry<Long, Material> e : at.entrySet()) {
               int y = (int)((e.getKey() >> 20) & 0xFFFFF);
               y = y >= 1 << 19 ? y - (1 << 20) : y;
               high += e.getValue() == Material.DOOR_LOWER && y == castle.base + Castles.STOREY + 1 ? 1 : 0;
               rails += e.getValue() == Material.FIELD_FENCE && y == castle.base + Castles.STOREY + 1 ? 1 : 0;
            }

            n.merge(high == 2 && rails >= 2 * 7 && doors == 3 ? "g lodges with two balconies" : "g lodges short of balconies", 1, Integer::sum);
            doors = 1;
         }

         n.merge(doors == 1 ? "g rooms with a door" : "g rooms without a door", 1, Integer::sum);
         // (Step F2: the armour stands and frames of the barracks, the armoury and the guardrooms.)
         int stands = 0;
         int frames = 0;
         for (ChunkWork.Thing t : castle.roomThings(r)) {
            stands += t.kind() == ChunkWork.Thing.STAND ? 1 : 0;
            frames += t.kind() == ChunkWork.Thing.FRAME ? 1 : 0;
         }

         int kind = castle.rooms.get(r).kind();
         // (Step F4: a smithy's forge and anvil, the stores' stacks.)
         if (kind == Castles.SMITHY || kind == Castles.STORE) {
            boolean forge = false;
            boolean anvil = false;
            int stacked = 0;
            Map<Long, Material> mine = new HashMap<>();
            for (ChunkWork.Block b : build.castleBlocks(c, r)) {
               mine.put(CastleShellTest.key(b.x(), b.y(), b.z()), b.material());
               forge |= b.material() == Material.FIRE_BASKET;
               anvil |= b.material() == Material.ANVIL;
            }

            for (ChunkWork.Block b : build.castleBlocks(c, r)) {
               stacked += (b.material() == Material.BARREL || b.material() == Material.HAY) && b.y() == castle.base + 2
                  && mine.get(CastleShellTest.key(b.x(), b.y() - 1, b.z())) == b.material() ? 1 : 0;
            }

            if (kind == Castles.SMITHY) {
               n.merge(forge && anvil ? "g smithies with a forge" : "g smithies without a forge", 1, Integer::sum);
            } else {
               n.merge(stacked > 0 ? "g stores stacked" : "g stores not stacked", 1, Integer::sum);
            }
         }

         // (Step F3: a stables' horses in their stalls.)
         if (kind == Castles.STABLES) {
            int horses = 0;
            for (ChunkWork.Thing t : castle.roomThings(r)) {
               horses += t.kind() == ChunkWork.Thing.ANIMAL && t.item() == ChunkWork.Thing.HORSE ? 1 : 0;
            }

            n.merge("g horses", horses, Integer::sum);
            n.merge(horses > 0 ? "g stables with horses" : "g stables without horses", 1, Integer::sum);
            n.merge("g horses reaching another", horsesMeeting(build, c, castle, r), Integer::sum);
         }

         if (kind == Castles.ARMOURY || kind == Castles.BARRACKS || kind == Castles.GUARDROOM) {
            n.merge("g stands", stands, Integer::sum);
            n.merge("g frames", frames, Integer::sum);
            n.merge(stands > 0 ? "g armed rooms with a stand" : "g armed rooms without a stand", 1, Integer::sum);
         }
      }

      n.merge("g boards", castle.boards.size(), Integer::sum);
      if (castle.rooms.size() >= 3) {
         n.merge("g wards with three rooms or more", 1, Integer::sum);
         if (kinds.contains(Castles.BARRACKS) && kinds.contains(Castles.ARMOURY) && kinds.contains(Castles.STABLES)) {
            n.merge("g wards with the core three", 1, Integer::sum);
         }
      }
   }

   static Map<String, Integer> garrisonOnly(Map<String, Integer> n) {
      Map<String, Integer> g = new HashMap<>();
      for (Map.Entry<String, Integer> e : n.entrySet()) {
         if (e.getKey().startsWith("g ") && (e.getKey().equals(e.getKey().toLowerCase()) || e.getKey().contains("HOUSE") || e.getKey().contains("WINDOW")
            || e.getKey().contains("DOOR_LOWER"))) {
            g.put(e.getKey(), e.getValue());
         }
      }

      return g;
   }

   @Test
   void castlesAlongTheirWalls() {
      Map<String, Integer> n = new HashMap<>();
      SyntheticTerrain.Kind[] kinds = {SyntheticTerrain.Kind.PLAINS, SyntheticTerrain.Kind.HILLS, SyntheticTerrain.Kind.RIVER, SyntheticTerrain.Kind.COAST};
      StringBuilder keeps = new StringBuilder();
      for (Tier tier : new Tier[]{Tier.TOWN, Tier.CITY, Tier.CAPITAL}) {
         for (int seed = 1; seed <= 4; seed++) {
            SyntheticTerrain terrain = new SyntheticTerrain(kinds[seed - 1], seed, 1000.0);
            var settled = SettlementPlanner.builtIn().plan(terrain, 0, 0, tier, seed);
            BuildPlan build = BuildPlan.of(settled.blocks(), settled.land());
            // No animals of the commons inside a castle's walls or on its green (0x.14); the castle's middle is its land.
            for (Commons.Piece pc : build.commons()) {
               if ((pc.kind() == Commons.SHEEP || pc.kind() == Commons.COW || pc.kind() == Commons.CHICKEN) && build.castleLand(pc.x(), pc.z())) {
                  n.merge("animals on castle land", 1, Integer::sum);
               }
            }

            for (Castles castle : build.castles()) {
               double[] mid = Shapes.centre(castle.line);
               n.merge(build.castleLand((int)Math.floor(mid[0]), (int)Math.floor(mid[1])) ? "castle middles on castle land" : "castle middles off it", 1,
                  Integer::sum);
            }

            for (int c = 0; c < build.castles().size(); c++) {
               Castles castle = build.castles().get(c);
               // (Every castle ward cleared: nothing old left, the user's word of 2026-10-19, but its gate's dressing.)
               if (Castles.CLEARED) {
                  n.merge("cleared wards", 1, Integer::sum);
                  n.merge("old pieces in cleared wards", (castle.keep == null ? 0 : 1) + (castle.palace == null ? 0 : 1)
                     + (castle.tiltyard == null ? 0 : 1) + (castle.well == null ? 0 : 1), Integer::sum);
                  n.merge("gate dressing", build.castleBlocks(c, Castles.GATE_BLOCKS).size(), Integer::sum);
                  garrison(build, c, castle, n);
                  n.merge("capitals", castle.capital && castle.building != null ? 1 : 0, Integer::sum);
                  long lodges = castle.rooms.stream().filter(o -> o.kind() == Castles.LODGE).count();
                  n.merge("capitals with lodges", castle.capital && lodges >= 2 ? 1 : 0, Integer::sum);
                  System.out.println("CastleBuildTest ward: " + tier + " seed " + seed + ": " + castle.rooms.size() + " garrison rooms (" + lodges + " lodges), building "
                     + (castle.building != null) + ", sides " + castle.sides.size());
                  continue;
               }

               // (A concentric castle's outer ward, CASTLES.md stage 2: garrison and service, no hall or keep; its inner
               // ward counts as the castle.)
               n.merge(castle.outerWard ? "outer wards" : "castles", 1, Integer::sum);
               if (castle.outerWard) {
                  n.merge("outer ward halls and keeps", (castle.keep != null ? 1 : 0) + (int)castle.rooms.stream().filter(rm -> rm.kind() == Castles.HALL).count(),
                     Integer::sum);
               }
               n.merge("rooms", castle.rooms.size(), Integer::sum);
               for (int r = 0; r < castle.rooms.size(); r++) {
                  n.merge(Castles.ROOM_NAMES[castle.rooms.get(r).kind()], 1, Integer::sum);
                  int doors = 0;
                  for (ChunkWork.Block b : build.castleBlocks(c, r)) {
                     doors += b.material() == Material.DOOR_LOWER ? 1 : 0;
                     n.merge(b.material().name(), 1, Integer::sum);
                     // (Nothing on the wall's walk: no block of a room over the walk inside the wall's thickness.)
                     if (b.y() >= castle.walk && castle.edge(b.x() + 0.5, b.z() + 0.5) < castle.half - 0.5) {
                        n.merge("on the walk", 1, Integer::sum);
                     }
                  }

                  n.merge(doors == 1 ? "rooms with a door" : "rooms without a door", 1, Integer::sum);
               }

               if (castle.keep != null) {
                  keeps.append(" ").append(new String[]{"square", "round", "bergfried"}[castle.keep.kind()]).append(castle.keep.half());
                  n.merge("keeps", 1, Integer::sum);
                  int doors = 0;
                  for (ChunkWork.Block b : build.castleBlocks(c, Castles.KEEP_BLOCKS)) {
                     doors += b.material() == Material.DOOR_LOWER ? 1 : 0;
                     n.merge("keep " + b.material().name(), 1, Integer::sum);
                  }

                  n.merge(doors >= 1 ? "keeps with a door" : "keeps without a door", 1, Integer::sum);
               }

               n.merge("wells", castle.well == null ? 0 : 1, Integer::sum);
               n.merge("palaces", castle.palace == null ? 0 : 1, Integer::sum);
               n.merge("tiltyards", castle.tiltyard == null ? 0 : 1, Integer::sum);
               n.merge("gate dressing", build.castleBlocks(c, Castles.GATE_BLOCKS).size(), Integer::sum);
            }
         }
      }

      System.out.println("CastleBuildTest: " + n.get("castles") + " castles, " + n.get("rooms") + " rooms (halls " + n.get("hall") + ", kitchens " + n.get("kitchen")
         + ", lords " + n.get("lord") + ", chapels " + n.get("chapel") + ", stables " + n.get("stables") + ", smithies " + n.get("smithy") + ", barracks "
         + n.get("barracks") + ", stores " + n.get("store") + "); with a door " + n.get("rooms with a door") + ", without " + n.get("rooms without a door")
         + "; keeps " + n.get("keeps") + " (" + keeps + "), with a door " + n.get("keeps with a door") + "; wells " + n.get("wells") + "; beds " + n.get("BED_HEAD")
         + ", banners " + n.get("WALL_BANNER") + ", tables " + n.get("TABLE") + ", windows " + n.get("WINDOW") + "; on the walk " + n.get("on the walk")
         + "; keep slits " + n.get("keep WINDOW") + ", keep ladders " + n.get("keep LADDER") + "; palaces " + n.get("palaces") + ", tiltyards " + n.get("tiltyards")
         + ", gate dressing blocks " + n.get("gate dressing"));
      System.out.println("CastleBuildTest: cleared wards " + n.get("cleared wards") + ", old pieces in them " + n.get("old pieces in cleared wards"));
      // (Since 2026-10-19 a city's or capital's castle is one big building, CastleBuilding: its ward cleared of the old
      // keep, ranges, palace, tiltyard and well. The old castle stays in the towns' castle wards until the fortified
      // manors, CA-1.)
      System.out.println("CastleBuildTest: garrison " + new java.util.TreeMap<>(garrisonOnly(n)));
      assertTrue(n.getOrDefault("cleared wards", 0) >= 8, "the castle wards " + n.get("cleared wards"));
      assertTrue(n.getOrDefault("g wards with the core three", 0) == n.getOrDefault("g wards with three rooms or more", 0) && n.getOrDefault("g wards with three rooms or more", 0) >= 6,
         "barracks, an armoury and stables in every ward with room: " + garrisonOnly(n));
      assertTrue(n.getOrDefault("g rooms without a door", 0) <= n.getOrDefault("g rooms", 0) / 20, "the garrison's doors: " + garrisonOnly(n));
      // (Every capital's two gate lodges, each with its two balconies: the user's PN-5.)
      // (Where the bailey before the gate has room for them: "where a capital's gatehouse is tall and big enough".)
      assertTrue(n.getOrDefault("g lodges short of balconies", 0) == 0 && n.getOrDefault("capitals with lodges", 0) * 4 >= n.getOrDefault("capitals", 0) * 3
         && n.getOrDefault("capitals", 0) > 0, "the capitals' gate lodges: " + garrisonOnly(n) + " capitals " + n.get("capitals") + ", with lodges "
         + n.get("capitals with lodges"));
      assertTrue(n.getOrDefault("g boards", 0) >= n.getOrDefault("g rooms", 0) - n.getOrDefault("g rooms without a door", 0), "a name board over each door");
      assertTrue(n.getOrDefault("g on the walk", 0) == 0 && n.getOrDefault("g on the building", 0) == 0 && n.getOrDefault("g glass beside a door", 0) == 0,
         "nothing on the walk or the castle building, no glass beside a door: " + garrisonOnly(n));
      assertTrue(n.getOrDefault("g HOUSE_UPPER", 0) > 0 && n.getOrDefault("g HOUSE_POST", 0) > 0, "timber over the stone storey");
      assertTrue(n.getOrDefault("g armed rooms without a stand", 0) <= n.getOrDefault("g armed rooms with a stand", 0) / 10 && n.getOrDefault("g frames", 0) > 0,
         "armour stands and arms in the barracks, armouries and guardrooms: " + garrisonOnly(n));
      assertTrue(n.getOrDefault("g smithies without a forge", 0) <= n.getOrDefault("g smithies with a forge", 0) / 10
         && n.getOrDefault("g stores not stacked", 0) <= n.getOrDefault("g stores stacked", 0) / 10, "the smithies' forges, the stores' stacks: " + garrisonOnly(n));
      assertTrue(n.getOrDefault("g horses reaching another", 0) == 0, "each horse walled into its own stall: " + n.get("g horses reaching another") + " of "
         + n.get("g horses") + " reach another");
      assertTrue(n.getOrDefault("g stables without horses", 0) <= n.getOrDefault("g stables with horses", 0) / 10 && n.getOrDefault("g BALCONY_GATE", 0) > 0
         && n.getOrDefault("g LADDER", 0) > 0, "horses in the stables' stalls behind their gates, a ladder to the loft: " + garrisonOnly(n));
      assertTrue(n.getOrDefault("old pieces in cleared wards", 0) == 0, "old pieces left in the cleared wards");
      assertTrue(n.getOrDefault("animals on castle land", 0) == 0 && n.getOrDefault("castle middles off it", 0) == 0
         && n.getOrDefault("castle middles on castle land", 0) >= 8, "no animals inside a castle's walls or on its green (0x.14): " + n.get("animals on castle land")
         + " beasts there, castle middles on its land " + n.get("castle middles on castle land") + ", off it " + n.get("castle middles off it"));
      int castles = n.getOrDefault("castles", 0);
      // (No concentric inner ring since 2026-10-19, the user's correction: the castle is one big building inside the walls.)
      assertTrue(n.getOrDefault("outer wards", 0) == 0, "no inner ring");
      assertTrue(n.getOrDefault("hall", 0) >= castles - 1, "a great hall in every castle");
      assertTrue(n.getOrDefault("kitchen", 0) >= Math.min(castles, 1) && n.getOrDefault("barracks", 0) >= Math.min(castles, 1), "the bailey's rooms");
      assertTrue(n.getOrDefault("rooms without a door", 0) <= n.getOrDefault("rooms", 0) / 20, "every room with its door onto the court");
      assertTrue(n.getOrDefault("keeps", 0) >= n.getOrDefault("castles", 0) - 1 && n.getOrDefault("keeps without a door", 0) == 0, "a keep with its door");
      assertTrue(n.getOrDefault("on the walk", 0) == 0, "nothing built on the walls' walk");
      // (No palace in a capital's ward since 2026-10-19: the throne hall is in its castle's main range, CASTLES.md §0.)
      assertTrue(n.getOrDefault("gate dressing", 0) >= 40, "the castles' gates dressed");
   }
}
