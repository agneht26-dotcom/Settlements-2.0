/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import com.settlements2.core.Fast;
import com.settlements2.core.city.CampPlanner;
import com.settlements2.core.city.CityPlan;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * The pillagers' camps' pieces (M8, docs/PILLAGERS.md; see {@link com.settlements2.core.city.CampPlanner}): A-frame tents
 * of dark wool (P-2) with spruce poles at their open ends, the leader's with a chest of loot by the camp's tier (the
 * user: "Our own by tier"); the fire with logs round it to sit on; the lookout, a plank platform on log posts with a
 * fence round it and a ladder up its middle post. Empty of pillagers until M9 (the user: "Empty until M9").
 */
public final class Camps {
   static final Set<String> USES = Set.of("tent", "campfire", "lookout", "tower", "ger", "shack", "stash", "hull", "stilts", "careen",
      "rumtavern", "store", "battery", "gallows", "captain", "crowsnest");
   /** The outposts' tower (P-4): vanilla's watchtower. */
   static final String WATCHTOWER = "minecraft:pillager_outpost/watchtower";
   /** The lookout's platform stands this high over the ground. */
   static final int LOOKOUT_HIGH = 5;
   /** The tents' cloth: dark grey, black, brown (dyes' numbers), by the tent's place. */
   static final int[] CLOTH = {7, 15, 12, 7};

   private Camps() {
   }

   /** The loot's tier of a camp of this settlement tier (0 a scout camp; more for the bigger ones), or -1: none. */
   public static int loot(String tier) {
      return switch (tier) {
         case "scout_camp" -> 0;
         case "outpost" -> 1;
         case "war_camp" -> 2;
         case "fortress" -> 3;
         case "citadel" -> 4;
         case "hideout" -> 1;
         case "cove" -> 1;
         default -> -1;
      };
   }

   /** Whether a plot is a camp's piece. */
   public static boolean builds(CityPlan.Plot plot) {
      return "camp".equals(plot.ward()) && USES.contains(plot.use()) && plot.footprint() != null;
   }

   /** A camp piece's blocks in the chunk (x0, z0: its corner), on its plot's ground at `base`. `tier`: the camp's loot. */
   static void blocks(CityPlan.Plot plot, int base, int tier, int x0, int z0, List<ChunkWork.Block> out, List<ChunkWork.Template> templates,
      boolean leader, List<ChunkWork.TreasureMap> maps, int[] stash) {
      double[] box = Shapes.box(plot.footprint());
      int minX = (int)Math.floor(box[0]);
      int minZ = (int)Math.floor(box[1]);
      int maxX = (int)Math.ceil(box[2]) - 1;
      int maxZ = (int)Math.ceil(box[3]) - 1;
      switch (plot.use()) {
         case "campfire" -> {
            put(out, x0, z0, minX, base + 1, minZ, Material.FIRE_BASKET, -1);
            // The logs to sit on, a block out past the fire's ring each way, lying round it.
            put(out, x0, z0, minX + 2, base + 1, minZ, Material.LOG_STACK, 2);
            put(out, x0, z0, minX - 2, base + 1, minZ, Material.LOG_STACK, 2);
            put(out, x0, z0, minX, base + 1, minZ + 2, Material.LOG_STACK, 1);
            put(out, x0, z0, minX, base + 1, minZ - 2, Material.LOG_STACK, 1);
         }
         case "lookout" -> lookout(minX, minZ, maxX, maxZ, base, x0, z0, out);
         case "tower" -> {
            // The vanilla watchtower (P-4), turned by its place, set on the levelled ground; the part in this chunk.
            if (maxX >= x0 && minX <= x0 + 15 && maxZ >= z0 && minZ <= z0 + 15) {
               templates.add(new ChunkWork.Template(WATCHTOWER, minX, base + 1, minZ, Math.floorMod(minX * 7 + minZ * 13, 4), maxX - minX + 1));
            }
         }
         case "ger" -> ger(minX, minZ, maxX, maxZ, base, tier, x0, z0, out, leader);
         case "shack" -> shack(plot, minX, minZ, maxX, maxZ, base, tier, x0, z0, out, leader, maps, stash);
         case "stash" -> stash(minX, minZ, base, tier, x0, z0, out);
         case "hull" -> hull(plot, minX, minZ, maxX, maxZ, base, tier, x0, z0, out, leader, maps, stash);
         case "stilts" -> stilts(plot, minX, minZ, maxX, maxZ, base, x0, z0, out);
         case "careen" -> careen(plot, minX, minZ, maxX, maxZ, base, x0, z0, out);
         case "rumtavern" -> rumTavern(plot, minX, minZ, maxX, maxZ, base, x0, z0, out);
         case "store" -> store(plot, minX, minZ, maxX, maxZ, base, x0, z0, out);
         case "battery" -> battery(plot, minX, minZ, maxX, maxZ, base, x0, z0, out);
         case "gallows" -> gallows(plot, minX, minZ, maxX, maxZ, base, x0, z0, out);
         case "captain" -> captain(plot, minX, minZ, maxX, maxZ, base, tier, x0, z0, out, leader, maps, stash);
         case "crowsnest" -> {
            lookout(minX, minZ, maxX, maxZ, base, x0, z0, out);
            // (A bell to raise the cove, PC-6.)
            put(out, x0, z0, minX + 1, base + LOOKOUT_HIGH + 1, minZ + 1, Material.BELL, 0);
         }
         default -> tent(plot, minX, minZ, maxX, maxZ, base, tier, x0, z0, out, leader, maps, stash);
      }
   }

   /**
    * An A-frame tent (P-2): across its ridge the cloth steps up two blocks a block in to the ridge (0y.30, the user:
    * "bigger and taller, with sharper roof"), seven over the ground in the middle of seven; its open end toward the fire with a pole either side of the way in, its back closed; the
    * leader's tent with a chest at the back (a bandits' chief's with the map to their buried stash, `target`, in it).
    */
   private static void tent(CityPlan.Plot plot, int minX, int minZ, int maxX, int maxZ, int base, int tier, int x0, int z0, List<ChunkWork.Block> out,
      boolean leader, List<ChunkWork.TreasureMap> maps, int[] target) {
      tent(plot, minX, minZ, maxX, maxZ, base, tier, x0, z0, out, leader, maps, target, CLOTH);
   }

   /** tent(), its cloth's colour one of `cloth` by its place. */
   private static void tent(CityPlan.Plot plot, int minX, int minZ, int maxX, int maxZ, int base, int tier, int x0, int z0, List<ChunkWork.Block> out,
      boolean leader, List<ChunkWork.TreasureMap> maps, int[] target, int[] cloth) {
      List<double[]> front = plot.front();
      // The ridge runs along x when the open end is an x side (its two points share x).
      boolean alongX = front != null && front.size() >= 2 && Math.abs(front.get(0)[0] - front.get(1)[0]) < 1e-6;
      boolean openLow = front != null && (alongX ? front.get(0)[0] <= minX + 0.5 : front.get(0)[1] <= minZ + 0.5);
      int across0 = alongX ? minZ : minX;
      int across1 = alongX ? maxZ : maxX;
      int along0 = alongX ? minX : minZ;
      int along1 = alongX ? maxX : maxZ;
      int width = across1 - across0 + 1;
      int mid = across0 + width / 2;
      int colour = cloth[Math.floorMod(minX * 7 + minZ * 13, cloth.length)];
      for (int b = along0; b <= along1; b++) {
         boolean open = openLow ? b == along0 : b == along1;
         boolean back = openLow ? b == along1 : b == along0;
         for (int a = across0; a <= across1; a++) {
            int x = alongX ? b : a;
            int z = alongX ? a : b;
            int up = 2 * Math.min(a - across0, across1 - a) + 1;
            put(out, x0, z0, x, base + up, z, Material.TENT_CLOTH, colour);
            if (up > 1) {
               // (Two high a step, so the steep side shows no gaps.)
               put(out, x0, z0, x, base + up - 1, z, Material.TENT_CLOTH, colour);
            }

            if (back) {
               // The back closed under the cloth.
               for (int k = 1; k < up - 1; k++) {
                  put(out, x0, z0, x, base + k, z, Material.TENT_CLOTH, colour);
               }
            } else if (open && up == 3) {
               // A pole either side of the way in.
               put(out, x0, z0, x, base + 1, z, Material.TENT_POLE, -1);
            }
         }
      }

      if (leader) {
         int b = openLow ? along1 - 1 : along0 + 1;
         int a = mid - 1;
         int facing = alongX ? (openLow ? 3 : 1) : (openLow ? 0 : 2);
         put(out, x0, z0, alongX ? b : a, base + 1, alongX ? a : b, Material.LOOT_CHEST, facing | tier << 2);
         int cx = alongX ? b : a;
         int cz = alongX ? a : b;
         if (target != null && maps != null && cx >= x0 && cx <= x0 + 15 && cz >= z0 && cz <= z0 + 15) {
            maps.add(new ChunkWork.TreasureMap(cx, base + 1, cz, target[0], target[1], "bandits"));
         }
      }

      // Its stores (the 29th list's 1a.42, "put some barrels a couldren and chests inside tents"): under the low cloth at
      // the back, a barrel in one corner with a cauldron before it, a chest in the other facing in (the leader's chest
      // stays by the middle).
      int in = openLow ? along1 - 1 : along0 + 1;
      int lo = across0 + 1;
      int hi = across1 - 1;
      if (hi > lo + 1 && along1 - along0 >= 3) {
         if (!leader || lo != mid - 1) {
            put(out, x0, z0, alongX ? in : lo, base + 1, alongX ? lo : in, Material.BARREL, -1);
            int before = in + (openLow ? -1 : 1);
            put(out, x0, z0, alongX ? before : lo, base + 1, alongX ? lo : before, Material.WORKSTATION, Material.station(7, -1));
         }

         put(out, x0, z0, alongX ? in : hi, base + 1, alongX ? hi : in, Material.CHEST, alongX ? 0 : 3);
         // A bed down its middle under the ridge, its head at the back, in the cloth's colour (the 39th list's 1k.6, "beds
         // in pillager tents", and 1k.32, "put some beds inside those road side camp tents", the user 2026-11-14).
         int foot = in + (openLow ? -1 : 1);
         int head = alongX ? (openLow ? 1 : 3) : (openLow ? 2 : 0);
         put(out, x0, z0, alongX ? in : mid, base + 1, alongX ? mid : in, Material.BED_HEAD, head | colour << 2);
         put(out, x0, z0, alongX ? foot : mid, base + 1, alongX ? mid : foot, Material.BED_FOOT, head | colour << 2);
      }
   }

   /** A travellers' camp's tents' cloth (dyes' numbers): white, light grey, brown, each tent its own, by the camp's place. */
   static final int[] TRAVELLERS_CLOTH = {0, 8, 12};
   /** A travellers' camp's size: along the road, back from it. */
   public static final int CAMP_ALONG = 21;
   public static final int CAMP_DEEP = 17;

   /**
    * A travellers' camp by a road (Roads step 9; the user's pick of 2026-11-11, "reuse tents from pillager structures with
    * a few chests and barrels and a cumpfire too"): three of the pillagers' A-frame tents (tent: a barrel, a cauldron and a
    * chest inside each; no leader's loot) in pale cloth, their open ends to a campfire with its log seats; by the road side
    * two barrels and a chest, and hay for the horses. Laid in the camp's own frame: a along the road, b away from it, the
    * road on its `way` side (0 north, 1 east, 2 south, 3 west), its road-side corner (a 0, b 0) at x, z, on the ground at
    * `base`. Only the blocks in the chunk whose first block is x0, z0.
    */
   public static List<ChunkWork.Block> travellers(int x, int z, int way, int base, int x0, int z0) {
      int[] away = {way == 1 ? -1 : way == 3 ? 1 : 0, way == 0 ? 1 : way == 2 ? -1 : 0};
      int[] along = {away[1], -away[0]};
      List<ChunkWork.Block> out = new ArrayList<>();
      // The tents (a block apart): one behind the fire, one either side of it, each open toward it (its open end's side: 0 the low b,
      // 1 the high a, 2 the high b, 3 the low a).
      int[][] tents = {{7, 12, 13, 16, 0}, {0, 5, 5, 11, 1}, {15, 5, 20, 11, 3}};
      for (int i = 0; i < tents.length; i++) {
         int[] t = tents[i];
         int[] p = at(x, z, along, away, t[0], t[1]);
         int[] q = at(x, z, along, away, t[2], t[3]);
         int minX = Math.min(p[0], q[0]);
         int maxX = Math.max(p[0], q[0]);
         int minZ = Math.min(p[1], q[1]);
         int maxZ = Math.max(p[1], q[1]);
         // The open end's two corners, on its box's edge (a block's outer side).
         int[] e0 = at(x, z, along, away, t[4] == 1 ? t[2] : t[0], t[4] == 2 ? t[3] : t[1]);
         int[] e1 = at(x, z, along, away, t[4] == 3 ? t[0] : t[2], t[4] == 0 ? t[1] : t[3]);
         double[] f0 = edge(e0, minX, minZ, maxX, maxZ);
         double[] f1 = edge(e1, minX, minZ, maxX, maxZ);
         List<double[]> foot = List.of(new double[]{minX, minZ}, new double[]{maxX + 1, minZ}, new double[]{maxX + 1, maxZ + 1}, new double[]{minX, maxZ + 1});
         CityPlan.Plot plot = new CityPlan.Plot("tent", null, null, 1, "camp", foot, List.of(f0, f1), "none", foot, List.of());
         int[] cloth = {TRAVELLERS_CLOTH[(i + Math.floorMod(x * 7 + z * 13, TRAVELLERS_CLOTH.length)) % TRAVELLERS_CLOTH.length]};
         tent(plot, minX, minZ, maxX, maxZ, base, 0, x0, z0, out, false, null, null, cloth);
      }

      // The fire and its seats.
      int[] fire = at(x, z, along, away, 10, 8);
      put(out, x0, z0, fire[0], base + 1, fire[1], Material.FIRE_BASKET, -1);
      put(out, x0, z0, fire[0] + 2, base + 1, fire[1], Material.LOG_STACK, 2);
      put(out, x0, z0, fire[0] - 2, base + 1, fire[1], Material.LOG_STACK, 2);
      put(out, x0, z0, fire[0], base + 1, fire[1] + 2, Material.LOG_STACK, 1);
      put(out, x0, z0, fire[0], base + 1, fire[1] - 2, Material.LOG_STACK, 1);
      // The stores by the road side: two barrels and a chest facing the fire; hay for the horses.
      int[] b1 = at(x, z, along, away, 6, 3);
      int[] b2 = at(x, z, along, away, 7, 3);
      int[] c = at(x, z, along, away, 8, 3);
      put(out, x0, z0, b1[0], base + 1, b1[1], Material.BARREL, -1);
      put(out, x0, z0, b2[0], base + 1, b2[1], Material.BARREL, -1);
      put(out, x0, z0, b1[0], base + 2, b1[1], Material.BARREL, -1);
      // (A chest faces 0 north to 3 west: away from the road, toward the fire.)
      put(out, x0, z0, c[0], base + 1, c[1], Material.CHEST, (way + 2) % 4);
      for (int[] h : new int[][]{{13, 3}, {14, 3}, {13, 2}}) {
         int[] p = at(x, z, along, away, h[0], h[1]);
         put(out, x0, z0, p[0], base + 1, p[1], Material.HAY, -1);
      }

      return out;
   }

   /**
    * A travellers' camp's ground (LIST-38 1j.22, the user: "the camp gound should be made of coarse dirt an dirt path blocks,
    * and should be blender well"): at `base`, in the camp's frame as travellers(): a worn patch, coarse dirt and dirt path
    * mixed (a path from the road side to the fire all dirt path), its edge ragged out into the grass (the chance of a
    * column's being worn falls over the last third of the radius, by its place), never a path block under a tent, a fence,
    * a barrel or a seat (a dirt path turns to dirt under a solid block). Only the blocks in the chunk whose first block is x0, z0.
    */
   public static List<ChunkWork.Block> ground(int x, int z, int way, int base, int x0, int z0) {
      int[] away = {way == 1 ? -1 : way == 3 ? 1 : 0, way == 0 ? 1 : way == 2 ? -1 : 0};
      int[] along = {away[1], -away[0]};
      Set<Long> built = new java.util.HashSet<>();
      // (The camp's blocks gathered chunk by chunk, so every chunk of it agrees on what stands where.)
      for (int cx = Math.floorDiv(x - CAMP_ALONG - CAMP_DEEP, 16); cx <= Math.floorDiv(x + CAMP_ALONG + CAMP_DEEP, 16); cx++) {
         for (int cz = Math.floorDiv(z - CAMP_ALONG - CAMP_DEEP, 16); cz <= Math.floorDiv(z + CAMP_ALONG + CAMP_DEEP, 16); cz++) {
            for (ChunkWork.Block k : travellers(x, z, way, base, cx * 16, cz * 16)) {
               built.add((long)k.x() << 32 | k.z() & 0xFFFFFFFFL);
            }
         }
      }

      List<ChunkWork.Block> out = new ArrayList<>();
      for (int a = 0; a < CAMP_ALONG; a++) {
         for (int b = 0; b < CAMP_DEEP; b++) {
            int[] p = at(x, z, along, away, a, b);
            if (p[0] < x0 || p[0] > x0 + 15 || p[1] < z0 || p[1] > z0 + 15) {
               continue;
            }

            double ea = (a - (CAMP_ALONG - 1) / 2.0) / (CAMP_ALONG / 2.0);
            double eb = (b - (CAMP_DEEP - 1) / 2.0) / (CAMP_DEEP / 2.0);
            double r = Fast.hypot(ea, eb);
            int roll = Math.floorMod(p[0] * 73856093 ^ p[1] * 19349663 ^ 0x5bd1e995, 1000);
            boolean lane = (a == 10 || a == 11) && b <= 8;
            boolean worn = lane || r < 0.62 || r < 1.1 && roll < (1.1 - r) / 0.48 * 1000.0;
            if (!worn) {
               continue;
            }

            boolean open = !built.contains((long)p[0] << 32 | p[1] & 0xFFFFFFFFL);
            boolean path = open && (lane || Math.floorMod(roll * 7 + p[0] + p[1] * 3, 10) < 4);
            out.add(new ChunkWork.Block(p[0], base, p[1], path ? Material.DIRT_PATH : Material.YARD_COARSE, Material.Shape.FULL, -1));
         }
      }

      return out;
   }

   /**
    * The way from a road to its travellers' camp (LIST-38 1j.22, the user: "there should be a pathgoing to the camp from the
    * road"): the camp's lane (two columns wide, a 10 and 11 along the road) carried out across `gap` columns to the road's
    * verge; each {x, z}, to be worn dirt path on the land as it lies. Only those in the chunk whose first block is x0, z0.
    */
   public static List<int[]> approach(int x, int z, int way, int gap, int x0, int z0) {
      int[] away = {way == 1 ? -1 : way == 3 ? 1 : 0, way == 0 ? 1 : way == 2 ? -1 : 0};
      int[] along = {away[1], -away[0]};
      List<int[]> out = new ArrayList<>();
      for (int a = 10; a <= 11; a++) {
         for (int b = -gap; b < 0; b++) {
            int[] p = at(x, z, along, away, a, b);
            if (p[0] >= x0 && p[0] <= x0 + 15 && p[1] >= z0 && p[1] <= z0 + 15) {
               out.add(p);
            }
         }
      }

      return out;
   }

   /** The world block of a camp's frame point (a along, b away). */
   private static int[] at(int x, int z, int[] along, int[] away, int a, int b) {
      return new int[]{x + along[0] * a + away[0] * b, z + along[1] * a + away[1] * b};
   }

   /** A tent's open-end corner block put on its box's outer edge (a block's far side where it is the box's high side). */
   private static double[] edge(int[] e, int minX, int minZ, int maxX, int maxZ) {
      return new double[]{e[0] == maxX && maxX != minX ? maxX + 1 : e[0], e[1] == maxZ && maxZ != minZ ? maxZ + 1 : e[1]};
   }

   /** The lookout: log posts at the corners and in the middle, a plank platform, a fence round it, a ladder up the middle post. */
   private static void lookout(int minX, int minZ, int maxX, int maxZ, int base, int x0, int z0, List<ChunkWork.Block> out) {
      int mx = (minX + maxX) / 2;
      int mz = (minZ + maxZ) / 2;
      int top = base + LOOKOUT_HIGH;
      for (int x = minX; x <= maxX; x++) {
         for (int z = minZ; z <= maxZ; z++) {
            boolean corner = (x == minX || x == maxX) && (z == minZ || z == maxZ);
            boolean middle = x == mx && z == mz;
            boolean ladder = x == mx && z == maxZ;
            if (corner || middle) {
               for (int k = base + 1; k < top; k++) {
                  put(out, x0, z0, x, k, z, Material.DOCK_POST, -1);
               }
            }

            if (ladder) {
               for (int k = base + 1; k <= top; k++) {
                  put(out, x0, z0, x, k, z, Material.LADDER, 2);
               }

               continue;
            }

            put(out, x0, z0, x, top, z, Material.TIMBER, -1);
            if (x == minX || x == maxX || z == minZ || z == maxZ) {
               put(out, x0, z0, x, top + 1, z, Material.FIELD_FENCE, -1);
            }
         }
      }
   }

   /**
    * A ger (P-3, the war camp's chiefs'): a round wall of light felt two high, its door to the south, a stepped cone of
    * dark felt over it rising a block a block in (0y.30: sharper; was one every 1.3), a pole at its crown; the chief's (the leader's) with his chest.
    */
   private static void ger(int minX, int minZ, int maxX, int maxZ, int base, int tier, int x0, int z0, List<ChunkWork.Block> out, boolean leader) {
      int cx = (minX + maxX) / 2;
      int cz = (minZ + maxZ) / 2;
      int r = (maxX - minX) / 2;
      int top = base;
      for (int x = minX; x <= maxX; x++) {
         for (int z = minZ; z <= maxZ; z++) {
            double d = Fast.hypot(x - cx, z - cz);
            if (d > r + 0.5) {
               continue;
            }

            boolean wall = d > r - 0.5;
            boolean door = x == cx && z > cz && wall;
            if (wall && !door) {
               put(out, x0, z0, x, base + 1, z, Material.TENT_CLOTH, 8);
               put(out, x0, z0, x, base + 2, z, Material.TENT_CLOTH, 8);
            }

            int roof = base + 3 + (int)Math.floor(r - d);
            put(out, x0, z0, x, roof, z, Material.TENT_CLOTH, 7);
            if (roof > base + 3) {
               // (Steeper now: a second block under each step, so no gaps between the rings.)
               put(out, x0, z0, x, roof - 1, z, Material.TENT_CLOTH, 7);
            }

            top = Math.max(top, roof);
         }
      }

      put(out, x0, z0, cx, top + 1, cz, Material.TENT_POLE, -1);
      // (The raid captain's banner hung from the pole's top: LIST-34's 1f.32, the user: "put a ominous banner on top of
      // this".)
      put(out, x0, z0, cx, top + 2, cz, Material.TENT_POLE, -1);
      put(out, x0, z0, cx + 1, top + 2, cz, Material.OMINOUS_BANNER, 1);
      if (leader) {
         put(out, x0, z0, cx, base + 1, cz - r + 1, Material.LOOT_CHEST, 2 | tier << 2);
      }
   }

   /** The side a piece faces, from its plot's front (two points on one side): 0 north, 1 east, 2 south, 3 west; else `or`. */
   static int side(CityPlan.Plot plot, int minX, int minZ, int or) {
      List<double[]> front = plot.front();
      if (front == null || front.size() < 2) {
         return or;
      }

      if (Math.abs(front.get(0)[0] - front.get(1)[0]) < 1e-6) {
         return front.get(0)[0] <= minX + 0.5 ? 3 : 1;
      }

      return front.get(0)[1] <= minZ + 0.5 ? 0 : 2;
   }

   /** put() in a piece's own frame round mx, mz: a blocks toward its side f, b across it (to its right). */
   private static void at(List<ChunkWork.Block> out, int x0, int z0, int mx, int mz, int f, int a, int b, int y, Material m, int facing) {
      int fx = f == 1 ? 1 : f == 3 ? -1 : 0;
      int fz = f == 2 ? 1 : f == 0 ? -1 : 0;
      put(out, x0, z0, mx + fx * a - fz * b, y, mz + fz * a + fx * b, m, facing);
   }

   /** at() in a shape (stairs, a slab). */
   private static void at(List<ChunkWork.Block> out, int x0, int z0, int mx, int mz, int f, int a, int b, int y, Material m, Material.Shape shape, int facing) {
      int fx = f == 1 ? 1 : f == 3 ? -1 : 0;
      int fz = f == 2 ? 1 : f == 0 ? -1 : 0;
      int x = mx + fx * a - fz * b;
      int z = mz + fz * a + fx * b;
      if (x >= x0 && x <= x0 + 15 && z >= z0 && z <= z0 + 15) {
         out.add(new ChunkWork.Block(x, y, z, m, shape, facing));
      }
   }

   /**
    * A bandits' rough shack (P-11): plank walls two high on three sides, its front (the plot's) open but for a post at
    * each corner, a roof of logs laid across; the leader's with the chief's chest at the back, and in it the map to the
    * hideout's buried stash (`target`, when there is one).
    */
   private static void shack(CityPlan.Plot plot, int minX, int minZ, int maxX, int maxZ, int base, int tier, int x0, int z0, List<ChunkWork.Block> out,
      boolean leader, List<ChunkWork.TreasureMap> maps, int[] target) {
      int f = side(plot, minX, minZ, 2);
      int mx = (minX + maxX) / 2;
      int mz = (minZ + maxZ) / 2;
      for (int a = -2; a <= 2; a++) {
         for (int b = -2; b <= 2; b++) {
            boolean back = a == -2;
            boolean flank = b == -2 || b == 2;
            for (int k = 1; k <= 2; k++) {
               if (a == 2 && flank) {
                  at(out, x0, z0, mx, mz, f, a, b, base + k, Material.TENT_POLE, -1);
               } else if (back || flank && a < 2) {
                  at(out, x0, z0, mx, mz, f, a, b, base + k, Material.TIMBER, -1);
               }
            }

            at(out, x0, z0, mx, mz, f, a, b, base + 3, Material.LOG_STACK, (f + 1) % 4);
         }
      }

      at(out, x0, z0, mx, mz, f, -1, 1, base + 1, Material.BARREL, -1);
      if (leader) {
         int fx = f == 1 ? 1 : f == 3 ? -1 : 0;
         int fz = f == 2 ? 1 : f == 0 ? -1 : 0;
         int x = mx - fx - fz * -1;
         int z = mz - fz + fx * -1;
         put(out, x0, z0, x, base + 1, z, Material.LOOT_CHEST, f | tier << 2);
         if (target != null && x >= x0 && x <= x0 + 15 && z >= z0 && z <= z0 + 15) {
            maps.add(new ChunkWork.TreasureMap(x, base + 1, z, target[0], target[1], "bandits"));
         }
      }
   }

   /** A buried stash (P-11): a chest under a block of the ground, richer loot than the chief's. */
   private static void stash(int minX, int minZ, int base, int tier, int x0, int z0, List<ChunkWork.Block> out) {
      put(out, x0, z0, minX, base - 1, minZ, Material.LOOT_CHEST, 2 | (tier + 1) << 2);
   }

   /**
    * A beached ship's hull (P-12, docs/PILLAGERS.md: "a beached ship hull (a boat-shaped build)"): its bow toward its
    * plot's front (the land), the keel's floor on the sand, its sides three high narrowing to the bow and the stern, a
    * raised stern with a deck over the captain's cabin (the chief's chest, the map to the stash in it), the mast stump
    * with its yard and a rag of sail; holes knocked in the sides.
    */
   private static void hull(CityPlan.Plot plot, int minX, int minZ, int maxX, int maxZ, int base, int tier, int x0, int z0, List<ChunkWork.Block> out,
      boolean leader, List<ChunkWork.TreasureMap> maps, int[] target) {
      int f = side(plot, minX, minZ, 2);
      int mx = (minX + maxX) / 2;
      int mz = (minZ + maxZ) / 2;
      for (int a = -CampPlanner.HULL_HALF; a <= CampPlanner.HULL_HALF; a++) {
         int w = Math.abs(a) <= 3 ? CampPlanner.HULL_BEAM : Math.abs(a) <= 5 ? CampPlanner.HULL_BEAM - 1 : Math.abs(a) == 6 ? 1 : 0;
         boolean stern = a <= -5;
         int top = stern ? 5 : 3;
         for (int b = -w; b <= w; b++) {
            at(out, x0, z0, mx, mz, f, a, b, base, Material.TIMBER, -1);
            boolean shell = Math.abs(b) == w || Math.abs(a) == CampPlanner.HULL_HALF;
            for (int k = 1; k <= top; k++) {
               boolean hole = Math.floorMod(a * 7 + b * 3 + k * 5 + mx + mz, 6) == 0;
               if (shell && !hole) {
                  at(out, x0, z0, mx, mz, f, a, b, base + k, Material.TIMBER, -1);
               } else if (stern && k == 3 && !shell) {
                  at(out, x0, z0, mx, mz, f, a, b, base + k, Material.TIMBER, -1);
               }
            }
         }
      }

      // The mast stump, its yard and a rag of sail.
      for (int k = 1; k <= 8; k++) {
         at(out, x0, z0, mx, mz, f, 1, 0, base + k, Material.TENT_POLE, -1);
      }

      for (int b = -2; b <= 2; b++) {
         at(out, x0, z0, mx, mz, f, 1, b, base + 8, Material.LOG_STACK, (f + 1) % 4);
         if (b != 2) {
            at(out, x0, z0, mx, mz, f, 2, b, base + 7, Material.TENT_CLOTH, 0);
         }
      }

      at(out, x0, z0, mx, mz, f, 2, -1, base + 6, Material.TENT_CLOTH, 0);
      at(out, x0, z0, mx, mz, f, -1, 1, base + 1, Material.BARREL, -1);
      at(out, x0, z0, mx, mz, f, 0, -2, base + 1, Material.BARREL, -1);
      if (leader) {
         int fx = f == 1 ? 1 : f == 3 ? -1 : 0;
         int fz = f == 2 ? 1 : f == 0 ? -1 : 0;
         // The cabin's back: a = -6 in the piece's frame, on the keel's line.
         int x = mx - 6 * fx;
         int z = mz - 6 * fz;
         put(out, x0, z0, x, base + 1, z, Material.LOOT_CHEST, f | tier << 2);
         if (target != null && x >= x0 && x <= x0 + 15 && z >= z0 && z <= z0 + 15) {
            maps.add(new ChunkWork.TreasureMap(x, base + 1, z, target[0], target[1], "pirates"));
         }
      }
   }

   /** A cove's water and cave pieces (stage B), built by ChunkLayout with the real ground: see coveWater. */
   public static final Set<String> COVE_WATER = Set.of("pier", "walk", "wreck", "cave", "cavechest");

   /**
    * A cove's water or cave piece in the chunk (x0, z0), on the real ground (the pier's posts and the wreck stand on the
    * bed); its storeys the water's deck height (a cave's: its floor). `tier`: the cove's loot.
    */
   static void coveWater(CityPlan.Plot plot, List<CityPlan.Plot> decks, RealGround real, int tier, int x0, int z0, List<ChunkWork.Block> out,
      List<ChunkWork.Thing> things) {
      double[] box = Shapes.box(plot.footprint());
      int minX = (int)Math.floor(box[0]);
      int minZ = (int)Math.floor(box[1]);
      int maxX = (int)Math.ceil(box[2]) - 1;
      int maxZ = (int)Math.ceil(box[3]) - 1;
      switch (plot.use()) {
         case "pier" -> pier(plot, decks, real, minX, minZ, maxX, maxZ, x0, z0, out, things);
         case "walk" -> walk(plot, decks, real, minX, minZ, maxX, maxZ, x0, z0, out, things);
         case "wreck" -> wreck(plot, real, minX, minZ, maxX, maxZ, x0, z0, out);
         case "cave" -> cave(plot, minX, minZ, maxX, maxZ, x0, z0, out);
         case "cavechest" -> put(out, x0, z0, minX, plot.storeys() + 1, minZ, Material.LOOT_CHEST, 2 | (tier + 1) << 2);
         default -> {
         }
      }
   }

   /** A world block's place in a piece's frame (its middle mx, mz, its front f): {a along the front, b to the right}. */
   private static int[] local(int x, int z, int mx, int mz, int f) {
      int fx = f == 1 ? 1 : f == 3 ? -1 : 0;
      int fz = f == 2 ? 1 : f == 0 ? -1 : 0;
      return new int[]{fx * (x - mx) + fz * (z - mz), -fz * (x - mx) + fx * (z - mz)};
   }

   /**
    * The cove's pier (PC-3, docs/COVES.md): from the waterline straight out PIER_LONG, three wide, crooked a block aside
    * halfway (driftwood, as such piers were; four wide over the crook so it can be walked); a plank deck at the water's
    * deck height on posts down to the bed every three along its sides, a rope rail all round its edge over the water,
    * joined side to side (the 35th list's 1g.32, the user's screenshot "current state of pirate dock things": it had a gap
    * every five, met itself only at the crook's corners and blocked the walk there) but at the two gaps where the boats
    * lie and where it meets the boardwalk; a lantern on a post at its end; two rowing boats moored beside it.
    */
   private static void pier(CityPlan.Plot plot, List<CityPlan.Plot> decks, RealGround real, int minX, int minZ, int maxX, int maxZ, int x0, int z0,
      List<ChunkWork.Block> out, List<ChunkWork.Thing> things) {
      int f = side(plot, minX, minZ, 2);
      int deck = plot.storeys();
      int mx = (minX + maxX) / 2;
      int mz = (minZ + maxZ) / 2;
      int half = CampPlanner.PIER_LONG / 2;
      int end = CampPlanner.PIER_LONG - half - 1;
      int fx = f == 1 ? 1 : f == 3 ? -1 : 0;
      int fz = f == 2 ? 1 : f == 0 ? -1 : 0;
      // (The boats' spots, just outside the rail's gaps: left of the crooked outer half, right of the inner half.)
      int[][] boats = {{2, -1}, {-3, 2}};
      for (int a = -half; a <= end; a++) {
         for (int b = -1; b <= 2; b++) {
            if (!pierDeck(a, b, half)) {
               continue;
            }

            int x = mx + fx * a - fz * b;
            int z = mz + fz * a + fx * b;
            at(out, x0, z0, mx, mz, f, a, b, deck, Material.DOCK, -1);
            // (Its rail: on a block with open water beside it, across a corner too; landward of the first row and the
            // boardwalk count as deck.)
            boolean rail = false;
            for (int da = -1; da <= 1; da++) {
               for (int db = -1; db <= 1; db++) {
                  int na = a + da;
                  int nb = b + db;
                  int nx = mx + fx * na - fz * nb;
                  int nz = mz + fz * na + fx * nb;
                  rail |= na >= -half && !pierDeck(na, nb, half) && real.water(nx, nz) && !coveDeck(decks, real, nx, nz);
               }
            }

            for (int[] spot : boats) {
               rail &= !(a == spot[0] && Math.abs(b - spot[1]) == 1);
            }

            if (rail && Math.floorMod(a, 3) == 0 && real.water(x, z)) {
               for (int k = real.ground(x, z) + 1; k < deck; k++) {
                  at(out, x0, z0, mx, mz, f, a, b, k, Material.DOCK_POST, -1);
               }
            }

            if (a == end && b == 1) {
               at(out, x0, z0, mx, mz, f, a, b, deck + 1, Material.DOCK_POST, -1);
               at(out, x0, z0, mx, mz, f, a, b, deck + 2, Material.LANTERN, -1);
            } else if (rail) {
               at(out, x0, z0, mx, mz, f, a, b, deck + 1, Material.TIMBER_RAIL, -1);
            }
         }
      }

      for (int[] spot : boats) {
         int x = mx + fx * spot[0] - fz * spot[1];
         int z = mz + fz * spot[0] + fx * spot[1];
         if (x >= x0 && x <= x0 + 15 && z >= z0 && z <= z0 + 15 && real.water(x, z)) {
            things.add(new ChunkWork.Thing(ChunkWork.Thing.BOAT, x, deck, z, way(f, 0), 0));
         }
      }
   }

   /**
    * Whether block a, b of a cove's pier (a out from its middle, -half the shore end; b to the right) is decked: three
    * wide, a block aside past its middle, four wide over the crook (rows -1 to 1) so it can be walked.
    */
   static boolean pierDeck(int a, int b, int half) {
      if (a < -half || a > CampPlanner.PIER_LONG - half - 1) {
         return false;
      }

      return a < -1 ? b >= -1 && b <= 1 : a <= 1 ? b >= -1 && b <= 2 : b >= 0 && b <= 2;
   }

   /** Whether world block x, z is decked by a cove's pier or boardwalk (decks: the cove's pier and walk plots). */
   static boolean coveDeck(List<CityPlan.Plot> decks, RealGround real, int x, int z) {
      for (CityPlan.Plot p : decks) {
         double[] box = Shapes.box(p.footprint());
         int minX = (int)Math.floor(box[0]);
         int minZ = (int)Math.floor(box[1]);
         int maxX = (int)Math.ceil(box[2]) - 1;
         int maxZ = (int)Math.ceil(box[3]) - 1;
         int f = side(p, minX, minZ, 2);
         int mx = (minX + maxX) / 2;
         int mz = (minZ + maxZ) / 2;
         if ("pier".equals(p.use())) {
            int[] ab = local(x, z, mx, mz, f);
            if (pierDeck(ab[0], ab[1], CampPlanner.PIER_LONG / 2)) {
               return true;
            }
         } else if ("walk".equals(p.use()) && x >= minX && x <= maxX && z >= minZ && z <= maxZ
            && (real.water(x, z) || real.ground(x, z) < p.storeys() - 1)) {
            return true;
         }
      }

      return false;
   }

   /** The world block x, z of block a, b of a cove's pier (a out from its middle, b to its right). */
   static int[] pierBlock(CityPlan.Plot plot, int a, int b) {
      double[] box = Shapes.box(plot.footprint());
      int minX = (int)Math.floor(box[0]);
      int minZ = (int)Math.floor(box[1]);
      int maxX = (int)Math.ceil(box[2]) - 1;
      int maxZ = (int)Math.ceil(box[3]) - 1;
      int f = side(plot, minX, minZ, 2);
      int fx = f == 1 ? 1 : f == 3 ? -1 : 0;
      int fz = f == 2 ? 1 : f == 0 ? -1 : 0;
      int mx = (minX + maxX) / 2;
      int mz = (minZ + maxZ) / 2;
      return new int[]{mx + fx * a - fz * b, mz + fz * a + fx * b};
   }

   /**
    * The cove's boardwalk (PC-10) along the waterline, at the water's deck height: planks over the shallows and the low
    * beach on posts every three; none where the beach stands as high as the deck. A rope rail along every edge of it over
    * open water but its landward one, following the shore's curve and joined side to side (1g.32: it ran along one straight row, so it broke
    * wherever the beach came up into it, and had a gap every six), open into the pier; every twelve along a gap with a
    * rowing boat moored beyond it; barrels, a stack of them, a chest here and there along its landward edge.
    */
   private static void walk(CityPlan.Plot plot, List<CityPlan.Plot> decks, RealGround real, int minX, int minZ, int maxX, int maxZ, int x0, int z0,
      List<ChunkWork.Block> out, List<ChunkWork.Thing> things) {
      int f = side(plot, minX, minZ, 2);
      int deck = plot.storeys();
      int mx = (minX + maxX) / 2;
      int mz = (minZ + maxZ) / 2;
      int fx = f == 1 ? 1 : f == 3 ? -1 : 0;
      int fz = f == 2 ? 1 : f == 0 ? -1 : 0;
      for (int x = Math.max(minX, x0); x <= Math.min(maxX, x0 + 15); x++) {
         for (int z = Math.max(minZ, z0); z <= Math.min(maxZ, z0 + 15); z++) {
            int ground = real.ground(x, z);
            boolean water = real.water(x, z);
            if (!water && ground >= deck - 1) {
               continue;
            }

            int[] ab = local(x, z, mx, mz, f);
            put(out, x0, z0, x, deck, z, Material.DOCK, -1);
            // (Not on its landward side: where the beach is under water the walk is left open to wade ashore.)
            boolean rail = false;
            for (int dx = -1; dx <= 1; dx++) {
               for (int dz = -1; dz <= 1; dz++) {
                  rail |= dx * fx + dz * fz >= 0 && real.water(x + dx, z + dz) && !coveDeck(decks, real, x + dx, z + dz);
               }
            }

            if (rail && Math.floorMod(ab[1], 3) == 0) {
               for (int k = ground + 1; k < deck; k++) {
                  put(out, x0, z0, x, k, z, Material.DOCK_POST, -1);
               }
            }

            // (A berth: open water straight out to sea from it, the rail running on along the shore either side.)
            int bx = x + fx;
            int bz = z + fz;
            boolean berth = rail && Math.floorMod(ab[1], 12) == 6 && real.water(bx, bz) && !coveDeck(decks, real, bx, bz)
               && coveDeck(decks, real, x + fz, z - fx) && coveDeck(decks, real, x - fz, z + fx);
            if (berth) {
               if (bx >= x0 && bx <= x0 + 15 && bz >= z0 && bz <= z0 + 15) {
                  things.add(new ChunkWork.Thing(ChunkWork.Thing.BOAT, bx, deck, bz, way(f, 1), 0));
               }
            } else if (rail) {
               put(out, x0, z0, x, deck + 1, z, Material.TIMBER_RAIL, -1);
            } else if (!coveDeck(decks, real, x - fx, z - fz)) {
               // (Cargo on the landward edge.)
               int roll = Math.floorMod(x * 734287 + z * 912931 + deck * 42193, 100);
               if (roll < 10) {
                  put(out, x0, z0, x, deck + 1, z, Material.BARREL, -1);
               } else if (roll < 14) {
                  put(out, x0, z0, x, deck + 1, z, Material.BARREL, -1);
                  put(out, x0, z0, x, deck + 2, z, Material.BARREL, -1);
               } else if (roll < 17) {
                  put(out, x0, z0, x, deck + 1, z, Material.CHEST, way(f, 0));
               }
            }
         }
      }
   }

   /**
    * The wreck in the shallows (PC-2): a broken hull on the bed, heeled twenty degrees toward the sea, its bow broken off
    * and holes stove in its sides, of the wreck's timber (the one wood set into water), its snapped mast slanting out over
    * the sea with a ragged grey sail hanging from it.
    */
   private static void wreck(CityPlan.Plot plot, RealGround real, int minX, int minZ, int maxX, int maxZ, int x0, int z0, List<ChunkWork.Block> out) {
      int f = side(plot, minX, minZ, 2);
      int mx = (minX + maxX) / 2;
      int mz = (minZ + maxZ) / 2;
      int bed = real.ground(mx, mz);
      int surface = plot.storeys() - 1;
      double c = Math.cos(Math.toRadians(20.0));
      double s = Math.sin(Math.toRadians(20.0));
      java.util.Set<Long> laid = new java.util.HashSet<>();
      for (int b = -CampPlanner.HULL_HALF; b <= 4; b++) {
         int w = Math.abs(b) <= 3 ? CampPlanner.HULL_BEAM : Math.abs(b) <= 5 ? CampPlanner.HULL_BEAM - 1 : Math.abs(b) == 6 ? 1 : 0;
         int top = b <= -5 ? 5 : 3;
         for (double u = -w; u <= w + 1e-9; u += 0.5) {
            for (double k = 0.0; k <= top + 1e-9; k += 0.5) {
               boolean shell = k < 0.25 || Math.abs(u) > w - 0.25 || b == -CampPlanner.HULL_HALF || b <= -5 && Math.abs(k - 3.0) < 0.25;
               if (!shell) {
                  continue;
               }

               int a = (int)Math.round(u * c + k * s);
               int y = bed + 1 + (int)Math.round(-u * s + k * c + w * s);
               boolean hole = Math.floorMod(a * 7 + b * 13 + y * 5 + mx + mz, 5) == 0 && k > 0.25;
               if (!hole && laid.add(((long)a << 40) ^ ((long)b << 20) ^ y)) {
                  at(out, x0, z0, mx, mz, f, a, b, y, Material.WRECK, -1);
               }
            }
         }
      }

      // The snapped mast, slanting out to sea, and its ragged sail.
      int topA = 0;
      int topY = bed + 1;
      for (double k = 1.0; k <= 7.0; k += 0.5) {
         int a = (int)Math.round(k * 0.6);
         int y = bed + 1 + (int)Math.round(k * 0.8 + CampPlanner.HULL_BEAM * s);
         at(out, x0, z0, mx, mz, f, a, 1, y, y <= surface ? Material.WRECK : Material.TIMBER_POST, -1);
         topA = a;
         topY = y;
      }

      for (int b = 2; b <= 3; b++) {
         for (int k = 1; k <= 2; k++) {
            if (topY - k > surface && Math.floorMod(b + k + mx, 3) != 0) {
               at(out, x0, z0, mx, mz, f, topA, b, topY - k, Material.TENT_CLOTH, 8);
            }
         }
      }
   }

   /**
    * The cove's cave (PC-8): a tunnel three wide and three high from the mouth eight in, a room five square and four high
    * at its end, carved out of the slope; timber frames every three (posts in the rock, a beam across) with lanterns hung
    * from them; a gravel floor; barrels and lanterns in the room, the treasure's chest at its back ("cavechest").
    */
   private static void cave(CityPlan.Plot plot, int minX, int minZ, int maxX, int maxZ, int x0, int z0, List<ChunkWork.Block> out) {
      int f = side(plot, minX, minZ, 2);
      int floor = plot.storeys();
      int fx = f == 1 ? 1 : f == 3 ? -1 : 0;
      int fz = f == 2 ? 1 : f == 0 ? -1 : 0;
      // The mouth: the footprint's end away from its front, on its middle line.
      int mx = fx > 0 ? minX : fx < 0 ? maxX : (minX + maxX) / 2;
      int mz = fz > 0 ? minZ : fz < 0 ? maxZ : (minZ + maxZ) / 2;
      for (int a = 0; a <= 13; a++) {
         boolean room = a >= 9;
         int wide = room ? 2 : 1;
         int high = room ? 4 : 3;
         for (int b = -wide; b <= wide; b++) {
            at(out, x0, z0, mx, mz, f, a, b, floor, Material.GRAVEL, -1);
            for (int k = 1; k <= high; k++) {
               at(out, x0, z0, mx, mz, f, a, b, floor + k, Material.AIR, -1);
            }
         }

         if (!room && a % 3 == 2) {
            for (int k = 1; k <= 3; k++) {
               at(out, x0, z0, mx, mz, f, a, -2, floor + k, Material.TIMBER_POST, -1);
               at(out, x0, z0, mx, mz, f, a, 2, floor + k, Material.TIMBER_POST, -1);
            }

            for (int b = -2; b <= 2; b++) {
               at(out, x0, z0, mx, mz, f, a, b, floor + 4, Material.LOG_STACK, way(f, 1));
            }

            at(out, x0, z0, mx, mz, f, a, 0, floor + 3, Material.LANTERN_HANGING, -1);
         }
      }

      for (int[] p : new int[][]{{9, -2}, {9, 2}, {13, -2}, {13, 2}}) {
         at(out, x0, z0, mx, mz, f, p[0], p[1], floor + 1, Material.BARREL, -1);
      }

      at(out, x0, z0, mx, mz, f, 10, -2, floor + 1, Material.LANTERN, -1);
      at(out, x0, z0, mx, mz, f, 10, 2, floor + 1, Material.LANTERN, -1);
   }

   /** The world facing of a way in a piece's frame: 0 its front (+a), 1 its right (+b), 2 its back, 3 its left. */
   private static int way(int f, int local) {
      return (f + local) % 4;
   }

   /**
    * A ship careened on the beach (the user's pick PC-1, 2026-10-17; docs/COVES.md: pirates ran a ship aground on a
    * shelving beach and hove her down on her side with tackles to the shore to scrape and tar her bottom): a hull fifteen
    * long lying along the shore (the piece's b), heeled thirty degrees over toward the land so her bottom faces the sea
    * and the sky, her mast slanting landward to a tackle post with a line of rope; her guns, barrels and hay carried onto
    * the sand beside her, two tar fires.
    */
   private static void careen(CityPlan.Plot plot, int minX, int minZ, int maxX, int maxZ, int base, int x0, int z0, List<ChunkWork.Block> out) {
      int f = side(plot, minX, minZ, 2);
      int mx = (minX + maxX) / 2;
      int mz = (minZ + maxZ) / 2;
      double c = Math.cos(Math.toRadians(30.0));
      double s = Math.sin(Math.toRadians(30.0));
      java.util.Set<Long> laid = new java.util.HashSet<>();
      for (int b = -CampPlanner.HULL_HALF; b <= CampPlanner.HULL_HALF; b++) {
         int w = Math.abs(b) <= 3 ? CampPlanner.HULL_BEAM : Math.abs(b) <= 5 ? CampPlanner.HULL_BEAM - 1 : Math.abs(b) == 6 ? 1 : 0;
         int top = b <= -5 ? 5 : 3;
         // The hull's cross-section, sampled every half block (no holes once it is turned): the bottom, the sides, the
         // stern castle's deck; turned about the keel so up leans to the land (-a) and the seaward side (+u) rises.
         for (double u = -w; u <= w + 1e-9; u += 0.5) {
            for (double k = 0.0; k <= top + 1e-9; k += 0.5) {
               boolean shell = k < 0.25 || Math.abs(u) > w - 0.25 || Math.abs(b) == CampPlanner.HULL_HALF || b <= -5 && Math.abs(k - 3.0) < 0.25;
               if (!shell) {
                  continue;
               }

               int a = (int)Math.round(u * c - k * s);
               int y = base + 1 + (int)Math.round(u * s + k * c + w * s);
               if (laid.add(((long)a << 40) ^ ((long)b << 20) ^ y)) {
                  at(out, x0, z0, mx, mz, f, a, b, y, Material.TIMBER, -1);
               }
            }
         }
      }

      // The mast, slanting landward, and the rope from its top to the tackle post on the sand.
      int topA = 0;
      int topY = base + 1;
      for (double k = 1.0; k <= 10.0; k += 0.5) {
         int a = (int)Math.round(-k * s);
         int y = base + 1 + (int)Math.round(k * c + CampPlanner.HULL_BEAM * s);
         at(out, x0, z0, mx, mz, f, a, 1, y, Material.TIMBER_POST, -1);
         topA = a;
         topY = y;
      }

      int postA = -7;
      for (int k = 1; k <= 3; k++) {
         at(out, x0, z0, mx, mz, f, postA, 1, base + k, Material.TENT_POLE, -1);
      }

      // (The rope: a line of fence from the post's top up to the mast's, a block at each height.)
      for (int y = base + 4; y < topY; y++) {
         int a = postA + (int)Math.round((double)(y - base - 3) * (topA - postA) / Math.max(1, topY - base - 3));
         at(out, x0, z0, mx, mz, f, a, 1, y, Material.TIMBER_RAIL, -1);
      }

      // Her guns, barrels and hay carried ashore, and the tar fires.
      for (int b : new int[]{-5, -2, 3}) {
         at(out, x0, z0, mx, mz, f, -CampPlanner.HULL_BEAM - 2, b, base + 1, Material.ANVIL, way(f, 0));
      }


      at(out, x0, z0, mx, mz, f, -CampPlanner.HULL_BEAM - 2, 0, base + 1, Material.BARREL, -1);
      at(out, x0, z0, mx, mz, f, -CampPlanner.HULL_BEAM - 2, 1, base + 1, Material.BARREL, -1);
      at(out, x0, z0, mx, mz, f, -CampPlanner.HULL_BEAM - 2, 1, base + 2, Material.BARREL, -1);
      at(out, x0, z0, mx, mz, f, -CampPlanner.HULL_BEAM - 3, 5, base + 1, Material.HAY, -1);
      at(out, x0, z0, mx, mz, f, -CampPlanner.HULL_BEAM - 3, -7, base + 1, Material.CAMPFIRE, -1);
      at(out, x0, z0, mx, mz, f, -CampPlanner.HULL_BEAM - 3, 7, base + 1, Material.CAMPFIRE, -1);
   }

   /**
    * The rum tavern (PC-4; redone for 1f.25 with the shacks, docs/COVES.md): the shack's frame (shackFrame, a spruce
    * roof), its front an open bar, a cask for the counter either side of the door; casks along its back wall, a lantern
    * under the ridge; the porch its drinking floor, two benches at its front facing the bar and barrel tables, a lantern
    * on one; and the torn sail (PC-11) stretched out from the porch roof as an awning, white and grey, ragged at its edge.
    */
   private static void rumTavern(CityPlan.Plot plot, int minX, int minZ, int maxX, int maxZ, int base, int x0, int z0, List<ChunkWork.Block> out) {
      int f = side(plot, minX, minZ, 2);
      int mx = (minX + maxX) / 2;
      int mz = (minZ + maxZ) / 2;
      int floor = shackFrame(f, mx, mz, base, x0, z0, out, true);
      for (int b = -1; b <= 1; b++) {
         at(out, x0, z0, mx, mz, f, -2, b, floor + 1, Material.BARREL, -1);
         if (b != 0) {
            at(out, x0, z0, mx, mz, f, -2, b, floor + 2, Material.BARREL, -1);
         }
      }

      at(out, x0, z0, mx, mz, f, -1, 0, floor + 4, Material.LANTERN_HANGING, -1);
      for (int b : new int[]{-1, 1}) {
         at(out, x0, z0, mx, mz, f, 2, b, floor + 1, Material.STAIR_WOOD, Material.Shape.STAIRS, f);
         at(out, x0, z0, mx, mz, f, 1, b, floor + 1, Material.BARREL, -1);
      }

      at(out, x0, z0, mx, mz, f, 1, 1, floor + 2, Material.LANTERN, -1);
      // (Level with the porch's lowest eaves, a tatter hanging here and there; none over the ladder.)
      for (int b = -3; b <= 3; b++) {
         boolean torn = Math.floorMod(b * 5 + mx + mz, 4) == 0;
         int y = floor + 3;
         at(out, x0, z0, mx, mz, f, 3, b, y, Material.TENT_CLOTH, torn || Math.floorMod(b, 2) != 0 ? 8 : 0);
         if (torn && b != 0) {
            at(out, x0, z0, mx, mz, f, 3, b, y - 1, Material.TENT_CLOTH, 8);
         }
      }
   }

   /**
    * The plunder store (PC-5): a stockade of logs seven square, three high with their tips, a gap for its gate toward the
    * sea; inside, barrels, hay and crates of stores carried off the ships.
    */
   private static void store(CityPlan.Plot plot, int minX, int minZ, int maxX, int maxZ, int base, int x0, int z0, List<ChunkWork.Block> out) {
      int f = side(plot, minX, minZ, 2);
      int mx = (minX + maxX) / 2;
      int mz = (minZ + maxZ) / 2;
      for (int a = -3; a <= 3; a++) {
         for (int b = -3; b <= 3; b++) {
            boolean edge = Math.abs(a) == 3 || Math.abs(b) == 3;
            if (edge && !(a == 3 && b == 0)) {
               for (int k = 1; k <= 3; k++) {
                  at(out, x0, z0, mx, mz, f, a, b, base + k, Material.PALISADE, -1);
               }

               at(out, x0, z0, mx, mz, f, a, b, base + 4, Material.PALISADE_TIP, -1);
            }
         }
      }

      int[][] goods = {{-2, -2}, {-2, -1}, {-2, 1}, {-2, 2}, {-1, -2}, {0, 2}, {1, -2}};
      for (int i = 0; i < goods.length; i++) {
         Material m = i % 3 == 2 ? Material.HAY : Material.BARREL;
         at(out, x0, z0, mx, mz, f, goods[i][0], goods[i][1], base + 1, m, -1);
         if (i % 2 == 0) {
            at(out, x0, z0, mx, mz, f, goods[i][0], goods[i][1], base + 2, Material.BARREL, -1);
         }
      }

      at(out, x0, z0, mx, mz, f, -2, 0, base + 1, Material.SUPPLY_CHEST, way(f, 0));
   }

   /**
    * The gun battery (PC-6): a timber platform nine along the shore, a stone parapet on its seaward edge with three guns
    * at its embrasures, aimed out to sea.
    */
   private static void battery(CityPlan.Plot plot, int minX, int minZ, int maxX, int maxZ, int base, int x0, int z0, List<ChunkWork.Block> out) {
      int f = side(plot, minX, minZ, 2);
      int mx = (minX + maxX) / 2;
      int mz = (minZ + maxZ) / 2;
      for (int a = -2; a <= 2; a++) {
         for (int b = -4; b <= 4; b++) {
            at(out, x0, z0, mx, mz, f, a, b, base + 1, Material.TIMBER, -1);
            boolean embrasure = b == -3 || b == 0 || b == 3;
            if (a == 2 && !embrasure) {
               at(out, x0, z0, mx, mz, f, a, b, base + 2, Material.WALL, -1);
            }

            if (a == 1 && embrasure) {
               at(out, x0, z0, mx, mz, f, a, b, base + 2, Material.ANVIL, way(f, 0));
            }
         }
      }

      at(out, x0, z0, mx, mz, f, -2, -4, base + 2, Material.BARREL, -1);
      at(out, x0, z0, mx, mz, f, -2, 4, base + 2, Material.BARREL, -1);
   }

   /** The gallows on the point (PC-9): two posts and a beam, a cage hung under it on a chain. */
   private static void gallows(CityPlan.Plot plot, int minX, int minZ, int maxX, int maxZ, int base, int x0, int z0, List<ChunkWork.Block> out) {
      int f = side(plot, minX, minZ, 2);
      int mx = (minX + maxX) / 2;
      int mz = (minZ + maxZ) / 2;
      for (int k = 1; k <= 4; k++) {
         at(out, x0, z0, mx, mz, f, 0, -2, base + k, Material.TENT_POLE, -1);
         at(out, x0, z0, mx, mz, f, 0, 2, base + k, Material.TENT_POLE, -1);
      }

      for (int b = -2; b <= 2; b++) {
         at(out, x0, z0, mx, mz, f, 0, b, base + 5, Material.LOG_STACK, way(f, 1));
      }

      at(out, x0, z0, mx, mz, f, 0, 0, base + 4, Material.CHAIN, -1);
      at(out, x0, z0, mx, mz, f, 0, 0, base + 3, Material.PORTCULLIS, -1);
      at(out, x0, z0, mx, mz, f, 0, 0, base + 2, Material.PORTCULLIS, -1);
   }

   /**
    * The captain's house (PC-7) at the top of the slope: seven by nine, a dark stone foot, plank walls on log corners, a
    * door to the sea and windows, a gabled roof of dark slate with a black flag on a pole over its front; inside a bed,
    * a cartography table with a lantern, and the captain's chest (the cove's loot and the map to its treasure).
    */
   private static void captain(CityPlan.Plot plot, int minX, int minZ, int maxX, int maxZ, int base, int tier, int x0, int z0, List<ChunkWork.Block> out,
      boolean leader, List<ChunkWork.TreasureMap> maps, int[] target) {
      int f = side(plot, minX, minZ, 2);
      int mx = (minX + maxX) / 2;
      int mz = (minZ + maxZ) / 2;
      for (int a = -4; a <= 4; a++) {
         for (int b = -3; b <= 3; b++) {
            boolean edge = Math.abs(a) == 4 || Math.abs(b) == 3;
            boolean corner = Math.abs(a) == 4 && Math.abs(b) == 3;
            at(out, x0, z0, mx, mz, f, a, b, base, Material.TIMBER, -1);
            for (int k = 1; k <= 4 && edge; k++) {
               boolean door = a == 4 && b == 0 && k <= 2;
               boolean window = k == 2 && (Math.abs(b) == 3 && (a == -2 || a == 1) || a == 4 && Math.abs(b) == 2);
               Material m = k == 1 ? Material.WALL_DARK : corner ? Material.TIMBER_POST : Material.TIMBER;
               if (door) {
                  at(out, x0, z0, mx, mz, f, a, b, base + k, k == 1 ? Material.DOOR_LOWER : Material.DOOR_UPPER, way(f, 0));
               } else {
                  at(out, x0, z0, mx, mz, f, a, b, base + k, window ? Material.WINDOW : m, -1);
               }
            }
         }
      }

      // The roof: a gable along the house (its ridge from front to back), a course a block in and up, the gable ends filled.
      for (int a = -5; a <= 5; a++) {
         for (int b = -4; b <= 4; b++) {
            int rise = 4 - Math.abs(b);
            if (b == 0) {
               at(out, x0, z0, mx, mz, f, a, b, base + 5 + rise, Material.ROOF_DARK, -1);
            } else {
               at(out, x0, z0, mx, mz, f, a, b, base + 5 + rise, Material.ROOF_DARK, b < 0 ? way(f, 1) : way(f, 3));
            }

            for (int k = base + 5; k < base + 5 + rise && Math.abs(a) == 4 && Math.abs(b) <= 3; k++) {
               at(out, x0, z0, mx, mz, f, a, b, k, Material.TIMBER, -1);
            }
         }
      }

      // The black flag over the front.
      for (int k = base + 10; k <= base + 12; k++) {
         at(out, x0, z0, mx, mz, f, 3, 0, k, Material.TENT_POLE, -1);
      }

      for (int b = 1; b <= 2; b++) {
         for (int k = base + 11; k <= base + 12; k++) {
            at(out, x0, z0, mx, mz, f, 3, b, k, Material.FLAG_CLOTH, 15);
         }
      }

      // Inside: the bed, the map table with a lantern, the chest.
      at(out, x0, z0, mx, mz, f, -3, -2, base + 1, Material.BED_HEAD, way(f, 2) | 14 << 2);
      at(out, x0, z0, mx, mz, f, -2, -2, base + 1, Material.BED_FOOT, way(f, 2) | 14 << 2);
      at(out, x0, z0, mx, mz, f, -3, 2, base + 1, Material.WORKSTATION, Material.station(2, way(f, 0)));
      at(out, x0, z0, mx, mz, f, -2, 2, base + 1, Material.LANTERN, -1);
      if (leader) {
         int fx = f == 1 ? 1 : f == 3 ? -1 : 0;
         int fz = f == 2 ? 1 : f == 0 ? -1 : 0;
         int x = mx - 3 * fx;
         int z = mz - 3 * fz;
         put(out, x0, z0, x, base + 1, z, Material.LOOT_CHEST, f | tier << 2);
         if (target != null && x >= x0 && x <= x0 + 15 && z >= z0 && z <= z0 + 15) {
            maps.add(new ChunkWork.TreasureMap(x, base + 1, z, target[0], target[1], "pirates"));
         }
      }
   }

   /**
    * A fisher's shack on stilts (P-12; redone for the 34th list's 1f.25, the user: "they need to be improved alot, get
    * referance from online"; their pick "plank walls, pitched roofs, nets, crates, a porch"; docs/COVES.md): a rorbu's
    * frame (stilts, a patched plank room with its gable to the sea, a pitched roof over a porch, a ladder; shackFrame),
    * inside a bed, a barrel, a chest and a lantern under the ridge.
    */
   private static void stilts(CityPlan.Plot plot, int minX, int minZ, int maxX, int maxZ, int base, int x0, int z0, List<ChunkWork.Block> out) {
      int f = side(plot, minX, minZ, 2);
      int mx = (minX + maxX) / 2;
      int mz = (minZ + maxZ) / 2;
      int floor = shackFrame(f, mx, mz, base, x0, z0, out, false);
      at(out, x0, z0, mx, mz, f, -2, -1, floor + 1, Material.BED_HEAD, way(f, 2) | 14 << 2);
      at(out, x0, z0, mx, mz, f, -1, -1, floor + 1, Material.BED_FOOT, way(f, 2) | 14 << 2);
      at(out, x0, z0, mx, mz, f, -2, 1, floor + 1, Material.BARREL, -1);
      at(out, x0, z0, mx, mz, f, -1, 1, floor + 1, Material.CHEST, way(f, 3));
      at(out, x0, z0, mx, mz, f, -1, 0, floor + 4, Material.LANTERN_HANGING, -1);
      // (On the porch a crate of the catch.)
      at(out, x0, z0, mx, mz, f, 1, 1, floor + 1, Material.BARREL, -1);
   }

   /** The cove's shacks' and tavern's deck: so far over the ground at the plot's base. */
   static final int SHACK_DECK = 3;

   /**
    * A shack's frame (1f.25; docs/COVES.md, from Norwegian rorbuer, Newfoundland fishing stages and Tai O's stilt houses),
    * in the piece's frame (a toward the sea, -3 to 3; b across, -3 to 3): a deck SHACK_DECK over the sand on log stilts
    * (ChunkLayout.stiltsDown runs them and the ladder down to the real ground); a plank room five wide and four deep (a -3
    * to 0), its walls spruce patched with dark oak, stripped-log corners, a door to the sea, windows in its sides (a
    * shack's front too; a tavern's front is an open bar, its own); a pitched roof of wooden stairs from a block out at the
    * sides, its ridge a log running to the sea, the gable ends filled, over a porch two deep on two fence posts with a
    * rail (a tavern's porch rails only at its sides); a ladder up the sea front; nets drying over the rail and under the
    * eaves, barrels between the stilts. The patches are chosen from the block's place in the piece, so its chunks agree.
    * The deck's height.
    */
   private static int shackFrame(int f, int mx, int mz, int base, int x0, int z0, List<ChunkWork.Block> out, boolean tavern) {
      int floor = base + SHACK_DECK;
      // The stilts (dock posts) under the room's corners and middle and the porch's front, one under the ladder's top.
      int[][] stilts = {{-3, -2}, {-3, 0}, {-3, 2}, {0, -2}, {0, 2}, {2, -2}, {2, 0}, {2, 2}};
      for (int[] s : stilts) {
         for (int k = base + 1; k < floor; k++) {
            at(out, x0, z0, mx, mz, f, s[0], s[1], k, Material.DOCK_POST, -1);
         }
      }

      for (int a = -3; a <= 2; a++) {
         for (int b = -2; b <= 2; b++) {
            at(out, x0, z0, mx, mz, f, a, b, floor, Material.TIMBER, -1);
         }
      }

      // The room's walls.
      for (int a = -3; a <= 0; a++) {
         for (int b = -2; b <= 2; b++) {
            boolean edge = a == -3 || a == 0 || Math.abs(b) == 2;
            boolean corner = (a == -3 || a == 0) && Math.abs(b) == 2;
            for (int k = 1; k <= 3 && edge; k++) {
               boolean door = a == 0 && b == 0 && k <= 2;
               boolean window = k == 2 && (Math.abs(b) == 2 && a == -1 || !tavern && a == 0 && b == 1);
               boolean bar = tavern && a == 0 && Math.abs(b) == 1 && k <= 2;
               if (door) {
                  at(out, x0, z0, mx, mz, f, a, b, floor + k, k == 1 ? Material.DOOR_LOWER : Material.DOOR_UPPER, way(f, 0));
               } else if (bar) {
                  // (The tavern's bar: a cask for its counter, open over it.)
                  if (k == 1) {
                     at(out, x0, z0, mx, mz, f, a, b, floor + k, Material.BARREL, -1);
                  }
               } else {
                  at(out, x0, z0, mx, mz, f, a, b, floor + k, corner ? Material.TIMBER_POST : window ? Material.WINDOW : plank(mx, mz, a, b, k), -1);
               }
            }
         }
      }

      // The gable ends, a small window in the front's.
      for (int a : new int[]{-3, 0}) {
         for (int b = -1; b <= 1; b++) {
            boolean window = a == 0 && b == 0;
            at(out, x0, z0, mx, mz, f, a, b, floor + 4, window ? Material.WINDOW : plank(mx, mz, a, b, 4), -1);
         }
      }

      // The roof: from the eaves a block out at each side up to the ridge log (level with the stairs' tops), over the room
      // and the porch; dark oak on a shack, spruce on the tavern, a few boards of the other.
      Material roof = tavern ? Material.ROOF_SPRUCE : Material.ROOF_DARKWOOD;
      Material patch = tavern ? Material.ROOF_DARKWOOD : Material.ROOF_SPRUCE;
      for (int a = -3; a <= 2; a++) {
         for (int b = -3; b <= 3; b++) {
            int y = floor + (b == 0 ? 5 : 6 - Math.abs(b));
            if (b == 0) {
               at(out, x0, z0, mx, mz, f, a, b, y, Material.LOG_STACK, f);
            } else {
               Material m = Math.floorMod(a * 5 + b * 3 + mx * 7 + mz * 13, 6) == 0 ? patch : roof;
               at(out, x0, z0, mx, mz, f, a, b, y, m, Material.Shape.STAIRS, b < 0 ? way(f, 1) : way(f, 3));
            }
         }
      }

      // The porch: two fence posts up to the eaves, a rail (the front's left open on the tavern for its benches), the
      // way to the ladder open.
      for (int k = 1; k <= 3; k++) {
         at(out, x0, z0, mx, mz, f, 2, -2, floor + k, Material.TENT_POLE, -1);
         at(out, x0, z0, mx, mz, f, 2, 2, floor + k, Material.TENT_POLE, -1);
      }

      at(out, x0, z0, mx, mz, f, 1, -2, floor + 1, Material.TIMBER_RAIL, -1);
      at(out, x0, z0, mx, mz, f, 1, 2, floor + 1, Material.TIMBER_RAIL, -1);
      if (!tavern) {
         at(out, x0, z0, mx, mz, f, 2, -1, floor + 1, Material.TIMBER_RAIL, -1);
         at(out, x0, z0, mx, mz, f, 2, 1, floor + 1, Material.TIMBER_RAIL, -1);
         // (A net drying over the rail.)
         at(out, x0, z0, mx, mz, f, 2, -1, floor + 2, Material.COBWEB, -1);
      }

      for (int k = base + 1; k <= floor; k++) {
         at(out, x0, z0, mx, mz, f, 3, 0, k, Material.LADDER, f);
      }

      // A net hung under the eaves on one side, barrels and a net between the stilts.
      int s = Math.floorMod(mx + mz, 2) == 0 ? 3 : -3;
      at(out, x0, z0, mx, mz, f, -2, s, floor + 2, Material.COBWEB, -1);
      at(out, x0, z0, mx, mz, f, -2, -1, base + 1, Material.BARREL, -1);
      at(out, x0, z0, mx, mz, f, -1, -1, base + 1, Material.BARREL, -1);
      at(out, x0, z0, mx, mz, f, -1, 1, base + 1, Material.COBWEB, -1);
      return floor;
   }

   /** A shack's wall board: spruce, here and there dark oak (from its place in the piece, so its chunks agree). */
   private static Material plank(int mx, int mz, int a, int b, int k) {
      return Math.floorMod(a * 7 + b * 13 + k * 5 + mx * 3 + mz * 11, 5) == 0 ? Material.WRECK : Material.TIMBER;
   }

   private static void put(List<ChunkWork.Block> out, int x0, int z0, int x, int y, int z, Material m, int facing) {
      if (x >= x0 && x <= x0 + 15 && z >= z0 && z <= z0 + 15) {
         out.add(new ChunkWork.Block(x, y, z, m, Material.Shape.FULL, facing));
      }
   }
}
