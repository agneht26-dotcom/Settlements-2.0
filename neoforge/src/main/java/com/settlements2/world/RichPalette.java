/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.world;

import java.util.HashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessor;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureProcessorType;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;

/**
 * The rich quarter's prebuilt well in the rich palette (the user's pick of 2026-10-30, "Grander",
 * docs/picks/prebuilt-landmarks.json): no cracked or mossy blocks; its stone the rich houses' wall stone (stone bricks,
 * polished deepslate in the cold, cut sandstone in the hot); its wood dark oak; a chiseled rim round the shaft (the ring
 * just over the water); its wooden roof stone tiles (deepslate tiles, bricks in the hot lands). Worked from the template's
 * own blocks (unturned), so the rim and the roof are found the same in every turn.
 */
final class RichPalette extends StructureProcessor {
   private static final Pattern WOOD = Pattern.compile(
      "^(stripped_)?(oak|spruce|birch|acacia|jungle|mangrove|cherry)_(planks|stairs|slab|fence|fence_gate|log|wood|trapdoor|door|button|pressure_plate)$");
   private final String climate;
   /** The rim's blocks (x, z of the template's own frame, at `rimY`). */
   private final Set<Long> rim = new HashSet<>();
   private final int rimY;

   /** For template `t` of climate "cold", "hot" or "normal". */
   RichPalette(StructureTemplate t, String climate) {
      this.climate = climate;
      int top = Integer.MIN_VALUE;
      var water = t.filterBlocks(BlockPos.ZERO, new StructurePlaceSettings(), Blocks.WATER);
      for (var b : water) {
         top = Math.max(top, b.pos().getY());
      }

      Set<Long> shaft = new HashSet<>();
      for (var b : water) {
         if (b.pos().getY() == top) {
            shaft.add(key(b.pos().getX(), b.pos().getZ()));
         }
      }

      for (long k : shaft) {
         int x = (int)(k >> 32);
         int z = (int)k;
         for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
               if (!shaft.contains(key(x + dx, z + dz))) {
                  this.rim.add(key(x + dx, z + dz));
               }
            }
         }
      }

      this.rimY = top == Integer.MIN_VALUE ? Integer.MIN_VALUE : top + 1;
   }

   private static long key(int x, int z) {
      return ((long)x << 32) ^ (z & 0xffffffffL);
   }

   @Override
   public StructureTemplate.StructureBlockInfo processBlock(LevelReader level, BlockPos offset, BlockPos pos, StructureTemplate.StructureBlockInfo own,
      StructureTemplate.StructureBlockInfo placed, StructurePlaceSettings settings) {
      if (placed == null) {
         return null;
      }

      BlockPos at = own.pos();
      boolean rim = at.getY() == this.rimY && this.rim.contains(key(at.getX(), at.getZ()));
      // (The roof: wood over the posts, two blocks and more above the rim.)
      boolean roof = this.rimY != Integer.MIN_VALUE && at.getY() > this.rimY + 2;
      String name = BuiltInRegistries.BLOCK.getKey(placed.state().getBlock()).getPath();
      String to = swap(name, this.climate, rim, roof);
      if (to.equals(name)) {
         return placed;
      }

      Block block = BuiltInRegistries.BLOCK.get(ResourceLocation.withDefaultNamespace(to));
      if (block == Blocks.AIR) {
         return placed;
      }

      return new StructureTemplate.StructureBlockInfo(placed.pos(), copy(placed.state(), block), placed.nbt());
   }

   /** The rich block for `name` (a vanilla block's path). */
   static String swap(String name, String climate, boolean rim, boolean roof) {
      String n = name.replace("cracked_", "").replace("mossy_", "");
      Matcher w = WOOD.matcher(n);
      if (w.matches()) {
         String part = w.group(3);
         if (roof && (part.equals("planks") || part.equals("stairs") || part.equals("slab"))) {
            boolean hot = climate.equals("hot");
            return switch (part) {
               case "planks" -> hot ? "bricks" : "deepslate_tiles";
               case "stairs" -> hot ? "brick_stairs" : "deepslate_tile_stairs";
               default -> hot ? "brick_slab" : "deepslate_tile_slab";
            };
         }

         return (w.group(1) == null ? "" : w.group(1)) + "dark_oak_" + part;
      }

      n = switch (climate) {
         case "cold" -> switch (n) {
            case "stone_bricks", "cobblestone", "cobbled_deepslate" -> "polished_deepslate";
            case "stone_brick_stairs", "cobblestone_stairs", "cobbled_deepslate_stairs" -> "polished_deepslate_stairs";
            case "stone_brick_slab", "cobblestone_slab", "cobbled_deepslate_slab" -> "polished_deepslate_slab";
            case "stone_brick_wall", "cobblestone_wall", "cobbled_deepslate_wall" -> "polished_deepslate_wall";
            default -> n;
         };
         case "hot" -> switch (n) {
            case "stone_bricks", "cobblestone", "sandstone" -> "cut_sandstone";
            case "stone_brick_stairs", "cobblestone_stairs", "sandstone_stairs" -> "smooth_sandstone_stairs";
            case "stone_brick_slab", "cobblestone_slab", "sandstone_slab" -> "cut_sandstone_slab";
            case "stone_brick_wall", "cobblestone_wall" -> "sandstone_wall";
            default -> n;
         };
         default -> switch (n) {
            case "cobblestone" -> "stone_bricks";
            case "cobblestone_stairs" -> "stone_brick_stairs";
            case "cobblestone_slab" -> "stone_brick_slab";
            case "cobblestone_wall" -> "stone_brick_wall";
            default -> n;
         };
      };
      if (rim) {
         n = switch (n) {
            case "stone_bricks" -> "chiseled_stone_bricks";
            case "polished_deepslate", "deepslate_tiles", "deepslate_bricks" -> "chiseled_deepslate";
            case "cut_sandstone", "smooth_sandstone" -> "chiseled_sandstone";
            // (The hot well's rim is brick: sandstone like its paving.)
            case "bricks" -> climate.equals("hot") ? "chiseled_sandstone" : n;
            default -> n;
         };
      }

      return n;
   }

   /** `to`'s default state with every property `from` shares with it. */
   private static BlockState copy(BlockState from, Block to) {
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
