/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

/**
 * What a block is, in the planner's terms; the mod turns each into a block state by the settlement's palette (M4: one
 * temperate palette; M5 adds cultures). Paving and walls come as full blocks, slabs or stairs (see {@link Shape}).
 */
public enum Material {
   AIR,
   /** Keep the land's own surface (grass, sand, snow...) at the new height. */
   NATURAL,
   /** Under the surface where the ground is raised (dirt near the top, stone deeper is the mod's choice). */
   FILL,
   GRASS,
   DIRT_PATH,
   GRAVEL,
   /** Main streets. */
   COBBLE,
   /** Squares and markets. */
   PAVING,
   /** Under a building's footprint until M5 builds it. */
   FOUNDATION,
   /** Under a landmark's footprint. */
   FOUNDATION_LANDMARK,
   /** The outline of a building's footprint, one block high (a placeholder until M5). */
   MARKER,
   MARKER_LANDMARK,
   /** A shed's outline. */
   MARKER_SHED,
   /** Curtain walls and towers (weathered stones mixed in by the palette). */
   WALL,
   /** The darker stone at a wall's foot and in its battlements, and buttresses. */
   WALL_DARK,
   /** The outermost wall's weathered blocks (mossy variants). */
   WALL_MOSSY,
   /** A ladder up the inside of a wall (facing away from the wall). */
   LADDER,
   /** The portcullis drawn up under a gateway's arch. */
   PORTCULLIS,
   /** A tower's pointed roof (stairs round each course, a block at the peak), and the spire on its peak. */
   ROOF,
   /**
    * A gate tower's roof, darker (user, 2026-10-14: "the gate wall segments should be darker in color, including the
    * roofs"); slate (deepslate tiles) on rich houses in cold lands too (R-3).
    */
   ROOF_DARK,
   /**
    * The houses' roofs by the user's picks of 2026-10-15 (docs/ROOFS.md): tile in three tones (R-1, R-2: brick, rose
    * granite, brown mud brick), thatch (R-6: bamboo mosaic, straw-coloured); and the castle towers' copper-green caps (R-5).
    */
   ROOF_TILE,
   ROOF_TILE_ROSE,
   ROOF_TILE_BROWN,
   ROOF_THATCH,
   ROOF_COPPER,
   /**
    * A great building's garden (G-1 to G-7): a tree's trunk and its leaves (the species as the facing: Garden.CHERRY,
    * AZALEA or PALM), and a bed's potted azalea in hot lands.
    */
   GARDEN_LOG,
   GARDEN_LEAVES,
   GARDEN_PLANT,
   /** A backyard's (F-4): a pig sty's mud, a midden's coarse dirt, a washing line's sheet (an open trapdoor; facing 0 hangs along x, 1 along z). */
   YARD_MUD,
   YARD_COARSE,
   SHEET,
   /**
    * The pillagers' camps (M8): a tent's cloth (wool, the dye as the facing), its poles (spruce fences), a chest of loot by
    * the camp's tier (the way it faces, and the tier times 4, as the facing; filled when placed).
    */
   TENT_CLOTH,
   TENT_POLE,
   LOOT_CHEST,
   /** A war camp's forge's glowing pit (magma: no fire spreads from it to the tents, as lava's would). */
   MAGMA,
   /**
    * A villager workstation in a market stall (user, 2026-10-13: "market towns should have stalls/shops for all the
    * available workshops"); which one is given by the facing, 0 to 12 (see WORKSTATIONS).
    */
   WORKSTATION,
   ROOF_FINIAL,
   /** A standing banner on a tower's spire: its colour (0-15, the dye colours) x 16 + its rotation (0-15) as the facing. */
   BANNER,
   /** A built flag's cloth (wool); the facing is its colour, 0-15. */
   FLAG_CLOTH,
   /** A banner on a wall: colour x 4 + the way it faces (0 north, 1 east, 2 south, 3 west). */
   WALL_BANNER,
   /** A house's floors (M5: `Houses`). */
   HOUSE_FLOOR,
   /** A house's ground-storey walls (stone). */
   HOUSE_WALL,
   /** A house's upper walls (timber infill, plaster where hot). */
   HOUSE_UPPER,
   /** A house's corner posts and storey beams (logs). */
   HOUSE_POST,
   /** A window (glass pane). */
   WINDOW,
   /** A chimney's stack (brick by the climate), and the campfire on its top that makes its smoke. */
   CHIMNEY,
   CAMPFIRE,
   /** A bed's two halves (M5 step 6): the facing is the way from foot to head, plus the dye's colour x 4. */
   BED_HEAD,
   BED_FOOT,
   /** Furniture: a chest and a furnace (facing into the room), a crafting table, a barrel, a table (a fence and its top). */
   CHEST,
   FURNACE,
   CRAFTING_TABLE,
   BARREL,
   TABLE,
   TABLE_TOP,
   /** A lantern hung from a ceiling. */
   LANTERN_HANGING,
   /**
    * A medieval shop front (the Pattern Book's T-14, docs/SHOPS.md): the counter in the wall (a wooden slab, its top
    * half: Shape.SLAB_TOP), the shutter let down outside it onto its supports (a trapdoor lying flat at the top of its
    * block) and the upper shutter hooked up over the opening as a canopy (a trapdoor lying flat at the bottom of its
    * block). The trapdoors' facing is the way out of the shop.
    */
   COUNTER,
   SHUTTER,
   CANOPY,
   /**
    * A window's shutter (the Pattern Book's T-7): a trapdoor standing open against the wall beside the window (facing the
    * way out of the wall: it lies on the wall's side of its block), or shut over a poor house's ground-floor window
    * (facing into the house: it lies on the outer side of the window's block). And the window's sill, a wooden top slab
    * under it outside.
    */
   WINDOW_SHUTTER,
   SILL,
   /** A house's beam along a storey line and under the eaves (T-1): a stripped log lying along the wall (facing 1: along x, 2: along z). */
   BEAM,
   /**
    * A knee brace (T-6): an upside-down wooden stair in an upper storey's wall beside a post, just under the beam, its
    * tall side against the post (facing toward it).
    */
   BRACE,
   /**
    * A house's plinth (T-2): the ground storey's bottom row in a darker stone, and stairs of it sloping out along its foot
    * outside (facing the wall).
    */
   PLINTH,
   /**
    * A flower box under an upper window (T-8): the soil outside the wall at the sill's height, a flower on it (its facing
    * the kind of flower, 0 to 6), and a trapdoor standing against its front (facing out, as a window's shutter).
    */
   PLANTER,
   BOX_FLOWER,
   BOX_FRONT,
   /** A pen's corner post (0y.7): a stripped log upright, of the fence's wood. */
   PEN_CORNER,
   /** A flat field's fence (the user's 0k.2): fence posts round it, inside the path. */
   FIELD_FENCE,
   /** A balcony's fence gate (T-15), shut, its facing the way it would open; and a corbel under its deck (dark stairs). */
   BALCONY_GATE,
   CORBEL,
   /** A hot land's flat roof (T-16): its deck (the top storey's ceiling) and the parapet round it. */
   FLAT_ROOF,
   PARAPET,
   /** A chain hanging straight down (a street lamp's lantern hangs on it: T-20). */
   CHAIN,
   /** A watchtower's bell, standing on its floor (the facing its swing), and its supply chest (facing into the room). */
   BELL,
   SUPPLY_CHEST,
   /** The rich wards' houses: dressed stone below, darker timber above, dark-wood posts, a dark roof edge. */
   HOUSE_WALL_RICH,
   HOUSE_UPPER_RICH,
   HOUSE_POST_RICH,
   ROOF_EDGE,
   /**
    * A town's roof edge (0y.14, the user's picks of 2026-11-02): a log of the house's posts' wood (HOUSE_POST, its rich,
    * poor and shop kinds) laid along the eaves and up the gable ends; the facing its axis, odd along x, even along z.
    */
   ROOF_LOG,
   ROOF_LOG_RICH,
   ROOF_LOG_POOR,
   ROOF_LOG_SHOP,
   /** The poor wards' ground storeys (rubble). */
   HOUSE_WALL_POOR,
   /** A vine on a wall's outer face; the facing is the side of its block towards the wall. */
   VINE,
   /** A bush of leaves (persistent) at a wall's foot. */
   BUSH,
   /** The walkway on top of a wall. */
   WALKWAY,
   /** Retaining walls between terraces. */
   RETAINING,
   /**
    * 1m.76 (the user's pick of 2026-11-21, B, "Stone wall + flight"): a street's wall over the bank beside it, stone bricks
    * (deepslate bricks in cold lands; no sandstone in hot ones, the user's 2026-10-14 word on desert walls and paths), and
    * its parapet on top, a wall of the same brick.
    */
   BANK_WALL,
   BANK_RAIL,
   PALISADE,
   /** On top of a palisade post. */
   PALISADE_TIP,
   BRIDGE,
   BRIDGE_RAIL,
   LAMP_POST,
   LANTERN,
   /**
    * A street lamp's post (T-20, redone: user, 2026-10-15, "lantern post needs rework, logs are too ugly"; then "Dark oak
    * fence post"), and the block at its top the arm hangs from.
    */
   LAMP_PILLAR,
   LAMP_CAP,
   /** A street lamp's foot (L-6: stone, deepslate in cold lands, mud brick in hot ones), and a poor ward's torch (L-8). */
   LAMP_FOOT,
   TORCH,
   /** A torch on a wall, pointing the facing's way (0 north, 1 east, 2 south, 3 west): over a tower's walk door (0y.32). */
   WALL_TORCH,
   /** A brazier's or a cresset's fire (L-2, L-4, L-5): a lit campfire, open to be seen (a chimney's is hidden: CAMPFIRE). */
   FIRE_BASKET,
   /** A pasture's water trough (a cauldron full of water). */
   TROUGH,
   /** A shop's or workshop's display and work kit by trade (docs/SHOPS.md §2.4). */
   ANVIL,
   BOOKSHELF,
   PACKED_ICE,
   IRON_BLOCK,
   TARGET,
   /** A bolt of cloth (wool of a colour by its place). */
   WOOL_BOLT,
   /** A flower pot with a plant by its place. */
   FLOWER_POT,
   /** Stone blocks stacked (the mason's). */
   STONE_STACK,
   /** A log lying on its side (facing 1: along x, 2: along z). */
   LOG_STACK,
   /**
    * The small touches in rooms (D-5, the user's pick of 2026-10-15): a rug's carpet (its colour, a dye's number, as the
    * facing) and a candle (1 to 4 of them, as the facing; lit, 0y.16).
    */
   CARPET,
   CANDLE,
   /** A head mounted on a wall, a hunter's trophy (D-4): a skeleton's, a zombie's or a creeper's by its place; facing the way it looks. */
   WALL_HEAD,
   /** A dock's deck (planks), at a water gate. */
   DOCK,
   /** A dock's posts down to the bed. */
   DOCK_POST,
   /** The closed leaves of a gate (planks), round its door. */
   GATE_LEAF,
   /**
    * The doors in the middle of a closed gate, a double door: their lower and upper halves. The facing is given
    * separately, with HINGE_RIGHT added for a door hinged on its right.
    */
   DOOR_LOWER,
   DOOR_UPPER,
   /** Logs framing a gate: a post each side and a beam over it. */
   GATE_FRAME,
   /** The timber upper part of a stone-and-timber wall (planks), its posts (logs) and its parapet (fences). */
   TIMBER,
   TIMBER_POST,
   TIMBER_RAIL,
   /** The stairs up onto a wall: brick of the wall's stone (towns and up), or wood (market towns). */
   STAIR,
   STAIR_WOOD,
   /** Steps where a street climbs (slabs and stairs): stone brick from towns up, wood in smaller settlements. */
   STEP,
   STEP_WOOD,
   /** A buttress against the timber part of a stone-and-timber wall: logs, darker than its planks. */
   BUTTRESS_LOG,
   /** A ploughed field's ground, a haystack on it, and the water of a hot field's watering holes. */
   FARMLAND,
   HAY,
   WATER,
   /**
    * What grows on a field (user, 2026-10-13: crops by the climate, of three). The facing gives the plant: CROP_GRAIN
    * (wheat), CROP_ROOTS_A (carrots), CROP_ROOTS_B (potatoes), CROP_ROOTS_C (beetroot), CROP_VINE (a pumpkin's stem,
    * a melon's in a hot climate), CROP_FRUIT (the pumpkin or melon) or CROP_BUSH (a sweet berry bush in a cold climate,
    * a cactus in a hot one).
    */
   CROP,
   // (ChatGPT's landmarks, 2026-10-15: church, chapel, cathedral, town hall, guild hall, inn, tavern; see docs/CHATGPT-MERGE.md.)
   /** Church-family coloured glass blocks; facing is a vanilla dye colour (0-15). */
   SACRED_GLASS,
   /** Vertical chain supporting a small church chandelier. */
   SACRED_CHAIN,
   /** Three lit vanilla candles on a solid or upper-slab support. */
   SACRED_CANDLE,
   /** Courtyard basin water, distinct from WATER's field-watering-hole contract. */
   SACRED_WATER,
   /** Indoor landmark font, cleric station or lectern; facing uses station(which, way). */
   SACRED_STATION,
   /** Landmark craft: coherent dressed wall texture; full blocks only. */
   SACRED_ASHLAR,
   /** Rough lower masonry; moss is confined to damp temperate bases. */
   SACRED_RUBBLE,
   /** Small repaired masonry panels, distinct from the surrounding ashlar. */
   SACRED_PATCH,
   /** Climate-appropriate smooth stone dressings, including shaped slabs/stairs. */
   SACRED_DRESSED,
   /** Compatible shaped patches on dark stone roofs or hot brick terraces. */
   SACRED_ROOF_PATCH,
   /** Muted terracotta floor inlay; facing selects the two-colour motif. */
   SACRED_INLAY,
   /** Chiselled masonry accents at selected portals and capitals. */
   SACRED_CARVED,
   /** Corner pillars are deliberately darker than the wall family in every climate. */
   SACRED_QUOIN,
   /** Climate-appropriate churchyard wall; hot variants use brick rather than stone brick. */
   SACRED_YARD_WALL,
   /**
    * The paved open ground of the rich wards of towns, cities and capitals and of castles and military wards (the user's
    * 0s.19): stone bricks with cracked and mossy ones (deepslate bricks in cold lands); only the top block, earth below.
    */
   YARD_PAVING,
   /** A village's or hamlet's upper walls in birch on about one house in three (the user: "you can also use birch wood"). */
   HOUSE_UPPER_BIRCH,
   /**
    * The rich roofs by place (the user's Choices picks of 2026-10-16, docs/picks/choices.json): polished blackstone bricks
    * (RT-4, RC-4: castles, forts, the nobles' ward of cold lands), dark prismarine (RT-6, RC-5: the nobles' ward and the
    * harbour), red nether bricks (RT-3: the rich wards), dark oak shingles (RC-2: cold lands), smooth red sandstone (RH-1),
    * smooth quartz (RH-4: the capital's nobles), prismarine bricks (RH-5: desert harbours).
    */
   ROOF_BLACKSTONE,
   ROOF_PRISMARINE,
   ROOF_NETHER,
   ROOF_DARKWOOD,
   ROOF_TERRACOTTA,
   ROOF_QUARTZ,
   ROOF_PRISMARINE_BRICKS,
   /** A wreck's timber (a pirate cove's sunken ship, PC-2): the one wooden block set into water. */
   WRECK,
   /** The poor houses' timber outside the walls (0s.11, the user: "oak and birch instead of spruce and oak"). */
   HOUSE_UPPER_POOR,
   HOUSE_POST_POOR,
   /** A shop's posts: stripped logs, lighter than the houses' (0s.2, the user's pick of 2026-11-01). */
   HOUSE_POST_SHOP,
   /** A field's hedge in temperate lands, and its stone wall in cold ones (0w.1, the user's FM-1 of 2026-10-18). */
   FIELD_HEDGE,
   FIELD_WALL,
   /** A poor house's chimney (cobblestone; mud brick in the hot lands: 0y.31). */
   CHIMNEY_POOR,
   /** Oak-plank roofs among the poor houses' thatch (0s.11: "poor roof could also have oak planks roof"). */
   ROOF_OAK,
   /** Spruce-plank roofs in every climate (a walled village's, with oak and dark oak: 0w.44, RF-6). */
   ROOF_SPRUCE,
   /** A trapdoor in a floor, shut, flush with it (a cellar's way down: FK-9). */
   TRAPDOOR,
   /** A lily pad on still water (a village green's pond). */
   LILY_PAD,
   /** A stone button on a wall, facing the way it looks out (a castle vault's iron door opened by it: step E2). */
   BUTTON,
   /**
    * A castle roof's edge (the 26th list's 0x.36, "the boundaries of the roofs should have a darker or brighter color";
    * the user's pick CR-70, dark in temperate and cold lands, bright in hot ones): polished blackstone bricks, darker
    * than the slate tiles; smooth sandstone, brighter than the desert's red roofs. Its stairs at the eaves, its slabs on
    * the ridge, its blocks round the foot of a tower's roof.
    */
   ROOF_TRIM,
   /** Gold (the grand stair's balustrade in a capital, the user's pick CR-60, P5: "gold in a capital"). */
   GILT,
   /** A lightning rod, pointing up (a castle tower's, the user's PN-4: several stacked, a long rod). */
   LIGHTNING_ROD,
   /**
    * A castle basement's floor (the user's PN-7, 2026-10-27, "the basement floor should be made of stone bricks pallete"):
    * stone bricks, some cracked and mossy, in every climate (the cellars, crypt, dungeon and vault).
    */
   CELLAR_FLOOR,
   /** A cobweb (the user's PN-10, "add some cobwebs to the hidden rooms": a castle's hidden attic rooms). */
   COBWEB,
   /**
    * A bunk's end boards and its upper bunk's rails (the user's bunk bed, the 28th list's 0z.26, read from their save):
    * an open door at each end of the lower bed, its leaf across the bed's end (the facing a side of the bed, HINGE_RIGHT
    * as for doors), and an open trapdoor over each at the upper bed's level, facing out along the bed.
    */
   BUNK_END_LOWER,
   BUNK_END_UPPER,
   BUNK_RAIL,
   /**
    * The nobles' mansion's plaster between its timbers (the user's pick of 2026-11-03, "calcite and its variants for
    * texturing", and their "why are u still using the birch blocks"): calcite with some white terracotta (no diorite, the
    * palettes' rule of 2026-10-13); smooth sandstone in hot lands.
    */
   PLASTER,
   /**
    * The pillagers' palisade (1.0's, the user's pick citadel_4 of 2026-11-03: "dark oak, acacia hot"): its stakes, its
    * watchtowers' posts and its gate frames (dark oak logs, acacia in hot lands); the spike on each stake (a fence, an
    * iron bar on it); and the ominous banner on its outer face (facing 0 north, 1 east, 2 south, 3 west).
    */
   PILLAGER_STAKE,
   PILLAGER_SPIKE,
   PILLAGER_SPIKE_BAR,
   OMINOUS_BANNER,
   /**
    * The tide's band on stone by the sea (0k.22, the user's pick "tide band + fans"): mossy cobblestone and tuff, the
    * stone weathered by the water from its line up two blocks.
    */
   TIDE,
   /** Barnacles on a wall's face by the sea (0k.22): a pale dead coral wall fan, never waterlogged (facing away from the wall). */
   BARNACLE,
   /** A string of the market's bunting (2026-11-16): a chain lying along its span, the axis by the facing (odd: x, even: z). */
   BUNTING_CHAIN,
   /**
    * A hot land's town wall towers and gatehouse towers (1m.66, the user's pick of 2026-11-20, "C with flat roofs": red
    * brick, flat battlement tops): red brick there, elsewhere the wall's dark stone (WALL_DARK).
    */
   WALL_TOWER;

   /** The 13 vanilla workstations, by profession, in the order stalls take them. */
   public static final int WORKSTATIONS = 13;

   /**
    * A workstation's facing value: which one (0 to WORKSTATIONS - 1) and the way it faces (0 north, 1 east, 2 south,
    * 3 west), so its front looks into the room (user, 2026-10-14: workstations "facrd in the wrong direction"). A
    * value under 16 is a workstation with no way given (a market stall's).
    */
   /** A loot chest's tier (in its facing over the way, `tier << 2 | way`) for a castle's treasury: gold, not a camp's arms. */
   public static final int LOOT_TREASURY = 15;
   /** A barnacle's facing with this bit: at the water's top, waterlogged (on a dock's posts and the wall at the waterline; 0k.22). */
   public static final int BARNACLE_WET = 4;
   /** A castle crypt's grave goods (step E3): bones, gold nuggets, candles, now and then an old sword or helm. */
   public static final int LOOT_CRYPT = 14;
   /** A castle treasury's records room (Castles v2 S4f3): books, paper, maps, now and then an enchanted book. */
   public static final int LOOT_RECORDS = 13;

   public static int station(int which, int facing) {
      return which + 16 * (facing + 1);
   }
   public static final int CROP_GRAIN = 0;
   public static final int CROP_ROOTS_A = 1;
   public static final int CROP_ROOTS_B = 2;
   public static final int CROP_ROOTS_C = 3;
   public static final int CROP_VINE = 4;
   public static final int CROP_FRUIT = 5;
   public static final int CROP_BUSH = 6;
   /** A honey farm (user, 2026-10-14: "farms could also have beehives/honey farms"): a beehive, and the flowers round it. */
   public static final int CROP_HIVE = 7;
   public static final int CROP_FLOWER = 8;
   /**
    * A cocoa grove (user, 2026-10-14: "crops should include cocobeans"): a post of jungle log, and a pod on its side
    * (the way from the pod to its post, 0 north to 3 west, times 16 added).
    */
   public static final int CROP_COCOA_POST = 9;
   public static final int CROP_COCOA = 10;
   /** Sugar cane, two high, beside a hot field's watering hole. */
   public static final int CROP_CANE = 11;
   /** A sapling (a woodlot's youngest band, or replanted by a stump: 0t.14), of the woodlot's own wood by the climate. */
   public static final int CROP_SAPLING = 12;
   /** A vineyard's grapes: a sweet berry bush, ripe, under the trellis's leaves. */
   public static final int CROP_GRAPE = 13;
   /** Long grass in a meadow (1a.8, a poor ward's garden lot): short grass, a fern in cold lands. */
   public static final int CROP_MEADOW = 15;

   /**
    * Added to a stair's facing (under 16): an outer corner, its left or right (Minecraft's stair shapes; blocks are set
    * without their neighbours shaping them, so a corner says so itself).
    */
   public static final int STAIR_OUTER_LEFT = 4;
   public static final int STAIR_OUTER_RIGHT = 8;

   /** Added to a door's facing: hinged on its right (the left door of a double door is hinged on its left). */
   public static final int HINGE_RIGHT = 4;
   /** Added to a door's facing: an iron door (a castle vault's, opened by the buttons beside it). */
   public static final int DOOR_IRON = 8;
   /**
    * ChatGPT's landmark flags (merged 2026-10-16): a legacy roof flag kept for compatibility, the native palette choosing
    * the roof (its `ROOF_TILE`, renamed here: our `ROOF_TILE` is the brick roof tile); a barrel's explicit horizontal front.
    */
   public static final int ROOF_TILE_FLAG = 16;
   /** Explicit horizontal barrel front; unflagged legacy barrels keep their supplied palette behavior. */
   public static final int BARREL_FRONT = 16;

   /**
    * Whether the world's snow is kept off a top of this (NoSnow): the squares (the 36th list's 1h.13) and, since the 39th
    * list's 1k.11 (the user, 2026-11-14: "there shouldnt be any snow layer on top of roads and settlements paths"), the
    * streets, lanes and paths too.
    */
   public boolean snowFree() {
      return this == PAVING || this == COBBLE || this == DIRT_PATH || this == GRAVEL;
   }

   /** Full block, bottom slab, stairs (climbing toward the facing), or stairs upside down (a corbel, its thick side toward the facing). */
   public enum Shape {
      FULL,
      SLAB,
      /** A slab in the upper half of its block (a ledge level with a walk). */
      SLAB_TOP,
      STAIRS,
      STAIRS_TOP
   }
}
