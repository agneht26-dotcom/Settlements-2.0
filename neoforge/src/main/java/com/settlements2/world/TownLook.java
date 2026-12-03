/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.world;

import com.settlements2.Settlements2;
import com.settlements2.core.world.PrebuiltLook;
import java.io.IOException;
import java.io.InputStream;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessorType;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;

/**
 * ChatGPT's own prebuilt town landmarks in the town's look (the 29th list's 1a.7; core's PrebuiltLook says what): their
 * masonry the town wall's stone, weathered, and their floors laid by room. Each block's mix rolled from its place in the
 * world, so a template set chunk by chunk matches across the cuts; the template's floors found once per template (its
 * NBT read from the mod's resources) and kept.
 */
final class TownLook extends StructureProcessor {
   private static final ConcurrentHashMap<String, PrebuiltLook.Floors> FLOORS = new ConcurrentHashMap<>();
   private final String id;
   private final int walls;
   private final Rotation rotation;
   private final PrebuiltLook.Floors floors;

   /** For template `id` (with its namespace) in a town of `walls` (Style.walls), turned by `rotation`. */
   TownLook(String id, int walls, Rotation rotation) {
      this.id = id;
      this.walls = walls;
      this.rotation = rotation;
      this.floors = FLOORS.computeIfAbsent(id, TownLook::read);
   }

   /** Whether template `id` is one of ChatGPT's town landmarks, for a town of `walls`. */
   static boolean applies(String id, int walls) {
      return walls >= 0 && walls < 3 && PrebuiltLook.room(id) != null;
   }

   /** The floors of template `id`, from its NBT; none where it cannot be read. */
   private static PrebuiltLook.Floors read(String id) {
      String bare = id.substring(id.indexOf(':') + 1);
      try (InputStream in = TownLook.class.getResourceAsStream("/data/settlements2_prebuilt/structure/" + bare + ".nbt")) {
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

            return PrebuiltLook.floors(id, (x, y, z) -> x < 0 || y < 0 || z < 0 || x >= sx || y >= sy || z >= sz ? null : grid[(y * sz + z) * sx + x],
               sx, sy, sz);
         }
      } catch (IOException | RuntimeException e) {
         Settlements2.LOGGER.warn("Settlements 2: template {}'s floors could not be read", id, e);
      }

      return PrebuiltLook.floors(id, (x, y, z) -> null, 0, 0, 0);
   }

   @Override
   public StructureTemplate.StructureBlockInfo processBlock(LevelReader level, BlockPos offset, BlockPos pos, StructureTemplate.StructureBlockInfo own,
      StructureTemplate.StructureBlockInfo placed, StructurePlaceSettings settings) {
      if (placed == null) {
         return null;
      }

      ResourceLocation key = BuiltInRegistries.BLOCK.getKey(placed.state().getBlock());
      if (!key.getNamespace().equals("minecraft")) {
         return placed;
      }

      BlockPos at = own.pos();
      BlockPos world = placed.pos();
      String[] to = PrebuiltLook.block(this.id, this.floors, key.getPath(), at.getX(), at.getY(), at.getZ(),
         PrebuiltLook.roll(world.getX(), world.getY(), world.getZ()), this.walls);
      if (to == null || to[0].equals(key.getPath())) {
         return placed;
      }

      Block block = BuiltInRegistries.BLOCK.get(ResourceLocation.withDefaultNamespace(to[0]));
      if (block == Blocks.AIR) {
         return placed;
      }

      BlockState s = copy(placed.state(), block);
      if (to[1] != null && s.hasProperty(BlockStateProperties.AXIS)) {
         Direction.Axis axis = to[1].equals("x") ? Direction.Axis.X : to[1].equals("z") ? Direction.Axis.Z : Direction.Axis.Y;
         boolean quarter = this.rotation == Rotation.CLOCKWISE_90 || this.rotation == Rotation.COUNTERCLOCKWISE_90;
         if (quarter && axis != Direction.Axis.Y) {
            axis = axis == Direction.Axis.X ? Direction.Axis.Z : Direction.Axis.X;
         }

         s = s.setValue(BlockStateProperties.AXIS, axis);
      }

      return new StructureTemplate.StructureBlockInfo(placed.pos(), s, placed.nbt());
   }

   /** `to`'s default state with every property `from` shares with it. */
   static BlockState copy(BlockState from, Block to) {
      BlockState s = to.defaultBlockState();
      for (Property<?> p : from.getProperties()) {
         Property<?> q = s.getBlock().getStateDefinition().getProperty(p.getName());
         if (q != null) {
            s = with(s, q, from.getValue(p));
         }
      }

      return s;
   }

   @SuppressWarnings({"unchecked", "rawtypes"})
   private static BlockState with(BlockState s, Property q, Comparable v) {
      return q.getPossibleValues().contains(v) ? s.setValue(q, v) : s;
   }

   @Override
   protected StructureProcessorType<?> getType() {
      // (Never written out: set by the mod at placing only.)
      return StructureProcessorType.NOP;
   }
}
