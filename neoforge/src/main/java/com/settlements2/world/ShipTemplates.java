/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.world;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.BannerBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SkullBlock;
import net.minecraft.world.level.block.WallBannerBlock;
import net.minecraft.world.level.block.WallSkullBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessorType;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;

/**
 * Gemini's ships (core Ships, 1a.5 and 1a.47) as they are set in the water: the hold below the water line pumped dry (the
 * templates keep no air, so the sea stood in the hull), and by a villagers' town (the pick "Swap to town's",
 * docs/picks/core-2026-11-07-ships.json) the pirates' black sail cloth white, their skulls gone, their banners plain in
 * the town's colour and their chests holding the town's cargo.
 */
final class ShipTemplates {
   /** Each template's hold: its cells (x, y, z of its own frame) walled in by the hull, layer by layer. */
   private static final Map<String, List<BlockPos>> HOLDS = new ConcurrentHashMap<>();

   private ShipTemplates() {
   }

   /** The cells of `t` (`id`) no way out of to its box's side through its open cells, layer by layer. */
   static List<BlockPos> hold(String id, StructureTemplate t) {
      return HOLDS.computeIfAbsent(id, k -> {
         CompoundTag tag = t.save(new CompoundTag());
         var size = t.getSize();
         int sx = size.getX();
         int sy = size.getY();
         int sz = size.getZ();
         boolean[] solid = new boolean[sx * sy * sz];
         ListTag palette = tag.getList("palette", Tag.TAG_COMPOUND);
         ListTag blocks = tag.getList("blocks", Tag.TAG_COMPOUND);
         for (int i = 0; i < blocks.size(); i++) {
            CompoundTag b = blocks.getCompound(i);
            String name = palette.getCompound(b.getInt("state")).getString("Name");
            if (name.endsWith(":air") || name.endsWith(":water") || name.endsWith(":structure_void")) {
               continue;
            }

            ListTag pos = b.getList("pos", Tag.TAG_INT);
            solid[(pos.getInt(1) * sz + pos.getInt(2)) * sx + pos.getInt(0)] = true;
         }

         List<BlockPos> hold = new ArrayList<>();
         for (int y = 0; y < sy; y++) {
            boolean[] out = new boolean[sx * sz];
            java.util.ArrayDeque<int[]> todo = new java.util.ArrayDeque<>();
            for (int x = 0; x < sx; x++) {
               for (int z = 0; z < sz; z++) {
                  if ((x == 0 || z == 0 || x == sx - 1 || z == sz - 1) && !solid[(y * sz + z) * sx + x]) {
                     out[z * sx + x] = true;
                     todo.add(new int[]{x, z});
                  }
               }
            }

            while (!todo.isEmpty()) {
               int[] c = todo.poll();
               for (int[] n : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                  int x = c[0] + n[0];
                  int z = c[1] + n[1];
                  if (x >= 0 && z >= 0 && x < sx && z < sz && !out[z * sx + x] && !solid[(y * sz + z) * sx + x]) {
                     out[z * sx + x] = true;
                     todo.add(new int[]{x, z});
                  }
               }
            }

            for (int x = 0; x < sx; x++) {
               for (int z = 0; z < sz; z++) {
                  if (!out[z * sx + x] && !solid[(y * sz + z) * sx + x]) {
                     hold.add(new BlockPos(x, y, z));
                  }
               }
            }
         }

         return hold;
      });
   }

   /** The water in `t`'s hold, set at `at` with `settings`, made air (in `box`, this chunk). */
   static void pump(WorldGenLevel level, String id, StructureTemplate t, StructurePlaceSettings settings, BlockPos at, BoundingBox box) {
      for (BlockPos own : hold(id, t)) {
         BlockPos p = StructureTemplate.calculateRelativePosition(settings, own).offset(at);
         if (box.isInside(p) && !level.getFluidState(p).isEmpty() && level.getBlockState(p).is(Blocks.WATER)) {
            level.setBlock(p, Blocks.AIR.defaultBlockState(), 2);
         }
      }
   }

   /** A town's cargo in the chests of its ship (in `box`): barrels' goods, food and trade stuff, by the chest's place. */
   static void cargo(WorldGenLevel level, StructureTemplate t, StructurePlaceSettings settings, BlockPos at, BoundingBox box) {
      var size = t.getSize();
      BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
      for (int x = 0; x < size.getX(); x++) {
         for (int z = 0; z < size.getZ(); z++) {
            for (int y = 0; y < size.getY(); y++) {
               BlockPos w = StructureTemplate.calculateRelativePosition(settings, new BlockPos(x, y, z)).offset(at);
               if (!box.isInside(w)) {
                  continue;
               }

               if (level.getBlockEntity(p.set(w)) instanceof net.minecraft.world.level.block.entity.ChestBlockEntity chest) {
                  chest.setLootTable(null);
                  chest.clearContent();
                  int roll = Math.floorMod(w.getX() * 31 + w.getZ() * 17 + w.getY(), 24);
                  chest.setItem(3, new ItemStack(Items.WHEAT, 8 + roll % 9));
                  chest.setItem(5, new ItemStack(Items.COD, 4 + roll % 5));
                  chest.setItem(11, new ItemStack(roll % 2 == 0 ? Items.WHITE_WOOL : Items.LEATHER, 6 + roll % 7));
                  chest.setItem(13, new ItemStack(Items.BREAD, 3 + roll % 4));
                  chest.setItem(15, new ItemStack(roll % 3 == 0 ? Items.IRON_INGOT : Items.STRING, 2 + roll % 4));
                  if (roll % 4 == 0) {
                     chest.setItem(22, new ItemStack(Items.EMERALD, 1 + roll % 3));
                  }
               }
            }
         }
      }
   }

   /**
    * The town's look on a ship: its black cloth white, no skulls, its banners plain in `colour` (a dye's id); on a dock
    * house (`cloth`) its cyan cloth, the flag, in the colour too (the user, 2026-11-13: "dock flags should match the
    * settlement flags").
    */
   static final class Town extends StructureProcessor {
      private final DyeColor colour;
      private final boolean cloth;

      Town(int colour) {
         this(colour, false);
      }

      Town(int colour, boolean cloth) {
         this.colour = DyeColor.byId(Math.floorMod(colour, 16));
         this.cloth = cloth;
      }

      @Override
      public StructureTemplate.StructureBlockInfo processBlock(LevelReader level, BlockPos offset, BlockPos pos, StructureTemplate.StructureBlockInfo own,
         StructureTemplate.StructureBlockInfo placed, StructurePlaceSettings settings) {
         if (placed == null) {
            return null;
         }

         BlockState s = placed.state();
         if (s.is(Blocks.BLACK_WOOL)) {
            return new StructureTemplate.StructureBlockInfo(placed.pos(), Blocks.WHITE_WOOL.defaultBlockState(), placed.nbt());
         }

         if (this.cloth && s.is(Blocks.CYAN_WOOL)) {
            return new StructureTemplate.StructureBlockInfo(placed.pos(), block(this.colour.getName() + "_wool"), placed.nbt());
         }

         if (s.getBlock() instanceof SkullBlock || s.getBlock() instanceof WallSkullBlock) {
            return null;
         }

         if (s.getBlock() instanceof WallBannerBlock) {
            BlockState b = block(this.colour.getName() + "_wall_banner").setValue(WallBannerBlock.FACING, s.getValue(WallBannerBlock.FACING));
            return new StructureTemplate.StructureBlockInfo(placed.pos(), b, plain(placed.nbt()));
         }

         if (s.getBlock() instanceof BannerBlock) {
            BlockState b = BannerBlock.byColor(this.colour).defaultBlockState().setValue(BannerBlock.ROTATION, s.getValue(BannerBlock.ROTATION));
            return new StructureTemplate.StructureBlockInfo(placed.pos(), b, plain(placed.nbt()));
         }

         return placed;
      }

      private static BlockState block(String name) {
         return BuiltInRegistries.BLOCK.get(ResourceLocation.withDefaultNamespace(name)).defaultBlockState();
      }

      /** A banner's data without its patterns. */
      private static CompoundTag plain(CompoundTag nbt) {
         if (nbt == null) {
            return null;
         }

         CompoundTag c = nbt.copy();
         c.remove("patterns");
         c.remove("Patterns");
         return c;
      }

      @Override
      protected StructureProcessorType<?> getType() {
         // (Never written out: set by the mod at placing only.)
         return StructureProcessorType.NOP;
      }
   }
}
