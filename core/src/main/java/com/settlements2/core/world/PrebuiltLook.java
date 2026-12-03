/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * ChatGPT's own prebuilt landmarks in the town's look (the user's 29th list, 1a.7: "rework the block palletes of chatgpt
 * made structures, this includes the floor blocks aswell, do this for only the new prebuilt chatgpt structures for now";
 * their picks of 2026-11-10, docs/picks/list29-1a7-1a29.json: "Both", "Patterned by room", "Town landmarks").
 * <ul>
 * <li>Matching and texturing: a template's masonry (stone bricks in temperate and cold lands, sandstone in hot ones) made
 * the town wall's own stone (Style.walls: its three blocks mixed as the town walls are, its slab, stairs and wall), so a
 * landmark in a cobblestone or tuff town is of cobblestone or tuff, weathered. The woods stay the climate's (a town has no
 * wood of its own: Palette's houses take theirs from the climate); calcite, dark oak, the hot lands' brick trim and roofs,
 * polished deepslate and deepslate tiles are left as they are. Pillagers' towns (Style.DARK) keep the templates' own.</li>
 * <li>Floors by room: each room's floor (the plain block the walked floor is made of, under a roof) laid again as a border
 * along its walls and a fill: homes and shops worn planks with a stripped-log border, halls stone flags, workshops packed
 * mud, coarse dirt and cobble; upper storeys always planks (their underside is the ceiling below). A floor already of more
 * than one block (ChatGPT's own patterns), gravel, hay or water is left. No andesite, diorite or granite (Palette).</li>
 * </ul>
 * Pure: the block names (no namespace) in and out; the game's processor (neoforge TownLook) sets the blocks, keeping each
 * one's shape and facing, and rolls each block's mix from its place in the world, so a template cut over chunks matches.
 * Keep the stones in step with Palette.STONES.
 */
public final class PrebuiltLook {
   private PrebuiltLook() {
   }

   /** What a building's ground floor is laid as. */
   public enum Room {
      HOME,
      HALL,
      WORK,
      /** Open works (yards, slips, frames, plots): their stone matched, their ground left. */
      NONE
   }

   /**
    * ChatGPT's own prebuilt kinds (docs/CHATGPT-MERGE.md, its packs of 2026-10-29 to 10-31), by template id start; the
    * `<kind>_<w>x<d>` ones are our own landmarks (ChatGPT furnished some), and the pillagers', pirates' and the mansions are
    * not town landmarks: none of those is changed.
    */
   private static final Map<String, Room> KINDS = new java.util.LinkedHashMap<>();

   static {
      for (String k : new String[]{"grocer_", "wool_shop_", "bookseller_", "map_shop_", "map_emporium_", "weaver_", "farmer_", "shepherd_",
         "librarian_house_", "mage_tower_", "ferryhouse_", "net_shop_"}) {
         KINDS.put(k, Room.HOME);
      }

      for (String k : new String[]{"librarian_reading_hall_", "customs_house_", "weighhouse_", "harbourmaster_", "fish_market_", "washhouse_",
         "village_pavilion_", "lighthouse_"}) {
         KINDS.put(k, Room.HALL);
      }

      for (String k : new String[]{"carpenter_", "smokehouse_", "ropewalk_", "warehouse_", "stable_", "mine_entrance_"}) {
         KINDS.put(k, Room.WORK);
      }

      for (String k : new String[]{"shipyard_", "harbour_crane_", "building_site_", "latrine_", "midden_", "tree_farm_", "well_"}) {
         KINDS.put(k, Room.NONE);
      }
   }

   /** The id without its namespace. */
   private static String bare(String id) {
      return id.substring(id.indexOf(':') + 1);
   }

   /** How the template `id` is reworked; null: it is not one of ChatGPT's town landmarks. */
   public static Room room(String id) {
      String b = bare(id);
      for (Map.Entry<String, Room> e : KINDS.entrySet()) {
         if (b.startsWith(e.getKey())) {
            return e.getValue();
         }
      }

      return null;
   }

   /** The template's climate from its id's ending. */
   public static Style.Climate climate(String id) {
      return id.endsWith("_cold") ? Style.Climate.COLD : id.endsWith("_hot") ? Style.Climate.HOT : Style.Climate.TEMPERATE;
   }

   /** A wall stone: its mix (`a` percent the first, `b` the second, the rest the third), slab, stairs and wall. */
   record Stone(String first, String second, String third, int a, int b, String slab, String stairs, String wall) {
      String at(int roll) {
         return roll < this.a ? this.first : roll < this.a + this.b ? this.second : this.third;
      }
   }

   /** The town walls' stones by climate and Style.walls (Palette.STONES' mains). */
   static final Stone[][] STONES = {
      {
         new Stone("stone_bricks", "mossy_stone_bricks", "cracked_stone_bricks", 72, 14, "stone_brick_slab", "stone_brick_stairs", "stone_brick_wall"),
         new Stone("cobblestone", "mossy_cobblestone", "stone", 68, 20, "cobblestone_slab", "cobblestone_stairs", "cobblestone_wall"),
         new Stone("tuff_bricks", "polished_tuff", "chiseled_tuff_bricks", 74, 18, "tuff_brick_slab", "tuff_brick_stairs", "tuff_brick_wall")
      },
      {
         new Stone("deepslate_bricks", "cracked_deepslate_bricks", "deepslate_tiles", 70, 16, "deepslate_brick_slab", "deepslate_brick_stairs",
            "deepslate_brick_wall"),
         new Stone("stone_bricks", "cracked_stone_bricks", "cobblestone", 72, 18, "stone_brick_slab", "stone_brick_stairs", "stone_brick_wall"),
         new Stone("cobbled_deepslate", "deepslate_bricks", "deepslate_tiles", 66, 20, "cobbled_deepslate_slab", "cobbled_deepslate_stairs",
            "cobbled_deepslate_wall")
      },
      {
         new Stone("sandstone", "cut_sandstone", "smooth_sandstone", 70, 18, "sandstone_slab", "sandstone_stairs", "sandstone_wall"),
         new Stone("smooth_sandstone", "sandstone", "cut_sandstone", 70, 18, "smooth_sandstone_slab", "smooth_sandstone_stairs", "sandstone_wall"),
         new Stone("red_sandstone", "cut_red_sandstone", "smooth_red_sandstone", 70, 18, "red_sandstone_slab", "red_sandstone_stairs",
            "red_sandstone_wall")
      }
   };

   /** The templates' masonry: temperate and cold stone bricks, hot sandstone; their slabs, stairs and walls. */
   private static final Pattern BRICK = Pattern.compile("^(mossy_|cracked_)?stone_bricks$");
   private static final Pattern BRICK_PART = Pattern.compile("^(mossy_)?stone_brick_(slab|stairs|wall)$");
   private static final Pattern SAND = Pattern.compile("^(cut_|smooth_)?sandstone$");
   private static final Pattern SAND_PART = Pattern.compile("^(cut_|smooth_)?sandstone_(slab|stairs|wall)$");

   /** A floor laid: its fill (`a` percent the first, `b` the second, the rest the third) and its border. */
   record Floor(String first, String second, String third, int a, int b, String border, boolean log) {
      String at(int roll) {
         return roll < this.a ? this.first : roll < this.a + this.b ? this.second : this.third;
      }
   }

   /** The floors by room and climate (temperate, cold, hot). */
   static final Floor[][] FLOORS = {
      { // HOME: worn planks, a stripped-log border (each climate's beam wood)
         new Floor("spruce_planks", "stripped_spruce_wood", "spruce_planks", 78, 22, "stripped_dark_oak_log", true),
         new Floor("dark_oak_planks", "stripped_dark_oak_wood", "dark_oak_planks", 78, 22, "stripped_spruce_log", true),
         new Floor("acacia_planks", "stripped_acacia_wood", "acacia_planks", 78, 22, "stripped_acacia_log", true)
      },
      { // HALL: stone flags
         new Floor("stone", "smooth_stone", "cobblestone", 50, 30, "stone_bricks", false),
         new Floor("polished_deepslate", "deepslate_tiles", "cobbled_deepslate", 50, 30, "deepslate_bricks", false),
         new Floor("smooth_sandstone", "cut_sandstone", "sandstone", 50, 30, "cut_red_sandstone", false)
      },
      { // WORK: beaten earth and cobble
         new Floor("packed_mud", "coarse_dirt", "cobblestone", 55, 25, "cobblestone", false),
         new Floor("packed_mud", "cobbled_deepslate", "coarse_dirt", 45, 35, "cobbled_deepslate", false),
         new Floor("packed_mud", "mud_bricks", "coarse_dirt", 50, 30, "mud_bricks", false)
      }
   };

   /** The plain blocks a walked floor is made of (a floor of anything else is left). */
   private static final Pattern PLAIN = Pattern.compile(
      "^((spruce|oak|dark_oak|birch|acacia|jungle|mangrove|cherry)_planks|(mossy_|cracked_)?stone_bricks|polished_deepslate|cobbled_deepslate"
         + "|deepslate_(bricks|tiles)|(cut_|smooth_)?sandstone|smooth_stone|stone|cobblestone|bricks|mud_bricks|packed_mud)$");
   /** Building blocks: a cell under one of these is not a walked floor (furniture, carpets, stairs as seats are). */
   private static final Pattern STRUCTURE = Pattern.compile(
      "^(.*_planks|.*bricks|.*_log|.*_wood|.*_tiles|stone|cobblestone|.*deepslate|.*sandstone|calcite|.*terracotta|.*_wool|glass|.*mud|.*tuff|"
         + "smooth_stone|dirt|grass_block|coarse_dirt|sand|gravel|water)$");

   /** A template's floors: each laid cell's role by its place (x, y, z of the template, unturned). */
   public static final class Floors {
      /** Role: 0 fill, 1 border along x, 2 border along z, 3 corner; and its room (Room ordinal, +8 upper storey). */
      final Map<Long, Integer> cells = new HashMap<>();
      /** The ground storey's floor level (template y), or -1. */
      public int ground = -1;

      /** How many cells are laid again. */
      public int size() {
         return this.cells.size();
      }

      static long key(int x, int y, int z) {
         return ((long)x & 0xFFFFF) << 40 | ((long)y & 0xFFFFF) << 20 | (long)z & 0xFFFFF;
      }
   }

   /** The template's blocks: name at x, y, z (null for air or nothing). */
   public interface Blocks {
      String at(int x, int y, int z);
   }

   /** The floors of template `id` (sx by sy by sz). */
   public static Floors floors(String id, Blocks b, int sx, int sy, int sz) {
      Floors f = new Floors();
      Room room = room(id);
      if (room == null || room == Room.NONE) {
         return f;
      }

      boolean[] floor = new boolean[sx * sy * sz];
      for (int y = 0; y < sy - 1; y++) {
         for (int z = 0; z < sz; z++) {
            for (int x = 0; x < sx; x++) {
               String n = b.at(x, y, z);
               String up = b.at(x, y + 1, z);
               if (n == null || !PLAIN.matcher(n).matches() || up != null && STRUCTURE.matcher(up).matches()) {
                  continue;
               }

               boolean roofed = false;
               for (int yy = y + 2; yy < sy && !roofed; yy++) {
                  String o = b.at(x, yy, z);
                  roofed = o != null && !LOOSE.matcher(o).matches();
               }

               // (Walled on all four sides at head height: porches, arcades and open sheds are not rooms.)
               floor[(y * sz + z) * sx + x] = roofed && walled(b, x, y + 1, z, 1, 0, sx, sz) && walled(b, x, y + 1, z, -1, 0, sx, sz)
                  && walled(b, x, y + 1, z, 0, 1, sx, sz) && walled(b, x, y + 1, z, 0, -1, sx, sz);
            }
         }
      }

      // Rooms: floor cells joined side by side on one level.
      boolean[] seen = new boolean[floor.length];
      List<int[]> rooms = new java.util.ArrayList<>();
      List<List<int[]>> cellsOf = new java.util.ArrayList<>();
      for (int i = 0; i < floor.length; i++) {
         if (!floor[i] || seen[i]) {
            continue;
         }

         List<int[]> cells = new java.util.ArrayList<>();
         ArrayDeque<Integer> q = new ArrayDeque<>();
         q.add(i);
         seen[i] = true;
         while (!q.isEmpty()) {
            int c = q.poll();
            int x = c % sx;
            int z = c / sx % sz;
            int y = c / (sx * sz);
            cells.add(new int[]{x, y, z});
            int[][] near = {{x + 1, z}, {x - 1, z}, {x, z + 1}, {x, z - 1}};
            for (int[] n : near) {
               if (n[0] >= 0 && n[0] < sx && n[1] >= 0 && n[1] < sz) {
                  int j = (y * sz + n[1]) * sx + n[0];
                  if (floor[j] && !seen[j]) {
                     seen[j] = true;
                     q.add(j);
                  }
               }
            }
         }

         // (One plain block, mostly: ChatGPT's own patterned floors are left.)
         Map<String, Integer> count = new HashMap<>();
         for (int[] c : cells) {
            count.merge(b.at(c[0], c[1], c[2]), 1, Integer::sum);
         }

         int most = count.values().stream().max(Integer::compare).orElse(0);
         if (cells.size() >= 6 && most * 100 >= cells.size() * 80) {
            cellsOf.add(cells);
            rooms.add(new int[]{cells.get(0)[1]});
         }
      }

      int lowest = Integer.MAX_VALUE;
      for (int[] r : rooms) {
         lowest = Math.min(lowest, r[0]);
      }

      f.ground = lowest == Integer.MAX_VALUE ? -1 : lowest;
      for (List<int[]> cells : cellsOf) {
         java.util.Set<Long> in = new java.util.HashSet<>();
         for (int[] c : cells) {
            in.add(Floors.key(c[0], c[1], c[2]));
         }

         int y = cells.get(0)[1];
         int kind = y <= lowest + 2 ? room.ordinal() : 8 + room.ordinal();
         for (int[] c : cells) {
            boolean ex = !in.contains(Floors.key(c[0] + 1, y, c[2])) || !in.contains(Floors.key(c[0] - 1, y, c[2]));
            boolean ez = !in.contains(Floors.key(c[0], y, c[2] + 1)) || !in.contains(Floors.key(c[0], y, c[2] - 1));
            // (An edge on the east or west runs north-south: along z.)
            int role = ex && ez ? 3 : ex ? 2 : ez ? 1 : 0;
            f.cells.put(Floors.key(c[0], y, c[2]), role | kind << 2);
         }
      }

      return f;
   }

   /** Small things that make no wall: a room's side is anything else (walls, doors, windows, counters, fences). */
   private static final Pattern LOOSE = Pattern.compile(
      ".*(torch|flower|carpet|lantern|candle|button|sign|banner|rail|pressure_plate|grass|fern|poppy|dandelion|tulip|sapling|vine|chain|snow).*");

   /** Whether a wall stands from x, y, z on in the direction dx, dz. */
   private static boolean walled(Blocks b, int x, int y, int z, int dx, int dz, int sx, int sz) {
      for (int i = 1; x + i * dx >= 0 && x + i * dx < sx && z + i * dz >= 0 && z + i * dz < sz; i++) {
         String n = b.at(x + i * dx, y, z + i * dz);
         if (n != null && !LOOSE.matcher(n).matches()) {
            return true;
         }

         // (Or an opening in a wall: a lintel, a full building block, over it within four.)
         for (int up = 1; up <= 4; up++) {
            String o = b.at(x + i * dx, y + up, z + i * dz);
            if (o != null && STRUCTURE.matcher(o).matches()) {
               return true;
            }
         }
      }

      return false;
   }

   /** A block's roll for the mixes, 0 to 99, from its place in the world. */
   public static int roll(int x, int y, int z) {
      long h = x * 0x9E3779B97F4A7C15L ^ y * 0xC2B2AE3D27D4EB4FL ^ z * 0x165667B19E3779F9L;
      h ^= h >>> 29;
      h *= 0xBF58476D1CE4E5B9L;
      h ^= h >>> 32;
      return (int)Math.floorMod(h, 100L);
   }

   /**
    * What the block `name` at x, y, z of template `id` (unturned) becomes in a town of `walls` (Style.walls): its new name
    * and, for a log, its axis ("x", "y", "z", of the unturned template), or null to leave it. `roll` is roll(...) of its
    * place in the world.
    */
   public static String[] block(String id, Floors floors, String name, int x, int y, int z, int roll, int walls) {
      Room room = room(id);
      if (room == null || walls < 0 || walls >= 3) {
         return null;
      }

      Style.Climate climate = climate(id);
      Integer cell = floors == null ? null : floors.cells.get(Floors.key(x, y, z));
      if (cell != null) {
         int kind = cell >> 2;
         int r = cell & 3;
         boolean upper = kind >= 8;
         Room laid = upper ? Room.HOME : Room.values()[kind & 7];
         Floor f = FLOORS[laid.ordinal()][climate.ordinal()];
         if (r == 0) {
            return new String[]{f.at(roll), null};
         }

         return new String[]{f.border(), f.log() ? (r == 1 ? "x" : r == 2 ? "z" : "y") : null};
      }

      Stone s = STONES[climate.ordinal()][walls];
      Pattern full = climate == Style.Climate.HOT ? SAND : BRICK;
      Pattern part = climate == Style.Climate.HOT ? SAND_PART : BRICK_PART;
      if (full.matcher(name).matches()) {
         return new String[]{s.at(roll), null};
      }

      var m = part.matcher(name);
      if (m.matches()) {
         String what = m.group(2);
         return new String[]{what.equals("slab") ? s.slab() : what.equals("stairs") ? s.stairs() : s.wall(), null};
      }

      return null;
   }
}
