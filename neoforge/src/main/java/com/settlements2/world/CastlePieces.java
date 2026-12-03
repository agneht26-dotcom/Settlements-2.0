/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.world;

import com.settlements2.Settlements2;
import com.settlements2.core.world.BuildPlan;
import com.settlements2.core.world.CastleBlocks;
import com.settlements2.core.world.ChunkWork;
import com.settlements2.core.world.Material;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessorType;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;

/**
 * The castles laid in the world from their prebuilt NBT (ChunkWork.CastlePiece; the user's pick of 2026-11-05, "Castles
 * become NBT like mansions": ChatGPT's interiors come back in it). Each NBT is cut once into cells of 16 by 16 of its own
 * columns (the structure processors run over every block of a template for each chunk it is placed in: a capital's
 * castle is some 720 000 blocks over some 200 chunks), and each chunk lays only the cells over it: on the columns the
 * castle owns from the height the town keeps under it up, the lord's cloth (the export's cyan, Castles.EXPORT_LORD) in
 * the settlement's colour, the chests' and barrels' marker loot (CastleNbt.LOOT) filled as the old way filled it.
 */
public final class CastlePieces {
   /** The castles cut lately (a world's few at a time; a capital's cut holds its 720 000 blocks). */
   private static final int KEPT = 8;
   private static final Map<String, Cut> CUTS = new LinkedHashMap<>(16, 0.75f, true) {
      @Override
      protected boolean removeEldestEntry(Map.Entry<String, Cut> eldest) {
         return this.size() > KEPT;
      }
   };
   private static final Map<String, Boolean> CARRIED = new ConcurrentHashMap<>();
   private static final Set<String> WARNED = ConcurrentHashMap.newKeySet();

   /** A castle's NBT cut into cells of 16 by 16 of its columns (i * cellsZ + j; null where a cell has nothing). */
   private record Cut(Vec3i size, int cellsX, int cellsZ, StructureTemplate[] cells) {
   }

   private CastlePieces() {
   }

   /**
    * Whether the mod carries this castle's NBT, of the size its catalogue row says (ChunkLayout.CASTLE_NBT): where not,
    * the castle is laid the old way, a warning in the log.
    */
   public static boolean carried(String name) {
      return CARRIED.computeIfAbsent(name, n -> {
         int[] row = CastleBlocks.nbtRow(n);
         CompoundTag tag = read(n);
         if (row == null || tag == null) {
            Settlements2.LOGGER.warn("Settlements 2: castle {} has {}: laid the old way", n, row == null ? "no row in castles.tsv" : "no NBT in the mod");
            return false;
         }

         ListTag size = tag.getList("size", Tag.TAG_INT);
         boolean fits = size.size() == 3 && size.getInt(0) == row[0] && size.getInt(1) == row[1] && size.getInt(2) == row[2];
         if (!fits) {
            Settlements2.LOGGER.warn("Settlements 2: castle {}'s NBT is {} but castles.tsv says {} x {} x {}: laid the old way", n, size, row[0], row[1], row[2]);
         }

         return fits;
      });
   }

   private static CompoundTag read(String name) {
      try (InputStream in = CastlePieces.class.getResourceAsStream("/data/settlements2_prebuilt/structure/castle/" + name + ".nbt")) {
         return in == null ? null : NbtIo.readCompressed(in, NbtAccounter.unlimitedHeap());
      } catch (IOException e) {
         Settlements2.LOGGER.warn("Settlements 2: castle {}'s NBT could not be read", name, e);
         return null;
      }
   }

   /** The castle's NBT cut into its cells, made once (kept while among the KEPT last used); null where it cannot be read. */
   private static Cut cut(WorldGenLevel level, String name) {
      synchronized (CUTS) {
         Cut c = CUTS.get(name);
         if (c != null) {
            return c;
         }

         long t0 = System.nanoTime();
         CompoundTag tag = read(name);
         if (tag == null) {
            return null;
         }

         ListTag sizeTag = tag.getList("size", Tag.TAG_INT);
         Vec3i size = new Vec3i(sizeTag.getInt(0), sizeTag.getInt(1), sizeTag.getInt(2));
         int nx = (size.getX() + 15) >> 4;
         int nz = (size.getZ() + 15) >> 4;
         ListTag[] blocks = new ListTag[nx * nz];
         ListTag[] entities = new ListTag[nx * nz];
         for (int k = 0; k < nx * nz; k++) {
            blocks[k] = new ListTag();
            entities[k] = new ListTag();
         }

         ListTag all = tag.getList("blocks", Tag.TAG_COMPOUND);
         for (int i = 0; i < all.size(); i++) {
            CompoundTag b = all.getCompound(i);
            ListTag pos = b.getList("pos", Tag.TAG_INT);
            blocks[cell(pos.getInt(0), pos.getInt(2), nx, nz)].add(b);
         }

         ListTag things = tag.getList("entities", Tag.TAG_COMPOUND);
         for (int i = 0; i < things.size(); i++) {
            CompoundTag e = things.getCompound(i);
            ListTag pos = e.getList("blockPos", Tag.TAG_INT);
            entities[cell(pos.getInt(0), pos.getInt(2), nx, nz)].add(e);
         }

         var manager = level.getLevel().getStructureManager();
         StructureTemplate[] cells = new StructureTemplate[nx * nz];
         for (int k = 0; k < nx * nz; k++) {
            if (blocks[k].isEmpty() && entities[k].isEmpty()) {
               continue;
            }

            CompoundTag sub = new CompoundTag();
            sub.put("size", sizeTag.copy());
            for (String key : new String[]{"palette", "palettes"}) {
               if (tag.contains(key)) {
                  sub.put(key, tag.get(key).copy());
               }
            }

            if (tag.contains("DataVersion")) {
               sub.putInt("DataVersion", tag.getInt("DataVersion"));
            }

            sub.put("blocks", blocks[k]);
            sub.put("entities", entities[k]);
            cells[k] = manager.readStructure(sub);
         }

         c = new Cut(size, nx, nz, cells);
         CUTS.put(name, c);
         Settlements2.LOGGER.info("Settlements 2: castle {}'s NBT cut into {} cells ({} blocks) in {} ms", name, nx * nz, all.size(),
            (System.nanoTime() - t0) / 1_000_000);
         return c;
      }
   }

   private static int cell(int x, int z, int nx, int nz) {
      return Math.min(nx - 1, Math.max(0, x >> 4)) * nz + Math.min(nz - 1, Math.max(0, z >> 4));
   }

   /** The castle's part in chunk cx, cz, laid; its containers filled. */
   static void place(WorldGenLevel level, ChunkWork.CastlePiece p, int cx, int cz, BuildPlan plan) {
      String name = p.id().substring(p.id().lastIndexOf('/') + 1);
      Cut cut = cut(level, name);
      if (cut == null) {
         if (WARNED.add(name)) {
            Settlements2.LOGGER.warn("Settlements 2: castle {}'s NBT could not be read: its castle is missing at {}, {}", name, p.x(), p.z());
         }

         return;
      }

      // (Turned about its corner, set from where that corner lands so the turned box's lowest corner is the piece's, as
      // ChunkBuilder sets a prebuilt landmark and CastleNbt's round trip checked.)
      Vec3i s = cut.size();
      int r = p.turn() & 3;
      int ax = p.x() + (r == 1 ? s.getZ() - 1 : r == 2 ? s.getX() - 1 : 0);
      int az = p.z() + (r == 2 ? s.getZ() - 1 : r == 3 ? s.getX() - 1 : 0);
      BlockPos at = new BlockPos(ax, p.y(), az);
      int x0 = cx * 16;
      int z0 = cz * 16;
      Mask mask = new Mask(x0, z0, p.owned(), p.under(), DyeColor.byId(Math.floorMod(p.colour(), 16)));
      StructurePlaceSettings settings = new StructurePlaceSettings().setRotation(Rotation.values()[r]).setRotationPivot(BlockPos.ZERO)
         .setBoundingBox(new BoundingBox(x0, level.getMinBuildHeight(), z0, x0 + 15, level.getMaxBuildHeight(), z0 + 15)).setIgnoreEntities(false)
         .setKnownShape(true).addProcessor(mask).addProcessor(LitCandles.INSTANCE).addProcessor(FrameAnchors.INSTANCE);
      for (int i = 0; i < cut.cellsX(); i++) {
         for (int j = 0; j < cut.cellsZ(); j++) {
            StructureTemplate cell = cut.cells()[i * cut.cellsZ() + j];
            if (cell == null) {
               continue;
            }

            BlockPos a = StructureTemplate.calculateRelativePosition(settings, new BlockPos(i * 16, 0, j * 16)).offset(at);
            BlockPos b = StructureTemplate.calculateRelativePosition(settings, new BlockPos(i * 16 + 15, 0, j * 16 + 15)).offset(at);
            if (Math.max(a.getX(), b.getX()) < x0 || Math.min(a.getX(), b.getX()) > x0 + 15 || Math.max(a.getZ(), b.getZ()) < z0
               || Math.min(a.getZ(), b.getZ()) > z0 + 15) {
               continue;
            }

            cell.placeInWorld(level, at, at, settings, net.minecraft.util.RandomSource.create(p.x() * 341873128712L ^ p.z() * 132897987541L), 2);
         }
      }

      mask.fill(level, plan);
   }

   /**
    * A castle piece's mask: only the chunk's columns the castle owns, from the height the town keeps under it up; the
    * lord's cloth recoloured; the marker loot taken off its containers, to be filled (`fill`).
    */
   private static final class Mask extends StructureProcessor {
      private final int x0;
      private final int z0;
      private final boolean[] owned;
      private final int[] under;
      private final Map<Block, Block> cloth = new HashMap<>();
      private final List<BlockPos> lootAt = new ArrayList<>();
      private final List<String> lootKind = new ArrayList<>();

      Mask(int x0, int z0, boolean[] owned, int[] under, DyeColor colour) {
         this.x0 = x0;
         this.z0 = z0;
         this.owned = owned;
         this.under = under;
         for (String kind : new String[]{"_carpet", "_wool", "_banner", "_wall_banner"}) {
            Block from = BuiltInRegistries.BLOCK.get(ResourceLocation.withDefaultNamespace(DyeColor.CYAN.getName() + kind));
            Block to = BuiltInRegistries.BLOCK.get(ResourceLocation.withDefaultNamespace(colour.getName() + kind));
            if (from != to) {
               this.cloth.put(from, to);
            }
         }
      }

      private boolean keeps(BlockPos pos) {
         int lx = pos.getX() - this.x0;
         int lz = pos.getZ() - this.z0;
         return lx >= 0 && lz >= 0 && lx < 16 && lz < 16 && this.owned[lx * 16 + lz] && pos.getY() >= this.under[lx * 16 + lz];
      }

      @Override
      public StructureTemplate.StructureBlockInfo processBlock(LevelReader level, BlockPos offset, BlockPos pos, StructureTemplate.StructureBlockInfo own,
         StructureTemplate.StructureBlockInfo placed, StructurePlaceSettings settings) {
         if (placed == null || !this.keeps(placed.pos())) {
            return null;
         }

         BlockState state = placed.state();
         Block to = this.cloth.get(state.getBlock());
         if (to != null) {
            BlockState t = to.defaultBlockState();
            for (Property<?> p : state.getProperties()) {
               t = copy(t, state, p);
            }

            state = t;
         }

         CompoundTag nbt = placed.nbt();
         if (nbt != null && nbt.getString("LootTable").startsWith(CastleNbt.LOOT)) {
            synchronized (this.lootAt) {
               this.lootAt.add(placed.pos().immutable());
               this.lootKind.add(nbt.getString("LootTable").substring(CastleNbt.LOOT.length()));
            }

            nbt.remove("LootTable");
            nbt.remove("LootTableSeed");
         }

         return state == placed.state() ? placed : new StructureTemplate.StructureBlockInfo(placed.pos(), state, nbt);
      }

      @Override
      public StructureTemplate.StructureEntityInfo processEntity(LevelReader level, BlockPos origin, StructureTemplate.StructureEntityInfo original,
         StructureTemplate.StructureEntityInfo turned, StructurePlaceSettings settings, StructureTemplate template) {
         return turned == null || !this.keeps(turned.blockPos) ? null : turned;
      }

      /** The marker-looted containers laid, filled as the old way filled them (ChunkBuilder's and Treasure's). */
      void fill(WorldGenLevel level, BuildPlan plan) {
         for (int i = 0; i < this.lootAt.size(); i++) {
            BlockPos pos = this.lootAt.get(i);
            String kind = this.lootKind.get(i);
            switch (kind) {
               case "treasury" -> Treasure.fill(level, pos, Material.LOOT_TREASURY, plan);
               case "records" -> Treasure.fill(level, pos, Material.LOOT_RECORDS, plan);
               case "crypt" -> ChunkBuilder.loot(level, pos, Material.LOOT_CRYPT);
               case "food" -> ChunkBuilder.food(level, pos);
               case "supplies" -> ChunkBuilder.supplies(level, pos);
               default -> {
                  if (kind.startsWith("camp_")) {
                     ChunkBuilder.loot(level, pos, Integer.parseInt(kind.substring(5)));
                  } else if (WARNED.add("loot " + kind)) {
                     Settlements2.LOGGER.warn("Settlements 2: a castle container at {} has an unknown loot kind {}: left empty", pos, kind);
                  }
               }
            }
         }
      }

      @Override
      protected StructureProcessorType<?> getType() {
         return StructureProcessorType.NOP;
      }
   }

   private static <T extends Comparable<T>> BlockState copy(BlockState to, BlockState from, Property<T> p) {
      return to.hasProperty(p) ? to.setValue(p, from.getValue(p)) : to;
   }

   // ------------------------------------------------------------------ the smoke's check

   private static final Map<String, Integer> CHECKED = new TreeMap<>();
   /** The stones each mix was seen to lay, over all the checks (CastleNbt.mix). */
   private static final Map<String, Set<Object>> MIXES = new HashMap<>();
   private static final int[] CHECK_TOTALS = new int[5];
   /** What only joins a block to its neighbours (fences, walls, panes, bars, stairs' corners) or lights it (candles). */
   private static final Set<String> JOINS = Set.of("north", "south", "east", "west", "up", "shape", "lit", "in_wall");

   /** Whether two states of one block differ only in how they join their neighbours or are lit (JOINS). */
   private static boolean joinedOnly(BlockState a, BlockState b) {
      if (a.getBlock() != b.getBlock()) {
         return false;
      }

      for (Property<?> p : a.getProperties()) {
         if (!JOINS.contains(p.getName()) && !a.getValue(p).equals(b.getValue(p))) {
            return false;
         }
      }

      return true;
   }

   /**
    * The smoke's check of a castle piece once its chunk is built: what the old way laid on its columns (`check`) against
    * the world, a stone that is only another of its mix and a facing the old way left unturned not counted (CastleNbt's
    * round trip's tolerances); the castle's palette `castle`.
    */
   static void check(WorldGenLevel level, ChunkWork.CastlePiece p, Palette castle, int cx, int cz) {
      Rotation rotation = Rotation.values()[p.turn() & 3];
      Map<String, Integer> differ = new TreeMap<>();
      int n = 0;
      int bad = 0;
      int mixed = 0;
      int unturned = 0;
      int joined = 0;
      // (The last laid at each place: the old way lays some places twice, the later block over the earlier.)
      Map<Long, ChunkWork.Block> last = new LinkedHashMap<>();
      for (ChunkWork.Block b : p.check()) {
         last.put(BlockPos.asLong(b.x(), b.y(), b.z()), b);
      }

      BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
      for (ChunkWork.Block b : last.values()) {
         BlockState want = castle.block(b.material(), b.shape(), b.facing(), b.x(), b.y(), b.z());
         BlockState got = level.getBlockState(pos.set(b.x(), b.y(), b.z()));
         n++;
         if (want.equals(got)) {
            continue;
         }

         boolean mix;
         synchronized (MIXES) {
            mix = CastleNbt.mix(castle, MIXES, b, want, got);
            // (Or another of the mix joined otherwise: a field wall's mossy cobblestone roll, its joins by its neighbours.)
            if (!mix && want.getBlock() != got.getBlock()) {
               BlockState other = got.getBlock().defaultBlockState();
               for (Property<?> q : want.getProperties()) {
                  other = copy(other, want, q);
               }

               mix = joinedOnly(other, got) && CastleNbt.mix(castle, MIXES, b, want, other);
            }
         }

         if (mix) {
            mixed++;
         } else if (rotation != Rotation.NONE && want.rotate(rotation).equals(got)) {
            unturned++;
         } else if (joinedOnly(want, got) || rotation != Rotation.NONE && joinedOnly(want.rotate(rotation), got)
            || want.isAir() && got.getBlock() instanceof net.minecraft.world.level.block.SignBlock) {
            // (Or a sign where the old way laid air: it sets its signs (boards) after its blocks, over that air.)
            joined++;
         } else {
            bad++;
            differ.merge(want.getBlock().getName().getString() + " -> " + got.getBlock().getName().getString(), 1, Integer::sum);
         }
      }

      synchronized (CHECKED) {
         CHECK_TOTALS[0] += n;
         CHECK_TOTALS[1] += bad;
         CHECK_TOTALS[2] += mixed;
         CHECK_TOTALS[3] += unturned;
         CHECK_TOTALS[4] += joined;
         differ.forEach((k, v) -> CHECKED.merge(k, v, Integer::sum));
      }

      if (bad > 0) {
         Settlements2.LOGGER.info("Settlements 2 smoke: castle NBT check {} chunk {}, {} (turn {}): {} of {} blocks differ {}", p.id(), cx, cz, p.turn(), bad, n,
            differ);
      }
   }

   private static final java.util.concurrent.atomic.AtomicLong PLACED_NS = new java.util.concurrent.atomic.AtomicLong();
   private static final java.util.concurrent.atomic.AtomicInteger PLACED = new java.util.concurrent.atomic.AtomicInteger();

   /** A castle piece laid in that long (ns): for the smoke's line. */
   static void timed(long ns) {
      PLACED_NS.addAndGet(ns);
      PLACED.incrementAndGet();
   }

   /** The smoke's check in all: one line; PASSED where no block differed. */
   public static String checked() {
      synchronized (CHECKED) {
         StringBuilder top = new StringBuilder();
         CHECKED.entrySet().stream().sorted(Map.Entry.<String, Integer>comparingByValue().reversed()).limit(10)
            .forEach(e -> top.append(" ").append(e.getValue()).append(" x ").append(e.getKey()).append(";"));
         return String.format("castle NBT check: %d castle chunks laid in %.1f ms each; %d blocks, %d differ (%d more only another stone of the mix, %d the "
            + "old way left unturned, %d only joined or lit otherwise or its signs)%s: %s", PLACED.get(), PLACED_NS.get() / 1e6 / Math.max(1, PLACED.get()), CHECK_TOTALS[0],
            CHECK_TOTALS[1], CHECK_TOTALS[2], CHECK_TOTALS[3], CHECK_TOTALS[4], top, CHECK_TOTALS[0] == 0 ? "NONE CHECKED" : CHECK_TOTALS[1] == 0 ? "PASSED"
            : "FAILED");
      }
   }
}
