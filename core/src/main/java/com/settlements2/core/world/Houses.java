/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import com.settlements2.core.Fast;
import com.settlements2.core.city.CityPlan;
import java.util.List;
import java.util.Set;

/**
 * The houses on the lots (M5 steps 1 and 2, `docs/BUILDINGS.md`): from a lot's footprint, its storeys and its terrace, the
 * building's mass and shell. The floor on the terrace; walls on the footprint's edge, stone on the ground storey and
 * timber above (the climate's palette: `Palette`), log posts at the corners and along each storey's line; glass panes
 * in the middle of each storey every third block; a door on the street side; a floor every four blocks up; a gable
 * roof along the longer side, a block over the walls all round, its ends walled. Worked out from the plan alone, so
 * every chunk of a building agrees; each chunk takes the blocks that fall in it.
 */
public final class Houses {
   /** What M5's first step builds: houses, shops, workshops and warehouses (the landmarks and sheds come later). */
   /** (The nobles' mansions since 2026-10-17: their ward stood empty, and the user's "fancy" roofs are theirs.) */
   static final Set<String> USES = Set.of("house", "shop", "workshop", "warehouse", "barracks", "tavern", "inn", "smithy", "guardhouse",
      "guild_hall", "town_hall", "bathhouse", "granary");
   /** A storey: its floor and three blocks of room. */
   static final int STOREY = 4;

   private Houses() {
   }

   static boolean builds(CityPlan.Plot plot) {
      return plot.footprint() != null && plot.landmark() == null && USES.contains(plot.use()) && plot.footprint().size() >= 3;
   }

   /** The blocks of the house on `plot` (standing on `base`) that fall in the chunk at x0, z0. */
   static void blocks(CityPlan.Plot plot, int base, int x0, int z0, List<ChunkWork.Block> out) {
      blocks(plot, base, false, null, x0, z0, out);
   }

   /**
    * The ground round a house, from the plan alone (so every chunk of it agrees): where its door may open and its path
    * run.
    */
   interface Around {
      /** Nobody walks here: another lot, a shed, a wall, water, fields. */
      int BLOCKED = Integer.MIN_VALUE;

      /** The height of block x, z's ground if it is the house's own yard or a street, else BLOCKED. */
      int height(int x, int z);

      /** Whether block x, z is a street (where a door's path ends). */
      boolean street(int x, int z);

      /** Whether the settlement is in a hot land (its houses have flat roofs: T-16). */
      default boolean hot() {
         return false;
      }

      /** Whether the settlement is in a cold land (its rich houses roofed in slate: R-3). */
      default boolean cold() {
         return false;
      }

      /** The house's own lot's number in the plan, or -1 when not known (no yard is laid out then). */
      default int plot() {
         return -1;
      }

      /** Whether the house stands by the water (a fisherman's house: FK-5). */
      default boolean waterside() {
         return false;
      }

      /** The number of the lot block x, z lies on; -1 a street, -2 none to walk on (water, a wall, the open land). */
      default int lot(int x, int z) {
         return -2;
      }

      /** The number of the house lot block x, z lies on, or -1 (a street, an open space, any other lot). */
      default int house(int x, int z) {
         return -1;
      }

      /** Whether block x, z is within a block and a half of another house's footprint (its shutters, sills, plinth). */
      default boolean nearHouse(int x, int z) {
         return false;
      }

      /** Whether block x, z lies on a market square (its houses' fronts get cloth awnings: see awning). */
      default boolean square(int x, int z) {
         return false;
      }

      /** The house's yard, laid out once (see Yard). */
      default Yard yard(java.util.function.Supplier<Yard> make) {
         return make.get();
      }

      /** Whether `plot` stands inside an inner ring wall: its roof a rich ward's (0w.8, RF-1). */
      default boolean ringed(CityPlan.Plot plot) {
         return false;
      }

      /** Whether the settlement has a wall (a village's palisade): its village houses roofed in wood (0w.44). */
      default boolean walled() {
         return false;
      }

      /** The settlement's tier ("hamlet" to "capital"; "" when not known). */
      default String tier() {
         return "";
      }

      /** The paving of the street at block x, z (a door's path is laid in it). */
      default Material paving(int x, int z) {
         return Material.DIRT_PATH;
      }

      /** The house's door, worked out once for the whole plan (`make` on the first ask; every chunk gets the same). */
      default Door door(java.util.function.Supplier<Door> make) {
         return make.get();
      }

      /**
       * The 39th list's 1k.35: block x, z's height where it lies in another lot's yard (a block off its house, its sheds and
       * its landmark), else BLOCKED. A house whose every way out is closed by its neighbours walks over a yard to the street.
       */
      default int yard(int x, int z) {
         return BLOCKED;
      }
   }

   /** An Around whose ground also takes in the neighbours' yards (Around.yard) where its own is blocked (1k.35). */
   static final class Yards implements Around {
      private final Around around;

      Yards(Around around) {
         this.around = around;
      }

      @Override
      public int height(int x, int z) {
         int h = this.around.height(x, z);
         return h != BLOCKED ? h : this.around.yard(x, z);
      }

      @Override
      public boolean street(int x, int z) {
         return this.around.street(x, z);
      }
   }

   /** How far a door's path may run to the street (blocks). */
   static final int PATH = 12;
   /** How many rows of a slanting face may be cut off to give its door a straight wall. */
   static final int TRIM = 2;

   /**
    * A door: its wall block (raster i, j), the way it faces, the footprint's rows past `row` cut off (Integer.MAX_VALUE:
    * none), its path's width (0: no path found) and the side of the path's second line (+1 or -1 along the face).
    */
   record Door(int i, int j, int facing, int row, int width, int side) {
   }

   /** The wards of the rich and of the poor (their houses' materials: user, 2026-10-14, "buildings should have tiers"). */
   static final Set<String> RICH = Set.of("patriciate", "merchant", "administration");
   /** The tiers whose houses stand on a plinth (T-2, "for higher tier"). */
   static final Set<String> PLINTH_TIERS = Set.of("town", "city", "capital");
   /** Added to a roof trim log's facing (its axis, 0 or 1): the stripped log (inside a town's walls: 0y.14). */
   public static final int TRIM_STRIPPED = 2;
   static final Set<String> POOR = Set.of("slum");
   /** The pillagers' ward (M8: a fortress's barracks). */
   public static final String PILLAGER = "pillager";
   /** Whether a material is a house roof's covering (shingles, tile, slate or thatch). */
   static boolean roofing(Material m) {
      return m == Material.ROOF || m == Material.ROOF_TILE || m == Material.ROOF_TILE_ROSE || m == Material.ROOF_TILE_BROWN || m == Material.ROOF_THATCH
         || m == Material.ROOF_DARK || m == Material.ROOF_COPPER || m == Material.ROOF_BLACKSTONE || m == Material.ROOF_PRISMARINE || m == Material.ROOF_NETHER
         || m == Material.ROOF_DARKWOOD || m == Material.ROOF_TERRACOTTA || m == Material.ROOF_QUARTZ || m == Material.ROOF_PRISMARINE_BRICKS
         || m == Material.ROOF_OAK || m == Material.ROOF_SPRUCE;
   }

   /** The patterned courses' house (RT-8): its roof in deepslate tile, every third course and the ridge in blackstone. */
   static final Material PATTERN = Material.ROOF_DARK;

   /**
    * A house's roof covering by its climate and place (the user's Choices picks of 2026-10-16 and their words for the
    * places: "rich" the merchants' and administration wards' houses, "fancy" the nobles' (patriciate) ward of cities and
    * capitals, "super rich" the capital's nobles, "castle/fort" the castle and military wards, "harbour" the docks), one
    * of each set by a hash of the house's place (`roll`, 0 to 99; by x + z alone a whole ward fell on two of three); `pattern`
    * set for patterned courses (RT-8). Elsewhere, as before:
    * thatch outside the walls and in villages and hamlets, shingles inside. (Mangrove for rich houses in swamps, RT-7,
    * waits for the biome to reach the planner.)
    */
   static Material roofing(boolean hot, boolean cold, String ward, String tier, boolean outside, int roll, boolean[] pattern) {
      boolean big = "city".equals(tier) || "capital".equals(tier);
      boolean fancy = "patriciate".equals(ward) && big;
      boolean castle = "castle".equals(ward) || "military".equals(ward);
      boolean harbour = "docks".equals(ward) && PLINTH_TIERS.contains(tier);
      boolean rich = RICH.contains(ward) && PLINTH_TIERS.contains(tier);
      boolean small = outside || "hamlet".equals(tier) || "village".equals(tier);
      // The poor houses outside the walls thatched, one in three roofed in oak planks (0s.11).
      Material thatch = outside && roll % 3 == 0 ? Material.ROOF_OAK : Material.ROOF_THATCH;
      if (cold) {
         // RC-1 slate on the rich, RC-2 dark oak and RC-6 spruce shingles on the rest, RC-3 copper, RC-4 blackstone, RC-5
         // dark prismarine on the nobles', the castles' and the harbour's.
         return castle ? Material.ROOF_BLACKSTONE
            : fancy ? new Material[]{Material.ROOF_COPPER, Material.ROOF_BLACKSTONE, Material.ROOF_PRISMARINE}[roll % 3]
            : harbour ? (roll % 2 == 0 ? Material.ROOF_COPPER : Material.ROOF_PRISMARINE)
            : RICH.contains(ward) ? Material.ROOF_DARK
            // (The small houses in dark oak shingles where it snows, not thatch (bamboo), oak or spruce: 1a.13, 1f.14.)
            : Material.ROOF_DARKWOOD;
      }

      if (hot) {
         // (Only the houses pitched in hot lands: see `pitchedHot`.) RH-5 by the harbour, RH-1 to RH-3 and RH-6 on the
         // nobles', RH-1 to RH-3 and RH-7 on the rich. (No white quartz on the capital's nobles' since 2026-10-31: the
         // user's 0w.38, "i dont like the qaurts roof tiles", and RF-5 "nothing": the other nobles' roofs share its place.)
         return harbour ? Material.ROOF_PRISMARINE_BRICKS
            : fancy ? new Material[]{Material.ROOF_TERRACOTTA, Material.ROOF_TILE_ROSE, Material.ROOF_TILE, Material.ROOF_COPPER}[roll % 4]
            : new Material[]{Material.ROOF_TERRACOTTA, Material.ROOF_TILE_ROSE, Material.ROOF_TILE, Material.ROOF_TILE_BROWN}[roll % 4];
      }

      // Temperate: RT-1 deepslate tiles and RT-4 blackstone on castles and forts; RT-2 green copper, RT-6 dark prismarine
      // and RT-8 patterned courses on the nobles'; RT-6 by the harbour; RT-0 the three tile tones and RT-3 red nether
      // bricks on the rich.
      if (castle) {
         return roll % 2 == 0 ? Material.ROOF_DARK : Material.ROOF_BLACKSTONE;
      }

      if (fancy) {
         pattern[0] = roll % 3 == 2;
         return new Material[]{Material.ROOF_COPPER, Material.ROOF_PRISMARINE, PATTERN}[roll % 3];
      }

      // (Each rich colour as common as the others, one to a street side: the user's 0w.9, RF-2, 2026-10-31; red tile had
      // been three times brown's and the nether brick's.)
      return harbour ? Material.ROOF_PRISMARINE : rich ? RICH_ROOFS[roll % RICH_ROOFS.length]
         : small ? thatch : Material.ROOF;
   }

   /**
    * A roll shared by the houses of one street side (the user's answer of 2026-10-17, "one roof per street", after "current
    * rich or fancy etc roof structure distribution is bad": a lone red roof among brown ones, pink ones here and there): by
    * the line their fronts lie on (its heading to four degrees, its distance from the origin to four blocks); by the
    * house's own place where it has no front.
    */
   static int streetRoll(CityPlan.Plot plot, int minX, int minZ) {
      List<double[]> f = plot.front();
      if (f == null || f.size() < 2) {
         return ChunkLayout.hash(minX, 5, minZ);
      }

      double[] a = f.get(0);
      double[] b = f.get(f.size() - 1);
      if (Fast.hypot(b[0] - a[0], b[1] - a[1]) < 1e-6) {
         return ChunkLayout.hash(minX, 5, minZ);
      }

      double angle = Math.atan2(b[1] - a[1], b[0] - a[0]);
      angle = angle < 0.0 ? angle + Math.PI : angle >= Math.PI ? angle - Math.PI : angle;
      double d = -a[0] * Math.sin(angle) + a[1] * Math.cos(angle);
      return ChunkLayout.hash((int)Math.round(Math.toDegrees(angle) / 4.0) % 45, 13, (int)Math.floor(d / 4.0));
   }

   /** Whether a hot land's house has a pitched tile roof rather than a flat one (RH-0 and RH-1 to RH-7: the better houses). */
   static boolean pitchedHot(String ward, String tier) {
      return PLINTH_TIERS.contains(tier) && (RICH.contains(ward) || "docks".equals(ward));
   }

   /**
    * A walled village's roof (the user's 0w.44, "Villages with walls should have oak,spruce,dark-oak roofs"; RF-6, "a mix
    * everywhere"): one of the three by the street side's roll.
    */
   static Material villageWood(int roll, boolean cold) {
      // (Dark oak where it snows, no oak or spruce: the user's 29th list, 1a.13, and 34th, 1f.14.)
      if (cold) {
         return Material.ROOF_DARKWOOD;
      }

      return new Material[]{Material.ROOF_OAK, Material.ROOF_SPRUCE, Material.ROOF_DARKWOOD}[Math.floorMod(roll, 3)];
   }

   /**
    * The ward a house's roof is chosen by: inside an inner ring wall every ward roofs as a rich one (the user's 0w.8, "inner
    * wards always rich or fancy"; RF-1, "every ward inside an inner wall rich", 2026-10-31), the nobles' keeping theirs.
    */
   static String roofWard(CityPlan.Plot plot, Around around) {
      return roofWard(plot, around != null && around.ringed(plot));
   }

   /** The same, `ringed` whether the plot stands inside an inner ring wall. */
   static String roofWard(CityPlan.Plot plot, boolean ringed) {
      return ringed && !RICH.contains(plot.ward()) && !"castle".equals(plot.ward()) && !"military".equals(plot.ward()) ? "merchant" : plot.ward();
   }

   /** Whether `plot`'s building stands inside one of the plan's inner ring walls. */
   static boolean ringed(CityPlan plan, CityPlan.Plot plot) {
      if (plot.footprint() == null) {
         return false;
      }

      double[] c = Shapes.centre(plot.footprint());
      for (CityPlan.Wall w : plan.walls()) {
         if ("ring".equals(w.kind()) && Shapes.inside(w.line(), c[0], c[1])) {
            return true;
         }
      }

      return false;
   }

   /** The rich wards' roofs (R-2, RF-2): red brick, rose granite and brown mud brick tile and red nether brick, one each. */
   static final Material[] RICH_ROOFS = {Material.ROOF_TILE, Material.ROOF_TILE_ROSE, Material.ROOF_TILE_BROWN, Material.ROOF_NETHER};

   /**
    * The blocks of the house on `plot` that fall in the chunk; `outside` the walls a house has one storey (user,
    * 2026-10-14: "buildings outside the walls should mostly be only 1 floor").
    */
   static void blocks(CityPlan.Plot plot, int base, boolean outside, Around around, int x0, int z0, List<ChunkWork.Block> out) {
      blocks(plot, base, outside, around, x0, z0, out, null, null);
   }

   /** Family names for the houses' boards (the trades' own surnames, as in the Middle Ages). */
   static final String[] FAMILIES = {"Archer", "Baker", "Brewer", "Carter", "Chandler", "Cooper", "Fisher", "Fletcher", "Hunter", "Mason",
      "Miller", "Potter", "Shepherd", "Smith", "Tanner", "Taylor", "Thatcher", "Turner", "Walker", "Ward", "Webb", "Wright"};
   /**
    * The shops' trades (sellers; vanilla's professions first, so M8's villagers can take them up). The fletching table's
    * shop is the ranger's (user, 2026-10-14: "change name from bowyer to hunter or ranger"; the hunter is 0k.19's tanner).
    */
   static final String[] SHOPS = {"Armor shop", "Weapon shop", "Tool shop", "Butcher", "Fishmonger", "Bookseller", "Map shop",
      "Leather goods", "Wool shop", "Ranger", "Apothecary", "Grocer", "Baker"};
   /** The workshops' trades (makers). */
   static final String[] WORKSHOPS = {"Armorer", "Weaponsmith", "Toolsmith", "Mason", "Fletcher", "Tannery", "Weaver", "Cartographer",
      "Cooper", "Carpenter"};

   /** The workstations (`Material.WORKSTATION`'s numbers; -1 a crafting table) of the shops' and workshops' trades. */
   static final int[] SHOP_STATIONS = {0, 12, 11, 1, 5, 8, 2, 7, 10, 6, 3, 4, 1};
   static final int[] WORKSHOP_STATIONS = {0, 12, 11, 9, 6, 7, 10, 2, 5, -1};

   /**
    * The trades' display and work kits (docs/SHOPS.md §2.4; user, 2026-10-14: "shop structures like toolsmith etc should
    * resemble a shop structure"; the fronts first, then these): pieces stood along the trade room's walls after its
    * workstation. A piece is one of KIT_MATERIALS (its index), a barrel (200), hay (201), a chest (202) or a second
    * workstation (100 and its number).
    */
   static final Material[] KIT_MATERIALS = {Material.ANVIL, Material.BOOKSHELF, Material.PACKED_ICE, Material.IRON_BLOCK, Material.TARGET,
      Material.WOOL_BOLT, Material.FLOWER_POT, Material.STONE_STACK, Material.LOG_STACK};
   static final int[][] SHOP_KITS = {
      {0, 111, 107, 3},       // armor shop: anvil, smithing table, cauldron, iron block
      {0, 111, 200, 4},       // weapon shop: anvil, smithing table, barrel of arrows, target
      {0, 112, 202},          // tool shop: anvil, grindstone, chest
      {107, 200, 201},        // butcher: cauldron, barrel, hay
      {2, 2, 200, 107},       // fishmonger: packed ice, barrel, cauldron
      {1, 1, 1},              // bookseller: bookshelves
      {108, 110, 1},          // map shop: lectern, loom, bookshelf
      {107, 200, 104},        // leather goods: cauldron, barrel, composter
      {5, 5, 5},              // wool shop: bolts of cloth
      {4, 201, 200},          // ranger: target, hay, barrel
      {107, 6, 1},            // apothecary: cauldron, herbs in a pot, bookshelf
      {200, 201, 6},          // grocer: barrel, hay, a pot of greens
      {201, 200, 101}};       // baker: hay (grain), barrel, a second oven
   static final int[][] WORKSHOP_KITS = {
      {0, 111, 107},          // armorer
      {0, 111, 4},            // weaponsmith
      {0, 112, 202},          // toolsmith
      {7, 7, 7},              // mason: stone stacked
      {4, 201, 200},          // fletcher
      {107, 107, 200},        // tannery
      {5, 5, 5},              // weaver
      {108, 1, 1},            // cartographer
      {200, 200, 8},          // cooper: barrels, a log
      {8, 8, 200}};           // carpenter: logs

   /** The fisherman's trade (FK-5): his workstation the barrel (vanilla's fisherman's), a smoker and a cauldron by it. */
   static final String FISHERMAN = "Fisherman";
   static final int FISHER_STATION = 5;
   static final int[] FISHER_KIT = {101, 200, 107};

   /**
    * Whether a workshop is a fisherman's (FK-5, the user's pick of 2026-10-18): every other one of the docks ward's (its
    * quays' makers otherwise), by its place, so every chunk agrees.
    */
   static boolean fisher(CityPlan.Plot plot) {
      return "workshop".equals(plot.use()) && "docks".equals(plot.ward()) && plot.footprint() != null && lot(plot) % 2 == 0;
   }

   /** A number for the building, from its place (its trade or family: the same in every chunk). */
   private static int lot(CityPlan.Plot plot) {
      double[] box = Shapes.box(plot.footprint());
      return Math.floorMod((int)Math.floor(box[0]) * 73 + (int)Math.floor(box[1]) * 151, 1 << 16);
   }

   /**
    * A shop's colour (a dye's, 0-15) by its trade, for its awning and banner (0s.2): the trades in SHOPS' order, in the
    * earthy dyes mostly (vintage), none white, the awnings' other stripe.
    */
   static final int[] SHOP_COLOURS = {7, 15, 8, 14, 9, 11, 3, 12, 6, 13, 10, 1, 4};

   static int colour(CityPlan.Plot plot) {
      return SHOP_COLOURS[lot(plot) % SHOPS.length];
   }

   /** How far out from the door a market square must lie for its house to get an awning (blocks). */
   static final int AWNING_REACH = 12;

   /** The awning's stripes (dyes, 0-15): the climate's, the second a white or, in a hot land, yellow. */
   private static int[] awningStripes(Around around) {
      return around.hot() ? new int[]{1, 4} : around.cold() ? new int[]{11, 0} : new int[]{14, 0};
   }

   /**
    * A cloth awning over a street door that opens onto a market square (the user's Gemini pictures of 2026-11-16): two rows
    * of striped wool a block out from the wall and the next, over the door and the wall either side of it (up to two blocks
    * each way, where the same face runs on), at the height of the door's hood (3 up: the door, 2 high, and the hood's name
    * board under it; two blocks clear under the second row); a fence post under each outer corner (not in the path's lane);
    * a lantern under the near row. Worked from the plan alone, so every chunk agrees; none where the ground before the door
    * is not level, nor over the outside stairs or a balcony; the blocks outside the chunk are left to its chunk. Returns
    * whether the house has one (its hood is then not laid).
    */
   private static boolean awning(CityPlan.Plot plot, boolean[][] in, boolean[][] low, int w, int l, int minX, int minZ, int base, int doorI, int doorJ,
      int doorFacing, Door door, int bay, Around around, java.util.Set<Long> flightCells, java.util.Set<Long> deck, int x0, int z0, List<ChunkWork.Block> out) {
      int fx = doorFacing == 1 ? 1 : doorFacing == 3 ? -1 : 0;
      int fz = doorFacing == 2 ? 1 : doorFacing == 0 ? -1 : 0;
      int ax = fz != 0 ? 1 : 0;
      int az = fx != 0 ? 1 : 0;
      int dx = minX + doorI - 1;
      int dz = minZ + doorJ - 1;
      boolean square = false;
      for (int s = 1; s <= AWNING_REACH && !square; s++) {
         for (int side = -3; side <= 3 && !square; side += 3) {
            square = around.square(dx + fx * s + ax * side, dz + fz * s + az * side);
         }
      }

      if (!square) {
         return false;
      }

      // The wall's run either side of the door: its blocks on the door's face (the same way out), at most two a side, and
      // the ground before them level and open (cut short at the first block that is not).
      int[] reach = new int[2];
      for (int n = 0; n < 2; n++) {
         int dir = n == 0 ? -1 : 1;
         for (int t = 1; t <= 2; t++) {
            int i = doorI + ax * dir * t;
            int j = doorJ + az * dir * t;
            boolean ok = i >= 1 && j >= 1 && i <= w && j <= l && low[i][j] && outward(low, i, j) == doorFacing;
            for (int r = 1; r <= 2 && ok; r++) {
               int x = dx + fx * r + ax * dir * t;
               int z = dz + fz * r + az * dir * t;
               long key = ((long)x << 32) ^ (z & 0xffffffffL);
               ok = around.height(x, z) == base && !flightCells.contains(key) && !deck.contains(key);
            }

            if (!ok) {
               break;
            }

            reach[n] = t;
         }
      }

      // (The door's own two blocks out must be open too.)
      for (int r = 1; r <= 2; r++) {
         int x = dx + fx * r;
         int z = dz + fz * r;
         long key = ((long)x << 32) ^ (z & 0xffffffffL);
         if (around.height(x, z) != base || flightCells.contains(key) || deck.contains(key)) {
            return false;
         }
      }

      int lo = -reach[0];
      int hi = reach[1];
      // (The door under it, not at its end: the posts stand clear of the path's two lanes, the door's and its side's.)
      if (lo > -1 || hi < 1) {
         return false;
      }

      int[] stripes = awningStripes(around);
      for (int t = lo; t <= hi; t++) {
         for (int r = 1; r <= 2; r++) {
            int x = dx + fx * r + ax * t;
            int z = dz + fz * r + az * t;
            if (x < x0 || x > x0 + 15 || z < z0 || z > z0 + 15) {
               continue;
            }

            // (Not over the door's own outside block, where its name board hangs, nor a shop counter's block, which has its own.)
            int wi = doorI + ax * t;
            int wj = doorJ + az * t;
            boolean counter = r == 1 && t != 0 && counter(plot, in, wi, wj, w, l, doorI, doorJ, doorFacing, bay);
            if (r == 1 && t == 0 || counter) {
               continue;
            }

            int stripe = Math.floorMod(ax == 1 ? x : z, 2) == 0 ? stripes[0] : stripes[1];
            out.add(new ChunkWork.Block(x, base + 3, z, Material.TENT_CLOTH, Material.Shape.FULL, stripe));
            if (r == 1 && t != 0 && t != door.side() * Math.abs(t)) {
               out.add(new ChunkWork.Block(x, base + 2, z, Material.LANTERN_HANGING));
            }
         }
      }

      // The posts: under the far row's ends, but not where the path's second lane runs out from the door.
      for (int end : new int[]{lo, hi}) {
         int x = dx + fx * 2 + ax * end;
         int z = dz + fz * 2 + az * end;
         if (end == 0 || end == door.side() || x < x0 || x > x0 + 15 || z < z0 || z > z0 + 15) {
            continue;
         }

         out.add(new ChunkWork.Block(x, base + 1, z, Material.TENT_POLE));
         out.add(new ChunkWork.Block(x, base + 2, z, Material.TENT_POLE));
      }

      return true;
   }

   /** The side of a shop's door (along its face, +1 or -1) its banner hangs on. */
   private static int bannerSide(CityPlan.Plot plot) {
      return lot(plot) / SHOPS.length % 2 == 0 ? 1 : -1;
   }

   /**
    * A building's board: its name, and on a shop or a workshop a line saying which (the user's 0y.45, 2026-11-02: "let
    * people know which is workshop and shop on signboards").
    */
   static List<String> board(CityPlan.Plot plot) {
      List<String> lines = name(plot);
      String kind = "shop".equals(plot.use()) ? "Shop" : "workshop".equals(plot.use()) ? "Workshop" : null;
      return kind == null ? lines : java.util.stream.Stream.concat(lines.stream(), java.util.stream.Stream.of(kind)).toList();
   }

   /** Sign names other than the trade's own: the armour shop's, the baker's, the fishmonger's, the weapon shop's; the armourer's, the fisherman's. */
   private static final java.util.Map<String, String> SIGN_NAMES = java.util.Map.of("ARMOUR", "Shop", "BAKERY", "Shop", "FRESH FISH", "Shop",
      "WEAPONS", "Shop", "ARMOURER", "Workshop", "FISHER HOUSE", "Workshop");

   /**
    * "Shop" or "Workshop" by a trade's name as a template's sign spells it (any case, "_" for a space), or null for any
    * other name: the line the world adds to a ChatGPT trade template's sign (0y.45).
    */
   public static String tradeKind(String trade) {
      String t = trade.trim().replace('_', ' ');
      // (The names ChatGPT's later trade templates put on their signs, 2026-11-12: each on its own trade's only.)
      String alias = SIGN_NAMES.get(t.toUpperCase(java.util.Locale.ROOT));
      if (alias != null) {
         return alias;
      }

      for (String s : SHOPS) {
         if (s.equalsIgnoreCase(t)) {
            return "Shop";
         }
      }

      for (String w : WORKSHOPS) {
         if (w.equalsIgnoreCase(t)) {
            return "Workshop";
         }
      }

      return FISHERMAN.equalsIgnoreCase(t) ? "Workshop" : null;
   }

   /** A building's name, a line or two for its board, from its use and its place (so every chunk agrees). */
   static List<String> name(CityPlan.Plot plot) {
      int h = lot(plot);
      return switch (plot.use()) {
         case "shop" -> List.of(SHOPS[h % SHOPS.length]);
         case "workshop" -> List.of(fisher(plot) ? FISHERMAN : WORKSHOPS[h % WORKSHOPS.length]);
         case "warehouse" -> List.of("Warehouse");
         case "barracks" -> List.of("Barracks");
         case "smithy" -> List.of("Smithy");
         case "tavern" -> List.of("Tavern");
         case "inn" -> List.of("Inn");
         case "guardhouse" -> List.of("Guardhouse");
         case "guild_hall" -> List.of("Guild Hall");
         case "town_hall" -> List.of("Town Hall");
         case "bathhouse" -> List.of("Bathhouse");
         case "granary" -> List.of("Granary");
         default -> List.of(FAMILIES[h % FAMILIES.length], "house");
      };
   }

   /**
    * The house's blocks in the chunk, and (with `boards`) its name board if that falls in the chunk; its paintings, item
    * frames and armour stands in the chunk into `things` (D-1, D-2).
    */
   static void blocks(CityPlan.Plot plot, int base, boolean outside, Around around, int x0, int z0, List<ChunkWork.Block> out,
      List<ChunkWork.Board> boards, List<ChunkWork.Thing> things) {
      List<double[]> fp = plot.footprint();
      double[] box = Shapes.box(fp);
      int minX = (int)Math.floor(box[0]);
      int minZ = (int)Math.floor(box[1]);
      int maxX = (int)Math.ceil(box[2]) - 1;
      int maxZ = (int)Math.ceil(box[3]) - 1;
      int w = maxX - minX + 1;
      int l = maxZ - minZ + 1;
      // (The door's path runs over the lot's yard, beyond the footprint.)
      double[] lot = Shapes.box(plot.outline());
      if (w < 3 || l < 3 || Math.max(maxX + 2, lot[2]) < x0 || Math.min(minX - 2, lot[0] - 1) > x0 + 15 || Math.max(maxZ + 2, lot[3]) < z0
         || Math.min(minZ - 2, lot[1] - 1) > z0 + 15) {
         return;
      }

      boolean[][] in = footprint(fp, minX, minZ, w, l);
      int cells = count(in);
      if (cells < 9) {
         return;
      }

      int storeys = outside ? 1 : Math.max(1, Math.min(3, plot.storeys()));
      // Materials by the ward's wealth: the rich in dressed stone and darker timber with a dark roof edge, the poor in
      // rubble and plain wood (user, 2026-10-14: "make structures in the richer district stand out, make the boundaries
      // of roofs a darker colour wood, corner pillars of the corresponding wood log").
      boolean rich = RICH.contains(plot.ward());
      // (The poor houses are those outside the walls, and only they: the user, 2026-10-16, "poor structures should only
      // spawn outside the walls"; a slum inside them is built ordinary, their answer. The suburbs outside are the gate
      // wards' shops and workshops: the planner puts no slum there.)
      boolean poor = outside;
      // A stone plinth under the walls (T-2) in the higher tiers (the user: "for higher tier": towns, cities and
      // capitals) and in rich wards.
      boolean plinth = rich || around != null && PLINTH_TIERS.contains(around.tier());
      // Flat roofs in hot lands (the Pattern Book's T-16; user, 2026-10-14, "flat roofs and roof stairs in hot
      // settlements"): the top storey's ceiling is the roof, a parapet round it, a ladder up through a hatch.
      // (The rich, the nobles' and the harbour's houses of towns and up have a tile roof instead: the user's Choices picks
      // RH-1 to RH-7, 2026-10-16.)
      boolean flat = around != null && around.hot() && !pitchedHot(plot.ward(), around.tier());
      // (The pillagers' halls, M8: the walls' dark stone, dark posts, a slate roof.)
      boolean dark = PILLAGER.equals(plot.ward());
      Material lower = dark ? Material.WALL : rich ? Material.HOUSE_WALL_RICH : poor ? Material.HOUSE_WALL_POOR : Material.HOUSE_WALL;
      // (Birch on about one village or hamlet house in three, by its place: the user, 2026-10-15, "you can also use birch
      // wood from smaller settlements like these".)
      boolean small = around != null && ("hamlet".equals(around.tier()) || "village".equals(around.tier()));
      // (The poor in oak and birch, half and half by the house's place: the user, 2026-10-16, "poor structures should use
      // oak and birch instead of spruce and oak". The rich in calcite plaster between their close studs, a half-timbered
      // face like the castles' halls: the user's 34th list, 1f.6, "calcite, timber frames and beams on rich roofed
      // buildings"; smooth sandstone in hot lands, as before.)
      Material upper = dark ? Material.WALL : rich ? Material.PLASTER
         : poor ? (Math.floorMod(minX * 41 + minZ * 23, 2) == 0 ? Material.HOUSE_UPPER_BIRCH : Material.HOUSE_UPPER_POOR)
         : small && Math.floorMod(minX * 41 + minZ * 23, 3) == 0 ? Material.HOUSE_UPPER_BIRCH : Material.HOUSE_UPPER;
      // (A shop's posts stripped, so the shops stand out bright in the street: 0s.2, the user's pick of 2026-11-01.)
      Material posts = dark ? Material.HOUSE_POST_RICH : "shop".equals(plot.use()) ? Material.HOUSE_POST_SHOP
         : rich ? Material.HOUSE_POST_RICH : poor ? Material.HOUSE_POST_POOR : Material.HOUSE_POST;
      // The roof's covering (docs/ROOFS.md, the user's picks of 2026-10-15): slate on rich houses in cold lands (R-3);
      // tile on the rich wards' houses of towns, cities and capitals (R-1), in three tones by the house's place (R-2:
      // red brick most, rose granite, brown mud brick); thatch on the houses outside the walls and those of villages and
      // hamlets (R-6; the slums' inside the walls too until 2026-10-17, when the user said "there shouldnt be any lower
      // tier structures inside walls, so just make it so that all structures inside walls not have thatch or bamboo
      // roof"); wooden shingles on the rest, as before. (Hot lands' houses are flat-roofed: T-16.)
      // The rich roofs by place since 2026-10-17 (see roofing(...)).
      String tier = around == null ? "" : around.tier();
      boolean[] pattern = new boolean[1];
      Material roofing = dark ? Material.ROOF_DARK
         : around != null && around.walled() && small ? villageWood(streetRoll(plot, minX, minZ), around.cold())
         : roofing(around != null && around.hot(), around != null && around.cold(), roofWard(plot, around), tier, outside, streetRoll(plot, minX, minZ), pattern);
      // The roof trim (0y.14, the user's picks of 2026-11-02: "log of the same wood type"; "C", every edge; then "do this
      // for every structure", "dont add wood logs around roof boundary for the lowest tier structure (hay/bamboo)"): logs
      // of the posts' wood along the eaves (the fascia), up the gable ends (the bargeboards), along the ridge and down a
      // hipped roof's hips; none on a thatched roof or the pillagers' halls. Stripped inside a town's walls, with the bark
      // outside them and in open villages ("stripped log variants for structures inside the walls, and log variants for
      // structures outside the walls"): the facing's TRIM_STRIPPED.
      Material edging = dark || roofing == Material.ROOF_THATCH ? null : edgeLog(posts);
      int stripped = around != null && around.walled() && !outside ? TRIM_STRIPPED : 0;
      int height = storeys * STOREY;
      // How many blocks the roof climbs for each one in from its eaves: two in cold lands (the user's 0w.43, "all snow
      // settlement structures should have sharply tapered roofs"; RF-4, "two up for one across", about 63 degrees, as on
      // Norway's stave churches), one elsewhere.
      int pitch = around != null && around.cold() ? 2 : 1;
      // Larger windows on larger buildings (user, 2026-10-14: "large buildings should have larger windows if theres
      // enough space, like 1x2, 2x2, 2x1"): from TALL_WINDOWS blocks of floor two high, from WIDE_WINDOWS in bays of
      // five and two wide (the top storey of three two wide and one high).
      boolean tall = cells >= TALL_WINDOWS;
      boolean wide = cells >= WIDE_WINDOWS;
      int bay = wide ? BAY + 1 : BAY;
      // The door (user, 2026-10-14: "doors reachable on every structure", "paths on fairly flat ground", "even a
      // slanting structure keeps at least one straight wall for doors and windows", "every path at least 2 wide"):
      // in a straight run of wall, a slanting face's jagged rows cut off for it, with a path to the street; see door.
      double[] front = front(plot, box);
      Door door = around == null ? door(in, minX, minZ, base, front, null) : around.door(() -> door(in, minX, minZ, base, front, around));
      boolean[][] cut = new boolean[w + 2][l + 2];
      if (door.row() != Integer.MAX_VALUE) {
         int dx = door.facing() == 1 ? 1 : door.facing() == 3 ? -1 : 0;
         int dz = door.facing() == 2 ? 1 : door.facing() == 0 ? -1 : 0;
         for (int i = 1; i <= w; i++) {
            for (int j = 1; j <= l; j++) {
               if (in[i][j] && i * dx + j * dz > door.row()) {
                  in[i][j] = false;
                  cut[i][j] = true;
               }
            }
         }
      }

      // A house too thin for a room is not built, its lot left a yard (user, 2026-10-14: "structure too thin", of a house
      // two blocks wide inside): one with no floor of ROOM_WIDE x ROOM_WIDE inside its walls (a square, so a slanting
      // house, whose inside is a diagonal band on the grid, is measured fairly).
      boolean[][] floorCells = inner(in);
      if (!fits((i, j) -> floorCells[i][j], w, l, ROOM_WIDE, ROOM_WIDE)) {
         return;
      }

      int doorFacing = door.facing();
      Material pave = path(door, cut, minX, minZ, base, around, x0, z0, out);

      // The ridge along the longer side; a hip on a near-square; a chimney on some (by the house's corner). The roof
      // spans the house as built (its rows cut off for the door left out).
      int rx0 = Integer.MAX_VALUE;
      int rz0 = Integer.MAX_VALUE;
      int rx1 = Integer.MIN_VALUE;
      int rz1 = Integer.MIN_VALUE;
      for (int i = 1; i <= w; i++) {
         for (int j = 1; j <= l; j++) {
            if (in[i][j]) {
               rx0 = Math.min(rx0, minX + i - 1);
               rx1 = Math.max(rx1, minX + i - 1);
               rz0 = Math.min(rz0, minZ + j - 1);
               rz1 = Math.max(rz1, minZ + j - 1);
            }
         }
      }

      int rw = rx1 - rx0 + 1;
      int rl = rz1 - rz0 + 1;
      boolean alongX = rw >= rl;
      boolean square = Math.abs(rw - rl) <= 2;
      // A big house is roofed as two gables side by side (a double pile, an "M" roof, its valley down the
      // middle), not one great pyramid (the user's screenshot at 12731 296 9482: "giant thatch pyramid roofs on big square
      // buildings"): `split` the last row across of the first pile, or Integer.MIN_VALUE for one roof.
      // (Any house wider than PILE_SPAN both ways: a long one's single gable stood as high.)
      int split = Math.min(rw, rl) > PILE_SPAN ? (alongX ? rz0 + rl / 2 - 1 : rx0 + rw / 2 - 1) : Integer.MIN_VALUE;
      boolean hip = square && split == Integer.MIN_VALUE;
      // The chimney (see Chimney): on about one gabled house in three.
      Chimney flue = !hip && split == Integer.MIN_VALUE && door.i() >= 0 && Math.floorMod(minX * 31 + minZ * 17, 3) == 0
         ? chimney(in, minX, minZ, rx0, rx1, rz0, rz1, alongX, door.i(), door.j(), doorFacing, cells, served(plot, in, w, l, door.i(), door.j(), doorFacing, bay))
         : null;
      // (The poor's chimneys in cobblestone, not stone bricks: the user, 2026-10-29, 0y.31.)
      if (flue != null && poor) {
         flue = flue.of(Material.CHIMNEY_POOR);
      }
      int cooker = cooker(plot);
      java.util.Set<Integer> hearth = new java.util.HashSet<>();
      if (flue != null) {
         int[][] ways = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
         hearth.add(flue.bi() * 64 + flue.bj());
         hearth.add((flue.bi() + ways[flue.facing()][0]) * 64 + flue.bj() + ways[flue.facing()][1]);
      }

      // Jettied (the Pattern Book's T-4: "the street face of the upper storeys a block out over the street side, carried
      // on upside-down stairs (corbels) at each post"): the ground storey set back a row from the street face, the
      // upper storeys over it on the whole footprint. `low` is the ground storey's outline (the house's own otherwise);
      // the street door moves back with its wall.
      boolean[][] inG = jetty(plot, in, w, l, door, storeys, flat, plinth, minX, minZ, hearth);
      boolean jettied = inG != null;
      boolean[][] low = jettied ? inG : in;
      int doorI = door.i() - (jettied ? (doorFacing == 1 ? 1 : doorFacing == 3 ? -1 : 0) : 0);
      int doorJ = door.j() - (jettied ? (doorFacing == 2 ? 1 : doorFacing == 0 ? -1 : 0) : 0);
      // The name board (M5 step 5; user, 2026-10-13: "sign boards on each building with their name"): over the door,
      // on the wall above it, a hanging sign for a shop, a workshop or a warehouse, a flat one for a house (under a
      // jetty it hangs from the jetty's beam).
      if (boards != null && doorI >= 0) {
         int bx = minX + doorI - 1 + (doorFacing == 1 ? 1 : doorFacing == 3 ? -1 : 0);
         int bz = minZ + doorJ - 1 + (doorFacing == 2 ? 1 : doorFacing == 0 ? -1 : 0);
         if (bx >= x0 && bx <= x0 + 15 && bz >= z0 && bz <= z0 + 15) {
            boards.add(new ChunkWork.Board(bx, base + 3, bz, doorFacing, !"house".equals(plot.use()), board(plot)));
         }

         // Beside a shop's board, a banner in its trade's colour on the wall (0s.2, the user's pick of 2026-11-01:
         // "painted signs"), on the side the house's number gives, in the place of the door hood's trapdoor there.
         if ("shop".equals(plot.use())) {
            int ax = doorFacing == 0 || doorFacing == 2 ? 1 : 0;
            int az = 1 - ax;
            int side = bannerSide(plot);
            int si = doorI + ax * side;
            int sj = doorJ + az * side;
            int sx = bx + ax * side;
            int sz = bz + az * side;
            if (si >= 1 && sj >= 1 && si <= w && sj <= l && low[si][sj] && sx >= x0 && sx <= x0 + 15 && sz >= z0 && sz <= z0 + 15) {
               out.add(new ChunkWork.Block(sx, base + 3, sz, Material.WALL_BANNER, Material.Shape.FULL, colour(plot) << 2 | doorFacing));
            }
         }
      }

      // The way up (M5 step 6): a flight of stairs or a ladder, the same place on every storey; the floors open over it.
      int[][] climb = storeys > 1 && doorI >= 0 ? climb(low, doorI, doorJ, doorFacing, hearth) : new int[0][];
      // The windows that give way to something else (a balcony's door: T-15), by wall block and storey; the façade, its
      // shutters, sills and flower boxes all read the windows through `win`.
      java.util.Set<Long> shut = new java.util.HashSet<>();
      WindowAt win = (a, b, c) -> !shut.contains(a * 65536L + b * 64L + c / STOREY)
         && window(c < STOREY ? low : in, a, b, c, w, l, doorI, doorJ, bay, tall, wide, storeys);
      java.util.Set<Long> open = new java.util.HashSet<>();
      // (Over the whole flight, its first step too: user, 2026-10-14, "buildings with stairs inside should have 1 or 2
      // more blocks cut open above so mobs wont get stuck trying to go to the next floor": a mob stepping up off the
      // first step met the floor over it with its head.)
      for (int s = 1; s < storeys; s++) {
         for (int t = 0; t < climb.length; t++) {
            open.add(climb[t][0] * 4096L + climb[t][1] * 64L + s * STOREY);
         }
      }

      int across0 = alongX ? rz0 : rx0;
      int across1 = alongX ? rz1 : rx1;
      // A ladder up into the attic (user, 2026-10-14: "attiques, the platform just under roofs should also be accesible
      // through a ladder"), the attic's floor open over it; see attic.
      int[] attic = doorI >= 0 ? attic(in, minX, minZ, doorI, doorJ, doorFacing, storeys, climb, hip, alongX, split, flue, rx0, rx1, rz0, rz1, flat, hearth) : null;
      if (attic != null) {
         open.add(attic[0] * 4096L + attic[1] * 64L + height);
      }

      // Stairs up an outside wall onto a flat roof (the Pattern Book's T-16: "stairs up an outside wall"): the windows
      // along them give way, the parapet opens where they arrive.
      int[] flight = flat && doorI >= 0 ? roofStairs(in, minX, minZ, base, w, l, doorI, doorJ, height, around) : null;
      java.util.Set<Long> flightCells = new java.util.HashSet<>();
      if (flight != null) {
         for (int t = -1; t <= height; t++) {
            int ci = flight[0] + flight[3] * t;
            int cj = flight[1] + flight[4] * t;
            for (int st = 0; st < storeys && ci >= 0 && cj >= 0 && ci <= w + 1 && cj <= l + 1; st++) {
               shut.add(ci * 65536L + cj * 64L + st);
            }

            if (t >= 0 && t < height) {
               int ox = minX + ci - 1 + (flight[2] == 1 ? 1 : flight[2] == 3 ? -1 : 0);
               int oz = minZ + cj - 1 + (flight[2] == 2 ? 1 : flight[2] == 0 ? -1 : 0);
               flightCells.add(((long)ox << 32) ^ (oz & 0xffffffffL));
            }
         }
      }

      // The back door into the yard (B-1, the user's pick of 2026-10-15; docs/BACKYARDS.md), no window over it.
      int[][] ways4 = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
      int[] back = around == null || around.plot() < 0 || doorI < 0 ? null
         : backDoor(low, w, l, minX, minZ, base, doorFacing, bay, climb, attic, flue, flightCells, around);
      if (back != null) {
         // (And none either side of it: a door has wall at both sides, user, 2026-10-14.)
         int ai = back[2] % 2 == 0 ? 1 : 0;
         for (int side = -1; side <= 1; side++) {
            shut.add((back[0] + ai * side) * 65536L + (back[1] + (1 - ai) * side) * 64L);
         }
      }

      // A balcony on the street face's first upper storey (the Pattern Book's T-15), its door in place of a window.
      // (None where the outside stairs climb the street face.)
      int[] balc = jettied || flight != null && flight[2] == doorFacing ? null
         : balcony(plot, in, minX, minZ, base, w, l, doorI, doorJ, doorFacing, bay, wide, storeys, around, climb, attic, win);
      java.util.Set<Long> deck = new java.util.HashSet<>();
      int[][] outs4 = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
      if (balc != null) {
         shut.add(balc[0] * 65536L + balc[1] * 64L + 1);
         int ai = balc[2] % 2 == 0 ? 1 : 0;
         int aj = 1 - ai;
         for (int t = -2; t <= 2; t++) {
            int bx = minX + balc[0] + ai * t - 1 + outs4[balc[2]][0];
            int bz = minZ + balc[1] + aj * t - 1 + outs4[balc[2]][1];
            deck.add(((long)bx << 32) ^ (bz & 0xffffffffL));
         }
      }

      // Lanterns standing on the attic's floor, every block of it lit (user, 2026-10-14: "fix lighting issues in the
      // attique of structures": one lantern stood at one end, the rest half lit by the sky light up the ladder's hole).
      List<int[]> lights = flat ? List.<int[]>of() : atticLights(in, minX, minZ, hip, alongX, split, flue, rx0, rx1, rz0, rz1, attic);
      for (int[] c : lights) {
         put(out, x0, z0, minX + c[0] - 1, base + height + 1, minZ + c[1] - 1, Material.LANTERN, -1);
      }

      // The attic's stores (FK-10), off the lanterns' blocks, where the roof leaves two blocks over the floor (off the flue).
      if (attic != null && !flat) {
         boolean[][] under = inner(in);
         for (int i = 0; i < under.length; i++) {
            for (int j = 0; j < under[0].length; j++) {
               boolean stack = flue != null && flue.stack().contains(i * 64 + j);
               // (Nor a dormer's side wall, which stands on the attic's floor: a chest faced it.)
               int[] dorm = !hip && split == Integer.MIN_VALUE && plinth && pitch == 1 ? dormer(in, minX, minZ, minX + i - 1, minZ + j - 1, alongX, rx0, rx1, rz0, rz1, flue) : null;
               boolean cheek = dorm != null && dorm[0] == 1 && dorm[1] != 0;
               under[i][j] &= !stack && !cheek && rise(hip, alongX, split, rx0, rx1, rz0, rz1, minX + i - 1, minZ + j - 1) >= 2;
            }
         }

         atticStores(under, attic, lights, minX, minZ, base + height, poor, x0, z0, out);
      }

      // A cloth awning over the street door of a house or shop that opens onto a market square (the user's Gemini pictures
      // of 2026-11-16): it takes the door's hood's place.
      // (Its blocks kept apart till the house is done: where the house lays something in the same place, a shop's banner or a
      // window's shutter on the wall's face, that stays and the awning gives way there.)
      List<ChunkWork.Block> awnings = new java.util.ArrayList<>();
      boolean awning = !jettied && doorI >= 0 && around != null
         && awning(plot, in, low, w, l, minX, minZ, base, doorI, doorJ, doorFacing, door, bay, around, flightCells, deck, x0, z0, awnings);
      for (int i = 0; i <= w + 1; i++) {
         for (int j = 0; j <= l + 1; j++) {
            int x = minX + i - 1;
            int z = minZ + j - 1;
            if (x < x0 || x > x0 + 15 || z < z0 || z > z0 + 15) {
               continue;
            }

            boolean inside = in[i][j];
            boolean near = inside || anyNear(in, i, j);
            if (!near) {
               continue;
            }

            if (inside) {
               // (Under a jetty its row is paved as the door's path, the path running on under it to the door.)
               out.add(new ChunkWork.Block(x, base, z, !low[i][j] && pave != null ? pave : Material.HOUSE_FLOOR));
               // The chimney's breast: the cooker at its foot facing into the room, the flue up through every floor.
               if (flue != null && i == flue.bi() && j == flue.bj()) {
                  for (int k = 1; k <= height; k++) {
                     if (k > 1) {
                        out.add(new ChunkWork.Block(x, base + k, z, flue.stone()));
                     } else if (cooker < 0) {
                        out.add(new ChunkWork.Block(x, base + k, z, Material.FURNACE, Material.Shape.FULL, flue.facing()));
                     } else {
                        out.add(new ChunkWork.Block(x, base + k, z, Material.WORKSTATION, Material.Shape.FULL, Material.station(cooker, flue.facing())));
                     }
                  }
               }

               for (int k = 1; k <= height && !(flue != null && i == flue.bi() && j == flue.bj()); k++) {
                  int y = base + k;
                  // (The storey's own outline: a jettied house's ground storey is set back a row; see jetty.)
                  boolean[][] r = k < STOREY ? low : in;
                  if (!r[i][j]) {
                     // Under the jetty: open, and a corbel under each of the upper storeys' posts on its face (but before
                     // the door, where its name board hangs at that height).
                     boolean xf = !in[i][j - 1] || !in[i][j + 1];
                     int al = xf ? i - 1 : j - 1;
                     boolean beforeDoor = i == doorI + (doorFacing == 1 ? 1 : doorFacing == 3 ? -1 : 0)
                        && j == doorJ + (doorFacing == 2 ? 1 : doorFacing == 0 ? -1 : 0);
                     if (k == STOREY - 1 && !beforeDoor && (corner(in, i, j) || Math.floorMod(al, bay) == 0 || al == (xf ? w : l) - 1)) {
                        out.add(new ChunkWork.Block(x, y, z, Material.CORBEL, Material.Shape.STAIRS_TOP, (doorFacing + 2) % 4));
                     }

                     continue;
                  }

                  boolean wall = edge(r, i, j);
                  boolean post = corner(r, i, j);
                  if (!wall) {
                     if (k % STOREY == 0 && !open.contains(i * 4096L + j * 64L + k)) {
                        out.add(new ChunkWork.Block(x, y, z, flat && k == height ? Material.FLAT_ROOF : Material.HOUSE_FLOOR));
                     }

                     continue;
                  }

                  if (i == doorI && j == doorJ && k <= 2) {
                     out.add(new ChunkWork.Block(x, y, z, k == 1 ? Material.DOOR_LOWER : Material.DOOR_UPPER, Material.Shape.FULL, doorFacing));
                     // Solid each side of the door, so nobody gets in while it is shut (user, 2026-10-14).
                     for (int side : new int[]{1, -1}) {
                        int sx = doorFacing == 0 || doorFacing == 2 ? side : 0;
                        int sz = sx == 0 ? side : 0;
                        if (!r[i + sx][j + sz] && x + sx >= x0 && x + sx <= x0 + 15 && z + sz >= z0 && z + sz <= z0 + 15) {
                           out.add(new ChunkWork.Block(x + sx, y, z + sz, Material.HOUSE_POST));
                        }
                     }

                     continue;
                  }

                  if (back != null && i == back[0] && j == back[1] && k <= 2) {
                     out.add(new ChunkWork.Block(x, y, z, k == 1 ? Material.DOOR_LOWER : Material.DOOR_UPPER, Material.Shape.FULL, back[2]));
                     continue;
                  }

                  if (balc != null && i == balc[0] && j == balc[1] && (k == STOREY + 1 || k == STOREY + 2)) {
                     out.add(new ChunkWork.Block(x, y, z, k == STOREY + 1 ? Material.DOOR_LOWER : Material.DOOR_UPPER, Material.Shape.FULL, balc[2]));
                     continue;
                  }

                  // The façade (M5 step 2, the split grammar's bays): along each face a log post every `bay` blocks and
                  // a window in the middle of each bay on every storey; a shop's street face open over a counter across
                  // its ground storey but for its posts and door (its shop front: see counter).
                  boolean xFace = !r[i][j - 1] || !r[i][j + 1];
                  int along = xFace ? i - 1 : j - 1;
                  int run = xFace ? w : l;
                  boolean bayPost = Math.floorMod(along, bay) == 0 || along == run - 1;
                  // (The beam along each storey line and the wall plate under the eaves stripped logs lying along the
                  // wall, the corner and bay posts bark logs: the Pattern Book's T-1.)
                  boolean beam = !post && !(bayPost && k > 0) && k % STOREY == 0;
                  // Close studding on rich houses (T-5): in the upper storeys a stud on every other block of each bay,
                  // between the beams (a window's place stays a window).
                  boolean stud = rich && k > STOREY && k % STOREY != 0 && !post && !bayPost && Math.floorMod(along, bay) % 2 == 1;
                  Material m = post || bayPost && k > 0 || stud ? posts : beam ? Material.BEAM : k <= STOREY ? lower : upper;
                  // A knee brace beside each post just under the beam on the other houses' upper storeys (T-6), where
                  // the post's block along the face is a wall's.
                  int brace = !rich && !post && !bayPost && k > STOREY && k % STOREY == STOREY - 1 ? braceWay(in, i, j, xFace, along, run, bay) : -1;
                  boolean window = win.at(i, j, k);
                  // A shop's counter (user, 2026-10-14: "shop structures ... should resemble a shop structure with a
                  // counter"; the Pattern Book's T-14): the counter's slab in the wall, the opening over it unglazed.
                  if (k <= 2 && counter(plot, in, i, j, w, l, doorI, doorJ, doorFacing, bay)) {
                     if (k == 1) {
                        out.add(new ChunkWork.Block(x, y, z, Material.COUNTER, Material.Shape.SLAB_TOP, -1));
                     }

                     continue;
                  }

                  if (window && poor && k <= STOREY) {
                     // A poor house's ground-floor window unglazed, its shutters shut (T-7).
                     int n = outward(r, i, j);
                     out.add(new ChunkWork.Block(x, y, z, Material.WINDOW_SHUTTER, Material.Shape.FULL, n < 0 ? 0 : (n + 2) % 4));
                     continue;
                  }

                  if (plinth && k == 1 && !window) {
                     m = Material.PLINTH;
                  }

                  if (window) {
                     m = Material.WINDOW;
                  } else if (brace >= 0) {
                     out.add(new ChunkWork.Block(x, y, z, Material.BRACE, Material.Shape.STAIRS_TOP, brace));
                     continue;
                  }

                  if (m == Material.BEAM) {
                     out.add(new ChunkWork.Block(x, y, z, m, Material.Shape.FULL, xFace ? 1 : 2));
                     continue;
                  }

                  out.add(new ChunkWork.Block(x, y, z, m));
               }
            }

            // Outside a shop's counter, where the ground is level with the shop's floor: the shutter let down onto its
            // supports at the counter's height, and the upper shutter hooked up over the opening (a canopy). Laid from
            // the outside block, so a counter at a chunk's edge gets them too. (Not over the outside stairs climbing that
            // face, T-16: the awning stood on the flight's steps, 2026-11-11, FlatRoofTest.)
            if (!inside && doorI >= 0 && !flightCells.contains(((long)x << 32) ^ (z & 0xffffffffL))) {
               int fx = doorFacing == 1 ? 1 : doorFacing == 3 ? -1 : 0;
               int fz = doorFacing == 2 ? 1 : doorFacing == 0 ? -1 : 0;
               int ci = i - fx;
               int cj = j - fz;
               if (ci >= 1 && cj >= 1 && ci <= w && cj <= l && in[ci][cj] && counter(plot, in, ci, cj, w, l, doorI, doorJ, doorFacing, bay)
                  && (around == null || around.height(x, z) == base)) {
                  out.add(new ChunkWork.Block(x, base + 1, z, Material.SHUTTER, Material.Shape.FULL, doorFacing));
                  // Over it an awning of wool, the trade's colour striped with white block by block along the street
                  // (0s.2, the user's pick of 2026-11-01: "colour awnings"; was the hooked-up shutter).
                  int stripe = Math.floorMod(doorFacing == 0 || doorFacing == 2 ? x : z, 2) == 0 ? colour(plot) : 0;
                  out.add(new ChunkWork.Block(x, base + 3, z, Material.TENT_CLOTH, Material.Shape.FULL, stripe));
               }
            }

            // Beside each window outside, a shutter standing open against the wall, and under an upper storey's window
            // its sill (the Pattern Book's T-7; not on the ground storey, where a sill would stand in the way); none
            // for a poor house's ground-floor windows, shut. Laid from the outside block, so chunks agree at their edges.
            // (A jettied house in two layers: the upper storeys from the whole outline, the ground storey from its own, so
            // its shutters and the plinth's foot stand under the jetty.)
            for (int layer = 0; layer < (jettied ? 2 : 1); layer++) {
               boolean[][] r = layer == 0 ? in : low;
               int kFrom = jettied && layer == 0 ? STOREY : 1;
               int kTo = jettied && layer == 1 ? STOREY - 1 : height;
               if (r[i][j]) {
                  continue;
               }

               int[][] ways = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
               for (int n = 0; n < 4; n++) {
                  int wi = i - ways[n][0];
                  int wj = j - ways[n][1];
                  if (wi < 1 || wj < 1 || wi > w || wj > l || !r[wi][wj] || !edge(r, wi, wj) || outward(r, wi, wj) != n) {
                     continue;
                  }

                  // Along the face: the wall's blocks either side of it with the same way out.
                  int ai = ways[(n + 1) % 4][0];
                  int aj = ways[(n + 1) % 4][1];
                  for (int k = kFrom; k <= kTo; k++) {
                     boolean here = win.at(wi, wj, k);
                     boolean beside = false;
                     for (int side : new int[]{1, -1}) {
                        int si = wi + ai * side;
                        int sj = wj + aj * side;
                        beside |= si >= 1 && sj >= 1 && si <= w && sj <= l && r[si][sj] && outward(r, si, sj) == n
                           && win.at(si, sj, k) && !(poor && k <= STOREY);
                     }

                     if (!here && beside) {
                        out.add(new ChunkWork.Block(x, base + k, z, Material.WINDOW_SHUTTER, Material.Shape.FULL, n));
                     }

                     if (here && k > STOREY && !win.at(wi, wj, k - 1)
                        && !(flowerBox(poor, in, minX, minZ, wi, wj, bay, k, n) && !boxBlocked(in, around, wi, wj, x, z, n))) {
                        out.add(new ChunkWork.Block(x, base + k - 1, z, Material.SILL, Material.Shape.SLAB_TOP, -1));
                     }

                     // A drip line along each storey line between storeys (T-3): upside-down stairs, their thick side to
                     // the wall, a shadow line under the beam.
                     if (k % STOREY == 0 && k < height && !(k == STOREY && deck.contains(((long)x << 32) ^ (z & 0xffffffffL)))
                        && !flightCells.contains(((long)x << 32) ^ (z & 0xffffffffL)) && !(jettied && k == STOREY && n == doorFacing)) {
                        out.add(new ChunkWork.Block(x, base + k, z, Material.STAIR_WOOD, Material.Shape.STAIRS_TOP, (n + 2) % 4));
                     }
                  }

                  // The plinth's foot (T-2): a stair sloping out from the wall on the lot's own level ground, but on a
                  // street, before a door or its path's second lane, or before a shop's counter (its shutter is there).
                  if (kFrom > 1) {
                     continue;
                  }

                  int fi = i - (doorFacing == 1 ? 1 : doorFacing == 3 ? -1 : 0);
                  int fj = j - (doorFacing == 2 ? 1 : doorFacing == 0 ? -1 : 0);
                  boolean beforeCounter = fi >= 1 && fj >= 1 && fi <= w && fj <= l && in[fi][fj] && counter(plot, in, fi, fj, w, l, doorI, doorJ, doorFacing, bay);
                  if (plinth && around != null && around.height(x, z) == base && !around.street(x, z) && !beforeCounter
                     && !flightCells.contains(((long)x << 32) ^ (z & 0xffffffffL))
                     && Math.abs(wi - doorI) + Math.abs(wj - doorJ) > 1 && !counter(plot, in, wi, wj, w, l, doorI, doorJ, doorFacing, bay)
                     && !(back != null && Math.abs(wi - back[0]) + Math.abs(wj - back[1]) <= 1)) {
                     out.add(new ChunkWork.Block(x, base + 1, z, Material.PLINTH, Material.Shape.STAIRS, (n + 2) % 4));
                  }
               }
            }

            // A hood over the street door (the Pattern Book's T-9): two trapdoors over the blocks either side of the door's
            // outside block (its name board hangs between them), and a lantern hung under the one away from the path's
            // second lane (on every house: user, 2026-10-15, "i told u to reduce the number of lantern posts, standalone
            // lanterns should have been the same amount").
            // (None under a jetty: it is the door's hood.)
            if (!inside && doorI >= 0 && !jettied && !awning) {
               int fx = doorFacing == 1 ? 1 : doorFacing == 3 ? -1 : 0;
               int fz = doorFacing == 2 ? 1 : doorFacing == 0 ? -1 : 0;
               int ax = fz != 0 ? 1 : 0;
               int az = fx != 0 ? 1 : 0;
               int oi = doorI + fx;
               int oj = doorJ + fz;
               for (int side : new int[]{1, -1}) {
                  // (A shop's banner hangs on one side instead: 0s.2.)
                  if ("shop".equals(plot.use()) && side == bannerSide(plot)) {
                     continue;
                  }

                  if (i == oi + ax * side && j == oj + az * side && !in[i][j] && (around == null || around.height(x, z) == base)) {
                     out.add(new ChunkWork.Block(x, base + 3, z, Material.CANOPY, Material.Shape.FULL, doorFacing));
                     if (side != door.side() && Math.floorMod(minX * 73 + minZ * 37, HOOD_LAMPS) == 0) {
                        out.add(new ChunkWork.Block(x, base + 2, z, Material.LANTERN_HANGING));
                     }
                  }
               }
            }

            // A hot land's flat roof (T-16): the parapet round the deck, the chimney's stack over it; no eaves.
            if (flat) {
               boolean stack = flue != null && inside && flue.stack().contains(i * 64 + j);
               boolean gap = flight != null && i == flight[0] + flight[3] * (height - 1) && j == flight[1] + flight[4] * (height - 1);
               if (inside && edge(in, i, j) && !stack && !gap) {
                  out.add(new ChunkWork.Block(x, base + height + 1, z, Material.PARAPET));
               }

               if (stack) {
                  // (A thicker stack stands taller: user, 2026-10-15, "thicker chimneys should be appropriately longer".)
                  stack(out, flue, i, j, x, z, base + height + 1, base + height + 2 + flue.size());
               } else if (flue != null && crowned(flue, i, j)) {
                  stack(out, flue, i, j, x, z, base + height + 1, base + height + 2 + flue.size());
               }

               continue;
            }

            // The roof (M5 step 3): rising a block a block from the eaves (a block outside the walls). A gable along
            // the longer side; on a near-square house a hip, rising from all four eaves to the middle.
            int rise;
            int facing;
            boolean ridgeTop;
            if (hip) {
               int rx = Math.min(x - (rx0 - 1), (rx1 + 1) - x);
               int rz = Math.min(z - (rz0 - 1), (rz1 + 1) - z);
               rise = Math.min(rx, rz);
               ridgeTop = rise >= (Math.min(rw, rl) + 2) / 2;
               facing = rx <= rz ? (x - rx0 < rw / 2.0 ? 1 : 3) : (z - rz0 < rl / 2.0 ? 2 : 0);
            } else {
               int across = alongX ? z : x;
               // (A double pile: each gable over its own half.)
               int a0 = split == Integer.MIN_VALUE || across <= split ? across0 : split + 1;
               int a1 = split == Integer.MIN_VALUE || across > split ? across1 : split;
               rise = Math.min(across - (a0 - 1), (a1 + 1) - across);
               ridgeTop = rise >= (a1 - a0 + 2) / 2;
               facing = alongX ? (across - a0 < (a1 - a0 + 1) / 2.0 ? 2 : 0) : (across - a0 < (a1 - a0 + 1) / 2.0 ? 1 : 3);
            }

            int y = base + height + pitch * rise;
            // (Patterned courses, RT-8: every third course and the ridge in polished blackstone.)
            Material cover = pattern[0] && (rise % 3 == 2 || ridgeTop) ? Material.ROOF_BLACKSTONE : roofing;
            Material roof = rich && rise == 0 ? Material.ROOF_EDGE : cover;
            // (The edge's logs: the eaves' row, a gable's ends' overhang past its walls, the ridge and a hipped roof's
            // hips, where its slopes meet. Laid along the eaves and the ridge, and across the house up the gables, so their
            // bark shows on each face.)
            boolean verge = !hip && rise > 0 && !ridgeTop && (alongX ? x < rx0 || x > rx1 : z < rz0 || z > rz1);
            boolean hipLine = hip && Math.min(x - (rx0 - 1), (rx1 + 1) - x) == Math.min(z - (rz0 - 1), (rz1 + 1) - z);
            boolean logged = edging != null && (rise == 0 || verge || ridgeTop || hipLine);
            int axis = ((facing % 2 == 0) == !verge ? 1 : 0) | stripped;
            // A dormer over this block (T-11): {its row from the eaves, -1 the overhang, 0 the wall, 1 behind it; its place
            // along it, -1, 0 or 1}, or null.
            // (None on a steep roof: its courses two high left the dormer's cheeks open to the attic.)
            int[] dorm = !hip && split == Integer.MIN_VALUE && !flat && plinth && pitch == 1 ? dormer(in, minX, minZ, x, z, alongX, rx0, rx1, rz0, rz1, flue) : null;
            if (dorm != null && dorm[0] >= 0) {
               // (The roof's own block here gives way to the dormer's front or its sides.)
            } else if (pitch == 2 && rise > 0) {
               // (A steep roof's course two high: a full block under each stair or the ridge.)
               out.add(logged ? new ChunkWork.Block(x, y - 1, z, edging, Material.Shape.FULL, axis) : new ChunkWork.Block(x, y - 1, z, cover));
            }

            if (dorm != null && dorm[0] >= 0) {
            } else if (logged) {
               // (The ridge's log uncapped: the edge shows along the top.)
               out.add(new ChunkWork.Block(x, y, z, edging, Material.Shape.FULL, axis));
            } else if (ridgeTop) {
               out.add(new ChunkWork.Block(x, y, z, roof));
               // The ridge capped with slabs (T-10).
               out.add(new ChunkWork.Block(x, y + 1, z, cover, Material.Shape.SLAB, -1));
            } else {
               out.add(new ChunkWork.Block(x, y, z, roof, Material.Shape.STAIRS, facing));
            }

            if (dorm != null) {
               int eaves = base + height;
               if (dorm[0] == 0) {
                  // Its front, on the wall: a window in the middle, two high.
                  out.add(new ChunkWork.Block(x, eaves + 1, z, dorm[1] == 0 ? Material.WINDOW : upper));
                  out.add(new ChunkWork.Block(x, eaves + 2, z, upper));
               } else if (dorm[0] == 1 && dorm[1] != 0) {
                  // Its sides, behind the front (the middle open into the attic).
                  out.add(new ChunkWork.Block(x, eaves + 1, z, upper));
                  out.add(new ChunkWork.Block(x, eaves + 2, z, upper));
               }

               // Its own gable roof over all three rows, the ridge running out from the main roof.
               if (dorm[1] == 0) {
                  out.add(new ChunkWork.Block(x, eaves + 3, z, roofing));
                  out.add(new ChunkWork.Block(x, eaves + 4, z, roofing, Material.Shape.SLAB, -1));
               } else {
                  int toward = alongX ? (dorm[1] < 0 ? 1 : 3) : (dorm[1] < 0 ? 2 : 0);
                  out.add(new ChunkWork.Block(x, eaves + 3, z, roofing, Material.Shape.STAIRS, toward));
               }
            }

            // Under the eaves' overhang, upside-down stairs against the wall (T-10: the roof looks as if it hangs), but
            // where a window or its shutters stand at that height, and not on one storey (where the shop fronts'
            // canopies and the doors' hoods stand at that height).
            if (!inside && rise == 0 && height > STOREY) {
               int[][] ways = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
               for (int n = 0; n < 4; n++) {
                  int wi = i - ways[n][0];
                  int wj = j - ways[n][1];
                  if (wi < 1 || wj < 1 || wi > w || wj > l || !in[wi][wj] || !edge(in, wi, wj) || outward(in, wi, wj) != n) {
                     continue;
                  }

                  int ai = ways[(n + 1) % 4][0];
                  int aj = ways[(n + 1) % 4][1];
                  boolean busy = false;
                  for (int side = -1; side <= 1; side++) {
                     int si = wi + ai * side;
                     int sj = wj + aj * side;
                     busy |= si >= 1 && sj >= 1 && si <= w && sj <= l && in[si][sj] && win.at(si, sj, height - 1);
                  }

                  if (!busy) {
                     out.add(new ChunkWork.Block(x, y - 1, z, roofing, Material.Shape.STAIRS_TOP, (n + 2) % 4));
                  }

                  break;
               }
            }

            // The chimney's stack (see Chimney and stack), above the ridge by its size (user, 2026-10-15: "thicker
            // chimneys should be appropriately longer aswell"): 1 x 1 two, 2 x 2 three.
            if (flue != null && (inside && flue.stack().contains(i * 64 + j) || crowned(flue, i, j))) {
               stack(out, flue, i, j, x, z, base + height + 1, base + height + pitch * ((alongX ? (rl + 2) / 2 : (rw + 2) / 2)) + 1 + flue.size());
            }

            // The walls carried up under the roof: the gable ends, and on a slanting house every wall the roof stands
            // above (its slope reckoned from the house's box, so far from the box's edge it is higher than the walls).
            if (inside && edge(in, i, j)) {
               for (int k = base + height + 1; k < y; k++) {
                  out.add(new ChunkWork.Block(x, k, z, upper));
               }
            }
         }
      }

      // The balcony (T-15): a deck of planks a block out from the wall on corbels, a ledge of slabs a block further, shut
      // fence gates round it and posts at its outer corners, level with the upper storey's floor.
      if (balc != null) {
         int n = balc[2];
         int ai = n % 2 == 0 ? 1 : 0;
         int aj = 1 - ai;
         int y0 = base + STOREY;
         for (int t = -2; t <= 2; t++) {
            int ox = minX + balc[0] + ai * t - 1 + outs4[n][0];
            int oz = minZ + balc[1] + aj * t - 1 + outs4[n][1];
            int ex = ox + outs4[n][0];
            int ez = oz + outs4[n][1];
            put(out, x0, z0, ox, y0, oz, Material.TIMBER, -1);
            if (x0 <= ox && ox <= x0 + 15 && z0 <= oz && oz <= z0 + 15) {
               // (Corbels but by the street door, where its hood and name board are.)
               int fromDoor = ai == 1 ? Math.abs(balc[0] + t - doorI) : Math.abs(balc[1] + t - doorJ);
               if (fromDoor >= 2) {
                  out.add(new ChunkWork.Block(ox, y0 - 1, oz, Material.CORBEL, Material.Shape.STAIRS_TOP, (n + 2) % 4));
               }

               out.add(new ChunkWork.Block(ex, y0, ez, Material.SILL, Material.Shape.SLAB_TOP, -1));
            }

            if (Math.abs(t) == 2) {
               put(out, x0, z0, ox, y0 + 1, oz, Material.BALCONY_GATE, (n + 1) % 4);
               put(out, x0, z0, ex, y0 + 1, ez, Material.TIMBER_RAIL, -1);
            } else {
               put(out, x0, z0, ex, y0 + 1, ez, Material.BALCONY_GATE, n);
            }
         }
      }

      // The outside stairs (T-16): a flight of mud-brick stairs a block a block along the wall, built solid under it.
      if (flight != null) {
         int n = flight[2];
         int up = flight[3] == 1 ? 1 : flight[3] == -1 ? 3 : flight[4] == 1 ? 2 : 0;
         for (int t = 0; t < height; t++) {
            int ox = minX + flight[0] + flight[3] * t - 1 + (n == 1 ? 1 : n == 3 ? -1 : 0);
            int oz = minZ + flight[1] + flight[4] * t - 1 + (n == 2 ? 1 : n == 0 ? -1 : 0);
            if (ox < x0 || ox > x0 + 15 || oz < z0 || oz > z0 + 15) {
               continue;
            }

            for (int k = 1; k <= t; k++) {
               out.add(new ChunkWork.Block(ox, base + k, oz, Material.PLINTH));
            }

            out.add(new ChunkWork.Block(ox, base + t + 1, oz, Material.PLINTH, Material.Shape.STAIRS, up));
         }
      }

      // An awning on about one flat roof in three (T-16): four posts and a canopy of trapdoors over a 3 x 2 of the deck,
      // clear of the hatch and the chimney.
      if (flat && Math.floorMod(minX * 7 + minZ * 13, 3) == 0) {
         boolean[][] roofDeck = inner(in);
         java.util.Set<Integer> busy = new java.util.HashSet<>();
         if (attic != null) {
            int[][] dirs4 = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
            int[] off = dirs4[(attic[2] + 2) % 4];
            busy.add(attic[0] * 64 + attic[1]);
            busy.add((attic[0] - off[0]) * 64 + attic[1] - off[1]);
         }

         if (flue != null) {
            busy.addAll(flue.stack());
         }

         int[] spot = null;
         for (int i = 1; i <= w - 2 && spot == null; i++) {
            for (int j = 1; j <= l - 1 && spot == null; j++) {
               boolean fits = true;
               for (int a = 0; a < 3 && fits; a++) {
                  for (int b = 0; b < 2 && fits; b++) {
                     fits = roofDeck[i + a][j + b] && !busy.contains((i + a) * 64 + j + b);
                  }
               }

               spot = fits ? new int[]{i, j} : null;
            }
         }

         if (spot != null) {
            int roofY = base + height;
            for (int a = 0; a < 3; a++) {
               for (int b = 0; b < 2; b++) {
                  int ax = minX + spot[0] + a - 1;
                  int az = minZ + spot[1] + b - 1;
                  if (a != 1) {
                     put(out, x0, z0, ax, roofY + 1, az, Material.TIMBER_RAIL, -1);
                     put(out, x0, z0, ax, roofY + 2, az, Material.TIMBER_RAIL, -1);
                  }

                  put(out, x0, z0, ax, roofY + 3, az, Material.CANOPY, 0);
               }
            }
         }
      }

      // Flower boxes under some upper windows (the Pattern Book's T-8): the soil where the sill would be, a flower on it
      // before the window, a trapdoor standing against its front. A pass over the whole wall, so a box whose front falls
      // in the next chunk is laid there too.
      int[][] outs = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
      for (int i = 1; i <= w; i++) {
         for (int j = 1; j <= l; j++) {
            if (!in[i][j] || !edge(in, i, j)) {
               continue;
            }

            int n = outward(in, i, j);
            if (n < 0) {
               continue;
            }

            // (None over the street door, where its hood, name board or a mansion's banner hangs, nor where the balcony
            // runs on its storey: the banner and the balcony's rail stood in the box, 2026-10-19.)
            boolean overDoor = Math.abs(i - doorI) <= 1 && Math.abs(j - doorJ) <= 1;
            boolean onBalcony = balc != null && n == balc[2] && (balc[2] % 2 == 0 ? j == balc[1] && Math.abs(i - balc[0]) <= 2 : i == balc[0] && Math.abs(j - balc[1]) <= 2);
            for (int k = STOREY + 1; k <= height; k++) {
               if (!win.at(i, j, k) || win.at(i, j, k - 1) || overDoor || onBalcony && k <= STOREY + 2
                  || !flowerBox(poor, in, minX, minZ, i, j, bay, k, n)) {
                  continue;
               }

               int ox = minX + i - 1 + outs[n][0];
               int oz = minZ + j - 1 + outs[n][1];
               int fi = i + 2 * outs[n][0];
               int fj = j + 2 * outs[n][1];
               if (fi >= 0 && fj >= 0 && fi <= w + 1 && fj <= l + 1 && in[fi][fj]
                  || around != null && (around.height(ox, oz) == Around.BLOCKED || around.height(ox + outs[n][0], oz + outs[n][1]) == Around.BLOCKED)
                  // (nor where another lot comes right up to its front, whose open shutters would stand on it: 2026-11-01)
                  || around != null && around.height(ox + 2 * outs[n][0], oz + 2 * outs[n][1]) == Around.BLOCKED
                  || Math.floorDiv(ox, 16) != Math.floorDiv(ox + outs[n][0], 16) || Math.floorDiv(oz, 16) != Math.floorDiv(oz + outs[n][1], 16)) {
                  continue; // (its front or the box over another lot, or its front in a chunk that does not build this house)
               }

               int kind = Math.floorMod((int)((ox * 73428767L ^ oz * 912931L ^ k * 19L) >>> 4), 7);
               put(out, x0, z0, ox, base + k - 1, oz, Material.PLANTER, -1);
               put(out, x0, z0, ox, base + k, oz, Material.BOX_FLOWER, kind);
               put(out, x0, z0, ox + outs[n][0], base + k - 1, oz + outs[n][1], Material.BOX_FRONT, n);
            }
         }
      }

      furnish(plot, low, minX, minZ, base, storeys, doorI, doorJ, doorFacing, climb, attic, hearth, flue == null ? -1 : flue.bi() * 64 + flue.bj(), rich, poor,
         upper, bay, x0, z0, out, balc == null ? -1 : (balc[0] - outs4[balc[2]][0]) * 64 + balc[1] - outs4[balc[2]][1], win, things,
         back == null ? -1 : (back[0] - ways4[back[2]][0]) * 64 + back[1] - ways4[back[2]][1], fit(plot, small, around != null && around.waterside()));
      // Nothing stands before the back door: a window's shutter beside it, the plinth's foot.
      if (back != null) {
         int ox = minX + back[0] - 1 + ways4[back[2]][0];
         int oz = minZ + back[1] - 1 + ways4[back[2]][1];
         out.removeIf(k -> k.x() == ox && k.z() == oz && k.y() > base && k.y() <= base + 2);
      }

      // The backyard (F-4: B-1 to B-5, B-7, B-10 to B-12), laid out once for the lot (see Yard).
      if (around != null && around.plot() >= 0 && doorI >= 0) {
         int[] backOut = back == null ? null : new int[]{minX + back[0] - 1 + ways4[back[2]][0], minZ + back[1] - 1 + ways4[back[2]][1], back[2]};
         int dX = minX + doorI - 1;
         int dZ = minZ + doorJ - 1;
         int fBase = base;
         boolean[][] fIn = in;
         Yard yard = around.yard(() -> Yard.of(plot, around.plot(), fIn, minX, minZ, fBase, dX, dZ, doorFacing, backOut, rich, poor, around));
         for (ChunkWork.Block b : yard.blocks) {
            if (b.x() >= x0 && b.x() <= x0 + 15 && b.z() >= z0 && b.z() <= z0 + 15) {
               out.add(b);
            }
         }
      }

      if (!awnings.isEmpty()) {
         Set<Long> taken = new java.util.HashSet<>();
         for (ChunkWork.Block b : out) {
            taken.add(awningKey(b.x(), b.y(), b.z()));
         }

         // (A lantern or post under a cloth block that gave way goes with it.)
         Set<Long> gone = new java.util.HashSet<>();
         for (ChunkWork.Block b : awnings) {
            if (b.material() == Material.TENT_CLOTH && taken.contains(awningKey(b.x(), b.y(), b.z()))) {
               gone.add(awningKey(b.x(), b.y(), b.z()));
            }
         }

         for (ChunkWork.Block b : awnings) {
            if (!taken.contains(awningKey(b.x(), b.y(), b.z())) && !gone.contains(awningKey(b.x(), b.y() + 1, b.z()))
               && !gone.contains(awningKey(b.x(), b.y() + 2, b.z()))) {
               out.add(b);
            }
         }
      }
   }

   private static long awningKey(int x, int y, int z) {
      return ((long)(x & 0x3ffffff) << 38) | ((long)(z & 0x3ffffff) << 12) | (y & 0xfff);
   }

   /**
    * Whether the upper window over wall cell i, j (its bottom row at storey height k, the face looking out `n`) has a
    * flower box (T-8): about one window in three, by the window's bay, none on poor houses.
    */
   /** Whether a flower box before wall cell wi, wj (its outside block x, z, looking out `n`) has no room (see the pass). */
   private static boolean boxBlocked(boolean[][] in, Around around, int wi, int wj, int x, int z, int n) {
      int[][] outs = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
      int fi = wi + 2 * outs[n][0];
      int fj = wj + 2 * outs[n][1];
      return fi >= 0 && fj >= 0 && fi < in.length && fj < in[0].length && in[fi][fj]
         || around != null && (around.height(x, z) == Around.BLOCKED || around.height(x + outs[n][0], z + outs[n][1]) == Around.BLOCKED)
         || Math.floorDiv(x, 16) != Math.floorDiv(x + outs[n][0], 16) || Math.floorDiv(z, 16) != Math.floorDiv(z + outs[n][1], 16);
   }

   private static boolean flowerBox(boolean poor, boolean[][] in, int minX, int minZ, int i, int j, int bay, int k, int n) {
      if (poor || k <= STOREY) {
         return false;
      }

      boolean xFace = !in[i][j - 1] || !in[i][j + 1];
      int along = Math.floorDiv(xFace ? i - 1 : j - 1, bay);
      int line = xFace ? minZ + j - 1 : minX + i - 1;
      return Math.floorMod((int)((along * 2654435761L ^ line * 40503L ^ (k / STOREY) * 97L ^ n * 7919L ^ (minX + minZ) * 31L) >>> 5), 3) == 0;
   }

   /**
    * The stairs up an outside wall onto a flat roof (T-16), on about one flat-roofed house in two: along a straight run
    * of wall `height` blocks long (no corner, two or more from the street door), the ground before it (the house's yard
    * or a street) level with its floor and open beyond it. {the first wall block i, j; the way out; the step along: di,
    * dj}, or null.
    */
   private static int[] roofStairs(boolean[][] in, int minX, int minZ, int base, int w, int l, int doorI, int doorJ, int height, Around around) {
      if (around == null || Math.floorMod(minX * 3 + minZ * 7, 2) != 0) {
         return null;
      }

      int[][] outs = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
      for (int n = 0; n < 4; n++) {
         int di = n % 2 == 0 ? 1 : 0;
         int dj = 1 - di;
         for (int i = 1; i <= w; i++) {
            for (int j = 1; j <= l; j++) {
               boolean ok = true;
               for (int t = 0; t < height && ok; t++) {
                  int ci = i + di * t;
                  int cj = j + dj * t;
                  ok = ci >= 1 && cj >= 1 && ci <= w && cj <= l && in[ci][cj] && edge(in, ci, cj) && !corner(in, ci, cj) && outward(in, ci, cj) == n
                     && Math.abs(ci - doorI) + Math.abs(cj - doorJ) >= 2;
                  if (ok) {
                     int ox = minX + ci - 1 + outs[n][0];
                     int oz = minZ + cj - 1 + outs[n][1];
                     // (And open beyond it, not squeezed against another lot's house.)
                     ok = around.height(ox, oz) == base && around.height(ox + outs[n][0], oz + outs[n][1]) != Around.BLOCKED;
                  }
               }

               if (ok) {
                  return new int[]{i, j, n, di, dj};
               }
            }
         }
      }

      return null;
   }

   /** The façade's window rule as one house sees it (see window; some windows give way: `shut`). */
   private interface WindowAt {
      boolean at(int i, int j, int k);
   }

   /**
    * The balcony (the Pattern Book's T-15: "on houses of two storeys or more, a balcony a block deep on the upper storey
    * over the street, on corbels, closed with fence gates, a door onto it"): on about one house in two (not shops, whose
    * fronts have counters and canopies, nor wide-bayed buildings), on the street face's first upper storey in place of a
    * window, its door in the middle of a bay, the bay's five blocks a straight wall, the ground before it no higher than
    * the floor and the lot's or a street's, its two rows out in one chunk, the block behind its door clear of the way up
    * and the attic's ladder; the farthest from the street door (over it the door's hood and board stand under the deck).
    * {the wall block of its door i, j; the way out; how far along from the street door}, or null.
    */
   private static int[] balcony(CityPlan.Plot plot, boolean[][] in, int minX, int minZ, int base, int w, int l, int doorI, int doorJ, int doorFacing,
      int bay, boolean wide, int storeys, Around around, int[][] climb, int[] attic, WindowAt win) {
      if (storeys < 2 || wide || "shop".equals(plot.use()) || doorI < 0 || around == null
         || Math.floorMod(minX * 5 + minZ * 11, 2) != 0) {
         return null;
      }

      int[][] outs = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
      int n = doorFacing;
      int ai = n % 2 == 0 ? 1 : 0;
      int aj = 1 - ai;
      java.util.Set<Integer> taken = new java.util.HashSet<>();
      for (int[] c : climb) {
         taken.add(c[0] * 64 + c[1]);
      }

      if (attic != null) {
         taken.add(attic[0] * 64 + attic[1]);
         // (And the ladder's post beside it, a storey high on the top storey: it stood behind a balcony's door, 2026-11-11.)
         if (attic[3] >= 0) {
            taken.add(attic[3] * 64 + attic[4]);
         }
      }

      int[] best = null;
      int far = -1;
      for (int i = 1; i <= w; i++) {
         for (int j = 1; j <= l; j++) {
            // (In the middle of one of the face's bays, as a window would be.)
            if (!in[i][j] || !edge(in, i, j) || corner(in, i, j) || outward(in, i, j) != n || Math.floorMod(ai == 1 ? i - 1 : j - 1, bay) != bay / 2) {
               continue;
            }

            int away = ai == 1 ? Math.abs(i - doorI) : Math.abs(j - doorJ);
            int bi = i - outs[n][0];
            int bj = j - outs[n][1];
            // (The block behind it a room's floor, not a wall: a corner post stood there, 2026-11-11, BalconyTest.)
            boolean ok = !taken.contains(bi * 64 + bj) && bi >= 1 && bj >= 1 && bi <= w && bj <= l && in[bi][bj] && !edge(in, bi, bj);
            for (int t = -2; t <= 2 && ok; t++) {
               int ci = i + ai * t;
               int cj = j + aj * t;
               ok = ci >= 1 && cj >= 1 && ci <= w && cj <= l && in[ci][cj] && edge(in, ci, cj) && outward(in, ci, cj) == n;
               int ox = minX + ci - 1 + outs[n][0];
               int oz = minZ + cj - 1 + outs[n][1];
               int ex = ox + outs[n][0];
               int ez = oz + outs[n][1];
               int h1 = around.height(ox, oz);
               int h2 = around.height(ex, ez);
               ok &= h1 != Around.BLOCKED && h2 != Around.BLOCKED && h1 <= base + 1 && h2 <= base + 1
                  && Math.floorDiv(ox, 16) == Math.floorDiv(ex, 16) && Math.floorDiv(oz, 16) == Math.floorDiv(ez, 16);
            }

            if (ok && (best == null || away > far)) {
               far = away;
               best = new int[]{i, j, n, away};
            }
         }
      }

      return best;
   }

   /** A dormer's spacing along a long roof (T-11: "about one every six blocks"), and the shortest roof that has them. */
   static final int DORMER_EVERY = 6;
   /** A jettied house is at least this deep off its street face (the ground storey keeps a room behind its wall). */
   static final int JETTY_DEEP = 7;

   /**
    * The ground storey's outline of a jettied house (the Pattern Book's T-4), or null if it is not jettied: the houses
    * of two storeys or more where the plinth is (towns and up, rich wards) that the balconies leave, not a shop (its counters keep
    * the street face) nor a hot land's flat-roofed house; a rectangle (after the door's cut) at least JETTY_DEEP deep
    * off the street face, its street face's row left out; the chimney's breast and the block before its cooker inside
    * it, and a room's floor behind it.
    */
   private static boolean[][] jetty(CityPlan.Plot plot, boolean[][] in, int w, int l, Door door, int storeys, boolean flat, boolean plinth, int minX,
      int minZ, java.util.Set<Integer> hearth) {
      // (The other half of the houses from the balconies', T-15: a balcony stands on a flat face.)
      if (storeys < 2 || flat || !plinth || door.i() < 0 || "shop".equals(plot.use())
         || Math.floorMod(minX * 5 + minZ * 11, 2) == 0) {
         return null;
      }

      int i0 = Integer.MAX_VALUE;
      int i1 = Integer.MIN_VALUE;
      int j0 = Integer.MAX_VALUE;
      int j1 = Integer.MIN_VALUE;
      int n = 0;
      for (int i = 1; i <= w; i++) {
         for (int j = 1; j <= l; j++) {
            if (in[i][j]) {
               i0 = Math.min(i0, i);
               i1 = Math.max(i1, i);
               j0 = Math.min(j0, j);
               j1 = Math.max(j1, j);
               n++;
            }
         }
      }

      int f = door.facing();
      int fx = f == 1 ? 1 : f == 3 ? -1 : 0;
      int fz = f == 2 ? 1 : f == 0 ? -1 : 0;
      if (n == 0 || n != (i1 - i0 + 1) * (j1 - j0 + 1) || (fx != 0 ? i1 - i0 + 1 : j1 - j0 + 1) < JETTY_DEEP
         || in[door.i() + fx][door.j() + fz]) {
         return null;
      }

      boolean[][] g = new boolean[w + 2][l + 2];
      for (int i = 1; i <= w; i++) {
         for (int j = 1; j <= l; j++) {
            g[i][j] = in[i][j] && in[i + fx][j + fz];
         }
      }

      for (int c : hearth) {
         if (!g[c / 64][c % 64]) {
            return null;
         }
      }

      boolean[][] floor = inner(g);
      return fits((i, j) -> floor[i][j], w, l, ROOM_WIDE, ROOM_WIDE) ? g : null;
   }

   /** One house in HOOD_LAMPS has a lantern under its door's hood (every house). */
   static final int HOOD_LAMPS = 1;
   static final int DORMER_ROOF = 9;

   /**
    * The dormer over block (x, z), if one stands there (the Pattern Book's T-11, "for higher tier"): on both long slopes
    * of a gabled house DORMER_ROOF or more long, three wide, their middles DORMER_EVERY apart from three blocks in from a
    * gable end and at least two from the other; only where the wall under it is straight, and not by the chimney's
    * stack. {the row from the eaves: -1 the overhang, 0 the wall, 1 behind it; the place along: -1, 0, 1}, or null.
    */
   /** The roof edge's log of a house's posts' wood (0y.14). */
   static Material edgeLog(Material posts) {
      return switch (posts) {
         case HOUSE_POST_RICH -> Material.ROOF_LOG_RICH;
         case HOUSE_POST_POOR -> Material.ROOF_LOG_POOR;
         case HOUSE_POST_SHOP -> Material.ROOF_LOG_SHOP;
         default -> Material.ROOF_LOG;
      };
   }

   private static int[] dormer(boolean[][] in, int minX, int minZ, int x, int z, boolean alongX, int rx0, int rx1, int rz0, int rz1, Chimney flue) {
      int a0 = alongX ? rx0 : rz0;
      int a1 = alongX ? rx1 : rz1;
      int c0 = alongX ? rz0 : rx0;
      int c1 = alongX ? rz1 : rx1;
      if (a1 - a0 + 1 < DORMER_ROOF || c1 - c0 + 1 < 5) {
         return null;
      }

      int a = alongX ? x : z;
      int c = alongX ? z : x;
      int m = (int)Math.round((a - (a0 + 3)) / (double)DORMER_EVERY);
      int centre = a0 + 3 + m * DORMER_EVERY;
      int d = a - centre;
      if (m < 0 || Math.abs(d) > 1 || centre + 1 > a1 - 2) {
         return null;
      }

      int row = c - c0 <= 1 ? c - c0 : c1 - c <= 1 ? c1 - c : Integer.MIN_VALUE;
      boolean front = c - c0 <= 1;
      if (row == Integer.MIN_VALUE) {
         return null;
      }

      // The wall under it straight: the three blocks of the wall's row and the row behind inside, the overhang's out.
      int wallC = front ? c0 : c1;
      int backC = front ? c0 + 1 : c1 - 1;
      for (int s = -1; s <= 1; s++) {
         int wa = centre + s;
         int[] w = alongX ? new int[]{wa - minX + 1, wallC - minZ + 1} : new int[]{wallC - minX + 1, wa - minZ + 1};
         int[] b = alongX ? new int[]{wa - minX + 1, backC - minZ + 1} : new int[]{backC - minX + 1, wa - minZ + 1};
         if (w[0] < 1 || w[1] < 1 || w[0] >= in.length - 1 || w[1] >= in[0].length - 1 || !in[w[0]][w[1]] || !in[b[0]][b[1]]) {
            return null;
         }
      }

      if (flue != null) {
         for (int cell : flue.stack()) {
            int si = cell / 64;
            int sj = cell % 64;
            int sa = alongX ? minX + si - 1 : minZ + sj - 1;
            if (Math.abs(sa - centre) <= 2) {
               return null;
            }
         }
      }

      return new int[]{row, d};
   }

   /**
    * How high the roof stands over its eaves at block (x, z) (as the roof is laid: a gable along x or z, a double pile
    * split after row `split` across, or a hip).
    */
   private static int rise(boolean hip, boolean alongX, int split, int rx0, int rx1, int rz0, int rz1, int x, int z) {
      if (hip) {
         return Math.min(Math.min(x - (rx0 - 1), (rx1 + 1) - x), Math.min(z - (rz0 - 1), (rz1 + 1) - z));
      }

      int across = alongX ? z : x;
      int a0 = alongX ? rz0 : rx0;
      int a1 = alongX ? rz1 : rx1;
      if (split != Integer.MIN_VALUE) {
         a0 = across <= split ? a0 : split + 1;
         a1 = across <= split ? split : a1;
      }

      return Math.min(across - (a0 - 1), (a1 + 1) - across);
   }

   /** A house wider than this (blocks, both ways) is roofed as a double pile (see `split` in blocks). */
   static final int PILE_SPAN = 11;

   /**
    * The attic's ladder: a block of the top storey whose roof leaves room to stand over the attic's floor there and on
    * the block one steps off onto (the roof at least three over the floor), against a wall (under the ridge first:
    * a gable end) or, where no wall has the room, against a post; clear of the way up, the door and the chimney (its
    * lanterns: atticLights). {i, j, the ladder's facing, the post's i, j (or -1)}; null where no block has the room.
    */
   private static int[] attic(boolean[][] in, int minX, int minZ, int doorI, int doorJ, int doorFacing, int storeys, int[][] climb, boolean hip,
      boolean alongX, int split, Chimney flue, int rx0, int rx1, int rz0, int rz1, boolean flat, java.util.Set<Integer> hearth) {
      int w = in.length - 2;
      int l = in[0].length - 2;
      boolean[][] inner = inner(in);
      int[][] dirs = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
      int di = doorI - (doorFacing == 1 ? 1 : doorFacing == 3 ? -1 : 0);
      int dj = doorJ - (doorFacing == 2 ? 1 : doorFacing == 0 ? -1 : 0);
      java.util.Set<Integer> taken = new java.util.HashSet<>();
      for (int[] c : climb) {
         taken.add(c[0] * 64 + c[1]);
         taken.add((c[0] - c[3]) * 64 + c[1] - c[4]);
      }

      if (climb.length == 4) {
         int r = climb[0][2];
         taken.add((climb[0][0] - dirs[r][0]) * 64 + climb[0][1] - dirs[r][1]);
         taken.add((climb[3][0] + dirs[r][0]) * 64 + climb[3][1] + dirs[r][1]);
      }

      int midA = alongX ? rz0 + (span(rz0, rz1) + 1) / 2 : rx0 + (span(rx0, rx1) + 1) / 2;
      // (Over a flat roof the sky: room everywhere, the ladder a hatch onto the roof.)
      java.util.function.IntBinaryOperator up = (i, j) -> flat ? 99 : rise(hip, alongX, split, rx0, rx1, rz0, rz1, minX + i - 1, minZ + j - 1);
      java.util.function.BiPredicate<Integer, Integer> free = (i, j) -> i >= 1 && j >= 1 && i <= w && j <= l && inner[i][j] && !taken.contains(i * 64 + j) && !hearth.contains(i * 64 + j)
         && !(storeys == 1 && Math.max(Math.abs(i - di), Math.abs(j - dj)) <= 1)
         && !(flue != null && flue.stack().contains(i * 64 + j));
      int[] best = null;
      double score = -1.0;
      for (int pass = 0; pass < 2 && best == null; pass++) {
         for (int i = 1; i <= w; i++) {
            for (int j = 1; j <= l; j++) {
               if (!free.test(i, j) || up.applyAsInt(i, j) < 3) {
                  continue;
               }

               for (int n = 0; n < 4; n++) {
                  int pi = i + dirs[n][0];
                  int pj = j + dirs[n][1];
                  int ei = i - dirs[n][0];
                  int ej = j - dirs[n][1];
                  // Pass 0 against a wall; pass 1 against a post on a free block of the room.
                  boolean back = pass == 0 ? in[pi][pj] && !inner[pi][pj] : free.test(pi, pj);
                  if (!back || !free.test(ei, ej) || up.applyAsInt(ei, ej) < 3) {
                     continue;
                  }

                  double sc = up.applyAsInt(i, j) * 100.0 + Fast.hypot(i - di, j - dj);
                  if (sc > score) {
                     score = sc;
                     best = new int[]{i, j, (n + 2) % 4, pass == 0 ? -1 : pi, pass == 0 ? -1 : pj};
                  }
               }
            }
         }
      }

      return best;
   }

   /**
    * A house's chimney (the Pattern Book's T-12 and T-13; user, 2026-10-14: "chimneys 3 x 3 on big buildings with a hole
    * in the middle so the campfire stays hidden; other chimneys 2 x 2 or 1 x 1, with no campfire", and "chimney insides
    * with a cooker, furnace or blast furnace"): the breast, a column against a gable end inside, from the ground floor
    * up through every floor, the cooker at its foot facing into the room (raster bi, bj, its facing); the stack over the
    * attic's floor, `size` square (2 from TALL_WINDOWS blocks of floor, else 1; 3 from WIDE_WINDOWS until 2026-10-17,
    * when every stack came to smoke and the user's 0t.27 took the 3 x 3 ones away) on the ridge's line, its blocks
    * (raster i * 64 + j, the breast's among them) and its fire's block (mi, mj); `stone` its block (CHIMNEY, or
    * CHIMNEY_POOR on the poor's houses).
    */
   record Chimney(int bi, int bj, int facing, int size, java.util.Set<Integer> stack, int mi, int mj, Material stone) {
      /** This chimney built of `m`. */
      Chimney of(Material m) {
         return new Chimney(this.bi, this.bj, this.facing, this.size, this.stack, this.mi, this.mj, m);
      }
   }

   /**
    * A block column of a chimney's stack, or a block of its crown (the user's own chimneys, built in their world at 13870
    * 131 8783 and named "good chimney example" on 2026-10-17, with "current chimneys are bad" for the capped ones): solid
    * from `from` to the stack's top, where every block of the stack is a lit campfire, open to the sky (the smoke rises
    * freely); round it a crown (see crown). Each block laid by its own column, so every chunk lays only its own.
    */
   private static void stack(List<ChunkWork.Block> out, Chimney flue, int i, int j, int x, int z, int from, int top) {
      if (!flue.stack().contains(i * 64 + j)) {
         crown(out, flue, i, j, x, z, top);
         return;
      }

      for (int k = from; k < top; k++) {
         out.add(new ChunkWork.Block(x, k, z, flue.stone()));
      }

      out.add(new ChunkWork.Block(x, top, z, Material.CAMPFIRE));
   }

   /** Whether raster block i, j is in a chimney's crown: beside its stack (sides and corners), not in it. */
   private static boolean crowned(Chimney flue, int i, int j) {
      if (flue.stack().contains(i * 64 + j)) {
         return false;
      }

      for (int s : flue.stack()) {
         if (Math.max(Math.abs(i - s / 64), Math.abs(j - s % 64)) == 1) {
            return true;
         }
      }

      return false;
   }

   /**
    * A chimney's crown on raster block i, j, as the user built theirs: beside each block of the stack, at the fire's height,
    * an upside-down stair leaning in over it (its high side to the fire: a corbelled rim that hides the fire from the
    * side); on a 2 x 2 stack and on about half the 1 x 1 ones (by the fire's place) a ring of stairs over that, sloping out,
    * the 1 x 1's with its corners too (outer-corner stairs); the other 1 x 1 stacks a plain cross of four.
    */
   private static void crown(List<ChunkWork.Block> out, Chimney flue, int i, int j, int x, int z, int top) {
      int[][] ways = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
      int inward = -1;
      for (int n = 0; n < 4; n++) {
         inward = flue.stack().contains((i + ways[n][0]) * 64 + j + ways[n][1]) ? n : inward;
      }

      boolean ring = flue.size() > 1 || ChunkLayout.hash(x - (i - flue.mi()), 9, z - (j - flue.mj())) < 50;
      if (inward >= 0) {
         out.add(new ChunkWork.Block(x, top, z, flue.stone(), Material.Shape.STAIRS_TOP, inward));
         if (ring) {
            out.add(new ChunkWork.Block(x, top + 1, z, flue.stone(), Material.Shape.STAIRS, inward));
         }

         return;
      }

      int di = i - flue.mi();
      int dj = j - flue.mj();
      if (flue.size() != 1 || !ring || Math.abs(di) != 1 || Math.abs(dj) != 1) {
         return;
      }

      // The corners, copied from the user's chimney: north-west, north-east, south-west, south-east.
      int corner = (di < 0 ? 0 : 1) + (dj < 0 ? 0 : 2);
      int[] low = {2 | Material.STAIR_OUTER_LEFT, 2 | Material.STAIR_OUTER_RIGHT, Material.STAIR_OUTER_RIGHT, 3 | Material.STAIR_OUTER_RIGHT};
      int[] high = {1 | Material.STAIR_OUTER_RIGHT, 3 | Material.STAIR_OUTER_LEFT, 1 | Material.STAIR_OUTER_LEFT, 3 | Material.STAIR_OUTER_RIGHT};
      out.add(new ChunkWork.Block(x, top, z, flue.stone(), Material.Shape.STAIRS_TOP, low[corner]));
      out.add(new ChunkWork.Block(x, top + 1, z, flue.stone(), Material.Shape.STAIRS, high[corner]));
   }

   /**
    * The chimney by one gable end (the lower first, then the other), as big as the house allows down to 1 x 1: every
    * block of its stack inside the walls, the breast and the block before its cooker clear of the door's way; null if
    * none fits.
    */
   private static Chimney chimney(boolean[][] in, int minX, int minZ, int rx0, int rx1, int rz0, int rz1, boolean alongX, int doorI, int doorJ,
      int doorFacing, int cells, java.util.Set<Integer> serve) {
      boolean[][] inner = inner(in);
      int w = in.length - 2;
      int l = in[0].length - 2;
      int di = doorI - (doorFacing == 1 ? 1 : doorFacing == 3 ? -1 : 0);
      int dj = doorJ - (doorFacing == 2 ? 1 : doorFacing == 0 ? -1 : 0);
      int mid = alongX ? rz0 + (rz1 - rz0 + 2) / 2 : rx0 + (rx1 - rx0 + 2) / 2;
      int want = cells >= TALL_WINDOWS ? 2 : 1;
      for (int end = 0; end < 2; end++) {
         int step = end == 0 ? 1 : -1;
         int gable = alongX ? (end == 0 ? rx0 : rx1) : (end == 0 ? rz0 : rz1);
         for (int size = want; size >= 1; size--) {
            java.util.Set<Integer> stack = new java.util.HashSet<>();
            boolean fits = true;
            for (int a = 1; a <= size && fits; a++) {
               for (int c = size == 1 ? 0 : -1; c <= (size == 3 ? 1 : 0) && fits; c++) {
                  int i = (alongX ? gable + step * a : mid + c) - minX + 1;
                  int j = (alongX ? mid + c : gable + step * a) - minZ + 1;
                  fits = i >= 1 && j >= 1 && i <= w && j <= l && inner[i][j];
                  stack.add(i * 64 + j);
               }
            }

            int bi = (alongX ? gable + step : mid) - minX + 1;
            int bj = (alongX ? mid : gable + step) - minZ + 1;
            int fi = bi + (alongX ? step : 0);
            int fj = bj + (alongX ? 0 : step);
            fits = fits && fi >= 1 && fj >= 1 && fi <= w && fj <= l && inner[fi][fj] && Math.max(Math.abs(bi - di), Math.abs(bj - dj)) > 1
               && Math.max(Math.abs(fi - di), Math.abs(fj - dj)) > 1
               // (Not on a shop's serving block behind a counter, nor before it: ShopFrontTest, 2026-10-31.)
               && !serve.contains(bi * 64 + bj) && !serve.contains(fi * 64 + fj);
            if (fits) {
               int mi = (alongX ? gable + step * ((size + 1) / 2) : mid) - minX + 1;
               int mj = (alongX ? mid : gable + step * ((size + 1) / 2)) - minZ + 1;
               return new Chimney(bi, bj, alongX ? (step > 0 ? 1 : 3) : (step > 0 ? 2 : 0), size, stack, mi, mj, Material.CHIMNEY);
            }
         }
      }

      return null;
   }

   /**
    * The cooker at a chimney's foot (T-13): a blast furnace for the smiths (armour, weapons, tools), a smoker in houses
    * and the food trades (butcher, fishmonger, grocer, baker), a furnace in the rest. A workstation's number (0 blast
    * furnace, 1 smoker), or -1 for the furnace.
    */
   static int cooker(CityPlan.Plot plot) {
      int h = lot(plot);
      return switch (plot.use()) {
         case "house" -> 1;
         case "shop" -> {
            String trade = SHOPS[h % SHOPS.length];
            yield trade.endsWith("shop") && (trade.startsWith("Armor") || trade.startsWith("Weapon") || trade.startsWith("Tool")) ? 0
               : trade.equals("Butcher") || trade.equals("Fishmonger") || trade.equals("Grocer") || trade.equals("Baker") ? 1 : -1;
         }
         case "workshop" -> {
            String trade = fisher(plot) ? FISHERMAN : WORKSHOPS[h % WORKSHOPS.length];
            yield trade.equals("Armorer") || trade.equals("Weaponsmith") || trade.equals("Toolsmith") ? 0 : trade.equals(FISHERMAN) ? 1 : -1;
         }
         default -> -1;
      };
   }

   /** The attic's lanterns light every block of its floor within this many blocks (light 9 or more). */
   static final int ATTIC_REACH = 6;
   /**
    * The most lanterns an attic takes (16 since 2026-11-11: 8 left the nobles' biggest houses, 26 x 26 and more since the
    * mansion's neighbours are theirs (1g.18), with 45 attic floor blocks dark).
    */
   private static final int ATTIC_LIGHTS = 16;

   /**
    * The attic's lanterns, {i, j} each: on its floor where the roof leaves a block over it, off the ladder's hole, the
    * block one steps off the ladder onto, its post and the chimney; each where it lights the most of the floor not yet
    * within `ATTIC_REACH` of one (the higher under the roof first), until all of it is (also where there is no ladder up:
    * no mobs in a shut attic).
    */
   private static List<int[]> atticLights(boolean[][] in, int minX, int minZ, boolean hip, boolean alongX, int split, Chimney flue, int rx0, int rx1,
      int rz0, int rz1, int[] attic) {
      int w = in.length - 2;
      int l = in[0].length - 2;
      boolean[][] inner = inner(in);
      int[][] dirs = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
      int midA = alongX ? rz0 + (span(rz0, rz1) + 1) / 2 : rx0 + (span(rx0, rx1) + 1) / 2;
      java.util.Set<Integer> off = new java.util.HashSet<>();
      if (attic != null) {
         int[] back = dirs[(attic[2] + 2) % 4];
         off.add(attic[0] * 64 + attic[1]);
         off.add((attic[0] - back[0]) * 64 + attic[1] - back[1]);
         if (attic[3] >= 0) {
            off.add(attic[3] * 64 + attic[4]);
         }
      }

      List<int[]> floor = new java.util.ArrayList<>();
      for (int i = 1; i <= w; i++) {
         for (int j = 1; j <= l; j++) {
            int x = minX + i - 1;
            int z = minZ + j - 1;
            boolean stack = flue != null && flue.stack().contains(i * 64 + j);
            int up = rise(hip, alongX, split, rx0, rx1, rz0, rz1, x, z);
            if (inner[i][j] && !stack && up >= 2 && !(attic != null && i == attic[0] && j == attic[1])) {
               floor.add(new int[]{i, j, up});
            }
         }
      }

      List<int[]> lights = new java.util.ArrayList<>();
      boolean[] lit = new boolean[floor.size()];
      while (lights.size() < ATTIC_LIGHTS) {
         int[] best = null;
         double score = 0.0;
         for (int[] c : floor) {
            if (off.contains(c[0] * 64 + c[1])) {
               continue;
            }

            int n = 0;
            for (int k = 0; k < floor.size(); k++) {
               n += !lit[k] && Math.abs(floor.get(k)[0] - c[0]) + Math.abs(floor.get(k)[1] - c[1]) <= ATTIC_REACH ? 1 : 0;
            }

            double sc = n * 100.0 + c[2];
            if (n > 0 && sc > score) {
               score = sc;
               best = c;
            }
         }

         if (best == null) {
            break;
         }

         lights.add(best);
         for (int k = 0; k < floor.size(); k++) {
            lit[k] |= Math.abs(floor.get(k)[0] - best[0]) + Math.abs(floor.get(k)[1] - best[1]) <= ATTIC_REACH;
         }
      }

      return lights;
   }

   /** A span's length in blocks, from its first block to its last. */
   private static int span(int a0, int a1) {
      return a1 - a0 + 1;
   }

   /**
    * The way up between storeys (M5 step 6; user, 2026-10-14: "stairs (preferred) or ladders inside or outside to the
    * next floor"): a straight flight of four stairs along a wall (from the floor to the next floor, a free block before
    * its first step and after its last), as far from the door as it fits; else a ladder up a wall. Each block: raster i, j, the way it faces (up the flight; a ladder away from its wall) and the wall's side
    * (di, dj, from the block to the wall). None where neither fits.
    */
   private static int[][] climb(boolean[][] in, int doorI, int doorJ, int doorFacing, java.util.Set<Integer> hearth) {
      int w = in.length - 2;
      int l = in[0].length - 2;
      boolean[][] inner = inner(in);
      int di = doorI - (doorFacing == 1 ? 1 : doorFacing == 3 ? -1 : 0);
      int dj = doorJ - (doorFacing == 2 ? 1 : doorFacing == 0 ? -1 : 0);
      int[][] dirs = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
      int[][] best = null;
      double far = -1.0;
      for (int length : new int[]{4, 1}) {
         for (int i = 1; i <= w; i++) {
            for (int j = 1; j <= l; j++) {
               for (int r = 0; r < 4; r++) {
                  for (int n = 0; n < 4; n++) {
                     if (n % 2 == r % 2 && length == 4 || length == 1 && r != n) {
                        continue; // (a flight runs along its wall; a ladder's one block takes its wall's side)
                     }

                     int[][] cells = new int[length][];
                     boolean fits = true;
                     for (int t = 0; t < length && fits; t++) {
                        int ci = i + dirs[r][0] * t * (length == 4 ? 1 : 0);
                        int cj = j + dirs[r][1] * t * (length == 4 ? 1 : 0);
                        int ni = dirs[n][0];
                        int nj = dirs[n][1];
                        fits = inner[ci][cj] && !inner[ci + ni][cj + nj] && inner[ci - ni][cj - nj] && Math.max(Math.abs(ci - di), Math.abs(cj - dj)) > 1
                           && Math.max(Math.abs(ci - ni - di), Math.abs(cj - nj - dj)) > 1 && !hearth.contains(ci * 64 + cj)
                           && !hearth.contains((ci - ni) * 64 + cj - nj);
                        cells[t] = new int[]{ci, cj, length == 4 ? r : (n + 2) % 4, ni, nj};
                     }

                     // A flight with a free block before its first step and one after its last, in the room (user,
                     // 2026-10-14: "the stairs inside a building should always have 1 block in front of it free, and if
                     // the building doesnt have enough space for that give it a ladder").
                     if (fits && length == 4) {
                        int ai = i - dirs[r][0];
                        int aj = j - dirs[r][1];
                        int bi = i + dirs[r][0] * 4;
                        int bj = j + dirs[r][1] * 4;
                        fits = inner[ai][aj] && inner[bi][bj] && Math.max(Math.abs(ai - di), Math.abs(aj - dj)) > 1 && !hearth.contains(ai * 64 + aj)
                           && !hearth.contains(bi * 64 + bj);
                     }

                     if (!fits) {
                        continue;
                     }

                     double d = Fast.hypot(cells[length / 2][0] - di, cells[length / 2][1] - dj);
                     if (d > far) {
                        far = d;
                        best = cells;
                     }
                  }
               }
            }
         }

         if (best != null) {
            return best;
         }
      }

      return new int[0][];
   }

   /** The house's inside: in its outline and off its walls. */
   private static boolean[][] inner(boolean[][] in) {
      boolean[][] inner = new boolean[in.length][in[0].length];
      for (int i = 1; i < in.length - 1; i++) {
         for (int j = 1; j < in[0].length - 1; j++) {
            inner[i][j] = in[i][j] && !edge(in, i, j);
         }
      }

      return inner;
   }

   /** Furniture, by what a storey is for (M5 step 6, M5-17's briefs, placed along the walls as M5-19's grammar). */
   private static final int BED = 0;
   private static final int CHEST = 1;
   private static final int CRAFTING = 2;
   private static final int FURNACE = 3;
   private static final int TABLE = 4;
   private static final int BARREL = 5;
   private static final int STATION = 6;

   /**
    * What a storey holds, in order (what fits of it goes in): by the building's use, the ground storey or above (a house's
    * one-room ground storey is its hall, its living room: a bed there too).
    */
   private static int[] brief(String use, int fit, int storey, int storeys) {
      // (A farmhouse's and a fisherman's one room hold their trade too: FK-4, FK-5.)
      if (fit == FIT_FARM && storey == 0) {
         return new int[]{BED, FURNACE, TABLE, COMPOSTER, HAY_BALE, BARREL, CHEST, LOOM};
      }

      if (fit == FIT_FISHER && storey == 0) {
         return new int[]{BED, SMOKER, TABLE, BARREL, CHEST, BARREL};
      }

      return switch (use) {
         // (A warehouse's floor: barrels, chests and bales in rows, a counting desk: FK-1.)
         case "warehouse" -> new int[]{BARREL, CHEST, BARREL, HAY_BALE, BARREL, CHEST, HAY_BALE, BARREL, CHEST, LECTERN};
         // (A fortress's barracks: a hall of beds; M8.)
         case "barracks" -> new int[]{BED, BED, CHEST, BED, BED, BARREL, BED, BED, CHEST, BED};
         // (A tavern or inn ChatGPT's builder could not fit, built as a house: tables and barrels below, beds above.)
         case "tavern" -> new int[]{TABLE, BARREL, TABLE, BARREL, FURNACE, TABLE, CHEST, BED};
         case "inn" -> new int[]{TABLE, BARREL, BED, BED, CHEST, BED, BED, BARREL, BED};
         case "shop", "workshop", "smithy" -> storey == 0 ? (storeys == 1 ? new int[]{STATION, KIT, KIT, CHEST, BED, KIT, CRAFTING, BARREL}
               : new int[]{STATION, KIT, KIT, KIT, KIT, CHEST, CRAFTING, BARREL})
            : new int[]{BED, CHEST, BARREL};
         default -> storey == 0 ? (storeys == 1 ? new int[]{BED, CRAFTING, FURNACE, TABLE, CHEST} : new int[]{CRAFTING, FURNACE, TABLE, BED, CHEST, BARREL})
            : storey == 1 ? new int[]{BED, CHEST, BED} : new int[]{BED, CHEST};
      };
   }

   /**
    * Each storey's way up, furniture and light: the flight or ladder up to the next storey; the brief's furniture along
    * the walls, the farthest from the door first (a bed's head to the wall, a table with its chair, chests and the
    * furnace facing into the room), clear of the door's way in and the way up; a lantern hung from the ceiling over
    * the middle of the room (no mob spawns indoors).
    */
   private static void furnish(CityPlan.Plot plot, boolean[][] in, int minX, int minZ, int base, int storeys, int doorI, int doorJ, int doorFacing,
      int[][] climb, int[] attic, java.util.Set<Integer> hearth, int breast, boolean rich, boolean poor, Material partition, int bay, int x0, int z0,
      List<ChunkWork.Block> out, int balcony, WindowAt win, List<ChunkWork.Thing> things, int backIn, int fit) {
      if (doorI < 0) {
         return;
      }

      int w = in.length - 2;
      int l = in[0].length - 2;
      boolean[][] inner = inner(in);
      int di = doorI - (doorFacing == 1 ? 1 : doorFacing == 3 ? -1 : 0);
      int dj = doorJ - (doorFacing == 2 ? 1 : doorFacing == 0 ? -1 : 0);
      // Kept clear on every storey: the way up, the lane beside it on the room's side (the way on and off, and from the
      // top of one flight round to the foot of the next) and the blocks before a flight's first step and after its
      // last (user, 2026-10-14: "the stairs in a building is sometimes blocked by beds currently so space them out").
      java.util.Set<Integer> clear = new java.util.HashSet<>();
      for (int t = 0; t < climb.length; t++) {
         clear.add(climb[t][0] * 64 + climb[t][1]);
         clear.add((climb[t][0] - climb[t][3]) * 64 + climb[t][1] - climb[t][4]);
      }

      if (climb.length == 4) {
         int[][] ways = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
         int r = climb[0][2];
         clear.add((climb[0][0] - ways[r][0]) * 64 + climb[0][1] - ways[r][1]);
         clear.add((climb[3][0] + ways[r][0]) * 64 + climb[3][1] + ways[r][1]);
      }

      int[][] dirs = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
      // The chimney's breast and the block before its cooker kept clear.
      clear.addAll(hearth);
      // Behind each of a shop's counters the block kept free on the ground storey: the shopkeeper serves from it.
      java.util.Set<Integer> serve = served(plot, in, w, l, doorI, doorJ, doorFacing, bay);

      // The block behind a balcony's door (T-15), on every storey; the one inside the back door (B-1).
      if (balcony >= 0) {
         clear.add(balcony);
      }

      if (backIn >= 0) {
         clear.add(backIn);
      }

      // The attic's ladder, the block one steps off it onto and its post kept clear too.
      if (attic != null) {
         int[] off = dirs[(attic[2] + 2) % 4];
         clear.add(attic[0] * 64 + attic[1]);
         clear.add((attic[0] - off[0]) * 64 + attic[1] - off[1]);
         if (attic[3] >= 0) {
            clear.add(attic[3] * 64 + attic[4]);
         }
      }

      // The rooms (see rooms): their walls' blocks are walls to the furniture; inside them, `inner` is the rooms' floor.
      Rooms rooms = rooms(plot.use(), inner, clear, di, dj);
      for (int[] d : rooms.doorways()) {
         clear.add(d[0] * 64 + d[1]);
         clear.add((d[0] - d[3]) * 64 + d[1] - d[4]);
         clear.add((d[0] + d[3]) * 64 + d[1] + d[4]);
      }

      boolean[][] floor = new boolean[w + 2][l + 2];
      for (int i = 1; i <= w; i++) {
         for (int j = 1; j <= l; j++) {
            floor[i][j] = inner[i][j] && rooms.of()[i][j] >= 0;
         }
      }

      // (The chimney's breast is a wall to the furniture: things may stand with their backs to it, never face it.)
      if (breast >= 0) {
         floor[breast / 64][breast % 64] = false;
      }

      inner = floor;
      int h = lot(plot);
      // (A village smithy ChatGPT's builder cannot fit is ours: the toolsmith's smithing table, anvil, grindstone and chest.)
      int station = "shop".equals(plot.use()) ? SHOP_STATIONS[h % SHOPS.length] : fisher(plot) ? FISHER_STATION
         : "workshop".equals(plot.use()) ? WORKSHOP_STATIONS[h % WORKSHOPS.length] : "smithy".equals(plot.use()) ? WORKSHOP_STATIONS[2] : -1;
      int[] kit = "shop".equals(plot.use()) ? SHOP_KITS[h % SHOPS.length] : fisher(plot) ? FISHER_KIT
         : "workshop".equals(plot.use()) ? WORKSHOP_KITS[h % WORKSHOPS.length] : "smithy".equals(plot.use()) ? WORKSHOP_KITS[2] : new int[0];
      int kitAt = 0;
      int colour = rich ? 14 : poor ? 12 : 0; // (red, brown and white beds)
      for (int s = 0; s < storeys; s++) {
         int fl = base + s * STOREY;
         // The way up from this storey.
         if (s < storeys - 1) {
            for (int t = 0; t < climb.length; t++) {
               int x = minX + climb[t][0] - 1;
               int z = minZ + climb[t][1] - 1;
               if (x < x0 || x > x0 + 15 || z < z0 || z > z0 + 15) {
                  continue;
               }

               if (climb.length == 4) {
                  out.add(new ChunkWork.Block(x, fl + 1 + t, z, Material.STAIR_WOOD, Material.Shape.STAIRS, climb[t][2]));
               } else {
                  for (int k = fl + 1; k <= fl + STOREY; k++) {
                     out.add(new ChunkWork.Block(x, k, z, Material.LADDER, Material.Shape.FULL, climb[t][2]));
                  }
               }
            }
         }

         // On the top storey the ladder up into the attic (and its post).
         if (attic != null && s == storeys - 1) {
            for (int k = fl + 1; k <= fl + STOREY; k++) {
               put(out, x0, z0, minX + attic[0] - 1, k, minZ + attic[1] - 1, Material.LADDER, attic[2]);
               if (attic[3] >= 0) {
                  put(out, x0, z0, minX + attic[3] - 1, k, minZ + attic[4] - 1, Material.HOUSE_POST, -1);
               }
            }
         }

         // The rooms' walls, each with a door.
         for (int i = 1; i <= w; i++) {
            for (int j = 1; j <= l; j++) {
               if (rooms.of()[i][j] != -1) {
                  continue;
               }

               int[] doorway = null;
               for (int[] d : rooms.doorways()) {
                  doorway = d[0] == i && d[1] == j ? d : doorway;
               }

               for (int k = fl + 1; k < fl + STOREY; k++) {
                  if (doorway != null && k <= fl + 2) {
                     put(out, x0, z0, minX + i - 1, k, minZ + j - 1, k == fl + 1 ? Material.DOOR_LOWER : Material.DOOR_UPPER, doorway[2]);
                  } else {
                     put(out, x0, z0, minX + i - 1, k, minZ + j - 1, partition, -1);
                  }
               }
            }
         }

         // The places along the walls, the farthest from the door first.
         List<int[]> places = new java.util.ArrayList<>();
         for (int i = 1; i <= w; i++) {
            for (int j = 1; j <= l; j++) {
               if (!inner[i][j] || clear.contains(i * 64 + j) || s == 0 && (Math.max(Math.abs(i - di), Math.abs(j - dj)) <= 1 || serve.contains(i * 64 + j))) {
                  continue;
               }

               for (int n = 0; n < 4; n++) {
                  if (!inner[i + dirs[n][0]][j + dirs[n][1]]) {
                     places.add(new int[]{i, j, n});
                     break;
                  }
               }
            }
         }

         int fdi = di;
         int fdj = dj;
         places.sort((a, b) -> Double.compare(Fast.hypot(b[0] - fdi, b[1] - fdj), Fast.hypot(a[0] - fdi, a[1] - fdj)));
         java.util.Set<Integer> used = new java.util.HashSet<>();
         // The block in front of each thing kept free, so each is reached from the room (user, 2026-10-14: "the
         // worstations and chests etc should be reachable easily ... sometimes theres a table or cahin infront of it").
         java.util.Set<Integer> keep = new java.util.HashSet<>();
         java.util.Set<Integer> steps = new java.util.HashSet<>();
         for (int[] c : climb) {
            steps.add(c[0] * 64 + c[1]);
         }

         // (On the top storey the attic's ladder and its post stand in the way too.)
         if (attic != null && s == storeys - 1) {
            steps.add(attic[0] * 64 + attic[1]);
            if (attic[3] >= 0) {
               steps.add(attic[3] * 64 + attic[4]);
            }
         }

         // Room by room (one room: the storey's brief), the biggest first.
         for (int r = 0; r < rooms.count(); r++) {
         int room = rooms.order()[r];
         // (A storey of one room takes its building's kind too: a warehouse's floor, a farmhouse's or a fisherman's room.)
         int kind = rooms.count() > 1 ? roomType(plot.use(), fit, rich, s, storeys, r) : fit == FIT_WAREHOUSE ? WAREHOUSE
            : fit == FIT_FARM && s == 0 ? FARM : fit == FIT_FISHER && s == 0 ? FISH : -1;
         int[] items = rooms.count() == 1 ? brief(plot.use(), fit, s, storeys) : roomBrief(kind, poor);
         // (For the small touches below: the beds' heads, the tables, the chests and barrels a candle or a pot may stand on.)
         List<int[]> beds = new java.util.ArrayList<>();
         List<int[]> tables = new java.util.ArrayList<>();
         // (The pieces two high: a study's bookshelves, a warehouse's stacks; nothing hangs on the wall over them.)
         List<int[]> tall = new java.util.ArrayList<>();
         java.util.Set<Integer> lids = new java.util.HashSet<>();
         for (int item : items) {
            if (item == KIT && kitAt >= kit.length) {
               continue;
            }

            for (int[] p : places) {
               int i = p[0];
               int j = p[1];
               int n = p[2];
               if (rooms.of()[i][j] != room) {
                  continue;
               }

               int into = (n + 2) % 4;
               int bi = i - dirs[n][0];
               int bj = j - dirs[n][1];
               boolean pair = item == BED || item == TABLE;
               // A thing's front: for one block the block before it; for a bed or a table the block before its foot or
               // chair. It must be free floor, and nothing may stand on another's front.
               int fi = pair ? bi - dirs[n][0] : bi;
               int fj = pair ? bj - dirs[n][1] : bj;
               boolean frontFree = fi >= 1 && fj >= 1 && fi <= w && fj <= l && inner[fi][fj] && !used.contains(fi * 64 + fj) && !steps.contains(fi * 64 + fj);
               if (used.contains(i * 64 + j) || keep.contains(i * 64 + j) || !frontFree
                  || pair && (!inner[bi][bj] || used.contains(bi * 64 + bj) || keep.contains(bi * 64 + bj) || clear.contains(bi * 64 + bj)
                     || s == 0 && (Math.max(Math.abs(bi - di), Math.abs(bj - dj)) <= 1 || serve.contains(bi * 64 + bj)))) {
                  continue;
               }

               used.add(i * 64 + j);
               keep.add(fi * 64 + fj);
               if (pair) {
                  used.add(bi * 64 + bj);
               }

               int x = minX + i - 1;
               int z = minZ + j - 1;
               int bx = minX + bi - 1;
               int bz = minZ + bj - 1;
               switch (item) {
                  case BED -> {
                     put(out, x0, z0, x, fl + 1, z, Material.BED_HEAD, n | colour << 2);
                     put(out, x0, z0, bx, fl + 1, bz, Material.BED_FOOT, n | colour << 2);
                     beds.add(new int[]{i, j, n});
                  }
                  case TABLE -> {
                     tables.add(new int[]{i, j});
                     put(out, x0, z0, x, fl + 1, z, Material.TABLE, -1);
                     put(out, x0, z0, x, fl + 2, z, Material.TABLE_TOP, -1);
                     // The chair, its back to the room.
                     if (bx >= x0 && bx <= x0 + 15 && bz >= z0 && bz <= z0 + 15) {
                        out.add(new ChunkWork.Block(bx, fl + 1, bz, Material.STAIR_WOOD, Material.Shape.STAIRS, into));
                     }
                  }
                  case CHEST -> {
                     put(out, x0, z0, x, fl + 1, z, Material.CHEST, into);
                     lids.add(i * 64 + j);
                  }
                  case KIT -> {
                     int piece = kit[kitAt++];
                     if (piece >= 200) {
                        put(out, x0, z0, x, fl + 1, z, piece == 200 ? Material.BARREL : piece == 201 ? Material.HAY : Material.CHEST, into);
                     } else if (piece >= 100) {
                        put(out, x0, z0, x, fl + 1, z, Material.WORKSTATION, Material.station(piece - 100, into));
                     } else {
                        put(out, x0, z0, x, fl + 1, z, KIT_MATERIALS[piece], piece == 8 ? (n % 2 == 0 ? 1 : 2) : into);
                     }
                  }
                  case FURNACE -> put(out, x0, z0, x, fl + 1, z, Material.FURNACE, into);
                  case BARREL -> {
                     put(out, x0, z0, x, fl + 1, z, Material.BARREL, -1);
                     lids.add(i * 64 + j);
                  }
                  case STATION -> put(out, x0, z0, x, fl + 1, z, station < 0 ? Material.CRAFTING_TABLE : Material.WORKSTATION,
                     station < 0 ? -1 : Material.station(station, into));
                  case BASIN -> put(out, x0, z0, x, fl + 1, z, Material.WORKSTATION, Material.station(7, into));
                  case PRIVY_SEAT -> put(out, x0, z0, x, fl + 1, z, Material.WORKSTATION, Material.station(4, into));
                  // The kits' pieces (docs/FURNISHING.md, the user's picks of 2026-10-18).
                  case SMOKER -> put(out, x0, z0, x, fl + 1, z, Material.WORKSTATION, Material.station(1, into));
                  case CAULDRON -> put(out, x0, z0, x, fl + 1, z, Material.WORKSTATION, Material.station(7, into));
                  case LECTERN -> put(out, x0, z0, x, fl + 1, z, Material.WORKSTATION, Material.station(8, into));
                  case COMPOSTER -> put(out, x0, z0, x, fl + 1, z, Material.WORKSTATION, Material.station(4, into));
                  case LOOM -> put(out, x0, z0, x, fl + 1, z, Material.WORKSTATION, Material.station(10, into));
                  case HAY_BALE -> put(out, x0, z0, x, fl + 1, z, Material.HAY, -1);
                  case BOOKSHELF -> {
                     put(out, x0, z0, x, fl + 1, z, Material.BOOKSHELF, -1);
                     put(out, x0, z0, x, fl + 2, z, Material.BOOKSHELF, -1);
                     tall.add(new int[]{i, j});
                  }
                  // (A bench against the wall, its back to it.)
                  case BENCH -> {
                     if (x >= x0 && x <= x0 + 15 && z >= z0 && z <= z0 + 15) {
                        out.add(new ChunkWork.Block(x, fl + 1, z, Material.STAIR_WOOD, Material.Shape.STAIRS, n));
                     }
                  }
                  default -> put(out, x0, z0, x, fl + 1, z, Material.CRAFTING_TABLE, -1);
               }

               // A warehouse's goods stacked two high (FK-1).
               if (kind == WAREHOUSE && (item == BARREL || item == CHEST || item == HAY_BALE)) {
                  put(out, x0, z0, x, fl + 2, z, item == HAY_BALE ? Material.HAY : Material.BARREL, -1);
                  tall.add(new int[]{i, j});
               }

               // A rich bed's canopy (FK-11): a cloth tester hung over it from the ceiling.
               if (item == BED && rich && kind == BEDROOM) {
                  put(out, x0, z0, x, fl + 3, z, Material.WOOL_BOLT, -1);
                  put(out, x0, z0, bx, fl + 3, bz, Material.WOOL_BOLT, -1);
               }

               break;
            }
         }

         // A hall's and a dining room's long table down the room's middle, chairs both sides (FK-2, FK-8).
         if (kind == HALL || kind == DINING) {
            longTable(inner, rooms, room, s, di, dj, used, keep, clear, steps, tables, minX, minZ, fl, x0, z0, out);
         }

         // Tools on the farm room's wall, rods on the fisherman's (FK-4, FK-5): hung where the paintings may hang.
         int[] tools = kind == FARM ? new int[]{Showcase.item(Showcase.HOE, Showcase.IRON), Showcase.item(Showcase.SHOVEL, Showcase.CHAIN)}
            : kind == FISH ? new int[]{Showcase.item(Showcase.FISHING_ROD, 0), Showcase.item(Showcase.FISHING_ROD, 0)} : null;
         decorate(plot, inner, rooms, room, s, fl, minX, minZ, di, dj, places, used, keep, clear, steps, serve, beds, tables, tall,
            lids, items, rich, poor, h, win, tools, x0, z0, out, things);

         // The light: hung from the ceiling, over the room's free block nearest its middle.
         double ci = 0.0;
         double cj = 0.0;
         int cells = 0;
         for (int i = 1; i <= w; i++) {
            for (int j = 1; j <= l; j++) {
               if (inner[i][j] && rooms.of()[i][j] == room) {
                  ci += i;
                  cj += j;
                  cells++;
               }
            }
         }

         ci /= Math.max(1, cells);
         cj /= Math.max(1, cells);
         int li = -1;
         int lj = -1;
         double near = Double.MAX_VALUE;
         for (int i = 1; i <= w; i++) {
            for (int j = 1; j <= l; j++) {
               double d = Fast.hypot(i - ci, j - cj);
               if (inner[i][j] && rooms.of()[i][j] == room && !clear.contains(i * 64 + j) && !used.contains(i * 64 + j) && d < near) {
                  near = d;
                  li = i;
                  lj = j;
               }
            }
         }

         if (li >= 0) {
            put(out, x0, z0, minX + li - 1, fl + STOREY - 1, minZ + lj - 1, Material.LANTERN_HANGING, -1);
         }

         // Dust in a storeroom and a warehouse (0y.38): cobwebs under the ceiling in its corners, dust on its floor; only
         // where nothing stands on the floor nor hangs under the ceiling, off the stairs and the doorways.
         // (Nor on the block behind a shop's counter, where the shopkeeper stands: ShopFrontTest.)
         if (kind == STORE || kind == WAREHOUSE) {
            java.util.Set<Long> taken = new java.util.HashSet<>();
            for (ChunkWork.Block k : out) {
               if (k.y() == fl + 1 || k.y() == fl + 2 || k.y() == fl + STOREY - 1) {
                  taken.add(((long)k.x() << 32) ^ (k.z() & 0xffffffffL));
               }
            }

            boolean[][] mine = new boolean[w + 2][l + 2];
            List<int[]> free = new java.util.ArrayList<>();
            for (int i = 1; i <= w; i++) {
               for (int j = 1; j <= l; j++) {
                  mine[i][j] = inner[i][j] && rooms.of()[i][j] == room;
                  long at = ((long)(minX + i - 1) << 32) ^ ((minZ + j - 1) & 0xffffffffL);
                  if (mine[i][j] && !used.contains(i * 64 + j) && !clear.contains(i * 64 + j) && !steps.contains(i * 64 + j) && !taken.contains(at)
                     && Math.max(Math.abs(i - di), Math.abs(j - dj)) > (s == 0 ? 1 : -1) && !(s == 0 && serve.contains(i * 64 + j))) {
                     free.add(new int[]{i, j});
                  }
               }
            }

            dust(mine, free, minX, minZ, fl + STOREY - 1, fl + 1, poor ? Integer.MAX_VALUE : kind == WAREHOUSE ? 2 : 1, x0, z0, out);
         }
         }
      }

      // A cellar under a rich house (FK-9).
      if (rich) {
         cellar(in, minX, minZ, base, di, dj, doorFacing, x0, z0, out);
      }
   }

   /** A cellar's depth (blocks of room under the floor). */
   static final int CELLAR = 3;

   /**
    * A cellar under the house (FK-9, the user's pick of 2026-10-18; the merchant's house's undercroft): its inside dug
    * CELLAR deep, stone walls under the house's walls and a stone floor, barrels along its walls, a lantern; the way down
    * a ladder against the front wall beside the door, under a trapdoor in the floor.
    */
   private static void cellar(boolean[][] in, int minX, int minZ, int base, int di, int dj, int doorFacing, int x0, int z0, List<ChunkWork.Block> out) {
      boolean[][] room = inner(in);
      int w = in.length - 2;
      int l = in[0].length - 2;
      // The way down: the block beside the door's inside, along the front wall.
      int[][] ways = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
      int ox = ways[doorFacing][0];
      int oz = ways[doorFacing][1];
      int li = -1;
      int lj = -1;
      for (int side : new int[]{1, -1}) {
         int i = di - oz * side;
         int j = dj + ox * side;
         if (li < 0 && i >= 1 && j >= 1 && i <= w && j <= l && room[i][j] && !room[i + ox][j + oz]) {
            li = i;
            lj = j;
         }
      }

      if (li < 0) {
         return;
      }

      int ci = 0;
      int cj = 0;
      int cells = 0;
      for (int i = 1; i <= w; i++) {
         for (int j = 1; j <= l; j++) {
            int x = minX + i - 1;
            int z = minZ + j - 1;
            if (!in[i][j]) {
               continue;
            }

            put(out, x0, z0, x, base - CELLAR - 1, z, Material.WALL, -1);
            for (int k = base - CELLAR; k < base; k++) {
               put(out, x0, z0, x, k, z, room[i][j] ? Material.AIR : Material.WALL, -1);
            }

            if (room[i][j]) {
               ci += i;
               cj += j;
               cells++;
               // Barrels along its walls, every other block, clear of the ladder.
               boolean byWall = !room[i + 1][j] || !room[i - 1][j] || !room[i][j + 1] || !room[i][j - 1];
               if (byWall && Math.abs(i - li) + Math.abs(j - lj) > 1 && Math.floorMod(i + j, 2) == 0) {
                  put(out, x0, z0, x, base - CELLAR, z, Material.BARREL, -1);
               }
            }
         }
      }

      int into = (doorFacing + 2) % 4;
      for (int k = base - CELLAR; k < base; k++) {
         put(out, x0, z0, minX + li - 1, k, minZ + lj - 1, Material.LADDER, into);
      }

      put(out, x0, z0, minX + li - 1, base, minZ + lj - 1, Material.TRAPDOOR, into);
      // (No rug over the hatch: the rooms were furnished first, a rug round a table can reach it.)
      int hx = minX + li - 1;
      int hz = minZ + lj - 1;
      out.removeIf(b -> b.material() == Material.CARPET && b.x() == hx && b.z() == hz && b.y() == base + 1);
      if (cells > 0) {
         int mi = Math.round(ci / (float)cells);
         int mj = Math.round(cj / (float)cells);
         put(out, x0, z0, minX + mi - 1, base - 1, minZ + mj - 1, Material.LANTERN_HANGING, -1);
         // Dust (0y.38): cobwebs in two of its corners under the ceiling, dust between the barrels; clear of the ladder
         // and of the lantern.
         List<int[]> free = new java.util.ArrayList<>();
         for (int i = 1; i <= w; i++) {
            for (int j = 1; j <= l; j++) {
               boolean barrel = !room[i + 1][j] || !room[i - 1][j] || !room[i][j + 1] || !room[i][j - 1];
               if (room[i][j] && !(barrel && Math.floorMod(i + j, 2) == 0) && Math.abs(i - li) + Math.abs(j - lj) > 0 && !(i == mi && j == mj)) {
                  free.add(new int[]{i, j});
               }
            }
         }

         dust(room, free, minX, minZ, base - 1, base - CELLAR, 2, x0, z0, out);
      }
   }

   /**
    * The attic's stores (FK-10): chests, bales of wool and hay and a barrel on its floor (`floor`) under the ridge, the blocks
    * nearest the house's middle, clear of the ladder up and its post and of the attic's lanterns (`lights`); `room` the
    * attic's blocks with headroom.
    */
   private static void atticStores(boolean[][] room, int[] attic, List<int[]> lights, int minX, int minZ, int floor, boolean poor, int x0, int z0,
      List<ChunkWork.Block> out) {
      double ci = 0.0;
      double cj = 0.0;
      int cells = 0;
      for (int i = 0; i < room.length; i++) {
         for (int j = 0; j < room[0].length; j++) {
            if (room[i][j]) {
               ci += i;
               cj += j;
               cells++;
            }
         }
      }

      if (cells == 0) {
         return;
      }

      double mi = ci / cells;
      double mj = cj / cells;
      List<int[]> order = new java.util.ArrayList<>();
      for (int i = 0; i < room.length; i++) {
         for (int j = 0; j < room[0].length; j++) {
            boolean byLadder = Math.abs(i - attic[0]) <= 1 && Math.abs(j - attic[1]) <= 1 || attic[3] >= 0 && i == attic[3] && j == attic[4];
            boolean lit = false;
            for (int[] c : lights) {
               lit |= c[0] == i && c[1] == j;
            }

            if (room[i][j] && !byLadder && !lit) {
               order.add(new int[]{i, j});
            }
         }
      }

      order.sort(java.util.Comparator.comparingDouble(c -> Fast.hypot(c[0] - mi, c[1] - mj)));
      if (order.isEmpty()) {
         return;
      }

      // The chest first, facing the free block nearest the middle (under the ridge's height), which stays clear.
      int[][] ways = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
      int[] chest = order.get(0);
      int facing = -1;
      double best = Double.MAX_VALUE;
      for (int d = 0; d < 4; d++) {
         int fi = chest[0] + ways[d][0];
         int fj = chest[1] + ways[d][1];
         boolean free = false;
         for (int[] c : order) {
            free |= c[0] == fi && c[1] == fj;
         }

         double far = Fast.hypot(fi - mi, fj - mj);
         if (free && far < best) {
            best = far;
            facing = d;
         }
      }

      int fi = facing < 0 ? -1 : chest[0] + ways[facing][0];
      int fj = facing < 0 ? -1 : chest[1] + ways[facing][1];
      put(out, x0, z0, minX + chest[0] - 1, floor + 1, minZ + chest[1] - 1, facing < 0 ? Material.BARREL : Material.CHEST, facing);
      // (Hay bales among them since 2026-10-31: the user's 0w.10, "hay bales in the attics too".)
      Material[] goods = {Material.WOOL_BOLT, Material.HAY, Material.BARREL, Material.HAY};
      java.util.Set<Integer> used = new java.util.HashSet<>();
      used.add(chest[0] * 64 + chest[1]);
      used.add(fi * 64 + fj);
      int k = 0;
      for (int[] c : order.subList(1, order.size())) {
         if (k < goods.length && !(c[0] == fi && c[1] == fj)) {
            put(out, x0, z0, minX + c[0] - 1, floor + 1, minZ + c[1] - 1, goods[k++], -1);
            used.add(c[0] * 64 + c[1]);
         }
      }

      // Dust (0y.38): cobwebs in the attic's corners (two, every one in a poor house's), dust on its floor.
      List<int[]> free = new java.util.ArrayList<>();
      for (int[] c : order) {
         if (!used.contains(c[0] * 64 + c[1])) {
            free.add(c);
         }
      }

      dust(room, free, minX, minZ, floor + 1, floor + 1, poor ? Integer.MAX_VALUE : 2, x0, z0, out);
   }

   /** Dust's colours (dyes' numbers): light grey (no rug is: DecorTest tells dust from rugs by it). */
   static final int[] DUST = {8};
   /** About one in this many free floor blocks of a dusty room has dust (a carpet of DUST). */
   static final int DUST_ONE_IN = 5;

   /**
    * A room rarely cleaned made dusty (0y.38, the user's pick of 2026-11-02: "Cellars, attics, stores"): cobwebs at
    * `webY` in at most `webs` of its corners (blocks of `room` with two sides walled), dust on the floor (`floorY`, the
    * carpets' height) of about one in DUST_ONE_IN of the others; only on `free` blocks (nothing else there).
    */
   private static void dust(boolean[][] room, List<int[]> free, int minX, int minZ, int webY, int floorY, int webs, int x0, int z0, List<ChunkWork.Block> out) {
      List<int[]> corners = new java.util.ArrayList<>();
      for (int[] c : free) {
         int walled = 0;
         for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
            int i = c[0] + d[0];
            int j = c[1] + d[1];
            walled += i < 0 || j < 0 || i >= room.length || j >= room[0].length || !room[i][j] ? 1 : 0;
         }

         if (walled >= 2) {
            corners.add(c);
         }
      }

      // (The same corners on every chunk's pass: ordered by a fixed roll of their block.)
      corners.sort(java.util.Comparator.comparingInt(c -> roll(minX + c[0] - 1, webY, minZ + c[1] - 1)));
      java.util.Set<Integer> webbed = new java.util.HashSet<>();
      for (int[] c : corners.subList(0, Math.min(webs, corners.size()))) {
         put(out, x0, z0, minX + c[0] - 1, webY, minZ + c[1] - 1, Material.COBWEB, -1);
         webbed.add(c[0] * 64 + c[1]);
      }

      for (int[] c : free) {
         int r = roll(minX + c[0] - 1, floorY, minZ + c[1] - 1);
         if (!(webY == floorY && webbed.contains(c[0] * 64 + c[1])) && r % DUST_ONE_IN == 0) {
            put(out, x0, z0, minX + c[0] - 1, floorY, minZ + c[1] - 1, Material.CARPET, DUST[(r / DUST_ONE_IN) % DUST.length]);
         }
      }
   }

   /** A fixed roll (0 to 99) of a block, the same on every chunk's pass. */
   private static int roll(int x, int y, int z) {
      return Math.floorMod((int)((x * 734287L ^ y * 912367L ^ z * 438289L) >>> 3), 100);
   }

   /** Furniture of a privy and wash room: a basin (a cauldron of water) and a seat (a composter). */
   private static final int BASIN = 7;
   /** Rugs' colours (dyes' numbers): red, blue, green and brown; poor houses brown and grey; rich ones red, purple and blue. */
   private static final int[] RUGS = {14, 11, 13, 12};
   private static final int[] RUGS_POOR = {12, 7};
   private static final int[] RUGS_RICH = {14, 10, 11};
   /** The trades whose trade room has hunters' trophies on its walls (D-4): the ranger (a shop) and the tannery (a workshop: 0k.19's hunter). */
   private static final int RANGER = 9;
   private static final int TANNERY = 5;
   /** At most this many frames and trophies on a trade room's walls. */
   static final int FRAMES = 5;
   static final int TROPHIES = 2;

   /**
    * A room's decorations, once its furniture stands (M5, the user's picks of 2026-10-15; docs/DECOR.md):
    * <ul>
    * <li>D-5, the small touches: a rug round each table; a candle on a chest or barrel beside each bed's head, a barrel
    * stood there if neither is (the tables stay a fence and a pressure plate: "Keep tables, candle elsewhere"); a flower
    * pot under a window, on a chest or barrel there, else on the floor.</li>
    * <li>D-1: a painting in the living room (the room with a table; in every room of rich houses; not in trade rooms
    * nor warehouses) on a blank stretch of wall at eye level, the farthest from the door; any vanilla painting that fits
    * the wall there ("Any that fits the wall": the mod picks).</li>
    * <li>D-2: the goods of the armour, weapon and tool trades in item frames along the trade room's walls, their tiers
    * by the ward ("Mixed tiers"), and an armour stand in the armour shop and the armourer's.</li>
    * <li>D-4: the hunters' trophies, heads on the ranger's and the tannery's walls (the bookseller's lectern and
    * shelves and the apothecary's brewing stand and cauldron are in their kits already).</li>
    * </ul>
    */
   private static void decorate(CityPlan.Plot plot, boolean[][] inner, Rooms rooms, int room, int s, int fl, int minX, int minZ, int di, int dj,
      List<int[]> places, java.util.Set<Integer> used, java.util.Set<Integer> keep, java.util.Set<Integer> clear, java.util.Set<Integer> steps,
      java.util.Set<Integer> serve, List<int[]> beds, List<int[]> tables, List<int[]> tall, java.util.Set<Integer> lids, int[] items, boolean rich,
      boolean poor, int h, WindowAt win, int[] tools, int x0, int z0, List<ChunkWork.Block> out, List<ChunkWork.Thing> things) {
      int w = inner.length - 2;
      int l = inner[0].length - 2;
      int[][] dirs = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
      int eye = s * STOREY + 2;
      // (The blocks with something at eye level: the tables' tops, the candles and pots on chests and barrels, the frames.)
      java.util.Set<Integer> high = new java.util.HashSet<>();
      for (int[] t : tables) {
         high.add(t[0] * 64 + t[1]);
      }

      for (int[] t : tall) {
         high.add(t[0] * 64 + t[1]);
      }

      // The rug: the free floor round each table, its chair aside, off the ways kept clear (before a cooker, a flight, a door).
      int[] rugs = poor ? RUGS_POOR : rich ? RUGS_RICH : RUGS;
      int rugColour = rugs[Math.floorMod(h + s * 3 + room, rugs.length)];
      java.util.Set<Integer> rug = new java.util.HashSet<>();
      for (int[] t : tables) {
         for (int a = -1; a <= 1; a++) {
            for (int b = -1; b <= 1; b++) {
               int ri = t[0] + a;
               int rj = t[1] + b;
               int cell = ri * 64 + rj;
               if (ri >= 1 && rj >= 1 && ri <= w && rj <= l && inner[ri][rj] && rooms.of()[ri][rj] == room && !used.contains(cell) && !steps.contains(cell)
                  && !clear.contains(cell) && rug.add(cell)) {
                  put(out, x0, z0, minX + ri - 1, fl + 1, minZ + rj - 1, Material.CARPET, rugColour);
               }
            }
         }
      }

      // (A free block of this room's floor: nothing on it or before it, off the ways, the rug and the street door.)
      java.util.function.IntPredicate free = cell -> {
         int i = cell / 64;
         int j = cell % 64;
         return i >= 1 && j >= 1 && i <= w && j <= l && inner[i][j] && rooms.of()[i][j] == room && !used.contains(cell) && !keep.contains(cell)
            && !clear.contains(cell) && !steps.contains(cell) && !serve.contains(cell) && !rug.contains(cell)
            && !(s == 0 && Math.max(Math.abs(i - di), Math.abs(j - dj)) <= 1);
      };
      // The candles: on a chest or barrel beside the bed's head, else on a barrel stood there against the same wall.
      for (int[] bd : beds) {
         int n = bd[2];
         int lit = -1;
         for (int side = 1; side <= 3 && lit < 0; side += 2) {
            int cell = (bd[0] + dirs[(n + side) % 4][0]) * 64 + bd[1] + dirs[(n + side) % 4][1];
            lit = lids.contains(cell) && !high.contains(cell) ? cell : -1;
         }

         for (int side = 1; side <= 3 && lit < 0; side += 2) {
            int si = bd[0] + dirs[(n + side) % 4][0];
            int sj = bd[1] + dirs[(n + side) % 4][1];
            int cell = si * 64 + sj;
            if (free.test(cell) && !inner[si + dirs[n][0]][sj + dirs[n][1]]) {
               put(out, x0, z0, minX + si - 1, fl + 1, minZ + sj - 1, Material.BARREL, -1);
               used.add(cell);
               lids.add(cell);
               lit = cell;
            }
         }

         if (lit >= 0) {
            high.add(lit);
            put(out, x0, z0, minX + lit / 64 - 1, fl + 2, minZ + lit % 64 - 1, Material.CANDLE, 1 + Math.floorMod(lit * 7 + s, 3));
         }
      }

      // The flower pot under a window.
      for (int[] p : places) {
         int i = p[0];
         int j = p[1];
         int cell = i * 64 + j;
         if (rooms.of()[i][j] != room || !win.at(i + dirs[p[2]][0], j + dirs[p[2]][1], eye)) {
            continue;
         }

         if (lids.contains(cell) && !high.contains(cell)) {
            high.add(cell);
            put(out, x0, z0, minX + i - 1, fl + 2, minZ + j - 1, Material.FLOWER_POT, -1);
            break;
         }

         if (free.test(cell)) {
            used.add(cell);
            put(out, x0, z0, minX + i - 1, fl + 1, minZ + j - 1, Material.FLOWER_POT, -1);
            break;
         }
      }

      boolean trade = has(items, STATION) || has(items, KIT);
      boolean shop = "shop".equals(plot.use());
      // (A fisherman's trade: FISHER_TRADE, his rods in the frames.)
      int tradeNo = shop ? h % SHOPS.length : fisher(plot) ? FISHER_TRADE : "workshop".equals(plot.use()) ? h % WORKSHOPS.length : -1;
      // The wall blocks at eye level a frame, a head or a painting may hang on, the farthest from the door first.
      List<int[]> walls = new java.util.ArrayList<>();
      for (int[] p : places) {
         int cell = p[0] * 64 + p[1];
         if (rooms.of()[p[0]][p[1]] == room && !high.contains(cell) && !steps.contains(cell) && !clear.contains(cell)
            && !win.at(p[0] + dirs[p[2]][0], p[1] + dirs[p[2]][1], eye) && !win.at(p[0] + dirs[p[2]][0], p[1] + dirs[p[2]][1], eye + 1)) {
            walls.add(p);
         }
      }

      // The painting.
      boolean painted = (rich || has(items, TABLE)) && !trade && !"warehouse".equals(plot.use()) && !walls.isEmpty();
      if (painted) {
         int[] p = walls.get(0);
         thing(things, x0, z0, ChunkWork.Thing.PAINTING, minX + p[0] - 1, fl + 2, minZ + p[1] - 1, (p[2] + 2) % 4, Math.floorMod(h * 31 + s * 7 + room, 1024));
      }

      // A farm room's tools, a fisherman's rods (FK-4, FK-5), beside the painting.
      for (int g = 0; tools != null && g < tools.length && g + (painted ? 1 : 0) < walls.size(); g++) {
         int[] p = walls.get(g + (painted ? 1 : 0));
         thing(things, x0, z0, ChunkWork.Thing.FRAME, minX + p[0] - 1, fl + 2, minZ + p[1] - 1, (p[2] + 2) % 4, tools[g]);
      }

      // A barracks' arms (the pillagers' camps and strongholds: 0w.58, the user's picks BK-1 and BK-2, "barracks of all
      // types"): weapons and shields in frames round the walls, and armour stands, leather or chainmail.
      if ("barracks".equals(plot.use())) {
         for (int g = 0; g < Math.min(PILLAGER_ARMS.length, walls.size()); g++) {
            int[] p = walls.get(g);
            thing(things, x0, z0, ChunkWork.Thing.FRAME, minX + p[0] - 1, fl + 2, minZ + p[1] - 1, (p[2] + 2) % 4, Showcase.item(PILLAGER_ARMS[g], Showcase.IRON));
         }

         int stood = 0;
         for (int g = PILLAGER_ARMS.length; g < walls.size() && stood < PILLAGER_STANDS; g++) {
            int[] p = walls.get(g);
            if (free.test(p[0] * 64 + p[1])) {
               used.add(p[0] * 64 + p[1]);
               stood++;
               int x = minX + p[0] - 1;
               int z = minZ + p[1] - 1;
               int roll = Math.floorMod((int)((x * 438289L ^ z * 734287L) >>> 3), 100);
               thing(things, x0, z0, ChunkWork.Thing.STAND, x, fl + 1, z, (p[2] + 2) % 4, Showcase.item(Showcase.ARMOUR, Showcase.tier(false, true, roll)));
            }
         }
      }

      if (!trade || s != 0 || tradeNo < 0) {
         return;
      }

      // The trade's goods in frames, and the armourers' stand.
      if (tradeNo < Showcase.TRADE_GOODS.length || tradeNo == FISHER_TRADE) {
         int[] goods = tradeNo == FISHER_TRADE ? new int[]{Showcase.FISHING_ROD, Showcase.FISHING_ROD} : Showcase.TRADE_GOODS[tradeNo];
         for (int g = 0; g < Math.min(FRAMES, Math.min(goods.length, walls.size())); g++) {
            int x = minX + walls.get(g)[0] - 1;
            int z = minZ + walls.get(g)[1] - 1;
            int roll = Math.floorMod((int)((x * 734287L ^ z * 912367L) >>> 3), 100);
            thing(things, x0, z0, ChunkWork.Thing.FRAME, x, fl + 2, z, (walls.get(g)[2] + 2) % 4, Showcase.item(goods[g], Showcase.tier(rich, poor, roll)));
         }

         for (int[] p : tradeNo == 0 ? places : List.<int[]>of()) {
            int cell = p[0] * 64 + p[1];
            if (free.test(cell)) {
               used.add(cell);
               int x = minX + p[0] - 1;
               int z = minZ + p[1] - 1;
               int roll = Math.floorMod((int)((x * 438289L ^ z * 734287L) >>> 3), 100);
               thing(things, x0, z0, ChunkWork.Thing.STAND, x, fl + 1, z, (p[2] + 2) % 4, Showcase.item(Showcase.ARMOUR, Showcase.tier(rich, poor, roll)));
               break;
            }
         }
      }

      // The hunters' trophies.
      if (shop ? tradeNo == RANGER : tradeNo == TANNERY) {
         for (int g = 0; g < Math.min(TROPHIES, walls.size()); g++) {
            int[] p = walls.get(g);
            put(out, x0, z0, minX + p[0] - 1, fl + 2, minZ + p[1] - 1, Material.WALL_HEAD, (p[2] + 2) % 4);
         }
      }
   }

   /** A barracks' arms on its walls, round the room (0w.58), and its armour stands. */
   private static final int[] PILLAGER_ARMS = {Showcase.CROSSBOW, Showcase.SHIELD, Showcase.AXE, Showcase.SHIELD, Showcase.SWORD, Showcase.SHIELD};
   private static final int PILLAGER_STANDS = 2;

   /** The fisherman's trade's number among the trades' goods (past theirs). */
   private static final int FISHER_TRADE = 1000;

   private static boolean has(int[] items, int item) {
      for (int k : items) {
         if (k == item) {
            return true;
         }
      }

      return false;
   }

   /** An entity (see ChunkWork.Thing), if it falls in the chunk. */
   private static void thing(List<ChunkWork.Thing> things, int x0, int z0, int kind, int x, int y, int z, int facing, int item) {
      if (things != null && x >= x0 && x <= x0 + 15 && z >= z0 && z <= z0 + 15) {
         things.add(new ChunkWork.Thing(kind, x, y, z, facing, item));
      }
   }

   /** The back door's outside and so many blocks beyond it are the lot's own level ground. */
   static final int BACK_ROOM = 3;

   /**
    * The back door (B-1): on the ground storey's back face (the one away from the street door), a block with wall either
    * side, not a post, its inside free floor (not by the way up, the attic's ladder or the chimney), its outside and the
    * BACK_ROOM blocks beyond the lot's own level ground (not the outside stairs'); the one nearest the face's middle.
    * {i, j, facing}, or null.
    */
   private static int[] backDoor(boolean[][] low, int w, int l, int minX, int minZ, int base, int doorFacing, int bay, int[][] climb, int[] attic,
      Chimney flue, java.util.Set<Long> flightCells, Around around) {
      int back = (doorFacing + 2) % 4;
      int[][] dirs = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
      int bx = dirs[back][0];
      int bz = dirs[back][1];
      int ai = bz != 0 ? 1 : 0;
      int aj = bx != 0 ? 1 : 0;
      boolean[][] inner = inner(low);
      List<int[]> found = new java.util.ArrayList<>();
      for (int i = 1; i <= w; i++) {
         for (int j = 1; j <= l; j++) {
            if (!low[i][j] || !edge(low, i, j) || corner(low, i, j) || outward(low, i, j) != back || !low[i + ai][j + aj] || !low[i - ai][j - aj]
               || !edge(low, i + ai, j + aj) || !edge(low, i - ai, j - aj) || Math.floorMod(ai == 1 ? i - 1 : j - 1, bay) == 0) {
               continue;
            }

            int ii = i - bx;
            int ij = j - bz;
            boolean ok = ii >= 1 && ij >= 1 && ii <= w && ij <= l && inner[ii][ij];
            for (int[] c : climb) {
               ok &= Math.abs(c[0] - ii) + Math.abs(c[1] - ij) > 1;
            }

            ok &= attic == null || Math.abs(attic[0] - ii) + Math.abs(attic[1] - ij) > 1;
            ok &= flue == null || Math.max(Math.abs(flue.bi() - i), Math.abs(flue.bj() - j)) > 1;
            int x = minX + i - 1;
            int z = minZ + j - 1;
            for (int s = 1; s <= BACK_ROOM && ok; s++) {
               int ox = x + bx * s;
               int oz = z + bz * s;
               ok = around.height(ox, oz) == base && !around.street(ox, oz) && !flightCells.contains(((long)ox << 32) ^ (oz & 0xffffffffL));
            }

            if (ok) {
               found.add(new int[]{i, j});
            }
         }
      }

      if (found.isEmpty()) {
         return null;
      }

      double mi = 0.0;
      double mj = 0.0;
      for (int[] c : found) {
         mi += c[0];
         mj += c[1];
      }

      mi /= found.size();
      mj /= found.size();
      int[] best = null;
      double near = Double.MAX_VALUE;
      for (int[] c : found) {
         double d = Fast.hypot(c[0] - mi, c[1] - mj);
         if (d < near - 1e-9) {
            near = d;
            best = c;
         }
      }

      return new int[]{best[0], best[1], back};
   }

   /** The next piece of the trade's kit (see SHOP_KITS). */
   private static final int KIT = 9;
   private static final int PRIVY_SEAT = 8;
   /** The kits' pieces (docs/FURNISHING.md). */
   private static final int SMOKER = 10;
   private static final int CAULDRON = 11;
   private static final int HAY_BALE = 12;
   private static final int LECTERN = 13;
   private static final int BOOKSHELF = 14;
   private static final int BENCH = 15;
   private static final int COMPOSTER = 16;
   private static final int LOOM = 17;
   /** The rooms' kinds. */
   private static final int LIVING = 0;
   private static final int KITCHEN = 1;
   private static final int STORE = 2;
   private static final int PRIVY = 3;
   private static final int BEDROOM = 4;
   private static final int TRADE = 5;
   private static final int WAREHOUSE = 6;
   private static final int HALL = 7;
   private static final int DINING = 8;
   private static final int STUDY = 9;
   private static final int FARM = 10;
   private static final int FISH = 11;
   /** The buildings' furnishing kinds (see fit). */
   static final int FIT_PLAIN = 0;
   static final int FIT_WAREHOUSE = 1;
   static final int FIT_FARM = 3;
   static final int FIT_FISHER = 4;

   /**
    * How a building is furnished (docs/FURNISHING.md, the user's picks of 2026-10-18): a warehouse's floor of goods (FK-1),
    * a house by the water (or of the docks ward) a fisherman's (FK-5), a village or hamlet house a farmhouse (FK-4); the
    * rest as before. (The nobles' mansion's hall and studies, FK-2, went with the old mansions on 2026-11-03: the mansion
    * is a template now.)
    */
   static int fit(CityPlan.Plot plot, boolean small, boolean waterside) {
      return "warehouse".equals(plot.use()) ? FIT_WAREHOUSE
         : "house".equals(plot.use()) && ("docks".equals(plot.ward()) || waterside) ? FIT_FISHER : "house".equals(plot.use()) && small ? FIT_FARM : FIT_PLAIN;
   }

   /**
    * A long table down the middle of a room (a hall's, a dining room's: FK-2, FK-8): along the room's longer way, a block in
    * from each end, on free floor clear of the ways through; chairs either side where the floor is free, facing it.
    */
   private static void longTable(boolean[][] inner, Rooms rooms, int room, int s, int di, int dj, java.util.Set<Integer> used, java.util.Set<Integer> keep,
      java.util.Set<Integer> clear, java.util.Set<Integer> steps, List<int[]> tables, int minX, int minZ, int fl, int x0, int z0, List<ChunkWork.Block> out) {
      int i0 = Integer.MAX_VALUE;
      int i1 = Integer.MIN_VALUE;
      int j0 = Integer.MAX_VALUE;
      int j1 = Integer.MIN_VALUE;
      for (int i = 0; i < inner.length; i++) {
         for (int j = 0; j < inner[0].length; j++) {
            if (inner[i][j] && rooms.of()[i][j] == room) {
               i0 = Math.min(i0, i);
               i1 = Math.max(i1, i);
               j0 = Math.min(j0, j);
               j1 = Math.max(j1, j);
            }
         }
      }

      if (i0 > i1 || Math.min(i1 - i0, j1 - j0) < 3) {
         return;
      }

      boolean alongI = i1 - i0 >= j1 - j0;
      int mid = alongI ? (j0 + j1) / 2 : (i0 + i1) / 2;
      for (int t = (alongI ? i0 : j0) + 1; t <= (alongI ? i1 : j1) - 1; t++) {
         int i = alongI ? t : mid;
         int j = alongI ? mid : t;
         int c = i * 64 + j;
         boolean free = inner[i][j] && rooms.of()[i][j] == room && !used.contains(c) && !keep.contains(c) && !clear.contains(c) && !steps.contains(c)
            && !(s == 0 && Math.max(Math.abs(i - di), Math.abs(j - dj)) <= 1);
         if (!free) {
            continue;
         }

         used.add(c);
         tables.add(new int[]{i, j});
         put(out, x0, z0, minX + i - 1, fl + 1, minZ + j - 1, Material.TABLE, -1);
         put(out, x0, z0, minX + i - 1, fl + 2, minZ + j - 1, Material.TABLE_TOP, -1);
         for (int side : new int[]{-1, 1}) {
            int ci = alongI ? i : i + side;
            int cj = alongI ? j + side : j;
            int cc = ci * 64 + cj;
            // (Never on the block kept free before a chest or a station: a chair stood before a chest in a rich house on a
            // nobles' lot, 2026-11-03.)
            if (ci >= 0 && cj >= 0 && ci < inner.length && cj < inner[0].length && inner[ci][cj] && rooms.of()[ci][cj] == room && !used.contains(cc)
               && !keep.contains(cc) && !clear.contains(cc) && !steps.contains(cc) && !(s == 0 && Math.max(Math.abs(ci - di), Math.abs(cj - dj)) <= 1)) {
               used.add(cc);
               int x = minX + ci - 1;
               int z = minZ + cj - 1;
               if (x >= x0 && x <= x0 + 15 && z >= z0 && z <= z0 + 15) {
                  // (Facing away from the table: its back to the room, the sitter at the table.)
                  int facing = alongI ? (side > 0 ? 2 : 0) : (side > 0 ? 1 : 3);
                  out.add(new ChunkWork.Block(x, fl + 1, z, Material.STAIR_WOOD, Material.Shape.STAIRS, facing));
               }
            }
         }
      }
   }

   /**
    * A storey's rooms (user, 2026-10-14: "residential buildings expecialy large ones could be sectioned off into
    * multiple bedrooms, living rooms, kitchen, toilet, store rooms etc, depending on the size"; M5-15/17/18, treemap
    * rooms after a brief, doors after the rooms): which room each block of the inside is (-1 a room's wall, -2 not
    * inside), the doorways {i, j, the door's facing, di, dj (across the wall)}, how many rooms, the rooms biggest first.
    */
   record Rooms(int[][] of, List<int[]> doorways, int count, int[] order) {
   }

   /** A room's floor between its walls at least this long and this wide (user, 2026-10-14: "the individual rooms should have atleast 5x3 space between the walls, so split into less rooms"). */
   static final int ROOM_LONG = 5;
   static final int ROOM_WIDE = 3;
   /** Blocks of floor from which a storey is cut into 2, 3 or 4 rooms ("only when the structure is big enough"). */
   static final int[] ROOMS_FROM = {30, 60, 100};

   /**
    * The inside cut across its longer way into strips by walls a block thick: 2 rooms from `ROOMS_FROM[0]` blocks of
    * floor, 3 and 4 from the next (a warehouse stays one hall), each wall with a door; a wall only where it crosses
    * neither the way up, the attic's ladder nor the way in from the door, and only where every room keeps a floor of
    * `ROOM_LONG` x `ROOM_WIDE` (either way) between its walls: else fewer rooms. The same on every storey.
    */
   static Rooms rooms(String use, boolean[][] inner, java.util.Set<Integer> clear, int di, int dj) {
      int w = inner.length - 2;
      int l = inner[0].length - 2;
      int area = 0;
      int i0 = Integer.MAX_VALUE;
      int i1 = Integer.MIN_VALUE;
      int j0 = Integer.MAX_VALUE;
      int j1 = Integer.MIN_VALUE;
      for (int i = 1; i <= w; i++) {
         for (int j = 1; j <= l; j++) {
            if (inner[i][j]) {
               area++;
               i0 = Math.min(i0, i);
               i1 = Math.max(i1, i);
               j0 = Math.min(j0, j);
               j1 = Math.max(j1, j);
            }
         }
      }

      int wanted = "warehouse".equals(use) || "barracks".equals(use) || area < ROOMS_FROM[0] ? 1 : area < ROOMS_FROM[1] ? 2 : area < ROOMS_FROM[2] ? 3 : 4;
      for (int n = wanted; n >= 2; n--) {
         Rooms rooms = cut(inner, clear, di, dj, n, i0, i1, j0, j1);
         if (rooms != null) {
            return rooms;
         }
      }

      int[][] of = new int[w + 2][l + 2];
      for (int i = 0; i < w + 2; i++) {
         for (int j = 0; j < l + 2; j++) {
            of[i][j] = inner[i][j] ? 0 : -2;
         }
      }

      return new Rooms(of, List.of(), 1, new int[]{0});
   }

   /** The inside cut into n rooms (see rooms), or null where the walls cannot stand so or a room would be too small. */
   private static Rooms cut(boolean[][] inner, java.util.Set<Integer> clear, int di, int dj, int wanted, int i0, int i1, int j0, int j1) {
      int w = inner.length - 2;
      int l = inner[0].length - 2;
      int[][] of = new int[w + 2][l + 2];
      for (int[] row : of) {
         java.util.Arrays.fill(row, -2);
      }

      boolean alongI = i1 - i0 >= j1 - j0;
      int a0 = alongI ? i0 : j0;
      int a1 = alongI ? i1 : j1;
      List<Integer> cuts = new java.util.ArrayList<>();
      List<int[]> doorways = new java.util.ArrayList<>();
      for (int k = 1; k < wanted; k++) {
         int target = a0 + (int)Math.round(k * (a1 - a0 + 1) / (double)wanted);
         boolean placed = false;
         for (int off : new int[]{0, 1, -1, 2, -2}) {
            int p = target + off;
            int last = cuts.isEmpty() ? a0 - 1 : cuts.get(cuts.size() - 1);
            if (p - last - 1 < ROOM_WIDE || a1 - p < ROOM_WIDE) {
               continue;
            }

            boolean ok = true;
            int[] best = null;
            double mid = alongI ? (j0 + j1) / 2.0 : (i0 + i1) / 2.0;
            double bestD = Double.MAX_VALUE;
            for (int q = alongI ? j0 : i0; q <= (alongI ? j1 : i1) && ok; q++) {
               int i = alongI ? p : q;
               int j = alongI ? q : p;
               if (!inner[i][j]) {
                  continue;
               }

               ok = !clear.contains(i * 64 + j) && Math.max(Math.abs(i - di), Math.abs(j - dj)) > 1;
               int si = alongI ? 1 : 0;
               int sj = alongI ? 0 : 1;
               boolean through = inner[i - si][j - sj] && inner[i + si][j + sj] && !clear.contains((i - si) * 64 + j - sj) && !clear.contains((i + si) * 64 + j + sj);
               if (ok && through && Math.abs(q - mid) < bestD) {
                  bestD = Math.abs(q - mid);
                  best = new int[]{i, j, alongI ? 1 : 2, si, sj};
               }
            }

            if (ok && best != null) {
               cuts.add(p);
               doorways.add(best);
               placed = true;
               break;
            }
         }

         if (!placed) {
            return null;
         }
      }

      int count = cuts.size() + 1;
      int[] size = new int[count];
      for (int i = 1; i <= w; i++) {
         for (int j = 1; j <= l; j++) {
            if (!inner[i][j]) {
               continue;
            }

            int a = alongI ? i : j;
            if (cuts.contains(a)) {
               of[i][j] = -1;
               continue;
            }

            int room = 0;
            for (int c : cuts) {
               room += a > c ? 1 : 0;
            }

            of[i][j] = room;
            size[room]++;
         }
      }

      for (int r = 0; r < count; r++) {
         int room = r;
         if (!fits((i, j) -> of[i][j] == room, w, l)) {
            return null;
         }
      }

      Integer[] order = new Integer[count];
      for (int r = 0; r < count; r++) {
         order[r] = r;
      }

      java.util.Arrays.sort(order, (x, y) -> size[y] != size[x] ? Integer.compare(size[y], size[x]) : Integer.compare(x, y));
      int[] sorted = new int[count];
      for (int r = 0; r < count; r++) {
         sorted[r] = order[r];
      }

      return new Rooms(of, doorways, count, sorted);
   }

   /** Whether a floor of `ROOM_LONG` x `ROOM_WIDE` blocks (either way) lies wholly in the cells, i and j from 1 to w and l. */
   static boolean fits(java.util.function.BiPredicate<Integer, Integer> cell, int w, int l) {
      return fits(cell, w, l, ROOM_LONG, ROOM_WIDE);
   }

   /** Whether a floor of a x b blocks (either way) lies wholly in the cells, i and j from 1 to w and l. */
   static boolean fits(java.util.function.BiPredicate<Integer, Integer> cell, int w, int l, int a0, int b0) {
      for (int[] size : new int[][]{{a0, b0}, {b0, a0}}) {
         for (int i = 1; i + size[0] - 1 <= w; i++) {
            for (int j = 1; j + size[1] - 1 <= l; j++) {
               boolean all = true;
               for (int a = 0; a < size[0] && all; a++) {
                  for (int b = 0; b < size[1] && all; b++) {
                     all = cell.test(i + a, j + b);
                  }
               }

               if (all) {
                  return true;
               }
            }
         }
      }

      return false;
   }

   /** The r-th biggest room's kind on a storey, by the building's use. */
   private static int roomType(String use, int fit, boolean rich, int storey, int storeys, int r) {
      // The kits by building (docs/FURNISHING.md, the user's picks of 2026-10-18).
      int[] kit = fit == FIT_WAREHOUSE ? new int[]{WAREHOUSE}
         : rich && storeys >= 2 && storey <= 1 && "house".equals(use) ? storey == 0 ? new int[]{DINING, KITCHEN, STORE, PRIVY} : new int[]{BEDROOM, STUDY, BEDROOM, STORE}
         : fit == FIT_FARM && storey == 0 ? storeys == 1 ? new int[]{BEDROOM, KITCHEN, FARM, PRIVY} : new int[]{LIVING, KITCHEN, FARM, PRIVY}
         : fit == FIT_FISHER && storey == 0 ? storeys == 1 ? new int[]{BEDROOM, KITCHEN, FISH, PRIVY} : new int[]{LIVING, KITCHEN, FISH, PRIVY}
         : null;
      if (kit != null) {
         return kit[Math.min(r, kit.length - 1)];
      }

      int[] kinds = switch (use) {
         case "shop", "workshop", "smithy" -> storey == 0 ? (storeys == 1 ? new int[]{TRADE, BEDROOM, KITCHEN, STORE} : new int[]{TRADE, STORE, KITCHEN, STORE})
            : new int[]{BEDROOM, KITCHEN, BEDROOM, STORE};
         default -> storey == 0 ? (storeys == 1 ? new int[]{BEDROOM, KITCHEN, LIVING, PRIVY} : new int[]{LIVING, KITCHEN, STORE, PRIVY})
            : new int[]{BEDROOM, BEDROOM, STORE, BEDROOM};
      };
      return kinds[Math.min(r, kinds.length - 1)];
   }

   /** What a room of a kind holds, in order (what fits of it goes in). */
   private static int[] roomBrief(int kind, boolean poor) {
      return switch (kind) {
         // (Beds in bedrooms and living rooms: the user, 2026-10-14, "the rooms should have atleast 1 bed in them".)
         case LIVING -> new int[]{TABLE, BED, CHEST, BARREL};
         // (FK-6: the hearth's furnace, a smoker, a cauldron, barrels and a chest of food.)
         case KITCHEN -> new int[]{FURNACE, SMOKER, CAULDRON, BARREL, CHEST, CRAFTING};
         case STORE -> new int[]{BARREL, CHEST, BARREL, CHEST};
         case PRIVY -> new int[]{BASIN, PRIVY_SEAT};
         // (FK-11: two beds to a poor room; a rich bed gets its canopy where it is placed.)
         case BEDROOM -> poor ? new int[]{BED, BED, CHEST} : new int[]{BED, CHEST};
         case WAREHOUSE -> new int[]{BARREL, CHEST, BARREL, HAY_BALE, BARREL, CHEST, HAY_BALE, BARREL, CHEST, LECTERN};
         case HALL -> new int[]{BENCH, BARREL, BENCH, CHEST, BENCH};
         case DINING -> new int[]{CHEST, BARREL, BENCH};
         case STUDY -> new int[]{BOOKSHELF, BOOKSHELF, LECTERN, BOOKSHELF, TABLE, BOOKSHELF, CHEST};
         case FARM -> new int[]{COMPOSTER, HAY_BALE, BARREL, LOOM, BARREL, HAY_BALE, CHEST};
         case FISH -> new int[]{SMOKER, BARREL, BARREL, CAULDRON, CHEST};
         default -> new int[]{STATION, KIT, KIT, KIT, KIT, CHEST, CRAFTING, BARREL};
      };
   }

   /** A block, if it falls in the chunk. */
   private static void put(List<ChunkWork.Block> out, int x0, int z0, int x, int y, int z, Material m, int facing) {
      if (x >= x0 && x <= x0 + 15 && z >= z0 && z <= z0 + 15) {
         out.add(new ChunkWork.Block(x, y, z, m, Material.Shape.FULL, facing));
      }
   }

   /**
    * Where the door goes. Each face is tried, the street side first (the faces nearest the lot's front): on it the
    * outermost row of wall (or, on a slanting face, the next row or the one after, the rows past it cut off) with a run
    * of at least three blocks; in that run a block with wall each side and the house behind it, nearest the front's
    * middle, whose path reaches a street within PATH blocks stepping at most a block at a time (paths two wide first,
    * then one). Without `around`, or where no face has one, the old door: the edge block nearest the front's middle.
    */
   private static Door door(boolean[][] in, int minX, int minZ, int base, double[] front, Around around) {
      int w = in.length - 2;
      int l = in[0].length - 2;
      if (around != null) {
         double ci = 0.0;
         double cj = 0.0;
         int n = 0;
         for (int i = 1; i <= w; i++) {
            for (int j = 1; j <= l; j++) {
               if (in[i][j]) {
                  ci += minX + i - 1 + 0.5;
                  cj += minZ + j - 1 + 0.5;
                  n++;
               }
            }
         }

         double fx = front[0] - ci / n;
         double fz = front[1] - cj / n;
         Integer[] faces = {0, 1, 2, 3};
         java.util.Arrays.sort(faces, (a, b) -> Double.compare(dot(b, fx, fz), dot(a, fx, fz)));
         // First a door whose first block outside is level with its floor (user, 2026-10-15: "structure entrance
         // blocked by the ground", 13277 69 11170: a shop door straight onto a street a block higher, under its jetty);
         // then, as before, one stepping up or down a block.
         // (A hamlet's house, turned to its road's slant (1i.2): its door on the face to the lane (the first), the user's answer of
         // 2026-11-16, "Yes, doors to the lane": that face first, on a slanting one a door on a stair step of it, before any other.)
         boolean hamlet = "hamlet".equals(around.tier());
         for (Integer[] set : hamlet ? new Integer[][]{{faces[0]}, faces} : new Integer[][]{faces}) {
            for (int level = 0; level < 2; level++) {
               for (int width = 2; width >= 1; width--) {
                  for (int f : set) {
                     int dx = f == 1 ? 1 : f == 3 ? -1 : 0;
                     int dz = f == 2 ? 1 : f == 0 ? -1 : 0;
                     int sx = Math.abs(dz);
                     int sz = Math.abs(dx);
                     int outer = Integer.MIN_VALUE;
                     for (int i = 1; i <= w; i++) {
                        for (int j = 1; j <= l; j++) {
                           outer = in[i][j] ? Math.max(outer, i * dx + j * dz) : outer;
                        }
                     }

                     for (int row = outer; row >= outer - TRIM; row--) {
                        List<int[]> cells = new java.util.ArrayList<>();
                        for (int i = 1; i <= w; i++) {
                           for (int j = 1; j <= l; j++) {
                              if (in[i][j] && i * dx + j * dz == row && in[i + sx][j + sz] && in[i - sx][j - sz] && in[i - dx][j - dz]) {
                                 cells.add(new int[]{i, j});
                              }
                           }
                        }

                        cells.sort((a, b) -> Double.compare(Fast.hypot(minX + a[0] - 0.5 - front[0], minZ + a[1] - 0.5 - front[1]),
                           Fast.hypot(minX + b[0] - 0.5 - front[0], minZ + b[1] - 0.5 - front[1])));
                        for (int[] c : cells) {
                           int x = minX + c[0] - 1 + dx;
                           int z = minZ + c[1] - 1 + dz;
                           if (!reaches(around, x, z, dx, dz, base) || level == 0 && around.height(x, z) != base) {
                              continue;
                           }

                           if (width == 1) {
                              // (Widened along the way where the yard beside it allows: see path.)
                              int side = 0;
                              for (int t : new int[]{1, -1}) {
                                 int h = around.height(x + sx * t, z + sz * t);
                                 side = side == 0 && h != Around.BLOCKED && Math.abs(h - base) <= 1 && !around.street(x + sx * t, z + sz * t) ? t : side;
                              }

                              return new Door(c[0], c[1], f, row == outer ? Integer.MAX_VALUE : row, 1, side);
                           }

                           for (int side : new int[]{1, -1}) {
                              if (reaches(around, x + sx * side, z + sz * side, dx, dz, base)
                                 && (level == 1 || around.height(x + sx * side, z + sz * side) == base)) {
                                 return new Door(c[0], c[1], f, row == outer ? Integer.MAX_VALUE : row, 2, side);
                              }
                           }
                        }
                     }
                  }
               }
            }
            if (hamlet && set.length == 1) {
               Door step = stepDoor(in, minX, minZ, base, front, around, set[0]);
               if (step != null) {
                  return step;
               }
            }
         }
      }

      // (No face whose way reaches a street over its own ground and the open ground: once more with the neighbours' yards
      // walkable, the 39th list's 1k.35, "all the structures within a settlement should get dirt paths built to their doors";
      // the user's pick of 2026-11-15, "both": turned to a street where it can, else over a yard.)
      if (around != null && !(around instanceof Yards)) {
         Door over = door(in, minX, minZ, base, front, new Yards(around));
         if (over.width() > 0) {
            return over;
         }
      }

      int doorI = -1;
      int doorJ = -1;
      int doorFacing = 2;
      double best = Double.MAX_VALUE;
      for (int i = 1; i <= w; i++) {
         for (int j = 1; j <= l; j++) {
            if (!in[i][j] || !edge(in, i, j) || corner(in, i, j)) {
               continue;
            }

            double d = Fast.hypot(minX + i - 1 + 0.5 - front[0], minZ + j - 1 + 0.5 - front[1]);
            if (d < best) {
               best = d;
               doorI = i;
               doorJ = j;
               doorFacing = !in[i][j + 1] ? 2 : !in[i][j - 1] ? 0 : !in[i + 1][j] ? 1 : 3;
            }
         }
      }

      return new Door(doorI, doorJ, doorFacing, Integer.MAX_VALUE, 0, 0);
   }

   /**
    * A door on face f of a house with no straight run of wall on it (a house turned aslant, 1i.2: its face a stair of one- and
    * two-block steps): on a block of the face's outermost steps (the way out free, the house behind), the nearest the front's
    * middle whose path reaches a street level with the floor; one block wide, widened as where a straight face allows; null where none.
    */
   private static Door stepDoor(boolean[][] in, int minX, int minZ, int base, double[] front, Around around, int f) {
      int w = in.length - 2;
      int l = in[0].length - 2;
      int dx = f == 1 ? 1 : f == 3 ? -1 : 0;
      int dz = f == 2 ? 1 : f == 0 ? -1 : 0;
      int sx = Math.abs(dz);
      int sz = Math.abs(dx);
      List<int[]> cells = new java.util.ArrayList<>();
      for (int i = 1; i <= w; i++) {
         for (int j = 1; j <= l; j++) {
            if (in[i][j] && !in[i + dx][j + dz] && in[i - dx][j - dz]) {
               cells.add(new int[]{i, j});
            }
         }
      }

      cells.sort((a, b) -> Double.compare(Fast.hypot(minX + a[0] - 0.5 - front[0], minZ + a[1] - 0.5 - front[1]),
         Fast.hypot(minX + b[0] - 0.5 - front[0], minZ + b[1] - 0.5 - front[1])));
      for (int[] c : cells) {
         int x = minX + c[0] - 1 + dx;
         int z = minZ + c[1] - 1 + dz;
         if (!reachesOver(around, x, z, dx, dz, base) || around.height(x, z) != base) {
            continue;
         }

         int side = 0;
         for (int t : new int[]{1, -1}) {
            int h = around.height(x + sx * t, z + sz * t);
            side = side == 0 && h != Around.BLOCKED && Math.abs(h - base) <= 1 && !around.street(x + sx * t, z + sz * t) ? t : side;
         }

         return new Door(c[0], c[1], f, Integer.MAX_VALUE, 1, side);
      }

      return null;
   }

   /** A footprint's blocks from (minX, minZ), w x l, in a grid with a border of one (in[i + 1][j + 1]). */
   private static boolean[][] footprint(List<double[]> fp, int minX, int minZ, int w, int l) {
      boolean[][] in = new boolean[w + 2][l + 2];
      for (int i = 0; i < w; i++) {
         for (int j = 0; j < l; j++) {
            in[i + 1][j + 1] = Shapes.inside(fp, minX + i + 0.5, minZ + j + 0.5);
         }
      }

      return in;
   }

   /** How many blocks a grid holds. */
   private static int count(boolean[][] in) {
      int cells = 0;
      for (boolean[] row : in) {
         for (boolean c : row) {
            cells += c ? 1 : 0;
         }
      }

      return cells;
   }

   /** The middle of the lot's street front (where the door looks), or below the footprint's box. */
   private static double[] front(CityPlan.Plot plot, double[] box) {
      return plot.front() != null && plot.front().size() >= 2
         ? new double[]{(plot.front().get(0)[0] + plot.front().get(plot.front().size() - 1)[0]) / 2.0,
            (plot.front().get(0)[1] + plot.front().get(plot.front().size() - 1)[1]) / 2.0}
         : new double[]{(box[0] + box[2]) / 2.0, box[3] + 1.0};
   }

   /**
    * The street door of the house built on `plot` (the same Door as blocks finds: cached), the footprint's corner
    * {minX, minZ} with it; null where no house stands (too small, too thin) or the door has no path. For the door path
    * pass (DoorPaths), which works from the plan alone.
    */
   static Door doorOf(CityPlan.Plot plot, int base, Around around, int[] corner) {
      List<double[]> fp = plot.footprint();
      double[] box = Shapes.box(fp);
      int minX = (int)Math.floor(box[0]);
      int minZ = (int)Math.floor(box[1]);
      int w = (int)Math.ceil(box[2]) - minX;
      int l = (int)Math.ceil(box[3]) - minZ;
      if (w < 3 || l < 3) {
         return null;
      }

      boolean[][] in = footprint(fp, minX, minZ, w, l);
      if (count(in) < 9) {
         return null;
      }

      double[] front = front(plot, box);
      Door door = around.door(() -> door(in, minX, minZ, base, front, around));
      // (As blocks: the rows cut off for the door, then a room's room inside the walls.)
      if (door.row() != Integer.MAX_VALUE) {
         int dx = door.facing() == 1 ? 1 : door.facing() == 3 ? -1 : 0;
         int dz = door.facing() == 2 ? 1 : door.facing() == 0 ? -1 : 0;
         for (int i = 1; i <= w; i++) {
            for (int j = 1; j <= l; j++) {
               in[i][j] &= i * dx + j * dz <= door.row();
            }
         }
      }

      boolean[][] floorCells = inner(in);
      if (door.width() == 0 || !fits((i, j) -> floorCells[i][j], w, l, ROOM_WIDE, ROOM_WIDE)) {
         return null;
      }

      corner[0] = minX;
      corner[1] = minZ;
      return door;
   }

   /** How far face f (0 north, 1 east, 2 south, 3 west) looks the way (fx, fz). */
   private static double dot(int f, double fx, double fz) {
      return f == 1 ? fx : f == 3 ? -fx : f == 2 ? fz : -fz;
   }

   /**
    * Whether a path from block (x, z) out the way (dx, dz) reaches a street within PATH blocks over the house's own
    * yard, stepping at most a block from `from`.
    */
   private static boolean reaches(Around around, int x, int z, int dx, int dz, int from) {
      int prev = from;
      for (int s = 0; s < PATH; s++) {
         int h = around.height(x + dx * s, z + dz * s);
         if (h == Around.BLOCKED || Math.abs(h - prev) > 1) {
            return false;
         }

         if (around.street(x + dx * s, z + dz * s)) {
            return true;
         }

         prev = h;
      }

      return false;
   }

   /**
    * `reaches`, but a block or two of no one's ground (the seam between a lot and the street's paved edge, where the street's
    * raster and the lot's outline do not meet) is stepped over.
    */
   private static boolean reachesOver(Around around, int x, int z, int dx, int dz, int from) {
      int prev = from;
      int gap = 0;
      for (int s = 0; s < PATH; s++) {
         int h = around.height(x + dx * s, z + dz * s);
         if (h == Around.BLOCKED) {
            gap++;
            if (gap > 2) {
               return false;
            }

            continue;
         }

         if (Math.abs(h - prev) > 1) {
            return false;
         }

         if (around.street(x + dx * s, z + dz * s)) {
            return true;
         }

         gap = 0;
         prev = h;
      }

      return false;
   }

   /**
    * The door's path (M5 step 4): dirt path over the yard from the door to the street, two wide where it can be; the
    * rows cut off the footprint for the door laid as yard (grass).
    */
   private static Material path(Door door, boolean[][] cut, int minX, int minZ, int base, Around around, int x0, int z0, List<ChunkWork.Block> out) {
      java.util.Set<Long> on = new java.util.HashSet<>();
      Material laid = null;
      if (door.width() > 0) {
         int dx = door.facing() == 1 ? 1 : door.facing() == 3 ? -1 : 0;
         int dz = door.facing() == 2 ? 1 : door.facing() == 0 ? -1 : 0;
         int length = PATH;
         // In the paving of the street it leads to (user, 2026-10-14: "paths inside big settlements seams to be very
         // broken up": dirt bits from the doors to the cobbled streets), over grass a dirt path.
         Material pave = Material.DIRT_PATH;
         int sx0 = minX + door.i() - 1 + dx;
         int sz0 = minZ + door.j() - 1 + dz;
         for (int s = 0; s < PATH; s++) {
            if (around.street(sx0 + dx * s, sz0 + dz * s)) {
               Material m = around.paving(sx0 + dx * s, sz0 + dz * s);
               pave = m == Material.GRASS || m == null ? Material.DIRT_PATH : m;
               break;
            }
         }

         for (int line = 0; line < 2; line++) {
            if (line == 1 && door.side() == 0) {
               break;
            }

            // The second line of a path one wide (no second line reaches the street) runs beside the first as far as
            // the yard allows.
            int x = minX + door.i() - 1 + dx + Math.abs(dz) * door.side() * line;
            int z = minZ + door.j() - 1 + dz + Math.abs(dx) * door.side() * line;
            int prev = base;
            int limit = line == 1 && door.width() == 1 ? length : PATH;
            for (int s = 0; s < limit && !around.street(x + dx * s, z + dz * s); s++) {
               int px = x + dx * s;
               int pz = z + dz * s;
               int h = around.height(px, pz);
               if (line == 1 && door.width() == 1 && (h == Around.BLOCKED || Math.abs(h - prev) > 1)) {
                  break;
               }

               prev = h;
               on.add(((long)px << 32) ^ (pz & 0xffffffffL));
               if (px >= x0 && px <= x0 + 15 && pz >= z0 && pz <= z0 + 15) {
                  out.add(new ChunkWork.Block(px, h, pz, pave));
               }

               laid = pave;

               if (line == 0) {
                  length = s + 1 < PATH && around.street(x + dx * (s + 1), z + dz * (s + 1)) ? s + 1 : PATH;
               }
            }
         }
      }

      for (int i = 0; i < cut.length; i++) {
         for (int j = 0; j < cut[0].length; j++) {
            int x = minX + i - 1;
            int z = minZ + j - 1;
            if (cut[i][j] && !on.contains(((long)x << 32) ^ (z & 0xffffffffL)) && x >= x0 && x <= x0 + 15 && z >= z0 && z <= z0 + 15) {
               out.add(new ChunkWork.Block(x, base, z, Material.GRASS));
            }
         }
      }

      return laid;
   }

   /** A bay of a façade: its posts this far apart (three blocks of wall or window between); a block more on big buildings. */
   static final int BAY = 4;
   /** Windows two high on buildings of this many blocks of floor and more; two wide (in bays of five) from WIDE_WINDOWS. */
   static final int TALL_WINDOWS = 60;
   static final int WIDE_WINDOWS = 110;

   /** Whether the blocks `from` to `to` along a face from (i, j) (but itself) are all plain wall (see plain). */
   private static boolean plainRun(boolean[][] in, int i, int j, boolean xFace, int from, int to, int w, int l, int doorI, int doorJ, int bay) {
      for (int d = from; d <= to; d++) {
         if (d != 0 && !plain(in, i, j, xFace, d, w, l, doorI, doorJ, bay)) {
            return false;
         }
      }

      return true;
   }

   /**
    * Whether the next block along a face (the way `side`, along x on an x face) is plain wall: on the same face, not a
    * post (a corner, a bay's or the face's end) and not the door.
    */
   /**
    * Whether wall block i, j has a window at k blocks over the floor (M5 step 2's bays; user, 2026-10-14: "windows should
    * be atleast 1 block away from a door and corner pillars", "large buildings should have larger windows"): in the middle
    * of its bay (two middle blocks in wide buildings) with plain wall beside it, on each storey's second course (and third
    * on tall buildings), not where a shop's counter is. Worked out from the whole house so every chunk agrees.
    */
   /**
    * The way to a bay or corner post beside wall cell i, j along its face (`xFace`: the face runs along x), as a facing
    * (0 north, 1 east, 2 south, 3 west), or -1 when neither neighbour along the face is a post in the wall.
    */
   private static int braceWay(boolean[][] in, int i, int j, boolean xFace, int along, int run, int bay) {
      for (int side : new int[]{-1, 1}) {
         int a = along + side;
         int ni = xFace ? i + side : i;
         int nj = xFace ? j : j + side;
         if (a < 0 || a > run - 1 || !in[ni][nj] || !edge(in, ni, nj)) {
            continue;
         }

         // A post by the neighbour's own façade (on a slanting face's corner it may run the other way).
         boolean nxFace = !in[ni][nj - 1] || !in[ni][nj + 1];
         if (!corner(in, ni, nj) && !(nxFace == xFace && (Math.floorMod(a, bay) == 0 || a == run - 1))) {
            continue;
         }

         return xFace ? (side > 0 ? 1 : 3) : (side > 0 ? 2 : 0);
      }

      return -1;
   }

   static boolean window(boolean[][] in, int i, int j, int k, int w, int l, int doorI, int doorJ, int bay, boolean tall, boolean wide, int storeys) {
      if (k < 1 || !in[i][j] || !edge(in, i, j) || corner(in, i, j) || k % STOREY == 0) {
         return false;
      }

      boolean xFace = !in[i][j - 1] || !in[i][j + 1];
      int along = xFace ? i - 1 : j - 1;
      int run = xFace ? w : l;
      if (Math.floorMod(along, bay) == 0 || along == run - 1) {
         return false;
      }

      int inBay = Math.floorMod(along, bay);
      boolean column = wide ? inBay == 2 || inBay == 3 : inBay == bay / 2;
      int left = wide && inBay == 3 ? -2 : -1;
      int right = wide && inBay == 2 ? 2 : 1;
      int row = k % STOREY;
      boolean high = tall && !(wide && storeys == 3 && k > 2 * STOREY);
      return column && plainRun(in, i, j, xFace, left, right, w, l, doorI, doorJ, bay) && (row == 2 || high && row == 3);
   }

   /** The way out of wall block i, j (0 north, 1 east, 2 south, 3 west; the first open side), or -1 inside. */
   static int outward(boolean[][] in, int i, int j) {
      int[][] ways = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
      for (int n = 0; n < 4; n++) {
         if (!in[i + ways[n][0]][j + ways[n][1]]) {
            return n;
         }
      }

      return -1;
   }

   /**
    * Whether wall block i, j is one of a shop's counters (the Pattern Book's T-14, docs/SHOPS.md): on its street face (the
    * door's), the whole bay between its posts, but the door and the blocks beside it (solid either side of the door),
    * worked out from the whole house so every chunk agrees.
    */
   /** The blocks behind a shop's counters (as i * 64 + j), kept free on the ground storey: the shopkeeper serves from them. */
   private static java.util.Set<Integer> served(CityPlan.Plot plot, boolean[][] in, int w, int l, int doorI, int doorJ, int doorFacing, int bay) {
      int[][] dirs = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
      java.util.Set<Integer> serve = new java.util.HashSet<>();
      for (int i = 1; i <= w; i++) {
         for (int j = 1; j <= l; j++) {
            if (counter(plot, in, i, j, w, l, doorI, doorJ, doorFacing, bay)) {
               serve.add((i - dirs[doorFacing][0]) * 64 + j - dirs[doorFacing][1]);
            }
         }
      }

      return serve;
   }

   static boolean counter(CityPlan.Plot plot, boolean[][] in, int i, int j, int w, int l, int doorI, int doorJ, int doorFacing, int bay) {
      if (!"shop".equals(plot.use()) || doorI < 0 || !in[i][j] || !edge(in, i, j) || corner(in, i, j) || !street(in, i, j, doorFacing)
         || Math.abs(i - doorI) + Math.abs(j - doorJ) <= 1) {
         return false;
      }

      boolean xFace = !in[i][j - 1] || !in[i][j + 1];
      int along = xFace ? i - 1 : j - 1;
      int run = xFace ? w : l;
      return Math.floorMod(along, bay) != 0 && along != run - 1;
   }

   private static boolean plain(boolean[][] in, int i, int j, boolean xFace, int side, int w, int l, int doorI, int doorJ, int bay) {
      int ni = xFace ? i + side : i;
      int nj = xFace ? j : j + side;
      if (ni < 1 || nj < 1 || ni > w || nj > l || !in[ni][nj] || !edge(in, ni, nj) || corner(in, ni, nj) || ni == doorI && nj == doorJ) {
         return false;
      }

      boolean sameFace = xFace ? !in[ni][nj - 1] || !in[ni][nj + 1] : !in[ni - 1][nj] || !in[ni + 1][nj];
      int along = xFace ? ni - 1 : nj - 1;
      int run = xFace ? w : l;
      return sameFace && Math.floorMod(along, bay) != 0 && along != run - 1;
   }

   /** On the face that looks the same way as the door (a shop's street side). */
   private static boolean street(boolean[][] in, int i, int j, int doorFacing) {
      return doorFacing == 2 ? !in[i][j + 1] : doorFacing == 0 ? !in[i][j - 1] : doorFacing == 1 ? !in[i + 1][j] : !in[i - 1][j];
   }

   /**
    * On the house's wall: any of its eight neighbours outside (user, 2026-10-14: "blocks are missing on houses that are
    * diagonal": with the four straight neighbours only, a slanting outline left diagonal gaps in its walls).
    */
   private static boolean edge(boolean[][] in, int i, int j) {
      for (int a = -1; a <= 1; a++) {
         for (int b = -1; b <= 1; b++) {
            if (!in[i + a][j + b]) {
               return true;
            }
         }
      }

      return false;
   }

   /** A corner of the wall (a post): out both ways, or (a step of a slanting wall) inside both ways but out on the diagonal. */
   private static boolean corner(boolean[][] in, int i, int j) {
      boolean xOut = !in[i - 1][j] || !in[i + 1][j];
      boolean zOut = !in[i][j - 1] || !in[i][j + 1];
      return xOut && zOut || !xOut && !zOut && edge(in, i, j);
   }

   /** A block of the overhang: beside or diagonal to the footprint. */
   private static boolean anyNear(boolean[][] in, int i, int j) {
      for (int a = -1; a <= 1; a++) {
         for (int b = -1; b <= 1; b++) {
            int p = i + a;
            int q = j + b;
            if (p >= 0 && q >= 0 && p < in.length && q < in[0].length && in[p][q]) {
               return true;
            }
         }
      }

      return false;
   }
}
