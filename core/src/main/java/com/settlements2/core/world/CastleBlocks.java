/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import java.util.ArrayList;
import java.util.List;

/**
 * A prebuilt castle's blocks as a whole, unturned, its corner at 0, 0 and its yard at y 0 (the user's word of 2026-10-28,
 * "give me an nbt file for 1 of the castles (any), so i can check it": the smoke run's castle export writes them out as a
 * structure). Each column's ground top comes first, then its blocks in their order (a later one in the same place wins).
 */
public final class CastleBlocks {
   private CastleBlocks() {
   }

   /**
    * The template of that name from the resources, or from a file where the name is a path ending `.s2castle` (the castle
    * export's newest, `core/build/claude/templates`); null where there is none.
    */
   private static CastleTemplate template(String name) {
      if (!name.endsWith(".s2castle")) {
         return CastleTemplate.load(name);
      }

      try (java.io.InputStream in = new java.io.FileInputStream(name)) {
         return CastleTemplate.read(in);
      } catch (java.io.IOException e) {
         return null;
      }
   }

   /** The template's climate, or null where there is no template of that name. */
   public static Style.Climate climate(String name) {
      CastleTemplate t = template(name);
      return t == null ? null : t.climate;
   }

   /**
    * The castles' NBT catalogue (`data/settlements2/castles.tsv`, CastleNbt's export, beside the NBTs the mod carries): by
    * castle name {sx, sy, sz, the yard's height in the NBT}; null where it has no row.
    */
   public static int[] nbtRow(String name) {
      return ROWS.get(name);
   }

   /**
    * The mod's word on which castles it carries the NBT of (by name), for ChunkLayout to lay them from it; null in the
    * planner's own runs, its benches and tests: every castle laid the old way. Set by the mod as it starts.
    */
   public static volatile java.util.function.Predicate<String> CASTLE_NBT = null;
   /** Whether each castle piece carries the old way's blocks to compare with (the smoke's check). */
   public static volatile boolean CASTLE_CHECK = false;

   private static final java.util.Map<String, int[]> ROWS = rows();

   private static java.util.Map<String, int[]> rows() {
      java.util.Map<String, int[]> out = new java.util.HashMap<>();
      try (java.io.InputStream in = CastleBlocks.class.getResourceAsStream("/data/settlements2/castles.tsv")) {
         if (in == null) {
            return out;
         }

         for (String line : new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8).split("\r?\n")) {
            String[] f = line.split("	");
            if (line.startsWith("#") || f.length < 7) {
               continue;
            }

            String name = f[0].substring(f[0].lastIndexOf('/') + 1);
            out.put(name, new int[]{Integer.parseInt(f[3]), Integer.parseInt(f[4]), Integer.parseInt(f[5]), Integer.parseInt(f[6])});
         }
      } catch (java.io.IOException | RuntimeException e) {
         throw new IllegalStateException("castles.tsv", e);
      }

      return out;
   }

   /** The prebuilt castles' names (each a template in the resources): market towns' and towns' 36, cities' and capitals' 6. */
   public static final List<String> NAMES = names();

   private static List<String> names() {
      List<String> all = new ArrayList<>();
      for (String tier : new String[]{"market_town", "town"}) {
         for (String shape : new String[]{"square", "oblong", "polygon"}) {
            for (String size : new String[]{"", "-small"}) {
               for (String climate : new String[]{"temperate", "cold", "hot"}) {
                  all.add(tier + "-" + shape + size + "-" + climate);
               }
            }
         }
      }

      for (String tier : new String[]{"city", "capital"}) {
         for (String climate : new String[]{"temperate", "cold", "hot"}) {
            all.add(tier + "-plan-" + climate);
         }
      }

      return List.copyOf(all);
   }

   /**
    * A prebuilt castle as it is placed, turned `turn` quarter turns, its turned box's corner at 0, 0 and its yard at y 0,
    * without its ground (its columns stay the template's, listed apart): its blocks in their order (a later one in the
    * same place wins), things and name boards; its turned size and front, climate, the lord's colour it was made with
    * and its roofing. For the castle NBT export (the user's pick of 2026-11-05, "Castles become NBT like mansions").
    */
   public record Laid(List<ChunkWork.Block> blocks, List<ChunkWork.Thing> things, List<ChunkWork.Board> boards, List<ChunkWork.Column> columns,
      int w, int d, int front, Style.Climate climate, int lord, Material roofing) {
   }

   /** The castle of that name laid (see Laid), or null where there is no template of that name. */
   public static Laid laid(String name, int turn) {
      CastleTemplate t = template(name);
      if (t == null) {
         return null;
      }

      List<ChunkWork.Block> blocks = new ArrayList<>();
      List<ChunkWork.Thing> things = new ArrayList<>();
      List<ChunkWork.Board> boards = new ArrayList<>();
      List<ChunkWork.Column> columns = new ArrayList<>();
      for (int cx = 0; cx * 16 < t.w(turn); cx++) {
         for (int cz = 0; cz * 16 < t.d(turn); cz++) {
            ChunkWork work = new ChunkWork(cx, cz);
            t.place(0, 0, 0, turn, work);
            blocks.addAll(work.blocks);
            things.addAll(work.things);
            boards.addAll(work.boards);
            columns.addAll(work.columns);
         }
      }

      return new Laid(blocks, things, boards, columns, t.w(turn), t.d(turn), t.front(turn), t.climate, t.lord(), t.roofing());
   }

   public static List<ChunkWork.Block> of(String name) {
      CastleTemplate t = template(name);
      List<ChunkWork.Block> got = new ArrayList<>();
      for (int cx = 0; cx * 16 < t.w; cx++) {
         for (int cz = 0; cz * 16 < t.d; cz++) {
            ChunkWork work = new ChunkWork(cx, cz);
            t.place(0, 0, 0, 0, work);
            for (ChunkWork.Column c : work.columns) {
               if (c.top() != Material.AIR && c.top() != Material.NATURAL) {
                  got.add(new ChunkWork.Block(c.x(), c.y(), c.z(), c.top()));
               }
            }

            got.addAll(work.blocks);
         }
      }

      return got;
   }
}
