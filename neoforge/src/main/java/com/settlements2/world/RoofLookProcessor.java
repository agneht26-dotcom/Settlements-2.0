/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.world;

import com.settlements2.Settlements2;
import com.settlements2.core.world.RoofLook;
import java.io.IOException;
import java.io.InputStream;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessorType;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;

/**
 * A prebuilt landmark's roof and gable trim in the roof of the houses round it (core's RoofLook says which and why: the 38th
 * list's 1j.10 and 1j.13). The roof's cells are found once per template from its NBT (read from the mod's resources) and kept;
 * the blocks keep their shape and facing.
 */
final class RoofLookProcessor extends StructureProcessor {
   private static final ConcurrentHashMap<String, Set<Long>> CELLS = new ConcurrentHashMap<>();
   private final String target;
   private final Set<Long> cells;

   /** For template `id` (with its namespace) in `mode`. */
   RoofLookProcessor(String id, RoofLook.Mode mode) {
      this.target = RoofLook.target(id, mode);
      this.cells = CELLS.computeIfAbsent(id, RoofLookProcessor::read);
   }

   /** The roof's cells of template `id`, from its NBT; none where it cannot be read. */
   private static Set<Long> read(String id) {
      String bare = id.substring(id.indexOf(':') + 1);
      try (InputStream in = RoofLookProcessor.class.getResourceAsStream("/data/settlements2_prebuilt/structure/" + bare + ".nbt")) {
         if (in != null) {
            CompoundTag tag = NbtIo.readCompressed(in, NbtAccounter.unlimitedHeap());
            ListTag size = tag.getList("size", Tag.TAG_INT);
            int sx = size.getInt(0);
            int sy = size.getInt(1);
            int sz = size.getInt(2);
            ListTag palette = tag.contains("palette") ? tag.getList("palette", Tag.TAG_COMPOUND)
               : tag.getList("palettes", Tag.TAG_LIST).getList(0);
            String[] names = new String[palette.size()];
            for (int i = 0; i < names.length; i++) {
               String n = palette.getCompound(i).getString("Name");
               n = n.substring(n.indexOf(':') + 1);
               names[i] = n.equals("air") || n.equals("cave_air") || n.equals("structure_void") ? null : n;
            }

            String[] grid = new String[sx * sy * sz];
            ListTag blocks = tag.getList("blocks", Tag.TAG_COMPOUND);
            for (int i = 0; i < blocks.size(); i++) {
               CompoundTag b = blocks.getCompound(i);
               ListTag pos = b.getList("pos", Tag.TAG_INT);
               int x = pos.getInt(0);
               int y = pos.getInt(1);
               int z = pos.getInt(2);
               if (x >= 0 && y >= 0 && z >= 0 && x < sx && y < sy && z < sz) {
                  grid[(y * sz + z) * sx + x] = names[b.getInt("state")];
               }
            }

            return RoofLook.cells((x, y, z) -> x < 0 || y < 0 || z < 0 || x >= sx || y >= sy || z >= sz ? null : grid[(y * sz + z) * sx + x], sx, sy, sz);
         }
      } catch (IOException | RuntimeException e) {
         Settlements2.LOGGER.warn("Settlements 2: template {}'s roof could not be read", id, e);
      }

      return Set.of();
   }

   @Override
   public StructureTemplate.StructureBlockInfo processBlock(LevelReader level, BlockPos offset, BlockPos pos, StructureTemplate.StructureBlockInfo own,
      StructureTemplate.StructureBlockInfo placed, StructurePlaceSettings settings) {
      if (placed == null || this.target == null || this.cells.isEmpty()) {
         return placed;
      }

      BlockPos at = own.pos();
      if (!RoofLook.has(this.cells, at.getX(), at.getY(), at.getZ())) {
         return placed;
      }

      ResourceLocation key = BuiltInRegistries.BLOCK.getKey(placed.state().getBlock());
      if (!key.getNamespace().equals("minecraft")) {
         return placed;
      }

      String to = RoofLook.to(key.getPath(), this.target);
      if (to == null) {
         return placed;
      }

      Block block = BuiltInRegistries.BLOCK.get(ResourceLocation.withDefaultNamespace(to));
      if (block == net.minecraft.world.level.block.Blocks.AIR) {
         return placed;
      }

      BlockState s = TownLook.copy(placed.state(), block);
      return new StructureTemplate.StructureBlockInfo(placed.pos(), s, placed.nbt());
   }

   @Override
   protected StructureProcessorType<?> getType() {
      // (Never written out: set by the mod at placing only.)
      return StructureProcessorType.NOP;
   }
}
