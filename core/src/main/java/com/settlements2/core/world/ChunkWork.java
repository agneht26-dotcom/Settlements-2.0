/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import java.util.ArrayList;
import java.util.List;

/**
 * What one settlement builds in one chunk (16 x 16 columns), worked out from its plan alone: for each column it
 * touches, the new ground height and surface, then the blocks set on top (walls, towers, markers, lamps, bridges). The
 * mod applies it in that order: cut or fill each column to its height, then the blocks.
 */
public final class ChunkWork {
   /**
    * A column's new ground: its top block at y, of `top`; the land above is cleared, below it filled. `fill`: the
    * plan has town ground where the world has a little water (a pond, a shallow shore): the water is filled in.
    */
   public record Column(int x, int z, int y, Material top, boolean fill) {
   }

   /** One block. facing: 0 north (-z), 1 east (+x), 2 south (+z), 3 west (-x), -1 none. */
   public record Block(int x, int y, int z, Material material, Material.Shape shape, int facing) {
      public Block(int x, int y, int z, Material material) {
         this(x, y, z, material, Material.Shape.FULL, -1);
      }
   }

   public final int chunkX;
   public final int chunkZ;
   /** A sign post (see SignPosts): its post's foot at x, y, z (on the ground), the crossing it faces, and its arms. */
   public record Sign(int x, int y, int z, double toX, double toZ, List<SignPosts.Arm> arms) {
   }

   /**
    * A building's name board (M5 step 5): a sign on the wall at x, y, z, facing out (0 north, 1 east, 2 south, 3 west);
    * a hanging sign (shops and workshops) or one flat on the wall (houses); its lines.
    */
   public record Board(int x, int y, int z, int facing, boolean hanging, List<String> lines) {
   }

   /**
    * An entity set once the chunk's blocks stand (M5's decorations, D-1 to D-3): a painting or an item frame hung on the
    * wall behind x, y, z, or an armour stand on the floor there; facing: the way it looks (0 north to 3 west). `item`: a
    * painting's pick (any vanilla painting that fits the wall there, by this number), a frame's goods or a stand's
    * armour (see Showcase).
    */
   public record Thing(int kind, int x, int y, int z, int facing, int item) {
      public static final int PAINTING = 0;
      public static final int FRAME = 1;
      public static final int STAND = 2;
      /** A rowing boat moored on the water (a pirate cove's pier, PC-3). */
      public static final int BOAT = 3;
      /** A beast grazing on the common (OC-3): a sheep, its wool's colour the item (0 to 15), or a cow (item COW). */
      public static final int ANIMAL = 4;
      public static final int COW = 100;
      public static final int CHICKEN = 101;
      /** A horse in a castle's stall (step F3), its coat by its place. */
      public static final int HORSE = 102;
      /** A cat in a castle's solar (step S4e4). */
      public static final int CAT = 103;
      /** A pig in a pen (0q.26). */
      public static final int PIG = 104;
      /**
       * A prebuilt castle's stable horses (0x.35, the user's pick: "Every stable horse but the king's and queen's wears iron
       * horse armour, saddled and named, all black; the king's and queen's gold armour"): a knight's, the king's, the queen's.
       */
      public static final int HORSE_KNIGHT = 105;
      public static final int HORSE_KING = 106;
      public static final int HORSE_QUEEN = 107;

      /** Whether an animal's item is a horse of any kind. */
      public static boolean horse(int item) {
         return item == HORSE || item == HORSE_KNIGHT || item == HORSE_KING || item == HORSE_QUEEN;
      }
   }

   /**
    * A structure template set from its corner x, y, z (its id; rotation 0 to 3 quarter turns about its middle), only the
    * part of it in this chunk: the pillagers' outposts' vanilla watchtower (P-4).
    */
   public record Template(String id, int x, int y, int z, int rotation, int size, int w, int d, boolean prebuilt) {
      public Template(String id, int x, int y, int z, int rotation, int size) {
         this(id, x, y, z, rotation, size, size, size, false);
      }

      /**
       * A prebuilt landmark (Prebuilt): its box's lowest corner x, y, z after `rotation` quarter turns clockwise, the box
       * w by d; set whole, its own chests, books and frames kept.
       */
      public static Template prebuilt(String id, int x, int y, int z, int rotation, int w, int d) {
         return new Template(id, x, y, z, rotation, Math.max(w, d), w, d, true);
      }
   }

   public final List<Template> templates = new ArrayList<>();

   /**
    * A castle's prebuilt NBT, in the world where the mod has it (`ChunkLayout.CASTLE_NBT`; the user's pick of 2026-11-05,
    * "Castles become NBT like mansions"): structure `id`, its turned box's lowest corner x, y, z after `turn` quarter turns
    * clockwise, the box w by d (turned); laid only on the chunk's columns `owned` (lx * 16 + lz) from `under` up
    * (Integer.MIN_VALUE: the whole column); its lord's cloth in `colour`. `check` (the smoke's only, else null): what the
    * old way laid on those columns, to compare with.
    */
   public record CastlePiece(String id, int x, int y, int z, int turn, int w, int d, boolean[] owned, int[] under, int colour, List<Block> check) {
   }

   public final List<CastlePiece> castles = new ArrayList<>();

   /**
    * A map to a buried chest in the chest at x, y, z (M8: the bandits' and pirates' chiefs'), its target tx, tz; `kind`
    * "bandits" or "pirates".
    */
   public record TreasureMap(int x, int y, int z, int tx, int tz, String kind) {
   }

   public final List<TreasureMap> maps = new ArrayList<>();

   /**
    * A planted tree (the user's 34th list, 1f.16): a real Minecraft tree, the biome's own (the game's side grows it, whole
    * in this chunk or not at all), its trunk's foot at x, y, z (the block over the ground); `seed` picks its kind and
    * growth. Its trunk is in this chunk, kept TREE_MARGIN in from its sides where it can be. `big`: the biggest growth
    * of those that fit is taken (a village green's old tree, kept BIG_TREE_MARGIN in: the 35th list's 1g.17). `kind`: a
    * vanilla tree feature's name ("cherry", "azalea_tree", "spruce", "acacia": a garden's own kind, the user's picks of
    * 2026-11-19, docs/picks/garden-trees-2026-11-19.json), or null for the biome's own; one that does not fit its chunk
    * stays a sapling of its kind.
    */
   public record Tree(int x, int y, int z, int seed, boolean big, String kind) {
      public Tree(int x, int y, int z, int seed) {
         this(x, y, z, seed, false, null);
      }

      public Tree(int x, int y, int z, int seed, boolean big) {
         this(x, y, z, seed, big, null);
      }
   }

   /** How far in (blocks) from its chunk's sides a planted tree's trunk is kept, for its crown to fit the chunk. */
   public static final int TREE_MARGIN = 3;

   /** The place nearest v (x or z) TREE_MARGIN or more in from its chunk's sides. */
   public static int treeIn(int v) {
      int l = Math.floorMod(v, 16);
      return v - l + Math.max(TREE_MARGIN, Math.min(15 - TREE_MARGIN, l));
   }

   /** How far in from its chunk's sides a big tree's trunk (a green's old tree) is kept: room for a full crown. */
   public static final int BIG_TREE_MARGIN = 6;

   /** Whether a big tree's trunk at x, z stands BIG_TREE_MARGIN or more in from its chunk's sides. */
   public static boolean bigTreeRoom(int x, int z) {
      int lx = Math.floorMod(x, 16);
      int lz = Math.floorMod(z, 16);
      return lx >= BIG_TREE_MARGIN && lx <= 15 - BIG_TREE_MARGIN && lz >= BIG_TREE_MARGIN && lz <= 15 - BIG_TREE_MARGIN;
   }

   /** Whether a tree's trunk at x, z stands TREE_MARGIN or more in from its chunk's sides. */
   public static boolean treeRoom(int x, int z) {
      return treeIn(x) == x && treeIn(z) == z;
   }

   public final List<Tree> trees = new ArrayList<>();
   public final List<Column> columns = new ArrayList<>();
   public final List<Sign> signs = new ArrayList<>();
   public final List<Board> boards = new ArrayList<>();
   public final List<Thing> things = new ArrayList<>();
   public final List<Block> blocks = new ArrayList<>();

   public ChunkWork(int chunkX, int chunkZ) {
      this.chunkX = chunkX;
      this.chunkZ = chunkZ;
   }

   /**
    * Whether there is nothing at all to build here. Every list counts (1m.46, 2026-11-20: a chunk out at sea holding only
    * a ship's part, a template, or a village's boat, a thing, was taken for empty and skipped, so ships were missing or
    * cut off at a chunk's edge).
    */
   public boolean isEmpty() {
      return this.columns.isEmpty() && this.blocks.isEmpty() && this.castles.isEmpty() && this.trees.isEmpty() && this.templates.isEmpty()
         && this.things.isEmpty() && this.signs.isEmpty() && this.boards.isEmpty() && this.maps.isEmpty();
   }
}
