/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.world;

import com.settlements2.Settlements2;
import com.settlements2.core.world.ChunkWork;
import com.settlements2.core.world.Material;
import com.settlements2.core.world.Style;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.phys.AABB;

/**
 * 0y.4 step 2 (the user's picks of 2026-11-02, docs/picks/core-0y4-landmarks.json): our procedural landmarks, written as
 * `.s2lm`, made vanilla structure templates. Kept for the nobles' mansion (the user, 2026-11-12: MansionBench writes
 * `core/build/claude/mansion-nbt/*.s2lm`); core's `landmarkExport` that wrote the other kinds went with their builders. Each is built in the smoke world far from spawn
 * through the mod's own palette, name boards and decorations (as ChunkBuilder sets them), its box first filled with
 * structure void so only its own blocks (its air too) are taken, then saved with its entities as
 * `<out>/<kind>_<w>x<d>_<climate>.nbt`, and its catalogue line (Prebuilt's) written to `<out>/landmarks.tsv`.
 * (`gradlew :neoforge:runSmoke -Ps2.landmarkNbt=build/claude/landmarks`.)
 */
public final class LandmarkNbt {
   /** Where the landmarks are built (blocks), far from the smoke world's spawn. */
   private static final int AT = 4096;
   private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;

   private LandmarkNbt() {
   }

   /** Every `.s2lm` in `dir` made a template in `dir/nbt`; the count written. */
   public static int run(ServerLevel level, Path dir) throws IOException {
      Path out = dir.resolve("nbt");
      Files.createDirectories(out);
      List<String> rows = new ArrayList<>();
      List<Path> files;
      try (var list = Files.list(dir)) {
         files = list.filter(p -> p.toString().endsWith(".s2lm")).sorted().toList();
      }

      for (Path file : files) {
         try {
            rows.add(one(level, file, out));
         } catch (RuntimeException e) {
            Settlements2.LOGGER.error("Settlements 2 smoke: landmark {} not made a template", file.getFileName(), e);
         }
      }

      Files.write(out.resolve("landmarks.tsv"), rows, StandardCharsets.UTF_8);
      return rows.size();
   }

   /** The stone-brick blocks and their brick ones. */
   private static final java.util.Map<Block, Block> BRICKS = java.util.Map.of(Blocks.STONE_BRICKS, Blocks.BRICKS, Blocks.CRACKED_STONE_BRICKS,
      Blocks.BRICKS, Blocks.CHISELED_STONE_BRICKS, Blocks.BRICKS, Blocks.MOSSY_STONE_BRICKS, Blocks.BRICKS, Blocks.STONE_BRICK_STAIRS,
      Blocks.BRICK_STAIRS, Blocks.STONE_BRICK_SLAB, Blocks.BRICK_SLAB, Blocks.STONE_BRICK_WALL, Blocks.BRICK_WALL);

   /**
    * The desert nobles' mansion's stone bricks as bricks (the user, 2026-11-03, MF-7: "the desert version uses bricks
    * instead of stone bricks"), their shape and facing kept.
    */
   private static BlockState brick(BlockState state) {
      Block to = BRICKS.get(state.getBlock());
      return to == null ? state : to.withPropertiesOf(state);
   }

   /** One landmark built and saved; its catalogue line. */
   private static String one(ServerLevel level, Path file, Path out) throws IOException {
      String kind = null;
      String climate = null;
      int w = 0;
      int d = 0;
      int base = 0;
      List<ChunkWork.Block> blocks = new ArrayList<>();
      List<ChunkWork.Board> boards = new ArrayList<>();
      List<ChunkWork.Thing> things = new ArrayList<>();
      for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
         String[] f = line.split(" ", 7);
         switch (f[0]) {
            case "L" -> {
               kind = f[1];
               climate = f[2];
               w = Integer.parseInt(f[3]);
               d = Integer.parseInt(f[4]);
               base = Integer.parseInt(f[5]);
            }
            case "B" -> blocks.add(new ChunkWork.Block(Integer.parseInt(f[1]), Integer.parseInt(f[2]), Integer.parseInt(f[3]), Material.valueOf(f[4]),
               Material.Shape.valueOf(f[5]), Integer.parseInt(f[6])));
            case "S" -> boards.add(new ChunkWork.Board(Integer.parseInt(f[1]), Integer.parseInt(f[2]), Integer.parseInt(f[3]), Integer.parseInt(f[4]),
               Boolean.parseBoolean(f[5]), f.length > 6 ? List.of(f[6].split("\\|", -1)) : List.of()));
            case "T" -> things.add(new ChunkWork.Thing(Integer.parseInt(f[1]), Integer.parseInt(f[2]), Integer.parseInt(f[3]), Integer.parseInt(f[4]),
               Integer.parseInt(f[5]), Integer.parseInt(f.length > 6 ? f[6].trim() : "0")));
            default -> {
            }
         }
      }

      int[] lo = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE};
      int[] hi = {Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
      for (ChunkWork.Block b : blocks) {
         grow(lo, hi, b.x(), b.y(), b.z());
      }

      for (ChunkWork.Board b : boards) {
         grow(lo, hi, b.x(), b.y(), b.z());
      }

      for (ChunkWork.Thing t : things) {
         grow(lo, hi, t.x(), t.y(), t.z());
      }

      // Moved so its box's corner is at AT, AT (its heights kept).
      int dx = AT - lo[0];
      int dz = AT - lo[2];
      BlockPos min = new BlockPos(AT, lo[1], AT);
      BlockPos max = new BlockPos(hi[0] + dx, hi[1], hi[2] + dz);
      for (int cx = (min.getX() >> 4) - 1; cx <= (max.getX() >> 4) + 1; cx++) {
         for (int cz = (min.getZ() >> 4) - 1; cz <= (max.getZ() >> 4) + 1; cz++) {
            level.getChunk(cx, cz);
         }
      }

      // The last landmark's entities gone, the box void (one block round it too, so no neighbour is taken for a wall).
      level.getEntities((net.minecraft.world.entity.Entity)null, new AABB(min.getX() - 2, min.getY() - 2, min.getZ() - 2, max.getX() + 3, max.getY() + 3,
         max.getZ() + 3), e -> !(e instanceof net.minecraft.world.entity.player.Player)).forEach(e -> e.discard());
      BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
      for (int x = min.getX() - 1; x <= max.getX() + 1; x++) {
         for (int y = min.getY() - 1; y <= max.getY() + 1; y++) {
            for (int z = min.getZ() - 1; z <= max.getZ() + 1; z++) {
               level.setBlock(pos.set(x, y, z), Blocks.STRUCTURE_VOID.defaultBlockState(), FLAGS);
            }
         }
      }

      Style.Climate c = switch (climate) {
         case "cold" -> Style.Climate.COLD;
         case "hot" -> Style.Climate.HOT;
         default -> Style.Climate.TEMPERATE;
      };
      Palette palette = Palette.of(new Style(c, 0));
      boolean bricks = kind != null && kind.startsWith("mansion") && c == Style.Climate.HOT;
      List<BlockPos> placed = new ArrayList<>();
      for (ChunkWork.Block b : blocks) {
         BlockState state = b.material() == Material.AIR ? Blocks.AIR.defaultBlockState()
            : palette.block(b.material(), b.shape(), b.facing(), b.x(), b.y(), b.z());
         if (state == null) {
            continue;
         }

         if (bricks) {
            state = brick(state);
         }

         BlockPos p = new BlockPos(b.x() + dx, b.y(), b.z() + dz);
         level.setBlock(p, state, FLAGS);
         placed.add(p);
      }

      // Fences, walls, bars and stairs joined to their neighbours (no updates are sent while placing).
      for (BlockPos p : placed) {
         BlockState s = level.getBlockState(p);
         BlockState joined = Block.updateFromNeighbourShapes(s, level, p);
         if (joined != s) {
            level.setBlock(p, joined, FLAGS);
         }
      }

      for (ChunkWork.Board b : boards) {
         Signs.board(level, new ChunkWork.Board(b.x() + dx, b.y(), b.z() + dz, b.facing(), b.hanging(), b.lines()));
      }

      for (ChunkWork.Thing t : things) {
         try {
            Things.place(level, new ChunkWork.Thing(t.kind(), t.x() + dx, t.y(), t.z() + dz, t.facing(), t.item()));
         } catch (RuntimeException e) {
            Settlements2.LOGGER.warn("Settlements 2 smoke: a decoration of {} not set", file.getFileName(), e);
         }
      }

      net.minecraft.core.Vec3i size = new net.minecraft.core.Vec3i(max.getX() - min.getX() + 1, max.getY() - min.getY() + 1, max.getZ() - min.getZ() + 1);
      StructureTemplate template = new StructureTemplate();
      template.fillFromWorld(level, min, size, true, Blocks.STRUCTURE_VOID);
      String name = kind + "_" + w + "x" + d + "_" + ("temperate".equals(climate) ? "normal" : climate);
      NbtIo.writeCompressed(template.save(new CompoundTag()), out.resolve(name + ".nbt"));
      // (Its way in faces north before it is turned: the fixture's street is on that side. The nobles' mansions' street gate
      // is on their south side (MansionBench's street), so they face south: 2.)
      String front = kind != null && kind.startsWith("mansion") ? "2" : "0";
      return "settlements2_prebuilt:" + name + "\t" + kind + "\t" + ("temperate".equals(climate) ? "normal" : climate) + "\t" + size.getX() + "\t"
         + size.getY() + "\t" + size.getZ() + "\t" + (base - lo[1]) + "\t" + front;
   }

   private static void grow(int[] lo, int[] hi, int x, int y, int z) {
      int[] p = {x, y, z};
      for (int e = 0; e < 3; e++) {
         lo[e] = Math.min(lo[e], p[e]);
         hi[e] = Math.max(hi[e], p[e]);
      }
   }
}
