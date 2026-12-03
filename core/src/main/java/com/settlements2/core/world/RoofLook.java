/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import java.util.HashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A prebuilt landmark's roof and its gable trim in the roofs the houses beside it take (the user's 38th list, 1j.13: "fix
 * mismatching block palletes especialy roof block on chatgpt landmarks", and 1j.10, "match the block pallete of roadside
 * inn structures", the pick "Climate's village look": docs/picks/list38-2026-11-14.json). Roofs of the houses
 * (Houses.roofing): dark oak planks inside a town's walls (temperate and cold lands), thatch in villages and hamlets, on
 * roadside inn sites and outside the walls (temperate lands), dark oak where it snows. The templates' own roofs are spruce
 * (ChatGPT's) or dark oak with a stone-brick trim along the gable.
 * <p>
 * The roof is found from the template itself: the highest block of each column, from the fourth layer up, that is a
 * stair, slab or plank of a roof wood (spruce, oak, dark oak, birch) or a stone-brick stair or slab (the trim), a plank
 * only beside such a stair or slab; the stairs and slabs of those blocks directly under them join in. A template of hot
 * lands, a rich copy and the pillagers' and pirates' are left as they are.
 * <p>
 * Pure: names (no namespace) in and out; the game's processor (neoforge RoofLookProcessor) sets the blocks, keeping each
 * one's shape and facing. Marked Prebuilt.VILLAGE or Prebuilt.TOWN after a template's id.
 */
public final class RoofLook {
   private RoofLook() {
   }

   /** Which houses' roofs a template takes. */
   public enum Mode {
      /** Inside a town's walls: dark oak. */
      TOWN,
      /** In a village or hamlet, at a roadside inn, outside the walls: thatch (temperate lands), dark oak (cold). */
      VILLAGE
   }

   /** A kind's ids that stay in dark oak in a village: its churches, halls and works are not thatched. */
   private static final String[] CIVIC = {"church_", "chapel_", "cathedral_", "bell_tower_", "arena_", "guild_hall_", "barracks_", "guardhouse_",
      "lighthouse_", "granary_", "capital_market_hall_", "bathhouse_", "customs_house_", "stable_town_"};
   private static final String[] LEFT = {"pillager_", "pirate_", "castle", "mansion_", "lamp_"};
   private static final Pattern WOOD = Pattern.compile("^(spruce|oak|dark_oak|birch)_(planks|stairs|slab)$");
   private static final Pattern TRIM = Pattern.compile("^stone_brick_(stairs|slab)$");
   /** From this layer up (a template's own y) a block may be a roof's. */
   static final int FROM = 3;

   /** The template's blocks: name at x, y, z (null for air or nothing). */
   public interface Blocks {
      String at(int x, int y, int z);
   }

   private static String bare(String id) {
      return id.substring(id.indexOf(':') + 1);
   }

   /** Whether template `id` (a landmark's) takes a house roof: not hot lands', rich, a pillagers' or pirates' one. */
   public static boolean applies(String id) {
      String b = bare(id);
      if (b.endsWith("_hot") || b.contains("_rich_")) {
         return false;
      }

      for (String k : LEFT) {
         if (b.startsWith(k)) {
            return false;
         }
      }

      return true;
   }

   /** The roof's wood (a name's start, with `_planks`, `_stairs` or `_slab` after) for template `id` in `mode`; null: it is left. */
   public static String target(String id, Mode mode) {
      if (!applies(id)) {
         return null;
      }

      if (mode == Mode.TOWN || bare(id).endsWith("_cold")) {
         return "dark_oak";
      }

      String b = bare(id);
      for (String k : CIVIC) {
         if (b.startsWith(k)) {
            return "dark_oak";
         }
      }

      return "bamboo_mosaic";
   }

   /** The name `name` takes in the roof of `target` (target()'s), or null when it is not a roof wood's. */
   public static String to(String name, String target) {
      Matcher m = WOOD.matcher(name);
      String what;
      if (m.matches()) {
         what = m.group(2);
      } else {
         m = TRIM.matcher(name);
         if (!m.matches()) {
            return null;
         }

         what = m.group(1);
      }

      String made = target.equals("bamboo_mosaic") ? what.equals("planks") ? "bamboo_mosaic" : "bamboo_mosaic_" + what : target + "_" + what;
      return made.equals(name) ? null : made;
   }

   private static long key(int x, int y, int z) {
      return ((long)x & 0xFFFFF) << 40 | ((long)y & 0xFFFFF) << 20 | (long)z & 0xFFFFF;
   }

   private static boolean masonry(String n) {
      return n != null && (n.contains("stone") || n.contains("brick") || n.contains("cobble") || n.contains("deepslate") || n.contains("tuff"));
   }

   private static boolean shaped(String n) {
      return n != null && WOOD.matcher(n).matches() && !n.endsWith("_planks");
   }

   /** The roof's cells of a template (sx by sy by sz): keys of x, y, z of the template, unturned. */
   public static Set<Long> cells(Blocks b, int sx, int sy, int sz) {
      Set<Long> roof = new HashSet<>();
      int[] top = new int[sx * sz];
      for (int z = 0; z < sz; z++) {
         for (int x = 0; x < sx; x++) {
            top[z * sx + x] = -1;
            for (int y = sy - 1; y >= 0; y--) {
               String n = b.at(x, y, z);
               if (n != null) {
                  top[z * sx + x] = y;
                  break;
               }
            }
         }
      }

      for (int z = 0; z < sz; z++) {
         for (int x = 0; x < sx; x++) {
            int y = top[z * sx + x];
            if (y >= FROM && shaped(b.at(x, y, z))) {
               roof.add(key(x, y, z));
            }
         }
      }

      // (A plank beside a roof stair or slab of its layer or the one below: a ridge.)
      Set<Long> planks = new HashSet<>();
      for (int z = 0; z < sz; z++) {
         for (int x = 0; x < sx; x++) {
            int y = top[z * sx + x];
            String n = y >= FROM ? b.at(x, y, z) : null;
            if (n != null && n.endsWith("_planks") && WOOD.matcher(n).matches()) {
               int[][] near = {{x + 1, z}, {x - 1, z}, {x, z + 1}, {x, z - 1}};
               for (int[] p : near) {
                  if (p[0] >= 0 && p[0] < sx && p[1] >= 0 && p[1] < sz && (roof.contains(key(p[0], y, p[1])) || roof.contains(key(p[0], y - 1, p[1])))) {
                     planks.add(key(x, y, z));
                     break;
                  }
               }
            }
         }
      }

      roof.addAll(planks);
      // (The stairs and slabs directly under a roof block: a second course.)
      Set<Long> under = new HashSet<>();
      for (int z = 0; z < sz; z++) {
         for (int x = 0; x < sx; x++) {
            for (int y = FROM; y < sy - 1; y++) {
               if (shaped(b.at(x, y, z)) && roof.contains(key(x, y + 1, z))) {
                  under.add(key(x, y, z));
               }
            }
         }
      }

      roof.addAll(under);
      // (A wood slab or stair capping a chimney or another stone column is no roof: masonry under it, open on three sides.)
      Set<Long> capping = new HashSet<>();
      for (long c : roof) {
         int x = (int)(c >>> 40 & 0xFFFFF), y = (int)(c >>> 20 & 0xFFFFF), z = (int)(c & 0xFFFFF);
         if (masonry(b.at(x, y - 1, z))) {
            int open = 0;
            int[][] near = {{x + 1, z}, {x - 1, z}, {x, z + 1}, {x, z - 1}};
            for (int[] p : near) {
               open += masonry(b.at(p[0], y - 1, p[1])) ? 0 : 1;
            }

            // (And hardly any roof round it: a gable's apex over its stone wall has a ridge and two slopes beside it.)
            int roofed = 0;
            for (int[] p : near) {
               for (int dy = -1; dy <= 1; dy++) {
                  roofed += roof.contains(key(p[0], y + dy, p[1])) ? 1 : 0;
               }
            }

            if (open >= 3 && roofed <= 1) {
               capping.add(c);
            }
         }
      }

      roof.removeAll(capping);
      roof = big(roof);
      // (The stone-brick trim along a gable, only where it touches the wooden roof; a parapet's or a tower's cap is none.)
      for (int pass = 0; pass < 2; pass++) {
         Set<Long> trim = new HashSet<>();
         for (int z = 0; z < sz; z++) {
            for (int x = 0; x < sx; x++) {
               int y = top[z * sx + x];
               String n = y >= FROM ? b.at(x, y, z) : null;
               if (n != null && TRIM.matcher(n).matches()) {
                  int[][] near = {{x + 1, z}, {x - 1, z}, {x, z + 1}, {x, z - 1}};
                  for (int[] p : near) {
                     if (roof.contains(key(p[0], y, p[1])) || roof.contains(key(p[0], y - 1, p[1])) || roof.contains(key(p[0], y + 1, p[1]))) {
                        trim.add(key(x, y, z));
                        break;
                     }
                  }
               }
            }
         }

         roof.addAll(trim);
      }

      return roof;
   }

   /** The roof's cells in parts of MIN or more cells joined side by side or a layer apart: a chimney's cap is no roof. */
   private static Set<Long> big(Set<Long> roof) {
      Set<Long> kept = new HashSet<>();
      Set<Long> seen = new HashSet<>();
      for (long start : roof) {
         if (!seen.add(start)) {
            continue;
         }

         java.util.ArrayDeque<Long> queue = new java.util.ArrayDeque<>();
         java.util.List<Long> part = new java.util.ArrayList<>();
         queue.add(start);
         while (!queue.isEmpty()) {
            long c = queue.poll();
            part.add(c);
            int x = (int)(c >>> 40 & 0xFFFFF), y = (int)(c >>> 20 & 0xFFFFF), z = (int)(c & 0xFFFFF);
            // (Side by side, on this layer or a step up or down: a roof's courses; not on a slant, which a chimney's cap beside a roof has.)
            int[][] near = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
            for (int[] d : near) {
               for (int dy = -1; dy <= 1; dy++) {
                  long k = key(x + d[0], y + dy, z + d[1]);
                  if (roof.contains(k) && seen.add(k)) {
                     queue.add(k);
                  }
               }
            }
            if (roof.contains(key(x, y + 1, z)) && seen.add(key(x, y + 1, z))) {
               queue.add(key(x, y + 1, z));
            }
            if (roof.contains(key(x, y - 1, z)) && seen.add(key(x, y - 1, z))) {
               queue.add(key(x, y - 1, z));
            }
         }

         if (part.size() >= MIN) {
            kept.addAll(part);
         }
      }

      return kept;
   }

   /** The fewest cells of a roof (a chimney's cap has a dozen). */
   static final int MIN = 24;

   /** Whether the cell x, y, z is in `cells`. */
   public static boolean has(Set<Long> cells, int x, int y, int z) {
      return cells.contains(key(x, y, z));
   }
}
