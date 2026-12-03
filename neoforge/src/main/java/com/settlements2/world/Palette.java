/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.world;

import com.settlements2.core.world.Material;
import com.settlements2.core.world.Style;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/**
 * The planner's materials as blocks, by the settlement's {@link Style} (user, 2026-10-13): three climates (temperate,
 * cold, hot), each with its streets, foundations, roofs and timber, and three wall stones, each a mix of three blocks
 * (mostly the first, weathered with the other two). No diorite, andesite or granite anywhere. M5 adds cultures.
 */
public final class Palette {
   /** A weighted mix of three blocks: `a` percent of the first, `b` percent of the second, the rest the third. */
   private record Mix(Block first, Block second, Block third, int a, int b) {
      BlockState at(int roll) {
         return (roll < this.a ? this.first : roll < this.a + this.b ? this.second : this.third).defaultBlockState();
      }
   }

   /**
    * A wall stone: the wall's mix, its foot and battlements, the slab, stairs and wall blocks of its main stone, and
    * the brick of it that the stairs up onto the wall are made of (user, 2026-10-13: "stairs made of stonebricks").
    */
   private record Stone(Mix main, Mix foot, Block slab, Block stairs, Block wall, Block footSlab, Block brick, Block brickStairs) {
   }

   /**
    * The pillagers' strongholds' stone (Style.DARK: fortresses and citadels), darker than any villager wall in every
    * climate (the user's pick of 2026-11-04, "Darker stone everywhere": a pillager town never looks like a villager one):
    * Gemini's deepslate tiles on a cobbled deepslate foot in normal lands (no villager wall is of them); polished
    * blackstone bricks on a blackstone foot in cold and hot ones, where Gemini's deepslate bricks and sandstone were the
    * villagers' own walls. (On the morning of 2026-11-04 Gemini's palette in every climate; before, blackstone everywhere.)
    */
   private static final Mix PILLAGER_FOOT = new Mix(Blocks.COBBLED_DEEPSLATE, Blocks.POLISHED_DEEPSLATE, Blocks.DEEPSLATE_TILES, 70, 18);
   private static final Stone DARK_STONE = new Stone(
      new Mix(Blocks.DEEPSLATE_TILES, Blocks.CRACKED_DEEPSLATE_TILES, Blocks.DEEPSLATE_BRICKS, 72, 16), PILLAGER_FOOT, Blocks.DEEPSLATE_TILE_SLAB,
      Blocks.DEEPSLATE_TILE_STAIRS, Blocks.DEEPSLATE_TILE_WALL, Blocks.COBBLED_DEEPSLATE_SLAB, Blocks.DEEPSLATE_TILES, Blocks.DEEPSLATE_TILE_STAIRS);
   private static final Stone DARK_STONE_COLD = new Stone(
      new Mix(Blocks.POLISHED_BLACKSTONE_BRICKS, Blocks.CRACKED_POLISHED_BLACKSTONE_BRICKS, Blocks.BLACKSTONE, 70, 18),
      new Mix(Blocks.BLACKSTONE, Blocks.COBBLED_DEEPSLATE, Blocks.POLISHED_BLACKSTONE, 66, 20), Blocks.POLISHED_BLACKSTONE_BRICK_SLAB,
      Blocks.POLISHED_BLACKSTONE_BRICK_STAIRS, Blocks.POLISHED_BLACKSTONE_BRICK_WALL, Blocks.BLACKSTONE_SLAB, Blocks.POLISHED_BLACKSTONE_BRICKS,
      Blocks.POLISHED_BLACKSTONE_BRICK_STAIRS);

   /**
    * A desert castle's stone (the user, 2026-10-28: "introduce bricks to the desert caastle pallete", picked "brick bands
    * and trim"): the sandstone body, red brick where the desert's walls have stone bricks (its foot, courses, battlements,
    * slabs and stairs), as in the Mudejar castles.
    */
   private static final Stone HOT_CASTLE = new Stone(new Mix(Blocks.SANDSTONE, Blocks.CUT_SANDSTONE, Blocks.SMOOTH_SANDSTONE, 70, 18),
      new Mix(Blocks.BRICKS, Blocks.BRICKS, Blocks.BRICKS, 100, 0), Blocks.BRICK_SLAB, Blocks.BRICK_STAIRS, Blocks.BRICK_WALL,
      Blocks.BRICK_SLAB, Blocks.BRICKS, Blocks.BRICK_STAIRS);

   /** Hot walls' trim (0t.24): stone bricks, some cracked, a few chiselled. */
   private static final Mix HOT_TRIM = new Mix(Blocks.STONE_BRICKS, Blocks.CRACKED_STONE_BRICKS, Blocks.CHISELED_STONE_BRICKS, 74, 18);

   /** The pillagers' strongholds' stone in hot lands: the cold lands' blackstone (see DARK_STONE). */
   private static final Stone DARK_STONE_HOT = DARK_STONE_COLD;

   /**
    * The temperate stones (hot settlements built their walls of them until 2026-10-16, when the user asked for sandstone
    * walls with stone-brick trim; their terraces and bridges keep stone bricks: no sandstone on levelled ground).
    */
   private static final Stone[] TEMPERATE_STONES = {
         new Stone(new Mix(Blocks.STONE_BRICKS, Blocks.MOSSY_STONE_BRICKS, Blocks.CRACKED_STONE_BRICKS, 72, 14),
            new Mix(Blocks.DEEPSLATE_BRICKS, Blocks.CRACKED_DEEPSLATE_BRICKS, Blocks.DEEPSLATE_TILES, 72, 16), Blocks.STONE_BRICK_SLAB,
            Blocks.STONE_BRICK_STAIRS, Blocks.STONE_BRICK_WALL, Blocks.DEEPSLATE_BRICK_SLAB, Blocks.STONE_BRICKS, Blocks.STONE_BRICK_STAIRS),
         new Stone(new Mix(Blocks.COBBLESTONE, Blocks.MOSSY_COBBLESTONE, Blocks.STONE, 68, 20),
            new Mix(Blocks.STONE_BRICKS, Blocks.CRACKED_STONE_BRICKS, Blocks.MOSSY_STONE_BRICKS, 70, 15), Blocks.COBBLESTONE_SLAB,
            Blocks.COBBLESTONE_STAIRS, Blocks.COBBLESTONE_WALL, Blocks.STONE_BRICK_SLAB, Blocks.STONE_BRICKS, Blocks.STONE_BRICK_STAIRS),
         new Stone(new Mix(Blocks.TUFF_BRICKS, Blocks.POLISHED_TUFF, Blocks.CHISELED_TUFF_BRICKS, 74, 18),
            new Mix(Blocks.DEEPSLATE_TILES, Blocks.CRACKED_DEEPSLATE_TILES, Blocks.DEEPSLATE_BRICKS, 70, 15), Blocks.TUFF_BRICK_SLAB,
            Blocks.TUFF_BRICK_STAIRS, Blocks.TUFF_BRICK_WALL, Blocks.DEEPSLATE_TILE_SLAB, Blocks.TUFF_BRICKS, Blocks.TUFF_BRICK_STAIRS),
         DARK_STONE
   };

   private static final Stone[][] STONES = {
      TEMPERATE_STONES,
      { // cold
         new Stone(new Mix(Blocks.DEEPSLATE_BRICKS, Blocks.CRACKED_DEEPSLATE_BRICKS, Blocks.DEEPSLATE_TILES, 70, 16),
            new Mix(Blocks.COBBLED_DEEPSLATE, Blocks.POLISHED_DEEPSLATE, Blocks.DEEPSLATE_TILES, 70, 20), Blocks.DEEPSLATE_BRICK_SLAB,
            Blocks.DEEPSLATE_BRICK_STAIRS, Blocks.DEEPSLATE_BRICK_WALL, Blocks.COBBLED_DEEPSLATE_SLAB, Blocks.DEEPSLATE_BRICKS,
            Blocks.DEEPSLATE_BRICK_STAIRS),
         new Stone(new Mix(Blocks.STONE_BRICKS, Blocks.CRACKED_STONE_BRICKS, Blocks.COBBLESTONE, 72, 18),
            new Mix(Blocks.COBBLED_DEEPSLATE, Blocks.DEEPSLATE_BRICKS, Blocks.POLISHED_DEEPSLATE, 70, 18), Blocks.STONE_BRICK_SLAB,
            Blocks.STONE_BRICK_STAIRS, Blocks.STONE_BRICK_WALL, Blocks.COBBLED_DEEPSLATE_SLAB, Blocks.STONE_BRICKS, Blocks.STONE_BRICK_STAIRS),
         new Stone(new Mix(Blocks.COBBLED_DEEPSLATE, Blocks.DEEPSLATE_BRICKS, Blocks.DEEPSLATE_TILES, 66, 20),
            new Mix(Blocks.POLISHED_DEEPSLATE, Blocks.DEEPSLATE_TILES, Blocks.CRACKED_DEEPSLATE_TILES, 72, 18), Blocks.COBBLED_DEEPSLATE_SLAB,
            Blocks.COBBLED_DEEPSLATE_STAIRS, Blocks.COBBLED_DEEPSLATE_WALL, Blocks.POLISHED_DEEPSLATE_SLAB, Blocks.DEEPSLATE_BRICKS,
            Blocks.DEEPSLATE_BRICK_STAIRS),
         DARK_STONE_COLD
      },
      { // hot (the user, 2026-10-16: "sandstone walls with stone-brick trim": the body sandstone, smooth sandstone or red
        // sandstone; the foot, battlements, slabs, stairs, courses and towers stone bricks)
         new Stone(new Mix(Blocks.SANDSTONE, Blocks.CUT_SANDSTONE, Blocks.SMOOTH_SANDSTONE, 70, 18), HOT_TRIM, Blocks.STONE_BRICK_SLAB,
            Blocks.STONE_BRICK_STAIRS, Blocks.STONE_BRICK_WALL, Blocks.STONE_BRICK_SLAB, Blocks.STONE_BRICKS, Blocks.STONE_BRICK_STAIRS),
         new Stone(new Mix(Blocks.SMOOTH_SANDSTONE, Blocks.SANDSTONE, Blocks.CUT_SANDSTONE, 70, 18), HOT_TRIM, Blocks.STONE_BRICK_SLAB,
            Blocks.STONE_BRICK_STAIRS, Blocks.STONE_BRICK_WALL, Blocks.STONE_BRICK_SLAB, Blocks.STONE_BRICKS, Blocks.STONE_BRICK_STAIRS),
         new Stone(new Mix(Blocks.RED_SANDSTONE, Blocks.CUT_RED_SANDSTONE, Blocks.SMOOTH_RED_SANDSTONE, 70, 18), HOT_TRIM, Blocks.STONE_BRICK_SLAB,
            Blocks.STONE_BRICK_STAIRS, Blocks.STONE_BRICK_WALL, Blocks.STONE_BRICK_SLAB, Blocks.STONE_BRICKS, Blocks.STONE_BRICK_STAIRS),
         DARK_STONE_HOT
      }
   };

   private static final Palette[] CACHE = new Palette[12];

   private final Style.Climate climate;
   private final Stone stone;

   private Palette(Style style) {
      this(style.climate(), STONES[style.climate().ordinal()][style.walls()]);
   }

   private Palette(Style.Climate climate, Stone stone) {
      this.climate = climate;
      this.stone = stone;
   }

   private static final Palette HOT_CASTLE_PALETTE = new Palette(Style.Climate.HOT, HOT_CASTLE);

   /**
    * The palette of a castle in a town of this style: a desert castle's own (sandstone, whatever the town's walls are: the
    * 26th list's 0x.23; brick trim, HOT_CASTLE), the pillagers' dark one as it is, elsewhere the climate's first stone.
    */
   public static Palette castle(Style style) {
      // (A castle's stone is its climate's first, whatever the town wall's is (the user's pick of 2026-11-05, "One stone
      // per climate": the castle NBTs are saved in it), the pillagers' dark one as it is.)
      return style.walls() == Style.DARK ? of(style)
         : style.climate() == Style.Climate.HOT ? HOT_CASTLE_PALETTE : of(new Style(style.climate(), 0));
   }

   public static Palette of(Style style) {
      int k = style.climate().ordinal() * 4 + style.walls();
      Palette p = CACHE[k];
      if (p == null) {
         p = new Palette(style);
         CACHE[k] = p;
      }

      return p;
   }

   private BlockState pick(Block temperate, Block cold, Block hot) {
      return (switch (this.climate) {
         case TEMPERATE -> temperate;
         case COLD -> cold;
         case HOT -> hot;
      }).defaultBlockState();
   }

   private volatile java.util.Set<Block> logs;

   /**
    * The log blocks this palette builds with (posts, frames, stakes, beams, woodlot trunks, log stacks, cocoa posts):
    * a log of any other kind on a settlement's ground is a tree's.
    */
   public java.util.Set<Block> logs() {
      java.util.Set<Block> set = this.logs;
      if (set == null) {
         set = new java.util.HashSet<>();
         for (Material m : Material.values()) {
            BlockState s = this.block(m);
            if (s.is(net.minecraft.tags.BlockTags.LOGS)) {
               set.add(s.getBlock());
            }
         }

         set.add(Blocks.JUNGLE_LOG);
         // (The gardens' trees: cherry, oak under the azaleas.)
         set.add(Blocks.OAK_LOG);
         this.logs = set;
      }

      return set;
   }

   /** ChatGPT's landmark materials (SacredPalette's). */
   private static final java.util.EnumSet<Material> SACRED = java.util.EnumSet.range(Material.SACRED_GLASS, Material.SACRED_YARD_WALL);

   /** A material as its plain block (the first of a wall's mix). */
   public BlockState block(Material m) {
      if (SACRED.contains(m)) {
         return SacredPalette.special(this, this.climate, m, Material.Shape.FULL, 0, 0, 0, 0);
      }

      return switch (m) {
         // (ChatGPT's, answered above.)
         case SACRED_GLASS, SACRED_CHAIN, SACRED_CANDLE, SACRED_WATER, SACRED_STATION, SACRED_ASHLAR, SACRED_RUBBLE, SACRED_PATCH, SACRED_DRESSED,
            SACRED_ROOF_PATCH, SACRED_INLAY, SACRED_CARVED, SACRED_QUOIN, SACRED_YARD_WALL -> Blocks.AIR.defaultBlockState();
         case AIR -> Blocks.AIR.defaultBlockState();
         case NATURAL -> Blocks.GRASS_BLOCK.defaultBlockState();
         case GRASS -> this.pick(Blocks.GRASS_BLOCK, Blocks.GRASS_BLOCK, Blocks.SAND);
         // Hot settlements' levelled ground, streets and paths as the temperate ones', the ground sand (user, 2026-10-14:
         // "dont use sandstones on desert settlement walls or paths or for terrain smoothing"; their houses keep it).
         case FILL -> this.pick(Blocks.DIRT, Blocks.DIRT, Blocks.SAND);
         case DIRT_PATH -> this.pick(Blocks.DIRT_PATH, Blocks.DIRT_PATH, Blocks.DIRT_PATH);
         case GRAVEL -> this.pick(Blocks.GRAVEL, Blocks.GRAVEL, Blocks.GRAVEL);
         case COBBLE -> this.pick(Blocks.COBBLESTONE, Blocks.COBBLED_DEEPSLATE, Blocks.COBBLESTONE);
         case PAVING -> this.pick(Blocks.STONE_BRICKS, Blocks.POLISHED_DEEPSLATE, Blocks.STONE_BRICKS);
         case YARD_PAVING -> this.pick(Blocks.STONE_BRICKS, Blocks.DEEPSLATE_BRICKS, Blocks.STONE_BRICKS);
         case CELLAR_FLOOR -> Blocks.STONE_BRICKS.defaultBlockState();
         case FOUNDATION -> this.pick(Blocks.COBBLESTONE, Blocks.COBBLED_DEEPSLATE, Blocks.COBBLESTONE);
         case FOUNDATION_LANDMARK -> this.pick(Blocks.STONE_BRICKS, Blocks.DEEPSLATE_BRICKS, Blocks.STONE_BRICKS);
         case MARKER -> this.pick(Blocks.OAK_PLANKS, Blocks.SPRUCE_PLANKS, Blocks.BIRCH_PLANKS);
         case MARKER_LANDMARK -> this.pick(Blocks.CHISELED_STONE_BRICKS, Blocks.CHISELED_DEEPSLATE, Blocks.CHISELED_STONE_BRICKS);
         case MARKER_SHED -> this.pick(Blocks.SPRUCE_PLANKS, Blocks.DARK_OAK_PLANKS, Blocks.ACACIA_PLANKS);
         case WALL -> this.stone.main().first().defaultBlockState();
         case RETAINING -> (this.climate == Style.Climate.HOT ? this.stone.foot() : this.stone.main()).first().defaultBlockState();
         case BANK_WALL -> (this.climate == Style.Climate.COLD ? Blocks.DEEPSLATE_BRICKS : Blocks.STONE_BRICKS).defaultBlockState();
         case BANK_RAIL -> (this.climate == Style.Climate.COLD ? Blocks.DEEPSLATE_BRICK_WALL : Blocks.STONE_BRICK_WALL).defaultBlockState();
         case BRIDGE -> (this.climate == Style.Climate.COLD ? Blocks.DEEPSLATE_BRICKS : this.climate == Style.Climate.HOT ? Blocks.CUT_SANDSTONE
            : Blocks.STONE_BRICKS).defaultBlockState();
         case WALL_DARK -> this.stone.foot().first().defaultBlockState();
         case WALL_TOWER -> this.climate == Style.Climate.HOT ? Blocks.BRICKS.defaultBlockState() : this.stone.foot().first().defaultBlockState();
         case LADDER -> Blocks.LADDER.defaultBlockState();
         case TRAPDOOR -> Blocks.SPRUCE_TRAPDOOR.defaultBlockState();
         case LILY_PAD -> Blocks.LILY_PAD.defaultBlockState();
         case BUTTON -> Blocks.POLISHED_BLACKSTONE_BUTTON.defaultBlockState();
         case ROOF_TRIM -> this.pick(Blocks.POLISHED_BLACKSTONE_BRICKS, Blocks.POLISHED_BLACKSTONE_BRICKS, Blocks.SMOOTH_SANDSTONE);
         case GILT -> Blocks.GOLD_BLOCK.defaultBlockState();
         case LIGHTNING_ROD -> Blocks.LIGHTNING_ROD.defaultBlockState();
         case COBWEB -> Blocks.COBWEB.defaultBlockState();
         case PORTCULLIS -> Blocks.IRON_BARS.defaultBlockState();
         // (Dark oak in cold lands too, not spruce: the user's 34th list, 1f.14, procedural roofs only.)
         case ROOF -> this.pick(Blocks.DARK_OAK_PLANKS, Blocks.DARK_OAK_PLANKS, Blocks.BRICKS);
         case ROOF_DARK -> Blocks.DEEPSLATE_TILES.defaultBlockState();
         // The houses' roofs (docs/ROOFS.md): tile in three tones, thatch; the castle towers' copper caps.
         case ROOF_TILE -> Blocks.BRICKS.defaultBlockState();
         case ROOF_TILE_ROSE -> Blocks.POLISHED_GRANITE.defaultBlockState();
         case ROOF_TILE_BROWN -> Blocks.MUD_BRICKS.defaultBlockState();
         case ROOF_THATCH -> Blocks.BAMBOO_MOSAIC.defaultBlockState();
         // (Green copper in temperate lands, RT-2; weathered in cold ones, RC-3; bright in hot ones, RH-6.)
         case ROOF_COPPER -> this.pick(Blocks.WAXED_OXIDIZED_CUT_COPPER, Blocks.WAXED_WEATHERED_CUT_COPPER, Blocks.WAXED_CUT_COPPER);
         case ROOF_BLACKSTONE -> Blocks.POLISHED_BLACKSTONE_BRICKS.defaultBlockState();
         case ROOF_PRISMARINE -> Blocks.DARK_PRISMARINE.defaultBlockState();
         case ROOF_NETHER -> Blocks.RED_NETHER_BRICKS.defaultBlockState();
         case ROOF_DARKWOOD -> Blocks.DARK_OAK_PLANKS.defaultBlockState();
         case ROOF_OAK -> Blocks.OAK_PLANKS.defaultBlockState();
         case ROOF_SPRUCE -> Blocks.SPRUCE_PLANKS.defaultBlockState();
         case ROOF_TERRACOTTA -> Blocks.SMOOTH_RED_SANDSTONE.defaultBlockState();
         case ROOF_QUARTZ -> Blocks.SMOOTH_QUARTZ.defaultBlockState();
         case ROOF_PRISMARINE_BRICKS -> Blocks.PRISMARINE_BRICKS.defaultBlockState();
         case WRECK -> Blocks.DARK_OAK_PLANKS.defaultBlockState();
         case GARDEN_LOG -> Blocks.CHERRY_LOG.defaultBlockState();
         case GARDEN_LEAVES -> Blocks.CHERRY_LEAVES.defaultBlockState().setValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT, true);
         case GARDEN_PLANT -> Blocks.POTTED_FLOWERING_AZALEA.defaultBlockState();
         case YARD_MUD -> Blocks.MUD.defaultBlockState();
         case TENT_CLOTH -> Blocks.GRAY_WOOL.defaultBlockState();
         case TENT_POLE -> this.pick(Blocks.SPRUCE_FENCE, Blocks.SPRUCE_FENCE, Blocks.ACACIA_FENCE);
         case LOOT_CHEST -> Blocks.CHEST.defaultBlockState();
         case MAGMA -> Blocks.MAGMA_BLOCK.defaultBlockState();
         case YARD_COARSE -> Blocks.COARSE_DIRT.defaultBlockState();
         case SHEET -> Blocks.BIRCH_TRAPDOOR.defaultBlockState().setValue(net.minecraft.world.level.block.TrapDoorBlock.OPEN, true);
         case WORKSTATION -> station(0);
         case ROOF_FINIAL -> this.pick(Blocks.DARK_OAK_FENCE, Blocks.SPRUCE_FENCE, Blocks.ACACIA_FENCE);
         case BANNER -> banner(0);
         case FLAG_CLOTH -> Blocks.RED_WOOL.defaultBlockState();
         case WALL_BANNER -> Blocks.RED_WALL_BANNER.defaultBlockState();
         case WALL_MOSSY -> this.pick(Blocks.MOSSY_STONE_BRICKS, Blocks.MOSSY_COBBLESTONE, Blocks.STONE_BRICKS);
         case HOUSE_FLOOR -> this.pick(Blocks.SPRUCE_PLANKS, Blocks.DARK_OAK_PLANKS, Blocks.ACACIA_PLANKS);
         case HOUSE_WALL -> this.pick(Blocks.COBBLESTONE, Blocks.STONE_BRICKS, Blocks.SANDSTONE);
         case HOUSE_UPPER -> this.pick(Blocks.OAK_PLANKS, Blocks.SPRUCE_PLANKS, Blocks.SMOOTH_SANDSTONE);
         // (Snow lands' houses in their own woods, the user's 29th list, 1a.13, "the correct block palletes for all structures
         // including basic house structures"; the pick "Our houses only": the birch-boarded ones in stripped spruce, the poor
         // ones in spruce, their posts spruce logs.)
         case HOUSE_UPPER_BIRCH -> this.pick(Blocks.BIRCH_PLANKS, Blocks.STRIPPED_SPRUCE_WOOD, Blocks.SMOOTH_SANDSTONE);
         case PLASTER -> this.pick(Blocks.CALCITE, Blocks.CALCITE, Blocks.SMOOTH_SANDSTONE);
         // The pillagers' palisade (1.0's; citadel_4: dark oak, acacia in hot lands), its spikes and its ominous banners.
         case PILLAGER_STAKE -> this.pick(Blocks.DARK_OAK_LOG, Blocks.DARK_OAK_LOG, Blocks.ACACIA_LOG);
         case PILLAGER_SPIKE -> this.pick(Blocks.DARK_OAK_FENCE, Blocks.DARK_OAK_FENCE, Blocks.ACACIA_FENCE);
         case PILLAGER_SPIKE_BAR -> Blocks.IRON_BARS.defaultBlockState();
         case OMINOUS_BANNER -> Blocks.WHITE_WALL_BANNER.defaultBlockState();
         case TIDE -> this.pick(Blocks.MOSSY_COBBLESTONE, Blocks.TUFF, Blocks.TUFF);
         case BARNACLE -> Blocks.DEAD_BRAIN_CORAL_WALL_FAN.defaultBlockState().setValue(BlockStateProperties.WATERLOGGED, false);
         // (The poor houses outside the walls: oak and birch, 0s.11.)
         case HOUSE_UPPER_POOR -> this.pick(Blocks.OAK_PLANKS, Blocks.SPRUCE_PLANKS, Blocks.SMOOTH_SANDSTONE);
         case HOUSE_POST_POOR -> this.pick(Blocks.OAK_LOG, Blocks.SPRUCE_LOG, Blocks.STRIPPED_ACACIA_LOG);
         case HOUSE_POST_SHOP -> this.pick(Blocks.STRIPPED_OAK_LOG, Blocks.STRIPPED_SPRUCE_LOG, Blocks.STRIPPED_ACACIA_LOG);
         case FIELD_HEDGE -> this.pick(Blocks.OAK_LEAVES, Blocks.SPRUCE_LEAVES, Blocks.ACACIA_LEAVES)
            .setValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT, true);
         case FIELD_WALL -> Blocks.COBBLESTONE_WALL.defaultBlockState();
         case HOUSE_POST -> this.pick(Blocks.DARK_OAK_LOG, Blocks.SPRUCE_LOG, Blocks.STRIPPED_ACACIA_LOG);
         case WINDOW -> Blocks.GLASS_PANE.defaultBlockState();
         // (Stone bricks in temperate lands too: user, 2026-10-15, "plains biome settlement chimneys should be made of stone
         // or stone bricks".)
         case CHIMNEY -> this.pick(Blocks.STONE_BRICKS, Blocks.STONE_BRICKS, Blocks.MUD_BRICKS);
         // (The poor's in cobblestone: the user, 2026-10-29, 0y.31.)
         case CHIMNEY_POOR -> this.pick(Blocks.COBBLESTONE, Blocks.COBBLESTONE, Blocks.MUD_BRICKS);
         case CAMPFIRE -> Blocks.CAMPFIRE.defaultBlockState();
         case BED_HEAD, BED_FOOT -> Blocks.WHITE_BED.defaultBlockState();
         case CHEST -> Blocks.CHEST.defaultBlockState();
         case FURNACE -> Blocks.FURNACE.defaultBlockState();
         case CRAFTING_TABLE -> Blocks.CRAFTING_TABLE.defaultBlockState();
         case BARREL -> Blocks.BARREL.defaultBlockState();
         case TABLE -> this.pick(Blocks.SPRUCE_FENCE, Blocks.DARK_OAK_FENCE, Blocks.ACACIA_FENCE);
         case TABLE_TOP -> this.pick(Blocks.SPRUCE_PRESSURE_PLATE, Blocks.DARK_OAK_PRESSURE_PLATE, Blocks.ACACIA_PRESSURE_PLATE);
         case LANTERN_HANGING -> Blocks.LANTERN.defaultBlockState().setValue(net.minecraft.world.level.block.LanternBlock.HANGING, true);
         case COUNTER -> this.pick(Blocks.SPRUCE_PLANKS, Blocks.SPRUCE_PLANKS, Blocks.ACACIA_PLANKS);
         case SHUTTER, CANOPY, WINDOW_SHUTTER -> this.pick(Blocks.SPRUCE_TRAPDOOR, Blocks.DARK_OAK_TRAPDOOR, Blocks.ACACIA_TRAPDOOR);
         case SILL -> this.pick(Blocks.SPRUCE_PLANKS, Blocks.SPRUCE_PLANKS, Blocks.ACACIA_PLANKS);
         case BEAM -> this.pick(Blocks.STRIPPED_DARK_OAK_LOG, Blocks.STRIPPED_SPRUCE_LOG, Blocks.STRIPPED_ACACIA_LOG);
         case BRACE -> this.pick(Blocks.DARK_OAK_PLANKS, Blocks.DARK_OAK_PLANKS, Blocks.ACACIA_PLANKS);
         case PLINTH -> this.pick(Blocks.COBBLED_DEEPSLATE, Blocks.COBBLED_DEEPSLATE, Blocks.MUD_BRICKS);
         case PLANTER -> Blocks.ROOTED_DIRT.defaultBlockState();
         case BOX_FRONT -> this.pick(Blocks.SPRUCE_TRAPDOOR, Blocks.DARK_OAK_TRAPDOOR, Blocks.ACACIA_TRAPDOOR);
         case BOX_FLOWER -> Blocks.POPPY.defaultBlockState();
         case BELL -> Blocks.BELL.defaultBlockState();
         case SUPPLY_CHEST -> Blocks.CHEST.defaultBlockState();
         case HOUSE_WALL_RICH -> this.pick(Blocks.STONE_BRICKS, Blocks.POLISHED_DEEPSLATE, Blocks.CUT_SANDSTONE);
         case HOUSE_UPPER_RICH -> this.pick(Blocks.SPRUCE_PLANKS, Blocks.DARK_OAK_PLANKS, Blocks.SMOOTH_SANDSTONE);
         case HOUSE_POST_RICH -> this.pick(Blocks.DARK_OAK_LOG, Blocks.DARK_OAK_LOG, Blocks.DARK_OAK_LOG);
         // A town's roof edge (0y.14): its posts' log.
         case ROOF_LOG -> this.block(Material.HOUSE_POST);
         case ROOF_LOG_RICH -> this.block(Material.HOUSE_POST_RICH);
         case ROOF_LOG_POOR -> this.block(Material.HOUSE_POST_POOR);
         case ROOF_LOG_SHOP -> this.block(Material.HOUSE_POST_SHOP);
         case ROOF_EDGE -> Blocks.DARK_OAK_PLANKS.defaultBlockState();
         case HOUSE_WALL_POOR -> this.pick(Blocks.COBBLESTONE, Blocks.COBBLESTONE, Blocks.SANDSTONE);
         case VINE -> Blocks.VINE.defaultBlockState().setValue(net.minecraft.world.level.block.VineBlock.NORTH, true);
         case BUSH -> this.pick(Blocks.OAK_LEAVES, Blocks.SPRUCE_LEAVES, Blocks.ACACIA_LEAVES)
            .setValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT, true);
         case WALKWAY -> this.pick(Blocks.SMOOTH_STONE, Blocks.POLISHED_DEEPSLATE, Blocks.SMOOTH_STONE);
         case PALISADE -> this.pick(Blocks.SPRUCE_LOG, Blocks.SPRUCE_LOG, Blocks.ACACIA_LOG);
         case PALISADE_TIP -> this.pick(Blocks.SPRUCE_FENCE, Blocks.SPRUCE_FENCE, Blocks.ACACIA_FENCE);
         // The lamps' wood and foot by the climate (L-6): dark oak on stone, spruce on deepslate, acacia on mud brick.
         case LAMP_POST -> this.pick(Blocks.DARK_OAK_FENCE, Blocks.SPRUCE_FENCE, Blocks.ACACIA_FENCE);
         case LAMP_FOOT -> this.pick(Blocks.STONE_BRICKS, Blocks.DEEPSLATE_BRICKS, Blocks.MUD_BRICKS);
         case TORCH -> Blocks.TORCH.defaultBlockState();
         case WALL_TORCH -> Blocks.WALL_TORCH.defaultBlockState();
         case FIRE_BASKET -> Blocks.CAMPFIRE.defaultBlockState();
         // (The bridges' parapets of their own stone: BR-5.)
         case BRIDGE_RAIL -> (this.climate == Style.Climate.COLD ? Blocks.DEEPSLATE_BRICK_WALL : this.climate == Style.Climate.HOT ? Blocks.SANDSTONE_WALL
            : Blocks.STONE_BRICK_WALL).defaultBlockState();
         case LANTERN -> Blocks.LANTERN.defaultBlockState();
         case CHAIN, BUNTING_CHAIN -> Blocks.CHAIN.defaultBlockState();
         case CORBEL -> this.pick(Blocks.DARK_OAK_PLANKS, Blocks.DARK_OAK_PLANKS, Blocks.ACACIA_PLANKS);
         case BALCONY_GATE -> this.pick(Blocks.SPRUCE_FENCE_GATE, Blocks.DARK_OAK_FENCE_GATE, Blocks.ACACIA_FENCE_GATE);
         case FLAT_ROOF -> this.pick(Blocks.SMOOTH_STONE, Blocks.POLISHED_DEEPSLATE, Blocks.SMOOTH_SANDSTONE);
         case PARAPET -> this.pick(Blocks.STONE_BRICK_WALL, Blocks.COBBLED_DEEPSLATE_WALL, Blocks.SANDSTONE_WALL);
         case DOCK -> this.pick(Blocks.SPRUCE_PLANKS, Blocks.DARK_OAK_PLANKS, Blocks.ACACIA_PLANKS);
         case DOCK_POST -> this.pick(Blocks.SPRUCE_LOG, Blocks.DARK_OAK_LOG, Blocks.ACACIA_LOG);
         case GATE_LEAF -> this.pick(Blocks.SPRUCE_PLANKS, Blocks.DARK_OAK_PLANKS, Blocks.ACACIA_PLANKS);
         case DOOR_LOWER, DOOR_UPPER -> this.pick(Blocks.SPRUCE_DOOR, Blocks.DARK_OAK_DOOR, Blocks.ACACIA_DOOR);
         case BUNK_END_LOWER, BUNK_END_UPPER -> this.pick(Blocks.SPRUCE_DOOR, Blocks.DARK_OAK_DOOR, Blocks.ACACIA_DOOR);
         case BUNK_RAIL -> this.pick(Blocks.SPRUCE_TRAPDOOR, Blocks.DARK_OAK_TRAPDOOR, Blocks.ACACIA_TRAPDOOR);
         case GATE_FRAME -> this.pick(Blocks.DARK_OAK_LOG, Blocks.SPRUCE_LOG, Blocks.ACACIA_LOG);
         case TIMBER -> this.pick(Blocks.SPRUCE_PLANKS, Blocks.SPRUCE_PLANKS, Blocks.ACACIA_PLANKS);
         case TIMBER_POST -> this.pick(Blocks.STRIPPED_SPRUCE_LOG, Blocks.STRIPPED_DARK_OAK_LOG, Blocks.STRIPPED_ACACIA_LOG);
         // A street lamp's post, its top and its arm: dark oak fence (user, 2026-10-15: "Dark oak fence post").
         case LAMP_PILLAR, LAMP_CAP -> this.pick(Blocks.DARK_OAK_FENCE, Blocks.SPRUCE_FENCE, Blocks.ACACIA_FENCE);
         case TROUGH -> Blocks.WATER_CAULDRON.defaultBlockState().setValue(net.minecraft.world.level.block.LayeredCauldronBlock.LEVEL, 3);
         case ANVIL -> Blocks.ANVIL.defaultBlockState();
         case BOOKSHELF -> Blocks.BOOKSHELF.defaultBlockState();
         case PACKED_ICE -> Blocks.PACKED_ICE.defaultBlockState();
         case IRON_BLOCK -> Blocks.IRON_BLOCK.defaultBlockState();
         case TARGET -> Blocks.TARGET.defaultBlockState();
         case WOOL_BOLT -> Blocks.WHITE_WOOL.defaultBlockState();
         case FLOWER_POT -> Blocks.POTTED_FERN.defaultBlockState();
         case CARPET -> Blocks.WHITE_CARPET.defaultBlockState();
         case CANDLE -> Blocks.CANDLE.defaultBlockState().setValue(net.minecraft.world.level.block.CandleBlock.LIT, true);
         case WALL_HEAD -> Blocks.SKELETON_WALL_SKULL.defaultBlockState();
         case STONE_STACK -> this.stone.main().first().defaultBlockState();
         case LOG_STACK -> this.pick(Blocks.OAK_LOG, Blocks.SPRUCE_LOG, Blocks.ACACIA_LOG);
         case TIMBER_RAIL, FIELD_FENCE -> this.pick(Blocks.SPRUCE_FENCE, Blocks.DARK_OAK_FENCE, Blocks.ACACIA_FENCE);
         case PEN_CORNER -> this.pick(Blocks.STRIPPED_SPRUCE_LOG, Blocks.STRIPPED_DARK_OAK_LOG, Blocks.STRIPPED_ACACIA_LOG);
         case STAIR -> this.stone.brick().defaultBlockState();
         case STEP -> this.pick(Blocks.STONE_BRICKS, Blocks.DEEPSLATE_BRICKS, Blocks.STONE_BRICKS);
         case STAIR_WOOD, STEP_WOOD -> this.pick(Blocks.SPRUCE_PLANKS, Blocks.SPRUCE_PLANKS, Blocks.ACACIA_PLANKS);
         case BUTTRESS_LOG -> this.pick(Blocks.DARK_OAK_LOG, Blocks.DARK_OAK_LOG, Blocks.ACACIA_LOG);
         case FARMLAND -> Blocks.FARMLAND.defaultBlockState().setValue(net.minecraft.world.level.block.FarmBlock.MOISTURE, 7);
         case HAY -> Blocks.HAY_BLOCK.defaultBlockState();
         case WATER -> Blocks.WATER.defaultBlockState();
         case CROP -> Blocks.WHEAT.defaultBlockState();
      };
   }

   /**
    * A material at a place: walls, retaining walls and the walls' foot weathered from their mix (a fixed roll per
    * block, so neighbouring chunks agree); ladders facing out from the wall; slabs and stairs.
    */
   public BlockState block(Material m, Material.Shape shape, int facing, int x, int y, int z) {
      // ChatGPT's landmark materials (docs/CHATGPT-MERGE.md): its SacredPalette, before the usual switch.
      if (SACRED.contains(m)) {
         return SacredPalette.special(this, this.climate, m, shape, facing, x, y, z);
      }

      if (shape == Material.Shape.FULL) {
         int roll = Math.floorMod((int)((x * 734287L ^ y * 912367L ^ z * 438289L) >>> 3), 100);
         return switch (m) {
            case CROP -> this.crop(facing, roll);
            // (A field's stone wall, mossy here and there: 0w.1.)
            case FIELD_WALL -> (roll < 30 ? Blocks.MOSSY_COBBLESTONE_WALL : Blocks.COBBLESTONE_WALL).defaultBlockState();
            case WALL -> this.stone.main().at(roll);
            case RETAINING -> (this.climate == Style.Climate.HOT ? this.stone.foot() : this.stone.main()).at(roll);
            // (1m.76: a street's bank wall weathered as a bridge's stone: a cracked or mossy brick here and there.)
            case BANK_WALL -> (this.climate == Style.Climate.COLD
               ? roll < 72 ? Blocks.DEEPSLATE_BRICKS : roll < 88 ? Blocks.CRACKED_DEEPSLATE_BRICKS : Blocks.DEEPSLATE_TILES
               : roll < 72 ? Blocks.STONE_BRICKS : roll < 87 || this.climate == Style.Climate.HOT ? Blocks.CRACKED_STONE_BRICKS : Blocks.MOSSY_STONE_BRICKS)
               .defaultBlockState();
            case WALL_DARK -> this.stone.foot().at(roll);
            case WALL_TOWER -> this.climate == Style.Climate.HOT ? Blocks.BRICKS.defaultBlockState() : this.stone.foot().at(roll);
            // (The mansion's plaster: calcite only, the user's word of 2026-11-03, "i dont want you to use terracotta ... just
            // other vairants of calcite ... if not just use calcite"; 1.21.1 has no calcite bricks or cracked calcite.)
            case PLASTER -> (this.climate == Style.Climate.HOT ? Blocks.SMOOTH_SANDSTONE : Blocks.CALCITE).defaultBlockState();
            // Paved yards (0s.19): stone bricks, about one in six cracked and one in seven mossy (deepslate in cold lands; no
            // moss in hot ones).
            case YARD_PAVING -> (this.climate == Style.Climate.COLD
               ? roll < 70 ? Blocks.DEEPSLATE_BRICKS : roll < 86 ? Blocks.CRACKED_DEEPSLATE_BRICKS : Blocks.DEEPSLATE_TILES
               : roll < 70 ? Blocks.STONE_BRICKS : roll < 86 || this.climate == Style.Climate.HOT ? Blocks.CRACKED_STONE_BRICKS : Blocks.MOSSY_STONE_BRICKS)
               .defaultBlockState();
            // A castle basement's floor (PN-7): stone bricks, about one in six cracked, one in seven mossy, in every climate.
            case CELLAR_FLOOR -> (roll < 70 ? Blocks.STONE_BRICKS : roll < 86 ? Blocks.CRACKED_STONE_BRICKS : Blocks.MOSSY_STONE_BRICKS).defaultBlockState();
            // A bridge's stone weathered (BR-5, the user's pick of 2026-10-17; CIR's bridgeWeathering): stone bricks with
            // cracked and mossy ones mixed in, deepslate bricks in cold lands, sandstone in hot ones.
            case BRIDGE -> (this.climate == Style.Climate.COLD
               ? roll < 70 ? Blocks.DEEPSLATE_BRICKS : roll < 86 ? Blocks.CRACKED_DEEPSLATE_BRICKS : Blocks.DEEPSLATE_TILES
               : this.climate == Style.Climate.HOT ? roll < 70 ? Blocks.CUT_SANDSTONE : roll < 86 ? Blocks.SANDSTONE : Blocks.SMOOTH_SANDSTONE
               : roll < 70 ? Blocks.STONE_BRICKS : roll < 85 ? Blocks.CRACKED_STONE_BRICKS : Blocks.MOSSY_STONE_BRICKS).defaultBlockState();
            // The tide's band by the sea (0k.22): mossy cobblestone and tuff, a mossy stone brick now and then; tuff and the
            // wall's own stone in hot lands (no moss there).
            case TIDE -> (this.climate == Style.Climate.HOT ? roll < 55 ? Blocks.TUFF.defaultBlockState() : this.stone.main().at(roll)
               : (roll < 45 ? Blocks.MOSSY_COBBLESTONE : roll < 80 ? Blocks.TUFF : Blocks.MOSSY_STONE_BRICKS).defaultBlockState());
            // Barnacles (0k.22): pale dead coral fans on the wall's face, three kinds mixed; dry above the water, waterlogged
            // at its top (Material.BARNACLE_WET).
            case BARNACLE -> (roll < 40 ? Blocks.DEAD_BRAIN_CORAL_WALL_FAN : roll < 75 ? Blocks.DEAD_TUBE_CORAL_WALL_FAN : Blocks.DEAD_HORN_CORAL_WALL_FAN)
               .defaultBlockState().setValue(net.minecraft.world.level.block.BaseCoralWallFanBlock.FACING, direction(facing & 3))
               .setValue(BlockStateProperties.WATERLOGGED, (facing & Material.BARNACLE_WET) != 0);
            case WALL_MOSSY -> this.climate == Style.Climate.HOT ? this.stone.main().at(roll)
               : roll < 50 ? Blocks.MOSSY_STONE_BRICKS.defaultBlockState() : Blocks.MOSSY_COBBLESTONE.defaultBlockState();
            case LADDER -> Blocks.LADDER.defaultBlockState().setValue(net.minecraft.world.level.block.LadderBlock.FACING, direction(facing));
            case WALL_TORCH -> Blocks.WALL_TORCH.defaultBlockState().setValue(net.minecraft.world.level.block.WallTorchBlock.FACING, direction(facing & 3));
            // (A cellar's trapdoor, shut in the floor's top half: walked over level.)
            case TRAPDOOR -> Blocks.SPRUCE_TRAPDOOR.defaultBlockState()
               .setValue(net.minecraft.world.level.block.TrapDoorBlock.FACING, direction(Math.max(0, facing)))
               .setValue(net.minecraft.world.level.block.TrapDoorBlock.HALF, net.minecraft.world.level.block.state.properties.Half.TOP);
            case WORKSTATION -> station(facing);
            case BANNER -> banner(facing);
            case BED_HEAD, BED_FOOT -> dyed(facing >> 2, "_bed").setValue(net.minecraft.world.level.block.BedBlock.FACING, direction(facing & 3))
               .setValue(net.minecraft.world.level.block.BedBlock.PART, m == Material.BED_HEAD
                  ? net.minecraft.world.level.block.state.properties.BedPart.HEAD : net.minecraft.world.level.block.state.properties.BedPart.FOOT);
            case CHEST, SUPPLY_CHEST -> Blocks.CHEST.defaultBlockState().setValue(net.minecraft.world.level.block.ChestBlock.FACING, direction(facing & 3));
            // A trade's kit (docs/SHOPS.md): the anvil across the room, a log on its side, cloth and herbs by the place.
            case ANVIL -> Blocks.ANVIL.defaultBlockState().setValue(net.minecraft.world.level.block.AnvilBlock.FACING, direction((facing + 1) & 3));
            case LOG_STACK -> this.block(m).setValue(net.minecraft.world.level.block.RotatedPillarBlock.AXIS, (facing & 1) == 1
               ? net.minecraft.core.Direction.Axis.X : net.minecraft.core.Direction.Axis.Z);
            // A roof trim's log (0y.14): on its side along the facing's axis, stripped inside a town's walls and with its bark
            // outside them (Houses.TRIM_STRIPPED). Never stripped dark oak (the 29th list's 1a.35, "dont use stripped dark oak for roof
            // trims"): a dark oak trim keeps its bark inside the walls too.
            case ROOF_LOG, ROOF_LOG_RICH, ROOF_LOG_POOR, ROOF_LOG_SHOP -> bark(this.block(m), (facing & com.settlements2.core.world.Houses.TRIM_STRIPPED) == 0
               || this.block(m).is(Blocks.DARK_OAK_LOG) || this.block(m).is(Blocks.STRIPPED_DARK_OAK_LOG))
               .setValue(net.minecraft.world.level.block.RotatedPillarBlock.AXIS, (facing & 1) == 1 ? net.minecraft.core.Direction.Axis.X
                  : net.minecraft.core.Direction.Axis.Z);
            case WOOL_BOLT -> dyed(roll % 16, "_wool");
            case FLOWER_POT -> (switch (roll % 5) {
               case 1 -> Blocks.POTTED_POPPY;
               case 2 -> Blocks.POTTED_RED_MUSHROOM;
               case 3 -> Blocks.POTTED_OAK_SAPLING;
               case 4 -> Blocks.POTTED_DANDELION;
               default -> Blocks.POTTED_FERN;
            }).defaultBlockState();
            // A room's small touches (D-5): a rug of the house's colour, candles (lit since 0y.16); a hunter's trophy on the wall (D-4).
            // A garden's trees (by the species in the facing: a cherry, an azalea, a palm), their leaves kept.
            // (3 a spruce and 4 an acacia: the mansion's court trees in the cold and the desert.)
            case GARDEN_LOG -> (facing == 1 ? Blocks.OAK_LOG : facing == 2 ? Blocks.JUNGLE_LOG : facing == 3 ? Blocks.SPRUCE_LOG
               : facing == 4 ? Blocks.ACACIA_LOG : Blocks.CHERRY_LOG).defaultBlockState();
            case GARDEN_LEAVES -> (facing == 1 ? (roll % 3 == 0 ? Blocks.FLOWERING_AZALEA_LEAVES : Blocks.AZALEA_LEAVES) : facing == 2 ? Blocks.JUNGLE_LEAVES
               : facing == 3 ? Blocks.SPRUCE_LEAVES : facing == 4 ? Blocks.ACACIA_LEAVES : Blocks.CHERRY_LEAVES).defaultBlockState().setValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT, true);
            case SHEET -> Blocks.BIRCH_TRAPDOOR.defaultBlockState().setValue(net.minecraft.world.level.block.TrapDoorBlock.OPEN, true)
               .setValue(net.minecraft.world.level.block.TrapDoorBlock.FACING, facing == 1 ? Direction.EAST : Direction.SOUTH);
            case TENT_CLOTH -> dyed(facing, "_wool");
            case LOOT_CHEST -> Blocks.CHEST.defaultBlockState().setValue(net.minecraft.world.level.block.ChestBlock.FACING, direction(facing & 3));
            case CARPET -> dyed(facing, "_carpet");
            case CANDLE -> Blocks.CANDLE.defaultBlockState().setValue(net.minecraft.world.level.block.CandleBlock.CANDLES, Math.max(1, Math.min(4, facing)))
               .setValue(net.minecraft.world.level.block.CandleBlock.LIT, true);
            case WALL_HEAD -> (roll % 3 == 0 ? Blocks.SKELETON_WALL_SKULL : roll % 3 == 1 ? Blocks.ZOMBIE_WALL_HEAD : Blocks.CREEPER_WALL_HEAD).defaultBlockState()
               .setValue(net.minecraft.world.level.block.WallSkullBlock.FACING, direction(facing & 3));
            case BELL -> Blocks.BELL.defaultBlockState().setValue(net.minecraft.world.level.block.BellBlock.FACING, direction(facing & 3))
               .setValue(net.minecraft.world.level.block.BellBlock.ATTACHMENT, net.minecraft.world.level.block.state.properties.BellAttachType.FLOOR);
            case FURNACE -> Blocks.FURNACE.defaultBlockState().setValue(net.minecraft.world.level.block.FurnaceBlock.FACING, direction(facing & 3));
            // A balcony's gate (T-15), shut.
            case BALCONY_GATE -> this.block(m).setValue(net.minecraft.world.level.block.FenceGateBlock.FACING, direction(facing & 3));
            // A flower box's flower (T-8), its kind by the facing.
            case BOX_FLOWER -> (switch (facing % 7) {
               case 1 -> Blocks.DANDELION;
               case 2 -> Blocks.ALLIUM;
               case 3 -> Blocks.CORNFLOWER;
               case 4 -> Blocks.AZURE_BLUET;
               case 5 -> Blocks.OXEYE_DAISY;
               case 6 -> Blocks.PINK_TULIP;
               default -> Blocks.POPPY;
            }).defaultBlockState();
            // A beam lying along its wall (T-1).
            case BEAM -> this.block(m).setValue(net.minecraft.world.level.block.RotatedPillarBlock.AXIS, (facing & 1) == 1
               ? net.minecraft.core.Direction.Axis.X : net.minecraft.core.Direction.Axis.Z);
            // A window's shutter (T-7): standing open against the wall (or shut over the window), at the side away from
            // its facing.
            case WINDOW_SHUTTER, BOX_FRONT -> this.block(m).setValue(net.minecraft.world.level.block.TrapDoorBlock.FACING, direction(facing & 3))
               .setValue(net.minecraft.world.level.block.TrapDoorBlock.OPEN, true);
            // A shop front's shutters (T-14): flat, the let-down one at the top of its block, the canopy at the bottom.
            case SHUTTER, CANOPY -> this.block(m).setValue(net.minecraft.world.level.block.TrapDoorBlock.FACING, direction(facing & 3))
               .setValue(net.minecraft.world.level.block.TrapDoorBlock.HALF, m == Material.SHUTTER
                  ? net.minecraft.world.level.block.state.properties.Half.TOP : net.minecraft.world.level.block.state.properties.Half.BOTTOM);
            case FLAG_CLOTH -> dyed(facing, "_wool");
            case WALL_BANNER -> dyed(facing >> 2, "_wall_banner")
               .setValue(net.minecraft.world.level.block.WallBannerBlock.FACING, direction(facing & 3));
            // (Its pattern, the raid captain's, is set once it stands: ChunkBuilder.ominous.)
            case OMINOUS_BANNER -> Blocks.WHITE_WALL_BANNER.defaultBlockState()
               .setValue(net.minecraft.world.level.block.WallBannerBlock.FACING, direction(facing & 3));
            // (A vault's button on its wall, the iron door's: E2.)
            case BUTTON -> Blocks.POLISHED_BLACKSTONE_BUTTON.defaultBlockState()
               .setValue(net.minecraft.world.level.block.ButtonBlock.FACE, net.minecraft.world.level.block.state.properties.AttachFace.WALL)
               .setValue(net.minecraft.world.level.block.ButtonBlock.FACING, direction(facing & 3));
            case VINE -> Blocks.VINE.defaultBlockState().setValue(net.minecraft.world.level.block.VineBlock.getPropertyForFace(direction(facing)), true);
            case DOOR_LOWER, DOOR_UPPER -> ((facing & Material.DOOR_IRON) != 0 ? Blocks.IRON_DOOR.defaultBlockState() : this.block(m))
               .setValue(net.minecraft.world.level.block.DoorBlock.FACING, direction(facing & 3))
               .setValue(net.minecraft.world.level.block.DoorBlock.HALF, m == Material.DOOR_LOWER
                  ? net.minecraft.world.level.block.state.properties.DoubleBlockHalf.LOWER
                  : net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER)
               .setValue(net.minecraft.world.level.block.DoorBlock.HINGE, (facing & Material.HINGE_RIGHT) != 0
                  ? net.minecraft.world.level.block.state.properties.DoorHingeSide.RIGHT
                  : net.minecraft.world.level.block.state.properties.DoorHingeSide.LEFT);
            // (A bunk's end boards, open doors, and its upper bunk's rails, open trapdoors: 0z.26.)
            case BUNK_END_LOWER, BUNK_END_UPPER -> this.block(m)
               .setValue(net.minecraft.world.level.block.DoorBlock.FACING, direction(facing & 3))
               .setValue(net.minecraft.world.level.block.DoorBlock.OPEN, true)
               .setValue(net.minecraft.world.level.block.DoorBlock.HALF, m == Material.BUNK_END_LOWER
                  ? net.minecraft.world.level.block.state.properties.DoubleBlockHalf.LOWER
                  : net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER)
               .setValue(net.minecraft.world.level.block.DoorBlock.HINGE, (facing & Material.HINGE_RIGHT) != 0
                  ? net.minecraft.world.level.block.state.properties.DoorHingeSide.RIGHT
                  : net.minecraft.world.level.block.state.properties.DoorHingeSide.LEFT);
            case BUNK_RAIL -> this.block(m).setValue(net.minecraft.world.level.block.TrapDoorBlock.FACING, direction(facing & 3))
               .setValue(net.minecraft.world.level.block.TrapDoorBlock.OPEN, true);
            // (The market's bunting: a chain lying along its span.)
            case BUNTING_CHAIN -> this.block(m).setValue(net.minecraft.world.level.block.ChainBlock.AXIS, (facing & 1) == 1
               ? net.minecraft.core.Direction.Axis.X : net.minecraft.core.Direction.Axis.Z);
            default -> this.block(m);
         };
      }

      return this.block(m, shape, facing);
   }

   /** A field's plant (Material.CROP_*, chosen by the planner for the climate), nearly ripe to ripe. */
   private BlockState crop(int kind, int roll) {
      int flower = roll % 4;
      return switch (kind & 15) {
         case Material.CROP_HIVE -> Blocks.BEEHIVE.defaultBlockState().setValue(net.minecraft.world.level.block.BeehiveBlock.FACING, direction(roll % 4));
         case Material.CROP_FLOWER -> (flower == 0 ? Blocks.POPPY : flower == 1 ? Blocks.DANDELION : flower == 2 ? Blocks.CORNFLOWER : Blocks.OXEYE_DAISY)
            .defaultBlockState();
         case Material.CROP_COCOA_POST -> Blocks.JUNGLE_LOG.defaultBlockState();
         case Material.CROP_CANE -> Blocks.SUGAR_CANE.defaultBlockState();
         case Material.CROP_SAPLING -> (this.climate == Style.Climate.HOT ? Blocks.ACACIA_SAPLING : Blocks.SPRUCE_SAPLING).defaultBlockState();
         // A vineyard's grapes.
         case Material.CROP_GRAPE -> Blocks.SWEET_BERRY_BUSH.defaultBlockState().setValue(net.minecraft.world.level.block.SweetBerryBushBlock.AGE, 3);
         // (A garden lot's meadow, 1a.8: short grass, a fern in cold lands.)
         case Material.CROP_MEADOW -> (this.climate == Style.Climate.COLD ? Blocks.FERN : Blocks.SHORT_GRASS).defaultBlockState();
         // (A pod faces the log it hangs on.)
         case Material.CROP_COCOA -> Blocks.COCOA.defaultBlockState().setValue(net.minecraft.world.level.block.CocoaBlock.FACING, direction(kind >> 4))
            .setValue(net.minecraft.world.level.block.CocoaBlock.AGE, 1 + roll % 2);
         case Material.CROP_ROOTS_A -> Blocks.CARROTS.defaultBlockState().setValue(net.minecraft.world.level.block.CropBlock.AGE, 4 + roll % 4);
         case Material.CROP_ROOTS_B -> Blocks.POTATOES.defaultBlockState().setValue(net.minecraft.world.level.block.CropBlock.AGE, 4 + roll % 4);
         case Material.CROP_ROOTS_C -> Blocks.BEETROOTS.defaultBlockState().setValue(net.minecraft.world.level.block.BeetrootBlock.AGE, 2 + roll % 2);
         case Material.CROP_VINE -> (this.climate == Style.Climate.HOT ? Blocks.MELON_STEM : Blocks.PUMPKIN_STEM).defaultBlockState()
            .setValue(net.minecraft.world.level.block.StemBlock.AGE, 7);
         case Material.CROP_FRUIT -> (this.climate == Style.Climate.HOT ? Blocks.MELON : Blocks.PUMPKIN).defaultBlockState();
         case Material.CROP_BUSH -> this.climate == Style.Climate.HOT ? Blocks.CACTUS.defaultBlockState()
            : Blocks.SWEET_BERRY_BUSH.defaultBlockState().setValue(net.minecraft.world.level.block.SweetBerryBushBlock.AGE, 2 + roll % 2);
         default -> Blocks.WHEAT.defaultBlockState().setValue(net.minecraft.world.level.block.CropBlock.AGE, 4 + roll % 4);
      };
   }

   /** A log with its bark (`bark`) or stripped: the same wood's other log by its name, or `log` itself where there is none. */
   private static BlockState bark(BlockState log, boolean bark) {
      net.minecraft.resources.ResourceLocation id = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(log.getBlock());
      String path = id.getPath();
      String other = bark ? (path.startsWith("stripped_") ? path.substring("stripped_".length()) : path) : (path.startsWith("stripped_") ? path : "stripped_" + path);
      if (other.equals(path)) {
         return log;
      }

      Block b = net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(id.getNamespace(), other));
      return b == Blocks.AIR ? log : b.defaultBlockState();
   }

   /** A vanilla block of a dye's colour by its name, e.g. red + "_wool" (a built flag's cloth, a wall banner). */
   private static BlockState dyed(int colour, String suffix) {
      return net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(net.minecraft.resources.ResourceLocation.withDefaultNamespace(
         net.minecraft.world.item.DyeColor.byId(Math.floorMod(colour, 16)).getName() + suffix)).defaultBlockState();
   }

   /** A standing banner: colour (a dye's id) x 16 + rotation. */
   private static BlockState banner(int code) {
      net.minecraft.world.item.DyeColor colour = net.minecraft.world.item.DyeColor.byId(Math.floorMod(code >> 4, 16));
      return net.minecraft.world.level.block.BannerBlock.byColor(colour).defaultBlockState()
         .setValue(net.minecraft.world.level.block.BannerBlock.ROTATION, Math.floorMod(code, 16));
   }

   /** The 13 vanilla workstations (one per profession), by number. */
   private static BlockState station(int code) {
      // Which (the low four bits) and, from Material.station, the way its front faces; a grindstone on the floor.
      int n = Math.floorMod(code, 16);
      int way = code >= 16 ? code / 16 - 1 : -1;
      // A cauldron full of water (user, 2026-10-14: "cauldrons should have water in them").
      if (Math.floorMod(n, Material.WORKSTATIONS) == 7) {
         return Blocks.WATER_CAULDRON.defaultBlockState().setValue(net.minecraft.world.level.block.LayeredCauldronBlock.LEVEL, 3);
      }

      BlockState state = stationBlock(n);
      if (state.hasProperty(net.minecraft.world.level.block.GrindstoneBlock.FACE)) {
         state = state.setValue(net.minecraft.world.level.block.GrindstoneBlock.FACE, net.minecraft.world.level.block.state.properties.AttachFace.FLOOR);
      }

      if (way >= 0 && state.hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING)) {
         state = state.setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING, direction(way));
      }

      return state;
   }

   /** The 13 vanilla workstations (one per profession), by number, as they stand by default. */
   private static BlockState stationBlock(int n) {
      return (switch (Math.floorMod(n, Material.WORKSTATIONS)) {
         case 0 -> Blocks.BLAST_FURNACE;
         case 1 -> Blocks.SMOKER;
         case 2 -> Blocks.CARTOGRAPHY_TABLE;
         case 3 -> Blocks.BREWING_STAND;
         case 4 -> Blocks.COMPOSTER;
         case 5 -> Blocks.BARREL;
         case 6 -> Blocks.FLETCHING_TABLE;
         case 7 -> Blocks.CAULDRON;
         case 8 -> Blocks.LECTERN;
         case 9 -> Blocks.STONECUTTER;
         case 10 -> Blocks.LOOM;
         case 11 -> Blocks.SMITHING_TABLE;
         default -> Blocks.GRINDSTONE;
      }).defaultBlockState();
   }

   private static Direction direction(int facing) {
      return switch (facing) {
         case 1 -> Direction.EAST;
         case 2 -> Direction.SOUTH;
         case 3 -> Direction.WEST;
         default -> Direction.NORTH;
      };
   }

   /** A material in a shape: a bottom slab, or stairs climbing toward `facing` (0 north, 1 east, 2 south, 3 west). */
   public BlockState block(Material m, Material.Shape shape, int facing) {
      if (shape == Material.Shape.FULL) {
         return this.block(m);
      }

      Block slab;
      Block stairs;
      switch (m) {
         case YARD_PAVING -> {
            slab = this.climate == Style.Climate.COLD ? Blocks.DEEPSLATE_BRICK_SLAB : Blocks.STONE_BRICK_SLAB;
            stairs = this.climate == Style.Climate.COLD ? Blocks.DEEPSLATE_BRICK_STAIRS : Blocks.STONE_BRICK_STAIRS;
         }
         case CELLAR_FLOOR -> {
            slab = Blocks.STONE_BRICK_SLAB;
            stairs = Blocks.STONE_BRICK_STAIRS;
         }
         case PAVING -> {
            slab = this.climate == Style.Climate.COLD ? Blocks.POLISHED_DEEPSLATE_SLAB : Blocks.STONE_BRICK_SLAB;
            stairs = this.climate == Style.Climate.COLD ? Blocks.POLISHED_DEEPSLATE_STAIRS : Blocks.STONE_BRICK_STAIRS;
         }
         case WALL, RETAINING -> {
            slab = this.stone.slab();
            stairs = this.stone.stairs();
         }
         case BRIDGE -> {
            slab = this.climate == Style.Climate.COLD ? Blocks.DEEPSLATE_BRICK_SLAB : this.climate == Style.Climate.HOT ? Blocks.CUT_SANDSTONE_SLAB : Blocks.STONE_BRICK_SLAB;
            stairs = this.climate == Style.Climate.COLD ? Blocks.DEEPSLATE_BRICK_STAIRS : this.climate == Style.Climate.HOT ? Blocks.SANDSTONE_STAIRS
               : Blocks.STONE_BRICK_STAIRS;
         }
         case WALL_DARK -> {
            slab = this.stone.footSlab();
            stairs = this.stone.stairs();
         }
         case WALL_TOWER -> {
            slab = this.climate == Style.Climate.HOT ? Blocks.BRICK_SLAB : this.stone.footSlab();
            stairs = this.climate == Style.Climate.HOT ? Blocks.BRICK_STAIRS : this.stone.stairs();
         }
         case STAIR -> {
            slab = this.stone.slab();
            stairs = this.stone.brickStairs();
         }
         // (A house's proud floor beams as upside-down stairs of their wood, the user's word of 2026-11-03: "use upside
         // down stairs for the wood beams".)
         case BEAM -> {
            slab = this.climate == Style.Climate.HOT ? Blocks.ACACIA_SLAB : this.climate == Style.Climate.COLD ? Blocks.SPRUCE_SLAB : Blocks.DARK_OAK_SLAB;
            stairs = this.climate == Style.Climate.HOT ? Blocks.ACACIA_STAIRS : this.climate == Style.Climate.COLD ? Blocks.SPRUCE_STAIRS
               : Blocks.DARK_OAK_STAIRS;
         }
         case ROOF_EDGE -> {
            slab = Blocks.DARK_OAK_SLAB;
            stairs = Blocks.DARK_OAK_STAIRS;
         }
         case ROOF_TRIM -> {
            // (A castle roof's edge, 0x.36 and CR-70: dark in temperate and cold lands, bright in hot ones.)
            slab = this.climate == Style.Climate.HOT ? Blocks.SMOOTH_SANDSTONE_SLAB : Blocks.POLISHED_BLACKSTONE_BRICK_SLAB;
            stairs = this.climate == Style.Climate.HOT ? Blocks.SMOOTH_SANDSTONE_STAIRS : Blocks.POLISHED_BLACKSTONE_BRICK_STAIRS;
         }
         case PLINTH -> {
            // The plinth's foot (T-2).
            slab = this.climate == Style.Climate.HOT ? Blocks.MUD_BRICK_SLAB : Blocks.COBBLED_DEEPSLATE_SLAB;
            stairs = this.climate == Style.Climate.HOT ? Blocks.MUD_BRICK_STAIRS : Blocks.COBBLED_DEEPSLATE_STAIRS;
         }
         case BRACE, CORBEL -> {
            // Knee braces (T-6) and a balcony's corbels (T-15) in the posts' dark timber.
            slab = this.climate == Style.Climate.HOT ? Blocks.ACACIA_SLAB : Blocks.DARK_OAK_SLAB;
            stairs = this.climate == Style.Climate.HOT ? Blocks.ACACIA_STAIRS : Blocks.DARK_OAK_STAIRS;
         }
         case CHIMNEY -> {
            // A chimney's cap (T-12): the slab of its stone.
            slab = this.climate == Style.Climate.HOT ? Blocks.MUD_BRICK_SLAB : Blocks.STONE_BRICK_SLAB;
            stairs = this.climate == Style.Climate.HOT ? Blocks.MUD_BRICK_STAIRS : Blocks.STONE_BRICK_STAIRS;
         }
         case CHIMNEY_POOR -> {
            slab = this.climate == Style.Climate.HOT ? Blocks.MUD_BRICK_SLAB : Blocks.COBBLESTONE_SLAB;
            stairs = this.climate == Style.Climate.HOT ? Blocks.MUD_BRICK_STAIRS : Blocks.COBBLESTONE_STAIRS;
         }
         case ROOF_DARK -> {
            slab = Blocks.DEEPSLATE_TILE_SLAB;
            stairs = Blocks.DEEPSLATE_TILE_STAIRS;
         }
         case ROOF_TILE -> {
            slab = Blocks.BRICK_SLAB;
            stairs = Blocks.BRICK_STAIRS;
         }
         case ROOF_TILE_ROSE -> {
            slab = Blocks.POLISHED_GRANITE_SLAB;
            stairs = Blocks.POLISHED_GRANITE_STAIRS;
         }
         case ROOF_TILE_BROWN -> {
            slab = Blocks.MUD_BRICK_SLAB;
            stairs = Blocks.MUD_BRICK_STAIRS;
         }
         case ROOF_THATCH -> {
            slab = Blocks.BAMBOO_MOSAIC_SLAB;
            stairs = Blocks.BAMBOO_MOSAIC_STAIRS;
         }
         case ROOF_COPPER -> {
            slab = this.climate == Style.Climate.TEMPERATE ? Blocks.WAXED_OXIDIZED_CUT_COPPER_SLAB
               : this.climate == Style.Climate.COLD ? Blocks.WAXED_WEATHERED_CUT_COPPER_SLAB : Blocks.WAXED_CUT_COPPER_SLAB;
            stairs = this.climate == Style.Climate.TEMPERATE ? Blocks.WAXED_OXIDIZED_CUT_COPPER_STAIRS
               : this.climate == Style.Climate.COLD ? Blocks.WAXED_WEATHERED_CUT_COPPER_STAIRS : Blocks.WAXED_CUT_COPPER_STAIRS;
         }
         case ROOF_BLACKSTONE -> {
            slab = Blocks.POLISHED_BLACKSTONE_BRICK_SLAB;
            stairs = Blocks.POLISHED_BLACKSTONE_BRICK_STAIRS;
         }
         case ROOF_PRISMARINE -> {
            slab = Blocks.DARK_PRISMARINE_SLAB;
            stairs = Blocks.DARK_PRISMARINE_STAIRS;
         }
         case ROOF_NETHER -> {
            slab = Blocks.RED_NETHER_BRICK_SLAB;
            stairs = Blocks.RED_NETHER_BRICK_STAIRS;
         }
         case ROOF_DARKWOOD -> {
            slab = Blocks.DARK_OAK_SLAB;
            stairs = Blocks.DARK_OAK_STAIRS;
         }
         case ROOF_OAK -> {
            slab = Blocks.OAK_SLAB;
            stairs = Blocks.OAK_STAIRS;
         }
         case ROOF_SPRUCE -> {
            slab = Blocks.SPRUCE_SLAB;
            stairs = Blocks.SPRUCE_STAIRS;
         }
         case ROOF_TERRACOTTA -> {
            slab = Blocks.SMOOTH_RED_SANDSTONE_SLAB;
            stairs = Blocks.SMOOTH_RED_SANDSTONE_STAIRS;
         }
         case ROOF_QUARTZ -> {
            slab = Blocks.SMOOTH_QUARTZ_SLAB;
            stairs = Blocks.SMOOTH_QUARTZ_STAIRS;
         }
         case ROOF_PRISMARINE_BRICKS -> {
            slab = Blocks.PRISMARINE_BRICK_SLAB;
            stairs = Blocks.PRISMARINE_BRICK_STAIRS;
         }
         case ROOF -> {
            slab = this.climate == Style.Climate.HOT ? Blocks.BRICK_SLAB : Blocks.DARK_OAK_SLAB;
            stairs = this.climate == Style.Climate.HOT ? Blocks.BRICK_STAIRS : Blocks.DARK_OAK_STAIRS;
         }
         case STEP -> {
            // Stone brick where a street climbs (user, 2026-10-13: "instead of cobblestone stairs use stone brick").
            slab = this.climate == Style.Climate.COLD ? Blocks.DEEPSLATE_BRICK_SLAB : Blocks.STONE_BRICK_SLAB;
            stairs = this.climate == Style.Climate.COLD ? Blocks.DEEPSLATE_BRICK_STAIRS : Blocks.STONE_BRICK_STAIRS;
         }
         case STAIR_WOOD, STEP_WOOD, COUNTER, SILL -> {
            slab = this.climate == Style.Climate.HOT ? Blocks.ACACIA_SLAB : Blocks.SPRUCE_SLAB;
            stairs = this.climate == Style.Climate.HOT ? Blocks.ACACIA_STAIRS : Blocks.SPRUCE_STAIRS;
         }
         case DOCK -> {
            // A dock's worn board (M6): the slab of its planks.
            slab = this.climate == Style.Climate.HOT ? Blocks.ACACIA_SLAB : this.climate == Style.Climate.COLD ? Blocks.DARK_OAK_SLAB : Blocks.SPRUCE_SLAB;
            stairs = this.climate == Style.Climate.HOT ? Blocks.ACACIA_STAIRS : this.climate == Style.Climate.COLD ? Blocks.DARK_OAK_STAIRS : Blocks.SPRUCE_STAIRS;
         }
         default -> {
            slab = this.climate == Style.Climate.COLD ? Blocks.COBBLED_DEEPSLATE_SLAB : Blocks.COBBLESTONE_SLAB;
            stairs = this.climate == Style.Climate.COLD ? Blocks.COBBLED_DEEPSLATE_STAIRS : Blocks.COBBLESTONE_STAIRS;
         }
      }

      if (shape == Material.Shape.SLAB) {
         return slab.defaultBlockState();
      }

      if (shape == Material.Shape.SLAB_TOP) {
         return slab.defaultBlockState().setValue(net.minecraft.world.level.block.SlabBlock.TYPE, net.minecraft.world.level.block.state.properties.SlabType.TOP);
      }

      // (An outer corner when the facing says so: Material.STAIR_OUTER_LEFT and STAIR_OUTER_RIGHT, under 16.)
      boolean cornered = facing >= 4 && facing < 16;
      BlockState state = stairs.defaultBlockState().setValue(StairBlock.FACING, direction(cornered ? facing & 3 : facing));
      if (cornered && (facing & Material.STAIR_OUTER_LEFT) != 0) {
         state = state.setValue(StairBlock.SHAPE, net.minecraft.world.level.block.state.properties.StairsShape.OUTER_LEFT);
      } else if (cornered && (facing & Material.STAIR_OUTER_RIGHT) != 0) {
         state = state.setValue(StairBlock.SHAPE, net.minecraft.world.level.block.state.properties.StairsShape.OUTER_RIGHT);
      }

      // A corbel: stairs upside down.
      return shape == Material.Shape.STAIRS_TOP ? state.setValue(StairBlock.HALF, net.minecraft.world.level.block.state.properties.Half.TOP) : state;
   }
}
