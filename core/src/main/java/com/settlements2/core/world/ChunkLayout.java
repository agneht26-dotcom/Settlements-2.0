/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import com.settlements2.core.Fast;
import com.settlements2.core.city.CityPlan;
import com.settlements2.core.road.RoadPosts;
import java.util.ArrayList;
import java.util.List;

/**
 * One settlement's work in one chunk, from its build plan alone (M4: ground, streets, walls, lamps, bridges, and the
 * lots as levelled terraces with their buildings' footprints marked out).
 * <ol>
 *    <li>Each column gets its height: a lot's terrace, a street's ground plan height, or, round the town, the real
 *    land eased toward the plan. Fields and the land beyond are left as they are; water is never touched.</li>
 *    <li>Its surface: foundations under footprints, grass in yards, cobbles on the streets, paving in squares,
 *    gravel in the lanes between a ward's blocks, dirt paths on village and country roads.</li>
 *    <li>Steps: where a street meets ground one block higher it gets a slab, two or more a stair (slabs before
 *    stairs, M4-8); a terrace two or more above its neighbour gets a stone retaining face.</li>
 *    <li>Walls, towers and gates; lamps; bridges.</li>
 * </ol>
 */
final class ChunkLayout {
   private static final byte NONE = 0;
   private static final byte STREET = 1;
   private static final byte LOT = 2;
   private static final byte EASED = 3;
   private static final byte WALL = 4;
   private static final byte FIELD = 5;
   /** A moat's water (outside a city's or capital's outer wall). */
   private static final byte MOAT = 6;
   /**
    * The moat: a berm this wide outside the wall's face, then water this wide and deep (user, 2026-10-13: "at least 3 blocks
    * width"; the 34th list's 1f.5, "wider moat, like 16 block wide": 16, was 8).
    */
   static final double MOAT_BERM = 3.0;
   static final double MOAT_WIDTH = 16.0;
   static final int MOAT_DEPTH = 3;
   /** The moat's water stands this far under the ground (user, 2026-10-14: "the water should be 2 or 3 blocks below ground level"). */
   static final int MOAT_DROP = 2;

   private final BuildPlan b;
   private final CityPlan plan;
   private final GroundPlan ground;
   private final int cx;
   private final int cz;
   private final int x0;
   private final int z0;
   private final RealGround real;
   private final boolean village;
   /**
    * A pillagers' site on a villagers' town's plan (the fortress; Camps.loot): its ground a camp's, its streets and
    * square dirt paths, the rest grass, not the town's cobbles (paving).
    */
   private final boolean camp;
   /**
    * A pillagers' site of any plan (Camps.loot): its palisade 1.0's, of dark oak
    * (acacia in hot lands), spiked, with ominous banners (the user's pick citadel_4).
    */
   private final boolean pillager;
   /** Hamlets, villages and market towns: their steps and stairs are of wood (user, 2026-10-13); stone from towns up. */
   private final boolean small;
   private final List<double[]> outerWall;
   /** The castles' walls' lines (the moat never runs inside one). */
   private final List<List<double[]>> castles = new ArrayList<>();
   /** A pillagers' site's forts' walls' lines (forts): their courts grass. */
   private final List<List<double[]>> forts;
   /** Planned heights, surfaces and kinds of the chunk's columns and a one-block border round it (18 x 18). */
   private final int[] py = new int[18 * 18];
   private final Material[] ptop = new Material[18 * 18];
   private final byte[] pkind = new byte[18 * 18];
   /** A border-grid cell inside the footprint of a house `Houses` builds (no marker there). */
   private final boolean[] pfoot = new boolean[18 * 18];
   /** A border-grid cell inside the footprint of a template landmark (filled over a stream like a foundation, 1g.16). */
   private final boolean[] pbuilt = new boolean[18 * 18];
   /** A border-grid cell on a lot left unbuilt for a moat (BuildPlan.moatPlots). */
   private final boolean[] pmoat = new boolean[18 * 18];
   /** A border-grid cell on the strip of grass round a field (laid too, so that no tree is left standing on it). */
   private final boolean[] pedge = new boolean[18 * 18];
   /** The field (a plot of use "field") a border-grid cell lies on, or null. */
   private final CityPlan.Plot[] pfield = new CityPlan.Plot[18 * 18];
   /** The field strip a border-grid cell lies in (its grass edge too), or null. */
   private final CityPlan.Plot[] pstrip = new CityPlan.Plot[18 * 18];
   /** The plan's farm yards (FarmlandDress), got when first wanted. */
   private List<FarmlandDress.Site> yards;
   /** The pasture, orchard or vineyard a border-grid cell lies on, or null. */
   private final CityPlan.Plot[] pland = new CityPlan.Plot[18 * 18];
   /** The round footprint (a wizard's tower) a border-grid cell lies on, or null. */
   private final List<double[]>[] pround = roundCells();
   /** The great building whose garden a border-grid cell lies in (its plot's number and 1), or 0 (see Garden). */
   private final int[] pgarden = new int[18 * 18];
   /** The garden lot whose garden a border-grid cell lies in (its plot's number and 1), or 0 (1a.8, LotGarden). */
   private final int[] plgarden = new int[18 * 18];
   /** The field whose crop a house lot's spare ground by the fields grows (1m.24, croft), or null. */
   private final CityPlan.Plot[] pcroft = new CityPlan.Plot[18 * 18];
   /** 1o.1: the croft cell is a windmill lot's, laid with the fields' own dress (field()). */
   private final boolean[] pcroftMill = new boolean[18 * 18];
   /** 1m.73: a border-grid cell on an inn's or a tavern's lot: its grass the land's own ground (ownGround). */
   private final boolean[] pown = new boolean[18 * 18];
   /** 1m.73: a roadside inn's hamlet (Waystations): all its grass the land's own ground. */
   private final boolean waystation;
   /**
    * LIST-40 1n.6: a border-grid cell on a lot with nothing built on it (no building, landmark or shed): a cave's mouth on
    * it is left open (caveGround).
    */
   private final boolean[] pbare = new boolean[18 * 18];
   /**
    * LIST-40 1n.6: a border-grid cell on the town's open ground between and round its lots (GroundPlan's STREET kind off
    * every street and lane, its ramps, bends and castle avenues): a cave's mouth on it is left open too, outside the wall
    * (caveGround), as on the land.
    */
   private final boolean[] pgap = new boolean[18 * 18];
   /** LIST-40 1n.6: the caves' mouths left open (Caves.ON on the thread that lays the chunk out). */
   private final boolean caveOn;
   /**
    * LIST-40 1n.6: the blocks round the chunk (CAVE_MARGIN out) read for the caves' mouths, and the ground kept round them:
    * 0 not read yet, 1 yes, 2 no (caveOpen, caveKept).
    */
   private final byte[] caveOpen = new byte[CAVE_W * CAVE_W];
   private final byte[] caveKept = new byte[CAVE_W * CAVE_W];
   /** This chunk's columns in a garden lot's garden, and the trunks of its trees (kept off the door paths). */
   private final java.util.Set<Integer> lotCells = new java.util.HashSet<>();
   private final java.util.Set<Long> lotTrees = new java.util.HashSet<>();
   /** The blocks a garden lot or the spare ground put (1a.8), to give way to everything else's. */
   private final java.util.Set<ChunkWork.Block> lotMine = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
   /** The castle's way up a border-grid cell lies on, and its lane (CastleWay), or null. */
   private final CastleWay.Spot[] pway = new CastleWay.Spot[18 * 18];

   @SuppressWarnings("unchecked")
   private static List<double[]>[] roundCells() {
      return new List[18 * 18];
   }

   /** The chunk's own columns as built. */
   private final int[] y = new int[256];
   private final Material[] top = new Material[256];
   private final byte[] kind = new byte[256];
   /** Columns where the plan's town ground is laid over shallow water (filled in when built). */
   private final boolean[] filled = new boolean[256];
   /** 1k.47: the columns of the land cut down round a castle, laid in terraces (castleTerrace). */
   private final boolean[] terraced = new boolean[256];
   /** 1k.47: the rise of one terrace in the cut round a castle. */
   static final int TERRACE_RISE = 4;
   /** 1k.47: the terraces on (the tests turn them off on their own thread to compare). */
   static final ThreadLocal<Boolean> CASTLE_TERRACES = ThreadLocal.withInitial(() -> Boolean.TRUE);
   /** 1n.7: true brings back the foundation (and its ring of marker planks) under a market's stall pads (tests compare). */
   static final ThreadLocal<Boolean> OLD_STALL_PADS = ThreadLocal.withInitial(() -> Boolean.FALSE);
   /** Columns a flight of stairs onto a wall stands on (no lamp there). */
   private final boolean[] stairs = new boolean[256];
   private final List<ChunkWork.Block> blocks = new ArrayList<>();
   /** The planted trees whose trunks stand in this chunk (1f.16). */
   private final List<ChunkWork.Tree> trees = new ArrayList<>();
   /** The trunks (x << 32 ^ z) of the trees grown out of the fields' hedges (fieldPost). */
   private final java.util.Set<Long> hedgeTrees = new java.util.HashSet<>();
   private final List<List<double[]>> arteries = new ArrayList<>();
   private final List<List<double[]>> roads = new ArrayList<>();
   private final List<List<double[]>> lanes = new ArrayList<>();
   /** The lanes near the chunk that are farm tracks on from a gate road's end (R10, GateRoads): worn dirt paths outside the walls. */
   private final List<List<double[]>> tracks = new ArrayList<>();
   /** The columns the door path pass laid a path on (see doorPaths). */
   private final java.util.Set<Integer> pathed = new java.util.HashSet<>();

   ChunkLayout(BuildPlan b, int cx, int cz, RealGround real) {
      this.b = b;
      this.plan = b.plan;
      this.ground = b.ground;
      this.cx = cx;
      this.cz = cz;
      this.x0 = cx * 16;
      this.z0 = cz * 16;
      this.real = real;
      this.village = this.plan.wards().isEmpty();
      // (LIST-41 1o.4, the user: "light house should have block underneath them matched to watever block was there, not
      // grass": a lighthouse's plot likewise lays the land's own ground.)
      this.waystation = WAYSTATION.equals(this.plan.archetype()) || LIGHTHOUSE.equals(this.plan.archetype());
      this.caveOn = Caves.ON.get();
      // (Not the old camps (CampPlanner, no wards): their forts' yards keep their cobbles.)
      this.pillager = Camps.loot(this.plan.tier()) >= 0;
      this.camp = !this.village && this.pillager;
      this.small = this.village || "hamlet".equals(this.plan.tier()) || "village".equals(this.plan.tier()) || "market_town".equals(this.plan.tier());
      List<double[]> outer = null;
      List<double[]> palisade = null;
      for (CityPlan.Wall w : this.plan.walls()) {
         if ("outer".equals(w.kind())) {
            outer = w.line();
         } else if ("palisade".equals(w.kind()) && w.line() != null && w.line().size() >= 3) {
            palisade = w.line();
         }
      }

      // (A town-planned site with a palisade for its town wall, the pillagers' citadel since the 35th list's 1g.1: its
      // palisade is its outer wall here, its streets paved inside it as before.)
      this.outerWall = outer != null || this.village ? outer : palisade;
      for (CityPlan.Wall w : this.plan.walls()) {
         if ("castle".equals(w.kind()) && w.line().size() >= 3) {
            this.castles.add(w.line());
         }
      }

      this.forts = forts(this.plan, this.camp);

      for (List<double[]> s : this.plan.streets()) {
         if (this.near(s, 4.0)) {
            this.arteries.add(s);
         }
      }

      for (List<double[]> r : this.plan.roads()) {
         if (this.near(r, 4.0)) {
            this.roads.add(r);
         }
      }

      for (List<double[]> l : this.plan.lanes()) {
         if (this.near(l, 3.0)) {
            this.lanes.add(l);
            if (GateRoads.isTrack(this.plan, l)) {
               this.tracks.add(l);
            }
         }
      }
   }

   /** Whether a line's box comes within `r` of the chunk (with its one-block border). */
   /** The water stretches of the bridges near this chunk (their lines from bank to bank), read once: spanned(). */
   private List<StreetLayout.Bridge> spanning;

   /** Whether x, z lies under a bridge's span over its water (within its deck and a block): never filled in. */
   private boolean spanned(int x, int z) {
      if (this.spanning == null) {
         this.spanning = new ArrayList<>();
         for (StreetLayout.Bridge bridge : this.b.streets.bridges) {
            if (bridge.waterFrom() >= 0 && bridge.waterTo() > bridge.waterFrom() && this.near(bridge.line(), bridge.half() + 2.0)) {
               this.spanning.add(bridge);
            }
         }
      }

      for (StreetLayout.Bridge bridge : this.spanning) {
         List<double[]> water = bridge.line().subList(bridge.waterFrom(), Math.min(bridge.line().size(), bridge.waterTo() + 1));
         if (Shapes.polyline(x + 0.5, z + 0.5, water) <= bridge.half() + 1.0) {
            return true;
         }
      }

      return false;
   }

   private boolean near(List<double[]> line, double r) {
      double[] box = Shapes.box(line);
      return box[2] >= this.x0 - 1 - r && box[3] >= this.z0 - 1 - r && box[0] <= this.x0 + 17 + r && box[1] <= this.z0 + 17 + r;
   }

   ChunkWork build() {
      ChunkWork work = new ChunkWork(this.cx, this.cz);
      if (!this.b.touches(this.cx, this.cz)) {
         return work;
      }

      for (int i = 0; i < 18; i++) {
         for (int j = 0; j < 18; j++) {
            this.planned(i, j);
         }
      }

      for (int lx = 0; lx < 16; lx++) {
         for (int lz = 0; lz < 16; lz++) {
            this.column(lx, lz);
         }
      }

      this.steps();
      this.terraceFaces();
      this.wayRails();
      this.walls();
      this.towerDoorFronts();
      this.houses();
      // ChatGPT's landmarks (docs/CHATGPT-MERGE.md): church, chapel, cathedral, town hall, guild hall, inn, tavern.
      LandmarkLayout.blocks(this.b, this::around, this.x0, this.z0, this.blocks, this.boards, this.things, this.templates);
      this.graveyards();
      this.stalls();
      this.farmYards();
      this.castles();
      this.commons();
      this.moat();
      this.lamps();
      this.gateFires();
      this.bridges();
      this.docks();
      this.dockHouse();
      this.dockWings();
      this.slipBoats();
      this.ships();
      this.dockCorners();
      this.doorPaths();
      this.croftClear();
      for (int lx = 0; lx < 16; lx++) {
         for (int lz = 0; lz < 16; lz++) {
            int c = lx * 16 + lz;
            if (this.kind[c] != NONE) {
               // (A pillagers' site's paths coarse dirt, all of them: streets, lanes, farm paths, the ways out of its gates,
               // the ground trodden round its fires; the 29th list's 1a.44, "also use coarse dirt blocks for paths for
               // pillager settlements".)
               // (A village's and a hamlet's paths a third coarse dirt, by the block's place, the roadside inns' too, LIST-38 1j.8,
               // the user 2026-11-14: "use coarse dirt blocks on village and hamlets paths. do the same for road side inns. do the
               // same for pilalger paths.(iam not talking about roads)"; the towns' and up are paved, the roads between are the
               // roads module's.)
               boolean coarse = this.top[c] == Material.DIRT_PATH
                  && (this.pillager || this.village && hash(this.x0 + lx, 5, this.z0 + lz) < PATH_COARSE);
               Material top = coarse ? Material.YARD_COARSE : this.top[c];
               // (1m.73, the user's pick "C: Inns and taverns only", roadside inns included: their grass the land's own
               // ground, sand on sand; ChunkBuilder lays NATURAL as the land's top, grass where that was bare stone.)
               if (top == Material.GRASS && (this.waystation || this.pown[(lx + 1) * 18 + lz + 1])) {
                  top = Material.NATURAL;
               }

               work.columns.add(new ChunkWork.Column(this.x0 + lx, this.z0 + lz, this.y[c], top, this.filled[c]));
            }
         }
      }

      this.gateBoards();
      LandmarkLayout.clear(this.b, this::around, this.x0, this.z0, this.blocks);
      // (The door paths' columns cleared of hedges, plants and yard fences: DoorPaths.CLEARED.)
      this.blocks.removeIf(k -> {
         int c = this.index(k.x(), k.z());
         return c >= 0 && this.pathed.contains(c) && (DoorPaths.CLEARED.contains(k.material()) || this.lotCells.contains(c) && LOT_GARDEN_OFF.contains(k.material()))
            && k.y() > this.y[c] && k.y() <= this.y[c] + 12;
      });
      // (And a garden lot's trees off them, a block clear: 1a.8.)
      this.trees.removeIf(t -> {
         if (!this.lotTrees.contains(((long)t.x() << 32) ^ (t.z() & 0xffffffffL))) {
            return false;
         }

         for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
               int c = this.index(t.x() + dx, t.z() + dz);
               if (c >= 0 && this.pathed.contains(c)) {
                  return true;
               }
            }
         }

         return false;
      });
      // (A garden's and the spare ground's pieces off the templates' boxes, a block clear, their trees four: 1a.8.)
      if (!this.lotCells.isEmpty() && !this.templates.isEmpty()) {
         this.blocks.removeIf(k -> {
            int c = this.index(k.x(), k.z());
            return c >= 0 && this.lotCells.contains(c) && LOT_GARDEN_MINE.contains(k.material()) && k.y() > this.y[c] && this.nearTemplate(k.x(), k.z(), 1);
         });
         this.trees.removeIf(t -> this.lotTrees.contains(((long)t.x() << 32) ^ (t.z() & 0xffffffffL)) && this.nearTemplate(t.x(), t.z(), 4));
      }

      // (And off everything else's blocks, a house's yard's woodpile, beds, fences and coop above all: a block clear,
      // their trees two.)
      if (!this.lotMine.isEmpty()) {
         boolean[] taken = new boolean[256];
         for (ChunkWork.Block k : this.blocks) {
            int c = this.index(k.x(), k.z());
            if (c >= 0 && k.y() >= this.y[c] && !this.lotMine.contains(k)) {
               taken[c] = true;
            }
         }

         this.blocks.removeIf(k -> this.lotMine.contains(k) && takenNear(taken, k.x() - this.x0, k.z() - this.z0, 1));
         this.trees.removeIf(t -> this.lotTrees.contains(((long)t.x() << 32) ^ (t.z() & 0xffffffffL)) && takenNear(taken, t.x() - this.x0, t.z() - this.z0, 2));
      }

      this.barnacles();
      this.joinCorners();
      work.blocks.addAll(this.blocks);
      work.boards.addAll(this.boards);
      work.things.addAll(this.things);
      this.gatehouses();
      work.templates.addAll(this.templates);
      work.maps.addAll(this.maps);
      // (A hedge's tree with anything of ours over its trunk, a bridge's deck, is left out: the hedge has a gap there.)
      if (!this.hedgeTrees.isEmpty()) {
         java.util.Set<Long> over = new java.util.HashSet<>();
         java.util.Map<Long, Integer> low = new java.util.HashMap<>();
         for (ChunkWork.Tree t : this.trees) {
            long k = ((long)t.x() << 32) ^ (t.z() & 0xffffffffL);
            if (this.hedgeTrees.contains(k)) {
               low.put(k, t.y());
            }
         }

         for (ChunkWork.Block k : work.blocks) {
            long key = ((long)k.x() << 32) ^ (k.z() & 0xffffffffL);
            Integer y = low.get(key);
            if (y != null && k.y() >= y) {
               over.add(key);
            }
         }

         this.trees.removeIf(t -> over.contains(((long)t.x() << 32) ^ (t.z() & 0xffffffffL)));
      }

      work.trees.addAll(this.trees);
      // The sign posts standing in this chunk, on its ground as laid out (not on a wall, a building or water).
      for (SignPosts.Post post : this.b.signs) {
         int c = this.index(post.x(), post.z());
         if (c < 0 || this.kind[c] == WALL || this.kind[c] == MOAT || this.wet(c, post.x(), post.z())
            || this.kind[c] == LOT && this.top[c] != Material.GRASS && this.top[c] != Material.PAVING && this.top[c] != Material.YARD_PAVING) {
            continue;
         }

         int y = this.kind[c] != NONE ? this.y[c] : this.planHeight(post.x(), post.z());
         work.signs.add(new ChunkWork.Sign(post.x(), y + 1, post.z(), post.toX(), post.toZ(), post.arms()));
      }

      // (No step of the ground's smoothing inside a template's box: the template lays its own ground there, 0y.4.)
      // (Not under a lamp post's: it lays none, 1j.6.)
      for (ChunkWork.Template t : work.templates) {
         if (t.prebuilt() && !t.id().startsWith(LAMP_PREFIX + "lamp_")) {
            work.blocks.removeIf(b -> b.x() >= t.x() && b.x() < t.x() + t.w() && b.z() >= t.z() && b.z() < t.z() + t.d()
               && (b.material() == Material.STEP_WOOD || b.material() == Material.STEP || b.material() == Material.PAVING)
               && (b.shape() == Material.Shape.STAIRS || b.shape() == Material.Shape.SLAB));
         }
      }

      this.prebuilt(work);
      this.flown(work);
      return work;
   }

   /** The maypole's banners, which keep their own colours (`flown`). */
   private final java.util.Set<ChunkWork.Block> festive = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());

   /**
    * Every flag and banner laid in the settlement in its one colour (`Castles.colour`, the user's pick "one flag colour"):
    * the town's, its castle's (a template's too), its buildings' (ChatGPT's included); not the maypole's.
    */
   private void flown(ChunkWork work) {
      int colour = this.colour();
      for (int i = 0; i < work.blocks.size(); i++) {
         ChunkWork.Block b = work.blocks.get(i);
         if (this.festive.contains(b)) {
            continue;
         }

         work.blocks.set(i, flownBlock(b, colour));
      }
   }

   /** A block in the settlement's one colour where it is a flag or banner (`flown`): the same block where it is not. */
   private static ChunkWork.Block flownBlock(ChunkWork.Block b, int colour) {
      int f = b.facing();
      int to = switch (b.material()) {
         case FLAG_CLOTH -> colour;
         case BANNER -> colour << 4 | (f & 15);
         case WALL_BANNER -> colour << 2 | (f & 3);
         default -> f;
      };
      return to == f ? b : new ChunkWork.Block(b.x(), b.y(), b.z(), b.material(), b.shape(), to);
   }

   /**
    * In the world (P10c4): a castle's template in place of everything laid on the columns it owns (`Castles.owns`: inside
    * its wall's line, and where its blocks stand outside it), its yard at the castle's level.
    */
   private void prebuilt(ChunkWork work) {
      for (Castles castle : this.b.castles()) {
         if (castle.template == null) {
            continue;
         }

         boolean[] owned = new boolean[256];
         // (Under its overhangs the town's own stays, up to them: `Castles.townUnder`, 0z.13.)
         int[] under = new int[256];
         boolean any = false;
         for (int lx = 0; lx < 16; lx++) {
            for (int lz = 0; lz < 16; lz++) {
               owned[lx * 16 + lz] = castle.owns(this.x0 + lx, this.z0 + lz);
               under[lx * 16 + lz] = owned[lx * 16 + lz] ? castle.townUnder(this.x0 + lx, this.z0 + lz) : Integer.MIN_VALUE;
               any |= owned[lx * 16 + lz];
            }
         }

         // (The town's own castle wall on the template's line, outside the columns the template owns: its towers' and
         // pieces' outer halves, a tower cut in half and a second wall hugging the curtain (28th list, 0z.12, Q19); the
         // town's other walls stay, to the castle.)
         boolean[] left = this.castleLeftovers(castle);
         for (boolean l : left) {
            any |= l;
         }

         if (!any) {
            continue;
         }

         int[] ground = new int[256];
         java.util.Arrays.fill(ground, Integer.MIN_VALUE);
         for (ChunkWork.Column c : work.columns) {
            ground[(c.x() - this.x0) * 16 + c.z() - this.z0] = c.y();
         }

         TriPredicate leftover = (x, y, z) -> {
            int lx = x - this.x0;
            int lz = z - this.z0;
            return lx >= 0 && lz >= 0 && lx < 16 && lz < 16 && left[lx * 16 + lz] && y > ground[lx * 16 + lz];
         };
         work.blocks.removeIf(b -> b.material() != Material.WATER && leftover.test(b.x(), b.y(), b.z()));
         work.things.removeIf(t -> leftover.test(t.x(), t.y(), t.z()));
         work.boards.removeIf(b -> leftover.test(b.x(), b.y(), b.z()));
         work.signs.removeIf(t -> leftover.test(t.x(), t.y(), t.z()));
         java.util.function.BiPredicate<Integer, Integer> mine = (x, z) -> {
            int lx = x - this.x0;
            int lz = z - this.z0;
            return lx >= 0 && lz >= 0 && lx < 16 && lz < 16 && owned[lx * 16 + lz];
         };
         java.util.function.BiPredicate<Integer, Integer> whole = (x, z) -> mine.test(x, z) && under[(x - this.x0) * 16 + z - this.z0] == Integer.MIN_VALUE;
         TriPredicate taken = (x, y, z) -> mine.test(x, z) && y >= under[(x - this.x0) * 16 + z - this.z0];
         work.columns.removeIf(c -> whole.test(c.x(), c.z()));
         work.blocks.removeIf(b -> taken.test(b.x(), b.y(), b.z()));
         work.things.removeIf(t -> taken.test(t.x(), t.y(), t.z()));
         work.boards.removeIf(b -> taken.test(b.x(), b.y(), b.z()));
         work.signs.removeIf(t -> taken.test(t.x(), t.y(), t.z()));
         work.templates.removeIf(t -> mine.test(t.x(), t.z()));
         work.maps.removeIf(m -> mine.test(m.x(), m.z()));
         work.trees.removeIf(t -> mine.test(t.x(), t.z()));
         ChunkWork laid = new ChunkWork(work.chunkX, work.chunkZ);
         castle.template.place(castle.placing.ox(), castle.base, castle.placing.oz(), castle.placing.turn(), laid);
         // (1o.12: and a laid column inside the wall with the land's own top (the template's NATURAL: sand on a sandy slope) is
         // the yard's grass.)
         laid.columns.stream().filter(c -> whole.test(c.x(), c.z()))
            .map(c -> c.top() == Material.NATURAL && Shapes.inside(castle.line, c.x() + 0.5, c.z() + 0.5)
               ? new ChunkWork.Column(c.x(), c.z(), c.y(), Material.GRASS, c.fill()) : c)
            .forEach(work.columns::add);
         // 1o.12 (the user: "sand blocks inside castle, fix that"; town #32's castle on a sandy slope, a natural dune left
         // standing between its buildings): a column inside the castle's wall that the template lays no ground for was left with
         // the land's own ground, its sand and its height. The ground inside the wall is the castle's: the yard's level, grass.
         java.util.Set<Long> laidAt = new java.util.HashSet<>();
         for (ChunkWork.Column c : laid.columns) {
            laidAt.add(((long)c.x() << 32) ^ (c.z() & 0xffffffffL));
         }

         int yard = castle.base + castle.template.yard();
         for (int lx = 0; lx < 16; lx++) {
            for (int lz = 0; lz < 16; lz++) {
               int x = this.x0 + lx;
               int z = this.z0 + lz;
               if (whole.test(x, z) && Shapes.inside(castle.line, x + 0.5, z + 0.5) && !laidAt.contains(((long)x << 32) ^ (z & 0xffffffffL))) {
                  work.columns.add(new ChunkWork.Column(x, z, yard, Material.GRASS, false));
               }
            }
         }

         // (Its carpets in the lord's colour it was made with, the runners, in the settlement's: its flags' colour.)
         int lord = castle.template.lord();
         int colour = this.colour();
         // (In the world where the mod carries the castle's NBT (CASTLE_NBT; the user's pick of 2026-11-05, "Castles become
         // NBT like mansions": ChatGPT's interiors come back in it): the NBT on the columns the castle owns, its yard at the
         // castle's level, its lord's cloth recoloured as it is laid; of the old way's blocks only the roofing chosen for the
         // town, laid over it.)
         java.util.function.Predicate<String> carried = CastleBlocks.CASTLE_NBT;
         int[] row = carried != null ? CastleBlocks.nbtRow(castle.template.name) : null;
         if (row != null && this.b.style.walls() != Style.DARK && carried.test(castle.template.name)) {
            int turn = castle.placing.turn();
            List<ChunkWork.Block> check = CastleBlocks.CASTLE_CHECK ? new ArrayList<>() : null;
            for (ChunkWork.Block b : laid.blocks) {
               if (!mine.test(b.x(), b.z())) {
                  continue;
               }

               ChunkWork.Block r = roofed(castle, b);
               if (r != b) {
                  work.blocks.add(r);
               }

               if (check != null) {
                  check.add(flownBlock(r.material() == Material.CARPET && r.facing() == lord
                     ? new ChunkWork.Block(r.x(), r.y(), r.z(), r.material(), r.shape(), colour) : r, colour));
               }
            }

            work.castles.add(new ChunkWork.CastlePiece("settlements2_prebuilt:castle/" + castle.template.name, castle.placing.ox(), castle.base - row[3],
               castle.placing.oz(), turn, castle.template.w(turn), castle.template.d(turn), owned, under, colour, check));
            continue;
         }

         laid.blocks.stream().filter(b -> mine.test(b.x(), b.z()))
            .map(b -> b.material() == Material.CARPET && b.facing() == lord ? new ChunkWork.Block(b.x(), b.y(), b.z(), b.material(), b.shape(), colour) : b)
            .map(b -> roofed(castle, b))
            .forEach(work.blocks::add);
         laid.things.stream().filter(t -> mine.test(t.x(), t.z())).forEach(work.things::add);
         laid.boards.stream().filter(b -> mine.test(b.x(), b.z())).forEach(work.boards::add);
      }
   }

   /** Whether a block (x, y, z) is the castle's. */
   /**
    * The chunk's columns (x * 16 + z) where the town's own castle wall stands on a templated castle's line but the template
    * does not take the whole column: within a castle-wall tower's reach (its radius and 2, the cone's eaves) or a castle-wall
    * piece's (its half and 1, the merlons), never within 1 of one of the town's other walls' pieces.
    */
   private boolean[] castleLeftovers(Castles castle) {
      boolean[] out = new boolean[256];
      List<double[]> line = new ArrayList<>(castle.line);
      line.add(castle.line.get(0));
      List<WallLayout.Piece> own = new ArrayList<>();
      List<WallLayout.Piece> town = new ArrayList<>();
      for (WallLayout.Piece p : this.b.walls.pieces) {
         double reach = p.half() + 2.0;
         if (Math.max(p.ax(), p.bx()) + reach < this.x0 || Math.min(p.ax(), p.bx()) - reach > this.x0 + 16
            || Math.max(p.az(), p.bz()) + reach < this.z0 || Math.min(p.az(), p.bz()) - reach > this.z0 + 16) {
            continue;
         }

         boolean on = Shapes.polyline((p.ax() + p.bx()) / 2.0, (p.az() + p.bz()) / 2.0, line) < 1.5;
         (on ? own : town).add(p);
      }

      List<WallLayout.Tower> towers = new ArrayList<>();
      for (WallLayout.Tower t : this.b.walls.towers) {
         double reach = t.radius() + 3.0;
         if (t.x() + reach >= this.x0 && t.x() - reach <= this.x0 + 16 && t.z() + reach >= this.z0 && t.z() - reach <= this.z0 + 16
            && Shapes.polyline(t.x(), t.z(), line) <= 2.5) {
            towers.add(t);
         }
      }

      if (own.isEmpty() && towers.isEmpty()) {
         return out;
      }

      for (int lx = 0; lx < 16; lx++) {
         for (int lz = 0; lz < 16; lz++) {
            int x = this.x0 + lx;
            int z = this.z0 + lz;
            if (castle.owns(x, z) && castle.townUnder(x, z) == Integer.MIN_VALUE) {
               continue;
            }

            out[lx * 16 + lz] = leftover(towers, own, town, x + 0.5, z + 0.5);
         }
      }

      return out;
   }

   /**
    * Whether the town's own castle wall's blocks at (cx, cz) give way to a templated castle (see castleLeftovers): within a
    * castle-wall tower's reach or a castle-wall piece's, never within 1 of one of the town's other walls' pieces.
    */
   static boolean leftover(List<WallLayout.Tower> towers, List<WallLayout.Piece> own, List<WallLayout.Piece> town, double cx, double cz) {
      boolean hit = false;
      for (WallLayout.Tower t : towers) {
         hit |= Fast.hypot(cx - t.x(), cz - t.z()) <= t.radius() + 2.0;
      }

      for (WallLayout.Piece p : own) {
         hit |= segment(cx, cz, p) <= p.half() + 1.0;
      }

      for (WallLayout.Piece p : town) {
         hit &= segment(cx, cz, p) > p.half() + 1.0;
      }

      return hit;
   }

   /**
    * Every column a templated castle's template must carry outside its line (LIST-31 1c.12, the user: "something cutt off
    * parts of these towers"): where the town's castle wall gives way to it in the world (`leftover`), so a tower on the
    * line the town-less build stood elsewhere is kept whole from the full build, not cut down the line by both.
    */
   static java.util.Set<Long> leftovers(WallLayout walls, List<double[]> wall) {
      List<double[]> line = new ArrayList<>(wall);
      line.add(wall.get(0));
      List<WallLayout.Piece> own = new ArrayList<>();
      List<WallLayout.Piece> town = new ArrayList<>();
      for (WallLayout.Piece p : walls.pieces) {
         (Shapes.polyline((p.ax() + p.bx()) / 2.0, (p.az() + p.bz()) / 2.0, line) < 1.5 ? own : town).add(p);
      }

      List<WallLayout.Tower> towers = new ArrayList<>();
      for (WallLayout.Tower t : walls.towers) {
         if (Shapes.polyline(t.x(), t.z(), line) <= 2.5) {
            towers.add(t);
         }
      }

      java.util.Set<Long> out = new java.util.HashSet<>();
      for (WallLayout.Tower t : towers) {
         int r = (int)Math.ceil(t.radius() + 2.0);
         for (int x = (int)Math.floor(t.x()) - r; x <= (int)Math.floor(t.x()) + r; x++) {
            for (int z = (int)Math.floor(t.z()) - r; z <= (int)Math.floor(t.z()) + r; z++) {
               if (!Shapes.inside(wall, x + 0.5, z + 0.5) && leftover(towers, own, town, x + 0.5, z + 0.5)) {
                  out.add(((long)x << 32) ^ (z & 0xffffffffL));
               }
            }
         }
      }

      return out;
   }

   /** How far a point is from a wall piece's middle line. */
   private static double segment(double x, double z, WallLayout.Piece p) {
      double dx = p.bx() - p.ax();
      double dz = p.bz() - p.az();
      double len2 = dx * dx + dz * dz;
      double t = len2 < 1e-9 ? 0.0 : Math.max(0.0, Math.min(1.0, ((x - p.ax()) * dx + (z - p.az()) * dz) / len2));
      return Fast.hypot(x - p.ax() - dx * t, z - p.az() - dz * t);
   }

   private interface TriPredicate {
      boolean test(int x, int y, int z);
   }

   /**
    * A template's roof block in its castle's own roofing (the user's PN-3 picks: one of four in temperate lands, dark
    * prismarine for half the harbour towns' castles), its patterned slate's every third course in blackstone (P11).
    */
   static ChunkWork.Block roofed(Castles castle, ChunkWork.Block b) {
      Material made = castle.template.roofing();
      Material m = b.material();
      boolean roof = m == made || made == Material.ROOF_DARK && m == Material.ROOF_BLACKSTONE && castle.template.climate == Style.Climate.TEMPERATE;
      if (!roof || made == castle.roof && castle.template.climate != Style.Climate.TEMPERATE) {
         return b;
      }

      boolean patterned = castle.roof == Material.ROOF_DARK && castle.template.climate == Style.Climate.TEMPERATE;
      Material to = patterned && Math.floorMod(b.y() - castle.base, 3) == 2 ? Material.ROOF_BLACKSTONE : castle.roof;
      return to == m ? b : new ChunkWork.Block(b.x(), b.y(), b.z(), to, b.shape(), b.facing());
   }

   /** A roadside inn's hamlet's archetype (Waystations.plan). */
   static final String WAYSTATION = "settlements2:waystation";
   /** A lighthouse's plan's archetype (Lighthouses.plan). */
   static final String LIGHTHOUSE = "settlements2:lighthouse";

   /**
    * 1m.73 (the user's screenshots of 2026-11-20, "taverns should get the ground block that is underneath them", "roadside
    * inns should get the ground blocks as watever is underneath them ... they are getting grass blocks even though they have
    * sand for ground"; the user's pick "C: Inns and taverns only"): whether a lot's grass is laid as the land's own ground.
    */
   static boolean ownGround(CityPlan.Plot plot) {
      // (LIST-40 1n.12: and a stable, the user's "road side inn" by a town's gate road: in the save on grass in the desert.)
      return "inn".equals(plot.landmark()) || "tavern".equals(plot.landmark())
         || com.settlements2.core.city.fabric.Countryside.ROAD_SITES.get() && "stable".equals(plot.landmark());
   }

   // ------------------------------------------------------------------ the plan's own columns

   /** 1o.9: the lot cells on a wall's middle ledge (planted in steps). */
   private final boolean[] pledge = new boolean[18 * 18];

   /**
    * 1o.9 (the user's pick "Cap at 6, stepped wall": "some structure terrain adaptations are also making these wied blocky
    * terrain"): a building lot's retaining wall of LEDGE_FROM blocks or more is built in two steps with a planted ledge. The
    * lot's outermost row of plain ground (no building, no house on it) is let down half the wall's height, so the wall is two
    * faces with a grass ledge between them. The wall is read from the plan's levels beside the cell (GroundPlan.target: the
    * lots' and the streets' own), the same in every chunk.
    */
   private void ledge(int c, int x, int z, double px, double pz, int p, CityPlan.Plot plot, boolean flight) {
      // (Not a building's ground, a path's, a garden's rows or pool, a field's croft, a great building's yard.)
      boolean plain = this.ptop[c] == Material.GRASS || this.ptop[c] == Material.YARD_PAVING;
      if (!GroundPlan.FOLLOW_LAND.get() || flight || castleLot(plot) || this.pmoat[c] || this.pfoot[c] || this.pbuilt[c] || this.pround[c] != null || !plain
         || this.pgarden[c] != 0 || this.plgarden[c] > 0 || this.pcroft[c] != null
         || this.b.marketTiers.containsKey(p) || this.b.onRamp(p) || Shapes.edge(px, pz, plot.outline()) >= 1.0) {
         return;
      }

      if (plot.footprint() != null && plot.footprint().size() >= 3 && Shapes.edge(px, pz, plot.footprint()) < 2.0) {
         return;
      }

      int low = this.py[c];
      int high = this.py[c];
      for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
         double qx = px + d[0];
         double qz = pz + d[1];
         if (!Shapes.inside(plot.outline(), qx, qz) && this.ground.covers(qx, qz) && this.ground.kind(qx, qz) != GroundPlan.WATER) {
            int q = (int)Math.round(this.ground.target(qx, qz));
            low = Math.min(low, q);
            high = Math.max(high, q);
         }
      }

      // (Raised over its neighbour: let down half the wall; sunk under it: raised half, the face then the ledge's own.)
      int drop = this.py[c] - low;
      int rise = high - this.py[c];
      if (Math.max(drop, rise) >= GroundPlan.LEDGE_FROM) {
         this.py[c] += drop >= rise ? -(drop / 2) : rise / 2;
         this.ptop[c] = Material.GRASS;
         this.pledge[c] = true;
      }
   }

   /** Border-grid cell (i, j) is block (x0 - 1 + i, z0 - 1 + j): its planned height and surface, if the plan fixes it. */
   private void planned(int i, int j) {
      int x = this.x0 - 1 + i;
      int z = this.z0 - 1 + j;
      int c = i * 18 + j;
      this.pkind[c] = NONE;
      this.pgarden[c] = 0;
      this.plgarden[c] = 0;
      this.pcroft[c] = null;
      this.pown[c] = false;
      this.pway[c] = null;
      this.pbare[c] = false;
      this.pgap[c] = false;
      this.pledge[c] = false;
      double px = x + 0.5;
      double pz = z + 0.5;
      if (!this.ground.covers(px, pz) || this.ground.kind(px, pz) == GroundPlan.WATER) {
         return;
      }

      if (this.ground.ramp(px, pz)) {
         // The way up to a castle's gate: street, over whatever lot it crosses; its grand stair and cart ramp (castle
         // step G2, CastleWay) in their own heights and stone.
         CastleWay.Spot way = CastleWay.at(this.ground, px, pz);
         this.pkind[c] = STREET;
         this.pway[c] = way;
         this.py[c] = way != null ? CastleWay.height(this.ground, way, px, pz) : (int)Math.round(this.ground.target(px, pz));
         this.ptop[c] = way != null ? CastleWay.surface(way) : this.village ? Material.DIRT_PATH : Material.COBBLE;
         return;
      }

      if (this.ground.onBend(px, pz)) {
         // A castle way's bend on to the town's street (1d.7, GroundPlan.Builder.bend): street, over the castle's own land.
         this.pkind[c] = STREET;
         this.py[c] = this.streetLevel(x, z);
         this.ptop[c] = this.paving(px, pz);
         return;
      }

      int pastFoot = this.pastFoot(x, z);
      if (pastFoot != Integer.MIN_VALUE) {
         // The way's floor on past its foot to the street over the castle's land (CastleWay.PAST): no ditch between.
         this.pkind[c] = STREET;
         this.py[c] = pastFoot;
         this.ptop[c] = this.village ? Material.DIRT_PATH : Material.COBBLE;
         return;
      }

      int[] plots = this.b.plots(Math.floorDiv(x, 16), Math.floorDiv(z, 16));
      for (int p : plots) {
         CityPlan.Plot plot = this.plan.plots().get(p);
         if (!Shapes.inside(plot.outline(), px, pz)) {
            continue;
         }

         // (1m.77: where the castle ward's demesne fields (CastleSpare) lie over its citadel's lot, the ground is the field's.)
         if ("citadel".equals(plot.landmark()) && this.demesneAt(plots, px, pz)) {
            continue;
         }

         int terrace = this.ground.terrace(p);
         if (terrace == Integer.MIN_VALUE && this.ground.bed(px, pz)) {
            // A field's end in a moat town's flattened band (0s.10, GroundPlan.moatBed): level grass, the moat through it.
            this.pkind[c] = STREET;
            this.py[c] = (int)Math.round(this.ground.target(px, pz));
            this.ptop[c] = Material.GRASS;
            return;
         }

         if (terrace == Integer.MIN_VALUE && BuildPlan.FARM_USES.contains(plot.use()) && this.b.farDistance(plot) > this.b.farCut()) {
            return; // (a big hot settlement's farthest farm: left to the desert, 0t.25)
         }

         if (terrace == Integer.MIN_VALUE) {
            // Farmland: the land as it is; a field is ploughed and sown (see column), but for a strip of grass round it,
            // a block wide, so the walk between two fields is two (user, 2026-10-14: "every path at least 2 blocks wide").
            this.pfield[c] = "field".equals(plot.use()) && Shapes.edge(px, pz, plot.outline()) >= FIELD_STRIP ? plot : null;
            this.pedge[c] = "field".equals(plot.use()) && this.pfield[c] == null;
            this.pstrip[c] = "field".equals(plot.use()) ? plot : null;
            this.pland[c] = "pasture".equals(plot.use()) || "orchard".equals(plot.use()) || "vineyard".equals(plot.use()) || "woodlot".equals(plot.use())
               ? plot : null;
            return;
         }

         this.pkind[c] = LOT;
         this.pbare[c] = plot.footprint() == null && plot.landmark() == null && (plot.sheds() == null || plot.sheds().isEmpty());
         this.pown[c] = ownGround(plot);
         // (A lot in a moat town's flattened band at the band's level, not its own terrace: GroundPlan.moatBed.)
         this.py[c] = this.b.moatPlots.contains(p) && this.ground.bed(px, pz) ? (int)Math.round(this.ground.target(px, pz)) : terrace;
         // (A steep market's flight between its tiers, MarketTiers: the column to its stair's foot or its wall's top, of stone
         // brick, below.)
         Integer flightTop = this.flightTop(p, x, z);
         if (flightTop != null) {
            this.py[c] = flightTop;
         }
         // (1n.13: with the ring the slope's cells reach past the castle's land, its edge's and round it: only the castle's
         // own lots slope, never another lot by it. Its own: in its ward or its citadel, or standing on its land, as the
         // demesne's gardens inside the castle's ward line: held flat they stood at the lawn's height over the water, the
         // 1m.13 cliff again, CastleShoreTest 319 -> 520 columns 6+ over the water until they sloped too.)
         double shore = GroundPlan.SHORE_RING.get() && !castleLot(plot) && !this.onCastleGround(px, pz) ? Double.NaN : this.ground.shore(px, pz);
         if (!Double.isNaN(shore) && shore < this.py[c] - 0.5) {
            // 1m.13: a castle's land by the water slopes down to it (GroundPlan.shore), grass, nothing built on it.
            this.pkind[c] = EASED;
            this.py[c] = (int)Math.round(shore);
            this.ptop[c] = Material.GRASS;
            return;
         }
         if (this.b.moatPlots.contains(p)) {
            // A lot in a moat's way: its level ground, grass, no building (the moat runs through it).
            this.ptop[c] = Material.GRASS;
            this.pround[c] = null;
            this.pmoat[c] = true;
            // (But a castle's land inside the town's wall keeps its forecourt garden (1b.7): the moat runs only outside the
            // wall, and the castle's lot, reaching out into the moat's band, made all of it a moat lot, bare grass.)
            if (CastleWalls.prebuilt() && "castle".equals(plot.ward()) && this.outerWall != null && Shapes.inside(this.outerWall, px, pz)) {
               this.layCourt(c, this.courtOf(px, pz), x, z);
            }

            return;
         }

         this.ptop[c] = flightTop != null ? Material.BANK_WALL : this.lotSurface(p, plot, px, pz);
         // A great building's yard in a capital or a city: its garden (G-1 to G-7): the path gravel, the pool water, the
         // fountain's spout a stone block.
         if (this.ptop[c] == Material.GRASS && Garden.wanted(plot, this.plan.tier())) {
            int role = this.garden(p).role(x, z);
            this.pgarden[c] = p + 1;
            this.ptop[c] = role == Garden.PATH ? Material.GRAVEL : role == Garden.BASIN ? Material.WATER : role == Garden.SPOUT ? Material.WALL : Material.GRASS;
         }

         // A garden lot's garden (the 29th list's 1a.8, LotGarden): its walks gravel (trodden earth in a kitchen garden), its
         // rows farmland, the rest grass.
         if (this.ptop[c] == Material.GRASS && this.pgarden[c] == 0 && LotGarden.wanted(plot)) {
            LotGarden g = this.lotGarden(p);
            int role = g.role(x, z);
            this.plgarden[c] = p + 1;
            this.ptop[c] = role == Garden.PATH ? (g.kind == LotGarden.PLEASURE ? Material.GRAVEL : Material.DIRT_PATH)
               : role == LotGarden.ROW_PATH ? Material.DIRT_PATH : role == LotGarden.DITCH ? Material.WATER
               : role == LotGarden.VEG_A || role == LotGarden.VEG_B || role == LotGarden.VEG_C || role == LotGarden.GRAIN ? Material.FARMLAND : Material.GRASS;
         }

         // A castle's land outside its wall, in the world (the templates' castles): grass and its forecourt garden, not
         // paved (the user's 30th list, 1b.6 and 1b.7: `Forecourt`); inside the wall the castle's yard stays paved.
         if (this.ptop[c] == Material.GRASS && this.pgarden[c] == 0 && CastleWalls.prebuilt() && "castle".equals(plot.ward())) {
            this.layCourt(c, this.courtOf(px, pz), x, z);
         }

         // Paved ground (the user's 0s.19, docs/GROUND.md): the rich wards of towns, cities and capitals, the castle and the
         // military wards are stone-paved where they are open; every other lot keeps the land's own surface, gardens grass.
         if (this.ptop[c] == Material.GRASS && this.pgarden[c] == 0 && this.plgarden[c] == 0 && paved(plot, this.plan.tier())) {
            this.ptop[c] = Material.YARD_PAVING;
         }

         // The spare grass of a lot with a building on it, in a walled settlement (1a.8 step 2, LotGarden.SPARE).
         // A lot by the fields: its spare ground the field's (1m.24, croft), before the spare ground's garden.
         if (this.ptop[c] == Material.GRASS && this.pgarden[c] == 0 && this.plgarden[c] == 0) {
            this.pcroft[c] = this.croft(p, plot, px, pz);
            this.pcroftMill[c] = this.pcroft[c] != null && MILL_SOWN.get() && "windmill".equals(plot.landmark());
         }

         if (this.ptop[c] == Material.GRASS && this.pgarden[c] == 0 && this.plgarden[c] == 0 && this.pcroft[c] == null && LotGarden.spareWanted(plot, this.outerWall != null)) {
            this.plgarden[c] = -1 - p;
         }

         this.pfoot[c] = Houses.builds(plot) && !this.b.onRamp(p) && Shapes.inside(plot.footprint(), px, pz);
         this.pbuilt[c] = plot.footprint() != null && Prebuilt.has(plot.landmark()) && Shapes.inside(plot.footprint(), px, pz);
         this.pround[c] = this.ptop[c] == Material.FOUNDATION_LANDMARK && "wizard_tower".equals(plot.landmark()) ? plot.footprint() : null;
         this.ledge(c, x, z, px, pz, p, plot, flightTop != null);
         return;
      }

      // Street: the plan's street ground, and (user, 2026-10-14: "paths inside big settlements seams to be very broken
      // up", the lanes between houses) any block off the lots on a lane's or a street's line: the plan's grid is two
      // blocks, and a lane's block whose nearest grid point fell in a lot was left as bare land, the lane in dashes.
      if (this.ground.kind(px, pz) == GroundPlan.STREET || this.ground.kind(px, pz) != GroundPlan.FARM && this.onWay(px, pz)) {
         // 1m.76 (the user's pick of 2026-11-21, B, "Stone wall + flight"): a street's bank, the ground between a street
         // held over a lot and that lot, carried at the lot's level, grass, under the street's wall (steps: BANK_WALL and
         // its parapet), no stairs on it.
         double bank = this.ground.bank(px, pz);
         if (!Double.isNaN(bank)) {
            this.pkind[c] = EASED;
            this.py[c] = (int)Math.round(bank);
            this.ptop[c] = Material.GRASS;
            return;
         }

         // 1n.13 (SHORE_RING): the castle's own open ground off every way (its lawn between its lots) slopes to the water
         // with its lots (GroundPlan.shore); held at the lawn's level it stood as a wall over the slope beside it.
         int level = this.streetLevel(x, z);
         double shore = GroundPlan.SHORE_RING.get() && !this.onWay(px, pz) && this.onCastleGround(px, pz) ? this.ground.shore(px, pz) : Double.NaN;
         if (!Double.isNaN(shore) && shore < level - 0.5) {
            this.pkind[c] = EASED;
            this.py[c] = (int)Math.round(shore);
            this.ptop[c] = Material.GRASS;
            return;
         }

         this.pkind[c] = STREET;
         this.py[c] = level;
         this.ptop[c] = this.paving(px, pz);
         // (Off the lanes and streets, the ground round the lots: caveGround asks the rest, LIST-40 1n.6.)
         this.pgap[c] = this.ground.kind(px, pz) == GroundPlan.STREET;
         // (A castle way's avenue on across a town square: its hedge, lamps and flowers, the bed on grass; the user's
         // 33rd list, 1e.5, "no garden for castle gate path", pick "Hedges and flower beds".)
         if (CastleWalls.prebuilt() && this.byCastleGate(px, pz)) {
            this.pgap[c] = false;
            int court = this.courtOf(px, pz);
            int role = court < 0 ? Garden.YARD : this.court(court).streetRole(x, z);
            if (role == Garden.HEDGE || role == Garden.LAMP || role == Garden.BED) {
               this.pgarden[c] = -1 - court;
               this.ptop[c] = role == Garden.BED ? Material.GRASS : this.ptop[c];
            }
         }
      }
   }

   // ------------------------------------------------------------------ door landings

   /** A door's landing (0y.9): so many blocks straight out level with its floor; the most it raises or lowers the street. */
   static final int LANDING = 3;
   static final int LANDING_RISE = 2;

   /**
    * A street block's height: the plan's, or the landing's before a house door over it (see landingAt), where that is
    * no more than LANDING_RISE off and leaves no step over two to the street beside it.
    */
   private int streetLevel(int x, int z) {
      int target = (int)Math.round(this.ground.target(x + 0.5, z + 0.5));
      int landing = this.landingAt(x, z);
      if (landing == Integer.MIN_VALUE || Math.abs(landing - target) > LANDING_RISE) {
         return target;
      }

      for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
         int nx = x + d[0];
         int nz = z + d[1];
         if (this.ground.kind(nx + 0.5, nz + 0.5) == GroundPlan.STREET && this.owner(nx, nz) == -1 && this.landingAt(nx, nz) != landing
            && Math.abs((int)Math.round(this.ground.target(nx + 0.5, nz + 0.5)) - landing) > 2) {
            return target;
         }
      }

      return landing;
   }

   /**
    * The floor of the house door whose landing covers street block (x, z), or MIN_VALUE where none does (the user's
    * 0y.9, LIST-27: "there should be atleast 3 block ground near a structure door that is flat"; their pick "3x3 at
    * each door": three wide, LANDING deep, the street's slope left round it). From the plan alone (the door is the one
    * the house is built with), so the chunks on either side of a border agree.
    */
   private int landingAt(int x, int z) {
      // (Asked of street blocks only, a lane's between lots too; never a castle's way.)
      if (this.ground.ramp(x + 0.5, z + 0.5)) {
         return Integer.MIN_VALUE;
      }

      for (int cx = Math.floorDiv(x - LANDING - 2, 16); cx <= Math.floorDiv(x + LANDING + 2, 16); cx++) {
         for (int cz = Math.floorDiv(z - LANDING - 2, 16); cz <= Math.floorDiv(z + LANDING + 2, 16); cz++) {
            for (int p : this.b.plots(cx, cz)) {
               int[] l = this.landing(p);
               if (l.length == 0) {
                  continue;
               }

               int rx = x - l[0];
               int rz = z - l[1];
               int along = rx * l[2] + rz * l[3];
               int across = rx * Math.abs(l[3]) + rz * Math.abs(l[2]);
               if (along >= 0 && along < LANDING && across >= l[5] && across <= l[6]) {
                  return l[4];
               }
            }
         }
      }

      return Integer.MIN_VALUE;
   }

   /**
    * House p's door landing {x, z, dx, dz, floor, from, to}: its first block out of the door, the way out, the door's
    * floor and its span across (from the door's block); empty where it has none (no house of ours, a trade's template,
    * a door with no path). Worked out once (BuildPlan.landings).
    */
   private int[] landing(int p) {
      return this.b.landings.computeIfAbsent(p, k -> {
         CityPlan.Plot plot = this.plan.plots().get(p);
         int base = this.ground.terrace(p);
         if (!Houses.builds(plot) || plot.footprint() == null || base == Integer.MIN_VALUE || this.b.moatPlots.contains(p) || this.b.onRamp(p)) {
            return new int[0];
         }

         Houses.Around around = this.around(p);
         if (TradeBuildings.placed(this.b, p, plot, base, around) != null) {
            return new int[0];
         }

         int[] corner = new int[2];
         Houses.Door door = Houses.doorOf(plot, base, around, corner);
         if (door == null && this.b.doors.get(p) != null) {
            // (A door with no path to the street is built all the same: its landing too.)
            door = this.b.doors.get(p);
            double[] box = Shapes.box(plot.footprint());
            corner[0] = (int)Math.floor(box[0]);
            corner[1] = (int)Math.floor(box[1]);
         }

         if (door == null || door.i() < 0) {
            return new int[0];
         }

         int dx = door.facing() == 1 ? 1 : door.facing() == 3 ? -1 : 0;
         int dz = door.facing() == 2 ? 1 : door.facing() == 0 ? -1 : 0;
         // (Three wide round the door's block; a two-wide door's other leaf inside it, a block more that way.)
         int from = door.width() == 2 && door.side() < 0 ? -2 : -1;
         int to = door.width() == 2 && door.side() > 0 ? 2 : 1;
         return new int[]{corner[0] + door.i() - 1 + dx, corner[1] + door.j() - 1 + dz, dx, dz, base, from, to};
      });
   }

   /** On a lane's line (LANE_HALF either side) or a street's (STREET_HALF). */
   private boolean onWay(double px, double pz) {
      for (List<double[]> lane : this.lanes) {
         if (Shapes.polyline(px, pz, lane) <= LANE_HALF) {
            return true;
         }
      }

      for (List<double[]> s : this.arteries) {
         if (Shapes.polyline(px, pz, s) <= STREET_HALF) {
            return true;
         }
      }

      return false;
   }

   /** A torch on the battlements this many blocks apart along a wall (the user's 0t.11: "like every 12 blocks"). */
   static final int TORCH_EVERY = 12;
   /** Per-thread switch for tests (on in the world): LIST-41 1o.20's whole parapet under a tower's roof, regular crenels without one. */
   static final ThreadLocal<Boolean> CROWN_FIX = ThreadLocal.withInitial(() -> true);

   /** How far either side of a lane's and a street's line their ground reaches at least (blocks). */
   static final double LANE_HALF = 1.3;
   static final double STREET_HALF = 2.5;

   /** The wards whose open ground is stone-paved (0s.19): the rich ones from towns up, the castle's and the military's. */
   static boolean paved(CityPlan.Plot plot, String tier) {
      String ward = plot.ward();
      return "castle".equals(ward) || "military".equals(ward) || Houses.RICH.contains(ward) && Houses.PLINTH_TIERS.contains(tier);
   }

   private Material lotSurface(int p, CityPlan.Plot plot, double px, double pz) {
      // A pillagers' camp (M8): the ground round the fire trodden, under the tents and the lookout coarse dirt.
      if ("camp".equals(plot.ward())) {
         // (A buried stash shows nothing.)
         if ("stash".equals(plot.use())) {
            return Material.GRASS;
         }

         // (A pirates' or pillagers' building from a template lays its own floor: the land's own ground round it, not a
         // coarse-dirt pad; the 35th list's 1g.31, "exterior or piraate structures should be watever the ground is".)
         if (Prebuilt.has(plot.landmark())) {
            return Material.NATURAL;
         }

         return "campfire".equals(plot.use()) ? Material.DIRT_PATH
            : plot.footprint() != null && Shapes.inside(plot.footprint(), px, pz) ? Material.YARD_COARSE : Material.GRASS;
      }

      // (A castle's court: its castle stands there, `Castles`; no placeholder footprint, no sheds.)
      if ("citadel".equals(plot.landmark())) {
         return Material.GRASS;
      }

      // (A windmill's and an arena's footprint is the whole sweep of its sails or its oval, out in the fields since
      // 2026-10-29: grass round the building, which lays its own plinth; a stone floor 60 blocks wide looked wrong.)
      if ("windmill".equals(plot.landmark()) || "arena".equals(plot.landmark())) {
         return Material.GRASS;
      }

      // (A shop or workshop built from its trade's template: grass, the template laying its own floor over it; no
      // foundation where our house and its sheds would have stood.)
      if (TradeBuildings.placed(this.b, p, plot, this.ground.terrace(p), this.around(p)) != null) {
         return Material.GRASS;
      }

      // (A lot on a castle's way left a yard, `BuildPlan.onRamp`: no foundation or placeholder outline.)
      if (this.b.onRamp(p)) {
         return Material.GRASS;
      }

      // (A landmark built from its template lays its own floor: the lot's own ground round it, never a stone-brick
      // foundation over the whole footprint, which showed wherever the template is smaller than its lot or its open ground
      // was cut out; the 35th list's 1g.16, "why is the ground in the middle of the village made of stone bricks", and
      // the 34th's 1f.10.)
      if (Prebuilt.has(plot.landmark()) && LandmarkLayout.placed(this.b, p, plot, this::around) != null) {
         return Material.GRASS;
      }

      // (Nor where its template finds no fit on the lot's ground and nothing else is built there: the lot's own grass, its
      // spare-ground garden, never a bare stone-brick pad with its chiselled marker; the 38th list's 1j.35, "structure
      // foundation without a structure", the user's screenshots of 2026-11-14 evening. A FALLBACK kind keeps its
      // foundation: our own house is built on it.)
      if (Prebuilt.has(plot.landmark()) && !LandmarkLayout.FALLBACK.contains(plot.landmark())) {
         return Material.GRASS;
      }

      if (plot.footprint() != null && Shapes.inside(plot.footprint(), px, pz)) {
         return plot.landmark() != null ? Material.FOUNDATION_LANDMARK : Material.FOUNDATION;
      }

      // (A market square's stall pads keep the square's paving: 1n.7, the user: "market sqaures have (i think foundation of
      // them) around, remove those, right now the door is obstructed and cant be entered". The pad's foundation edge carried
      // a ring of marker planks a block up, which shut the stall's door in; the stall lays its own floor on the paving.)
      if (OLD_STALL_PADS.get() || !"market".equals(plot.landmark())) {
         for (List<double[]> shed : plot.sheds()) {
            if (Shapes.inside(shed, px, pz)) {
               return Material.FOUNDATION;
            }
         }
      }

      // A village's green: grass, a dirt path round its edge and a cross of them through its middle to the well (the
      // user's answer of 2026-10-18, "grass, not paving").
      if ("village_green".equals(plot.landmark())) {
         return Commons.path(plot.outline(), Shapes.centre(plot.outline()), px, pz) ? Material.DIRT_PATH : Material.GRASS;
      }

      if ("landmark".equals(plot.use()) && plot.footprint() == null) {
         return Material.PAVING; // a market square
      }

      return Material.GRASS;
   }

   private Material paving(double px, double pz) {
      Material m = paving(px, pz, this.plan.squares(), this.arteries, this.castles, this.forts, this.outerWall, this.lanes, this.roads, this.village,
         this.camp);
      // (Outside the walls a farm track is a dirt path a lane wide, R10's pick "Farm track": the town's lanes outside are not.)
      if (m == Material.GRASS) {
         for (List<double[]> t : this.tracks) {
            if (Shapes.polyline(px, pz, t) <= LANE_HALF + 0.2) {
               return Material.DIRT_PATH;
            }
         }
      }

      return m;
   }

   /** A pillagers' site's forts (on a town's plan, `camp`: the citadel's, its inner ring wall's line), none else. */
   static List<List<double[]>> forts(CityPlan plan, boolean camp) {
      List<List<double[]>> forts = new ArrayList<>();
      for (CityPlan.Wall w : camp ? plan.walls() : List.<CityPlan.Wall>of()) {
         if ("ring".equals(w.kind()) && w.line().size() >= 3) {
            forts.add(w.line());
         }
      }

      return forts;
   }

   /**
    * A street block's paving, from the squares, streets (arteries), castles, outer wall, lanes and roads given: the
    * chunk's own (those near it), or DoorPaths' (those near a building), so both read the plan the same way. `camp`: a
    * pillagers' site on a town's plan (the fortress, the citadel): its square and streets dirt paths, not cobbles (its
    * lots the camp's grass, PillagerPlanner.walled), and inside its fort (`forts`) the court's open ground grass.
    */
   static Material paving(double px, double pz, List<List<double[]>> squares, List<List<double[]>> arteries, List<List<double[]>> castles,
      List<List<double[]>> forts, List<double[]> outerWall, List<List<double[]>> lanes, List<List<double[]>> roads, boolean village, boolean camp) {
      for (List<double[]> sq : squares) {
         if (Shapes.inside(sq, px, pz)) {
            return village ? Material.GRASS : camp ? Material.DIRT_PATH : Material.PAVING;
         }
      }

      for (List<double[]> s : arteries) {
         if (Shapes.polyline(px, pz, s) <= 3.5) {
            return village || camp ? Material.DIRT_PATH : Material.COBBLE;
         }
      }

      // A castle's courtyards and ways are paved with stone bricks (0s.19), not cobbled.
      for (List<double[]> castle : castles) {
         if (Shapes.inside(castle, px, pz)) {
            return Material.YARD_PAVING;
         }
      }

      for (List<double[]> fort : forts) {
         if (Shapes.inside(fort, px, pz)) {
            return Material.GRASS;
         }
      }

      if (outerWall != null && Shapes.inside(outerWall, px, pz)) {
         // Inside the walls the streets are cobbled, the lanes between a ward's blocks dirt paths (user, 2026-10-14:
         // "instead of gravel use dirt paths for small paths").
         for (List<double[]> lane : lanes) {
            if (Shapes.polyline(px, pz, lane) <= 1.8) {
               return Material.DIRT_PATH;
            }
         }

         return camp ? Material.DIRT_PATH : Material.COBBLE;
      }

      for (List<double[]> r : roads) {
         if (Shapes.polyline(px, pz, r) <= 2.0) {
            return Material.DIRT_PATH;
         }
      }

      // 1o.6 (the user: "the road from gates to structures outside the gates are supposed to be made with dirt path block, not
      // dirt or grass block"): outside a walled town's wall every lane (GateLanes' from the gates to the buildings out there)
      // is a dirt path, not the land's grass.
      if (outerWall != null) {
         for (List<double[]> lane : lanes) {
            if (Shapes.polyline(px, pz, lane) <= LANE_HALF + 0.2) {
               return Material.DIRT_PATH;
            }
         }
      }

      return Material.GRASS;
   }

   // ------------------------------------------------------------------ the chunk's columns

   /** Water at most this deep under the plan's town ground is filled in. */
   static final int FILL_DEPTH = 12;
   /** Water at most this deep under a wall's foot (at the shore) is filled in. */
   static final int WALL_FILL_DEPTH = 4;

   /** Whether a column of the chunk is water left as it is (not filled in). */
   /**
    * Whether a block between the planned ones lies inside the town: on its levelled ground (the plan's streets and lots,
    * fully shaped; not farmland or water the plan knows of) with a planned block of the town within two blocks.
    */
   private boolean inTown(double px, double pz) {
      byte k = this.ground.covers(px, pz) ? this.ground.kind(px, pz) : GroundPlan.NATURAL;
      if (k != GroundPlan.STREET && k != GroundPlan.LOT || this.ground.weight(px, pz) < 0.99) {
         return false;
      }

      int lx = (int)Math.floor(px) - this.x0;
      int lz = (int)Math.floor(pz) - this.z0;
      for (int dx = -2; dx <= 2; dx++) {
         for (int dz = -2; dz <= 2; dz++) {
            int a = lx + dx + 1;
            int b = lz + dz + 1;
            if (a >= 0 && b >= 0 && a < 18 && b < 18 && this.pkind[a * 18 + b] != NONE && this.pkind[a * 18 + b] != MOAT) {
               return true;
            }
         }
      }

      return false;
   }

   /**
    * Whether a wall's column just over this chunk's edge is left open over the water there (as the wall's columns are in
    * their own chunk: a river's, or deeper than WALL_FILL_DEPTH under the plan). Read a block over the edge (the
    * neighbouring chunks are there in worldgen).
    */
   private boolean openOverWater(int x, int z) {
      return this.real.water(x, z) && (this.real.river(x, z) || this.planHeight(x, z) - this.real.ground(x, z) > WALL_FILL_DEPTH);
   }

   /** The stone the tide weathers by the sea (0k.22): walls, towers, their foot, retaining walls, foundations, bridges. */
   static final java.util.Set<Material> TIDE_STONE = java.util.EnumSet.of(Material.WALL, Material.WALL_DARK, Material.WALL_TOWER, Material.WALL_MOSSY, Material.RETAINING,
      Material.FOUNDATION, Material.FOUNDATION_LANDMARK, Material.BRIDGE, Material.PLINTH);
   /** What barnacles grow on by the sea (0k.22): the tide's stone, dock posts, timber and log posts, house walls, palisades. */
   static final java.util.Set<Material> BARNACLED = java.util.EnumSet.of(Material.DOCK_POST, Material.TIMBER, Material.TIMBER_POST, Material.PALISADE,
      Material.PILLAGER_STAKE, Material.HOUSE_WALL, Material.HOUSE_WALL_RICH, Material.HOUSE_WALL_POOR, Material.HOUSE_POST, Material.HOUSE_POST_RICH,
      Material.HOUSE_POST_POOR, Material.HOUSE_POST_SHOP, Material.TIDE);
   /** In percent, by height over the sea's top water block (-1 to 2): how much of the stone the tide weathers. */
   static final int[] TIDE_SHARE = {40, 50, 35, 15};
   /** In percent, by height over the sea's top water block (0 to 2): how many faces carry a barnacle. */
   static final int[] BARNACLE_SHARE = {10, 16, 8};

   /**
    * Barnacles by the sea (0k.22, the user's 14 October list, "walls and structures close to ocean water could get
    * barnacles"; the pick "tide band + fans"): on the faces of this chunk's blocks that look onto the sea's open water
    * (an ocean's, BuildPlan.sea; never a river's, a lake's or a moat's), from a block under its top water block up two
    * over it, the tide's band: stone turned to mossy cobblestone and tuff here and there, the more the lower; at the
    * waterline and a block or two above it a pale dead coral fan on the face now and then (waterlogged in the water, on
    * the docks' posts too). Only this chunk's own blocks, the faces into it.
    */
   private void barnacles() {
      if (this.b.sea.isEmpty()) {
         return;
      }

      java.util.Set<Long> taken = new java.util.HashSet<>();
      for (ChunkWork.Block k : this.blocks) {
         if (k.material() != Material.AIR && k.material() != Material.WATER) {
            taken.add(key3(k.x(), k.y(), k.z()));
         }
      }

      List<ChunkWork.Block> fans = new ArrayList<>();
      int[][] ways = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
      for (int i = 0; i < this.blocks.size(); i++) {
         ChunkWork.Block k = this.blocks.get(i);
         boolean stone = TIDE_STONE.contains(k.material());
         if (k.shape() != Material.Shape.FULL || !stone && !BARNACLED.contains(k.material())) {
            continue;
         }

         for (int w = 0; w < 4; w++) {
            int nx = k.x() + ways[w][0];
            int nz = k.z() + ways[w][1];
            int c = this.index(nx, nz);
            if (!this.wet(c, nx, nz) || this.kind[c] == MOAT || this.real.river(nx, nz) || k.y() <= this.real.ground(nx, nz)) {
               continue;
            }

            int top = this.b.seaTop(nx, nz);
            int rel = k.y() - top;
            if (top == Integer.MIN_VALUE || rel < -1 || rel > 2 || taken.contains(key3(nx, k.y(), nz))) {
               continue;
            }

            if (stone && hash(k.x(), k.y(), k.z()) < TIDE_SHARE[rel + 1]) {
               this.blocks.set(i, new ChunkWork.Block(k.x(), k.y(), k.z(), Material.TIDE, Material.Shape.FULL, k.facing()));
               stone = false;
            }

            if (rel >= 0 && hash(nx, k.y() * 7 + w, nz) < BARNACLE_SHARE[rel]) {
               taken.add(key3(nx, k.y(), nz));
               fans.add(new ChunkWork.Block(nx, k.y(), nz, Material.BARNACLE, Material.Shape.FULL, rel == 0 ? w | Material.BARNACLE_WET : w));
            }
         }
      }

      this.blocks.addAll(fans);
   }

   private boolean wet(int c, int x, int z) {
      return c >= 0 && !this.filled[c] && this.real.water(x, z);
   }

   private void column(int lx, int lz) {
      int x = this.x0 + lx;
      int z = this.z0 + lz;
      int c = lx * 16 + lz;
      this.kind[c] = NONE;
      this.filled[c] = false;
      int p = (lx + 1) * 18 + lz + 1;
      // LIST-40 1n.6: a cave's mouth and the ground round it as they lie (no field, path, pit filling or lot's ground on
      // them), a hedge round them (caveGround).
      int cave = this.caveGround(x, z, p);
      if (cave != CAVE_NONE) {
         if (cave == CAVE_HEDGE) {
            this.caveHedge(x, z);
         }

         return;
      }

      if (this.real.water(x, z)) {
         // The plan has town here (it read the land coarsely, or filled a pond): shallow water is filled in. Deep
         // water, and water the plan knows of, is never touched; nor a river's under a wall's line (user, 2026-10-14:
         // "there shouldnt be walls over a river in the first place, cos i want the river to be completely navigable":
         // its shallow edge was filled and the wall built across it). The blocks of a pond between the planned ones
         // (the strips between lots and streets) are filled up to the land's target too: left, they flooded the
         // levelled ground round them (user, 2026-10-15: "setltlements in swamps have water flwing throught the
         // settlements"; a wetland under a capital, 12023 171 7527).
         // (And a pond in a field or pasture on the town's levelled ground, far from any street or lot: the merge of
         // 2026-10-29, WetlandTest, the farm strip inside a town's wall.)
         boolean farmed = (this.pstrip[p] != null || this.pland[p] != null) && this.ground.covers(x + 0.5, z + 0.5)
            && this.ground.kind(x + 0.5, z + 0.5) == GroundPlan.LOT && this.ground.weight(x + 0.5, z + 0.5) >= 0.99;
         boolean between = this.pkind[p] == NONE && (this.inTown(x + 0.5, z + 0.5) || farmed);
         int to = between ? (int)Math.round(this.shoreTarget(x + 0.5, z + 0.5)) : this.py[p];
         // (Nor a river's under a street or lane: the way crosses it on its bridge, by the bridge rules, and the river
         // runs on beside the deck, never dammed; nor any water under a bridge's span, a pond's or a stream's that is
         // no river; the user's 0y.15 of 2026-11-02. Nor a stream the plan's land missed, Streams, but under a
         // foundation or the town wall and its towers: their "Keep streams open".)
         if (this.pkind[p] == NONE && !between || to - this.real.ground(x, z) > FILL_DEPTH || this.real.river(x, z)
            && (between || this.pkind[p] == STREET || this.walled(x + 0.5, z + 0.5)) || this.spanned(x, z) || this.b.streams.contains(Streams.key(x, z))
            && (this.pkind[p] != LOT || this.ptop[p] != Material.FOUNDATION && this.ptop[p] != Material.FOUNDATION_LANDMARK && !this.pbuilt[p])
            && !this.walled(x + 0.5, z + 0.5)) {
            return;
         }

         this.filled[c] = true;
      }

      if (this.pkind[p] != NONE) {
         this.kind[c] = this.pkind[p];
         this.y[c] = this.py[p];
         this.top[c] = this.ptop[p];
         if (this.pkind[p] == LOT && (this.ptop[p] == Material.FOUNDATION || this.ptop[p] == Material.FOUNDATION_LANDMARK)) {
            if (!this.pfoot[p]) {
               this.marker(lx, lz);
            }
         }

         if (this.pgarden[p] > 0) {
            this.gardenBlocks(x, z, this.py[p], this.garden(this.pgarden[p] - 1));
         } else if (this.pgarden[p] < 0) {
            this.gardenBlocks(x, z, this.py[p], this.court(-1 - this.pgarden[p]));
         } else if (this.plgarden[p] > 0) {
            this.lotCells.add(c);
            this.lotGardenBlocks(x, z, this.py[p], this.lotGarden(this.plgarden[p] - 1), this.lotHedge(x, z, p, this.plgarden[p] - 1));
         } else if (this.plgarden[p] < 0) {
            this.lotCells.add(c);
            this.lotGardenBlocks(x, z, this.py[p], this.spareGround(-1 - this.plgarden[p]), this.lotHedge(x, z, p, -1 - this.plgarden[p]));
         } else if (this.pcroft[p] != null) {
            // (A house lot's ground by the fields ploughed and sown as its field is, 1m.24; a door path over it takes its crop.)
            this.lotCells.add(c);
            if (this.pcroftMill[p]) {
               // (1o.1: a windmill's lot as the ring's fields: strips, a balk, a water row, a second crop; the lot's own cell kind kept.)
               // (Never a fallow one: its weeds are the grass yard the user wants gone.)
               if (FarmlandDress.cell(FarmlandDress.frame(this.pcroft[p].outline()), x + 0.5, z + 0.5) == FarmlandDress.Cell.FALLOW) {
                  this.fieldKind(c, x, z, this.py[p], this.cropKind(this.pcroft[p]));
               } else {
                  byte was = this.kind[c];
                  this.field(c, x, z, this.py[p], this.pcroft[p]);
                  this.kind[c] = was;
               }
            } else {
               this.fieldKind(c, x, z, this.py[p], this.cropKind(this.pcroft[p]));
            }
         }

         return;
      }

      double px = x + 0.5;
      double pz = z + 0.5;
      if (!this.ground.covers(px, pz)) {
         return;
      }

      int land = this.real.water(x, z) ? this.real.ground(x, z) : this.unpitted(x, z);
      boolean road = false;
      for (List<double[]> r : this.roads) {
         road |= Shapes.polyline(px, pz, r) <= 1.5;
      }

      if (!road && (this.ground.kind(px, pz) == GroundPlan.FARM || this.penRing(p, px, pz)) && !this.real.water(x, z)) {
         land = this.farmGround(land, px, pz, this.pstrip[p] != null ? this.pstrip[p] : this.pland[p]);
      }

      // (A farm yard's pad, level ground, no crop or path on it: its barn, hay stack and scarecrow are set over it.)
      CityPlan.Plot strip = this.pstrip[p];
      if (!road && strip != null && this.ground.kind(px, pz) == GroundPlan.FARM && !this.yards().isEmpty()) {
         FarmlandDress.Site pad = FarmlandDress.padAt(this.yards(), x, z);
         if (pad != null) {
            this.kind[c] = EASED;
            this.y[c] = pad.base();
            this.top[c] = Material.GRASS;
            return;
         }
      }

      // (Where the walk between two strips of a segment meets the segment's outer fence, the fence runs on across it.)
      if (this.pedge[p] && !road && this.ground.kind(px, pz) == GroundPlan.FARM && strip != null && !this.offWall(px, pz) && this.fieldFence(strip) != null) {
         double out = this.exposed(strip, px, pz);
         if (out >= FIELD_STRIP && out < FENCE_BAND) {
            this.kind[c] = EASED;
            this.y[c] = land;
            this.top[c] = Material.GRASS;
            // (A strip's gate may fall here, by a corner of its segment.)
            double[] gate = this.fieldFence(strip);
            int opening = -1;
            for (int g = 0; g + 2 < gate.length && opening < 0; g += 3) {
               opening = Fast.hypot(px - gate[g], pz - gate[g + 1]) <= 1.25 ? (int)gate[g + 2] : -1;
            }

            this.fieldPost(x, z, land, opening);
            return;
         }
      }

      // (A post on the field's side of its fence where two of the fence's posts touch only at a corner: walls, hedges and
      // fences never join corner to corner, and along a slanting side the fence steps diagonally; the 35th list's 1g.33,
      // "stone wall fences not connecting to nearby ones", as the pens' 1f.34. Not on the path outside the fence.)
      if (strip != null && !road && this.ground.kind(px, pz) == GroundPlan.FARM && !this.offWall(px, pz) && !this.real.water(x, z)
         && Shapes.edge(px, pz, strip.outline()) < FENCE_BAND + 1.5 && this.fieldGap(x, z) && this.exposed(strip, px, pz) >= FIELD_STRIP) {
         this.kind[c] = EASED;
         this.y[c] = land;
         this.top[c] = Material.GRASS;
         this.fieldPost(x, z, land, -1);
         return;
      }

      if (this.pedge[p] && !road && this.ground.kind(px, pz) == GroundPlan.FARM) {
         // The grass strip round a field, laid at the land's height (user, 2026-10-14: "some tree parts remain on the
         // boundaries of farmlands": the strip was left to the land, and the trees on it to the world's generator).
         // (A farm path since 2026-10-15: user, "every farm reachable by paths".)
         // (Where the edge is shared with the next strip, a grass balk: only a furlong's outer edge is a path.)
         if (strip != null && this.exposed(strip, px, pz) >= FENCE_BAND) {
            this.balk(c, x, z, land, false);
            return;
         }

         this.kind[c] = EASED;
         this.y[c] = land;
         this.top[c] = Material.DIRT_PATH;
         return;
      }

      if (this.pfield[p] != null && !road && this.ground.kind(px, pz) == GroundPlan.FARM && !this.offWall(px, pz)) {
         // A completely flat field's fence on its outermost row, inside the path round it, with a gate on the side
         // facing the settlement (user, 2026-10-14: "every farm reachable by paths, with fence walls and gates so
         // villagers can come and go; fences only round farms that are completely flat").
         double[] gate = this.fieldFence(this.pfield[p]);
         if (gate != null && Shapes.edge(px, pz, this.pfield[p].outline()) < FENCE_BAND && this.exposed(this.pfield[p], px, pz) < FENCE_BAND) {
            this.kind[c] = EASED;
            this.y[c] = land;
            this.top[c] = Material.GRASS;
            int opening = -1;
            for (int g = 0; g + 2 < gate.length && opening < 0; g += 3) {
               opening = Fast.hypot(px - gate[g], pz - gate[g + 1]) <= 1.25 ? (int)gate[g + 2] : -1;
            }

            this.fieldPost(x, z, land, opening);
            return;
         }

         this.field(c, x, z, land, this.pfield[p]);
         return;
      }

      if (this.pland[p] != null && !road && (this.ground.kind(px, pz) == GroundPlan.FARM || this.penRing(p, px, pz)) && !this.offWall(px, pz) && !this.real.water(x, z)) {
         this.farmland(c, x, z, land, this.pland[p]);
         return;
      }

      if (!road && this.pkind[p] == NONE && this.pstrip[p] == null && this.pland[p] == null && this.ground.covers(px, pz)
         && !this.real.water(x, z) && !this.offWall(px, pz) && this.farmLane(px, pz)) {
         // A farm lane between two blocks of strips, joining the paths round them (0w.1, the user's FM-2 of 2026-11-01,
         // "Lanes between blocks": "a dirt lane 2-3 wide between neighbouring blocks of strips, out to the road").
         this.kind[c] = EASED;
         this.y[c] = land;
         this.top[c] = Material.DIRT_PATH;
         return;
      }

      if (!road && this.pkind[p] == NONE && this.pstrip[p] == null && (this.pland[p] == null || "pasture".equals(this.pland[p].use()))
         && this.pfield[p] == null && !this.filled[c] && this.ground.covers(px, pz) && !this.real.water(x, z) && !this.offWall(px, pz)) {
         // The free land round a pen, levelled with it by its wall and easing into the land beyond (GroundPlan.penLevel;
         // the 29th list's 1a.22, "expand the area for animal pen flatening"); and a pen's own block by its edge whose
         // nearest cell is that land's.
         double pen = this.ground.apronLevel(px, pz);
         double weight = Double.isNaN(pen) ? 0.0 : this.ground.penWeight(px, pz);
         if (weight > 0.01) {
            this.kind[c] = EASED;
            this.y[c] = this.penGround(land, pen, weight);
            this.top[c] = Material.NATURAL;
            return;
         }
      }

      double w = this.ground.weight(px, pz);
      if (this.filled[c]) {
         // A pond's block between the planned ones, filled to the land's target.
         this.kind[c] = EASED;
         this.y[c] = (int)Math.round(this.shoreTarget(px, pz));
         this.top[c] = road ? Material.DIRT_PATH : Material.NATURAL;
      } else if (this.pstrip[p] != null && GroundPlan.FOLLOW_LAND.get() && this.pkind[p] == NONE && !this.real.water(x, z)
         && this.castleTerrace(x, z) == Integer.MIN_VALUE) {
         // (1o.7 + 1o.8, "Follow, smoothed": a field's ground inside a town's wall too lies on the land as it is, not eased to the
         // town's levelled ground: in the capital the field lots on steep slopes were each levelled 10-20 blocks into them.)
         if (road) {
            this.kind[c] = EASED;
            this.y[c] = land;
            this.top[c] = Material.DIRT_PATH;
         }
      } else if ((w > 0.01 || this.shoreHeld(px, pz)) && this.ground.kind(px, pz) != GroundPlan.FARM) {
         this.kind[c] = EASED;
         this.y[c] = this.eased(land, px, pz, w);
         this.top[c] = road ? Material.DIRT_PATH : Material.NATURAL;
         int terrace = this.castleTerrace(x, z);
         if (terrace != Integer.MIN_VALUE) {
            this.y[c] = terrace;
            this.terraced[c] = true;
         }
      } else if (road) {
         this.kind[c] = EASED;
         this.y[c] = land;
         this.top[c] = Material.DIRT_PATH;
      }
   }

   /**
    * A field's or a pen's ground (the user's 0w.30, the pick "Stepped fields, pens flat"): the land moved toward its
    * planned level (GroundPlan.farmLevel: a field's in one-block steps, a pen's one level), at most FIELD_SHIFT or
    * PEN_SHIFT, eased in over FARM_EASE blocks from the plot's edge so it meets the land round it.
    */
   /** What a column is by a cave's mouth (caveGround): nothing, the ground kept as it lies, or the hedge round it. */
   static final int CAVE_NONE = 0;
   static final int CAVE_KEEP = 1;
   static final int CAVE_HEDGE = 2;
   /** The blocks round the chunk read for caves' mouths: the ground kept round one (Caves.KEEP), its hedge and a block more. */
   static final int CAVE_MARGIN = Caves.KEEP + 2;
   static final int CAVE_W = 16 + 2 * CAVE_MARGIN;
   /**
    * A block lying this far and more under the land on all sides of it but one (within CAVE_REACH) is in a cave's mouth
    * the plan did not know of (sunken): shallower, a hollow, filled as before (unpitted, PIT).
    */
   static final int CAVE_DEEP = 5;
   /**
    * How far out (blocks along each axis) the land round a block is read for a mouth (sunken): a mouth up to about twice
    * as wide is found whole; the reads stay within the chunk and the ring round it (CAVE_MARGIN + CAVE_REACH = 16).
    */
   static final int CAVE_REACH = 12;

   /**
    * LIST-40 1n.6 (the user: "leave the area surrounding the cave entrance empty(no fields or strucures) with hede around
    * and no roads going over the cave entrance"; their screenshot of city #4's fields, a cave mouth beside a dirt road, the
    * fields laid into it): what column x, z (border-grid cell p) is by a cave's mouth. Within Caves.KEEP of a mouth's
    * open block (the plan's, Caves, or one the plan did not know of, sunken) the ground is left as it lies: no field, pen,
    * path or yard laid on it, no pit filled (CAVE_KEEP); on the ring a block past that, a hedge as the fields' (CAVE_HEDGE).
    * Only on the settlement's ground outside the town's wall (inside, the town's own ground is filled as before, the 29th
    * list's 1a.14), and not under a street, a lane, a road out of the town, a square, a moat's band, a door's landing or a
    * lot with anything built on it (Caves.off leaves the houses by a mouth out): those are laid over it as before. The open
    * ground round the lots is the land's here (pgap): the lots outside the wall line the roads out, and their ground, laid
    * at the plan's level, filled a mouth by a road as the fields did.
    */
   private int caveGround(int x, int z, int p) {
      double px = x + 0.5;
      double pz = z + 0.5;
      boolean gap = this.pkind[p] == STREET && this.pgap[p];
      if (!this.caveOn || this.pkind[p] != NONE && !gap && (this.pkind[p] != LOT || !this.pbare[p]) || !this.ground.covers(px, pz) || this.real.water(x, z)
         || Caves.inTown(this.outerWall, px, pz)) {
         return CAVE_NONE;
      }

      for (List<double[]> r : this.roads) {
         if (Shapes.polyline(px, pz, r) <= 1.5) {
            return CAVE_NONE;
         }
      }

      int cave = CAVE_NONE;
      if (this.caveKept(x, z)) {
         cave = CAVE_KEEP;
      }

      for (int dx = -1; dx <= 1 && cave == CAVE_NONE; dx++) {
         for (int dz = -1; dz <= 1 && cave == CAVE_NONE; dz++) {
            if ((dx != 0 || dz != 0) && this.caveKept(x + dx, z + dz)) {
               cave = CAVE_HEDGE;
            }
         }
      }

      // (The open ground's ways and works asked last, only by a mouth: a lane's or a street's line, a square, the moat's
      // band, a door's landing.)
      if (cave != CAVE_NONE && gap && (this.onWay(px, pz) || this.ground.bed(px, pz) || this.landingAt(x, z) != Integer.MIN_VALUE || this.inSquare(px, pz))) {
         return CAVE_NONE;
      }

      return cave;
   }

   /** The hedge round a cave's mouth on column x, z (caveGround): on its ground, stacked to meet a higher one beside it. */
   private void caveHedge(int x, int z) {
      int land = this.realGround(x, z);
      int high = land;
      for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
         int nx = x + d[0];
         int nz = z + d[1];
         int lx = nx - this.x0;
         int lz = nz - this.z0;
         if (lx < -1 || lz < -1 || lx > 16 || lz > 16 || this.caveGround(nx, nz, (lx + 1) * 18 + lz + 1) != CAVE_HEDGE) {
            continue;
         }

         int n = this.realGround(nx, nz);
         if (n > high && n <= land + POST_STACK) {
            high = n;
         }
      }

      for (int k = land + 1; k <= high + 1; k++) {
         this.blocks.add(new ChunkWork.Block(x, k, z, Material.FIELD_HEDGE));
      }
   }

   /** Whether a cave's mouth opens within Caves.KEEP of block x, z (caveGround). */
   private boolean caveKept(int x, int z) {
      int i = x - this.x0 + CAVE_MARGIN;
      int j = z - this.z0 + CAVE_MARGIN;
      boolean inside = i >= 0 && j >= 0 && i < CAVE_W && j < CAVE_W;
      if (inside && this.caveKept[i * CAVE_W + j] != 0) {
         return this.caveKept[i * CAVE_W + j] == 1;
      }

      boolean kept = false;
      for (int dx = -Caves.KEEP; dx <= Caves.KEEP && !kept; dx++) {
         for (int dz = -Caves.KEEP; dz <= Caves.KEEP && !kept; dz++) {
            kept = this.caveOpen(x + dx, z + dz);
         }
      }

      if (inside) {
         this.caveKept[i * CAVE_W + j] = (byte)(kept ? 1 : 2);
      }

      return kept;
   }

   /** Whether block x, z opens into a cave: a mouth the plan found (Caves), or one in the real ground (sunken). */
   private boolean caveOpen(int x, int z) {
      int i = x - this.x0 + CAVE_MARGIN;
      int j = z - this.z0 + CAVE_MARGIN;
      boolean inside = i >= 0 && j >= 0 && i < CAVE_W && j < CAVE_W;
      if (inside && this.caveOpen[i * CAVE_W + j] != 0) {
         return this.caveOpen[i * CAVE_W + j] == 1;
      }

      boolean open = this.b.caves.open(x, z) || this.sunken(x, z);
      if (inside) {
         this.caveOpen[i * CAVE_W + j] = (byte)(open ? 1 : 2);
      }

      return open;
   }

   /**
    * Whether the real ground at x, z lies CAVE_DEEP or more under the land round it on all sides but one: in seven of
    * eight ways out (along the axes and the diagonals) the ground rises that much within CAVE_REACH. A pit a cave opens
    * from, which the plan's land could not see (the carvers' caves and ravines, a mouth too narrow for Caves' steps); a
    * slope, a valley or a gully falls away on two sides or more and is not one.
    */
   private boolean sunken(int x, int z) {
      if (this.real.water(x, z)) {
         return false;
      }

      int g = this.realGround(x, z);
      int low = 0;
      for (int d = 0; d < 8; d++) {
         int dx = d == 0 || d == 1 || d == 7 ? 1 : d == 3 || d == 4 || d == 5 ? -1 : 0;
         int dz = d == 1 || d == 2 || d == 3 ? 1 : d == 5 || d == 6 || d == 7 ? -1 : 0;
         boolean high = false;
         for (int r = 2; r <= CAVE_REACH && !high; r += 2) {
            high = this.realGround(x + dx * r, z + dz * r) >= g + CAVE_DEEP;
         }

         if (!high && ++low > 1) {
            return false;
         }
      }

      return true;
   }

   /** A pit at least this deep under the land round it (the rim) is filled up to the rim; at most PIT_MOST deep. */
   static final int PIT = 3;
   static final int PIT_MOST = 40;
   private final java.util.Map<Long, Integer> realGround = new java.util.HashMap<>();

   /** The world's ground at x, z, read once a chunk. */
   private int realGround(int x, int z) {
      return this.realGround.computeIfAbsent(((long)x << 32) ^ (z & 0xffffffffL), k -> this.real.ground(x, z));
   }

   /**
    * The world's ground at x, z on the settlement's ground, a cave's mouth or a pit filled: where the ground lies PIT
    * or more under the rim round it (the second lowest of sixteen points 4 and 8 out, so one low point, a pond or a
    * gully, keeps it as it is; on a slope the points below it keep it too), the rim's height (the user's 29th list,
    * 1a.14: "fill any cave opeinings near a settlement"; a cave mouth in a field, its rows laid down into it).
    */
   private int unpitted(int x, int z) {
      int land = this.realGround(x, z);
      int low = Integer.MAX_VALUE;
      int second = Integer.MAX_VALUE;
      for (int r : new int[]{4, 8}) {
         for (int d = 0; d < 8; d++) {
            int dx = d == 0 || d == 1 || d == 7 ? r : d == 3 || d == 4 || d == 5 ? -r : 0;
            int dz = d == 1 || d == 2 || d == 3 ? r : d == 5 || d == 6 || d == 7 ? -r : 0;
            int g = this.real.water(x + dx, z + dz) ? Integer.MIN_VALUE : this.realGround(x + dx, z + dz);
            if (g < low) {
               second = low;
               low = g;
            } else if (g < second) {
               second = g;
            }
         }
      }

      return second - land >= PIT && second - land <= PIT_MOST ? second : land;
   }

   private int farmGround(int land, double px, double pz, CityPlan.Plot plot) {
      int own = this.farmOwnGround(land, px, pz, plot);
      // (Eased toward the town's ground by the town's fade, GroundPlan.fade: 1m.17, the user 2026-11-19, "wierd cuttoff
      // terrain near villager settlement wall", "a terrain adaptation issue"; a field kept its level up to the town's
      // ground beside it, a band at 78 between fields at 68 stood on sheer 10-block steps.)
      double w = FIELD_FADE.get() ? this.ground.weight(px, pz) : 0.0;
      if (w <= 0.01) {
         return own;
      }

      double target = this.ground.target(px, pz);
      // (A pen keeps its one level where the town's ground beside it lies within PEN_FADE_KEEP of it, its wall on its
      // floor: the 29th list's 1a.22. LIST-40's batch: 1n.12 set a farmer's lot outside a town by two pens, its fade
      // eased their west sides a block down, the walls off their floor, FlatFarmTest's "pens not flatter". Further off,
      // eased as a field, no cliff: 1m.17.)
      if (plot != null && "pasture".equals(plot.use()) && Math.abs(target - own) <= PEN_FADE_KEEP) {
         return own;
      }

      // (1o.7 + 1o.8, the user's pick "Follow, smoothed": "idk wat these hedges are, but its making wierd terrain adaptations,
      // fix that", "the borders are rised and made to walls": a field's ground never more than FIELD_SHIFT off the land,
      // whatever the town's ground beside it; on steep land its fade left each field lot 10-20 blocks into the slope.)
      int faded = (int)Math.round(own + (target - own) * Math.min(1.0, w));
      return plot != null && "field".equals(plot.use()) && GroundPlan.FOLLOW_LAND.get() ? Math.max(land - GroundPlan.FIELD_SHIFT, Math.min(land + GroundPlan.FIELD_SHIFT, faded)) : faded;
   }

   /** How far (blocks) the town's ground beside a pen may lie off its level with the pen kept at it (farmGround). */
   static final double PEN_FADE_KEEP = 2.0;

   /** Per-thread switch for tests: fields eased into the town's ground (1m.17). */
   static final ThreadLocal<Boolean> FIELD_FADE = ThreadLocal.withInitial(() -> true);

   /** A field's or pen's own ground, before the town's fade. */
   private int farmOwnGround(int land, double px, double pz, CityPlan.Plot plot) {
      if (plot == null || !"field".equals(plot.use()) && !"pasture".equals(plot.use())) {
         return land;
      }

      // (A pen at its one level out to and through its wall, the land round it easing in beyond, GroundPlan.penWeight: the
      // 29th list's 1a.22, "the animal pen fences are sitting outside the flattened area"; it was eased in from its edge
      // as a field is, the wall on the slope.)
      // (Through the whole pen, its own edge too: where another lot, a road or the town meets it there is no free land to
      // ease over, and the weight fell off toward its edge, its wall on the slope again; FlatFarmTest from the 29th list's
      // 1a.11, the villages' works set apart, pens beside other lots. The free land round it still eases in.)
      if ("pasture".equals(plot.use())) {
         double pen = this.ground.penLevel(plot);
         return Double.isNaN(pen) ? land : this.penGround(land, pen, 1.0);
      }

      double level = this.ground.farmLevel(px, pz);
      if (Double.isNaN(level)) {
         return land;
      }

      int most = GroundPlan.FOLLOW_LAND.get() ? GroundPlan.FIELD_SHIFT : GroundPlan.OLD_FIELD_SHIFT;
      int shift = Math.max(-most, Math.min(most, (int)Math.round(level) - land));
      double ease = Math.min(1.0, Shapes.edge(px, pz, plot.outline()) / FARM_EASE);
      return land + (int)Math.round(shift * ease);
   }

   /** The land moved toward a pen's level, at most GroundPlan.PEN_SHIFT, by how far its level holds there. */
   private int penGround(int land, double level, double weight) {
      int shift = Math.max(-GroundPlan.PEN_SHIFT, Math.min(GroundPlan.PEN_SHIFT, (int)Math.round(level) - land));
      return land + (int)Math.round(shift * Math.max(0.0, Math.min(1.0, weight)));
   }

   /** A block's ground as its field or pen lays it (farmGround; a block of this chunk or one beside it), the land itself off them. */
   private int fieldLand(int x, int z) {
      int i = (x - this.x0 + 1) * 18 + (z - this.z0 + 1);
      // (1o.7 + 1o.8: a street, a lane or a lot beside it stands at its own planned level; a ditch's water is only where that is
      // as high as the water too, or it would spill down onto it.)
      if (this.pkind[i] != NONE) {
         return this.py[i];
      }

      CityPlan.Plot p = this.pkind[i] != NONE ? null : this.pstrip[i] != null ? this.pstrip[i] : this.pland[i];
      int g = this.real.water(x, z) || !this.ground.covers(x + 0.5, z + 0.5) ? this.real.ground(x, z) : this.unpitted(x, z);
      double px = x + 0.5;
      double pz = z + 0.5;
      if (p == null || this.real.water(x, z) || !this.ground.covers(px, pz) || this.ground.kind(px, pz) != GroundPlan.FARM) {
         return g;
      }

      // (As column() lays it: a road over the field keeps the land.)
      for (List<double[]> r : this.roads) {
         if (Shapes.polyline(px, pz, r) <= 1.5) {
            return g;
         }
      }

      return this.farmGround(g, px, pz, p);
   }

   /** A farm's ground meets the land round it over this many blocks in from its edge (farmGround). */
   static final double FARM_EASE = 4.0;

   /**
    * A field's column, ploughed and sown on the land as it lies (user, 2026-10-13: "crops fields could be planted
    * depending on the appropriate biome"; three climates). The field's crop is the plan's, turned into what its
    * climate grows:
    * <ul>
    *    <li>temperate: wheat, carrots, potatoes, beetroot, pumpkins, and honey farms;</li>
    *    <li>hot: wheat, melons, rows of cactus on sand, and cocoa groves;</li>
    *    <li>cold: potatoes, beetroot, carrots, sweet berry bushes, and honey farms.</li>
    * </ul>
    * Grain and roots stand all over the field; pumpkins and melons as two rows of vines and a row for their fruit;
    * bushes and cactus every other block, on unploughed ground.
    */
   private void field(int c, int x, int z, int land, CityPlan.Plot plot) {
      int kind = this.cropKind(plot);
      this.kind[c] = FIELD;
      this.y[c] = land;
      // (The strip a patchwork, FarmlandDress: two crops with a balk between, an irrigation ditch, or fallow.)
      FarmlandDress.Frame frame = FarmlandDress.frame(plot.outline());
      FarmlandDress.Cell cell = FarmlandDress.cell(frame, x + 0.5, z + 0.5);
      // (A hot field's watering hole stays where its grid puts it, on a balk too: the cane round it looks for it there.)
      if (cell != FarmlandDress.Cell.CROP_A && cell != FarmlandDress.Cell.CROP_B && this.b.style.climate() == Style.Climate.HOT && this.hole(x, z, land, kind)) {
         this.fieldKind(c, x, z, land, kind);
         return;
      }

      if (cell == FarmlandDress.Cell.DITCH || cell == FarmlandDress.Cell.BRIDGE) {
         if (this.ditchHolds(x, z, land)) {
            this.y[c] = land - 1;
            this.top[c] = Material.FILL;
            this.blocks.add(cell == FarmlandDress.Cell.BRIDGE ? new ChunkWork.Block(x, land, z, Material.DOCK) : new ChunkWork.Block(x, land, z, Material.WATER));
            return;
         }

         cell = FarmlandDress.Cell.BALK;
      }

      if (cell == FarmlandDress.Cell.BALK || cell == FarmlandDress.Cell.FALLOW) {
         this.balk(c, x, z, land, cell == FarmlandDress.Cell.FALLOW);
         return;
      }

      this.fieldKind(c, x, z, land, cell == FarmlandDress.Cell.CROP_B ? FarmlandDress.otherCrop(this.b.style.climate(), kind, frame.hash()) : kind);
   }

   /**
    * A balk or a fallow block: grass (coarse dirt in the hot lands, half of it) with meadow and flowers on it (the
    * Gemini pictures of open fields: grass balks between the strips, a fallow strip of weeds and flowers).
    */
   private void balk(int c, int x, int z, int land, boolean fallow) {
      this.kind[c] = EASED;
      this.y[c] = land;
      boolean dry = this.b.style.climate() == Style.Climate.HOT;
      this.top[c] = dry && hash(x, 21, z) < (fallow ? 45 : 25) ? Material.YARD_COARSE : Material.GRASS;
      int roll = hash(x, 22, z);
      if (roll < (fallow ? 14 : 6)) {
         this.blocks.add(new ChunkWork.Block(x, land + 1, z, Material.CROP, Material.Shape.FULL, Material.CROP_FLOWER));
      } else if (roll < (fallow ? 55 : 30)) {
         this.blocks.add(new ChunkWork.Block(x, land + 1, z, Material.CROP, Material.Shape.FULL, Material.CROP_MEADOW));
      }
   }

   /** Whether an irrigation ditch can be dug at a block: the four blocks beside it as high, none of them water, off walls. */
   private boolean ditchHolds(int x, int z, int land) {
      return this.fieldLand(x + 1, z) >= land && this.fieldLand(x - 1, z) >= land && this.fieldLand(x, z + 1) >= land && this.fieldLand(x, z - 1) >= land
         && !this.real.water(x + 1, z) && !this.real.water(x - 1, z) && !this.real.water(x, z + 1) && !this.real.water(x, z - 1) && !this.byWall(x, z)
         && this.index(x, z) >= 0 && this.noPadBeside(x, z);
   }

   /**
    * 1o.7 + 1o.8 (the user: "water channels in fields on uneven ground would flow and spill": water only where all four sides
    * are at or above its level): none of a water cell's four sides is a farm yard's pad, whose ground is levelled at its own
    * height, not the field's.
    */
   private boolean noPadBeside(int x, int z) {
      if (this.yards().isEmpty()) {
         return true;
      }

      return FarmlandDress.padAt(this.yards(), x + 1, z) == null && FarmlandDress.padAt(this.yards(), x - 1, z) == null
         && FarmlandDress.padAt(this.yards(), x, z + 1) == null && FarmlandDress.padAt(this.yards(), x, z - 1) == null;
   }

   /** The farm yards of the plan (FarmlandDress). */
   private List<FarmlandDress.Site> yards() {
      if (this.yards == null) {
         this.yards = FarmlandDress.sites(this.b);
      }

      return this.yards;
   }

   /** Sets the templates of the farm yards that reach this chunk: the field barn, its hay stack and its scarecrow. */
   private void farmYards() {
      for (FarmlandDress.Site s : this.yards()) {
         if (s.x() > this.x0 + 15 || s.x() + FarmlandDress.PAD - 1 < this.x0 || s.z() > this.z0 + 15 || s.z() + FarmlandDress.PAD - 1 < this.z0) {
            continue;
         }

         for (FarmlandDress.Piece pc : FarmlandDress.pieces(s, this.b.style.climate())) {
            if (pc.x() <= this.x0 + 15 && pc.x() + pc.w() - 1 >= this.x0 && pc.z() <= this.z0 + 15 && pc.z() + pc.d() - 1 >= this.z0) {
               this.templates.add(ChunkWork.Template.prebuilt(pc.id(), pc.x(), pc.y(), pc.z(), pc.turns(), pc.w(), pc.d()));
            }
         }
      }
   }

   /** What a field grows, by the climate and the plan's crop (the same in every chunk of the field). */
   private int cropKind(CityPlan.Plot plot) {
      String crop = plot.crop() == null ? "wheat" : plot.crop();
      // The two rare crops of the plan: the climate's special crop, and a honey farm (a cocoa grove where it is hot).
      int rare = "flax".equals(crop) ? 1 : "cabbages".equals(crop) ? 2 : 0;
      // Fewer of some (user, 2026-10-14: cocoa "like 1/10 of current", pumpkins "like 5/10"): a field's own number, the
      // same in every chunk of it, lets one such field in ten be a cocoa grove and one in two a pumpkin field; the
      // others grow grain.
      int few = hash((int)Math.floor(plot.outline().get(0)[0]), 7, (int)Math.floor(plot.outline().get(0)[1]));
      return switch (this.b.style.climate()) {
         case TEMPERATE -> rare == 1 ? few < 50 ? Material.CROP_VINE : Material.CROP_GRAIN : rare == 2 ? Material.CROP_HIVE : "carrots".equals(crop) ? Material.CROP_ROOTS_A
            : "potatoes".equals(crop) ? Material.CROP_ROOTS_B : "beetroots".equals(crop) ? Material.CROP_ROOTS_C : Material.CROP_GRAIN;
         case HOT -> rare == 1 ? Material.CROP_BUSH : rare == 2 ? few < 10 ? Material.CROP_COCOA : Material.CROP_GRAIN : "carrots".equals(crop) || "beetroots".equals(crop) ? Material.CROP_VINE
            : Material.CROP_GRAIN;
         case COLD -> rare == 1 ? Material.CROP_BUSH : rare == 2 ? Material.CROP_HIVE : "carrots".equals(crop) ? Material.CROP_ROOTS_A
            : "beetroots".equals(crop) ? Material.CROP_ROOTS_C : Material.CROP_ROOTS_B;
      };
   }

   /**
    * Whether a hot field digs a watering hole at a block: every nine blocks each way, only where the land round it is
    * as high and dry (so the water stays in), on ploughed crops (not on hives, cocoa, cactus or bushes).
    */
   private boolean hole(int x, int z, int land, int kind) {
      return this.b.style.climate() == Style.Climate.HOT && kind != Material.CROP_HIVE && kind != Material.CROP_COCOA && kind != Material.CROP_BUSH
         && Math.floorMod(x, 9) == 4 && Math.floorMod(z, 9) == 4 && this.fieldLand(x + 1, z) >= land && this.fieldLand(x - 1, z) >= land
         && this.fieldLand(x, z + 1) >= land && this.fieldLand(x, z - 1) >= land && !this.real.water(x + 1, z) && !this.real.water(x - 1, z)
         && !this.real.water(x, z + 1) && !this.real.water(x, z - 1) && !this.byWall(x, z) && this.noPadBeside(x, z);
   }

   /**
    * A vineyard's trellis (since 2026-10-14): on every third row, a fence post two high every fourth
    * block, ripe grapes (sweet berry bushes) between them under leaves on the wire; `row` the block's place across the
    * rows, `along` along them.
    */
   private void trellis(int x, int z, int land, int row, int along) {
      if (Math.floorMod(row, VINE_ROWS) != 0) {
         return;
      }

      if (Math.floorMod(along, 4) == 0) {
         this.blocks.add(new ChunkWork.Block(x, land + 1, z, Material.FIELD_FENCE));
         this.blocks.add(new ChunkWork.Block(x, land + 2, z, Material.FIELD_FENCE));
      } else {
         this.blocks.add(new ChunkWork.Block(x, land + 1, z, Material.CROP, Material.Shape.FULL, Material.CROP_GRAPE));
         this.blocks.add(new ChunkWork.Block(x, land + 2, z, Material.BUSH));
      }
   }

   /**
    * Within two blocks of a wall or a tower (which are built over the fields' ground later), or within three of a moat
    * (user, 2026-10-14: "sugar canes shouldn't spawn around moats, I don't want villagers to fall and die").
    */
   private boolean byWall(int x, int z) {
      double px = x + 0.5;
      double pz = z + 0.5;
      if (this.b.walls.moat) {
         for (WallLayout.Piece p : this.b.walls.moatPieces) {
            if (segment(px, pz, p.ax(), p.az(), p.bx(), p.bz()) - p.half() <= MOAT_BERM + MOAT_WIDTH + 3.0) {
               return true;
            }
         }
      }

      for (WallLayout.Piece p : this.b.walls.pieces) {
         if (segment(px, pz, p.ax(), p.az(), p.bx(), p.bz()) <= p.half() + 2.0) {
            return true;
         }
      }

      for (WallLayout.Tower t : this.towers()) {
         if (Fast.hypot(px - t.x(), pz - t.z()) <= t.radius() + 2.0) {
            return true;
         }
      }

      return false;
   }

   /**
    * Beside a watering hole of this chunk's fields (user, 2026-10-14, warm crops: "sugar cane by water"): the four
    * blocks round each hole grow sugar cane. Only holes in this chunk are looked at, so the cane always has its water.
    */
   private boolean besideHole(int x, int z) {
      for (int[] n : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
         int hx = x + n[0];
         int hz = z + n[1];
         if (this.index(hx, hz) < 0) {
            continue;
         }

         CityPlan.Plot p = this.fieldAt(hx, hz);
         if (p != null && this.hole(hx, hz, this.fieldLand(hx, hz), this.cropKind(p))) {
            return true;
         }
      }

      return false;
   }

   /**
    * A field is fenced where its planned ground spreads at most this much (blocks; 0w.1, the user's FM-1: "build them
    * only for flatter terrain"; was 0, completely flat, which the stepped fields of 0w.30 seldom were).
    */
   static final int FENCE_SPREAD = 2;
   /** A post stacks up to this many blocks over its ground to meet the next post up a step. */
   static final int POST_STACK = 2;
   /** How far below its planned level a stilt shack's posts go to find the ground or the sea's bed. */
   static final int STILTS_DEEP = 16;

   /** Whether a block is a field's edge: its fence, hedge or stone wall (0w.1). */
   static boolean fieldEdge(Material m) {
      return m == Material.FIELD_FENCE || m == Material.FIELD_HEDGE || m == Material.FIELD_WALL;
   }

   /** A field's edge by the climate (0w.1, FM-1: "hedges on plains/normal biomes and stone walls on cold/snow biomes"). */
   private Material edgeMaterial() {
      return switch (this.b.style.climate()) {
         case TEMPERATE -> Material.FIELD_HEDGE;
         case COLD -> Material.FIELD_WALL;
         case HOT -> Material.FIELD_FENCE;
      };
   }

   /**
    * A field's post on its ground (or its gate), and where a neighbouring post stands a step higher, the post stacked up
    * to meet it side to side (0w.1, FM-1: "your fence doesnt connect most of the time, build them properly").
    */
   private void fieldPost(int x, int z, int land, int opening) {
      this.fieldPost(x, z, land, opening, this.edgeMaterial());
   }

   /**
    * Carries a stilt shack's or the rum tavern's posts and its ladder (the blocks from `from` on, its lowest a step over
    * `base`) down to the real ground or the sea's bed below its planned level (LIST-34 1f.24/26, 1f.25): posts as dock
    * posts, which stand in water; the ladder only over dry ground (one swims up to it).
    */
   private void stiltsDown(int from, int base) {
      int to = this.blocks.size();
      for (int i = from; i < to; i++) {
         ChunkWork.Block b = this.blocks.get(i);
         boolean post = b.material() == Material.TENT_POLE || b.material() == Material.LOG_STACK || b.material() == Material.DOCK_POST;
         if (b.y() != base + 1 || !post && b.material() != Material.LADDER) {
            continue;
         }

         boolean wet = this.real.water(b.x(), b.z());
         if (!post && wet) {
            continue;
         }

         int floor = Math.max(this.real.ground(b.x(), b.z()) + 1, base - STILTS_DEEP);
         for (int y = base; y >= floor; y--) {
            this.blocks.add(new ChunkWork.Block(b.x(), y, b.z(), post ? Material.DOCK_POST : Material.LADDER, b.shape(), post ? -1 : b.facing()));
         }
      }
   }

   /**
    * Whether x, z, inside a pen just in from its wall, joins two of the wall's posts that touch only at a corner: one
    * beside it along x and one along z, their other shared neighbour neither a post nor the pen's corner log.
    */
   private boolean penGap(int x, int z, List<double[]> outline) {
      for (int dx = -1; dx <= 1; dx += 2) {
         for (int dz = -1; dz <= 1; dz += 2) {
            if (this.fenceLand(x + dx, z) != Integer.MIN_VALUE && this.fenceLand(x, z + dz) != Integer.MIN_VALUE
               && this.fenceLand(x + dx, z + dz) == Integer.MIN_VALUE && !penCorner(x + dx, z + dz, outline)) {
               return true;
            }
         }
      }

      return false;
   }

   /**
    * Whether x, z (inside a field, no post of its own) joins two of the field fences' posts that touch only at a corner:
    * one beside it along x and one along z, their other shared neighbour no post (1g.33).
    */
   private boolean fieldGap(int x, int z) {
      if (this.fenceLand(x, z) != Integer.MIN_VALUE) {
         return false;
      }

      for (int dx = -1; dx <= 1; dx += 2) {
         for (int dz = -1; dz <= 1; dz += 2) {
            if (this.fenceLand(x + dx, z) != Integer.MIN_VALUE && this.fenceLand(x, z + dz) != Integer.MIN_VALUE
               && this.fenceLand(x + dx, z + dz) == Integer.MIN_VALUE) {
               return true;
            }
         }
      }

      return false;
   }

   /** A post of `edge` (a field's edge, or a pasture's fence), stacked to meet a higher one beside it, or its gate. */
   private void fieldPost(int x, int z, int land, int opening, Material edge) {
      int high = land;
      for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
         int n = this.fenceLand(x + d[0], z + d[1]);
         if (n != Integer.MIN_VALUE && n <= land + POST_STACK) {
            high = Math.max(high, n);
         }
      }

      // (A gate's block only where no post beside it stands higher: there a post, stacked to meet it.)
      if (opening >= 0 && high == land) {
         this.blocks.add(new ChunkWork.Block(x, land + 1, z, Material.BALCONY_GATE, Material.Shape.FULL, opening));
         return;
      }

      // (A tree grown out of the hedge now and then, the Gemini pictures' hedgerows; FarmlandDress.)
      if (edge == Material.FIELD_HEDGE && high == land && hash(x, 23, z) < 3 && ChunkWork.treeRoom(x, z)) {
         this.hedgeTrees.add(((long)x << 32) ^ (z & 0xffffffffL));
         this.plant(x, z, land);
         return;
      }

      for (int k = land + 1; k <= high + 1; k++) {
         this.blocks.add(new ChunkWork.Block(x, k, z, edge));
      }
   }

   /**
    * The ground under a field's post or gate at x, z (a block of this chunk or of the ring round it), or MIN_VALUE where
    * none stands: the same tests the chunk's own blocks pass (see `fieldPost`'s callers), so neighbouring chunks agree.
    */
   private int fenceLand(int x, int z) {
      int lx = x - this.x0;
      int lz = z - this.z0;
      if (lx < -1 || lz < -1 || lx > 16 || lz > 16) {
         return Integer.MIN_VALUE;
      }

      int p = (lx + 1) * 18 + lz + 1;
      double px = x + 0.5;
      double pz = z + 0.5;
      if (this.pkind[p] != NONE || this.real.water(x, z) || !this.ground.covers(px, pz) || this.ground.kind(px, pz) != GroundPlan.FARM && !this.penRing(p, px, pz)
         || this.offWall(px, pz)) {
         return Integer.MIN_VALUE;
      }

      // (No post on a cave's mouth or the ground and hedge round it, LIST-40 1n.6: caveGround.)
      if (this.caveGround(x, z, p) != CAVE_NONE) {
         return Integer.MIN_VALUE;
      }

      for (List<double[]> r : this.roads) {
         if (Shapes.polyline(px, pz, r) <= 1.5) {
            return Integer.MIN_VALUE;
         }
      }

      CityPlan.Plot strip = this.pstrip[p];
      boolean post = false;
      if (this.pedge[p] && strip != null && this.fieldFence(strip) != null) {
         double out = this.exposed(strip, px, pz);
         post = out >= FIELD_STRIP && out < FENCE_BAND;
      }

      if (!this.pedge[p] && this.pfield[p] != null && this.fieldFence(this.pfield[p]) != null) {
         post = Shapes.edge(px, pz, this.pfield[p].outline()) < FENCE_BAND && this.exposed(this.pfield[p], px, pz) < FENCE_BAND;
      }

      // (A pasture's fence on its outer ring too, but its corner logs.)
      CityPlan.Plot pen = this.pland[p];
      if (strip == null && pen != null && "pasture".equals(pen.use()) && Shapes.edge(px, pz, pen.outline()) < RING && !penCorner(x, z, pen.outline())) {
         post = true;
      }

      return post ? this.farmGround(this.real.ground(x, z), px, pz, strip != null ? strip : this.pland[p]) : Integer.MIN_VALUE;
   }

   /**
    * Whether the cell p (its middle px, pz) lies in a pasture's wall ring or the row just in from it though the ground plan's
    * raster calls it natural ground, not farm: its two-block cells leave the pen's edge cells out, and a gap there let the
    * animals out (LIST-41 1o.16, the user: "missing all fence parts, the animal pen should be closed"). A cell the plan
    * gives a street or a lot, or water, is no ring.
    */
   private boolean penRing(int p, double px, double pz) {
      CityPlan.Plot pen = this.pland[p];
      return pen != null && "pasture".equals(pen.use()) && this.pstrip[p] == null && this.ground.kind(px, pz) == GroundPlan.NATURAL
         && Shapes.edge(px, pz, pen.outline()) < RING + 1.0;
   }

   /** Fields keep this far from the outer wall's line (blocks), farther where there is a moat. */
   static final double FIELD_GAP = 8.0;

   /**
    * Too near the outer wall for a field (user, 2026-10-14: "space out the farmlands from the wall so it won't be too
    * close to the moats"): within FIELD_GAP of its line, or of the moat's outer bank and five more.
    */
   private boolean offWall(double px, double pz) {
      if (this.outerWall == null) {
         return false;
      }

      double gap = this.b.walls.moat ? FIELD_GAP + MOAT_BERM + MOAT_WIDTH + 2.0 : FIELD_GAP;
      return Shapes.edge(px, pz, this.outerWall) < gap;
   }

   /**
    * A field strip's gates {x, z, facing, and again}, an empty list where it is fenced but its block's gates fall on other
    * strips, or null where it is not fenced (its planned ground spreads more than FENCE_SPREAD). A block of strips has
    * one or two gates, on sides that face a farm lane or a road (0w.1, the user's FM-2 of 2026-11-01, "Gates on the
    * lanes": "a gate in a block of strips' hedge/wall where a farm lane arrives"; every strip had up to two before, a gate
    * every few blocks along the hedges); the strips of a block meet across their own walks, so one gate reaches them all.
    * Worked out once per plan (BuildPlan.fieldGates), so every chunk agrees.
    */
   private double[] fieldFence(CityPlan.Plot field) {
      double[] g = this.b.fieldGates.get(field);
      if (g == null) {
         java.util.Map<CityPlan.Plot, double[]> block = this.blockGates(field);
         synchronized (this.b.fieldGates) {
            for (java.util.Map.Entry<CityPlan.Plot, double[]> e : block.entrySet()) {
               this.b.fieldGates.putIfAbsent(e.getKey(), e.getValue());
            }
         }

         g = this.b.fieldGates.get(field);
      }

      if (g.length == 0) {
         return null;
      }

      return Double.isNaN(g[0]) ? new double[0] : g;
   }

   /** Two strips this close (blocks) are of one block (fieldBlock). */
   static final double BLOCK_TOUCH = 0.6;
   /** A gate's side faces a lane where another block's field or a road lies within this far beyond it (blocks). */
   static final double LANE_SEEN = 6.0;
   /** A block's second gate keeps at least this far from its first (blocks). */
   static final double GATE_APART = 12.0;

   /** The gates of every strip of a field's block (see fieldFence; a fenced strip with none holds {NaN}). */
   private java.util.Map<CityPlan.Plot, double[]> blockGates(CityPlan.Plot field) {
      List<CityPlan.Plot> block = this.fieldBlock(field);
      java.util.Map<CityPlan.Plot, double[]> out = new java.util.IdentityHashMap<>();
      // Each candidate {x, z, facing, score, strip}: nearest the settlement's middle first, a road beyond it before a lane,
      // a lane before open land (a block with no lane round it keeps its way in all the same).
      List<double[]> found = new ArrayList<>();
      for (int i = 0; i < block.size(); i++) {
         CityPlan.Plot f = block.get(i);
         if (!this.fenceable(f)) {
            out.put(f, new double[0]);
            continue;
         }

         out.put(f, new double[]{Double.NaN});
         List<double[]> o = f.outline();
         double[] mid = Shapes.centre(o);
         for (int s = 0; s < o.size(); s++) {
            double[] a = o.get(s);
            double[] e = o.get((s + 1) % o.size());
            if (Fast.hypot(e[0] - a[0], e[1] - a[1]) < 4.0) {
               continue;
            }

            double sx = (a[0] + e[0]) / 2.0;
            double sz = (a[1] + e[1]) / 2.0;
            double dx = mid[0] - sx;
            double dz = mid[1] - sz;
            double len = Fast.hypot(dx, dz);
            if (len < 1e-6) {
               continue;
            }

            dx /= len;
            dz /= len;
            // (Not on a side another strip of the segment lies against: no fence there since 2026-10-17.)
            if (this.otherField(f, sx - dx * OUTSIDE_PROBE, sz - dz * OUTSIDE_PROBE)) {
               continue;
            }

            // (The middle of a block on the fence's own band, where the side is the block's outside, and level with the
            // blocks round it, the plan's ground there one height: column lays the gate there, not a post stacked to meet
            // a higher one.)
            double gx = Math.floor(sx + dx * (FIELD_STRIP + 0.5)) + 0.5;
            double gz = Math.floor(sz + dz * (FIELD_STRIP + 0.5)) + 0.5;
            double in = Shapes.edge(gx, gz, o);
            boolean clear = this.ground.covers(gx, gz) && this.ground.kind(gx, gz) == GroundPlan.FARM && !this.offWall(gx, gz)
               && Shapes.inside(o, gx, gz) && in >= FIELD_STRIP && in < FENCE_BAND && this.exposed(f, gx, gz) < FENCE_BAND;
            for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
               clear &= this.ground.covers(gx + d[0], gz + d[1])
                  && Math.round(this.ground.target(gx + d[0], gz + d[1])) == Math.round(this.ground.target(gx, gz));
            }

            for (List<double[]> r : this.plan.roads()) {
               clear &= Shapes.polyline(gx, gz, r) > 3.0;
            }

            if (!clear) {
               continue;
            }

            int beyond = 2;
            for (double t = 2.0; t <= LANE_SEEN && beyond > 0; t += 1.0) {
               double qx = sx - dx * t;
               double qz = sz - dz * t;
               for (List<double[]> r : this.plan.roads()) {
                  beyond = Shapes.polyline(qx, qz, r) <= 2.0 ? 0 : beyond;
               }

               CityPlan.Plot other = this.fieldAt(qx, qz);
               beyond = beyond > 0 && other != null && !block.contains(other) ? 1 : beyond;
            }

            double score = beyond * 1000.0 + Fast.hypot(sx - this.plan.centreX(), sz - this.plan.centreZ());
            found.add(new double[]{gx, gz, facing(-dx, -dz), score, i});
         }
      }

      found.sort(java.util.Comparator.<double[]>comparingDouble(v -> v[3]).thenComparingDouble(v -> v[0]).thenComparingDouble(v -> v[1]));
      List<double[]> chosen = new ArrayList<>();
      for (double[] v : found) {
         if (chosen.size() < 2 && (chosen.isEmpty() || Fast.hypot(v[0] - chosen.get(0)[0], v[1] - chosen.get(0)[1]) >= GATE_APART)) {
            chosen.add(v);
         }
      }

      for (double[] v : chosen) {
         CityPlan.Plot f = block.get((int)v[4]);
         double[] g = out.get(f);
         double[] more = Double.isNaN(g[0]) ? new double[3] : java.util.Arrays.copyOf(g, g.length + 3);
         more[more.length - 3] = v[0];
         more[more.length - 2] = v[1];
         more[more.length - 1] = v[2];
         out.put(f, more);
      }

      return out;
   }

   /**
    * Whether a field strip is fenced: its planned ground (read every two blocks) spreads at most FENCE_SPREAD (0w.1, the
    * user's FM-1: "build them only for flatter terrain").
    */
   private boolean fenceable(CityPlan.Plot f) {
      double[] box = Shapes.box(f.outline());
      int lo = Integer.MAX_VALUE;
      int hi = Integer.MIN_VALUE;
      for (double sx = box[0] + 0.5; sx <= box[2]; sx += 2.0) {
         for (double sz = box[1] + 0.5; sz <= box[3]; sz += 2.0) {
            if (Shapes.inside(f.outline(), sx, sz) && this.ground.covers(sx, sz)) {
               int h = (int)Math.round(this.ground.target(sx, sz));
               lo = Math.min(lo, h);
               hi = Math.max(hi, h);
            }
         }
      }

      return lo <= hi && hi - lo <= FENCE_SPREAD && f.outline().size() >= 3;
   }

   /** A field's block: the strips touching it, those touching them, and so on (one segment of Countryside's). */
   private List<CityPlan.Plot> fieldBlock(CityPlan.Plot field) {
      List<CityPlan.Plot> block = new ArrayList<>(List.of(field));
      java.util.Set<CityPlan.Plot> seen = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
      seen.add(field);
      for (int i = 0; i < block.size(); i++) {
         CityPlan.Plot f = block.get(i);
         double[] box = Shapes.box(f.outline());
         for (int cx = Math.floorDiv((int)Math.floor(box[0] - 1.0), 16); cx <= Math.floorDiv((int)Math.floor(box[2] + 1.0), 16); cx++) {
            for (int cz = Math.floorDiv((int)Math.floor(box[1] - 1.0), 16); cz <= Math.floorDiv((int)Math.floor(box[3] + 1.0), 16); cz++) {
               for (int q : this.b.plots(cx, cz)) {
                  CityPlan.Plot other = this.plan.plots().get(q);
                  if ("field".equals(other.use()) && !seen.contains(other) && touching(f, other)) {
                     seen.add(other);
                     block.add(other);
                  }
               }
            }
         }
      }

      // (In the plan's order, so every chunk that works the block out lists it alike.)
      List<CityPlan.Plot> all = this.plan.plots();
      block.sort(java.util.Comparator.comparingInt(all::indexOf));
      return block;
   }

   /** Whether two plots touch: a corner of one within BLOCK_TOUCH of the other's outline, or inside it. */
   private static boolean touching(CityPlan.Plot a, CityPlan.Plot b) {
      double[] p = Shapes.box(a.outline());
      double[] q = Shapes.box(b.outline());
      if (p[0] > q[2] + BLOCK_TOUCH || q[0] > p[2] + BLOCK_TOUCH || p[1] > q[3] + BLOCK_TOUCH || q[1] > p[3] + BLOCK_TOUCH) {
         return false;
      }

      for (CityPlan.Plot[] pair : new CityPlan.Plot[][]{{a, b}, {b, a}}) {
         for (double[] v : pair[0].outline()) {
            if (Shapes.edge(v[0], v[1], pair[1].outline()) <= BLOCK_TOUCH || Shapes.inside(pair[1].outline(), v[0], v[1])) {
               return true;
            }
         }
      }

      return false;
   }

   /** The field at a point, or null. */
   private CityPlan.Plot fieldAt(double px, double pz) {
      for (int q : this.b.plots(Math.floorDiv((int)Math.floor(px), 16), Math.floorDiv((int)Math.floor(pz), 16))) {
         CityPlan.Plot other = this.plan.plots().get(q);
         if ("field".equals(other.use()) && Shapes.inside(other.outline(), px, pz)) {
            return other;
         }
      }

      return null;
   }

   /** What farm plot lies at a point: 2 a field, 1 a pen, orchard or vineyard, 0 none. */
   private int farmAt(double px, double pz) {
      int found = 0;
      for (int q : this.b.plots(Math.floorDiv((int)Math.floor(px), 16), Math.floorDiv((int)Math.floor(pz), 16))) {
         CityPlan.Plot other = this.plan.plots().get(q);
         if (BuildPlan.FARM_USES.contains(other.use()) && Shapes.inside(other.outline(), px, pz)) {
            found = Math.max(found, "field".equals(other.use()) ? 2 : 1);
         }
      }

      return found;
   }

   /** A farm lane is laid where farm plots lie this near (blocks) on two opposite sides of a block outside them. */
   static final double LANE_REACH = 3.0;

   /** Whether a block outside the farm plots lies between two of them, a field one or both (a farm lane: see column). */
   private boolean farmLane(double px, double pz) {
      for (double[] d : new double[][]{{1, 0}, {0, 1}, {0.7071, 0.7071}, {0.7071, -0.7071}}) {
         int ahead = 0;
         int behind = 0;
         for (double t = 1.0; t <= LANE_REACH && (ahead == 0 || behind == 0); t += 1.0) {
            ahead = ahead > 0 ? ahead : this.farmAt(px + d[0] * t, pz + d[1] * t);
            behind = behind > 0 ? behind : this.farmAt(px - d[0] * t, pz - d[1] * t);
         }

         if (ahead > 0 && behind > 0 && (ahead == 2 || behind == 2)) {
            return true;
         }
      }

      return false;
   }

   /**
    * A block of a main dock's stone quay: the wall's stone, solid from the bed (or the ground) up to the deck's height;
    * on its seaward edge a bollard every four blocks and on one side the crane's timber post on a stone base (its jib laid by
    * `docks`).
    */
   private void quay(int c, int x, int z, WallLayout.Dock d, double along, double across, boolean stone, int craneSide) {
      int deck = d.deck();
      int ground = this.real.ground(x, z);
      if (this.kind[c] == WALL || this.kind[c] == MOAT) {
         return;
      }

      int a = (int)Math.floor(along);
      int s = (int)Math.floor(Math.abs(across));
      boolean edge = along > d.start() + 1.0;
      // Over the water stone from the bed to the deck (a town's: a plank deck on posts every three along its seaward
      // edge, a beam under the rest of it); on the shore the ground built up or cut to the level of the path beside it
      // down from the gate (the quay's surface the wall's stone, or planks).
      this.blocks.removeIf(bl -> bl.x() == x && bl.z() == z && bl.y() > ground);
      if (this.real.water(x, z) && stone) {
         // (The water's column itself is not shaped: the stone stands in it.)
         for (int k = ground + 1; k <= deck; k++) {
            this.blocks.add(new ChunkWork.Block(x, k, z, Material.BRIDGE));
         }
      } else if (this.real.water(x, z)) {
         this.blocks.add(new ChunkWork.Block(x, deck, z, Material.DOCK));
         if (edge && s % 3 == 0) {
            for (int k = ground + 1; k < deck; k++) {
               this.blocks.add(new ChunkWork.Block(x, k, z, Material.DOCK_POST));
            }
         } else if (edge && deck - 1 > ground) {
            this.blocks.add(new ChunkWork.Block(x, deck - 1, z, Material.BEAM, Material.Shape.FULL, Math.abs(d.ox()) >= Math.abs(d.oz()) ? 2 : 1));
         }
      } else {
         this.kind[c] = EASED;
         this.y[c] = Math.max(deck, d.floor() - (int)Math.floor(Math.max(0.0, along - d.face())));
         this.top[c] = stone ? Material.BRIDGE : Material.DOCK;
      }

      if (!stone) {
         if (edge && s % 4 == 0 && Math.abs(s - FINGER_AT) > 1) {
            this.blocks.add(new ChunkWork.Block(x, deck + 1, z, Material.DOCK_POST));
         }

         return;
      }
      // (On the quay's seaward edge, clear of the wall's foot.)
      int ca = d.start() + 1;
      boolean crane = across * craneSide > 0.0 && Math.abs(s - CRANE_AT) <= 1 && Math.abs(a - ca) <= 1;
      int level = this.real.water(x, z) ? deck : this.y[c];
      if (across * craneSide > 0.0 && s == CRANE_AT && a == ca) {
         for (int k = level + 1; k <= deck + 5; k++) {
            this.blocks.add(new ChunkWork.Block(x, k, z, Material.DOCK_POST));
         }
      } else if (crane) {
         this.blocks.add(new ChunkWork.Block(x, level + 1, z, Material.BRIDGE, Material.Shape.SLAB, 0));
      } else if (along > d.start() + 1.0 && s % 4 == 0) {
         // A bollard on the seaward edge.
         this.blocks.add(new ChunkWork.Block(x, deck + 1, z, Material.DOCK_POST));
      }
   }

   /** A town's timber quay has a finger pier this far along it either side of the dock, reaching FINGER_LEN out. */
   static final int FINGER_AT = 9;
   static final int FINGER_LEN = 5;

   /**
    * A block of a finger pier off a town's timber quay (over the water only): a plank deck three wide, posts down to the
    * bed every three along its sides, fenced along them, a bollard at each corner of its end.
    */
   private void finger(int x, int z, WallLayout.Dock d, double along, double across) {
      if (!this.real.water(x, z)) {
         return;
      }

      int deck = d.deck();
      int ground = this.real.ground(x, z);
      boolean side = Math.abs(Math.abs(across) - FINGER_AT) > 0.5;
      int a = (int)Math.floor(along - d.start() - 2.0);
      boolean end = along > d.start() + 1.0 + FINGER_LEN;
      this.blocks.add(new ChunkWork.Block(x, deck, z, Material.DOCK));
      if (side && (a % 3 == 0 || end)) {
         for (int k = ground + 1; k < deck; k++) {
            this.blocks.add(new ChunkWork.Block(x, k, z, Material.DOCK_POST));
         }
      }

      if (side) {
         this.blocks.add(new ChunkWork.Block(x, deck + 1, z, end ? Material.DOCK_POST : Material.TIMBER_RAIL));
      }
   }

   /**
    * A woodlot's trees stand one in each square this wide, somewhere in it (8 since 2026-11-19, 1m.38: "reduce the density
    * of trees on tree farm (the field version, not the structure version)", a tree each 56 blocks of ground then about 100;
    * was 6).
    */
   static final int WOOD_EVERY = 8;

   /**
    * A block of a woodlot: under the crown of the tree of its square or a neighbour's (a tree in two of each three
    * WOOD_EVERY squares: a third fewer since 2026-10-17, the user's answer "about a third less"; at a place, a height of
    * four to six logs and a crown two wide by a hash of the square), its trunk two or more in from the woodlot's edge.
    * The woodlot in five bands along its length, each a stage of growth (the user's 0t.14: "one of saplings, one of small
    * trees, one of medium trees, one fully grown, one cut"): saplings; two logs under a small crown; three under a
    * smaller one; the full tree; a felled tree's stump, a sapling replanted beside every other one.
    */
   private void woodlot(int x, int z, int land, CityPlan.Plot plot) {
      double[] box = Shapes.box(plot.outline());
      boolean alongX = box[2] - box[0] >= box[3] - box[1];
      double length = Math.max(1.0, alongX ? box[2] - box[0] : box[3] - box[1]);
      int gx0 = Math.floorDiv(x, WOOD_EVERY);
      int gz0 = Math.floorDiv(z, WOOD_EVERY);
      for (int gx = gx0 - 1; gx <= gx0 + 1; gx++) {
         for (int gz = gz0 - 1; gz <= gz0 + 1; gz++) {
            int h = hash(gx, 7, gz);
            int tx = gx * WOOD_EVERY + 1 + h % (WOOD_EVERY - 2);
            int tz = gz * WOOD_EVERY + 1 + h / 8 % (WOOD_EVERY - 2);
            int dx = Math.abs(x - tx);
            int dz = Math.abs(z - tz);
            int stage = Math.min(4, (int)Math.floor(((alongX ? tx - box[0] : tz - box[1]) / length) * 5.0));
            // (The full-grown band's trees real Minecraft trees, the biome's own: the user's 34th list, 1f.16, "keep as is,
            // but replace the full grown for real trees from minecraft"; the trunk kept in from its chunk's sides for its
            // crown to fit the chunk, ChunkWork.Tree.)
            if (stage == 3) {
               int px = ChunkWork.treeIn(tx);
               int pz = ChunkWork.treeIn(tz);
               if (x == px && z == pz && hash(gx, 11, gz) % 3 != 0 && Shapes.inside(plot.outline(), px + 0.5, pz + 0.5)
                  && Shapes.edge(px + 0.5, pz + 0.5, plot.outline()) >= 2.0) {
                  this.plant(x, z, land);
                  return;
               }

               continue;
            }

            if (dx > 2 || dz > 2 || !Shapes.inside(plot.outline(), tx + 0.5, tz + 0.5) || Shapes.edge(tx + 0.5, tz + 0.5, plot.outline()) < 2.0
               || hash(gx, 11, gz) % 3 == 0) {
               continue;
            }

            if (stage == 0 || stage == 4) {
               // Saplings; or a stump, and a sapling replanted beside every other one.
               if (dx == 0 && dz == 0) {
                  this.blocks.add(stage == 0 ? new ChunkWork.Block(x, land + 1, z, Material.CROP, Material.Shape.FULL, Material.CROP_SAPLING)
                     : new ChunkWork.Block(x, land + 1, z, Material.DOCK_POST));
                  return;
               }

               if (stage == 4 && dx == 1 && dz == 0 && x > tx && h % 2 == 0) {
                  this.blocks.add(new ChunkWork.Block(x, land + 1, z, Material.CROP, Material.Shape.FULL, Material.CROP_SAPLING));
                  return;
               }

               continue;
            }

            if (stage < 3) {
               // A young tree: two or three logs, a crown a block (two logs) or two (three) round its top.
               int young = stage + 1;
               if (dx == 0 && dz == 0) {
                  for (int k = land + 1; k <= land + young; k++) {
                     this.blocks.add(new ChunkWork.Block(x, k, z, Material.DOCK_POST));
                  }

                  this.blocks.add(new ChunkWork.Block(x, land + young + 1, z, Material.BUSH));
                  return;
               }

               if (dx + dz <= young - 1) {
                  this.blocks.add(new ChunkWork.Block(x, land + young, z, Material.BUSH));
                  return;
               }

               continue;
            }

            int logs = 4 + h % 3;
            if (dx == 0 && dz == 0) {
               for (int k = land + 1; k <= land + logs; k++) {
                  this.blocks.add(new ChunkWork.Block(x, k, z, Material.DOCK_POST));
               }

               this.blocks.add(new ChunkWork.Block(x, land + logs + 1, z, Material.BUSH));
               return;
            }

            // The crown: two wide at the trunk's top and a block under it (its corners off), one wide over it.
            if (dx + dz <= 3) {
               this.blocks.add(new ChunkWork.Block(x, land + logs - 1, z, Material.BUSH));
               this.blocks.add(new ChunkWork.Block(x, land + logs, z, Material.BUSH));
            }

            if (dx <= 1 && dz <= 1) {
               this.blocks.add(new ChunkWork.Block(x, land + logs + 1, z, Material.BUSH));
            }

            return;
         }
      }
   }

   /** A pen has a beast to about this many blocks of its grass (0q.26). */
   static final int PEN_ROOM = 40;
   /** An orchard's trees stand this many blocks apart each way. */
   static final int ORCHARD_EVERY = 5;
   /** A vineyard's rows stand this many blocks apart. */
   static final int VINE_ROWS = 3;

   /**
    * The countryside's other sections (user, 2026-10-14: "trees, farm crops, arnimal pens should be sectioned off
    * diffrently"; the planner's pastures, orchards and vineyards were bare grass): a pasture fenced on its outer row, its
    * gate on the side nearest the settlement's middle, a water trough with hay beside it in its middle (its animals
    * come with the villagers, M9); an orchard in rows of small trees inside a hedge, open at its gate; a vineyard in
    * rows of trellises (fence posts under leaves). Each from the plot alone and the block's own place, so chunks agree.
    */
   private void farmland(int c, int x, int z, int land, CityPlan.Plot plot) {
      this.kind[c] = EASED;
      this.y[c] = land;
      this.top[c] = Material.GRASS;
      double px = x + 0.5;
      double pz = z + 0.5;
      double e = Shapes.edge(px, pz, plot.outline());
      double[] gate = this.gate(plot);
      boolean gateHere = gate != null && (int)Math.floor(gate[0]) == x && (int)Math.floor(gate[1]) == z;
      switch (plot.use()) {
         case "pasture" -> {
            if (e < RING) {
               // (A stripped log at each corner, a torch on it: the user, 2026-10-29, 0y.7.)
               if (!gateHere && penCorner(x, z, plot.outline())) {
                  this.blocks.add(new ChunkWork.Block(x, land + 1, z, Material.PEN_CORNER));
                  this.blocks.add(new ChunkWork.Block(x, land + 2, z, Material.TORCH));
                  return;
               }

               // (Stacked where the next post stands a step up, as the fields' edges: 0w.1. A cobblestone wall, mossy in places,
               // round every pen in every climate: the 29th list's 1a.22, the user's pick "Every pen, every climate".)
               this.fieldPost(x, z, land, gateHere ? (int)gate[2] : -1, Material.FIELD_WALL);
               return;
            }

            // (A wall where two of the ring's touch only at a corner, a block in from them: walls never join corner to
            // corner. Along a slanting side the ring's outer cells go to the ground beside it: LIST-34's 1f.17, 1f.34,
            // "animal pens still not properly connected".)
            if (e < RING + 1.0 && this.penGap(x, z, plot.outline())) {
               this.fieldPost(x, z, land, -1, Material.FIELD_WALL);
               return;
            }

            double[] mid = Shapes.centre(plot.outline());
            int tx = (int)Math.floor(mid[0]);
            int tz = (int)Math.floor(mid[1]);
            if (Shapes.edge(tx + 0.5, tz + 0.5, plot.outline()) > 2.5 && Shapes.inside(plot.outline(), tx + 0.5, tz + 0.5)) {
               if (x == tx && z == tz) {
                  this.blocks.add(new ChunkWork.Block(x, land + 1, z, Material.TROUGH));
                  return;
               } else if (z == tz && Math.abs(x - tx) == 1) {
                  this.blocks.add(new ChunkWork.Block(x, land + 1, z, Material.HAY));
                  return;
               }
            }

            // Its beasts (the user's 0q.26, "farm animals in pens and pastures"): one kind a pen by its place, sheep,
            // cows, pigs or chickens, about one to PEN_ROOM blocks of grass, clear of its fence; set as the green's sheep.
            if (e >= RING + 1.5 && Math.floorMod(x * 73856093 ^ z * 19349663, PEN_ROOM) == 0) {
               int kind = Math.floorMod(tx * 31 + tz * 17, 4);
               int item = kind == 0 ? ChunkWork.Thing.COW : kind == 1 ? ChunkWork.Thing.PIG : kind == 2 ? ChunkWork.Thing.CHICKEN
                  : Math.floorMod(x + z, 5) == 0 ? 15 : Math.floorMod(x + z, 7) == 0 ? 12 : 0;
               this.thing(ChunkWork.Thing.ANIMAL, x, land + 1, z, Math.floorMod(x + z, 4), item);
            }
         }
         case "orchard" -> {
            if (e < RING) {
               if (!gateHere) {
                  this.blocks.add(new ChunkWork.Block(x, land + 1, z, Material.BUSH));
               }

               return;
            }

            // The tree whose crown this block is under: its trunk on the grid, two in from the orchard's edge.
            int tx = x - Math.floorMod(x, ORCHARD_EVERY) + ORCHARD_EVERY / 2;
            int tz = z - Math.floorMod(z, ORCHARD_EVERY) + ORCHARD_EVERY / 2;
            int dx = Math.abs(x - tx);
            int dz = Math.abs(z - tz);
            if (dx > 1 || dz > 1 || !Shapes.inside(plot.outline(), tx + 0.5, tz + 0.5) || Shapes.edge(tx + 0.5, tz + 0.5, plot.outline()) < 2.5) {
               return;
            }

            if (dx == 0 && dz == 0) {
               for (int k = land + 1; k <= land + 3; k++) {
                  this.blocks.add(new ChunkWork.Block(x, k, z, Material.DOCK_POST));
               }

               this.blocks.add(new ChunkWork.Block(x, land + 4, z, Material.BUSH));
            } else {
               this.blocks.add(new ChunkWork.Block(x, land + 3, z, Material.BUSH));
               if (dx + dz == 1) {
                  this.blocks.add(new ChunkWork.Block(x, land + 4, z, Material.BUSH));
               }
            }
         }
         case "woodlot" -> this.woodlot(x, z, land, plot);
         default -> {
            // A vineyard: rows along its longer side.
            double[] box = Shapes.box(plot.outline());
            boolean alongX = box[2] - box[0] >= box[3] - box[1];
            if (e >= 1.5) {
               this.trellis(x, z, land, alongX ? z : x, alongX ? x : z);
            }
         }
      }
   }

   /** A pen's corner turns at least this much (radians): a bend smaller than this is no corner. */
   static final double PEN_TURN = Math.toRadians(30.0);

   /**
    * Whether block (x, z) is the fence's block at a corner of the pen `poly`: the block under the point a little in from
    * the corner along the line halving it, for each corner turning PEN_TURN or more.
    */
   static boolean penCorner(int x, int z, List<double[]> poly) {
      int n = poly.size();
      for (int i = 0; i < n; i++) {
         double[] v = poly.get(i);
         if (Math.abs(v[0] - x - 0.5) > 2.0 || Math.abs(v[1] - z - 0.5) > 2.0) {
            continue;
         }

         double[] a = poly.get((i + n - 1) % n);
         double[] b = poly.get((i + 1) % n);
         double ax = a[0] - v[0];
         double az = a[1] - v[1];
         double bx = b[0] - v[0];
         double bz = b[1] - v[1];
         double la = Fast.hypot(ax, az);
         double lb = Fast.hypot(bx, bz);
         if (la < 1e-9 || lb < 1e-9) {
            continue;
         }

         double cos = (ax * bx + az * bz) / (la * lb);
         if (Math.PI - Math.acos(Math.max(-1.0, Math.min(1.0, cos))) < PEN_TURN) {
            continue;
         }

         double ux = ax / la + bx / lb;
         double uz = az / la + bz / lb;
         double lu = Fast.hypot(ux, uz);
         if (lu < 1e-9) {
            continue;
         }

         ux /= lu;
         uz /= lu;
         if (!Shapes.inside(poly, v[0] + ux * 0.9, v[1] + uz * 0.9)) {
            ux = -ux;
            uz = -uz;
         }

         // (Further in along the halving line until the block is the pen's own, its middle inside: else the corner's block
         // went to the ground beside and had no log, the 34th list's 1f.34.)
         int cx = Integer.MIN_VALUE;
         int cz = Integer.MIN_VALUE;
         for (double k = 0.9; k <= 2.0 && cx == Integer.MIN_VALUE; k += 0.5) {
            int qx = (int)Math.floor(v[0] + ux * k);
            int qz = (int)Math.floor(v[1] + uz * k);
            if (Shapes.inside(poly, qx + 0.5, qz + 0.5)) {
               cx = qx;
               cz = qz;
            }
         }

         if (cx == x && cz == z) {
            return true;
         }
      }

      return false;
   }

   /**
    * A pasture's or orchard's way in {x, z, facing}: half a block in from the middle of one of its sides (three or more
    * long), the nearest the settlement's middle whose gate block is the plot's own farmland, off the roads and clear of
    * the walls; facing out; null if none has room. Worked out once per plan (BuildPlan.fieldGates), so chunks agree.
    */
   private double[] gate(CityPlan.Plot plot) {
      double[] found = this.b.fieldGates.computeIfAbsent(plot, f -> {
         List<double[]> o = f.outline();
         double[] mid = Shapes.centre(o);
         List<double[]> sides = new ArrayList<>();
         for (int s = 0; s < o.size(); s++) {
            double[] a = o.get(s);
            double[] b = o.get((s + 1) % o.size());
            double mx = (a[0] + b[0]) / 2.0;
            double mz = (a[1] + b[1]) / 2.0;
            double ix = mid[0] - mx;
            double iz = mid[1] - mz;
            double len = Fast.hypot(ix, iz);
            if (Fast.hypot(b[0] - a[0], b[1] - a[1]) >= 3.0 && len > 1e-6) {
               sides.add(new double[]{mx + ix / len * 0.5, mz + iz / len * 0.5, facing(-ix, -iz),
                  Fast.hypot(mx - this.plan.centreX(), mz - this.plan.centreZ())});
            }
         }

         sides.sort(java.util.Comparator.comparingDouble(v -> v[3]));
         for (double[] g : sides) {
            double gx = Math.floor(g[0]) + 0.5;
            double gz = Math.floor(g[1]) + 0.5;
            boolean clear = Shapes.inside(o, gx, gz) && this.ground.covers(gx, gz) && this.ground.kind(gx, gz) == GroundPlan.FARM && !this.offWall(gx, gz);
            for (List<double[]> r : this.plan.roads()) {
               clear &= Shapes.polyline(gx, gz, r) > 3.0;
            }

            if (clear) {
               return new double[]{g[0], g[1], g[2]};
            }
         }

         return new double[0];
      });
      return found.length == 0 ? null : found;
   }

   /** The field laid at a block of this chunk (as `column` decides it), or null. */
   private CityPlan.Plot fieldAt(int x, int z) {
      int p = (x - this.x0 + 1) * 18 + (z - this.z0 + 1);
      if (this.real.water(x, z) || this.pkind[p] != NONE || this.pfield[p] == null) {
         return null;
      }

      // (Not the fence's row round a flat field.)
      if (this.fieldFence(this.pfield[p]) != null && Shapes.edge(x + 0.5, z + 0.5, this.pfield[p].outline()) < FENCE_BAND) {
         return null;
      }

      double px = x + 0.5;
      double pz = z + 0.5;
      if (!this.ground.covers(px, pz) || this.ground.kind(px, pz) != GroundPlan.FARM || this.offWall(px, pz)) {
         return null;
      }

      for (List<double[]> r : this.roads) {
         if (Shapes.polyline(px, pz, r) <= 1.5) {
            return null;
         }
      }

      return this.pfield[p];
   }

   private void fieldKind(int c, int x, int z, int land, int kind) {
      if (kind == Material.CROP_HIVE) {
         // A honey farm: a hive every sixteen blocks each way (user, 2026-10-14: beehives "like 5/10 of current", then
         // "2/10 of current beehives", which was every seven: 1 in 256 blocks against 1 in 49), flowers over half the
         // grass between. Since 2026-10-31 on a log bench (the user's 0w.28, "beehives should be on top of a log", BH-1 "a
         // row of hives on a log bench"): three logs on their side along x, a hive on each end one (the bench's three
         // columns in the one chunk, from its first column).
         this.top[c] = Material.GRASS;
         int bench = Math.floorMod(z, 16) == 0 ? Math.floorMod(x, 16) : -1;
         if (bench >= 0 && bench <= 2) {
            this.blocks.add(new ChunkWork.Block(x, land + 1, z, Material.LOG_STACK, Material.Shape.FULL, 1));
            if (bench != 1) {
               this.blocks.add(new ChunkWork.Block(x, land + 2, z, Material.CROP, Material.Shape.FULL, Material.CROP_HIVE));
            }
         } else if (hash(x, 4, z) < 50) {
            this.blocks.add(new ChunkWork.Block(x, land + 1, z, Material.CROP, Material.Shape.FULL, Material.CROP_FLOWER));
         }

         return;
      }

      if (kind == Material.CROP_COCOA) {
         // A cocoa grove: a post of jungle log three high every four blocks, pods on its four sides (two up, and on
         // some three up), each written by the block it hangs in so that chunks agree.
         this.top[c] = Material.GRASS;
         int mx = Math.floorMod(x, 4);
         int mz = Math.floorMod(z, 4);
         if (mx == 0 && mz == 0) {
            for (int k = land + 1; k <= land + 3; k++) {
               this.blocks.add(new ChunkWork.Block(x, k, z, Material.CROP, Material.Shape.FULL, Material.CROP_COCOA_POST));
            }
         } else if (mx == 0 && (mz == 1 || mz == 3) || mz == 0 && (mx == 1 || mx == 3)) {
            // The way to the post: 0 north, 1 east, 2 south, 3 west.
            int to = mz == 1 ? 0 : mz == 3 ? 2 : mx == 1 ? 3 : 1;
            int post = this.real.ground(x + (to == 1 ? 1 : to == 3 ? -1 : 0), z + (to == 2 ? 1 : to == 0 ? -1 : 0));
            for (int up = 2; up <= 3; up++) {
               if (post + up > land && (up == 2 || hash(x, up, z) < 50)) {
                  this.blocks.add(new ChunkWork.Block(x, post + up, z, Material.CROP, Material.Shape.FULL, Material.CROP_COCOA + 16 * to));
               }
            }
         }

         return;
      }

      if (kind == Material.CROP_BUSH) {
         this.top[c] = Material.GRASS;
         if (Math.floorMod(x, 2) == 0 && Math.floorMod(z, 2) == 0) {
            this.blocks.add(new ChunkWork.Block(x, land + 1, z, Material.CROP, Material.Shape.FULL, kind));
         }

         return;
      }

      // Where it is hot a field needs water (user, 2026-10-14: "crop only needs water if it is in a hotter biome";
      // elsewhere the mod keeps the fields moist): a watering hole every nine blocks each way, which keeps all the
      // ploughed ground between moist, dug only where the land round it is as high (so the water stays in it).
      if (this.hole(x, z, land, kind)) {
         this.y[c] = land - 1;
         this.top[c] = Material.FILL;
         this.blocks.add(new ChunkWork.Block(x, land, z, Material.WATER));
         return;
      }

      if (this.b.style.climate() == Style.Climate.HOT && this.besideHole(x, z)) {
         this.top[c] = Material.GRASS;
         this.blocks.add(new ChunkWork.Block(x, land + 1, z, Material.CROP, Material.Shape.FULL, Material.CROP_CANE));
         this.blocks.add(new ChunkWork.Block(x, land + 2, z, Material.CROP, Material.Shape.FULL, Material.CROP_CANE));
         return;
      }

      this.top[c] = Material.FARMLAND;
      if (kind == Material.CROP_GRAIN && hash(x, 1, z) == 0 && hash(z, 2, x) < 45) {
         // A haystack here and there on the grain (user, 2026-10-14: "farm lands ... with hay stacks").
         this.top[c] = Material.GRASS;
         this.blocks.add(new ChunkWork.Block(x, land + 1, z, Material.HAY));
         if (hash(x, 3, z) < 50) {
            this.blocks.add(new ChunkWork.Block(x, land + 2, z, Material.HAY));
         }

         return;
      }

      if (kind == Material.CROP_VINE && Math.floorMod(z, 3) == 2) {
         if (hash(x, land, z) < 35) {
            this.blocks.add(new ChunkWork.Block(x, land + 1, z, Material.CROP, Material.Shape.FULL, Material.CROP_FRUIT));
         }

         return;
      }

      this.blocks.add(new ChunkWork.Block(x, land + 1, z, Material.CROP, Material.Shape.FULL, kind));
   }

   /**
    * A one-block outline round a footprint (and its sheds), standing on it: the placeholder for M5's building. A round
    * footprint's is two blocks thick (user, 2026-10-13: "shouldn't they be even circles and maybe a bit thicker?").
    */
   private void marker(int lx, int lz) {
      int p = (lx + 1) * 18 + lz + 1;
      Material m = this.ptop[p];
      if (this.pround[p] != null) {
         if (Shapes.edge(this.x0 + lx + 0.5, this.z0 + lz + 0.5, this.pround[p]) <= 2.0) {
            this.blocks.add(new ChunkWork.Block(this.x0 + lx, this.py[p] + 1, this.z0 + lz, Material.MARKER_LANDMARK));
         }

         return;
      }

      for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
         int q = (lx + 1 + d[0]) * 18 + lz + 1 + d[1];
         if (this.pkind[q] != LOT || this.ptop[q] != m) {
            this.blocks.add(new ChunkWork.Block(this.x0 + lx, this.py[p] + 1, this.z0 + lz,
               m == Material.FOUNDATION_LANDMARK ? Material.MARKER_LANDMARK : Material.MARKER));
            return;
         }
      }
   }

   // ------------------------------------------------------------------ steps and terraces

   /**
    * Steps where the ground climbs: a slab on a street a block under its neighbour, stairs where it climbs two; stairs
    * too where the block above carries a step of its own (a slab after a slab is a whole block up: user, 2026-10-14,
    * "paths are still 2 blocks high in some places ... right after the gate"), and stairs at the foot of a street's
    * step on the land or yard below it (a gate's pad ended a block over a yard, its step a block and a half up).
    */
   private void steps() {
      int[][] dirs = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}}; // facing 0 north, 1 east, 2 south, 3 west
      for (int lx = 0; lx < 16; lx++) {
         for (int lz = 0; lz < 16; lz++) {
            int c = lx * 16 + lz;
            if (this.kind[c] == EASED || this.kind[c] == LOT && (this.top[c] == Material.GRASS || this.top[c] == Material.PAVING || this.top[c] == Material.YARD_PAVING)) {
               // Land or a yard a block under a street that carries a step: stairs up to it.
               for (int f = 0; f < 4; f++) {
                  int q = (lx + 1 + dirs[f][0]) * 18 + lz + 1 + dirs[f][1];
                  if (this.pkind[q] == STREET && this.py[q] == this.y[c] + 1 && this.stepped(this.x0 + lx + dirs[f][0], this.z0 + lz + dirs[f][1], this.y[c] + 1)) {
                     this.blocks.add(new ChunkWork.Block(this.x0 + lx, this.y[c] + 1, this.z0 + lz, this.stepMaterial(this.kind[c] == LOT ? this.top[c] : Material.COBBLE),
                        Material.Shape.STAIRS, f));
                     break;
                  }
               }
            }

            if (this.kind[c] != STREET && this.kind[c] != LOT) {
               continue;
            }

            int h = this.y[c];
            int up = 0;
            int upFacing = -1;
            int lowest = h;
            for (int f = 0; f < 4; f++) {
               int q = (lx + 1 + dirs[f][0]) * 18 + lz + 1 + dirs[f][1];
               if (this.pkind[q] == NONE) {
                  continue;
               }

               int d = this.py[q] - h;
               if (d > up) {
                  up = d;
                  upFacing = f;
               }

               lowest = Math.min(lowest, this.py[q]);
            }

            CastleWay.Spot way = this.pway[(lx + 1) * 18 + lz + 1];
            // (1m.76: a street over a bank, its parapet a block over it (none where a step is laid), its face stone bricks.)
            boolean overBank = this.kind[c] == STREET && this.bankBeside(this.x0 + lx, this.z0 + lz, h);
            if (this.kind[c] == STREET && way == null && up == 0 && (this.parapetAt(this.x0 + lx, this.z0 + lz) || this.parapetJoint(this.x0 + lx, this.z0 + lz))) {
               this.blocks.add(new ChunkWork.Block(this.x0 + lx, h + 1, this.z0 + lz, Material.BANK_RAIL));
            }

            if (this.kind[c] == STREET && way != null) {
               this.wayStep(lx, lz, way);
            } else if (this.kind[c] == STREET && up == 1) {
               boolean flight = this.stepped(this.x0 + lx + dirs[upFacing][0], this.z0 + lz + dirs[upFacing][1], h + 1);
               this.blocks.add(new ChunkWork.Block(this.x0 + lx, h + 1, this.z0 + lz, this.stepMaterial(this.top[c]), flight ? Material.Shape.STAIRS : Material.Shape.SLAB,
                  flight ? upFacing : -1));
            } else if (this.kind[c] == STREET && up >= 2) {
               this.blocks.add(new ChunkWork.Block(this.x0 + lx, h + 1, this.z0 + lz, this.stepMaterial(this.top[c]), Material.Shape.STAIRS, upFacing));
            }

            // (1o.9: a wall's ledge planted, meadow and flowers on its grass where no garden or hedge of the lot's lies.)
            int pc = (lx + 1) * 18 + lz + 1;
            if (this.pledge[pc] && this.kind[c] == LOT && this.plgarden[pc] == 0 && this.pgarden[pc] == 0 && this.pcroft[pc] == null) {
               int roll = hash(this.x0 + lx, 23, this.z0 + lz);
               if (roll < 70) {
                  this.blocks.add(new ChunkWork.Block(this.x0 + lx, h + 1, this.z0 + lz, Material.CROP, Material.Shape.FULL, roll < 12 ? Material.CROP_FLOWER : Material.CROP_MEADOW));
               }
            }

            // A face of stone where this terrace or street stands two or more above its neighbour.
            for (int k = lowest + 1; k < h && h - lowest >= 2; k++) {
               this.blocks.add(new ChunkWork.Block(this.x0 + lx, k, this.z0 + lz, overBank || this.flightAt(this.x0 + lx, this.z0 + lz) ? Material.BANK_WALL : Material.RETAINING));
            }
         }
      }
   }

   /** 1m.76: the level of block (x, z) where it is a street's bank (GroundPlan.bank, on no lot: a lot is laid first), else NaN. */
   private double bankAt(int x, int z) {
      double b = this.ground.bank(x + 0.5, z + 0.5);
      return Double.isNaN(b) || this.owner(x, z) != -1 ? Double.NaN : b;
   }

   /** 1m.76: whether a bank block beside street block (x, z) at h lies two or more under it. */
   private boolean bankBeside(int x, int z, int h) {
      for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
         double b = this.bankAt(x + d[0], z + d[1]);
         if (!Double.isNaN(b) && Math.round(b) <= h - 2) {
            return true;
         }
      }

      return false;
   }

   /**
    * 1m.76: street block (x, z)'s level where a parapet may stand on it, else MIN_VALUE: a street (not a castle's way, no
    * door's landing) with no street or lot over it beside it (a step goes there). From the plan alone.
    */
   private int railable(int x, int z) {
      double px = x + 0.5;
      double pz = z + 0.5;
      int h = this.level(x, z, true);
      if (h == Integer.MIN_VALUE || this.ground.ramp(px, pz) || this.landingAt(x, z) != Integer.MIN_VALUE) {
         return Integer.MIN_VALUE;
      }

      for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
         int n = this.level(x + d[0], z + d[1], false);
         if (n != Integer.MIN_VALUE && n > h) {
            return Integer.MIN_VALUE;
         }
      }

      return h;
   }

   /**
    * 1m.76: whether street block (x, z) carries the bank's parapet (BANK_RAIL a block over it): a bank two or more under it
    * beside it, where a parapet may stand (railable). From the plan alone, so the chunks on either side of a border agree.
    */
   private boolean parapetAt(int x, int z) {
      boolean near = false;
      for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
         near |= !Double.isNaN(this.bankAt(x + d[0], z + d[1]));
      }

      if (!near) {
         return false;
      }

      int h = this.railable(x, z);
      return h != Integer.MIN_VALUE && this.bankBeside(x, z, h);
   }

   /**
    * 1m.76: a parapet post where two would touch only at a corner (the bank's edge steps along a slanting street; walls join
    * side to side, as the fields' 1g.33): street block (x, z), no post of its own, with posts on two sides of it at a right
    * angle and none on the corner between them.
    */
   private boolean parapetJoint(int x, int z) {
      boolean near = false;
      for (int dx = -2; dx <= 2 && !near; dx++) {
         for (int dz = -2; dz <= 2 && !near; dz++) {
            near = !Double.isNaN(this.ground.bank(x + dx + 0.5, z + dz + 0.5)); // (a quick look: the lots come later)
         }
      }

      if (!near || this.parapetAt(x, z) || this.railable(x, z) == Integer.MIN_VALUE) {
         return false;
      }

      for (int sx = -1; sx <= 1; sx += 2) {
         for (int sz = -1; sz <= 1; sz += 2) {
            if (this.parapetAt(x + sx, z) && this.parapetAt(x, z + sz) && !this.parapetAt(x + sx, z + sz)) {
               return true;
            }
         }
      }

      return false;
   }

   /**
    * 1k.47 (the user's pick of 2026-11-16, "Dress the cut as terraces"; a castle's platform against a hill left a bare
    * cut 20 to 30 blocks high): the eased land at x, z where the plan cuts it down to a castle's platform
    * (GroundPlan.castleCut), laid in flat steps TERRACE_RISE high up from the platform, else Integer.MIN_VALUE. From the
    * plan and the land alone (no road, water or field there), so the chunks on either side of a border agree.
    */
   private int castleTerrace(int x, int z) {
      double px = x + 0.5;
      double pz = z + 0.5;
      double base = this.ground.castleCut(px, pz);
      if (Double.isNaN(base) || !CASTLE_TERRACES.get() || !this.ground.covers(px, pz) || this.real.water(x, z) || this.ground.kind(px, pz) == GroundPlan.FARM) {
         return Integer.MIN_VALUE;
      }

      double w = this.ground.weight(px, pz);
      if (w <= 0.01) {
         return Integer.MIN_VALUE;
      }

      for (List<double[]> r : this.roads) {
         if (Shapes.polyline(px, pz, r) <= 1.5) {
            return Integer.MIN_VALUE;
         }
      }

      int land = this.unpitted(x, z);
      // (1n.13: by the water the land eased to the shore's slope first, so no terrace stands over it.)
      int eased = GroundPlan.SHORE_RING.get() ? this.eased(land, px, pz, w) : (int)Math.round(land + (this.ground.target(px, pz) - land) * w);
      int floor = (int)Math.round(base);
      if (eased <= floor) {
         return Integer.MIN_VALUE;
      }

      return floor + Math.floorDiv(eased - floor, TERRACE_RISE) * TERRACE_RISE;
   }

   /**
    * 1k.47: the height the land at x, z off the plan's lots and streets gets (in a chunk beside this one): the castle's
    * terraces, else the land eased toward the plan, else the world's ground; Integer.MIN_VALUE where it is a field's or
    * water. As column() makes it, but for a pen's apron and a filled pond.
    */
   private int easedLand(int x, int z) {
      double px = x + 0.5;
      double pz = z + 0.5;
      if (!this.ground.covers(px, pz) || this.real.water(x, z) || this.ground.kind(px, pz) == GroundPlan.FARM) {
         return Integer.MIN_VALUE;
      }

      double w = this.ground.weight(px, pz);
      if (w <= 0.01 && !this.shoreHeld(px, pz)) {
         return this.realGround(x, z);
      }

      int terrace = this.castleTerrace(x, z);
      if (terrace != Integer.MIN_VALUE) {
         return terrace;
      }

      int land = this.unpitted(x, z);
      // (1n.13: as column() lays it, the shore's slope with it, so the chunks either side of a border agree.)
      return GroundPlan.SHORE_RING.get() ? this.eased(land, px, pz, w) : (int)Math.round(land + (this.ground.target(px, pz) - land) * w);
   }

   /**
    * LIST-40 1n.13 (the user's screenshots of 2026-11-26, "wierld block walls around castle that is too close to ocean,
    * fix these"): the plan's ground at px, pz held to the shore's slope round a castle by the water (GroundPlan.shore),
    * with GroundPlan.SHORE_RING; else the plan's ground as it is.
    */
   private double shoreTarget(double px, double pz) {
      double target = this.ground.target(px, pz);
      double shore = GroundPlan.SHORE_RING.get() ? this.ground.shore(px, pz) : Double.NaN;
      return !Double.isNaN(shore) && shore < target ? shore : target;
   }

   /**
    * The land eased toward the plan's ground by `w`. 1n.13 (SHORE_RING): eased toward the shore's slope (shoreTarget), so
    * the land round a castle's slope runs down with it into the land beyond, never stands over it as a ridge (in the save
    * the land eased toward the castle's lawn stood 6 to 10 blocks over the slope by the sea, faced in stone); before, as
    * 1m.13 laid it, the eased land cut down to the slope where the slope's cells lay (the castle's land only).
    */
   private int eased(int land, double px, double pz, double w) {
      if (GroundPlan.SHORE_RING.get()) {
         // (Where the slope bites, held to it as fully as the castle's land holds (GroundPlan.shoreHold), not by the town's
         // fade alone: that is nought on the water's cells, and the land's blocks by the water kept their height.)
         double target = this.ground.target(px, pz);
         double shore = this.ground.shore(px, pz);
         if (!Double.isNaN(shore) && shore < Math.max(target, land)) {
            w = Math.max(w, this.ground.shoreHold(px, pz));
            target = Math.min(target, shore);
         }

         return (int)Math.round(land + (target - land) * w);
      }

      int y = (int)Math.round(land + (this.ground.target(px, pz) - land) * w);
      double shore = this.ground.shore(px, pz);
      return !Double.isNaN(shore) && shore < y ? (int)Math.round(shore) : y; // (1m.13: a castle's land sloping down to the water)
   }

   /** 1n.13: whether the land at px, pz is held to a castle's shore slope (SHORE_RING), the town's fade nought there or not. */
   private boolean shoreHeld(double px, double pz) {
      return GroundPlan.SHORE_RING.get() && this.ground.shoreHold(px, pz) > 0.01 && !Double.isNaN(this.ground.shore(px, pz));
   }

   /** 1n.13: whether a plot is the castle's land (in its ward, or its citadel lot): only those slope to the water. */
   static boolean castleLot(CityPlan.Plot plot) {
      return "castle".equals(plot.ward()) || "citadel".equals(plot.landmark());
   }

   /** 1n.13: the castle's land, its wards' outlines and its citadel lots' (onCastleGround), read once. */
   private List<List<double[]>> castleGrounds;

   /** 1n.13: whether px, pz lies on a castle's land (a castle ward, or a citadel lot). */
   private boolean onCastleGround(double px, double pz) {
      if (this.castleGrounds == null) {
         this.castleGrounds = new ArrayList<>();
         for (CityPlan.Ward w : this.plan.wards()) {
            if ("castle".equals(w.type()) && w.outline() != null && w.outline().size() >= 3) {
               this.castleGrounds.add(w.outline());
            }
         }

         for (CityPlan.Plot p : this.plan.plots()) {
            if ("citadel".equals(p.landmark()) && p.outline() != null && p.outline().size() >= 3) {
               this.castleGrounds.add(p.outline());
            }
         }
      }

      for (List<double[]> g : this.castleGrounds) {
         if (Shapes.inside(g, px, pz)) {
            return true;
         }
      }

      return false;
   }

   /**
    * 1k.47: a face of stone on each terrace round a castle, and on the land cut down beside them, where it stands two or
    * more above its neighbour (the next terrace down, the castle's ground, the eased land), so the cut reads as built
    * steps, not a bare cliff; the tops stay grass.
    */
   private void terraceFaces() {
      if (!CASTLE_TERRACES.get()) {
         return;
      }

      int[][] dirs = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
      for (int lx = 0; lx < 16; lx++) {
         for (int lz = 0; lz < 16; lz++) {
            int c = lx * 16 + lz;
            int x = this.x0 + lx;
            int z = this.z0 + lz;
            // (A terrace, or eased land round the castle beside one: the edges of the terraced ground too.)
            if (!this.terraced[c] && (this.kind[c] != EASED || Double.isNaN(this.ground.castleNear(x + 0.5, z + 0.5)))) {
               continue;
            }

            int h = this.y[c];
            int lowest = h;
            for (int[] d : dirs) {
               int nx = lx + d[0];
               int nz = lz + d[1];
               int q = (nx + 1) * 18 + nz + 1;
               int n;
               if (nx >= 0 && nx < 16 && nz >= 0 && nz < 16) {
                  n = this.kind[nx * 16 + nz] != NONE ? this.y[nx * 16 + nz] : this.realGround(x + d[0], z + d[1]);
               } else {
                  n = this.pkind[q] != NONE ? this.py[q] : this.easedLand(x + d[0], z + d[1]);
               }

               if (n != Integer.MIN_VALUE) {
                  lowest = Math.min(lowest, n);
               }
            }

            for (int k = lowest + 1; k < h && h - lowest >= 2; k++) {
               this.blocks.add(new ChunkWork.Block(this.x0 + lx, k, this.z0 + lz, Material.RETAINING));
            }
         }
      }
   }

   /**
    * Whether the street block (x, z), at height h, carries a step: a plan street or lot a block or more above it
    * beside it. From the plan alone, so the chunks on either side of a border agree.
    */
   private boolean stepped(int x, int z, int h) {
      if (this.level(x, z, true) != h) {
         return false;
      }

      for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
         int n = this.level(x + d[0], z + d[1], false);
         if (n != Integer.MIN_VALUE && n > h) {
            return true;
         }
      }

      return false;
   }

   /**
    * A step on a castle's way up (castle step G2, CastleWay): only up the way, never across it (its lanes stand at their
    * own heights side by side); stairs on the grand stair, its kerb and the top landing, a slab or stairs on the cart
    * ramp as on a street; none under a balustrade.
    */
   private void wayStep(int lx, int lz, CastleWay.Spot way) {
      int f = CastleWay.up(way.way());
      if (f < 0 || this.wayRail(lx, lz, way)) {
         return;
      }

      int[][] dirs = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
      int c = lx * 16 + lz;
      int h = this.y[c];
      int q = (lx + 1 + dirs[f][0]) * 18 + lz + 1 + dirs[f][1];
      int up = this.pkind[q] == NONE ? 0 : this.py[q] - h;
      if (up < 1) {
         return;
      }

      // (Stairs on the ramp only where it climbs on at once, a slab else: not by the higher block between it and the stair.)
      boolean grand = CastleWay.grand(way);
      int far = this.level(this.x0 + lx + 2 * dirs[f][0], this.z0 + lz + 2 * dirs[f][1], true);
      boolean flight = grand || up >= 2 || far != Integer.MIN_VALUE && far > h + 1;
      this.blocks.add(new ChunkWork.Block(this.x0 + lx, h + 1, this.z0 + lz, grand ? Material.BRIDGE : this.stepMaterial(this.top[c]),
         flight ? Material.Shape.STAIRS : Material.Shape.SLAB, flight ? f : -1));
   }

   /**
    * Whether a castle's way carries a balustrade at a block of the chunk: between its stair and its ramp along the climb,
    * and on a kerb past the top landing where the way stands over the ground beside it.
    */
   private boolean wayRail(int lx, int lz, CastleWay.Spot way) {
      int x = this.x0 + lx;
      int z = this.z0 + lz;
      if (way.lane() == CastleWay.BETWEEN) {
         return CastleWay.railed(way);
      }

      if (way.lane() != CastleWay.KERB) {
         return false;
      }

      // (A kerb's lantern or banner stands on a post of the balustrade's stone where there is no balustrade.)
      if (CastleWay.post(way.way(), way.out()) != CastleWay.NO_POST) {
         return true;
      }

      int[] d = CastleWay.beyond(way);
      int n = this.level(x + d[0], z + d[1], false);
      if (n == Integer.MIN_VALUE) {
         n = this.real.ground(x + d[0], z + d[1]);
      }

      return n < this.y[lx * 16 + lz];
   }

   /**
    * The balustrades of the castles' ways up (PARAPET: stone-brick walls, deepslate in cold lands, sandstone in hot
    * ones), with their lanterns and the lord's banners (castle step G2b, `CastleWay.post`).
    */
   private void wayRails() {
      for (int lx = 0; lx < 16; lx++) {
         for (int lz = 0; lz < 16; lz++) {
            int c = lx * 16 + lz;
            CastleWay.Spot way = this.pway[(lx + 1) * 18 + lz + 1];
            if (way == null || this.kind[c] != STREET || !this.wayRail(lx, lz, way)) {
               continue;
            }

            this.blocks.add(new ChunkWork.Block(this.x0 + lx, this.y[c] + 1, this.z0 + lz, Material.PARAPET));
            int post = CastleWay.post(way.way(), way.out());
            if (post == CastleWay.LAMP) {
               this.blocks.add(new ChunkWork.Block(this.x0 + lx, this.y[c] + 2, this.z0 + lz, Material.LANTERN));
            } else if (post == CastleWay.BANNER && way.lane() == CastleWay.KERB) {
               this.blocks.add(new ChunkWork.Block(this.x0 + lx, this.y[c] + 2, this.z0 + lz, Material.BANNER, Material.Shape.FULL,
                  this.wayColour(way.way()) * 16 + CastleWay.bannerRotation(way.way())));
            }
         }
      }
   }

   /** The colour of the lord whose castle a way leads up to (its gate on the castle's wall: `Castles.colour`). */
   private int wayColour(GroundPlan.Way w) {
      int colour = 14;
      double near = Double.MAX_VALUE;
      for (Castles castle : this.b.castles()) {
         double d = Shapes.edge(w.gx(), w.gz(), castle.line);
         if (d < near) {
            near = d;
            colour = castle.colour;
         }
      }

      return colour;
   }

   /**
    * The way's floor at block (x, z) by a castle way's foot off its cells (CastleWay.past; not GroundPlan's ramp, which
    * `planned` reads first): on the castle's lot but no building's footprint, or open ground off the town's streets;
    * else MIN_VALUE. From the plan alone: both chunks at a border agree.
    */
   private int pastFoot(int x, int z) {
      double px = x + 0.5;
      double pz = z + 0.5;
      GroundPlan.Way w = CastleWay.past(this.ground, px, pz);
      if (w == null || this.ground.ramp(px, pz) || this.ground.kind(px, pz) == GroundPlan.WATER) {
         return Integer.MIN_VALUE;
      }

      boolean castle = false;
      for (int p : this.b.plots(Math.floorDiv(x, 16), Math.floorDiv(z, 16))) {
         CityPlan.Plot plot = this.plan.plots().get(p);
         if (Shapes.inside(plot.outline(), px, pz)) {
            if (plot.footprint() != null && Shapes.inside(plot.footprint(), px, pz) || !"castle".equals(plot.ward())) {
               return Integer.MIN_VALUE;
            }

            castle = true;
         }
      }

      return castle || this.ground.kind(px, pz) != GroundPlan.STREET && !this.onWay(px, pz) ? CastleWay.pastHeight(w, px, pz) : Integer.MIN_VALUE;
   }

   /** `planLevel`, read from the border grid where it reaches (as `planned` filled it), worked out beyond. */
   private int level(int x, int z, boolean street) {
      int i = x - this.x0 + 1;
      int j = z - this.z0 + 1;
      if (i >= 0 && i < 18 && j >= 0 && j < 18) {
         int q = i * 18 + j;
         return this.pkind[q] == STREET || !street && this.pkind[q] == LOT ? this.py[q] : Integer.MIN_VALUE;
      }

      return this.planLevel(x, z, street);
   }

   /**
    * The plan's height for block (x, z) where the plan fixes it (a street, a ramp or a built lot, as `planned` reads
    * it; only a street if `street`), else MIN_VALUE.
    */
   private int planLevel(int x, int z, boolean street) {
      double px = x + 0.5;
      double pz = z + 0.5;
      if (!this.ground.covers(px, pz) || this.ground.kind(px, pz) == GroundPlan.WATER) {
         return Integer.MIN_VALUE;
      }

      if (this.ground.ramp(px, pz)) {
         CastleWay.Spot way = CastleWay.at(this.ground, px, pz);
         return way != null ? CastleWay.height(this.ground, way, px, pz) : (int)Math.round(this.ground.target(px, pz));
      }

      int pastFoot = this.pastFoot(x, z);
      if (pastFoot != Integer.MIN_VALUE) {
         return pastFoot;
      }

      for (int p : this.b.plots(Math.floorDiv(x, 16), Math.floorDiv(z, 16))) {
         if (Shapes.inside(this.plan.plots().get(p).outline(), px, pz)) {
            int terrace = this.ground.terrace(p);
            return street || terrace == Integer.MIN_VALUE ? Integer.MIN_VALUE : terrace;
         }
      }

      // (1m.76: a street's bank is laid as eased land, not street: planned reads it so.)
      return this.ground.kind(px, pz) == GroundPlan.STREET && Double.isNaN(this.ground.bank(px, pz)) ? this.streetLevel(x, z) : Integer.MIN_VALUE;
   }

   /**
    * The step material for a surface (user, 2026-10-13: "instead of cobblestone stairs use stone brick and wooden
    * slabs when doing terrain smoothing"): wood up to market towns, stone brick from towns up (a square's own paving
    * on a square).
    */
   private Material stepMaterial(Material surface) {
      // (Wood on a dirt path and in a yard: stone brick steps cut the dirt lanes into pieces, user, 2026-10-14.)
      return this.small || surface == Material.DIRT_PATH || surface == Material.GRASS || surface == Material.YARD_COARSE ? Material.STEP_WOOD
         : surface == Material.PAVING || surface == Material.YARD_PAVING ? Material.PAVING : Material.STEP;
   }

   // ------------------------------------------------------------------ walls

   /**
    * The walls (PLAN §8, after 1.0's WallBuilder): the body of stone, darker at the foot and in the battlements;
    * merlons two high on the outer face, two of every three columns, an arrow slit through every third merlon; the
    * walkway on top; stairs up the inside about every 48 blocks; a buttress against the outside every seven; towers
    * with merlons all round, hollow (floors level with the walkways beside them, a door from each walk, a ladder to
    * the top, a door at the foot); at each gate an opening with the portcullis drawn up under its arch, between two
    * towers under pointed roofs. Palisades: sharpened stakes of uneven height, a fighting platform along the inside
    * and log watchtowers.
    */
   /**
    * The wall walk's height at block x, z (its top block), or Integer.MIN_VALUE where there is none: no stone wall, a
    * tower, a palisade, or the wall's outer edge (its merlons). In the chunk from the arrays `walls` fills; beyond its
    * edge worked out from the pieces and towers the same way.
    */
   private int walk(int[] wallTop, boolean[] tower, double[] depth, int x, int z) {
      int c = this.index(x, z);
      if (c >= 0) {
         return wallTop[c] == Integer.MIN_VALUE || tower[c] || depth[c] <= 1.0 ? Integer.MIN_VALUE : wallTop[c];
      }

      double px = x + 0.5;
      double pz = z + 0.5;
      int best = Integer.MIN_VALUE;
      double deep = 0.0;
      for (WallLayout.Piece piece : this.b.walls.pieces) {
         if (piece.kind() == WallLayout.Kind.PALISADE) {
            continue;
         }

         double dx = piece.bx() - piece.ax();
         double dz = piece.bz() - piece.az();
         double len2 = dx * dx + dz * dz;
         double t = len2 == 0.0 ? 0.0 : ((px - piece.ax()) * dx + (pz - piece.az()) * dz) / len2;
         if (t < 0.0 || t > 1.0) {
            continue;
         }

         double sx = piece.ax() + dx * t;
         double sz = piece.az() + dz * t;
         if (Fast.hypot(px - sx, pz - sz) > piece.half() + 0.25 || piece.top() <= best) {
            continue;
         }

         best = piece.top();
         deep = piece.half() - ((px - sx) * piece.ox() + (pz - sz) * piece.oz());
      }

      for (WallLayout.Tower t : this.towers()) {
         if (t.kind() == WallLayout.Kind.STONE && Fast.hypot(px - t.x(), pz - t.z()) <= t.radius() && t.top() > best) {
            return Integer.MIN_VALUE;
         }
      }

      return best == Integer.MIN_VALUE || deep <= 1.0 ? Integer.MIN_VALUE : best;
   }

   /** Whether the walk at x, z is raised a block under a step of two (see walls). */
   private boolean raised(int[] wallTop, boolean[] tower, double[] depth, int x, int z) {
      int top = this.walk(wallTop, tower, depth, x, z);
      if (top == Integer.MIN_VALUE) {
         return false;
      }

      for (int[] n : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
         if (this.walk(wallTop, tower, depth, x + n[0], z + n[1]) == top + 2) {
            return true;
         }
      }

      return false;
   }

   private void walls() {
      int[] wallTop = new int[256];
      int[] along = new int[256];
      double[] depth = new double[256];
      double[] span = new double[256];
      // The way out of the wall at each of its blocks (for the weathering on the outermost wall's face).
      double[] wox = new double[256];
      double[] woz = new double[256];
      boolean[] palisade = new boolean[256];
      boolean[] tower = new boolean[256];
      int[] timber = new int[256];
      // The wall piece at each of its blocks (a castle's wall takes arrow slits in its outer face, 1a.49).
      WallLayout.Piece[] pieceAt = new WallLayout.Piece[256];
      java.util.Arrays.fill(wallTop, Integer.MIN_VALUE);
      for (WallLayout.Piece piece : this.b.walls.pieces) {
         double r = piece.half() + 2.0;
         if (Math.max(piece.ax(), piece.bx()) < this.x0 - r || Math.min(piece.ax(), piece.bx()) > this.x0 + 16 + r
            || Math.max(piece.az(), piece.bz()) < this.z0 - r || Math.min(piece.az(), piece.bz()) > this.z0 + 16 + r) {
            continue;
         }

         // (A palisade a little wider than a line of single blocks: user, 2026-10-14, "village walls are generating with
         // holes" where its pieces meet at an angle.)
         // (A heavy palisade's three rows: its half-width + 0.45, the 0.95 of a single row.)
         double reach = piece.kind() == WallLayout.Kind.PALISADE ? piece.half() + 0.45 : piece.half() + 0.25;
         double dx = piece.bx() - piece.ax();
         double dz = piece.bz() - piece.az();
         double len2 = dx * dx + dz * dz;
         for (int lx = 0; lx < 16; lx++) {
            for (int lz = 0; lz < 16; lz++) {
               double px = this.x0 + lx + 0.5;
               double pz = this.z0 + lz + 0.5;
               double t = len2 == 0.0 ? 0.0 : ((px - piece.ax()) * dx + (pz - piece.az()) * dz) / len2;
               if (t < 0.0 || t > 1.0) {
                  continue;
               }

               double sx = piece.ax() + dx * t;
               double sz = piece.az() + dz * t;
               if (Fast.hypot(px - sx, pz - sz) > reach) {
                  continue;
               }

               int c = lx * 16 + lz;
               if (piece.top() > wallTop[c]) {
                  wallTop[c] = piece.top();
                  double side = (px - sx) * piece.ox() + (pz - sz) * piece.oz();
                  depth[c] = piece.half() - side;
                  span[c] = 2.0 * piece.half();
                  wox[c] = piece.ox();
                  woz[c] = piece.oz();
                  along[c] = (int)Math.floor(piece.along() + t * Math.sqrt(len2));
                  palisade[c] = piece.kind() == WallLayout.Kind.PALISADE;
                  timber[c] = piece.timber();
                  pieceAt[c] = piece;
               }
            }
         }
      }

      // Hollow towers (user, 2026-10-13, after Conwy's town walls and 1.0's towers): 1 inside, 2 the ladder; the
      // floors' heights; the ladder's facing; the door at the foot.
      int[] room = new int[256];
      int[][] levels = new int[256][];
      int[] ladderFacing = new int[256];
      // A hollow tower's ground floor, one height inside (user, 2026-10-14: "the ground floor of a wall and gate tower
      // should be flat"): the planned ground under its middle.
      int[] towerFloor = new int[256];
      java.util.Arrays.fill(towerFloor, Integer.MIN_VALUE);
      boolean[] foot = new boolean[256];
      Hollow[] hollow = new Hollow[256];
      for (WallLayout.Tower t : this.towers()) {
         double r = t.radius();
         if (t.kind() != WallLayout.Kind.STONE || t.x() + r + 1 < this.x0 || t.x() - r - 1 > this.x0 + 16 || t.z() + r + 1 < this.z0
            || t.z() - r - 1 > this.z0 + 16) {
            continue; // (a palisade's watchtower stands over its stakes: see watchtowers)
         }

         Hollow h = this.hollow(t);

         for (int lx = 0; lx < 16; lx++) {
            for (int lz = 0; lz < 16; lz++) {
               double px = this.x0 + lx + 0.5;
               double pz = this.z0 + lz + 0.5;
               double d = Fast.hypot(px - t.x(), pz - t.z());
               int c = lx * 16 + lz;
               if (d <= r && t.top() > wallTop[c]) {
                  wallTop[c] = t.top();
                  depth[c] = r - d;
                  int sector = (int)Math.floor((Math.atan2(pz - t.z(), px - t.x()) + Math.PI) / (2.0 * Math.PI) * 24.0);
                  along[c] = sector * 3 / 2;
                  palisade[c] = false;
                  tower[c] = true;
                  timber[c] = 0;
                  pieceAt[c] = null;
                  int x = this.x0 + lx;
                  int z = this.z0 + lz;
                  boolean in = h != null && inside(t, x, z);
                  room[c] = !in ? 0 : x == h.ladderX() && z == h.ladderZ() ? 2 : 1;
                  towerFloor[c] = in && this.ground.covers(t.x(), t.z()) ? (int)Math.round(this.ground.target(t.x(), t.z())) : Integer.MIN_VALUE;
                  levels[c] = h == null ? null : h.levels();
                  ladderFacing[c] = h == null ? -1 : h.facing();
                  foot[c] = h != null && !in && x == h.doorX() && z == h.doorZ();
                  hollow[c] = h;
               }
            }
         }
      }

      // (The wall's columns left open over the water: no wall there for what is laid against it afterwards; 1g.25.)
      boolean[] dropped = new boolean[256];
      for (int lx = 0; lx < 16; lx++) {
         for (int lz = 0; lz < 16; lz++) {
            int c = lx * 16 + lz;
            int x = this.x0 + lx;
            int z = this.z0 + lz;
            if (wallTop[c] == Integer.MIN_VALUE) {
               continue;
            }

            // A gate's passage stands on the gate's own floor (user, 2026-10-14: "dock gates are stil broken": by the
            // water the ground falls away under a water gate, and its door and leaf stepped down with it, below the
            // ground on both sides).
            int gateFloor = this.gateFloor(x + 0.5, z + 0.5);
            // (A stub of wall left between the river and the river, or a tower left out on it, is left out too: STUB_RUN.)
            if (!tower[c] && pieceAt[c] != null && gateFloor == Integer.MIN_VALUE && this.stub(pieceAt[c], x, z)) {
               dropped[c] = true;
               continue;
            }

            boolean pier = false;
            if (this.wet(c, x, z)) {
               // A wall's foot at the water's edge stands on filled ground where the water is shallow (a shore wall
               // stays whole); deeper water is left alone. Over a river two or more deep the wall is open: the river
               // runs on through it (user, 2026-10-14: "broken towers on walls connecting across to the other side of
               // ftf rivers"; the planner does not see Free TerraForged's rivers, and the wall was built across them).
               // A tower standing in the water stands whole, on a pier from the bed (a river is never filled; it was
               // left floating over the water, and its eaves cut).
               int floor = gateFloor != Integer.MIN_VALUE ? gateFloor : this.kind[c] == STREET || this.kind[c] == LOT ? this.y[c] : this.planHeight(x, z);
               // (Over a river at any depth since 2026-10-14 16:00: "there shouldnt be walls over a river in the first
               // place, cos i want the river to be completely navigable for the player and also for the ai".)
               boolean river = this.real.river(x, z);
               // (A tower's columns over a river too, since 1k.21 kept a span's bank towers: cut flat at the water.)
               if (river || !tower[c] && floor - this.real.ground(x, z) > WALL_FILL_DEPTH || floor - this.real.ground(x, z) > FILL_DEPTH) {
                  // (Over a gate's opening too: the gallery runs at the walk's height, over any passage. Not over a river:
                  // the user, 2026-10-15, "walls shouldnt make or turn into bridges"; there the wall simply stops, BR-12.)
                  if (!tower[c] && !river) {
                     this.gallery(c, x, z, wallTop[c], depth[c], span[c], along[c], wox[c], woz[c]);
                  }

                  dropped[c] = true;
                  continue;
               }

               pier = river && tower[c];
               this.filled[c] = true;
            }

            // The wall stands on the ground plan; its ground is cobbled (a gate's floor is the street).
            int floor = this.kind[c] == STREET || this.kind[c] == LOT ? this.y[c] : this.planHeight(x, z);
            if (room[c] > 0 && towerFloor[c] != Integer.MIN_VALUE && this.gateOpening(x + 0.5, z + 0.5) == 0) {
               floor = towerFloor[c];
            }

            if (gateFloor != Integer.MIN_VALUE) {
               floor = gateFloor;
            }

            this.blocks.removeIf(bl -> bl.x() == x && bl.z() == z);
            for (int k = this.real.ground(x, z) + 1; pier && k <= floor; k++) {
               this.blocks.add(new ChunkWork.Block(x, k, z, Material.BRIDGE));
            }

            this.kind[c] = WALL;
            this.y[c] = floor;
            this.top[c] = Material.COBBLE;
            int top = wallTop[c];
            // (Within a spiked gatehouse's box the opening is its passage's width only: the gate's, wider, left a hole
            // beside each of its towers; the stakes stand on up to them.)
            GateHouses.House gh = this.gatehouse(x + 0.5, z + 0.5, 0.0);
            int open = gh != null && !gh.passage(x, z) ? 0 : this.gateOpening(x + 0.5, z + 0.5);
            // Logs round a gate square to the world (user, 2026-10-13: "more wood blocks around the gate"): a post each
            // side up to the beam, the beam over the opening.
            // (Not where a spiked gatehouse stands on the gate: GateHouses.)
            int[] frame = this.gatehouse(x + 0.5, z + 0.5, 0.0) != null ? null : this.frame(x, z, floor);
            if (palisade[c]) {
               Material frameLog = this.pillager ? Material.PILLAGER_STAKE : Material.GATE_FRAME;
               if (open > 0) {
                  if (this.gateLeaf(x, z, floor, open) && frame != null) {
                     this.blocks.add(new ChunkWork.Block(x, frame[0], z, frameLog));
                  }

                  continue;
               }

               if (frame != null && frame[1] == 1) {
                  for (int k = floor + 1; k <= frame[0]; k++) {
                     this.blocks.add(new ChunkWork.Block(x, k, z, frameLog));
                  }

                  continue;
               }

               // Sharpened stakes of uneven height, every other one a tall point (1.0's palisade).
               if (!this.pillager) {
                  int spike = Math.floorMod(x + z, 2) == 0 ? 1 + hash(x, 0, z) % 2 : 0;
                  for (int k = floor + 1; k <= top + spike; k++) {
                     this.blocks.add(new ChunkWork.Block(x, k, z, Material.PALISADE));
                  }

                  continue;
               }

               this.pillagerStake(x, z, floor, top, along[c], wox[c], woz[c], span[c] / 2.0 - depth[c], span[c] / 2.0, palisade);
               continue;
            }

            if (room[c] > 0 && open == 0) {
               // Inside a hollow tower (not where a gateway runs through it: there the tower stands over the opening): a floor level with each walkway beside it and one at the top (its battlements),
               // a ladder from the ground up through them.
               for (int k = floor + 1; k <= top; k++) {
                  if (room[c] == 2 && k < top) {
                     this.blocks.add(new ChunkWork.Block(x, k, z, Material.LADDER, Material.Shape.FULL, ladderFacing[c]));
                  } else if (room[c] == 1 && (k == top || contains(levels[c], k))) {
                     this.blocks.add(new ChunkWork.Block(x, k, z, Material.WALKWAY));
                  }
               }

               continue;
            }

            boolean outer = depth[c] <= 1.0;
            // Stone below, timber above on a stone-and-timber wall (posts every four blocks along it).
            int wood = timber[c] > 0 && !tower[c] ? floor + timber[c] : Integer.MAX_VALUE;
            boolean post = Math.floorMod(along[c], 4) == 0;
            boolean outermost = this.outermost(x, z, wox[c], woz[c]);
            // An arrow slit in a castle wall's outer face (1a.49, the user: "outer wall of the castle walls should get
            // rims, buttresses, arrow slits"): midway between its buttresses (every seven blocks).
            boolean slit = outer && !tower[c] && open == 0 && frame == null && pieceAt[c] != null && this.castleSide(pieceAt[c]) != 0
               && Math.floorMod(along[c], 7) == 3 && top - floor >= 7 && !this.gatehouse(x, z);
            for (int k = floor + 1 + open; k < top; k++) {
               // (The slit: a recess a block deep in the outer row only, a block and a half high over a stone slab for its
               // sill, four and three under the walk: nothing fits in it, and the wall behind stays whole.)
               if (slit && (k == top - 4 || k == top - 3)) {
                  if (k == top - 4) {
                     this.blocks.add(new ChunkWork.Block(x, k, z, Material.WALL_DARK, Material.Shape.SLAB, 0));
                  }

                  continue;
               }

               // A hollow tower's shell is whole but for its doors (user, 2026-10-13: "the tower cylinder shape is broken
               // at the wall platform level, so add the outer blocks back, but maybe add a door connecting wall platform
               // through the wall tower platform onto the next wall platform"): one where each walk comes in, one at the foot.
               int[] door = !tower[c] || hollow[c] == null ? null : foot[c] && k <= floor + 2 ? new int[]{k - floor, hollow[c].doorFacing()} : hollow[c].door(x, z, k);
               if (door != null) {
                  if (door[0] != 3) {
                     this.blocks.add(new ChunkWork.Block(x, k, z, door[0] == 1 ? Material.DOOR_LOWER : Material.DOOR_UPPER, Material.Shape.FULL, door[1]));
                  }

                  continue;
               }

               // An arrow slit in a hollow tower's shell, at eye height above each floor, four round the tower.
               if (tower[c] && hollow[c] != null && Math.floorMod(along[c], 9) == 0 && contains(levels[c], k - 2) && !hollow[c].byDoor(x, z)) {
                  continue;
               }

               int rel = k - floor;
               boolean dark = rel <= 1 || rel == 2 && hash(x, k, z) % 2 == 0;
               // (In hot lands the towers were the trim's stone bricks, the wall between them sandstone: the user's 0t.24; since
               // 1m.66 a hot town's towers and gatehouse red brick, WALL_TOWER.)
               boolean brick = this.hotTowers() && (tower[c] || this.gatehouse(x, z));
               Material m = k >= wood ? post ? Material.TIMBER_POST : Material.TIMBER
                  : brick ? Material.WALL_TOWER
                  : dark || this.gatehouse(x, z) || tower[c] && this.b.style.climate() == Style.Climate.HOT ? Material.WALL_DARK : Material.WALL;
               // The outermost wall weathered: mossy stone here and there (user, 2026-10-14).
               if (m == Material.WALL && outermost && hash(x, k, z) < 22) {
                  m = Material.WALL_MOSSY;
               }
               if (frame != null && (frame[1] == 1 ? k <= frame[0] : k == frame[0])) {
                  m = Material.GATE_FRAME;
               }

               this.blocks.add(new ChunkWork.Block(x, k, z, m));
            }

            if (open > 0 && !tower[c]) {
               // The gate, shut, in the middle of the wall; the portcullis, drawn up under the arch on the outer face, and
               // in a gatehouse a second on the inner face and murder holes (iron grates) in the passage's roof between
               // (user, 2026-10-14, the drawn design: "a portcullis at each end, murder holes").
               boolean leafHere = this.gateLeaf(x, z, floor, open);
               boolean house = this.gatehouse(x, z);
               boolean inner = depth[c] >= span[c] - 1.0;
               // (A water gate's grate is of wood: user, 2026-10-14, "remove the iron bars and replace it with wood, for
               // the dock gates".)
               Material grate = this.waterGate(x, z) ? Material.TIMBER_RAIL : Material.PORTCULLIS;
               // (Not over a frame's log: the frame stays whole.)
               int gy = floor + open;
               boolean framed = this.blocks.stream().anyMatch(bl -> bl.x() == x && bl.z() == z && bl.y() == gy && bl.material() == Material.GATE_FRAME);
               boolean framedAbove = this.blocks.stream().anyMatch(bl -> bl.x() == x && bl.z() == z && bl.y() == gy + 1 && bl.material() == Material.GATE_FRAME);
               if (!leafHere && !framed && (outer || inner && house)) {
                  this.blocks.add(new ChunkWork.Block(x, floor + open, z, grate));
               } else if (!leafHere && !framedAbove && house && Math.floorMod(x + z, 2) == 0 && floor + open + 1 < top) {
                  this.blocks.add(new ChunkWork.Block(x, floor + open + 1, z, Material.PORTCULLIS));
               }
            }

            boolean wooden = top >= wood;
            Material trim = this.hotTowers() && (tower[c] || this.gatehouse(x, z)) ? Material.WALL_TOWER : Material.WALL_DARK;
            this.blocks.add(new ChunkWork.Block(x, top, z, wooden ? Material.TIMBER : outer ? trim : Material.WALKWAY));
            if (outer && !tower[c] && !palisade[c] && open == 0) {
               this.weather(x, z, floor, top, wox[c], woz[c]);
            }
            // Where the walk meets a piece a block or two higher (the wall steps up a slope), stairs on the walk join
            // them (user, 2026-10-14: the walk "steps up whole blocks beside a tower", with no stairs; the neighbours are
            // read across the chunk's edge too, where steps were missed; over a gate's passage too, where a gatehouse's
            // walk meets the wall beside it). Below a step of two the walk is raised a block with a stair on it (`raised`),
            // and the walk round that block takes it as a step of one: half steps all the way, whichever way the wall runs.
            if (!outer && !wooden && !tower[c]) {
               int[][] ways = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
               int up = -1;
               for (int n = 0; n < 4 && up < 0; n++) {
                  up = this.walk(wallTop, tower, depth, x + ways[n][0], z + ways[n][1]) == top + 2 ? n : -1;
               }

               // (A step of three or more: a ladder up the higher piece's end, from the walk to its top; the 39th list's
               // 1k.25, the user's screenshot of 2026-11-14: "when wall segments go more than 2 blocks higher than the
               // surrounding wall segments, add a ladders there".)
               int climb = -1;
               int to = top + 2;
               for (int n = 0; n < 4; n++) {
                  int w = this.walk(wallTop, tower, depth, x + ways[n][0], z + ways[n][1]);
                  if (w != Integer.MIN_VALUE && w > to) {
                     climb = n;
                     to = w;
                  }
               }

               if (climb >= 0) {
                  for (int k = top + 1; k <= to; k++) {
                     this.blocks.add(new ChunkWork.Block(x, k, z, Material.LADDER, Material.Shape.FULL, facing(-ways[climb][0], -ways[climb][1])));
                  }
               } else if (up >= 0) {
                  this.blocks.add(new ChunkWork.Block(x, top + 1, z, Material.WALL));
                  this.blocks.add(new ChunkWork.Block(x, top + 2, z, Material.WALL, Material.Shape.STAIRS, facing(ways[up][0], ways[up][1])));
               } else {
                  for (int[] n : ways) {
                     int ahead = this.walk(wallTop, tower, depth, x + n[0], z + n[1]);
                     if (ahead == top + 1 || ahead == top && this.raised(wallTop, tower, depth, x + n[0], z + n[1])) {
                        this.blocks.add(new ChunkWork.Block(x, top + 1, z, Material.WALL, Material.Shape.STAIRS, facing(n[0], n[1])));
                        break;
                     }
                  }
               }
            }
            // (A hollow tower's battlements stand a block further out, on its machicolations; a castle wall's gallery or
            // corbelled parapet (0z.25) and a bartizan open the wall's outer row to the walk.)
            int face = !tower[c] && !palisade[c] && !wooden ? this.hoarding(x, z) : 0;
            boolean hoard = outer && (face == 1 || !tower[c] && !palisade[c] && !wooden && this.bartizan(x, z) != null);
            if ((face == 1 || face == 5) && this.castleSide(this.hoardPiece) == GALLERY) {
               // The gallery's lean-to roof (0z.25) reaches back over the walk: a stair on its outer row, a slab on the row
               // inside it.
               WallLayout.Piece hp = this.hoardPiece;
               this.blocks.add(face == 1 ? new ChunkWork.Block(x, hp.top() + 6, z, Material.BEAM, Material.Shape.STAIRS, facing(-hp.ox(), -hp.oz()))
                  : new ChunkWork.Block(x, hp.top() + 7, z, Material.BEAM, Material.Shape.SLAB, 0));
            }

            boolean merlon = !hoard && outer && (tower[c] ? hollow[c] == null && along[c] % 2 == 0 : Math.floorMod(along[c], 3) != 1);
            // A torch on top of the battlements about every TORCH_EVERY blocks along a wall and its towers (the user's 0t.11).
            boolean torch = Math.floorMod(along[c], TORCH_EVERY) == 0;
            if (wooden && outer) {
               // A timber parapet: a fence along the outer edge.
               this.blocks.add(new ChunkWork.Block(x, top + 1, z, Material.TIMBER_RAIL));
               if (torch) {
                  this.blocks.add(new ChunkWork.Block(x, top + 2, z, Material.TORCH));
               }
            } else if (merlon) {
               this.blocks.add(new ChunkWork.Block(x, top + 1, z, trim));
               boolean high = tower[c] || Math.floorMod(along[c], 9) != 3;
               if (high) {
                  this.blocks.add(new ChunkWork.Block(x, top + 2, z, trim));
               }

               if (torch) {
                  this.blocks.add(new ChunkWork.Block(x, top + (high ? 3 : 2), z, Material.TORCH));
               }
            }

            // Where the wall stops at a river's bank (BR-12; the user, 2026-10-15, "walls shouldnt make or turn into
            // bridges"): its last blocks raised into a turret, battlemented, on each bank.
            if (!tower[c] && !wooden && open == 0 && this.riverEnd(x, z, wox[c], woz[c])) {
               this.blocks.removeIf(bl -> bl.x() == x && bl.z() == z && bl.y() > top && bl.y() <= top + RIVER_TURRET + 2);
               for (int k = top + 1; k <= top + RIVER_TURRET; k++) {
                  this.blocks.add(new ChunkWork.Block(x, k, z, Material.WALL_DARK));
               }

               if (outer || Math.floorMod(along[c], 2) == 0) {
                  this.blocks.add(new ChunkWork.Block(x, top + RIVER_TURRET + 1, z, Material.WALL_DARK));
               }
            }
         }
      }

      // (The string course under the battlements and the rest laid against the wall afterwards see no wall where it was
      // left open over the water: they hung over the river, the 35th list's 1g.25, "floating blocks near wall near water",
      // and 1g.30, a wall "trying to turn into bridge but failing to connect to the other side".)
      for (int c = 0; c < 256; c++) {
         if (dropped[c]) {
            wallTop[c] = Integer.MIN_VALUE;
         }
      }

      this.jambs(wallTop);
      this.doorTorches();
      this.doorSteps();
      this.towerSupplies();
      this.towerRooms();
      this.palisadeWalk(wallTop);
      this.watchtowers(wallTop);
      this.machicolations(wallTop);
      this.hoardings();
      this.bartizans();
      // (No balconies on the towers: the user, LIST-31 1c.6, "no balconies on settlement walls"; WB-5 and 0w.15 withdrawn.)
      this.roofs();
      this.banners();
      this.flights(wallTop);
      this.spans();
      this.buttresses(wallTop);
      this.ledges(wallTop);
      this.courses(wallTop);
   }

   /** The planned ground height at a column off the lots and streets (the ground plan, or the land itself). */
   private int planHeight(int x, int z) {
      return (int)Math.round(this.ground.covers(x + 0.5, z + 0.5) ? this.ground.target(x + 0.5, z + 0.5) : this.real.ground(x, z));
   }

   /**
    * A hollow tower's inside: the heights of the walkways beside it (a floor at each), its ladder (the inside cell
    * nearest the town whose town-side neighbour is the shell, facing out), the door at its foot (on the shell beside
    * the ladder's back) and a door from each walk beside it (through the shell, onto the floor at the walk's height).
    * Worked out from the plan alone, so every chunk of the tower agrees. Null for small towers.
    */
   private Hollow hollow(WallLayout.Tower t) {
      if (t.radius() < 2.5 || t.kind() != WallLayout.Kind.STONE) {
         return null;
      }

      List<Integer> walks = new ArrayList<>();
      List<Integer> tops = new ArrayList<>();
      List<WallLayout.Piece> beside = new ArrayList<>();
      double best = Double.MAX_VALUE;
      double ox = 0.0;
      double oz = 1.0;
      for (WallLayout.Piece p : this.b.walls.pieces) {
         if (p.kind() != WallLayout.Kind.STONE) {
            continue;
         }

         double d = segment(t.x(), t.z(), p.ax(), p.az(), p.bx(), p.bz());
         if (d <= t.radius() + p.half() + 0.5 && p.top() < t.top() - 1) {
            beside.add(p);
            tops.add(p.top());
         }

         if (d < best) {
            best = d;
            ox = p.ox();
            oz = p.oz();
         }
      }

      // (A span over a river ending at this tower, 0w.61: its walk a door and a floor like a wall's, at its end's height.)
      for (WallLayout.Span s : this.b.walls.spans) {
         for (int end = 0; end < 2; end++) {
            double ex = end == 0 ? s.ax() : s.bx();
            double ez = end == 0 ? s.az() : s.bz();
            double len = Math.max(1e-9, Fast.hypot(s.bx() - s.ax(), s.bz() - s.az()));
            if (Fast.hypot(ex - t.x(), ez - t.z()) > 1.0) {
               continue;
            }

            double ux = (end == 0 ? 1 : -1) * (s.bx() - s.ax()) / len;
            double uz = (end == 0 ? 1 : -1) * (s.bz() - s.az()) / len;
            double reach = t.radius() + 3.0;
            WallLayout.Piece p = new WallLayout.Piece(ex, ez, ex + ux * reach, ez + uz * reach, s.half(), end == 0 ? s.walkA() : s.walkB(), s.ox(), s.oz(), 0.0,
               WallLayout.Kind.STONE);
            if (p.top() < t.top() - 1) {
               beside.add(p);
               tops.add(p.top());
            }
         }
      }

      // One floor for walks within two blocks of each other (user, 2026-10-14: "wall platforms generating just 1 block
      // above the nearest platform leading to inaccessible doors": a floor a block over another filled the lower walk's
      // doorway): the walks taken from the lowest up, each floor the lowest of a run of walks at most two over it (they
      // were merged one into the next, and a walk three or four over the floor it ended on was out of reach: the user's
      // screenshot of 15:12); the higher walks step down onto it, and `doorSteps` leads up to their doors.
      java.util.Collections.sort(tops);
      for (int top : tops) {
         if (walks.isEmpty() || top - walks.get(walks.size() - 1) > 2) {
            walks.add(top);
         }
      }

      // The town side (user, 2026-10-14: "wall gates have doors on the foot of it on the outside of the wall": by a
      // gate the nearest wall can be a barbican's, facing across): of the nearest wall's way in, its reverse and the
      // two across it, the first whose ground beyond the tower lies inside the town's outer wall, else inside any wall
      // or a barbican's court, clear of the walls. The ladder and the door at the foot are on that side.
      double[][] ways = {{ox, oz}, {-ox, -oz}, {-oz, ox}, {oz, -ox}};
      int rank = 4;
      for (double[] wv : ways) {
         // (Two looks out, 1.5 and 3.5 past the shell: by a capital's gatehouse, 8 deep since its walls are 6 thick, the
         // first fell in the wall on the town side.)
         int r = 4;
         for (double out : new double[]{1.5, 3.5}) {
            double qx = t.x() - wv[0] * (t.radius() + out);
            double qz = t.z() - wv[1] * (t.radius() + out);
            r = Math.min(r, this.walled(qx, qz) ? 3 : this.outerWall != null && Shapes.inside(this.outerWall, qx, qz) ? 0 : this.enclosed(qx, qz) ? 1 : 2);
         }

         if (r < rank) {
            rank = r;
            ox = wv[0];
            oz = wv[1];
         }
      }

      int facing = facing(ox, oz);
      int sx = facing == 1 ? 1 : facing == 3 ? -1 : 0;
      int sz = facing == 2 ? 1 : facing == 0 ? -1 : 0;
      int[] ladder = ladder(t, ox, oz, sx, sz);
      if (ladder != null) {
         int lx = ladder[0];
         int lz = ladder[1];
         // The door at the foot (user, 2026-10-14: "wall gates have doors on the foot of it on the outside of the
         // wall"): a block of the shell straight between the floor inside and open ground in the town (or a
         // barbican's court) outside, clear of the walls and of other towers, the nearest the ladder (but its back);
         // a tower standing out from its wall, its foot all outside, has none (the walks lead into it).
         int doorX = Integer.MIN_VALUE;
         int doorZ = Integer.MIN_VALUE;
         int doorFacing = facing;
         double near = Double.MAX_VALUE;
         int rr = (int)Math.ceil(t.radius()) + 1;
         int[][] dirs = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
         for (int qx = (int)Math.floor(t.x()) - rr; qx <= (int)Math.floor(t.x()) + rr; qx++) {
            for (int qz = (int)Math.floor(t.z()) - rr; qz <= (int)Math.floor(t.z()) + rr; qz++) {
               if (!within(t, qx, qz) || inside(t, qx, qz) || qx == lx - sx && qz == lz - sz) {
                  continue;
               }

               for (int f = 0; f < 4; f++) {
                  int ex = dirs[f][0];
                  int ez = dirs[f][1];
                  double gx = qx + ex + 0.5;
                  double gz = qz + ez + 0.5;
                  // (A door onto a street or an open lot first, so its path joins the streets (DoorPaths, the user's answer
                  // of 2026-10-17); one into a house's yard only where there is no other.)
                  int o2 = this.owner(qx + 2 * ex, qz + 2 * ez);
                  int o3 = this.owner(qx + 3 * ex, qz + 3 * ez);
                  boolean onto = o2 == -1 || o3 == -1 || o2 >= 0 && DoorPaths.open(this.b, o2) || o3 >= 0 && DoorPaths.open(this.b, o3);
                  double d = Fast.hypot(qx - lx, qz - lz) + (onto ? 0.0 : YARD_DOOR);
                  if (d < near && !within(t, qx + ex, qz + ez) && inside(t, qx - ex, qz - ez) && !this.walled(gx, gz, t) && this.enclosed(gx, gz)) {
                     near = d;
                     doorX = qx;
                     doorZ = qz;
                     doorFacing = (f + 2) % 4;
                  }
               }
            }
         }

         // No door at the foot of a tower by a dock (user, 2026-10-14: "there's just too many doors at the foot of the
         // walls near a shore"): the water gate's own door is the way through.
         for (WallLayout.Dock d : this.b.walls.docks) {
            if (Fast.hypot(d.x() - t.x(), d.z() - t.z()) < 24.0) {
               doorX = Integer.MIN_VALUE;
               doorZ = Integer.MIN_VALUE;
            }
         }

         int[] levels = walks.stream().mapToInt(Integer::intValue).sorted().toArray();
         List<int[]> doors = new ArrayList<>(this.walkDoors(t, beside, lx, lz));
         return new Hollow(levels, lx, lz, facing, doorX, doorZ, doorFacing, doors);
      }

      return null;
   }

   /**
    * A hollow tower's ladder block, {x, z}: inside, against the shell the way the facing points back (sx, sz), on the line
    * from the tower's middle away from the town side (ox, oz); null where there is no room inside. The line is sampled
    * from the shell in; a slanted one can step from a block just inside straight past it, so where no sample is against
    * the shell, the first block inside steps on (the user's pick of 2026-11-25, "Fix the ladder search": 60 of 1027 big
    * stone towers of the test towns were built solid; towers the samples suit keep their ladder).
    */
   private static int[] ladder(WallLayout.Tower t, double ox, double oz, int sx, int sz) {
      for (double s = t.radius(); s >= 0.0; s -= 0.5) {
         int lx = (int)Math.floor(t.x() - ox * s);
         int lz = (int)Math.floor(t.z() - oz * s);
         if (inside(t, lx, lz) && !inside(t, lx - sx, lz - sz) && within(t, lx - sx, lz - sz)) {
            return new int[]{lx, lz};
         }
      }

      for (double s = t.radius(); s >= 0.0; s -= 0.5) {
         int lx = (int)Math.floor(t.x() - ox * s);
         int lz = (int)Math.floor(t.z() - oz * s);
         if (!inside(t, lx, lz)) {
            continue;
         }

         while (inside(t, lx - sx, lz - sz)) {
            lx -= sx;
            lz -= sz;
         }

         return within(t, lx - sx, lz - sz) ? new int[]{lx, lz} : null;
      }

      return null;
   }

   /**
    * The doors from the walks into a tower, one for each stretch of wall beside it (one each side where the same
    * stretch runs on through the tower, as at a gatehouse): {x, z, the walk's height, the way out (facing), 1 for the
    * door itself or 0 for a second block of shell opened behind it}. A door stands in the shell between a block of the
    * tower's floor and a block of the walk, straight through along x or z; where the round shell is two blocks through
    * that way, the outer one is opened too.
    */
   private List<int[]> walkDoors(WallLayout.Tower t, List<WallLayout.Piece> beside, int ladderX, int ladderZ) {
      int[][] dirs = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
      List<int[]> doors = new ArrayList<>();
      int r = (int)Math.ceil(t.radius()) + 1;
      for (WallLayout.Piece p : beside) {
         double pl = Math.max(1e-9, Fast.hypot(p.bx() - p.ax(), p.bz() - p.az()));
         double ux = (p.bx() - p.ax()) / pl;
         double uz = (p.bz() - p.az()) / pl;
         for (int way : new int[]{1, -1}) {
         int[] found = null;
         double foundScore = -Double.MAX_VALUE;
         for (int x = (int)Math.floor(t.x()) - r; x <= (int)Math.floor(t.x()) + r; x++) {
            for (int z = (int)Math.floor(t.z()) - r; z <= (int)Math.floor(t.z()) + r; z++) {
               if (!inside(t, x, z) || x == ladderX && z == ladderZ) {
                  continue;
               }

               for (int f = 0; f < 4; f++) {
                  for (int deep = 1; deep <= 2; deep++) {
                     boolean shell = true;
                     for (int m = 1; m <= deep; m++) {
                        shell &= within(t, x + dirs[f][0] * m, z + dirs[f][1] * m) && !inside(t, x + dirs[f][0] * m, z + dirs[f][1] * m);
                     }

                     int wx = x + dirs[f][0] * (deep + 1);
                     int wz = z + dirs[f][1] * (deep + 1);
                     if (!shell || within(t, wx, wz) || !this.onWalk(p, wx, wz)) {
                        continue;
                     }

                     // Straight out from the tower's middle, through as little shell as can be, onto the walk's middle.
                     double vx = wx + 0.5 - t.x();
                     double vz = wz + 0.5 - t.z();
                     double len = Math.max(1e-9, Fast.hypot(vx, vz));
                     if (way * (vx * ux + vz * uz) / len < 0.2) {
                        continue; // the walk on the tower's other side
                     }

                     double score = 4.0 * (dirs[f][0] * vx + dirs[f][1] * vz) / len - deep - 0.5 * Math.abs(side(p, wx, wz) + 0.5);
                     if (score > foundScore + 1e-9) {
                        foundScore = score;
                        found = new int[]{x, z, f, deep};
                     }
                  }
               }
            }
         }

         // (One door to a walk: a second piece coming in beside it, as a gatehouse's own piece does, adds none:
         // user, 2026-10-14, "2 doors are generating on some wall towers".)
         boolean twin = false;
         for (int[] d : doors) {
            twin |= found != null && d[4] == 1 && Math.abs(d[2] - p.top()) <= 2
               && Math.max(Math.abs(d[0] - found[0] - dirs[found[2]][0]), Math.abs(d[1] - found[1] - dirs[found[2]][1])) <= 2;
         }

         if (found != null && !twin) {
            int f = found[2];
            doors.add(new int[]{found[0] + dirs[f][0], found[1] + dirs[f][1], p.top(), f, 1});
            if (found[3] == 2) {
               doors.add(new int[]{found[0] + dirs[f][0] * 2, found[1] + dirs[f][1] * 2, p.top(), f, 0});
            }
         }
         }
      }

      return doors;
   }

   /** How far a block's middle lies to the outer side of a piece's middle line. */
   private static double side(WallLayout.Piece p, int x, int z) {
      double dx = p.bx() - p.ax();
      double dz = p.bz() - p.az();
      double len2 = dx * dx + dz * dz;
      double t = len2 == 0.0 ? 0.0 : ((x + 0.5 - p.ax()) * dx + (z + 0.5 - p.az()) * dz) / len2;
      return (x + 0.5 - p.ax() - dx * t) * p.ox() + (z + 0.5 - p.az() - dz * t) * p.oz();
   }

   /** Whether a piece's block stands at (x, z): as the walls are laid out. */
   private static boolean covers(WallLayout.Piece p, int x, int z) {
      double dx = p.bx() - p.ax();
      double dz = p.bz() - p.az();
      double len2 = dx * dx + dz * dz;
      double t = len2 == 0.0 ? 0.0 : ((x + 0.5 - p.ax()) * dx + (z + 0.5 - p.az()) * dz) / len2;
      return t >= 0.0 && t <= 1.0 && Fast.hypot(x + 0.5 - p.ax() - dx * t, z + 0.5 - p.az() - dz * t) <= p.half() + 0.25;
   }

   /** Whether (x, z) is a block of a piece's walk (not its parapet), with no higher wall or tower standing over it. */
   private boolean onWalk(WallLayout.Piece p, int x, int z) {
      if (!covers(p, x, z) || p.half() - side(p, x, z) <= 1.0) {
         return false;
      }

      for (WallLayout.Piece o : this.b.walls.pieces) {
         if (o != p && o.top() > p.top() && covers(o, x, z)) {
            return false;
         }
      }

      for (WallLayout.Tower o : this.towers()) {
         if (Fast.hypot(x + 0.5 - o.x(), z + 0.5 - o.z()) <= o.radius()) {
            return false;
         }
      }

      return true;
   }

   private record Hollow(int[] levels, int ladderX, int ladderZ, int facing, int doorX, int doorZ, int doorFacing, List<int[]> doors) {
      /**
       * What a door from a walk makes of the shell's block at (x, y, z): {1 the door's lower half, 2 its upper half or
       * 3 open air, the door's facing}, or null where the shell is whole.
       */
      /** Whether (x, z) is a door's block or right beside one (no arrow slit there: it would open the door's side). */
      boolean byDoor(int x, int z) {
         for (int[] d : this.doors) {
            if (Math.abs(d[0] - x) + Math.abs(d[1] - z) <= 1) {
               return true;
            }
         }

         return this.doorX != Integer.MIN_VALUE && Math.abs(this.doorX - x) + Math.abs(this.doorZ - z) <= 1;
      }

      int[] door(int x, int z, int y) {
         for (int[] d : this.doors) {
            if (d[0] == x && d[1] == z && (y == d[2] + 1 || y == d[2] + 2)) {
               return new int[]{d[4] >= 1 ? y - d[2] : 3, d[3]};
            }
         }

         return null;
      }
   }

   /** Inside a hollow tower (the shell is a block thick). */
   private static boolean inside(WallLayout.Tower t, int x, int z) {
      return Fast.hypot(x + 0.5 - t.x(), z + 0.5 - t.z()) < t.radius() - 1.0;
   }

   private static boolean within(WallLayout.Tower t, int x, int z) {
      return Fast.hypot(x + 0.5 - t.x(), z + 0.5 - t.z()) <= t.radius();
   }

   private static boolean contains(int[] a, int v) {
      if (a != null) {
         for (int x : a) {
            if (x == v) {
               return true;
            }
         }
      }

      return false;
   }

   private static double segment(double px, double pz, double ax, double az, double bx, double bz) {
      double vx = bx - ax;
      double vz = bz - az;
      double l2 = vx * vx + vz * vz;
      double t = l2 < 1e-12 ? 0.0 : Math.max(0.0, Math.min(1.0, ((px - ax) * vx + (pz - az) * vz) / l2));
      return Fast.hypot(px - ax - t * vx, pz - az - t * vz);
   }

   /** A wall span's arches: about this long each between its piers (blocks). */
   static final double SPAN_ARCH = 12.0;

   /**
    * The walls' spans over rivers (0w.61, the user's pick "B: raised wall walk"; WallLayout.Span): between the towers on
    * the two shores the walk runs on, level with each tower's door, and climbs a block every two (a stair at each rise)
    * to its deck SPAN_RISE over the higher walk; under it tall piers on the bed carry round arches just under the deck,
    * as an aqueduct's do, the boats' way between them; battlements along its outer side and a low parapet inside, or in cities and capitals
    * a covered timber gallery (posts, rails and a roof of planks, after Lucerne's Kapellbruecke: their pick).
    */
   private void spans() {
      for (WallLayout.Span s : this.b.walls.spans) {
         double len = Fast.hypot(s.bx() - s.ax(), s.bz() - s.az());
         if (len < 1.0 || Math.min(s.ax(), s.bx()) - s.half() > this.x0 + 16 || Math.max(s.ax(), s.bx()) + s.half() < this.x0
            || Math.min(s.az(), s.bz()) - s.half() > this.z0 + 16 || Math.max(s.az(), s.bz()) + s.half() < this.z0) {
            continue;
         }

         double ux = (s.bx() - s.ax()) / len;
         double uz = (s.bz() - s.az()) / len;
         double ra = 0.0;
         double rb = 0.0;
         for (WallLayout.Tower t : this.towers()) {
            ra = Fast.hypot(t.x() - s.ax(), t.z() - s.az()) <= 1.0 ? Math.max(ra, t.radius()) : ra;
            rb = Fast.hypot(t.x() - s.bx(), t.z() - s.bz()) <= 1.0 ? Math.max(rb, t.radius()) : rb;
         }

         double from = ra;
         double to = len - rb;
         double run = to - from;
         if (run < 4.0) {
            continue;
         }

         int arches = Math.max(1, (int)Math.round(run / SPAN_ARCH));
         double each = run / arches;
         // (Round arches, half as high as wide, in a level row, their crowns two under the lower walk: the ramps solid stone
         // over them; never springing below the water.)
         int crown = Math.min(s.walkA(), s.walkB()) - 2;
         double rise = Math.max(0.0, Math.min(each / 2.0, crown - s.water() - 1.0));
         double spring = crown - rise;
         for (int lx = 0; lx < 16; lx++) {
            for (int lz = 0; lz < 16; lz++) {
               int x = this.x0 + lx;
               int z = this.z0 + lz;
               double rx = x + 0.5 - s.ax();
               double rz = z + 0.5 - s.az();
               double u = rx * ux + rz * uz;
               double v = rx * s.ox() + rz * s.oz();
               if (u < from - 0.5 || u > to + 0.5 || Math.abs(v) > s.half() || Fast.hypot(rx, rz) <= ra || Fast.hypot(x + 0.5 - s.bx(), z + 0.5 - s.bz()) <= rb) {
                  continue;
               }

               int h = this.spanHeight(s, u, from, to);
               boolean edge = Math.abs(v) > s.half() - 1.0;
               int along = (int)Math.floor(u);
               // The arch's underside: open from the water up to its springing, then round up to its crown.
               double inArch = Math.max(0.0, Math.min(each, u - from - Math.floor((u - from) / each) * each));
               boolean pier = arches > 1 && u - from > 1.0 && to - u > 1.0 && (inArch < 1.0 || each - inArch < 1.0);
               double f = 2.0 * inArch / each - 1.0;
               int under = pier ? Integer.MIN_VALUE : (int)Math.ceil(spring + (crown - spring) * Math.sqrt(Math.max(0.0, 1.0 - f * f)));
               int low = Math.max(this.real.ground(x, z) + 1, Math.min(under, h - 1));
               this.blocks.removeIf(k -> k.x() == x && k.z() == z && k.y() >= low && k.y() <= h + 6);
               for (int y = low; y < h; y++) {
                  this.blocks.add(new ChunkWork.Block(x, y, z, Material.WALL));
               }

               // A rise: a stair, its back toward the higher side.
               int lower = this.spanHeight(s, u - 1.0, from, to);
               int higher = this.spanHeight(s, u + 1.0, from, to);
               if (!edge && lower == h - 1) {
                  this.blocks.add(new ChunkWork.Block(x, h, z, Material.STAIR, Material.Shape.STAIRS, facing(ux, uz)));
               } else if (!edge && higher == h - 1) {
                  this.blocks.add(new ChunkWork.Block(x, h, z, Material.STAIR, Material.Shape.STAIRS, facing(-ux, -uz)));
               } else {
                  this.blocks.add(new ChunkWork.Block(x, h, z, Material.WALKWAY));
               }

               if (s.gallery()) {
                  if (edge) {
                     boolean post = Math.floorMod(along, 3) == 0;
                     for (int y = h + 1; y <= h + 3; y++) {
                        if (post || y == h + 1) {
                           this.blocks.add(new ChunkWork.Block(x, y, z, post ? Material.TIMBER_POST : Material.TIMBER_RAIL));
                        }
                     }

                     int in = facing(-Math.signum(v) * s.ox(), -Math.signum(v) * s.oz());
                     this.blocks.add(new ChunkWork.Block(x, h + 4, z, Material.STAIR_WOOD, Material.Shape.STAIRS, in));
                  } else {
                     this.blocks.add(new ChunkWork.Block(x, h + 4, z, Material.TIMBER));
                  }
               } else if (edge) {
                  this.blocks.add(new ChunkWork.Block(x, h + 1, z, Material.WALL_DARK));
                  if (v > 0.0 && Math.floorMod(along, 3) != 1) {
                     this.blocks.add(new ChunkWork.Block(x, h + 2, z, Material.WALL_DARK));
                  }
               }
            }
         }
      }
   }

   /** A wall span's walk height `u` blocks along it: each end's walk, a block up every two from its tower's face, to its deck. */
   private int spanHeight(WallLayout.Span s, double u, double from, double to) {
      int a = s.walkA() + (int)Math.floor(Math.max(0.0, u - from) / 2.0);
      int b = s.walkB() + (int)Math.floor(Math.max(0.0, to - u) / 2.0);
      return Math.min(s.deck(), Math.min(a, b));
   }

   /**
    * The stairs up onto the walls (see {@link WallStairs}): each step a stair block on a solid foot of the wall's stone
    * (timber flights stand on posts), the landing level with the walk.
    */
   private void flights(int[] wallTop) {
      for (WallStairs.Flight flight : this.b.walls.flights) {
         int[] box = flight.box();
         if (box[2] < this.x0 || box[0] > this.x0 + 15 || box[3] < this.z0 || box[1] > this.z0 + 15) {
            continue;
         }

         for (int[] s : flight.steps()) {
            this.stairBlock(s[0], s[1], s[2], flight.timber() ? Material.STAIR_WOOD : Material.STAIR, Material.Shape.STAIRS, flight.facing(), flight.timber(),
               s[3] == 1 && s[4] % 2 == 1, wallTop);
         }

         for (int[] l : flight.landing()) {
            this.stairBlock(l[0], l[1], l[2], flight.timber() ? Material.TIMBER : Material.WALKWAY, Material.Shape.FULL, -1, flight.timber(), l[3] == 1, wallTop);
         }
      }
   }

   /** One block of a flight at (x, y, z), and what carries it: stone down to the ground, or (timber) a post if `post`. */
   private void stairBlock(int x, int z, int y, Material material, Material.Shape shape, int facing, boolean timber, boolean post, int[] wallTop) {
      int c = this.index(x, z);
      if (c < 0 || wallTop[c] != Integer.MIN_VALUE || this.wet(c, x, z)) {
         return;
      }

      int base = this.kind[c] != NONE ? this.y[c] : this.planHeight(x, z);
      if (y <= base) {
         return;
      }

      this.blocks.removeIf(bl -> bl.x() == x && bl.z() == z && bl.y() > base);
      this.stairs[c] = true;
      for (int k = base + 1; k < y; k++) {
         if (!timber) {
            this.blocks.add(new ChunkWork.Block(x, k, z, Material.WALL));
         } else if (post) {
            this.blocks.add(new ChunkWork.Block(x, k, z, Material.TIMBER_POST));
         }
      }

      this.blocks.add(new ChunkWork.Block(x, y, z, material, shape, facing));
   }

   /** Where this chunk's pillager palisade banners hang (none two side by side). */
   private final java.util.Set<Long> banners = new java.util.HashSet<>();

   /**
    * A pillagers' palisade's stake (1.0's WallBuilder, the user's pick citadel_4): dark oak (acacia in hot lands), every
    * other stake 2-3 above the line and the rest 0-1, a fence and an iron bar on each of its outer row, and an
    * ominous banner on the outer face every sixteen blocks along the line (where the stake and the block outside it are
    * both in this chunk, not before a gate).
    */
   private void pillagerStake(int x, int z, int floor, int top, int along, double ox, double oz, double side, double half, boolean[] palisade) {
      int spike = Math.floorMod(x + z, 2) == 0 ? 2 + Math.floorMod(x * 7 + z * 13, 2) : Math.floorMod(x * 5 + z * 3, 2);
      for (int k = floor + 1; k <= top + spike; k++) {
         this.blocks.add(new ChunkWork.Block(x, k, z, Material.PILLAGER_STAKE));
      }

      // The way out of the palisade (its normal points out of the site), as a block step and a facing.
      boolean acrossX = Math.abs(ox) > Math.abs(oz);
      int dx = acrossX ? (ox > 0 ? 1 : -1) : 0;
      int dz = acrossX ? 0 : (oz > 0 ? 1 : -1);
      int facing = acrossX ? (dx > 0 ? 1 : 3) : (dz > 0 ? 2 : 0);
      int nx = x + dx;
      int nz = z + dz;
      boolean inChunk = nx >= this.x0 && nx < this.x0 + 16 && nz >= this.z0 && nz < this.z0 + 16;
      // (Its outer row: on the line's outer side or on it, by its geometry, so the chunks on either side of a line along
      // their border agree.)
      // A heavy palisade (three thick): only its outermost row.
      boolean outer = side >= half - 0.51;
      if (outer) {
         this.blocks.add(new ChunkWork.Block(x, top + spike + 1, z, Material.PILLAGER_SPIKE));
         this.blocks.add(new ChunkWork.Block(x, top + spike + 2, z, Material.PILLAGER_SPIKE_BAR));
      }

      if (!outer || !inChunk || palisade[(nx - this.x0) * 16 + (nz - this.z0)] || Math.floorMod(along, 16) != 8 || this.gateOpening(nx + 0.5, nz + 0.5) > 0
         || this.gatehouse(nx + 0.5, nz + 0.5, 1.0) != null) {
         return;
      }

      for (int ax = -1; ax <= 1; ax++) {
         for (int az = -1; az <= 1; az++) {
            if (this.banners.contains(((long)(nx + ax) << 32) ^ (nz + az & 0xffffffffL))) {
               return;
            }
         }
      }

      this.banners.add(((long)nx << 32) ^ (nz & 0xffffffffL));
      this.blocks.add(new ChunkWork.Block(nx, top - 1, nz, Material.OMINOUS_BANNER, Material.Shape.FULL, facing));
   }

   /**
    * A palisade's fighting platform (the user, 2026-10-13: palisades redone after 1.0's): planks two wide along the
    * inside, a block under the stakes' line top, a pillagers' WALK_RISE over it (the user's 34th list, 1f.8, "pillager palliside
    * wall platform should be 2 block in width and should stand 2 more block above current height"; on a slanted wall its two
    * rows fell on one block); a log post under
    * its inner edge every four blocks, and a ladder up through it against the stakes every 24. Not across a gateway.
    * Its blocks: those whose middles lie from the stakes' inner face to two blocks in from it, across the piece's length.
    */
   /** The palisade's platform: this wide in from the stakes, and a pillagers' this far over their line's top (1f.8; a village's a block under it). */
   static final double WALK_WIDE = 2.0;
   static final int WALK_RISE = 1;

   private void palisadeWalk(int[] wallTop) {
      java.util.Set<Long> done = new java.util.HashSet<>();
      for (WallLayout.Piece piece : this.b.walls.pieces) {
         double dx = piece.bx() - piece.ax();
         double dz = piece.bz() - piece.az();
         double len = Fast.hypot(dx, dz);
         if (piece.kind() != WallLayout.Kind.PALISADE || len < 1e-6 || Math.max(piece.ax(), piece.bx()) < this.x0 - 4 || Math.min(piece.ax(), piece.bx()) > this.x0 + 20
            || Math.max(piece.az(), piece.bz()) < this.z0 - 4 || Math.min(piece.az(), piece.bz()) > this.z0 + 20) {
            continue;
         }

         // (On a slanted line the stakes reach up to half a block further in: the band reaches as much further.)
         double slant = 0.75 * Math.min(Math.abs(piece.ox()), Math.abs(piece.oz())) / Math.max(1e-6, Math.max(Math.abs(piece.ox()), Math.abs(piece.oz())));
         int in = facing(-piece.ox(), -piece.oz());
         int ix = in == 1 ? 1 : in == 3 ? -1 : 0;
         int iz = in == 2 ? 1 : in == 0 ? -1 : 0;
         for (int x = this.x0; x < this.x0 + 16; x++) {
            for (int z = this.z0; z < this.z0 + 16; z++) {
               // (Its place along the piece and in from the stakes' inner face: a heavy palisade is three thick.)
               double px = x + 0.5 - piece.ax();
               double pz = z + 0.5 - piece.az();
               double along = (px * dx + pz * dz) / len;
               double depth = -(px * piece.ox() + pz * piece.oz()) - piece.half();
               if (along < 0.0 || along > len || depth <= 0.0 || depth > WALK_WIDE + slant) {
                  continue;
               }

               int row = depth <= WALK_WIDE / 2.0 ? 1 : 2;
               int a = (int)Math.floor(piece.along() + along);
               int c = this.index(x, z);
               if (c < 0 || wallTop[c] != Integer.MIN_VALUE || this.wet(c, x, z) || !done.add(((long)x << 32) ^ (z & 0xffffffffL)) || this.byGate(x, z)) {
                  continue;
               }

               int base = this.kind[c] != NONE ? this.y[c] : this.planHeight(x, z);
               int walk = piece.top() + (this.pillager ? WALK_RISE : -1);
               if (walk - base < 2) {
                  continue;
               }

               // A ladder: in the row against the stakes, a stake straight behind it.
               int behind = this.index(x - ix, z - iz);
               if (row == 1 && Math.floorMod(a, 24) == 12 && behind >= 0 && wallTop[behind] != Integer.MIN_VALUE) {
                  for (int k = base + 1; k <= walk; k++) {
                     this.blocks.add(new ChunkWork.Block(x, k, z, Material.LADDER, Material.Shape.FULL, in));
                  }

                  continue;
               }

               this.blocks.add(new ChunkWork.Block(x, walk, z, Material.TIMBER));
               if (row == 2 && Math.floorMod(a, 4) == 0) {
                  for (int k = base + 1; k < walk; k++) {
                     this.blocks.add(new ChunkWork.Block(x, k, z, Material.TIMBER_POST));
                  }
               }
            }
         }
      }
   }

   /**
    * A torch over every door from a walk into a hollow tower (the user, 2026-10-29, 0y.32: "doors on top of wall towers
    * should have a torch above them"): on the shell's outer face a block over the door's top, pointing out over the walk.
    * Not over a balcony's door (its deck has its own lights) nor where the shell ends under it.
    */
   private void doorTorches() {
      int[][] dirs = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
      for (WallLayout.Tower t : this.towers()) {
         double r = t.radius();
         if (t.kind() != WallLayout.Kind.STONE || r < 2.5 || t.x() + r + 3 < this.x0 || t.x() - r - 3 > this.x0 + 16 || t.z() + r + 3 < this.z0
            || t.z() - r - 3 > this.z0 + 16) {
            continue;
         }

         Hollow h = this.hollow(t);
         if (h == null) {
            continue;
         }

         for (int[] d : h.doors()) {
            if (d[4] != 1) {
               continue;
            }

            int f = d[3] & 3;
            // (Through a shell two blocks deep the outer block is opened too: the torch goes on that one's face.)
            int ox = d[0];
            int oz = d[1];
            for (int[] e : h.doors()) {
               if (e[4] == 0 && e[0] == d[0] + dirs[f][0] && e[1] == d[1] + dirs[f][1] && e[2] == d[2]) {
                  ox = e[0];
                  oz = e[1];
               }
            }

            int x = ox + dirs[f][0];
            int z = oz + dirs[f][1];
            int y = d[2] + 3;
            if (x < this.x0 || x >= this.x0 + 16 || z < this.z0 || z >= this.z0 + 16 || y >= t.top() || within(t, x, z)
               || !within(t, ox, oz) || h.door(ox, oz, y) != null) {
               continue;
            }

            this.blocks.add(new ChunkWork.Block(x, y, z, Material.WALL_TORCH, Material.Shape.FULL, f));
         }
      }
   }

   /**
    * Jambs beside every door of a hollow tower (user, 2026-10-14: "doors generating on wall towers are still not getting
    * blocks on either side, leading to be able to get inside without opening the door"): where the round shell runs on
    * at a slant, the blocks beside a door, across its way, were open, and one could step round it. They are walled as
    * high as the door: from the walk's floor for a door from a walk, from the ground for the door at the foot.
    */
   private void jambs(int[] wallTop) {
      int[][] dirs = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
      for (WallLayout.Tower t : this.towers()) {
         double r = t.radius();
         if (t.kind() != WallLayout.Kind.STONE || r < 2.5 || t.x() + r + 3 < this.x0 || t.x() - r - 3 > this.x0 + 16 || t.z() + r + 3 < this.z0
            || t.z() - r - 3 > this.z0 + 16) {
            continue;
         }

         Hollow h = this.hollow(t);
         if (h == null) {
            continue;
         }

         List<int[]> doors = new ArrayList<>();
         for (int[] d : h.doors()) {
            if (d[4] == 1) {
               doors.add(new int[]{d[0], d[1], d[2], d[3]});
            }
         }

         if (h.doorX() != Integer.MIN_VALUE) {
            doors.add(new int[]{h.doorX(), h.doorZ(), Integer.MIN_VALUE, h.doorFacing()});
         }

         for (int[] d : doors) {
            int f = d[3] & 3;
            int px = dirs[(f + 1) % 4][0];
            int pz = dirs[(f + 1) % 4][1];
            int dc = this.index(d[0], d[1]);
            int doorFloor = d[2] != Integer.MIN_VALUE ? d[2] : dc >= 0 && this.kind[dc] == WALL ? this.y[dc] : this.planHeight(d[0], d[1]);
            for (int side = -1; side <= 1; side += 2) {
               int x = d[0] + px * side;
               int z = d[1] + pz * side;
               int c = this.index(x, z);
               boolean shell = within(t, x, z) && !inside(t, x, z);
               if (c < 0 || shell || x == h.ladderX() && z == h.ladderZ() || h.door(x, z, doorFloor + 1) != null || this.wet(c, x, z)) {
                  continue;
               }

               // From the walk's (or the room's) floor, or the ground under a foot door's side, to the door's top.
               int from = d[2] != Integer.MIN_VALUE ? doorFloor + 1 : (this.kind[c] != NONE ? this.y[c] : this.planHeight(x, z)) + 1;
               for (int k = from; k <= doorFloor + 2; k++) {
                  this.blocks.add(new ChunkWork.Block(x, k, z, Material.WALL));
               }
            }
         }
      }
   }

   /**
    * Steps up inside a hollow tower to a walk's door above its floor (user's screenshot, 2026-10-14 15:12: walks within
    * two blocks of each other share the lower one's floor, and the higher walk's door stood two blocks over it, out of
    * reach from inside; then, 16:00: "sometimes inside a wall tower platform the doors are generating 2 or more block
    * above the tower platform level, in that specific case generate stairs from the door to the platform level"): a
    * stair for each block of rise, down from the door into the tower, straight in where there is room, else turning
    * aside (a tower's inside is small), each on blocks down to the floor; where even that does not fit, a ladder up to
    * the door against the shell under it.
    */
   private void doorSteps() {
      int[][] dirs = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
      for (WallLayout.Tower t : this.towers()) {
         double r = t.radius();
         if (t.kind() != WallLayout.Kind.STONE || r < 2.5 || t.x() + r + 3 < this.x0 || t.x() - r - 3 > this.x0 + 16 || t.z() + r + 3 < this.z0
            || t.z() - r - 3 > this.z0 + 16) {
            continue;
         }

         Hollow h = this.hollow(t);
         if (h == null) {
            continue;
         }

         java.util.Set<Long> taken = new java.util.HashSet<>();
         for (int[] d : h.doors()) {
            int floor = Integer.MIN_VALUE;
            for (int l : h.levels()) {
               floor = l <= d[2] && l >= d[2] - 4 ? Math.max(floor, l) : floor;
            }

            int rise = d[2] - floor;
            if (d[4] != 1 || floor == Integer.MIN_VALUE || rise <= 0) {
               continue;
            }

            int f = d[3] & 3;
            int x1 = d[0] - dirs[f][0];
            int z1 = d[1] - dirs[f][1];
            if (!inside(t, x1, z1) || x1 == h.ladderX() && z1 == h.ladderZ()) {
               continue;
            }

            // The run: from the door in, one block a step, straight on where it can, else to one side or the other.
            List<int[]> run = new ArrayList<>();
            int cx = d[0];
            int cz = d[1];
            int way = (f + 2) % 4;
            for (int k = 0; k < rise; k++) {
               int[] next = null;
               for (int turn : k == 0 ? new int[]{0} : new int[]{0, 1, 3}) {
                  int w = (way + turn) % 4;
                  int nx = cx + dirs[w][0];
                  int nz = cz + dirs[w][1];
                  if (inside(t, nx, nz) && !(nx == h.ladderX() && nz == h.ladderZ()) && !taken.contains(((long)nx << 32) ^ (nz & 0xffffffffL))
                     && run.stream().noneMatch(q -> q[0] == nx && q[1] == nz)) {
                     next = new int[]{nx, nz, (w + 2) % 4};
                     way = w;
                     break;
                  }
               }

               if (next == null) {
                  run = null;
                  break;
               }

               run.add(next);
               cx = next[0];
               cz = next[1];
            }

            if (run == null) {
               // No room for the steps: a ladder from the floor up to the door, on the shell under it.
               for (int k = floor + 1; k <= d[2]; k++) {
                  this.put(x1, k, z1, Material.LADDER, Material.Shape.FULL, (f + 2) % 4);
               }

               taken.add(((long)x1 << 32) ^ (z1 & 0xffffffffL));
               continue;
            }

            for (int k = 0; k < run.size(); k++) {
               int[] q = run.get(k);
               int top = floor + rise - k;
               for (int y = floor + 1; y < top; y++) {
                  this.put(q[0], y, q[1], Material.WALKWAY, Material.Shape.FULL, -1);
               }

               this.put(q[0], top, q[1], Material.STAIR, Material.Shape.STAIRS, q[2]);
               taken.add(((long)q[0] << 32) ^ (q[1] & 0xffffffffL));
            }
         }
      }
   }

   /**
    * A guard room on the ground floor of each hollow tower (user, 2026-10-14: "the ground floor of a wall and gate tower
    * should be flat, and should have the same procedural furniture system that structures get"): a bed, a table with
    * its chair, a chest and two barrels against the shell, the farthest from the door first, each with free floor
    * before it; clear of the ladder and the doors, none in a gate's tower over its passage nor where a walk's floor
    * comes within two blocks of the ground floor. Worked out from the tower alone, so chunks agree.
    */
   private void towerRooms() {
      int[][] dirs = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
      for (WallLayout.Tower t : this.towers()) {
         double r = t.radius();
         if (t.kind() != WallLayout.Kind.STONE || r < 2.5 || t.x() + r + 2 < this.x0 || t.x() - r - 2 > this.x0 + 16 || t.z() + r + 2 < this.z0
            || t.z() - r - 2 > this.z0 + 16 || !this.ground.covers(t.x(), t.z())) {
            continue;
         }

         Hollow h = this.hollow(t);
         if (h == null) {
            continue;
         }

         int floor = (int)Math.round(this.ground.target(t.x(), t.z()));
         boolean low = false;
         for (int level : h.levels()) {
            low |= level <= floor + 2;
         }

         List<int[]> cells = new ArrayList<>();
         boolean gate = false;
         int rr = (int)Math.ceil(r);
         for (int x = (int)Math.floor(t.x()) - rr; x <= (int)Math.floor(t.x()) + rr; x++) {
            for (int z = (int)Math.floor(t.z()) - rr; z <= (int)Math.floor(t.z()) + rr; z++) {
               if (inside(t, x, z)) {
                  gate |= this.gateOpening(x + 0.5, z + 0.5) != 0;
                  cells.add(new int[]{x, z});
               }
            }
         }

         if (low || gate) {
            continue;
         }

         // Kept free: the ladder and the blocks beside it, the block inside the door at the foot and those round it, the
         // walks' doors.
         boolean foot = h.doorX() != Integer.MIN_VALUE;
         int inX = foot ? h.doorX() + dirs[h.doorFacing()][0] : h.ladderX();
         int inZ = foot ? h.doorZ() + dirs[h.doorFacing()][1] : h.ladderZ();
         java.util.Set<Long> keep = new java.util.HashSet<>();
         java.util.Set<Long> taken = new java.util.HashSet<>();
         for (int[] c : cells) {
            if (Math.abs(c[0] - h.ladderX()) + Math.abs(c[1] - h.ladderZ()) <= 1 || foot && Math.max(Math.abs(c[0] - inX), Math.abs(c[1] - inZ)) <= 1
               || h.byDoor(c[0], c[1])) {
               keep.add(((long)c[0] << 32) ^ (c[1] & 0xffffffffL));
            }
         }

         cells.sort((a, b) -> Double.compare(Fast.hypot(b[0] - inX, b[1] - inZ), Fast.hypot(a[0] - inX, a[1] - inZ)));
         long tableAt = Long.MIN_VALUE;
         for (int item = 0; item < 5; item++) {
            for (int[] c : cells) {
               // Against the shell (the block beyond it, straight out from the middle, is not inside).
               int f = facing(c[0] + 0.5 - t.x(), c[1] + 0.5 - t.z());
               long here = ((long)c[0] << 32) ^ (c[1] & 0xffffffffL);
               if (inside(t, c[0] + dirs[f][0], c[1] + dirs[f][1]) || keep.contains(here) || taken.contains(here)) {
                  continue;
               }

               // A bed or a table takes the block before it too (the bed's foot, the table's chair); the block before
               // that (or before the thing) stays free floor.
               boolean pair = item < 2;
               int bx = c[0] - dirs[f][0];
               int bz = c[1] - dirs[f][1];
               long back = ((long)bx << 32) ^ (bz & 0xffffffffL);
               int fx = pair ? bx - dirs[f][0] : bx;
               int fz = pair ? bz - dirs[f][1] : bz;
               long front = ((long)fx << 32) ^ (fz & 0xffffffffL);
               if (pair && (!inside(t, bx, bz) || keep.contains(back) || taken.contains(back)) || !inside(t, fx, fz) || taken.contains(front)) {
                  continue;
               }

               taken.add(here);
               if (pair) {
                  taken.add(back);
               }

               keep.add(front);
               int into = (f + 2) % 4;
               switch (item) {
                  case 0 -> {
                     // (The guards' beds red.)
                     this.put(c[0], floor + 1, c[1], Material.BED_HEAD, Material.Shape.FULL, f | 14 << 2);
                     this.put(bx, floor + 1, bz, Material.BED_FOOT, Material.Shape.FULL, f | 14 << 2);
                  }
                  case 1 -> {
                     this.put(c[0], floor + 1, c[1], Material.TABLE, Material.Shape.FULL, -1);
                     this.put(c[0], floor + 2, c[1], Material.TABLE_TOP, Material.Shape.FULL, -1);
                     this.put(bx, floor + 1, bz, Material.STAIR_WOOD, Material.Shape.STAIRS, into);
                     tableAt = here;
                  }
                  case 2 -> this.put(c[0], floor + 1, c[1], Material.CHEST, Material.Shape.FULL, into);
                  default -> this.put(c[0], floor + 1, c[1], Material.BARREL, Material.Shape.FULL, -1);
               }

               break;
            }
         }

         // The guards' arms (D-3, the user's pick of 2026-10-15; "Mixed tiers": a tower has no ward, so the middle ones): an
         // armour stand with a sword against the shell, and a bow, a shield and a sword in frames on the shell over the
         // other things, clear of the ladder and the doors.
         int armsRoll = Math.floorMod((int)((Math.round(t.x()) * 734287L ^ Math.round(t.z()) * 912367L) >>> 3), 100);
         for (int[] c : cells) {
            int f = facing(c[0] + 0.5 - t.x(), c[1] + 0.5 - t.z());
            long here = ((long)c[0] << 32) ^ (c[1] & 0xffffffffL);
            if (!inside(t, c[0] + dirs[f][0], c[1] + dirs[f][1]) && !keep.contains(here) && !taken.contains(here)) {
               taken.add(here);
               this.thing(ChunkWork.Thing.STAND, c[0], floor + 1, c[1], (f + 2) % 4, Showcase.item(Showcase.ARMOUR_ARMED, Showcase.tier(false, false, armsRoll)));
               break;
            }
         }

         int g = 0;
         for (int[] c : cells) {
            int f = facing(c[0] + 0.5 - t.x(), c[1] + 0.5 - t.z());
            long here = ((long)c[0] << 32) ^ (c[1] & 0xffffffffL);
            if (g >= Showcase.GUARD_GOODS.length || inside(t, c[0] + dirs[f][0], c[1] + dirs[f][1]) || keep.contains(here) || here == tableAt) {
               continue;
            }

            int roll = Math.floorMod(armsRoll + g * 37, 100);
            this.thing(ChunkWork.Thing.FRAME, c[0], floor + 2, c[1], (f + 2) % 4, Showcase.item(Showcase.GUARD_GOODS[g], Showcase.tier(false, false, roll)));
            g++;
         }
      }
   }

   /** An entity (see ChunkWork.Thing), if it falls in this chunk. */
   private void thing(int kind, int x, int y, int z, int facing, int item) {
      if (this.index(x, z) >= 0) {
         this.things.add(new ChunkWork.Thing(kind, x, y, z, facing, item));
      }
   }

   /** Every this many hollow towers (the first of each run, in the layout's order) keeps a lookout's kit. */
   static final int SUPPLY_EVERY = 8;

   /**
    * A lookout's kit on the top floor of every eighth hollow tower (user, 2026-10-14: "every 8th tower should have bells,
    * and a chest with spyglass and supplies like arrows and bread"): a bell standing on the floor nearest the middle and
    * a supply chest against the shell, both clear of the ladder's hatch and of the doors (`ChunkBuilder` fills the chest).
    */
   private void towerSupplies() {
      int[][] dirs = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
      int n = 0;
      for (WallLayout.Tower t : this.towers()) {
         if (t.kind() != WallLayout.Kind.STONE || t.radius() < 2.5 || n++ % SUPPLY_EVERY != 0) {
            continue;
         }

         double r = t.radius();
         if (t.x() + r + 1 < this.x0 || t.x() - r - 1 > this.x0 + 16 || t.z() + r + 1 < this.z0 || t.z() - r - 1 > this.z0 + 16) {
            continue;
         }

         Hollow h = this.hollow(t);
         if (h == null) {
            continue;
         }

         int[] bell = null;
         int[] chest = null;
         double near = Double.MAX_VALUE;
         double far = -1.0;
         int rr = (int)Math.ceil(r);
         for (int x = (int)Math.floor(t.x()) - rr; x <= (int)Math.floor(t.x()) + rr; x++) {
            for (int z = (int)Math.floor(t.z()) - rr; z <= (int)Math.floor(t.z()) + rr; z++) {
               if (!inside(t, x, z) || Math.abs(x - h.ladderX()) + Math.abs(z - h.ladderZ()) <= 1 || h.byDoor(x, z) || this.gateOpening(x + 0.5, z + 0.5) != 0) {
                  continue;
               }

               double mid = Fast.hypot(x + 0.5 - t.x(), z + 0.5 - t.z());
               if (mid < near) {
                  near = mid;
                  bell = new int[]{x, z};
               }

               // Against the shell: the block beyond it, straight out from the middle, is not inside.
               int f = facing(x + 0.5 - t.x(), z + 0.5 - t.z());
               double away = Fast.hypot(x - h.ladderX(), z - h.ladderZ());
               if (!inside(t, x + dirs[f][0], z + dirs[f][1]) && away > far) {
                  far = away;
                  chest = new int[]{x, z, (f + 2) % 4};
               }
            }
         }

         if (bell != null) {
            this.put(bell[0], t.top() + 1, bell[1], Material.BELL, Material.Shape.FULL, facing(t.x() - bell[0] - 0.5, t.z() - bell[1] - 0.5));
         }

         if (chest != null && (bell == null || chest[0] != bell[0] || chest[1] != bell[1])) {
            this.put(chest[0], t.top() + 1, chest[1], Material.SUPPLY_CHEST, Material.Shape.FULL, chest[2]);
         }
      }
   }

   /** A block, if it falls in this chunk. */
   private void put(int x, int y, int z, Material m, Material.Shape shape, int facing) {
      if (this.index(x, z) >= 0) {
         this.blocks.add(new ChunkWork.Block(x, y, z, m, shape, facing));
      }
   }

   /** The spiked gatehouse whose box, grown `pad` blocks, holds a point (null for none). */
   private GateHouses.House gatehouse(double x, double z, double pad) {
      for (GateHouses.House h : this.b.gatehouses) {
         if (h.inside(x, z, pad)) {
            return h;
         }
      }

      return null;
   }

   /**
    * The spiked gatehouses' templates where their boxes meet this chunk (GateHouses): this climate's, centred in the box,
    * its front outward, its ground layer on the gate's floor. Set after the blocks, it stands over the palisade's stakes
    * there; the columns it left empty keep them, so the stakes run up to its towers.
    */
   private void gatehouses() {
      for (GateHouses.House h : this.b.gatehouses) {
         if (h.x0() > this.x0 + 15 || h.x0() + h.w() - 1 < this.x0 || h.z0() > this.z0 + 15 || h.z0() + h.d() - 1 < this.z0) {
            continue;
         }

         List<Prebuilt.Entry> forms = Prebuilt.of(h.kind(), this.b.style.climate());
         WallLayout.Gate gate = null;
         for (WallLayout.Gate g : this.b.walls.gates) {
            if (Fast.hypot(g.x() - h.gx(), g.z() - h.gz()) < 1.5 && (gate == null
               || Fast.hypot(g.x() - h.gx(), g.z() - h.gz()) < Fast.hypot(gate.x() - h.gx(), gate.z() - h.gz()))) {
               gate = g;
            }
         }

         if (forms.isEmpty() || gate == null) {
            continue;
         }

         Prebuilt.Entry e = forms.get(0);
         int turns = Math.floorMod(h.facing() - e.front(), 4);
         int w = turns % 2 == 1 ? e.sz() : e.sx();
         int d = turns % 2 == 1 ? e.sx() : e.sz();
         this.templates.add(ChunkWork.Template.prebuilt(e.id(), h.x0() + (h.w() - w) / 2, gate.floor() - e.ground(), h.z0() + (h.d() - d) / 2, turns, w, d));
      }
   }

   /** Whether a block lies in or right beside a gateway (nothing is built across the way in). */
   private boolean byGate(int x, int z) {
      for (WallLayout.Gate g : this.b.walls.gates) {
         double along = (x + 0.5 - g.x()) * g.dx() + (z + 0.5 - g.z()) * g.dz();
         double across = -(x + 0.5 - g.x()) * g.dz() + (z + 0.5 - g.z()) * g.dx();
         if (Math.abs(along) <= g.half() + 1.5 && Math.abs(across) <= 5.0) {
            return true;
         }
      }

      return false;
   }

   /**
    * A palisade's watchtowers (1.0's): four log posts at the corners of a square five across, standing over the
    * stakes; a plank platform three above them with a rail; a mast in the middle and a ladder up to the platform on
    * the town side (see {@link #watchLadder}).
    */
   private void watchtowers(int[] wallTop) {
      for (WallLayout.Tower t : this.towers()) {
         // (None by a spiked gatehouse: its own towers stand there, GateHouses.)
         if (t.kind() != WallLayout.Kind.PALISADE || this.gatehouse(t.x(), t.z(), 3.0) != null) {
            continue;
         }

         // Its middle block: the one just inside the palisade at the tower's place (the line runs along block edges
         // as often as not, and at a corner the stakes fill the outer blocks).
         double inX = 0.0;
         double inZ = 0.0;
         for (WallLayout.Piece p : this.b.walls.pieces) {
            if (p.kind() == WallLayout.Kind.PALISADE && segment(t.x(), t.z(), p.ax(), p.az(), p.bx(), p.bz()) <= 1.0) {
               inX -= p.ox();
               inZ -= p.oz();
            }
         }

         double inLen = Fast.hypot(inX, inZ);
         int mx = (int)Math.floor(t.x() + (inLen < 1e-6 ? 0.0 : inX / inLen * 0.6));
         int mz = (int)Math.floor(t.z() + (inLen < 1e-6 ? 0.0 : inZ / inLen * 0.6));
         if (mx + 3 < this.x0 || mx - 3 > this.x0 + 15 || mz + 3 < this.z0 || mz - 3 > this.z0 + 15) {
            continue;
         }

         int[] ladder = this.watchLadder(mx, mz);
         for (int ax = -2; ax <= 2; ax++) {
            for (int az = -2; az <= 2; az++) {
               int x = mx + ax;
               int z = mz + az;
               int c = this.index(x, z);
               if (c < 0 || this.wet(c, x, z) || this.gateOpening(x + 0.5, z + 0.5) > 0) {
                  continue;
               }

               int base = this.kind[c] != NONE ? this.y[c] : this.planHeight(x, z);
               boolean corner = Math.abs(ax) == 2 && Math.abs(az) == 2;
               boolean rim = Math.max(Math.abs(ax), Math.abs(az)) == 2;
               if (corner || ax == 0 && az == 0 || ladder != null && x == ladder[3] && z == ladder[4]) {
                  // A corner post up through the rail; the mast, and the post the ladder leans on, up to the platform.
                  for (int k = base + 1; k <= t.top() + (corner ? 1 : -1); k++) {
                     this.blocks.add(new ChunkWork.Block(x, k, z, this.pillager ? Material.PILLAGER_STAKE : Material.PALISADE));
                  }
               }

               if (ladder != null && x == ladder[0] && z == ladder[1]) {
                  this.blocks.removeIf(bl -> bl.x() == x && bl.z() == z && bl.y() > base);
                  for (int k = base + 1; k <= t.top(); k++) {
                     this.blocks.add(new ChunkWork.Block(x, k, z, Material.LADDER, Material.Shape.FULL, ladder[2]));
                  }

                  continue;
               }

               if (!corner) {
                  this.blocks.add(new ChunkWork.Block(x, t.top(), z, Material.TIMBER));
                  if (rim) {
                     this.blocks.add(new ChunkWork.Block(x, t.top() + 1, z, Material.TIMBER_RAIL));
                  }
               }
            }
         }
      }
   }

   /**
    * Where a watchtower's ladder stands: {x, z, the way it faces, the x, z of the post behind it}: a free block inside
    * the palisade next to the mast, or (at a corner, where the stakes fill the mast's sides) next to a stake, the
    * nearest to the middle. Null if there is none.
    */
   private int[] watchLadder(int mx, int mz) {
      int[][] dirs = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
      int[] best = null;
      double bestD = Double.MAX_VALUE;
      for (int ax = -2; ax <= 2; ax++) {
         for (int az = -2; az <= 2; az++) {
            int x = mx + ax;
            int z = mz + az;
            if (ax == 0 && az == 0 || Math.abs(ax) == 2 && Math.abs(az) == 2 || this.stake(x, z) || !this.insidePalisade(x, z)) {
               continue;
            }

            for (int f = 0; f < 4; f++) {
               int sx = x - dirs[f][0];
               int sz = z - dirs[f][1];
               boolean mast = sx == mx && sz == mz;
               double d = Fast.hypot(ax, az) + (mast ? 0.0 : 0.1);
               if ((mast || this.stake(sx, sz)) && Math.max(Math.abs(sx - mx), Math.abs(sz - mz)) <= 2 && d < bestD) {
                  bestD = d;
                  best = new int[]{x, z, f, sx, sz};
               }
            }
         }
      }

      return best;
   }

   /** Whether a palisade's stake stands at (x, z). */
   private boolean stake(int x, int z) {
      for (WallLayout.Piece p : this.b.walls.pieces) {
         if (p.kind() != WallLayout.Kind.PALISADE) {
            continue;
         }

         double dx = p.bx() - p.ax();
         double dz = p.bz() - p.az();
         double len2 = dx * dx + dz * dz;
         double t = len2 == 0.0 ? 0.0 : ((x + 0.5 - p.ax()) * dx + (z + 0.5 - p.az()) * dz) / len2;
         if (t >= 0.0 && t <= 1.0 && Fast.hypot(x + 0.5 - p.ax() - dx * t, z + 0.5 - p.az() - dz * t) <= 0.75) {
            return true;
         }
      }

      return false;
   }

   /** Whether (x, z) lies on the town side of every stretch of palisade within four blocks of it. */
   private boolean insidePalisade(int x, int z) {
      for (WallLayout.Piece p : this.b.walls.pieces) {
         if (p.kind() == WallLayout.Kind.PALISADE && segment(x + 0.5, z + 0.5, p.ax(), p.az(), p.bx(), p.bz()) <= 4.0 && side(p, x, z) >= 0.0) {
            return false;
         }
      }

      return true;
   }

   /**
    * Machicolations (the user's choice of 2026-10-13, after 1.0's towers): a hollow tower's top floor is carried out a
    * block past its shell on corbels (stairs upside down, their thick side to the tower), with the battlements round
    * its edge, two high in every other sector. Left out where a wall or tower as high stands, and over water.
    */
   private void machicolations(int[] wallTop) {
      for (WallLayout.Tower t : this.towers()) {
         double r = t.radius();
         if (r < 2.5 || t.kind() != WallLayout.Kind.STONE || t.x() + r + 2 < this.x0 || t.x() - r - 2 > this.x0 + 16 || t.z() + r + 2 < this.z0
            || t.z() - r - 2 > this.z0 + 16) {
            continue;
         }

         // (A castle's own tower beside a castle placed from its template: the template carries its top, none of the world's
         // beside it, where the ring stood loose a block past the template's ground; city seed 2 since the 1a.34 trim moved
         // its castle, CastleFacesTest.noFacesOutsideTheTemplates.)
         boolean castle = this.castleTower(t);
         // (LIST-41 1o.20, the user's "missing blocks on some of the wall gate towers": under a cone roof the crenel gaps
         // were closed in by the eaves, sky showing through, so the parapet there is a whole ring; and the crenels of a
         // tower with no roof are counted along the ring's own blocks in order round it, a merlon two blocks long, a gap two
         // long, any spare blocks spread as runs of three (24 sectors of any radius had left merlons of one block and two in
         // no order). The whole ring is worked out in every chunk it touches, so they agree.)
         boolean fix = CROWN_FIX.get();
         boolean roofed = fix && t.roof() && !this.flatTop(t);
         int[] order = fix ? crownRing(t.x(), t.z(), r) : null;
         for (int lx = 0; lx < 16; lx++) {
            for (int lz = 0; lz < 16; lz++) {
               int x = this.x0 + lx;
               int z = this.z0 + lz;
               int c = lx * 16 + lz;
               double d = Fast.hypot(x + 0.5 - t.x(), z + 0.5 - t.z());
               if (d <= r || d > r + 1.0 || wallTop[c] != Integer.MIN_VALUE && wallTop[c] + 3 >= t.top() || castle && this.templateBeside(x, z)) {
                  continue;
               }

               Material ring = this.hotTowers() ? Material.WALL_TOWER : Material.WALL_DARK;
               this.blocks.add(new ChunkWork.Block(x, t.top() - 1, z, ring, Material.Shape.STAIRS_TOP, facing(t.x() - x - 0.5, t.z() - z - 0.5)));
               this.blocks.add(new ChunkWork.Block(x, t.top(), z, ring));
               boolean merlon;
               boolean torch;
               if (fix) {
                  int k = crownIndex(order, x, z);
                  int n = order[3];
                  int run = k < 0 ? 0 : crownRun(k, n);
                  merlon = roofed || k >= 0 && run % 2 == 0;
                  // (Four torches round the ring, 0t.11, on the first block of every so many merlons; a pointed roof over it covers them.)
                  torch = k >= 0 && run % 2 == 0 && run % crownTorchEvery(n) == 0 && (k == 0 || crownRun(k - 1, n) != run);
               } else {
                  int sector = (int)Math.floor((Math.atan2(z + 0.5 - t.z(), x + 0.5 - t.x()) + Math.PI) / (2.0 * Math.PI) * 24.0);
                  merlon = sector % 2 == 0;
                  torch = merlon && sector % 6 == 0;
               }

               if (merlon) {
                  this.blocks.add(new ChunkWork.Block(x, t.top() + 1, z, ring));
                  this.blocks.add(new ChunkWork.Block(x, t.top() + 2, z, ring));
                  if (torch) {
                     this.blocks.add(new ChunkWork.Block(x, t.top() + 3, z, Material.TORCH));
                  }
               }
            }
         }
      }
   }

   /**
    * A stone tower's crown ring in order round it (LIST-41 1o.20): the blocks between radius r and r + 1 of its middle,
    * sorted by their angle, as {west edge, north edge, side, count, then each block's place in the ring or -1, x by z}.
    */
   static int[] crownRing(double tx, double tz, double r) {
      int ox = (int)Math.floor(tx - r - 2.0);
      int oz = (int)Math.floor(tz - r - 2.0);
      int side = (int)Math.ceil(2.0 * r + 5.0);
      List<int[]> cells = new ArrayList<>();
      for (int ax = 0; ax < side; ax++) {
         for (int az = 0; az < side; az++) {
            double d = Fast.hypot(ox + ax + 0.5 - tx, oz + az + 0.5 - tz);
            if (d > r && d <= r + 1.0) {
               cells.add(new int[]{ax, az});
            }
         }
      }

      cells.sort((a, b) -> {
         int by = Double.compare(Math.atan2(oz + a[1] + 0.5 - tz, ox + a[0] + 0.5 - tx), Math.atan2(oz + b[1] + 0.5 - tz, ox + b[0] + 0.5 - tx));
         return by != 0 ? by : Double.compare(Fast.hypot(ox + a[0] + 0.5 - tx, oz + a[1] + 0.5 - tz), Fast.hypot(ox + b[0] + 0.5 - tx, oz + b[1] + 0.5 - tz));
      });
      int[] out = new int[4 + side * side];
      java.util.Arrays.fill(out, 4, out.length, -1);
      out[0] = ox;
      out[1] = oz;
      out[2] = side;
      out[3] = cells.size();
      for (int k = 0; k < cells.size(); k++) {
         out[4 + cells.get(k)[0] * side + cells.get(k)[1]] = k;
      }

      return out;
   }

   /** A block's place in a crown ring ({@link #crownRing}), or -1 off it. */
   static int crownIndex(int[] ring, int x, int z) {
      int ax = x - ring[0];
      int az = z - ring[1];
      return ax < 0 || az < 0 || ax >= ring[2] || az >= ring[2] ? -1 : ring[4 + ax * ring[2] + az];
   }

   /**
    * Which run of a crown's crenels the ring's k-th of n blocks is in, merlons the even runs: an even number of runs
    * two blocks long, any spare blocks spread as runs of three (LIST-41 1o.20).
    */
   static int crownRun(int k, int n) {
      int runs = Math.max(4, n / 4 * 2);
      return (int)((long)k * runs / n);
   }

   /** Every how many runs a crown's merlon carries a torch: about four round the ring (0t.11). */
   static int crownTorchEvery(int n) {
      int runs = Math.max(4, n / 4 * 2);
      return Math.max(2, 2 * (int)Math.round(runs / 8.0));
   }

   /** A castle wall's outer face (0z.25): a roofed timber gallery, on a side facing into the town. */
   static final int GALLERY = 1;
   /** A castle wall's outer face (0z.25): a stone parapet on corbels, on a side that is the town's own outer wall. */
   static final int MACHICOLATED = 2;

   /** Each wall piece's castleSide, worked out once (so a stretch never changes kind halfway). */
   private final java.util.Map<WallLayout.Piece, Integer> castleSides = new java.util.IdentityHashMap<>();

   /** The wall piece, the place along the walls and whether it ends its run, of the last castle face found (hoarding). */
   private WallLayout.Piece hoardPiece;
   private int hoardAlong;
   private boolean hoardEnd;

   /**
    * The outer face of a castle's wall (the user's pick of 2026-11-05 for 0z.25, "full galleys on sides that doesnt have
    * settlement walls, stone machicolations on sides that are connected to settlement walls", on castle walls only; the
    * timber boxes on cities' and capitals' town walls, WB-3, are gone): 0 a piece that is not of a castle's stone wall;
    * GALLERY where its middle lies on the castle's gate side of its middle (the front half, toward the town); MACHICOLATED
    * on the back half, where the town's wall joins the castle's and makes it the town's ring. Decided from the castle's own
    * gate, not the town's outer wall: the game places every castle from its prebuilt template (and, later, its NBT), made
    * in a town of its own with no outer wall, so the template must carry the right faces into any town. Against each
    * town's own ring (the ground a few blocks out inside its outer wall or not) it agrees on 125 of 144 castle pieces in
    * eight test towns (CastleFacesTest.faceRuleProbe): every front and back side; some flank sides differ, where the town's
    * wall joins them partway along.
    */
   static int castleSide(WallLayout.Piece p, List<Castles> castles) {
      if (p.kind() != WallLayout.Kind.STONE || p.timber() > 0) {
         return 0;
      }

      double mx = (p.ax() + p.bx()) / 2.0;
      double mz = (p.az() + p.bz()) / 2.0;
      for (Castles c : castles) {
         if (Shapes.edge(mx, mz, c.line) >= p.half() + 1.5) {
            continue;
         }

         if (c.gate == null) {
            return square(p.bx() - p.ax(), p.bz() - p.az()) ? GALLERY : MACHICOLATED;
         }

         double[] m = Shapes.centre(c.line);
         // (The gallery on a wall square to the world only, the machicolations on a slanted one: the user, LIST-31 1c.1,
         // "these should only be on straight walls", a gallery stepping along a slanted wall.)
         return (mx - m[0]) * (c.gate[0] - m[0]) + (mz - m[1]) * (c.gate[1] - m[1]) > 0.0 && square(p.bx() - p.ax(), p.bz() - p.az()) ? GALLERY : MACHICOLATED;
      }

      return 0;
   }

   /** Whether a wall running (dx, dz) is square to the world: along x or z, within a block in twenty. */
   static boolean square(double dx, double dz) {
      return Math.min(Math.abs(dx), Math.abs(dz)) <= 0.05 * Math.max(Math.abs(dx), Math.abs(dz));
   }

   private int castleSide(WallLayout.Piece p) {
      return this.castleSides.computeIfAbsent(p, q -> castleSide(q, this.b.castles()));
   }

   /**
    * Whether a castle wall's face is clear for its gallery or parapet at block a along piece p (counted from its start):
    * on the piece, clear of its towers (their corbel rings) and of its gates; judged on the wall's middle line, so every
    * row across the wall agrees.
    */
   private boolean faceClear(WallLayout.Piece p, int a) {
      double len = Fast.hypot(p.bx() - p.ax(), p.bz() - p.az());
      if (a < 0 || a + 1 > len) {
         return false;
      }

      double sx = p.ax() + (p.bx() - p.ax()) * (a + 0.5) / len;
      double sz = p.az() + (p.bz() - p.az()) * (a + 0.5) / len;
      for (WallLayout.Tower tw : this.b.walls.towers) {
         if (Fast.hypot(sx - tw.x(), sz - tw.z()) <= tw.radius() + 3.0) {
            return false;
         }
      }

      for (WallLayout.Gate g : this.b.walls.gates) {
         if (Fast.hypot(sx - g.x(), sz - g.z()) <= g.half() + 4.0) {
            return false;
         }
      }

      // (Nor where another wall, the town's, runs into it between its towers: the battlements go on there as before; nor
      // where it stops at a river, BR-12.)
      for (WallLayout.Piece q : this.b.walls.pieces) {
         if (q != p && this.castleSide(q) == 0 && segment(sx, sz, q.ax(), q.az(), q.bx(), q.bz()) <= p.half() + q.half() + 2.0) {
            return false;
         }
      }

      return !this.real.river((int)Math.floor(sx), (int)Math.floor(sz)) && !this.gatehouse(sx, sz) && !this.beforeGate(sx, sz) && this.gateOpening(sx, sz) == 0;
   }

   /**
    * A castle wall's outer face at block (x, z) (0z.25), worked out from the plan so every chunk agrees, by the row across
    * the wall: 1 its outer row (the battlements give way to the gallery or the parapet), 5 the row inside that (under
    * the gallery's roof), 2, 3 and 4 one, two and three blocks out past its face; 0 none (not a castle's wall, or by a
    * tower or a gate). The piece, the place along the walls and whether it is a run's end are kept (hoardPiece,
    * hoardAlong, hoardEnd).
    */
   private int hoarding(int x, int z) {
      double px = x + 0.5;
      double pz = z + 0.5;
      // (In the world a castle placed from its template (CastleWalls.prebuilt()) carries its own wall's faces on the ground it
      // owns: none of the world's beside it, where they stood loose by a city's or capital's own curtain.)
      for (Castles c : this.b.castles()) {
         if (c.template != null && Shapes.edge(px, pz, c.line) <= 8.0 && !c.owns(x, z)) {
            return 0;
         }
      }

      for (WallLayout.Piece p : this.b.walls.pieces) {
         if (Math.min(p.ax(), p.bx()) > px + 6 || Math.max(p.ax(), p.bx()) < px - 6 || Math.min(p.az(), p.bz()) > pz + 6
            || Math.max(p.az(), p.bz()) < pz - 6) {
            continue;
         }

         int kind = this.castleSide(p);
         if (kind == 0) {
            continue;
         }

         double dx = p.bx() - p.ax();
         double dz = p.bz() - p.az();
         double len2 = dx * dx + dz * dz;
         if (len2 < 4.0) {
            continue;
         }

         double t = ((px - p.ax()) * dx + (pz - p.az()) * dz) / len2;
         if (t < 0.0 || t > 1.0) {
            continue;
         }

         double side = (px - p.ax() - dx * t) * p.ox() + (pz - p.az() - dz * t) * p.oz();
         double h = p.half();
         int code = side <= h - 2.0 ? 0 : side <= h - 1.0 ? 5 : side <= h + 0.25 ? 1 : side <= h + 1.25 ? 2 : side <= h + 2.25 ? 3 : side <= h + 3.25 ? 4 : 0;
         if (code == 0 || kind == MACHICOLATED && code != 1 && code != 2) {
            continue;
         }

         int a = (int)Math.floor(t * Math.sqrt(len2));
         if (!this.faceClear(p, a)) {
            continue;
         }

         this.hoardPiece = p;
         this.hoardAlong = (int)Math.floor(p.along()) + a;
         this.hoardEnd = !this.faceClear(p, a - 1) || !this.faceClear(p, a + 1);
         return code;
      }

      return 0;
   }

   /**
    * The castle wall's face off the wall (0z.25; the options sheet `docs/previews/hoarding-options.png`, the user's A and
    * D). A gallery (A, after Carcassonne's): its floor of planks a block out, level with the walk, on beams every other
    * block (a brace under each), a shut trapdoor for a drop hole every fourth; two out its skin, two high, a post every
    * third block and an arrow loop (a fence) between, a beam along its top, closed at the run's ends; a lean-to roof from
    * three out (the eave) back over the walk; a lantern under it every eighth block. A corbelled parapet (D, after
    * Pierrefonds'): a block out, stone corbels every other block (two upside-down stairs and a block) carrying the parapet,
    * a merlon over each corbel, the gaps between them open below.
    */
   private void hoardings() {
      for (int lx = 0; lx < 16; lx++) {
         for (int lz = 0; lz < 16; lz++) {
            int x = this.x0 + lx;
            int z = this.z0 + lz;
            int c = lx * 16 + lz;
            if (this.kind[c] == WALL) {
               continue;
            }

            int code = this.hoarding(x, z);
            if (code < 2 || code > 4) {
               continue;
            }

            WallLayout.Piece p = this.hoardPiece;
            int top = p.top();
            int a = this.hoardAlong;
            boolean end = this.hoardEnd;
            int in = facing(-p.ox(), -p.oz());
            int out = facing(p.ox(), p.oz());
            // The rim along the castle wall's foot (1a.49): a plinth of dark stone stairs sloping out from it, on open
            // ground only (not on a street, a plot, a field or in the water).
            if (code == 2 && (this.kind[c] == NONE || this.kind[c] == EASED) && !this.wet(c, x, z)) {
               int ground = this.kind[c] != NONE ? this.y[c] : this.real.ground(x, z);
               if (ground + 1 < top - 3) {
                  this.blocks.add(new ChunkWork.Block(x, ground + 1, z, Material.WALL_DARK, Material.Shape.STAIRS, in));
               }
            }

            if (this.castleSide(p) == MACHICOLATED) {
               boolean corbel = Math.floorMod(a, 2) == 0;
               if (corbel) {
                  this.blocks.add(new ChunkWork.Block(x, top - 2, z, Material.WALL_DARK, Material.Shape.STAIRS_TOP, in));
                  this.blocks.add(new ChunkWork.Block(x, top - 1, z, Material.WALL_DARK, Material.Shape.STAIRS_TOP, in));
                  this.blocks.add(new ChunkWork.Block(x, top, z, Material.WALL_DARK));
               }

               this.blocks.add(new ChunkWork.Block(x, top + 1, z, Material.WALL_DARK));
               if (corbel) {
                  this.blocks.add(new ChunkWork.Block(x, top + 2, z, Material.WALL_DARK));
               }

               // (A torch on the battlements every TORCH_EVERY blocks, as on the town's walls, 0t.11.)
               if (Math.floorMod(a, TORCH_EVERY) == 0) {
                  this.blocks.add(new ChunkWork.Block(x, top + (corbel ? 3 : 2), z, Material.TORCH));
               }

               continue;
            }

            boolean beam = Math.floorMod(a, 2) == 0;
            if (code == 2) {
               if (beam) {
                  this.blocks.add(new ChunkWork.Block(x, top - 2, z, Material.BEAM, Material.Shape.STAIRS_TOP, in));
                  this.blocks.add(new ChunkWork.Block(x, top - 1, z, Material.BEAM, Material.Shape.FULL, out));
               }

               this.blocks.add(Math.floorMod(a, 4) == 3 ? new ChunkWork.Block(x, top, z, Material.SHUTTER, Material.Shape.FULL, in)
                  : new ChunkWork.Block(x, top, z, Material.TIMBER));
               if (end) {
                  this.blocks.add(new ChunkWork.Block(x, top + 1, z, Material.TIMBER));
                  this.blocks.add(new ChunkWork.Block(x, top + 2, z, Material.TIMBER));
               } else if (Math.floorMod(a, 8) == 4) {
                  this.blocks.add(new ChunkWork.Block(x, top + 4, z, Material.LANTERN_HANGING));
               }

               this.blocks.add(new ChunkWork.Block(x, top + 5, z, Material.BEAM, Material.Shape.STAIRS, in));
            } else if (code == 3) {
               if (beam) {
                  this.blocks.add(new ChunkWork.Block(x, top - 1, z, Material.BEAM, Material.Shape.FULL, out));
               }

               boolean post = end || Math.floorMod(a, 3) == 0;
               this.blocks.add(new ChunkWork.Block(x, top, z, Material.TIMBER));
               // (The arrow loop at a guard's head, the second block over the floor: LIST-31 1c.4, "the holes should be on
               // second block so guards can shoot".)
               this.blocks.add(new ChunkWork.Block(x, top + 1, z, post ? Material.TIMBER_POST : Material.TIMBER));
               this.blocks.add(new ChunkWork.Block(x, top + 2, z, post ? Material.TIMBER_POST : Math.floorMod(a, 3) == 2 ? Material.TIMBER_RAIL : Material.TIMBER));
               this.blocks.add(new ChunkWork.Block(x, top + 3, z, Material.BEAM, Material.Shape.FULL, facing(p.bx() - p.ax(), p.bz() - p.az())));
               this.blocks.add(new ChunkWork.Block(x, top + 4, z, Material.BEAM, Material.Shape.STAIRS, in));
            } else {
               this.blocks.add(new ChunkWork.Block(x, top + 3, z, Material.BEAM, Material.Shape.STAIRS, in));
            }
         }
      }
   }

   /** A bartizan: its middle, the walk's height there and its radius (blocks). */
   private record Bartizan(double x, double z, int top) {
   }

   /** A bartizan's radius (blocks): about three across. */
   static final double BARTIZAN_R = 1.6;
   /** A stretch of wall at least this long (blocks) has a bartizan midway when no tower is near. */
   static final double BARTIZAN_STRETCH = 28.0;

   private List<Bartizan> bartizanList;

   /**
    * The bartizans (the user's pick WB-4, 2026-10-17: small turrets corbelled out at a wall's corners, docs/WALLS.md §6):
    * where two stone pieces of a town's or castle's wall meet turning inward by 12 degrees or more (a salient corner)
    * with no tower within its radius and four blocks, one stands out past the corner; and, as the planner puts a tower at
    * nearly every corner, one midway along a stretch of BARTIZAN_STRETCH blocks or more, twelve or more from any tower.
    */
   private List<Bartizan> bartizans0() {
      if (this.bartizanList != null) {
         return this.bartizanList;
      }

      List<Bartizan> out = new ArrayList<>();
      List<WallLayout.Piece> all = this.b.walls.pieces;
      for (WallLayout.Piece p : all) {
         // (None on a castle's wall: its gallery or corbelled parapet runs from tower to tower, 0z.25.)
         if (p.kind() != WallLayout.Kind.STONE || Math.abs(p.bx() - this.x0 - 8) > 60 || Math.abs(p.bz() - this.z0 - 8) > 60 || this.castleSide(p) != 0) {
            continue;
         }

         // Midway along a long stretch.
         double length = Fast.hypot(p.bx() - p.ax(), p.bz() - p.az());
         if (length >= BARTIZAN_STRETCH && p.timber() == 0) {
            double cx = (p.ax() + p.bx()) / 2.0 + p.ox() * (p.half() + 1.2);
            double cz = (p.az() + p.bz()) / 2.0 + p.oz() * (p.half() + 1.2);
            boolean clear = true;
            for (WallLayout.Tower tw : this.b.walls.towers) {
               clear &= Fast.hypot(cx - tw.x(), cz - tw.z()) > tw.radius() + 12.0;
            }

            for (WallLayout.Gate g : this.b.walls.gates) {
               clear &= Fast.hypot(cx - g.x(), cz - g.z()) > g.half() + 8.0;
            }

            if (clear) {
               out.add(new Bartizan(cx, cz, p.top()));
            }
         }

         for (WallLayout.Piece q : all) {
            if (q == p || q.kind() != WallLayout.Kind.STONE || Fast.hypot(q.ax() - p.bx(), q.az() - p.bz()) > 0.75 || this.castleSide(q) != 0) {
               continue;
            }

            double pl = Fast.hypot(p.bx() - p.ax(), p.bz() - p.az());
            double ql = Fast.hypot(q.bx() - q.ax(), q.bz() - q.az());
            if (pl < 3.0 || ql < 3.0) {
               continue;
            }

            double pdx = (p.bx() - p.ax()) / pl;
            double pdz = (p.bz() - p.az()) / pl;
            double qdx = (q.bx() - q.ax()) / ql;
            double qdz = (q.bz() - q.az()) / ql;
            // (A salient corner: the next piece turns away from the outside, by 30 degrees or more.)
            if (pdx * qdx + pdz * qdz > Math.cos(Math.toRadians(12.0)) || qdx * p.ox() + qdz * p.oz() >= 0.0) {
               continue;
            }

            double nx = p.ox() + q.ox();
            double nz = p.oz() + q.oz();
            double nl = Fast.hypot(nx, nz);
            if (nl < 1e-6) {
               continue;
            }

            double half = Math.max(p.half(), q.half());
            double cx = p.bx() + nx / nl * (half + 1.2);
            double cz = p.bz() + nz / nl * (half + 1.2);
            boolean clear = true;
            for (WallLayout.Tower tw : this.b.walls.towers) {
               clear &= Fast.hypot(cx - tw.x(), cz - tw.z()) > tw.radius() + BARTIZAN_R + 4.0;
            }

            for (WallLayout.Gate g : this.b.walls.gates) {
               clear &= Fast.hypot(cx - g.x(), cz - g.z()) > g.half() + 8.0;
            }

            if (clear) {
               out.add(new Bartizan(cx, cz, Math.min(p.top(), q.top())));
            }
         }
      }

      this.bartizanList = out;
      return out;
   }

   /** The bartizan whose round takes block (x, z), or null. */
   private Bartizan bartizan(int x, int z) {
      for (Bartizan t : this.bartizans0()) {
         if (Fast.hypot(x + 0.5 - t.x(), z + 0.5 - t.z()) <= BARTIZAN_R) {
            return t;
         }
      }

      return null;
   }

   /**
    * The bartizans' blocks (WB-4) off the wall: a ring of corbels (upside-down stairs, their thick side in) three under
    * the walk, the shell of the walls' dark stone from there up two over the walk, a slit at eye height in its outer
    * face, a floor level with the walk inside it, and a pointed roof of dark stairs with a finial.
    */
   private void bartizans() {
      for (int lx = 0; lx < 16; lx++) {
         for (int lz = 0; lz < 16; lz++) {
            int x = this.x0 + lx;
            int z = this.z0 + lz;
            int c = lx * 16 + lz;
            Bartizan t = this.bartizan(x, z);
            if (t == null || this.kind[c] == WALL) {
               continue;
            }

            double d = Fast.hypot(x + 0.5 - t.x(), z + 0.5 - t.z());
            int in = facing(t.x() - x - 0.5, t.z() - z - 0.5);
            int top = t.top();
            this.blocks.add(new ChunkWork.Block(x, top - 3, z, Material.WALL_DARK, Material.Shape.STAIRS_TOP, in));
            boolean shell = d > 0.75;
            for (int k = top - 2; k <= top + 2; k++) {
               boolean slit = shell && k == top + 2 - 1 && Math.floorMod(x + z, 3) == 0;
               if (k == top || shell && !slit) {
                  this.blocks.add(new ChunkWork.Block(x, k, z, Material.WALL_DARK));
               }
            }

            this.blocks.add(new ChunkWork.Block(x, top + 3, z, Material.ROOF_DARK, shell ? Material.Shape.STAIRS : Material.Shape.FULL, shell ? in : -1));
            if (!shell) {
               this.blocks.add(new ChunkWork.Block(x, top + 4, z, Material.ROOF_DARK));
               this.blocks.add(new ChunkWork.Block(x, top + 5, z, Material.ROOF_FINIAL));
            }
         }
      }
   }

   /**
    * The towers' pointed roofs (the user, 2026-10-13: "better roofs on gate towers like settlement 1.0"): hollow, a
    * course of stairs a block narrower every block up, reaching a block past the battlements, a block at the peak and
    * a spire on it; open under it (a lookout).
    */
   private void roofs() {
      for (WallLayout.Tower t : this.towers()) {
         double r0 = t.radius() + (t.radius() >= 2.5 ? 1.6 : 0.6);
         // (Every chunk the eaves reach: user, 2026-10-14, "some of the wall tower roofs have missing blocks": the
         // towers were taken by their own radius and a block, the eaves reach further.)
         if (!t.roof() || t.x() + r0 + 1 < this.x0 || t.x() - r0 - 1 > this.x0 + 16 || t.z() + r0 + 1 < this.z0 || t.z() - r0 - 1 > this.z0 + 16) {
            continue;
         }

         // (1m.66: a hot town's towers flat-topped, their battlements open; a castle's keep their castle's roofs.)
         boolean flat = this.flatTop(t);
         int base = t.top() + 3;
         // (A snow settlement's towers twice as steep, two blocks up a course, as the castles' (the user's 29th list,
         // 1a.21: "snow settlement wall towers should also get the taller and sharper roofs"); the peak one block, the
         // fences over it.)
         int rise = this.b.style.climate() == Style.Climate.COLD && !this.pillager ? 2 : 1;
         for (int lx = 0; lx < 16; lx++) {
            for (int lz = 0; lz < 16; lz++) {
               int x = this.x0 + lx;
               int z = this.z0 + lz;
               double d = Fast.hypot(x + 0.5 - t.x(), z + 0.5 - t.z());
               if (d > r0 || flat) {
                  continue;
               }

               // The course this block is on: the ring between r0 - l - 1 and r0 - l out from the middle.
               int l = (int)Math.floor(r0 - d);
               // (The castle's towers, its gatehouse's too, roofed as the castle: R-5, then PN-3 and the user's word of
               // 2026-10-28, "roofs of wallside structures of a desert castle should follow the roof pallete".)
               Material castle = this.castleRoofing(t);
               boolean gatehouse = this.gatehouse(t.x(), t.z());
               Material roof = gatehouse && castle != null ? castle : this.castleTower(t) ? this.castleRoof(t) : gatehouse ? Material.ROOF_DARK : Material.ROOF;
               int in = facing(t.x() - x - 0.5, t.z() - z - 0.5);
               if (r0 - l <= 1.0) {
                  this.blocks.add(new ChunkWork.Block(x, base + l * rise, z, roof));
               } else if (rise == 1) {
                  this.blocks.add(new ChunkWork.Block(x, base + l, z, roof, Material.Shape.STAIRS, in));
               } else {
                  // (Each course a block under a stair; the eave's lowest a stair too.)
                  this.blocks.add(l == 0 ? new ChunkWork.Block(x, base, z, roof, Material.Shape.STAIRS, in) : new ChunkWork.Block(x, base + 2 * l, z, roof));
                  this.blocks.add(new ChunkWork.Block(x, base + 2 * l + 1, z, roof, Material.Shape.STAIRS, in));
               }
            }
         }

         int mx = (int)Math.floor(t.x());
         int mz = (int)Math.floor(t.z());
         // (A flat top's pole stands on its deck, beside the ladder's hatch if that is in the middle.)
         Hollow hatch = flat ? this.hollow(t) : null;
         if (hatch != null && hatch.ladderX() == mx && hatch.ladderZ() == mz) {
            mx += hatch.ladderX() >= t.x() ? -1 : 1;
         }

         int c = this.index(mx, mz);
         if (c >= 0 && !this.wet(c, mx, mz)) {
            int peak = flat ? t.top() : base + (int)Math.floor(r0 - Fast.hypot(mx + 0.5 - t.x(), mz + 0.5 - t.z())) * rise;
            this.blocks.add(new ChunkWork.Block(mx, peak + 1, mz, Material.ROOF_FINIAL));
            this.blocks.add(new ChunkWork.Block(mx, peak + 2, mz, Material.ROOF_FINIAL));
         }

         // A flag on the spire of a big tower (user, 2026-10-14: "all major towers in a large settlement should get a
         // flag on top of the roof, the settlement should use the same flag for everything", then "the flag above the
         // towers should be a Minecraft build of a flag shape"): the pole three fences higher, the cloth of the
         // settlement's own colour (its sigil comes with M7's realms) three long and two high, every flag of the
         // settlement flying the same way. (Drawn in each chunk it reaches, so the cloth is whole across chunk edges.)
         if (t.radius() >= 2.5 && !this.real.water(mx, mz)) {
            int peak = flat ? t.top() : base + (int)Math.floor(r0 - Fast.hypot(mx + 0.5 - t.x(), mz + 0.5 - t.z())) * rise;
            if (c >= 0) {
               for (int k = peak + 3; k <= peak + 5; k++) {
                  this.blocks.add(new ChunkWork.Block(mx, k, mz, Material.ROOF_FINIAL));
               }
            }

            int wind = Math.floorMod(this.colour() * 7 + 3, 4);
            int fx = wind == 1 ? 1 : wind == 3 ? -1 : 0;
            int fz = wind == 2 ? 1 : wind == 0 ? -1 : 0;
            boolean dry = true; // (no cloth over water: a tower on the bank flies none)
            for (int d = 1; d <= 3; d++) {
               dry &= !this.real.water(mx + fx * d, mz + fz * d);
            }

            // (A pillagers' site flies no flag, only the raid captain's banner hung from the pole's top: the 29th list's
            // 1a.50, "no flags on top of pillager structures, only ominous banner".)
            if (this.pillager) {
               if (dry && this.index(mx + fx, mz + fz) >= 0) {
                  this.blocks.add(new ChunkWork.Block(mx + fx, peak + 5, mz + fz, Material.OMINOUS_BANNER, Material.Shape.FULL, wind));
               }

               dry = false;
            }

            for (int d = 1; d <= 3 && dry; d++) {
               if (this.index(mx + fx * d, mz + fz * d) >= 0) {
                  for (int k = peak + 4; k <= peak + 5; k++) {
                     this.blocks.add(new ChunkWork.Block(mx + fx * d, k, mz + fz * d, Material.FLAG_CLOTH, Material.Shape.FULL, this.colour()));
                  }
               }
            }
         }
      }
   }

   /** The settlement's own colour (a dye's id, 0-15): its flags and banners. */
   private int colour() {
      // (The templates' export flies its own lord colour, so the world can find and recolour the lord's cloth.)
      Integer export = Castles.EXPORT_COLOUR.get();
      return export != null ? export : Castles.colour(this.plan);
   }

   /**
    * A banner of the settlement's colour on the outer face of each stone gate's towers, two below the tower's top
    * (user, 2026-10-14: "flags of the nation on the walls of gate towers"). The face: from the tower's middle the way
    * out of the town, the first block clear of the tower; the banner hangs on the tower block behind it (none over
    * water: a tower on the bank).
    */
   private void banners() {
      for (WallLayout.Tower t : this.towers()) {
         if (t.kind() != WallLayout.Kind.STONE || !this.gatehouse(t.x(), t.z())) {
            continue;
         }

         WallLayout.Gate g = null;
         double near = Double.MAX_VALUE;
         for (WallLayout.Gate q : this.b.walls.gates) {
            double d = Fast.hypot(q.x() - t.x(), q.z() - t.z());
            if (q.kind() == WallLayout.Kind.STONE && d < near) {
               near = d;
               g = q;
            }
         }

         if (g == null) {
            continue;
         }

         // The gate's normal, turned away from the town's middle.
         double nx = -g.dz();
         double nz = g.dx();
         if (nx * (g.x() - this.plan.centreX()) + nz * (g.z() - this.plan.centreZ()) < 0.0) {
            nx = -nx;
            nz = -nz;
         }

         int out = facing(nx, nz);
         int sx = out == 1 ? 1 : out == 3 ? -1 : 0;
         int sz = out == 2 ? 1 : out == 0 ? -1 : 0;
         // Three banners side by side, a flag three wide (user, 2026-10-14: "slightly bigger flags on gate walls"; the
         // realm's own flag comes with M7), each in the first block clear of the shell in its own row.
         int mx = (int)Math.floor(t.x());
         int mz = (int)Math.floor(t.z());
         for (int o = -1; o <= 1; o++) {
            int cx = mx + Math.abs(sz) * o;
            int cz = mz + Math.abs(sx) * o;
            for (int s = 1; s <= 8; s++) {
               int bx = cx + sx * s;
               int bz = cz + sz * s;
               if (Fast.hypot(bx + 0.5 - t.x(), bz + 0.5 - t.z()) > t.radius()) {
                  boolean backed = Fast.hypot(bx - sx + 0.5 - t.x(), bz - sz + 0.5 - t.z()) <= t.radius();
                  // (A pillagers' site's: the raid captain's banners, 1a.50.)
                  if (this.index(bx, bz) >= 0 && s > 1 && backed && !this.wet(this.index(bx, bz), bx, bz)) {
                     this.blocks.add(this.pillager ? new ChunkWork.Block(bx, t.top() - 2, bz, Material.OMINOUS_BANNER, Material.Shape.FULL, out)
                        : new ChunkWork.Block(bx, t.top() - 2, bz, Material.WALL_BANNER, Material.Shape.FULL, this.colour() * 4 + out));
                  }

                  break;
               }
            }
         }
      }
   }

   /**
    * Within a stone gatehouse (user, 2026-10-14: "the gate wall segments should be darker in color, including the
    * roofs"): the gate's own stretch of wall and its two towers, which stand a tower's width either side of the
    * opening (`WallLayout`: at half + radius, radius up to the wall's half thickness + 2).
    */
   /** A garden lot's pieces a door path across it takes off (its benches, water butt, gate and crops): 1a.8. */
   private static final java.util.Set<Material> LOT_GARDEN_OFF = java.util.EnumSet.of(Material.STAIR_WOOD, Material.BARREL, Material.CROP, Material.BALCONY_GATE);

   /** A garden's and the spare ground's own pieces (1a.8). */
   private static final java.util.Set<Material> LOT_GARDEN_MINE = java.util.EnumSet.of(Material.BUSH, Material.CROP, Material.STAIR_WOOD, Material.BARREL,
      Material.FIELD_FENCE, Material.BALCONY_GATE, Material.GARDEN_PLANT);

   /** Whether block x, z is within `reach` of a template's box set in this chunk. */
   private boolean nearTemplate(int x, int z, int reach) {
      for (ChunkWork.Template t : this.templates) {
         int w = t.prebuilt() ? t.w() : t.size();
         int d = t.prebuilt() ? t.d() : t.size();
         if (x >= t.x() - reach && x < t.x() + w + reach && z >= t.z() - reach && z < t.z() + d + reach) {
            return true;
         }
      }

      return false;
   }

   /**
    * 1m.24: a croft keeps a block clear of what else stands on its lot (a house's backyard, Yard: its pen, sty, woodpile,
    * coop; a template's box): there its ground stays grass, its crop taken off.
    */
   private void croftClear() {
      java.util.Set<Long> taken = new java.util.HashSet<>();
      for (ChunkWork.Block k : this.blocks) {
         int c = this.index(k.x(), k.z());
         if (k.material() != Material.CROP && k.material() != Material.HAY && c >= 0 && k.y() >= this.y[c] && k.y() <= this.y[c] + 3) {
            taken.add(((long)k.x() << 32) ^ (k.z() & 0xffffffffL));
         }
      }

      java.util.Set<Integer> cleared = new java.util.HashSet<>();
      for (int lx = 0; lx < 16; lx++) {
         for (int lz = 0; lz < 16; lz++) {
            int c = lx * 16 + lz;
            int x = this.x0 + lx;
            int z = this.z0 + lz;
            if (this.pcroft[(lx + 1) * 18 + lz + 1] == null || this.kind[c] != LOT) {
               continue;
            }

            // (1o.1: not round a windmill's template box, the crops run up to its walls' 1-block edge, Prebuilt.nearBase, laid in croft.)
            boolean near = !this.pcroftMill[(lx + 1) * 18 + lz + 1] && this.nearTemplate(x, z, 1);
            for (int dx = -1; dx <= 1 && !near; dx++) {
               for (int dz = -1; dz <= 1 && !near; dz++) {
                  near = taken.contains(((long)(x + dx) << 32) ^ ((z + dz) & 0xffffffffL));
               }
            }

            // (Never over a door path the pass laid: a windmill's lot sown up to its 1-block edge, 1o.1, put its way in by the
            // template's door, and the path went back to grass, DoorPathTest.)
            if (near && !this.pathed.contains(c)) {
               this.top[c] = Material.GRASS;
               cleared.add(c);
            }
         }
      }

      this.blocks.removeIf(k -> {
         int c = this.index(k.x(), k.z());
         return c >= 0 && cleared.contains(c) && (k.material() == Material.CROP || k.material() == Material.HAY) && k.y() > this.y[c] && k.y() <= this.y[c] + 2;
      });
   }

   /** How far a house's croft keeps from the house and its sheds, from its lot's front and from its lot's edge (1m.24). */
   static final double CROFT_HOUSE = 3.0;
   static final double CROFT_FRONT = 4.0;
   static final double CROFT_EDGE = 1.0;
   /**
    * A farmstead's yard (blocks) round what its template built, the rest of its lot fields (1m.79, the user's pick A of
    * 2026-11-23, docs/picks/shepherd-lot-2026-11-23.json).
    */
   static final double FARM_YARD = 2.0;
   /** 1o.1: the grass edge (blocks) a windmill keeps round its walls, the rest of its lot sown right up to the lot's edge (the user's pick "Crops up to the mill", 2026-12-01, docs/picks/windmill-fields-2026-12-01.json; no FARM_YARD for windmills). */
   static final int MILL_APRON = 1;
   /** 1o.1: per-thread switch for tests and renders (on in the world): a windmill's lot sown like the ring's fields. */
   static final ThreadLocal<Boolean> MILL_SOWN = ThreadLocal.withInitial(() -> true);
   /**
    * The landmarks sown round the template they got, FARM_YARD off it, a field of their own where none lies beside them:
    * the farmsteads (1m.79) and the windmills (1m.80, the user's screenshot of 2026-11-20 at -202137, 545968: "widnmills
    * are still taking alot of space around them, i told u to add fields around them"; a mill's lot is cut for the square
    * of its biggest form and MILL_OWN round it, and CROFT_HOUSE off that square left it all grass).
    */
   static final java.util.Set<String> FARM_YARDS = java.util.Set.of("farmer", "shepherd", "windmill");
   /** The lots whose spare ground by the fields is sown (1m.24): plain buildings, and the farm landmarks (1m.6 too: windmills). */
   static final java.util.Set<String> CROFT_USES = java.util.Set.of("house", "shop", "workshop", "warehouse", "yard", "vacant");
   static final java.util.Set<String> CROFT_LANDMARKS = java.util.Set.of("farmer", "shepherd", "stable", "granary", "windmill", "smokehouse");

   /**
    * 1m.24 (the user's screenshot of 2026-11-19, market town 39: "theres too much empty space around these farm filed relared
    * structures, trim them, the field should be much closer to the structure"; YardProbe: house lots by the fields about 70%
    * lawn; their pick "let the rest be used for the farm fields", docs/picks/yards-by-fields-2026-11-19.json): the field
    * whose crop block (px, pz) of house lot p grows, where the lot lies by a field and the block is CROFT_HOUSE or more from
    * the house and its sheds, CROFT_FRONT or more from the lot's front and CROFT_EDGE in from its edge; else null. From the
    * plan alone: both chunks at a border agree.
    */
   private CityPlan.Plot croft(int p, CityPlan.Plot plot, double px, double pz) {
      if (!(plot.landmark() == null ? CROFT_USES.contains(plot.use()) : CROFT_LANDMARKS.contains(plot.landmark())) || plot.footprint() == null
         || "castle".equals(plot.ward()) || "camp".equals(plot.ward())
         || this.b.onRamp(p) || Shapes.edge(px, pz, plot.outline()) < CROFT_EDGE) {
         return null;
      }

      // 1m.79 (the user's pick A of 2026-11-23): a farmstead, the farmer's or the shepherd's, keeps FARM_YARD round what its
      // template built, not CROFT_HOUSE round the footprint cut for its biggest form (a cottage on the farmstead's square
      // left two thirds of its lot bare grass, FarmsteadFieldsTest: 11% of it sown), and is sown with no field beside it
      // too, a field of its own.
      Prebuilt.Placed farm = plot.landmark() != null && FARM_YARDS.contains(plot.landmark()) && Prebuilt.has(plot.landmark())
         ? LandmarkLayout.placed(this.b, p, plot, this::around) : null;
      if (farm != null && MILL_SOWN.get() && "windmill".equals(plot.landmark())) {
         // 1o.1 (the user: "these fieldsaroun dthe wind mills looks soo mediocre, so add bigger fields(the ones we put around
         // settlement)"; a mill stood in a grass yard the size of its template's box with one thin sown strip beside it): the
         // whole lot is sown like the settlement's own fields (field(), the ring's strips, crops and water), kept off only
         // MILL_APRON blocks round the mill's walls; its way in (LandmarkLayout.emit) is laid over the crop.
         if (Prebuilt.nearBase(farm.entry(), farm.turns(), farm.x(), farm.z(), (int)Math.floor(px), (int)Math.floor(pz), MILL_APRON)) {
            return null;
         }
      } else if (farm != null) {
         double dx = Math.max(0.0, Math.max(farm.x() - px, px - (farm.x() + farm.w())));
         double dz = Math.max(0.0, Math.max(farm.z() - pz, pz - (farm.z() + farm.d())));
         if (Math.max(dx, dz) < FARM_YARD + 0.5) {
            return null;
         }
      } else if (Shapes.inside(plot.footprint(), px, pz) || Shapes.edge(px, pz, plot.footprint()) < CROFT_HOUSE) {
         return null;
      }

      if (plot.sheds() != null) {
         for (List<double[]> s : plot.sheds()) {
            if (Shapes.inside(s, px, pz) || Shapes.edge(px, pz, s) < CROFT_HOUSE) {
               return null;
            }
         }
      }

      if (plot.front() != null && plot.front().size() >= 2 && Shapes.polyline(px, pz, plot.front()) < CROFT_FRONT) {
         return null;
      }

      // (A farmstead's own crop, the plan's grain, where the field beside it is none, or a honey farm or a cocoa grove,
      // whose ground is grass: its ground ploughed.)
      CityPlan.Plot field = this.croftField(p, plot);
      if (farm != null && (field == null || this.cropKind(field) == Material.CROP_HIVE || this.cropKind(field) == Material.CROP_COCOA)) {
         return plot;
      }

      return field;
   }

   /** The field beside house lot p (a corner of the lot within four blocks of it, the nearest), planned once (BuildPlan.crofts). */
   private CityPlan.Plot croftField(int p, CityPlan.Plot plot) {
      return this.b.crofts.computeIfAbsent(p, k -> {
         CityPlan.Plot best = null;
         double near = 4.0;
         for (double[] v : plot.outline()) {
            for (int f : this.b.plots(Math.floorDiv((int)Math.floor(v[0]), 16), Math.floorDiv((int)Math.floor(v[1]), 16))) {
               CityPlan.Plot field = this.plan.plots().get(f);
               if (!"field".equals(field.use())) {
                  continue;
               }

               double d = Shapes.inside(field.outline(), v[0], v[1]) ? 0.0 : Shapes.edge(v[0], v[1], field.outline());
               if (d < near) {
                  near = d;
                  best = field;
               }
            }
         }

         return java.util.Optional.ofNullable(best);
      }).orElse(null);
   }

   /** A lot's spare ground (1a.8 step 2), laid out once for the plan (with the garden lots', keyed -1 - plot). */
   private LotGarden spareGround(int p) {
      return this.b.lotGardens.computeIfAbsent(-1 - p, k -> LotGarden.spare(this.plan.plots().get(p), this.b.style.climate()));
   }

   /** A garden lot's garden (1a.8), laid out once for the plan. */
   private LotGarden lotGarden(int p) {
      return this.b.lotGardens.computeIfAbsent(p, k -> LotGarden.of(this.plan.plots().get(k), this.b.style.climate()));
   }

   /**
    * A garden lot's blocks on block x, z (its ground at y; 1a.8, LotGarden): the pleasure garden's hedge two high, its box
    * and clipped bushes, flower beds and benches; the kitchen garden's fence and gate, its roots on their rows and its
    * water butt; the orchard's long grass and flowers; and the trees, real Minecraft trees (plant).
    */
   private void lotGardenBlocks(int x, int z, int y, LotGarden g, boolean hedge) {
      int from = this.blocks.size();
      if (hedge && this.wallGap(x + 0.5, z + 0.5) >= 1.5) {
         // (The hedge between lots: two high, as round a rich yard.)
         this.put(x, y + 1, z, Material.BUSH, Material.Shape.FULL, -1);
         this.put(x, y + 2, z, Material.BUSH, Material.Shape.FULL, -1);
      } else {
         this.lotGardenPieces(x, z, y, g);
      }

      this.lotMine.addAll(this.blocks.subList(from, this.blocks.size()));
   }

   /**
    * Whether block x, z (border grid index gp) of a garden lot's or spare ground's plot p is on its hedge (1a.8 step 3,
    * the user's pick "Hedges on lot edges"): its outer ring, where another lot is across at the same height. Not
    * a street's edge; not between two houses' lots (their yards' boundary, Yard B-10); not along a full kitchen or
    * pleasure garden (its own fence or hedge); and between two dressed lots only from the lower-numbered one, so there is
    * one. A full kitchen or pleasure garden has its own.
    */
   private boolean lotHedge(int x, int z, int gp, int p) {
      CityPlan.Plot plot = this.plan.plots().get(p);
      boolean open = this.plgarden[gp] < 0 || !this.lotGarden(p).full || this.lotGarden(p).kind == LotGarden.ORCHARD;
      if (!open || Shapes.edge(x + 0.5, z + 0.5, plot.outline()) >= 1.0) {
         return false;
      }

      // (The user's 1j.36, 2026-11-14: "the hedges that are filling housing structures look wierd, they should follow the area
      // boundary, and shouldnt be just strips": where the lot is a narrow sliver, its two edges lie 2 apart and both would
      // be hedged, a pair of parallel strips across the whole lot. No hedge there: it needs room inside, at least three of
      // the eight ways out from it, 3.5 blocks, still in the lot.)
      if (!Shapes.roomInside(plot.outline(), x + 0.5, z + 0.5)) {
         return false;
      }

      boolean house = Houses.builds(plot);
      boolean walled = this.outerWall != null;
      for (int[] d : new int[][]{{0, -1}, {1, 0}, {0, 1}, {-1, 0}}) {
         int q = this.owner(x + d[0], z + d[1]);
         int n = gp + d[0] * 18 + d[1];
         if (q < 0 || q == p || this.pkind[n] != LOT || this.py[n] != this.py[gp]) {
            continue;
         }

         CityPlan.Plot other = this.plan.plots().get(q);
         if (house && Houses.builds(other)) {
            continue;
         }

         if (LotGarden.wanted(other)) {
            LotGarden o = this.lotGarden(q);
            if (o.full && o.kind != LotGarden.ORCHARD || q < p) {
               continue;
            }
         } else if (q < p && LotGarden.spareWanted(other, walled)) {
            continue;
         }

         return true;
      }

      return false;
   }

   /** Whether a column within `r` of chunk block lx, lz is taken (in this chunk). */
   private static boolean takenNear(boolean[] taken, int lx, int lz, int r) {
      for (int dx = -r; dx <= r; dx++) {
         for (int dz = -r; dz <= r; dz++) {
            int x = lx + dx;
            int z = lz + dz;
            if (x >= 0 && x < 16 && z >= 0 && z < 16 && taken[x * 16 + z]) {
               return true;
            }
         }
      }

      return false;
   }

   private void lotGardenPieces(int x, int z, int y, LotGarden g) {
      // (Nothing on or by the town wall a garden lot runs under; its trees four blocks clear of it.)
      double wall = this.wallGap(x + 0.5, z + 0.5);
      if (wall < 1.5) {
         return;
      }

      int role = g.role(x, z);
      for (int[] b : g.benches) {
         if (b[0] == x && b[1] == z) {
            this.put(x, y + 1, z, Material.STAIR_WOOD, Material.Shape.STAIRS, b[2]);
            return;
         }
      }

      switch (role) {
         case Garden.HEDGE, Garden.TOPIARY -> {
            this.put(x, y + 1, z, Material.BUSH, Material.Shape.FULL, -1);
            this.put(x, y + 2, z, Material.BUSH, Material.Shape.FULL, -1);
         }
         case Garden.BOX, LotGarden.BUSHY -> this.put(x, y + 1, z, Material.BUSH, Material.Shape.FULL, -1);
         case Garden.BED, LotGarden.FLOWERS -> {
            if (g.hot) {
               this.put(x, y + 1, z, Material.GARDEN_PLANT, Material.Shape.FULL, -1);
            } else {
               this.put(x, y + 1, z, Material.CROP, Material.Shape.FULL, Material.CROP_FLOWER);
            }
         }
         case LotGarden.FENCE -> this.put(x, y + 1, z, Material.FIELD_FENCE, Material.Shape.FULL, -1);
         case LotGarden.GATE -> this.put(x, y + 1, z, Material.BALCONY_GATE, Material.Shape.FULL, g.gateFacing());
         case LotGarden.BUTT -> this.put(x, y + 1, z, Material.BARREL, Material.Shape.FULL, -1);
         case LotGarden.VEG_A -> this.put(x, y + 1, z, Material.CROP, Material.Shape.FULL, Material.CROP_ROOTS_A);
         case LotGarden.VEG_B -> this.put(x, y + 1, z, Material.CROP, Material.Shape.FULL, Material.CROP_ROOTS_B);
         case LotGarden.VEG_C -> this.put(x, y + 1, z, Material.CROP, Material.Shape.FULL, Material.CROP_ROOTS_C);
         // (A demesne field's grain, 1m.77: wheat; potatoes where it snows, as a cold land's open fields.)
         case LotGarden.GRAIN -> this.put(x, y + 1, z, Material.CROP, Material.Shape.FULL, g.cold ? Material.CROP_ROOTS_B : Material.CROP_GRAIN);
         case LotGarden.MEADOW -> {
            if (!g.hot) {
               this.put(x, y + 1, z, Material.CROP, Material.Shape.FULL, Material.CROP_MEADOW);
            }
         }
         default -> {
         }
      }

      for (int[] t : g.trees) {
         if (t[0] == x && t[1] == z && wall >= 4.0) {
            this.plant(x, z, y);
            this.lotTrees.add(((long)x << 32) ^ (z & 0xffffffffL));
         }
      }
   }

   /** A great building's garden, laid out once for the plan. */
   private Garden garden(int p) {
      return this.b.gardens.computeIfAbsent(p, k -> {
         List<double[]> gates = new ArrayList<>();
         for (CityPlan.Wall w : this.plan.walls()) {
            gates.addAll(w.gates());
         }

         return Garden.of(this.plan.plots().get(k), this.plan.tier(), this.b.style.climate(), gates);
      });
   }

   /**
    * The castle (its index in `castles()`) whose land outside its wall a point is on: the nearest built from a template
    * the point is outside of; -1 where it is inside one's wall or there is none.
    */
   private int courtOf(double px, double pz) {
      List<Castles> all = this.b.castles();
      int best = -1;
      double near = Double.MAX_VALUE;
      for (int k = 0; k < all.size(); k++) {
         Castles castle = all.get(k);
         if (castle.template == null) {
            continue;
         }

         if (Shapes.inside(castle.line, px, pz)) {
            return -1;
         }

         double d = Shapes.edge(px, pz, castle.line);
         if (d < near) {
            near = d;
            best = k;
         }
      }

      return best;
   }

   /** Whether a point is near enough a templated castle's gate for its avenue on the street ground (Forecourt.AVENUE_REACH). */
   private boolean byCastleGate(double px, double pz) {
      for (Castles castle : this.b.castles()) {
         if (castle.template != null && castle.gate != null && Fast.hypot(px - castle.gate[0], pz - castle.gate[1]) < Forecourt.AVENUE_REACH + 24.0) {
            return true;
         }
      }

      return false;
   }

   /** A border-grid cell on a castle's forecourt (`court`, -1 for none): its garden's key and its top. */
   private void layCourt(int c, int court, int x, int z) {
      if (court < 0) {
         return;
      }

      int role = this.court(court).role(x, z);
      this.pgarden[c] = -1 - court;
      this.ptop[c] = role == Garden.PATH ? Material.GRAVEL : role == Garden.BASIN ? Material.WATER : role == Garden.SPOUT ? Material.WALL : Material.GRASS;
   }

   /** A castle's forecourt garden (1b.7), laid out once for the plan (with the great buildings' gardens, keyed -1 - castle). */
   private Garden court(int k) {
      return this.b.gardens.computeIfAbsent(-1 - k, key -> Garden.court(
         Forecourt.of(this.b.castles().get(k), this.plan, this.ground, this.b.walls, this.outerWall, this.b.style.climate()), this.b.style.climate()));
   }

   /**
    * A garden's blocks on yard block x, z (its ground at y): a hedge two high round a big yard (spruce in cold lands);
    * the fountain's rim and its spout with a basin of water on it; flowers in the beds along the path (potted azaleas in
    * hot lands: their sand bears no flowers); the benches; the trees' trunks and crowns (cherries and azaleas, palms in
    * hot lands). The user's picks of 2026-10-15 (docs/ROOFS.md: G-1, G-2, G-4 to G-7).
    */
   private void gardenBlocks(int x, int z, int y, Garden g) {
      int role = g.role(x, z);
      int[] bench = null;
      for (int[] b : g.benches) {
         bench = b[0] == x && b[1] == z ? b : bench;
      }

      if (bench != null) {
         this.put(x, y + 1, z, Material.STAIR_WOOD, Material.Shape.STAIRS, bench[2]);
      } else if (role == Garden.HEDGE) {
         this.put(x, y + 1, z, Material.BUSH, Material.Shape.FULL, -1);
         this.put(x, y + 2, z, Material.BUSH, Material.Shape.FULL, -1);
      } else if (role == Garden.BOX || role == Garden.TOPIARY) {
         // (A parterre's box hedge a block high; the clipped bushes at its beds' corners two: LIST-34 1f.13, 1f.4.)
         this.put(x, y + 1, z, Material.BUSH, Material.Shape.FULL, -1);
         if (role == Garden.TOPIARY) {
            this.put(x, y + 2, z, Material.BUSH, Material.Shape.FULL, -1);
         }
      } else if (role == Garden.LAMP) {
         // (A castle forecourt's lamp: a stone foot, a post, a lantern on it, over the hedge beside it.)
         this.put(x, y + 1, z, Material.LAMP_FOOT, Material.Shape.FULL, -1);
         this.put(x, y + 2, z, Material.LAMP_PILLAR, Material.Shape.FULL, -1);
         this.put(x, y + 3, z, Material.LANTERN, Material.Shape.FULL, -1);
      } else if (role == Garden.RIM) {
         this.put(x, y + 1, z, Material.WALL, Material.Shape.SLAB, -1);
      } else if (role == Garden.SPOUT) {
         // (No water cauldron on the spout: LIST-34's 1f.20, the user: "remove the cauldron from the foundain".)
         this.put(x, y + 1, z, Material.WALL, Material.Shape.FULL, -1);
      } else if (role == Garden.BED) {
         if (g.hot) {
            this.put(x, y + 1, z, Material.GARDEN_PLANT, Material.Shape.FULL, -1);
         } else {
            this.put(x, y + 1, z, Material.CROP, Material.Shape.FULL, Material.CROP_FLOWER);
         }
      } else if (role == Garden.GRAVE) {
         // (A cathedral's churchyard: headstones whole and low by turns, as in the churchyards.)
         boolean whole = Math.floorMod(x / Graveyard.ROW + z / Graveyard.FILE, 2) == 0;
         this.put(x, y + 1, z, Material.HOUSE_WALL_RICH, whole ? Material.Shape.FULL : Material.Shape.SLAB_TOP, -1);
      } else if (role == Garden.GRAVE_SLAB) {
         this.put(x, y + 1, z, Material.PAVING, Material.Shape.SLAB, -1);
      } else if (role == Garden.GRAVE_BOARD) {
         this.boards.add(new ChunkWork.Board(x, y + 1, z, 2, false, Graveyard.name(x, z - 1)));
      }

      for (Garden.Tree t : g.trees) {
         int dx = x - t.x();
         int dz = z - t.z();
         int r2 = dx * dx + dz * dz;
         int h = t.height();
         if (Math.abs(dx) > t.reach() || Math.abs(dz) > t.reach()) {
            continue;
         }

         // (Minecraft's own tree of the garden's kind, grown by the game's side once the chunk stands; a palm built here.)
         String kind = Garden.vanilla(t.species());
         if (kind != null) {
            if (r2 == 0) {
               this.trees.add(new ChunkWork.Tree(x, y + 1, z, hash(x, 13, z), false, kind));
            }

            continue;
         }

         if (r2 == 0) {
            for (int k = 1; k <= h; k++) {
               this.put(x, y + k, z, Material.GARDEN_LOG, Material.Shape.FULL, t.species());
            }
         }

         if (t.species() == Garden.PALM) {
            // A palm: fronds out along the four ways and the diagonals at its top, their tips hanging a block lower.
            boolean frond = dx == 0 || dz == 0 || Math.abs(dx) == Math.abs(dz);
            int far = Math.max(Math.abs(dx), Math.abs(dz));
            if (r2 == 0) {
               this.put(x, y + h + 1, z, Material.GARDEN_LEAVES, Material.Shape.FULL, t.species());
            } else if (frond && far <= 2) {
               this.put(x, y + h, z, Material.GARDEN_LEAVES, Material.Shape.FULL, t.species());
            } else if ((dx == 0 || dz == 0) && far == 3) {
               this.put(x, y + h - 1, z, Material.GARDEN_LEAVES, Material.Shape.FULL, t.species());
            }

            continue;
         }

         // A cherry's or an azalea's crown: two wide courses round the trunk's top, a narrower one and a cap.
         if (r2 > 0 && r2 <= 5) {
            this.put(x, y + h - 1, z, Material.GARDEN_LEAVES, Material.Shape.FULL, t.species());
            this.put(x, y + h, z, Material.GARDEN_LEAVES, Material.Shape.FULL, t.species());
         }

         if (r2 <= 2) {
            this.put(x, y + h + 1, z, Material.GARDEN_LEAVES, Material.Shape.FULL, t.species());
         }

         if (r2 <= 1) {
            this.put(x, y + h + 2, z, Material.GARDEN_LEAVES, Material.Shape.FULL, t.species());
         }
      }
   }

   /** Whether a tower is one of the castle's (on its wall's line of towers). */
   /** Whether (x, z) lies by a castle placed from its template (within 8 of its line) on ground the template does not own. */
   private boolean templateBeside(int x, int z) {
      for (Castles c : this.b.castles()) {
         if (c.template != null && Shapes.edge(x + 0.5, z + 0.5, c.line) <= 8.0 && !c.owns(x, z)) {
            return true;
         }
      }

      return false;
   }

   private boolean castleTower(WallLayout.Tower t) {
      for (CityPlan.Wall w : this.plan.walls()) {
         if (!WallLayout.castleKind(w.kind())) {
            continue;
         }

         for (double[] p : w.towers()) {
            if (Fast.hypot(p[0] - t.x(), p[1] - t.z()) <= 1.5) {
               return true;
            }
         }
      }

      return false;
   }

   /**
    * A castle wall tower's roofing: its castle building's (the user's PN-3, 2026-10-27: no copper on temperate castles; the
    * wall's towers roofed as the castle), copper where the castle has no building.
    */
   private Material castleRoof(WallLayout.Tower t) {
      Material roofing = this.castleRoofing(t);
      return roofing == null ? Material.ROOF_COPPER : roofing;
   }

   /** The roofing of the castle building whose wall a tower stands on (its gatehouse's too, beside the line), or null. */
   private Material castleRoofing(WallLayout.Tower t) {
      for (Castles castle : this.b.castles()) {
         if ((castle.shell != null || castle.template != null) && Shapes.edge(t.x(), t.z(), castle.line) <= 8.0) {
            return castle.roof;
         }
      }

      return null;
   }

   /**
    * Whether a hot town's own towers and gatehouse are red brick (1m.66, the user's pick of 2026-11-20: "C with flat roofs",
    * the desert castles' trim brick, flat battlement tops): a hot land's, not a pillagers' site's (their dark stone).
    */
   private boolean hotTowers() {
      return this.b.style.climate() == Style.Climate.HOT && !this.pillager && this.b.style.walls() != Style.DARK;
   }

   /** A tower with no cone roof, flat over its battlements (1m.66): a hot town's own, not a castle's (its castle's roofs). */
   private boolean flatTop(WallLayout.Tower t) {
      return this.hotTowers() && !this.castleTower(t) && this.castleRoofing(t) == null;
   }

   private boolean gatehouse(double x, double z) {
      for (WallLayout.Gate g : this.b.walls.gates) {
         if (g.kind() != WallLayout.Kind.STONE) {
            continue;
         }

         double rx = x + 0.5 - g.x();
         double rz = z + 0.5 - g.z();
         double along = Math.abs(rx * g.dx() + rz * g.dz());
         double across = Math.abs(-rx * g.dz() + rz * g.dx());
         if (along <= g.half() + 10.0 && across <= 5.5) {
            return true;
         }
      }

      return false;
   }

   /**
    * The moat round a city's or capital's outer wall (user, 2026-10-14, the drawn design): outside the wall, a berm of
    * MOAT_BERM, then MOAT_WIDTH of water MOAT_DEPTH deep, its surface a block under the ground; it keeps the same
    * distance from the barbicans' walls (so it runs round them) and never enters their courts. Where a street crosses
    * it, or the way out of a gate, a plank bridge with rails at the street's height (the drawbridge, lowered: user,
    * "draw bridge should be open"). Lots outside keep their ground. Worked out from the plan alone, so chunks agree.
    */
   private void moat() {
      if (!this.b.walls.moat || this.outerWall == null) {
         return;
      }

      List<WallLayout.Piece> near = new ArrayList<>();
      double r = MOAT_BERM + MOAT_WIDTH + 6.0;
      for (WallLayout.Piece p : this.b.walls.moatPieces) {
         if (Math.max(p.ax(), p.bx()) >= this.x0 - r && Math.min(p.ax(), p.bx()) <= this.x0 + 16 + r && Math.max(p.az(), p.bz()) >= this.z0 - r
            && Math.min(p.az(), p.bz()) <= this.z0 + 16 + r) {
            near.add(p);
         }
      }

      if (near.isEmpty()) {
         return;
      }

      for (int lx = 0; lx < 16; lx++) {
         for (int lz = 0; lz < 16; lz++) {
            int c = lx * 16 + lz;
            int x = this.x0 + lx;
            int z = this.z0 + lz;
            if (this.kind[c] == WALL || this.kind[c] == LOT && !this.pmoat[(lx + 1) * 18 + lz + 1] || this.wet(c, x, z) || !this.moatCell(near, x, z)) {
               continue;
            }

            // Only the gates' drawbridges cross it (user, 2026-10-14: "bridges are spawning randomly on the moats, don't
            // need that, drawbridge is enough"), flat at the gate's floor (user: "uneven and not flat drawbridge").
            WallLayout.Gate way = this.gateWay(x, z);
            boolean bridge = way != null;
            int level = bridge ? way.floor() : this.kind[c] != NONE ? this.y[c] : this.planHeight(x, z);
            // One water level all round, MOAT_DROP under the lowest ground along it (`WallLayout.moatLevel`), eight wide.
            int water = this.b.walls.moatLevel != Integer.MIN_VALUE ? Math.min(this.b.walls.moatLevel, level - MOAT_DROP) : level - MOAT_DROP;
            // (Its bed at most WallLayout.MOAT_DEEPEST under the ground beside it, a block higher than here allowed for: the
            // user's 0w.17, "max depth should be like 12 blocks"; the water shallower there, where the land along it rises.)
            int bed = Math.max(water - MOAT_DEPTH, level + 1 - WallLayout.MOAT_DEEPEST);
            this.y[c] = bed;
            this.top[c] = Material.GRAVEL;
            this.kind[c] = bridge ? STREET : MOAT;
            this.blocks.removeIf(k -> k.x() == x && k.z() == z);
            for (int k = bed + 1; k <= water; k++) {
               this.blocks.add(new ChunkWork.Block(x, k, z, Material.WATER));
            }

            if (bridge) {
               // The drawbridge, down (user, 2026-10-14: "lanterns on top of end fences, the boundary made of logs instead
               // of planks, and flat"; "theres no fences on both sides"): planks, its two edge rows logs at the deck's
               // height with a fence all along them, and at each end of an edge a lantern on the fence.
               double rx = x + 0.5 - way.x();
               double rz = z + 0.5 - way.z();
               boolean edge = Math.abs(rx * way.dx() + rz * way.dz()) > way.half();
               this.blocks.add(new ChunkWork.Block(x, level, z, edge ? Material.TIMBER_POST : Material.DOCK));
               if (edge) {
                  boolean end = false;
                  for (int[] n : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                     // (Along the bridge: across the gate's line.)
                     boolean along = Math.abs(n[0] * way.dx() + n[1] * way.dz()) < 0.5;
                     end |= along && !this.moatCell(near, x + n[0], z + n[1]);
                  }

                  this.blocks.add(new ChunkWork.Block(x, level + 1, z, Material.TIMBER_RAIL));
                  if (end) {
                     this.blocks.add(new ChunkWork.Block(x, level + 2, z, Material.LANTERN));
                  }
               }
            }
         }
      }

      this.moatFences(near);
   }

   /**
    * The market's stalls (LIST-35 1g.2 / 1g.22, the user's picks of 2026-11-10 night: "use referances from other games and
    * minecraft builds ... reusable fro diffrent kind of items to sell/village professions"; the canopy stall and the booth
    * with its stall-board, wares in item frames; docs/STALLS.md): on each pad round the square's edge (OpenSpaces.stalls)
    * a prebuilt stall (tools/claude/market_stalls.py), its front toward the square's middle. Stall k of the market takes
    * trade k of STALL_TRADES in turn (13 or more stalls: every village profession), the canopy or the booth by its place
    * where both fit; set from every chunk its box reaches, as the gatehouses are.
    */
   private void stalls() {
      java.util.Set<MarketTiers.Market> done = new java.util.HashSet<>();
      for (int p : this.b.plots(this.cx, this.cz)) {
         CityPlan.Plot plot = this.plan.plots().get(p);
         int base = this.ground.terrace(p);
         if (!"market".equals(plot.landmark()) || this.b.moatPlots.contains(p) || base == Integer.MIN_VALUE) {
            continue;
         }

         // (A steep market in tiers, MarketTiers: dressed once, from its whole outline and its stalls kept, each piece and
         // stall on the tier it stands on; its flights and parapets laid.)
         MarketTiers.Market tiered = this.b.marketTiers.get(p);
         if (tiered != null && !done.add(tiered)) {
            continue;
         }

         List<List<double[]>> sheds = tiered == null ? plot.sheds() : tiered.sheds;
         MarketDress dress = MarketDress.of(tiered == null ? plot.outline() : tiered.outline, sheds);
         this.marketDress(dress, base, tiered);
         if (tiered != null) {
            this.marketFlights(tiered);
         }

         for (int k = 0; k < sheds.size(); k++) {
            double[] box = Shapes.box(sheds.get(k));
            int minX = (int)Math.round(box[0]);
            int minZ = (int)Math.round(box[1]);
            int w = (int)Math.round(box[2]) - minX;
            int d = (int)Math.round(box[3]) - minZ;
            if (minX > this.x0 + 15 || minX + w - 1 < this.x0 || minZ > this.z0 + 15 || minZ + d - 1 < this.z0) {
               continue;
            }

            // Its front: onto its aisle (MarketDress, from its pad's corners; 0 north, 1 east, 2 south, 3 west).
            int f = dress.front(k);
            Prebuilt.Entry e = stallForm(STALL_TRADES[k % STALL_TRADES.length], f, w, d, k + Math.floorMod(minX * 31 + minZ * 17, 7));
            if (e == null) {
               continue;
            }

            int turns = Math.floorMod(f - e.front(), 4);
            int tw = turns % 2 == 1 ? e.sz() : e.sx();
            int td = turns % 2 == 1 ? e.sx() : e.sz();
            int at = tiered == null ? base : tiered.levelAt(minX, minZ);
            this.templates.add(ChunkWork.Template.prebuilt(e.id(), minX + (w - tw) / 2, at - e.ground(), minZ + (d - td) / 2, turns, tw, td));
         }
      }
   }

   /** The column's top at block x, z where it is a cell of a steep market's flight (MarketTiers) on plot p, else null. */
   private Integer flightTop(int p, int x, int z) {
      MarketTiers.Market tiered = this.b.marketTiers.isEmpty() ? null : this.b.marketTiers.get(p);
      return tiered == null ? null : tiered.tops.get(MarketTiers.key(x, z));
   }

   /** Whether block x, z is a cell of a steep market's flight (its face then of the bank's stone bricks). */
   private boolean flightAt(int x, int z) {
      if (this.b.marketTiers.isEmpty()) {
         return false;
      }

      for (int p : this.b.plots(Math.floorDiv(x, 16), Math.floorDiv(z, 16))) {
         if (this.flightTop(p, x, z) != null) {
            return true;
         }
      }

      return false;
   }

   /** A steep market's flights (MarketTiers): their stairs of stone brick, and the rails on their walls and the tiers' edges. */
   private void marketFlights(MarketTiers.Market tiered) {
      for (MarketTiers.Flight f : tiered.flights) {
         for (int[] s : f.stairs()) {
            if (s[0] >= this.x0 && s[0] <= this.x0 + 15 && s[1] >= this.z0 && s[1] <= this.z0 + 15) {
               this.blocks.add(new ChunkWork.Block(s[0], s[2], s[1], Material.STEP, Material.Shape.STAIRS, s[3]));
            }
         }
      }

      for (int[] r : tiered.rails) {
         if (r[0] >= this.x0 && r[0] <= this.x0 + 15 && r[1] >= this.z0 && r[1] <= this.z0 + 15) {
            this.blocks.add(new ChunkWork.Block(r[0], r[2], r[1], Material.BANK_RAIL));
         }
      }
   }

   /**
    * The market square's dress (MarketDress, the market square redone from the user's Gemini pictures, 2026-11-16): its
    * paving laid with intent (edging, lane, gravel walks, stone and cobble in patches, grass for a tree), then its
    * fountain, carts, goods, benches and lamp posts (prebuilt, set from every chunk their box reaches), and its trees, on
    * the square's terrace `base`.
    */
   private void marketDress(MarketDress dress, int base, MarketTiers.Market tiered) {
      for (int lx = 0; lx < 16; lx++) {
         for (int lz = 0; lz < 16; lz++) {
            int c = lx * 16 + lz;
            if (tiered != null && tiered.tops.containsKey(MarketTiers.key(this.x0 + lx, this.z0 + lz))) {
               continue; // (the stone of a flight)
            }

            Material m = dress.paving(this.x0 + lx, this.z0 + lz);
            // (The gravel walks and paths the stalls already have, 1k.33, kept: the single row's paths beside its stalls.)
            if (m != null && (this.kind[c] == LOT || this.kind[c] == STREET) && this.top[c] != null && this.top[c] != Material.GRAVEL) {
               this.top[c] = m;
            }
         }
      }

      for (MarketDress.Prop p : dress.props()) {
         if (p.x() > this.x0 + 15 || p.x() + p.w() - 1 < this.x0 || p.z() > this.z0 + 15 || p.z() + p.d() - 1 < this.z0) {
            continue;
         }

         if (tiered != null && !tiered.fits(p.x(), p.z(), p.w(), p.d())) {
            continue;
         }

         int at = tiered == null ? base : tiered.levelAt(p.x(), p.z());

         List<Prebuilt.Entry> forms = Prebuilt.of(p.kind(), this.b.style.climate());
         if (forms.isEmpty()) {
            continue;
         }

         Prebuilt.Entry e = forms.get(Math.floorMod(p.pick(), forms.size()));
         int turns = Math.floorMod(p.front() - e.front(), 4);
         int tw = turns % 2 == 1 ? e.sz() : e.sx();
         int td = turns % 2 == 1 ? e.sx() : e.sz();
         this.templates.add(ChunkWork.Template.prebuilt(e.id(), p.x() + (p.w() - tw) / 2, at - e.ground(), p.z() + (p.d() - td) / 2, turns, tw, td));
      }

      this.marketBunting(dress, base, tiered);
      for (int[] t : dress.trees()) {
         if (tiered == null || tiered.fits(t[0], t[1], 1, 1)) {
            this.plant(t[0], t[1], tiered == null ? base : tiered.levelAt(t[0], t[1]));
         }
      }
   }

   /**
    * The market's bunting (MarketDress.bunting): a post of fence at each end, a chain along the span at the posts' height, hung
    * with a wool pennant a block below it in the climate's two colours (red and white; blue and white in the cold; orange and
    * white in the heat) and a lantern at the middle; only the blocks that fall in this chunk. The pennants keep their colours
    * (a settlement's one flag colour is for its flags: `flown` leaves wool alone).
    */
   private void marketBunting(MarketDress dress, int base0, MarketTiers.Market tiered) {
      int c1 = switch (this.b.style.climate()) {
         case COLD -> 11;
         case HOT -> 1;
         default -> 14;
      };
      for (int[] s : dress.bunting()) {
         int len = Math.abs(s[2] - s[0]) + Math.abs(s[3] - s[1]);
         int dx = Integer.signum(s[2] - s[0]);
         int dz = Integer.signum(s[3] - s[1]);
         // (On a steep market's tiers, MarketTiers: only a span on one tier, clear of its flights and edges, at its height.)
         if (tiered != null && !tiered.fits(Math.min(s[0], s[2]), Math.min(s[1], s[3]), Math.abs(s[2] - s[0]) + 1, Math.abs(s[3] - s[1]) + 1)) {
            continue;
         }

         int base = tiered == null ? base0 : tiered.levelAt(s[0], s[1]);
         int top = base + MarketDress.BUNTING_POLE;
         for (int k = 0; k <= len; k++) {
            int x = s[0] + dx * k;
            int z = s[1] + dz * k;
            if (x < this.x0 || x > this.x0 + 15 || z < this.z0 || z > this.z0 + 15) {
               continue;
            }

            if (k == 0 || k == len) {
               for (int y = base + 1; y <= top; y++) {
                  this.blocks.add(new ChunkWork.Block(x, y, z, Material.FIELD_FENCE));
               }
            } else {
               this.blocks.add(new ChunkWork.Block(x, top, z, Material.BUNTING_CHAIN, Material.Shape.FULL, s[4]));
               if (k == len / 2) {
                  this.blocks.add(new ChunkWork.Block(x, top - 1, z, Material.LANTERN_HANGING));
               } else {
                  this.blocks.add(new ChunkWork.Block(x, top - 1, z, Material.TENT_CLOTH, Material.Shape.FULL, k % 2 == 1 ? c1 : 0));
               }
            }
         }
      }
   }

   /**
    * The trades of the market's stalls in turn (tools/claude/market_stalls.py's): the 13 village professions first, so a
    * market of 13 stalls or more has every one, food first; then the baker.
    */
   static final String[] STALL_TRADES = {"farmer", "butcher", "fisherman", "shepherd", "toolsmith", "weaponsmith", "armorer", "leatherworker",
      "fletcher", "cartographer", "librarian", "cleric", "mason", "baker"};

   /**
    * The stall of `trade` that fits a pad w by d facing f (its front, the customers' side, toward f): the trade's forms
    * that fit (the booth 8 x 8, the canopy 8 x 6 since the 36th list's 1h.23; 5 x 5 and 5 x 4 before), one of them by
    * `pick`; null when none fits.
    */
   private Prebuilt.Entry stallForm(String trade, int f, int w, int d, int pick) {
      List<Prebuilt.Entry> fits = new ArrayList<>();
      for (Prebuilt.Entry e : Prebuilt.of("stall_" + trade, this.b.style.climate())) {
         int turns = Math.floorMod(f - e.front(), 4);
         if ((turns % 2 == 1 ? e.sz() : e.sx()) <= w && (turns % 2 == 1 ? e.sx() : e.sz()) <= d) {
            fits.add(e);
         }
      }

      return fits.isEmpty() ? null : fits.get(Math.floorMod(pick, fits.size()));
   }

   /**
    * The common ground (the user's picks of 2026-10-18, OC-1 to OC-4, `Commons`): each piece's blocks that fall in this
    * chunk, on their own columns' ground (not on a wall, a moat or water); the sheep and cows as things.
    */
   private void commons() {
      for (Commons.Piece pc : this.b.commons()) {
         int h = Commons.REACH[pc.kind()];
         if (pc.x() + h < this.x0 || pc.x() - h > this.x0 + 15 || pc.z() + h < this.z0 || pc.z() - h > this.z0 + 15) {
            continue;
         }

         int x = pc.x();
         int z = pc.z();
         switch (pc.kind()) {
            case Commons.PATH -> {
               // A block of a worn path (the green's desire lines): dirt path, coarse dirt or gravel, on the ground's top.
               this.common(x, 0, z, pc.facing() == 0 ? Material.DIRT_PATH : pc.facing() == 1 ? Material.YARD_COARSE : pc.facing() == 2 ? Material.GRAVEL : Material.COBBLE, Material.Shape.FULL, -1);
            }
            case Commons.OLD_TREE, Commons.SMALL_TREE -> {
               // A hand-built tree (tools/claude/green_trees.py), the biome's own, set whole from the green's ground: its
               // trunk's cell is the piece's. The old tree carries its roots and a ring of seats.
               this.greenTemplate(pc.kind() == Commons.OLD_TREE ? "green_tree_big" : "green_tree_small", x, z, pc.kind() == Commons.OLD_TREE ? 7 : 4, 0);
            }
            case Commons.POND -> {
               // The pond (a template: stone rim, reeds, lily pads, a plank landing), its middle the piece's.
               this.greenTemplate("green_pond", x, z, 5, 1);
            }
            case Commons.LAMP -> {
               // A lantern on a post.
               for (int k = 1; k <= 3; k++) {
                  this.common(x, k, z, Material.FIELD_FENCE, Material.Shape.FULL, -1);
               }

               this.common(x, 4, z, Material.LANTERN, Material.Shape.FULL, -1);
            }
            case Commons.GRASS -> {
               // A patch of long grass, uneven.
               for (int dx = -1; dx <= 1; dx++) {
                  for (int dz = -1; dz <= 1; dz++) {
                     int roll = Commons.hash(x + dx, z + dz, 3) % 100;
                     if (roll < 85) {
                        // (Long grass with wildflowers scattered in it.)
                        this.common(x + dx, 1, z + dz, Material.CROP, Material.Shape.FULL, roll < 25 ? Material.CROP_FLOWER : Material.CROP_MEADOW);
                     }
                  }
               }
            }
            case Commons.WELL -> {
               // A rim of mossy stone round a shaft of water three deep, a post at each side carrying a beam, a little
               // pitched roof of oak over it, a chain hung from the beam (the user's answer of 2026-10-18: "a proper roofed
               // well").
               for (int dx = -1; dx <= 1; dx++) {
                  for (int dz = -1; dz <= 1; dz++) {
                     if (dx == 0 && dz == 0) {
                        for (int k = 0; k >= -2; k--) {
                           this.common(x, k, z, Material.WATER, Material.Shape.FULL, -1);
                        }
                     } else {
                        this.common(x + dx, 1, z + dz, Material.WALL_MOSSY, Material.Shape.FULL, -1);
                     }
                  }
               }

               for (int dx = -1; dx <= 1; dx += 2) {
                  this.common(x + dx, 2, z, Material.FIELD_FENCE, Material.Shape.FULL, -1);
                  this.common(x + dx, 3, z, Material.FIELD_FENCE, Material.Shape.FULL, -1);
               }

               for (int dx = -1; dx <= 1; dx++) {
                  this.common(x + dx, 4, z, Material.LOG_STACK, Material.Shape.FULL, 1);
                  this.common(x + dx, 4, z - 1, Material.ROOF_OAK, Material.Shape.STAIRS, 2);
                  this.common(x + dx, 4, z + 1, Material.ROOF_OAK, Material.Shape.STAIRS, 0);
                  this.common(x + dx, 5, z, Material.ROOF_OAK, Material.Shape.SLAB, -1);
               }

               this.common(x, 3, z, Material.CHAIN, Material.Shape.FULL, -1);
            }
            case Commons.MAYPOLE -> {
               // A pole nine high under a garland, a banner of each colour hung round it near the top.
               for (int k = 1; k <= MAYPOLE; k++) {
                  this.common(x, k, z, Material.HOUSE_POST, Material.Shape.FULL, -1);
               }

               this.common(x, MAYPOLE + 1, z, Material.BUSH, Material.Shape.FULL, -1);
               int[][] sides = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
               int[] colours = {4, 10, 11, 14}; // (yellow, purple, blue, red: the Gemini picture's ribbons)
               // (A crown of leaves round its top, a ribbon of banners down each side, each side's a block lower than the last
               // so they read as streamers winding down the pole, the colours turned between them.)
               for (int dx = -1; dx <= 1; dx++) {
                  for (int dz = -1; dz <= 1; dz++) {
                     if (dx != 0 || dz != 0) {
                        this.common(x + dx, MAYPOLE, z + dz, Material.BUSH, Material.Shape.FULL, -1);
                     }
                  }
               }

               for (int d = 0; d < 4; d++) {
                  int had = this.blocks.size();
                  for (int k = 0; k < 3; k++) {
                     // (Each ribbon three banners down, stepping with the next side's.)
                     this.common(x + sides[d][0], MAYPOLE - 2 - d - 2 * k, z + sides[d][1], Material.WALL_BANNER, Material.Shape.FULL,
                        colours[(d + k) % 4] << 2 | d);
                  }

                  // (Its ribbons keep their festive colours: not the settlement's, `flown`.)
                  this.festive.addAll(this.blocks.subList(had, this.blocks.size()));
               }
            }
            case Commons.FOUNTAIN -> {
               // The green's fountain in its middle (the user's 0w.29, "village green should have a foundain instead of a
               // pond in the middle"; VG-1, two round basins and a bowl, Perugia's Fontana Maggiore; VG-2, nine across in a
               // big village): a round basin of stone, its rim a step up, water a block deep; in it a pedestal, a smaller
               // bowl round its top and the spout over it, the water running down into the basin.
               for (int dx = -4; dx <= 4; dx++) {
                  for (int dz = -4; dz <= 4; dz++) {
                     double r = Fast.hypot(dx, dz);
                     if (r > 4.4) {
                        continue;
                     }

                     if (r > 3.4) {
                        this.common(x + dx, 0, z + dz, Material.WALL, Material.Shape.FULL, -1);
                        this.common(x + dx, 1, z + dz, Material.WALL, Material.Shape.SLAB, -1);
                     } else if (r > 1.0) {
                        this.common(x + dx, -1, z + dz, Material.WALL, Material.Shape.FULL, -1);
                        this.common(x + dx, 0, z + dz, Material.WATER, Material.Shape.FULL, -1);
                        if (r < 2.0) {
                           // (The upper bowl's rim, over the basin's water.)
                           this.common(x + dx, 3, z + dz, Material.WALL, Material.Shape.SLAB, -1);
                        }
                     } else {
                        this.common(x + dx, -1, z + dz, Material.WALL, Material.Shape.FULL, -1);
                        for (int k = 0; k <= 3; k++) {
                           this.common(x + dx, k, z + dz, Material.WALL, Material.Shape.FULL, -1);
                        }
                     }
                  }
               }

               this.common(x, 4, z, Material.WATER, Material.Shape.FULL, -1);
            }
            case Commons.FOUNTAIN_SMALL -> {
               // A small village's (VG-1, an eight-sided basin with a column; VG-2, five across): an eight-sided rim, water a
               // block deep, a column in its middle with a lantern on it.
               for (int dx = -2; dx <= 2; dx++) {
                  for (int dz = -2; dz <= 2; dz++) {
                     boolean corner = Math.abs(dx) == 2 && Math.abs(dz) == 2;
                     boolean rim = Math.abs(dx) == 2 || Math.abs(dz) == 2;
                     if (corner) {
                        continue;
                     }

                     if (rim) {
                        this.common(x + dx, 0, z + dz, Material.WALL, Material.Shape.FULL, -1);
                        this.common(x + dx, 1, z + dz, Material.WALL, Material.Shape.SLAB, -1);
                     } else {
                        this.common(x + dx, -1, z + dz, Material.WALL, Material.Shape.FULL, -1);
                        this.common(x + dx, 0, z + dz, dx == 0 && dz == 0 ? Material.WALL : Material.WATER, Material.Shape.FULL, -1);
                     }
                  }
               }

               for (int k = 1; k <= 2; k++) {
                  this.common(x, k, z, Material.PARAPET, Material.Shape.FULL, -1);
               }

               this.common(x, 3, z, Material.LANTERN, Material.Shape.FULL, -1);
            }
            case Commons.STOCKS -> {
               // Two posts and a beam of slabs across them, along the way round the green.
               for (int t = -1; t <= 1; t++) {
                  int bx = x + (pc.facing() == 0 ? t : 0);
                  int bz = z + (pc.facing() == 1 ? t : 0);
                  if (t != 0) {
                     this.common(bx, 1, bz, Material.FIELD_FENCE, Material.Shape.FULL, -1);
                  }

                  this.common(bx, 2, bz, Material.ROOF_OAK, Material.Shape.SLAB, -1);
               }
            }
            case Commons.COMMON_TREE -> {
               // A common's tree: a real Minecraft tree since the 34th list's 1f.16, the biome's own.
               this.plant(x, z, this.commonGround(x, z));
            }
            case Commons.CROSS -> {
               // A market column (once a market cross: no crosses anywhere since 2026-10-31, the user's 0w.46 and CH-2, "a
               // market column with a lantern on top"): two stone steps, a pedestal, a shaft, a capital and a lantern.
               for (int dx = -2; dx <= 2; dx++) {
                  for (int dz = -2; dz <= 2; dz++) {
                     boolean inner = Math.abs(dx) <= 1 && Math.abs(dz) <= 1;
                     this.common(x + dx, 1, z + dz, Material.WALL, inner ? Material.Shape.FULL : Material.Shape.SLAB, -1);
                  }
               }

               this.common(x, 2, z, Material.WALL, Material.Shape.FULL, -1);
               for (int k = 3; k <= 6; k++) {
                  this.common(x, k, z, Material.PARAPET, Material.Shape.FULL, -1);
               }

               this.common(x, 7, z, Material.WALL, Material.Shape.FULL, -1);
               this.common(x, 8, z, Material.LANTERN, Material.Shape.FULL, -1);
            }
            case Commons.PINFOLD -> {
               // A pound for strays: a low stone wall five square, its gate toward the green's middle, a bale inside.
               int[][] ways = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
               int gx = x + ways[pc.facing()][0] * 2;
               int gz = z + ways[pc.facing()][1] * 2;
               for (int dx = -2; dx <= 2; dx++) {
                  for (int dz = -2; dz <= 2; dz++) {
                     if ((Math.abs(dx) == 2 || Math.abs(dz) == 2) && !(x + dx == gx && z + dz == gz)) {
                        this.common(x + dx, 1, z + dz, Material.PARAPET, Material.Shape.FULL, -1);
                     }
                  }
               }

               this.common(x - ways[pc.facing()][0], 1, z - ways[pc.facing()][1], Material.HAY, Material.Shape.FULL, -1);
            }
            case Commons.FLOWERS -> {
               // A flower bed: three by three, not every block.
               for (int dx = -1; dx <= 1; dx++) {
                  for (int dz = -1; dz <= 1; dz++) {
                     if (Commons.hash(x + dx, z + dz, 4) % 100 < 80) {
                        this.common(x + dx, 1, z + dz, Material.CROP, Material.Shape.FULL, Material.CROP_FLOWER);
                     }
                  }
               }
            }
            case Commons.BENCH -> {
               // A bench of three seats facing the green's middle, its back away from it.
               int[][] ways = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
               int back = (pc.facing() + 2) % 4;
               int ax = ways[(pc.facing() + 1) % 4][0];
               int az = ways[(pc.facing() + 1) % 4][1];
               for (int t = -1; t <= 1; t++) {
                  this.common(x + ax * t, 1, z + az * t, Material.STAIR_WOOD, Material.Shape.STAIRS, back);
               }
            }
            case Commons.NOTICE -> {
               // A notice board: two posts, a plank board between them under a little roof, its notice facing the middle.
               int[][] ways = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
               int ax = ways[(pc.facing() + 1) % 4][0];
               int az = ways[(pc.facing() + 1) % 4][1];
               for (int t = -1; t <= 1; t++) {
                  boolean post = t != 0;
                  for (int k = 1; k <= 2; k++) {
                     this.common(x + ax * t, k, z + az * t, post ? Material.FIELD_FENCE : Material.ROOF_OAK, Material.Shape.FULL, -1);
                  }

                  this.common(x + ax * t, 3, z + az * t, Material.ROOF_OAK, Material.Shape.SLAB, -1);
               }

               // (No text on it: the board's face is bare.)
            }
            case Commons.CHICKEN -> {
               int c = this.commonGround(x, z);
               if (c != Integer.MIN_VALUE) {
                  this.thing(ChunkWork.Thing.ANIMAL, x, c + 1, z, Math.floorMod(x + z, 4), ChunkWork.Thing.CHICKEN);
               }
            }
            case Commons.SHEEP, Commons.COW -> {
               int c = this.commonGround(x, z);
               if (c != Integer.MIN_VALUE) {
                  // (Mostly white sheep, a grey, brown or black one here and there.)
                  int roll = Math.floorMod(x * 31 + z * 17, 10);
                  int item = pc.kind() == Commons.COW ? ChunkWork.Thing.COW : roll < 7 ? 0 : roll == 7 ? 8 : roll == 8 ? 12 : 15;
                  this.thing(ChunkWork.Thing.ANIMAL, x, c + 1, z, Math.floorMod(x + z, 4), item);
               }
            }
            default -> {
            }
         }
      }
   }

   /** A maypole's height. */
   static final int MAYPOLE = 12;

   /**
    * One of the green's hand-built templates (kind `kind`, one of the climate's forms picked by its place, set as it is,
    * turned not), its trunk's or middle's cell (mx, mz) on the piece's x, z, its ground row (the entry's) on the green's
    * level there; only the part in this chunk is laid by the world. `pick` offsets the form chosen.
    */
   private void greenTemplate(String kind, int x, int z, int mid, int pick) {
      List<Prebuilt.Entry> forms = Prebuilt.of(kind, this.b.style.climate());
      if (forms.isEmpty()) {
         return;
      }

      Prebuilt.Entry e = forms.get(Math.floorMod(Commons.hash(x, z, 7) + pick, forms.size()));
      int base = Integer.MIN_VALUE;
      for (int p = 0; p < this.plan.plots().size(); p++) {
         CityPlan.Plot plot = this.plan.plots().get(p);
         if (plot.outline() != null && ("village_green".equals(plot.landmark()) || "square".equals(plot.landmark())) && Shapes.inside(plot.outline(), x + 0.5, z + 0.5)) {
            base = this.ground.terrace(p);
            break;
         }
      }

      if (base == Integer.MIN_VALUE) {
         base = (int)Math.round(this.ground.target(x + 0.5, z + 0.5));
      }

      this.templates.add(ChunkWork.Template.prebuilt(e.id(), x - mid, base - e.ground(), z - mid, 0, e.sx(), e.sz()));
   }

   /**
    * The ground before each wall tower's foot door cut down to the door's floor, two blocks out, a dirt path on it (the
    * user's screenshot of 2026-10-17: "doors under a wall gate tower blocked by dirt": the tower's floor is the planned
    * ground under its middle, and on a slope the ground outside its door stood higher).
    */
   private void towerDoorFronts() {
      int[][] ways = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
      for (WallLayout.Tower t : this.towers()) {
         double r = t.radius();
         if (t.kind() != WallLayout.Kind.STONE || t.x() + r + 3 < this.x0 || t.x() - r - 3 > this.x0 + 16 || t.z() + r + 3 < this.z0
            || t.z() - r - 3 > this.z0 + 16 || !this.ground.covers(t.x(), t.z())) {
            continue;
         }

         Hollow h = this.hollow(t);
         if (h == null || h.doorFacing() < 0) {
            continue;
         }

         int floor = (int)Math.round(this.ground.target(t.x(), t.z()));
         for (int s = 1; s <= 2; s++) {
            int x = h.doorX() + ways[h.doorFacing()][0] * s;
            int z = h.doorZ() + ways[h.doorFacing()][1] * s;
            int c = this.index(x, z);
            if (c < 0 || this.kind[c] == NONE || this.kind[c] == WALL || this.kind[c] == MOAT || this.y[c] <= floor) {
               continue;
            }

            this.y[c] = floor;
            this.top[c] = Material.DIRT_PATH;
         }
      }
   }

   /**
    * The castles (the user's picks of 2026-10-18, CK-1 to CK-7, `Castles`): each room's, keep's and well's blocks, made
    * whole once for the plan, laid where they fall in this chunk.
    */
   private void castles() {
      List<Castles> all = this.b.castles();
      for (int c = 0; c < all.size(); c++) {
         Castles castle = all.get(c);
         for (int r = 0; r < castle.rooms.size(); r++) {
            int[] box = castle.roomBox(r);
            this.castlePart(c, r, box);
            // (Its armour stands and frames, read once its blocks are made: step F2.)
            if (box[2] >= this.x0 && box[0] <= this.x0 + 15 && box[3] >= this.z0 && box[1] <= this.z0 + 15) {
               for (ChunkWork.Thing t : castle.roomThings(r)) {
                  this.thing(t.kind(), t.x(), t.y(), t.z(), t.facing(), t.item());
               }
            }
         }

         if (castle.keep != null) {
            this.castlePart(c, Castles.KEEP_BLOCKS, castle.keepBox());
         }

         if (castle.well != null) {
            this.castlePart(c, Castles.WELL_BLOCKS, new int[]{castle.well[0] - 1, castle.well[1] - 1, castle.well[0] + 1, castle.well[1] + 1});
         }

         if (castle.gateway != null) {
            this.castlePart(c, Castles.GATE_BLOCKS, castle.gateBox());
         }

         if (castle.palace != null) {
            this.castlePart(c, Castles.PALACE_BLOCKS, Castles.around(castle.palace, Fast.hypot(Castles.PALACE_DEEP, Castles.PALACE_LONG) + 2.0));
         }

         if (castle.tiltyard != null) {
            this.castlePart(c, Castles.YARD_BLOCKS, Castles.around(castle.tiltyard, Fast.hypot(Castles.YARD_DEEP, Castles.YARD_LONG) + 1.0));
         }

         // The garrison's name boards over their doors (step F).
         for (ChunkWork.Board board : castle.boards) {
            if (this.index(board.x(), board.z()) >= 0) {
               this.boards.add(board);
            }
         }

         // The castle itself (the polygon castle, CastleShell): its wings, court and grand stair in this chunk, and its
         // entities (step 4).
         if (castle.shell != null) {
            this.blocks.addAll(castle.shell.blocks(this.x0, this.z0, this.x0 + 15, this.z0 + 15));
            for (ChunkWork.Thing t : castle.template == null ? castle.shell.things(this.x0, this.z0, this.x0 + 15, this.z0 + 15) : List.<ChunkWork.Thing>of()) {
               this.thing(t.kind(), t.x(), t.y(), t.z(), t.facing(), t.item());
            }

            // (The rooms' name boards, S4d3 and 0z.7: a template's own in the world, `prebuilt`, which lays them.)
            if (castle.template == null) {
               this.boards.addAll(castle.shell.boards(this.x0, this.z0, this.x0 + 15, this.z0 + 15));
            }
         }
      }
   }

   private void castlePart(int c, int r, int[] box) {
      if (box[2] < this.x0 || box[0] > this.x0 + 15 || box[3] < this.z0 || box[1] > this.z0 + 15) {
         return;
      }

      for (ChunkWork.Block bl : this.b.castleBlocks(c, r)) {
         if (this.index(bl.x(), bl.z()) >= 0) {
            this.blocks.add(bl);
         }
      }
   }

   /** The ground's top at a block of a common piece in this chunk, MIN_VALUE where nothing may stand (a wall, a moat, water). */
   private int commonGround(int x, int z) {
      int c = this.index(x, z);
      if (c < 0 || this.kind[c] == NONE || this.kind[c] == WALL || this.kind[c] == MOAT || this.wet(c, x, z)) {
         return Integer.MIN_VALUE;
      }

      return this.y[c];
   }

   /** A common piece's block, dy over its column's ground (0 replaces the top), in this chunk on ground it may stand on. */
   /**
    * A planted tree (the user's 34th list, 1f.16): a real Minecraft tree, the biome's own (ChunkWork.Tree), on the ground
    * at x, z (its top block `ground`), if its trunk stands in this chunk.
    */
   private void plant(int x, int z, int ground) {
      this.plant(x, z, ground, false);
   }

   /** The same; `big`: the biggest growth that fits (ChunkWork.Tree). */
   private void plant(int x, int z, int ground, boolean big) {
      if (ground != Integer.MIN_VALUE && x >= this.x0 && x < this.x0 + 16 && z >= this.z0 && z < this.z0 + 16) {
         this.trees.add(new ChunkWork.Tree(x, ground + 1, z, hash(x, 13, z), big));
      }
   }

   private void common(int x, int dy, int z, Material m, Material.Shape shape, int facing) {
      int y = this.commonGround(x, z);
      if (y != Integer.MIN_VALUE) {
         this.blocks.add(new ChunkWork.Block(x, y + dy, z, m, shape, facing));
      }
   }

   /**
    * A fence along both banks of a moat (user, 2026-10-14: "there should be fence around moats", so that villagers do
    * not fall in): on every block beside the moat's water that is ground (not a street, a gate's way, a wall or a
    * building), a block above the ground.
    */
   private void moatFences(List<WallLayout.Piece> near) {
      for (int lx = 0; lx < 16; lx++) {
         for (int lz = 0; lz < 16; lz++) {
            int c = lx * 16 + lz;
            int x = this.x0 + lx;
            int z = this.z0 + lz;
            int p = (lx + 1) * 18 + lz + 1;
            // (A street along the bank too, outside the wall: the 39th list's 1k.26, the user's "moats should get fences on the
            // outer ridge ... make sure it is connected all the way round and only stop at draw bridge"; only the gates' ways
            // stay open. Inside the wall a street keeps its way.) (The fence runs up to the way's edge: since 1k.13's wider
            // royal and trade roads a gate's way is as wide as its drawbridge, and a block kept off it left a gap beside
            // each bridge's rail; MoatRingTest, 2026-11-18.)
            boolean street = this.kind[c] == STREET || this.pkind[p] == STREET;
            if (this.kind[c] == MOAT || this.kind[c] == WALL || street && Shapes.inside(this.outerWall, x + 0.5, z + 0.5) || this.kind[c] == LOT && !this.pmoat[p]
               || this.wet(c, x, z) || this.gateWay(x, z) != null || this.moatCell(near, x, z)) {
               continue;
            }

            // (Beside it corner to corner too: on a slanting stretch the bank's blocks touch the water only at their
            // corners, and a fence on the straight neighbours alone met itself only at its posts' corners, with gaps a
            // villager slips through; user, 2026-10-14, asked: "moat fence gaps".)
            boolean bank = false;
            for (int[] n : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {1, -1}, {-1, 1}, {-1, -1}}) {
               int nx = x + n[0];
               int nz = z + n[1];
               bank |= this.moatCell(near, nx, nz) && this.gateWay(nx, nz) == null;
            }

            if (bank) {
               // (Only its own block is taken: a banner or an eave over it stays. On the land as it is where nothing is
               // laid there: the plan's height floated it over the ground, the user's 0w.22, "floating fences around moats".)
               int ground = this.kind[c] != NONE ? this.y[c] : this.real.ground(x, z);
               this.blocks.removeIf(k -> k.x() == x && k.z() == z && k.y() == ground + 1);
               this.blocks.add(new ChunkWork.Block(x, ground + 1, z, Material.TIMBER_RAIL));
            }
         }
      }
   }

   /**
    * The houses (M5 step 1, `Houses`) on the lots that touch this chunk, their blocks in it. Where houses stand close,
    * one's overhang does not overwrite another's walls (user, 2026-10-14: "blocks are missing on houses that are ...
    * too close to each other"): a house's blocks over another house's footprint are left out.
    */
   private void houses() {
      // The pillagers' camps' pieces (M8: see Camps); the first tower, keep, ger or shack of the plan (else its first tent)
      // is the leader's (his chest of loot; a bandits' chief's holds the map to their stash, the plan's "stash").
      int loot = Camps.loot(this.plan.tier());
      if (loot >= 0) {
         int leader = -1;
         int[] stash = null;
         for (CityPlan.Plot plot : this.plan.plots()) {
            if (("stash".equals(plot.use()) || "cavechest".equals(plot.use())) && plot.footprint() != null && stash == null) {
               double[] box = Shapes.box(plot.footprint());
               stash = new int[]{(int)Math.floor(box[0]), (int)Math.floor(box[1])};
            }
         }

         for (String use : new String[]{"ger", "captain", "hull", "shack", "tent"}) {
            for (int p = 0; p < this.plan.plots().size() && leader < 0; p++) {
               leader = use.equals(this.plan.plots().get(p).use()) ? p : -1;
            }
         }

         for (int p : this.b.plots(this.cx, this.cz)) {
            CityPlan.Plot plot = this.plan.plots().get(p);
            int base = this.ground.terrace(p);
            if (Camps.builds(plot) && base != Integer.MIN_VALUE) {
               int from = this.blocks.size();
               Camps.blocks(plot, base, loot, this.x0, this.z0, this.blocks, this.templates, p == leader, this.maps, stash);
               if ("stilts".equals(plot.use()) || "rumtavern".equals(plot.use())) {
                  this.stiltsDown(from, base);
               }
            }

            // (A cove's pier, boardwalk, wreck and cave, on the real ground: stage B.)
            if ("camp".equals(plot.ward()) && Camps.COVE_WATER.contains(plot.use()) && plot.footprint() != null) {
               List<CityPlan.Plot> decks = new ArrayList<>();
               for (CityPlan.Plot q : this.plan.plots()) {
                  if ("camp".equals(q.ward()) && ("pier".equals(q.use()) || "walk".equals(q.use())) && q.footprint() != null) {
                     decks.add(q);
                  }
               }

               Camps.coveWater(plot, decks, this.real, loot, this.x0, this.z0, this.blocks, this.things);
            }
         }
      }

      List<CityPlan.Plot> built = new ArrayList<>();
      List<Integer> bases = new ArrayList<>();
      List<Integer> ids = new ArrayList<>();
      for (int p : this.b.plots(this.cx, this.cz)) {
         CityPlan.Plot plot = this.plan.plots().get(p);
         int base = this.ground.terrace(p);
         if (Houses.builds(plot) && !this.b.moatPlots.contains(p) && !this.b.onRamp(p) && base != Integer.MIN_VALUE) {
            built.add(plot);
            bases.add(base);
            ids.add(p);
         } else if (plot.landmark() != null && LandmarkLayout.FALLBACK.contains(plot.landmark()) && plot.footprint() != null && !this.b.moatPlots.contains(p)
            && !this.b.onRamp(p) && base != Integer.MIN_VALUE && LandmarkLayout.missing(this.b, p, this::around) && !this.crossed(plot.footprint())) {
            // A tavern, inn or village smithy ChatGPT's builder cannot fit (its lot too small): our own house, its board
            // the kind's name, its marker gone.
            // (A farmstead a plain house of one storey, 1m.29.)
            boolean farm = LandmarkLayout.FARMSTEAD.equals(plot.landmark());
            built.add(new CityPlan.Plot(farm ? "house" : plot.landmark(), null, plot.crop(), "smithy".equals(plot.landmark()) || farm ? 1 : Math.max(2, plot.storeys()), plot.ward(), plot.outline(),
               plot.front(), plot.faces(), plot.footprint(), plot.sheds()));
            bases.add(base);
            ids.add(p);
            this.blocks.removeIf(k -> k.material() == Material.MARKER_LANDMARK && Shapes.inside(plot.footprint(), k.x() + 0.5, k.z() + 0.5));
         }
      }

      for (int h = 0; h < built.size(); h++) {
         List<ChunkWork.Block> mine = new ArrayList<>();
         double[] box = Shapes.box(built.get(h).footprint());
         boolean outside = this.outerWall != null && !Shapes.inside(this.outerWall, (box[0] + box[2]) / 2.0, (box[1] + box[3]) / 2.0);
         // The trades' templates first (the carpenter's since 2026-10-31, the cooper's since 2026-11-03: TradeBuildings.PREBUILT),
         // else our house.
         Prebuilt.Placed trade = TradeBuildings.placed(this.b, ids.get(h), built.get(h), bases.get(h), this.around(ids.get(h)));
         if (trade != null) {
            LandmarkLayout.emit(this.b, trade, built.get(h), bases.get(h), this.x0, this.z0, mine, this.templates);
         } else {
            // (The nobles' old mansions in parts went on 2026-11-03: their lots are rich houses, the mansion a template,
            // the user's picks mansion_merge.)
            Houses.blocks(built.get(h), bases.get(h), outside, this.around(ids.get(h)), this.x0, this.z0, mine, this.boards, this.things);
         }
         for (ChunkWork.Block k : mine) {
            boolean other = false;
            for (int o = 0; o < built.size() && !other; o++) {
               other = o != h && Shapes.inside(built.get(o).footprint(), k.x() + 0.5, k.z() + 0.5)
                  && !Shapes.inside(built.get(h).footprint(), k.x() + 0.5, k.z() + 0.5);
            }

            if (!other) {
               this.blocks.add(k);
            }
         }
      }
   }

   /**
    * Each outer gate's name (`SignPosts.gateNames`) on a board over its arch, on the wall's outer face and its inner
    * one (user, 2026-10-14: "the gates should get a unique name").
    */
   private void gateBoards() {
      for (SignPosts.GateName name : SignPosts.gateNames(this.plan)) {
         if (name.x() < this.x0 - 24 || name.x() > this.x0 + 40 || name.z() < this.z0 - 24 || name.z() > this.z0 + 40) {
            continue;
         }

         WallLayout.Gate g = null;
         double near = 4.0;
         for (WallLayout.Gate q : this.b.walls.gates) {
            double d = Fast.hypot(q.x() - name.x(), q.z() - name.z());
            if (d < near) {
               near = d;
               g = q;
            }
         }

         if (g == null) {
            continue;
         }

         double nx = -g.dz();
         double nz = g.dx();
         if (nx * (g.x() - this.plan.centreX()) + nz * (g.z() - this.plan.centreZ()) < 0.0) {
            nx = -nx;
            nz = -nz;
         }

         for (int side : new int[]{1, -1}) {
            // From the gate's middle out (or in) to the first block clear of the wall: the board hangs on the wall's face.
            int bx = Integer.MIN_VALUE;
            int bz = Integer.MIN_VALUE;
            for (double s = 0.5; s <= 12.0; s += 0.5) {
               double px = g.x() + nx * side * s;
               double pz = g.z() + nz * side * s;
               if (!this.inWall(px, pz)) {
                  bx = (int)Math.floor(px);
                  bz = (int)Math.floor(pz);
                  break;
               }
            }

            if (bx != Integer.MIN_VALUE && this.index(bx, bz) >= 0) {
               this.boards.add(new ChunkWork.Board(bx, g.floor() + g.height() + 1, bz, facing(nx * side, nz * side), false, List.of(name.name())));
            }
         }
      }
   }

   /** Whether a point is under a wall's own body (its pieces, not the towers or the moat's band). */
   private boolean inWall(double px, double pz) {
      for (WallLayout.Piece p : this.b.walls.pieces) {
         if (Math.max(p.ax(), p.bx()) + 8 < px || Math.min(p.ax(), p.bx()) - 8 > px || Math.max(p.az(), p.bz()) + 8 < pz || Math.min(p.az(), p.bz()) - 8 > pz) {
            continue;
         }

         if (segment(px, pz, p.ax(), p.az(), p.bx(), p.bz()) <= p.half() + 0.5) {
            return true;
         }
      }

      return false;
   }

   /** The buildings' name boards in this chunk (M5 step 5). */
   private final List<ChunkWork.Board> boards = new ArrayList<>();
   private final List<ChunkWork.Thing> things = new ArrayList<>();
   private final List<ChunkWork.Template> templates = new ArrayList<>();
   private final List<ChunkWork.TreasureMap> maps = new ArrayList<>();

   /** Who owns each block, for the houses' doors and paths (see owner). */
   private final java.util.Map<Long, Integer> owners = new java.util.HashMap<>();

   /**
    * Who a block belongs to, from the plan alone (as `planned` reads it): the first lot whose outline holds it (but a
    * shed's, a field's or a moat lot's: -2), -1 a street (or a ramp), -2 nobody walks there (off the plan, water, by a
    * wall or tower).
    */
   /** Whether a demesne field (CastleSpare's, LotGarden.DEMESNE) of the chunk's plots holds point px, pz. */
   private boolean demesneAt(int[] plots, double px, double pz) {
      for (int q : plots) {
         CityPlan.Plot o = this.plan.plots().get(q);
         if (LotGarden.DEMESNE.equals(o.ward()) && Shapes.inside(o.outline(), px, pz)) {
            return true;
         }
      }

      return false;
   }

   private int owner(int x, int z) {
      return this.owners.computeIfAbsent(((long)x << 32) ^ (z & 0xffffffffL), k -> {
         double px = x + 0.5;
         double pz = z + 0.5;
         if (!this.ground.covers(px, pz) || this.ground.kind(px, pz) == GroundPlan.WATER || this.walled(px, pz)) {
            return -2;
         }

         if (this.ground.ramp(px, pz)) {
            return -1;
         }

         for (int p : this.b.plots(Math.floorDiv(x, 16), Math.floorDiv(z, 16))) {
            CityPlan.Plot q = this.plan.plots().get(p);
            if (!Shapes.inside(q.outline(), px, pz)) {
               continue;
            }

            for (List<double[]> shed : q.sheds()) {
               if (Shapes.inside(shed, px, pz)) {
                  return -2;
               }
            }

            return this.ground.terrace(p) == Integer.MIN_VALUE || this.b.moatPlots.contains(p) ? -2 : p;
         }

         return this.ground.kind(px, pz) == GroundPlan.STREET ? -1 : -2;
      });
   }

   /**
    * Whether a wall, tower or moat crosses a footprint (walled at any block of it): a landmark's lot a wall settled
    * across after the town was laid out gets no house in its place (a river city's barracks, 2026-11-03).
    */
   private boolean crossed(List<double[]> footprint) {
      double[] box = Shapes.box(footprint);
      for (int x = (int)Math.floor(box[0]); x < Math.ceil(box[2]); x++) {
         for (int z = (int)Math.floor(box[1]); z < Math.ceil(box[3]); z++) {
            if (Shapes.inside(footprint, x + 0.5, z + 0.5) && this.walled(x + 0.5, z + 0.5)) {
               return true;
            }
         }
      }

      return false;
   }

   /** The walls, towers and moat near this chunk (within NEAR_WALLS), for walled: found on the first ask. */
   private List<WallLayout.Piece> nearPieces;
   private List<WallLayout.Piece> nearMoat;
   private List<WallLayout.Tower> nearTowers;
   /** How far round the chunk the houses' doors and paths look (blocks): a house's size and its path. */
   private static final double NEAR_WALLS = 64.0;
   /** A house within this many blocks of the plan's water (a short walk to the shore) is a fisherman's (FK-5). */
   static final double WATERSIDE = 30.0;

   /** A wall's turret where it stops at a river (BR-12) rises this many blocks over its walk. */
   static final int RIVER_TURRET = 4;
   /** And takes the wall's last blocks this far from the river. */
   static final int RIVER_TURRET_LONG = 3;

   /**
    * Whether a wall's block (its outward way ox, oz) is one of its last RIVER_TURRET_LONG before a river, along the wall,
    * and not over the river itself.
    */
   private boolean riverEnd(int x, int z, double ox, double oz) {
      if (this.real.river(x, z)) {
         return false;
      }

      for (int side : new int[]{-1, 1}) {
         for (int k = 1; k <= RIVER_TURRET_LONG; k++) {
            if (this.real.river((int)Math.floor(x + 0.5 - oz * side * k), (int)Math.floor(z + 0.5 + ox * side * k))) {
               return true;
            }
         }
      }

      return false;
   }

   /** A tower's door at its foot into a lot's yard counts as this much farther from its ladder (see hollow). */
   private static final double YARD_DOOR = 100.0;
   /** Points this far inside the near window are tested against its pieces alone (a moat's band is the widest reach). */
   private static final double NEAR_MARGIN = 20.0;

   /** The walls' towers but those with a block over a river (see towers()), found on the first ask. */
   private List<WallLayout.Tower> towers;
   /** And those left out (by identity), for the far points' grid (WallIndex), which lists them all. */
   final java.util.Set<WallLayout.Tower> riverTowers = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
   /**
    * Whether walled tests its far points against the walls' grid (WallIndex, the performance pass of 2026-11-25), or, off,
    * against every piece as before; the same answers (WallIndexTest).
    */
   static final ThreadLocal<Boolean> WALL_INDEX = ThreadLocal.withInitial(() -> true);

   /**
    * The walls' towers, but none standing in a river (user, 2026-10-14: "there shouldnt be walls over a river in the
    * first place, cos i want the river to be completely navigable for the player and also for the ai"): a tower with any
    * block of its footprint over a river's water is left out whole (it stood in the river on a pier). Only the towers
    * that can reach this chunk are asked about (the river is read within a chunk of it).
    */
   private List<WallLayout.Tower> towers() {
      if (this.towers == null) {
         this.towers = new ArrayList<>();
         for (WallLayout.Tower t : this.b.walls.towers) {
            if (!this.inRiver(t)) {
               this.towers.add(t);
            } else {
               this.riverTowers.add(t);
            }
         }
      }

      return this.towers;
   }

   /** A wall's run between two open places (the real river, a tower left out on it) shorter than this is left out. */
   static final int STUB_RUN = 8;

   /**
    * Whether a wall's column at x, z is on a stub (the 39th list's 1k.23, the user's "left over pillars from a wall that is
    * on river shores": where the real river runs along the wall's line, the wall is open over it, and the bits of line on
    * dry patches between stood as thin pillars): its piece's line runs into the open within STUB_RUN on both sides.
    */
   private boolean stub(WallLayout.Piece p, int x, int z) {
      double len = Fast.hypot(p.bx() - p.ax(), p.bz() - p.az());
      if (len < 1.0) {
         return false;
      }

      double ux = (p.bx() - p.ax()) / len;
      double uz = (p.bz() - p.az()) / len;
      double t = (x + 0.5 - p.ax()) * ux + (z + 0.5 - p.az()) * uz;
      double sx = p.ax() + ux * t;
      double sz = p.az() + uz * t;
      if (this.open(sx, sz)) {
         return false;
      }

      int before = 0;
      int after = 0;
      for (int k = 1; k < STUB_RUN && (before == 0 || after == 0); k++) {
         before = before == 0 && this.open(sx - ux * k, sz - uz * k) ? k : before;
         after = after == 0 && this.open(sx + ux * k, sz + uz * k) ? k : after;
      }

      return before > 0 && after > 0 && before + after - 1 < STUB_RUN;
   }

   /** Whether a wall's line is open at px, pz: the real river, or a stone tower left out on it (towers(), inRiver). */
   private boolean open(double px, double pz) {
      if (this.real.river((int)Math.floor(px), (int)Math.floor(pz))) {
         return true;
      }

      for (WallLayout.Tower t : this.b.walls.towers) {
         if (t.kind() == WallLayout.Kind.STONE && Fast.hypot(px - t.x(), pz - t.z()) <= t.radius() && !this.towers().contains(t)) {
            return true;
         }
      }

      return false;
   }

   /**
    * Whether a tower stands on the real river and is left out. Never a span's shore tower (the 39th list's 1k.21, the
    * user's "settlement wall bridge failing to generate proeperly": where the real river ran wider than the plan's, the
    * span's tower on the bank was left out, the wall under it standing as a fragment on the dry part and the span ending
    * in the air): it stands whole, on a pier from the bed where it is in the water (walls()).
    */
   private boolean inRiver(WallLayout.Tower t) {
      for (WallLayout.Span s : this.b.walls.spans) {
         // (Its columns over the river are left open all the same, walls(): the river kept navigable, RiverWallTest.)
         if (Fast.hypot(t.x() - s.ax(), t.z() - s.az()) <= 1.0 || Fast.hypot(t.x() - s.bx(), t.z() - s.bz()) <= 1.0) {
            return false;
         }
      }

      double r = t.radius();
      if (t.x() - r < this.x0 - 14 || t.x() + r > this.x0 + 30 || t.z() - r < this.z0 - 14 || t.z() + r > this.z0 + 30) {
         return false; // (too far to build anything here, and the river there is not ours to read)
      }

      for (int x = (int)Math.floor(t.x() - r); x <= (int)Math.floor(t.x() + r); x++) {
         for (int z = (int)Math.floor(t.z() - r); z <= (int)Math.floor(t.z() + r); z++) {
            if (Fast.hypot(x + 0.5 - t.x(), z + 0.5 - t.z()) <= r && this.real.river(x, z)) {
               return true;
            }
         }
      }

      return false;
   }

   /** Whether a point is inside one of the plan's walls (outer, inner, the castle's) or a barbican's court. */
   private boolean enclosed(double px, double pz) {
      for (CityPlan.Wall w : this.plan.walls()) {
         if (Shapes.inside(w.line(), px, pz)) {
            return true;
         }
      }

      return this.inBarbican(px, pz);
   }

   /** Whether a point lies in a barbican's court (or its walls). */
   private boolean inBarbican(double px, double pz) {
      for (WallLayout.Barbican bb : this.b.walls.barbicans) {
         double rx = px - bb.x();
         double rz = pz - bb.z();
         double out = rx * bb.ox() + rz * bb.oz();
         if (out >= 0.0 && out <= bb.to() && Math.abs(rx * bb.dx() + rz * bb.dz()) <= bb.half()) {
            return true;
         }
      }

      return false;
   }

   /** Whether a block is under a wall or a tower, or in the moat's band (berm and water): no path runs there. */
   boolean walled(double px, double pz) {
      return this.walled(px, pz, null);
   }

   /** How far a point is from the nearest town wall piece's side or tower's shell nearby (blocks; far: a large number). */
   private double wallGap(double px, double pz) {
      this.walled(px, pz);
      double gap = 1000.0;
      for (WallLayout.Piece p : this.nearPieces) {
         gap = Math.min(gap, segment(px, pz, p.ax(), p.az(), p.bx(), p.bz()) - p.half());
      }

      for (WallLayout.Tower t : this.nearTowers) {
         gap = Math.min(gap, Fast.hypot(px - t.x(), pz - t.z()) - t.radius());
      }

      return gap;
   }

   /** The same, but for the tower `own` (a tower's own door opens beside its shell). */
   boolean walled(double px, double pz, WallLayout.Tower own) {
      if (this.nearPieces == null) {
         double x0 = this.x0 - NEAR_WALLS;
         double z0 = this.z0 - NEAR_WALLS;
         double x1 = this.x0 + 16 + NEAR_WALLS;
         double z1 = this.z0 + 16 + NEAR_WALLS;
         this.nearPieces = new ArrayList<>();
         this.nearMoat = new ArrayList<>();
         this.nearTowers = new ArrayList<>();
         for (WallLayout.Piece p : this.b.walls.pieces) {
            if (Math.max(p.ax(), p.bx()) >= x0 && Math.min(p.ax(), p.bx()) <= x1 && Math.max(p.az(), p.bz()) >= z0 && Math.min(p.az(), p.bz()) <= z1) {
               this.nearPieces.add(p);
            }
         }

         for (WallLayout.Piece p : this.b.walls.moat ? this.b.walls.moatPieces : List.<WallLayout.Piece>of()) {
            double r = p.half() + MOAT_BERM + MOAT_WIDTH + 1.0;
            if (Math.max(p.ax(), p.bx()) + r >= x0 && Math.min(p.ax(), p.bx()) - r <= x1 && Math.max(p.az(), p.bz()) + r >= z0
               && Math.min(p.az(), p.bz()) - r <= z1) {
               this.nearMoat.add(p);
            }
         }

         for (WallLayout.Tower t : this.towers()) {
            if (t.x() >= x0 - t.radius() && t.x() <= x1 + t.radius() && t.z() >= z0 - t.radius() && t.z() <= z1 + t.radius()) {
               this.nearTowers.add(t);
            }
         }
      }

      // A point farther out than the near pieces reach (the door path pass asks round buildings up to three chunks off:
      // DoorPaths) is tested against all the walls, so every chunk answers alike.
      boolean far = px < this.x0 - NEAR_WALLS + NEAR_MARGIN || px > this.x0 + 16 + NEAR_WALLS - NEAR_MARGIN || pz < this.z0 - NEAR_WALLS + NEAR_MARGIN
         || pz > this.z0 + 16 + NEAR_WALLS - NEAR_MARGIN;
      if (far && WALL_INDEX.get()) {
         return this.walledFar(px, pz, own);
      }

      List<WallLayout.Piece> moatPieces = !far ? this.nearMoat : this.b.walls.moat ? this.b.walls.moatPieces : List.of();
      List<WallLayout.Piece> pieces = far ? this.b.walls.pieces : this.nearPieces;
      List<WallLayout.Tower> towers = far ? this.towers() : this.nearTowers;
      // (The moat's band lies outside the walls only: inside, the ground by the wall is the town's.)
      for (WallLayout.Piece p : moatPieces) {
         if (segment(px, pz, p.ax(), p.az(), p.bx(), p.bz()) - p.half() <= MOAT_BERM + MOAT_WIDTH + 0.5 && !this.enclosed(px, pz)) {
            return true;
         }
      }

      for (WallLayout.Piece p : pieces) {
         if (segment(px, pz, p.ax(), p.az(), p.bx(), p.bz()) <= p.half() + 0.5) {
            return true;
         }
      }

      for (WallLayout.Tower t : towers) {
         if (t != own && Fast.hypot(px - t.x(), pz - t.z()) <= t.radius() + 0.5) {
            return true;
         }
      }

      return false;
   }

   /**
    * walled for a point past the near window: the same tests against the pieces the walls' grid lists for its square
    * (WallIndex), and the towers but those left out over a river (towers()).
    */
   private boolean walledFar(double px, double pz, WallLayout.Tower own) {
      WallIndex index = WallIndex.of(this.b.walls);
      int in = -1;
      for (WallLayout.Piece p : index.moat(px, pz)) {
         if (segment(px, pz, p.ax(), p.az(), p.bx(), p.bz()) - p.half() <= MOAT_BERM + MOAT_WIDTH + 0.5) {
            if (in < 0) {
               in = this.enclosed(px, pz) ? 1 : 0;
            }

            if (in == 0) {
               return true;
            }
         }
      }

      for (WallLayout.Piece p : index.pieces(px, pz)) {
         if (segment(px, pz, p.ax(), p.az(), p.bx(), p.bz()) <= p.half() + 0.5) {
            return true;
         }
      }

      WallLayout.Tower[] towers = index.towers(px, pz);
      if (towers.length > 0) {
         this.towers();
      }

      for (WallLayout.Tower t : towers) {
         if (t != own && Fast.hypot(px - t.x(), pz - t.z()) <= t.radius() + 0.5 && !this.riverTowers.contains(t)) {
            return true;
         }
      }

      return false;
   }

   /** The churchyards' graves (Graveyard), each gate toward the nearest church, chapel or cathedral within 60 blocks. */
   private void graveyards() {
      for (int p : this.b.plots(this.cx, this.cz)) {
         CityPlan.Plot plot = this.plan.plots().get(p);
         int base = this.ground.terrace(p);
         if (!Graveyard.builds(plot) || base == Integer.MIN_VALUE || this.b.moatPlots.contains(p)) {
            continue;
         }

         double[] mid = Shapes.centre(plot.outline());
         double[] church = null;
         double best = 60.0;
         for (CityPlan.Plot q : this.plan.plots()) {
            if (q.footprint() == null || !("church".equals(q.landmark()) || "chapel".equals(q.landmark()) || "cathedral".equals(q.landmark()))) {
               continue;
            }

            double[] c = Shapes.centre(q.footprint());
            double d = Fast.hypot(c[0] - mid[0], c[1] - mid[1]);
            if (d < best) {
               best = d;
               church = c;
            }
         }

         Graveyard.blocks(plot, church, this.b.style.climate() == Style.Climate.HOT, base, this.x0, this.z0, this.blocks, this.boards);
      }
   }

   /**
    * Whether lot `o` is the market square: open ground to walk on, a street to the buildings round it (the town hall
    * faces it: merge of ChatGPT's landmarks, 2026-10-15).
    */
   private boolean square(int o) {
      return o >= 0 && "market".equals(this.plan.plots().get(o).landmark()) && this.ground.terrace(o) != Integer.MIN_VALUE;
   }

   /**
    * The door path pass (0t.43, see DoorPaths): the paths it lays (over a street's grass verge, from a landmark's side
    * doors over its lot and the streets) on this chunk's grass columns. The buildings within a chunk of this one are asked
    * (their paths reach no farther than DoorPaths.REACH beyond their lots: three chunks at the most).
    */
   private void doorPaths() {
      java.util.Set<Integer> seen = new java.util.HashSet<>();
      for (int i = -3; i <= 3; i++) {
         for (int j = -3; j <= 3; j++) {
            for (int p : this.b.plots(this.cx + i, this.cz + j)) {
               if (!seen.add(p)) {
                  continue;
               }

               this.layPath(DoorPaths.paths(this.b, p, this::around, this.outerWall, this.castles, this::garden));
            }
         }
      }

      // Every structure's way in joined to a street or lane (LIST-38 1j.16): its paths run at most DoorPaths.FAR steps from it.
      java.util.Set<Integer> structures = new java.util.HashSet<>();
      for (int i = -STRUCTURE_CHUNKS; i <= STRUCTURE_CHUNKS; i++) {
         for (int j = -STRUCTURE_CHUNKS; j <= STRUCTURE_CHUNKS; j++) {
            for (int p : this.b.plots(this.cx + i, this.cz + j)) {
               if (structures.add(p)) {
                  this.layPath(this.structurePath(p), true);
               }
            }
         }
      }

      // The wall towers' doors at their feet (the user's answer of 2026-10-17, "wall-tower doors").
      List<WallLayout.Tower> towers = this.towers();
      for (int i = 0; i < towers.size(); i++) {
         WallLayout.Tower t = towers.get(i);
         double reach = DoorPaths.REACH + t.radius() + 2.0;
         if (t.x() + reach >= this.x0 && t.x() - reach <= this.x0 + 15 && t.z() + reach >= this.z0 && t.z() - reach <= this.z0 + 15) {
            this.layPath(this.towerPath(i, t));
         }
      }
   }

   /** The chunks round one a structure's joining path is asked of (DoorPaths.FAR steps, and its way out of its lot, in chunks). */
   private static final int STRUCTURE_CHUNKS = 7;
   /** Where structure paths are kept in BuildPlan.doorPaths (above the lots' numbers; the towers' are negative). */
   private static final int STRUCTURE_KEY = 1 << 28;

   /** Where the trails are marked worked out in BuildPlan.doorPaths (1m.31; above every structure's key). */
   private static final int TRAILS_KEY = Integer.MAX_VALUE;
   /** How many times a structure with no way to an existing path tries again over the trails laid before it (1m.31). */
   private static final int TRAIL_PASSES = 4;

   /**
    * The path from structure `p`'s way in (DoorPaths.front) to the nearest existing path, two wide, in the material of the
    * street it joins (LIST-38 1j.16, the user's "pathing to the entrance of all structures", their pick "Match the street it
    * joins"): over its own lot, the streets, open lots and the open land (not the other lots, fields, water or walls).
    * 1m.31 (the user's "i want paths like that for every settlement ... for both structures inside and outside the walls",
    * "from the existing paths, for every structure's door that is not touching the existing paths",
    * docs/picks/door-trails-2026-11-19.json): an existing path is a laid street, lane or road (its paving, not a grass
    * verge nor a camp's grass ring), a wall's gate, or a trail laid in an earlier pass: every structure of the plan is
    * joined in passes, those with no way to the streets and gates trying again over the first ones' trails (dirt paths),
    * so the trails branch from the streets and gates to every door. Worked out once for the whole plan.
    */
   private List<long[]> structurePath(int p) {
      if (!this.b.doorPaths.containsKey(TRAILS_KEY)) {
         synchronized (this.b.doorPaths) {
            if (!this.b.doorPaths.containsKey(TRAILS_KEY)) {
               this.trails();
            }
         }
      }

      return this.b.doorPaths.getOrDefault(STRUCTURE_KEY + p, List.of());
   }

   /** Every structure's path (structurePath), in passes, put in BuildPlan.doorPaths; TRAILS_KEY last, once all are in. */
   private void trails() {
      java.util.Map<Integer, List<long[]>> done = new java.util.HashMap<>();
      java.util.Set<Long> laid = new java.util.HashSet<>();
      // (A pillagers' or pirates' site's streets may be grass (a camp's rings, the lawn of 1k.9): there only a paved one is a
      // path; a villagers' street joined at its verge as before.)
      com.settlements2.core.city.archetype.Tier tier = com.settlements2.core.city.archetype.Tier.byId(this.plan.tier());
      boolean paved = tier != null && tier.pillager;
      List<Integer> left = new ArrayList<>();
      for (int p = 0; p < this.plan.plots().size(); p++) {
         left.add(p);
      }

      for (int pass = 0; pass < TRAIL_PASSES && !left.isEmpty(); pass++) {
         java.util.Set<Long> before = pass == 0 ? java.util.Set.of() : new java.util.HashSet<>(laid);
         List<Integer> again = new ArrayList<>();
         for (int p : left) {
            List<long[]> path = this.joinStructure(p, before, paved);
            if (path == null) {
               again.add(p);
               continue;
            }

            done.put(STRUCTURE_KEY + p, path);
            for (long[] c : path) {
               laid.add(DoorPaths.col((int)c[0], (int)c[1]));
            }
         }

         // 1m.75 (the user's pirate cove #252, 2026-11-20: "the path system on pirate coves ... is not working"; no laid
         // street on its shore, so no door had a way to join and none was laid): where the first pass joins nothing, the
         // trails start at the door nearest the doors' middle, the rest joining it and each other in the passes after.
         if (pass == 0 && laid.isEmpty() && !again.isEmpty()) {
            int hub = -1;
            int[] at = null;
            double mx = 0.0;
            double mz = 0.0;
            java.util.Map<Integer, int[]> fronts = new java.util.LinkedHashMap<>();
            for (int p : again) {
               int[] s = DoorPaths.front(this.b, p, this::around);
               if (s != null) {
                  fronts.put(p, s);
                  mx += s[0];
                  mz += s[1];
               }
            }

            double best = Double.MAX_VALUE;
            for (java.util.Map.Entry<Integer, int[]> e : fronts.entrySet()) {
               double d = Fast.hypot(e.getValue()[0] - mx / fronts.size(), e.getValue()[1] - mz / fronts.size());
               if (d < best) {
                  best = d;
                  hub = e.getKey();
                  at = e.getValue();
               }
            }

            if (at != null) {
               done.put(STRUCTURE_KEY + hub, List.of(new long[]{at[0], at[1], Material.DIRT_PATH.ordinal()}));
               for (int a = -1; a <= 1; a++) {
                  for (int c = -1; c <= 1; c++) {
                     laid.add(DoorPaths.col(at[0] + a, at[1] + c));
                  }
               }

               again.remove(Integer.valueOf(hub));
            }
         }

         left = again;
      }

      this.b.doorPaths.putAll(done);
      this.b.doorPaths.put(TRAILS_KEY, List.of());
   }

   /**
    * Structure p's path to an existing path or to one of `trails` (structurePath); empty when it has no way in or its way
    * in touches one already; null when none was found (to try again over later trails).
    */
   private List<long[]> joinStructure(int p, java.util.Set<Long> trails, boolean paved) {
      int[] s = DoorPaths.front(this.b, p, this::around);
      if (s == null) {
         return List.of();
      }

      CityPlan.Plot plot = this.plan.plots().get(p);
      DoorPaths.Lines lines = DoorPaths.Lines.near(this.b, new double[]{s[0], s[1], s[0], s[1]}, DoorPaths.FAR + 6.0, this.outerWall, this.castles);
      // (An outpost's lot open to the land round it (faces "none": its buildings since 1k.7, its public works) ends its way
      // in at its template's front, inside its own footprint: only the template's own ground is closed to the path.)
      Prebuilt.Placed open = com.settlements2.core.city.archetype.Tier.OUTPOST.id.equals(this.plan.tier()) && "none".equals(plot.faces())
         && Prebuilt.has(plot.landmark()) ? LandmarkLayout.placed(this.b, p, plot, this::around) : null;
      DoorPaths.Ground g = new DoorPaths.Ground() {
         @Override
         public int height(int x, int z) {
            int o = ChunkLayout.this.owner(x, z);
            double px = x + 0.5;
            double pz = z + 0.5;
            if (o == p) {
               boolean built = open != null ? x >= open.x() && x < open.x() + open.w() && z >= open.z() && z < open.z() + open.d()
                  : Shapes.inside(plot.footprint(), px, pz);
               return built ? Houses.Around.BLOCKED : ChunkLayout.this.ground.terrace(p);
            }

            if (o >= 0) {
               return DoorPaths.open(ChunkLayout.this.b, o) ? ChunkLayout.this.ground.terrace(o) : Houses.Around.BLOCKED;
            }

            if (o == -1 || ChunkLayout.this.openLand(x, z)) {
               return (int)Math.round(ChunkLayout.this.ground.target(px, pz));
            }

            return Houses.Around.BLOCKED;
         }

         @Override
         public boolean joined(int x, int z) {
            return lines.street(x, z) && (!paved || lines.paved(x, z)) || ChunkLayout.this.b.inGate(x, z) || trails.contains(DoorPaths.col(x, z));
         }
      };
      List<long[]> path = DoorPaths.join(s[0], s[1], g, DoorPaths.FAR);
      if (path.isEmpty() && !g.joined(s[0], s[1])) {
         // (None over its own lot, the streets and the open ground: over the neighbours' yards, a block off their houses,
         // the 39th list's 1k.35, the user's pick "both" of 2026-11-15.)
         DoorPaths.Ground yards = new DoorPaths.Ground() {
            @Override
            public int height(int x, int z) {
               int h = g.height(x, z);
               return h != Houses.Around.BLOCKED ? h : ChunkLayout.this.yard(p, x, z);
            }

            @Override
            public boolean joined(int x, int z) {
               return g.joined(x, z);
            }
         };
         path = DoorPaths.join(s[0], s[1], yards, DoorPaths.FAR);
      }

      if (path.isEmpty()) {
         if (!g.joined(s[0], s[1])) {
            return null;
         }

         // (Its way in leaves its own ground right at the street's edge: that block's path, the street's material.)
         return this.owner(s[0], s[1]) == p && lines.street(s[0], s[1]) && g.height(s[0], s[1]) != Houses.Around.BLOCKED
            ? List.of(new long[]{s[0], s[1], lines.joining(s[0], s[1]).ordinal()}) : List.of();
      }

      // (Its material is the paved street's it joins: its blocks beside the path's end nearest the street; a gate's or a
      // trail's, dirt path.)
      long[] end = path.get(0);
      Material m = Material.DIRT_PATH;
      for (int a = -2; a <= 2; a++) {
         for (int c = -2; c <= 2; c++) {
            int ex = (int)end[0] + a;
            int ez = (int)end[1] + c;
            if (lines.street(ex, ez) && (!paved || lines.paved(ex, ez))) {
               m = lines.joining(ex, ez);
            }
         }
      }

      List<long[]> out = new ArrayList<>();
      for (long[] cell : path) {
         out.add(new long[]{cell[0], cell[1], m.ordinal()});
      }

      return out;
   }

   /**
    * Block x, z's height where it is another lot's yard that lot p's way may cross (1k.35): a lot of a house or a trade
    * (not a field, a landmark's or the castle's), its terrace laid, a block clear of its footprint and its sheds; else
    * Houses.Around.BLOCKED.
    */
   private int yard(int p, int x, int z) {
      int o = this.owner(x, z);
      if (o < 0 || o == p || this.b.moatPlots.contains(o) || this.ground.terrace(o) == Integer.MIN_VALUE) {
         return Houses.Around.BLOCKED;
      }

      CityPlan.Plot q = this.plan.plots().get(o);
      if (q.landmark() != null || q.crop() != null || q.footprint() == null) {
         return Houses.Around.BLOCKED;
      }

      double px = x + 0.5;
      double pz = z + 0.5;
      if (Shapes.inside(q.footprint(), px, pz) || Shapes.edge(px, pz, q.footprint()) < YARD_CLEAR) {
         return Houses.Around.BLOCKED;
      }

      if (q.sheds() != null) {
         for (List<double[]> shed : q.sheds()) {
            if (Shapes.inside(shed, px, pz) || Shapes.edge(px, pz, shed) < YARD_CLEAR) {
               return Houses.Around.BLOCKED;
            }
         }
      }

      return this.ground.terrace(o);
   }

   /** A way over a neighbour's yard keeps this far (blocks) from its house and sheds (1k.35). */
   private static final double YARD_CLEAR = 1.5;

   /** Whether block x, z is open land: ground of the plan, no water, wall or lot on it (the ground between the lots). */
   private boolean openLand(int x, int z) {
      double px = x + 0.5;
      double pz = z + 0.5;
      if (!this.ground.covers(px, pz) || this.ground.kind(px, pz) == GroundPlan.WATER || this.walled(px, pz) || this.ground.ramp(px, pz)) {
         return false;
      }

      for (int p : this.b.plots(Math.floorDiv(x, 16), Math.floorDiv(z, 16))) {
         if (Shapes.inside(this.plan.plots().get(p).outline(), px, pz)) {
            return false;
         }
      }

      return true;
   }

   /** A door path's blocks in this chunk: only on grass (a street, a lot, the ground by a wall), nothing paved or built over. */
   private void layPath(List<long[]> cells) {
      this.layPath(cells, false);
   }

   /** As above; `open`: also on the land between the lots, which is left as it grows otherwise (a structure's path across it, LIST-38 1j.16). */
   private void layPath(List<long[]> cells, boolean open) {
      for (long[] cell : cells) {
         int c = this.index((int)cell[0], (int)cell[1]);
         if (open && c >= 0 && this.kind[c] == NONE && this.openLand((int)cell[0], (int)cell[1]) && !this.real.water((int)cell[0], (int)cell[1])) {
            this.kind[c] = EASED;
            this.y[c] = this.unpitted((int)cell[0], (int)cell[1]);
            this.top[c] = Material.values()[(int)cell[2]];
            this.pathed.add(c);
            continue;
         }

         // (And over a house's croft, 1m.24: the path takes its crop, LOT_GARDEN_OFF.)
         if (c >= 0 && this.kind[c] != NONE && this.kind[c] != WALL && this.kind[c] != MOAT && (this.top[c] == Material.GRASS || open && this.top[c] == Material.NATURAL
            || this.top[c] == Material.FARMLAND && this.kind[c] == LOT && this.lotCells.contains(c))) {
            this.top[c] = Material.values()[(int)cell[2]];
            this.pathed.add(c);
         }
      }
   }

   /**
    * The path from tower `t`'s door at its foot (towers()'s number `index`) to the nearest paved street (DoorPaths.join):
    * over the streets and the ground round the tower's foot. Worked out once (BuildPlan.doorPaths, under -1 - index).
    */
   private List<long[]> towerPath(int index, WallLayout.Tower t) {
      return this.b.doorPaths.computeIfAbsent(-1 - index, k -> {
         Hollow h = this.hollow(t);
         if (h == null || h.doorX() == Integer.MIN_VALUE) {
            return List.of();
         }

         // (The door's facing is its block's; it opens the other way, into the town.)
         int[][] dirs = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
         int[] out = dirs[(h.doorFacing() + 2) % 4];
         DoorPaths.Lines lines = DoorPaths.Lines.near(this.b, new double[]{t.x(), t.z(), t.x(), t.z()}, DoorPaths.REACH + t.radius() + 4.0, this.outerWall,
            this.castles);
         DoorPaths.Ground g = new DoorPaths.Ground() {
            @Override
            public int height(int x, int z) {
               double px = x + 0.5;
               double pz = z + 0.5;
               int o = ChunkLayout.this.owner(x, z);
               // (A street, or the ring of ground round the tower's shell, which the walls keep from the lots.)
               boolean ring = o == -2 && !within(t, x, z) && Fast.hypot(px - t.x(), pz - t.z()) <= t.radius() + 0.5 && ChunkLayout.this.ground.covers(px, pz)
                  && ChunkLayout.this.ground.kind(px, pz) != GroundPlan.WATER && !ChunkLayout.this.walled(px, pz, t);
               if (o >= 0 && DoorPaths.open(ChunkLayout.this.b, o)) {
                  return ChunkLayout.this.ground.terrace(o);
               }

               return o == -1 || ring ? (int)Math.round(ChunkLayout.this.ground.target(px, pz)) : Houses.Around.BLOCKED;
            }

            @Override
            public boolean joined(int x, int z) {
               return ChunkLayout.this.owner(x, z) == -1 && lines.paved(x, z);
            }
         };
         return DoorPaths.join(h.doorX() + out[0], h.doorZ() + out[1], g);
      });
   }

   /** The ground round the house on lot `p` (Houses.Around): its own yard at its terrace, and the streets. */
   private Houses.Around around(int p) {
      return new Houses.Around() {
         @Override
         public int height(int x, int z) {
            int o = ChunkLayout.this.owner(x, z);
            return o == p ? ChunkLayout.this.ground.terrace(p) : o == -1 ? (int)Math.round(ChunkLayout.this.ground.target(x + 0.5, z + 0.5))
               : ChunkLayout.this.square(o) ? ChunkLayout.this.ground.terrace(o) : BLOCKED;
         }

         @Override
         public boolean street(int x, int z) {
            int o = ChunkLayout.this.owner(x, z);
            return o == -1 || ChunkLayout.this.square(o);
         }

         @Override
         public int yard(int x, int z) {
            return ChunkLayout.this.yard(p, x, z);
         }

         @Override
         public Material paving(int x, int z) {
            return ChunkLayout.this.paving(x + 0.5, z + 0.5);
         }

         @Override
         public String tier() {
            return ChunkLayout.this.plan.tier();
         }

         @Override
         public boolean walled() {
            return !ChunkLayout.this.b.walls.pieces.isEmpty();
         }

         @Override
         public boolean ringed(CityPlan.Plot plot) {
            return Houses.ringed(ChunkLayout.this.plan, plot);
         }

         @Override
         public boolean hot() {
            return ChunkLayout.this.b.style.climate() == Style.Climate.HOT;
         }

         @Override
         public boolean cold() {
            return ChunkLayout.this.b.style.climate() == Style.Climate.COLD;
         }

         @Override
         public int plot() {
            return p;
         }

         @Override
         public int lot(int x, int z) {
            return ChunkLayout.this.owner(x, z);
         }

         @Override
         public boolean waterside() {
            // (The plan's water within WATERSIDE blocks of the house's middle, looked at round it.)
            CityPlan.Plot plot = ChunkLayout.this.plan.plots().get(p);
            if (plot.footprint() == null) {
               return false;
            }

            double[] c = Shapes.centre(plot.footprint());
            for (double r = 6.0; r <= WATERSIDE; r += 4.0) {
               for (int a = 0; a < 8; a++) {
                  if (ChunkLayout.this.ground.kind(c[0] + Math.cos(a * Math.PI / 4.0) * r, c[1] + Math.sin(a * Math.PI / 4.0) * r) == GroundPlan.WATER) {
                     return true;
                  }
               }
            }

            return false;
         }

         @Override
         public boolean square(int x, int z) {
            return ChunkLayout.this.square(ChunkLayout.this.owner(x, z));
         }

         @Override
         public int house(int x, int z) {
            int o = ChunkLayout.this.owner(x, z);
            return o >= 0 && Houses.builds(ChunkLayout.this.plan.plots().get(o)) ? o : -1;
         }

         @Override
         public boolean nearHouse(int x, int z) {
            java.util.Set<Integer> seen = new java.util.HashSet<>();
            for (int cx = Math.floorDiv(x - 2, 16); cx <= Math.floorDiv(x + 2, 16); cx++) {
               for (int cz = Math.floorDiv(z - 2, 16); cz <= Math.floorDiv(z + 2, 16); cz++) {
                  for (int q : ChunkLayout.this.b.plots(cx, cz)) {
                     CityPlan.Plot plot = ChunkLayout.this.plan.plots().get(q);
                     if (q == p || !seen.add(q) || !Houses.builds(plot) || plot.footprint() == null) {
                        continue;
                     }

                     if (Shapes.inside(plot.footprint(), x + 0.5, z + 0.5) || Shapes.edge(x + 0.5, z + 0.5, plot.footprint()) <= 1.6) {
                        return true;
                     }
                  }
               }
            }

            return false;
         }

         @Override
         public Yard yard(java.util.function.Supplier<Yard> make) {
            return ChunkLayout.this.b.yards.computeIfAbsent(p, k -> make.get());
         }

         @Override
         public Houses.Door door(java.util.function.Supplier<Houses.Door> make) {
            return ChunkLayout.this.b.doors.computeIfAbsent(p, k -> make.get());
         }
      };
   }

   /**
    * A pen's fence, an orchard's hedge, a churchyard's and a yard's fence take the blocks this far in from their edge: one
    * row on a straight side, unbroken on a slant (posts that met only at their corners: the user, 2026-10-17, "fences that
    * doesnt connect properly"; a band one block wide stepped diagonally).
    */
   static final double RING = 1.5;

   /** How far beyond a strip's edge the land is looked at for another strip of its segment (blocks). */
   static final double OUTSIDE_PROBE = 1.0;

   /**
    * Whether a block in a field strip's fence band stands on its segment's outside: within the band of an edge of the strip
    * with no other field just beyond it there (the user, 2026-10-17: "the fence is going around the farm strips, i want
    * them going around the farm segments or wards, the fences are broken": every strip had its own fence, and a
    * neighbour's path cut it). Each edge is looked across along its own outward normal, so the fence runs on unbroken
    * where two strips' outer edges meet. The distance to the nearest such edge within FENCE_BAND, or a long way.
    */
   private double exposed(CityPlan.Plot field, double px, double pz) {
      double best = Double.MAX_VALUE;
      List<double[]> o = field.outline();
      for (int s = 0; s < o.size(); s++) {
         double[] a = o.get(s);
         double[] e = o.get((s + 1) % o.size());
         double dx = e[0] - a[0];
         double dz = e[1] - a[1];
         double len2 = dx * dx + dz * dz;
         if (len2 < 1e-9) {
            continue;
         }

         double t = Math.max(0.0, Math.min(1.0, ((px - a[0]) * dx + (pz - a[1]) * dz) / len2));
         double qx = a[0] + dx * t;
         double qz = a[1] + dz * t;
         double d = Fast.hypot(px - qx, pz - qz);
         if (d >= FENCE_BAND || d >= best) {
            continue;
         }

         // The edge's outward normal: the side its own strip does not lie on.
         double len = Math.sqrt(len2);
         double nx = -dz / len;
         double nz = dx / len;
         if (Shapes.inside(o, qx + nx * 0.25, qz + nz * 0.25)) {
            nx = -nx;
            nz = -nz;
         }

         if (!this.otherField(field, qx + nx * OUTSIDE_PROBE, qz + nz * OUTSIDE_PROBE)) {
            best = d;
         }
      }

      return best;
   }

   /** Whether a point lies in a field other than `field`. */
   private boolean otherField(CityPlan.Plot field, double px, double pz) {
      for (int q : this.b.plots(Math.floorDiv((int)Math.floor(px), 16), Math.floorDiv((int)Math.floor(pz), 16))) {
         CityPlan.Plot other = this.plan.plots().get(q);
         if (other != field && "field".equals(other.use()) && Shapes.inside(other.outline(), px, pz)) {
            return true;
         }
      }

      return false;
   }

   /** A field's grass strip round its crops (blocks from its outline). */
   static final double FIELD_STRIP = 1.0;
   /**
    * A flat field's fence takes the blocks from FIELD_STRIP to this far in from its edge: one row on a straight side, and
    * on a slant wide enough (over the square root of two) that its posts meet side to side, not at their corners.
    */
   static final double FENCE_BAND = FIELD_STRIP + 1.5;

   /** Whether a block lies in the moat's band (see {@link #moat}). */
   private boolean moatCell(List<WallLayout.Piece> near, int x, int z) {
      double px = x + 0.5;
      double pz = z + 0.5;
      if (Shapes.inside(this.outerWall, px, pz)) {
         return false;
      }

      for (WallLayout.Barbican k : this.b.walls.barbicans) {
         double rx = px - k.x();
         double rz = pz - k.z();
         double along = rx * k.dx() + rz * k.dz();
         double out = rx * k.ox() + rz * k.oz();
         if (Math.abs(along) <= k.half() + 1.0 && out >= -1.0 && out <= k.to() + 1.0) {
            return false; // the court and its walls
         }
      }

      for (List<double[]> castle : this.castles) {
         if (Shapes.inside(castle, px, pz)) {
            return false;
         }
      }

      // (On a piece's outer side: the castle's pieces join the moat where they face out of the town.)
      double best = Double.MAX_VALUE;
      for (WallLayout.Piece p : near) {
         double dx = p.bx() - p.ax();
         double dz = p.bz() - p.az();
         double len2 = dx * dx + dz * dz;
         double t = len2 == 0.0 ? 0.0 : Math.max(0.0, Math.min(1.0, ((px - p.ax()) * dx + (pz - p.az()) * dz) / len2));
         if ((px - p.ax() - dx * t) * p.ox() + (pz - p.az() - dz * t) * p.oz() < -0.5) {
            continue;
         }

         best = Math.min(best, segment(px, pz, p.ax(), p.az(), p.bx(), p.bz()) - p.half());
      }

      return best >= MOAT_BERM && best < MOAT_BERM + MOAT_WIDTH;
   }

   /** On the way straight out of a gate (its width and a block more), where a bridge crosses the moat. */
   private WallLayout.Gate gateWay(int x, int z) {
      double px = x + 0.5;
      double pz = z + 0.5;
      gates:
      for (WallLayout.Gate g : this.b.walls.gates) {
         // (A gate behind a barbican leads into its court: the court's own gate is bridged.)
         for (WallLayout.Barbican k : this.b.walls.barbicans) {
            if (Math.abs(g.x() - k.x()) <= 1.0 && Math.abs(g.z() - k.z()) <= 1.0) {
               continue gates;
            }
         }

         double rx = px - g.x();
         double rz = pz - g.z();
         double along = Math.abs(rx * g.dx() + rz * g.dz());
         double across = Math.abs(-rx * g.dz() + rz * g.dx());
         if (along <= g.half() + 1.0 && across <= 24.0) {
            return g;
         }
      }

      return null;
   }

   /** In the opening of a water gate (the narrow gates onto docks, `WallLayout.docks`: half 1.5). */
   private boolean waterGate(int x, int z) {
      double px = x + 0.5;
      double pz = z + 0.5;
      for (WallLayout.Gate g : this.b.walls.gates) {
         double along = (px - g.x()) * g.dx() + (pz - g.z()) * g.dz();
         double across = -(px - g.x()) * g.dz() + (pz - g.z()) * g.dx();
         if (g.half() < 2.0 && Math.abs(along) <= g.half() && Math.abs(across) <= 4.0) {
            return true;
         }
      }

      return false;
   }

   /**
    * Weathering on the town's outermost wall (user, 2026-10-14: "the outer most walls should get more weathering like
    * vines and leaves block like settlements 1.0"; 1.0's WallBuilder): here and there on the outer face a vine hanging
    * two to five blocks down from the top, or a bush of leaves at its foot. Only where the block outside lies outside
    * the town (the outer wall's face) and in this chunk.
    */
   private void weather(int x, int z, int floor, int top, double ox, double oz) {
      int sx = Math.abs(ox) >= Math.abs(oz) ? (ox > 0 ? 1 : -1) : 0;
      int sz = sx == 0 ? (oz > 0 ? 1 : -1) : 0;
      int nx = x + sx;
      int nz = z + sz;
      int c = this.index(nx, nz);
      if (c < 0 || this.outerWall == null || Shapes.inside(this.outerWall, nx + 0.5, nz + 0.5) || this.kind[c] == WALL || this.wet(c, nx, nz)) {
         return;
      }

      // (Not on a wall column a castle's template takes, nor beside one: the castle's blocks stand there instead of the
      // wall's, and the vine was left hanging in the air, the user's 33rd list, 1e.4 "floating vines on castle walls".)
      if (this.b.castleOwns(x, z) || this.b.castleOwns(nx, nz) || this.b.castleOwns(x + sz, z + sx) || this.b.castleOwns(x - sz, z - sx)) {
         return;
      }

      int roll = Math.floorMod((int)((x * 73428767L ^ z * 912931L) >>> 5), 100);
      // The vine hangs on the wall: the face of its block towards the wall (0 north, 1 east, 2 south, 3 west).
      int toWall = sx == 1 ? 3 : sx == -1 ? 1 : sz == 1 ? 0 : 2;
      if (roll < 8) {
         int length = 2 + Math.floorMod(roll * 7 + x, 4);
         for (int y = top - 1; y > top - 1 - length && y > floor + 1; y--) {
            this.blocks.add(new ChunkWork.Block(nx, y, nz, Material.VINE, Material.Shape.FULL, toWall));
         }
      } else if (roll < 18 && this.kind[c] != MOAT && this.kind[c] != STREET) {
         int ground = this.kind[c] != NONE ? this.y[c] : this.planHeight(nx, nz);
         this.blocks.add(new ChunkWork.Block(nx, ground + 1, nz, Material.BUSH));
      }
   }

   /**
    * The ledge on the inside of a stone wall (1.0's WallBuilder: "a slab ledge widening the walkway"): a top slab level
    * with the walk on the block just inside the wall, all along it but at towers, gates and the flights of stairs.
    */
   private void ledges(int[] wallTop) {
      for (WallLayout.Piece piece : this.b.walls.pieces) {
         if (piece.kind() != WallLayout.Kind.STONE || piece.half() < 1.4) {
            continue; // (not on a parapet)
         }

         double dx = piece.bx() - piece.ax();
         double dz = piece.bz() - piece.az();
         double len = Fast.hypot(dx, dz);
         double r = piece.half() + 3.0;
         if (len < 1e-6 || Math.max(piece.ax(), piece.bx()) < this.x0 - r || Math.min(piece.ax(), piece.bx()) > this.x0 + 16 + r
            || Math.max(piece.az(), piece.bz()) < this.z0 - r || Math.min(piece.az(), piece.bz()) > this.z0 + 16 + r) {
            continue;
         }

         for (double t = 0.0; t <= len; t += 0.5) {
            double sx = piece.ax() + dx * t / len;
            double sz = piece.az() + dz * t / len;
            int x = (int)Math.floor(sx - piece.ox() * (piece.half() + 0.7));
            int z = (int)Math.floor(sz - piece.oz() * (piece.half() + 0.7));
            int c = this.index(x, z);
            if (c < 0 || wallTop[c] != Integer.MIN_VALUE || this.stairs[c] || this.gateOpening(x + 0.5, z + 0.5) > 0 || this.wet(c, x, z)) {
               continue;
            }

            // (Against the wall only: none where the wall beside it was left open over the water, 1g.25.)
            int wx = (int)Math.floor(sx - piece.ox() * (piece.half() - 0.3));
            int wz = (int)Math.floor(sz - piece.oz() * (piece.half() - 0.3));
            int wc = this.index(wx, wz);
            if (wc >= 0 ? wallTop[wc] == Integer.MIN_VALUE : this.openOverWater(wx, wz)) {
               continue;
            }

            boolean nearTower = false;
            for (WallLayout.Tower tw : this.towers()) {
               nearTower |= Fast.hypot(x + 0.5 - tw.x(), z + 0.5 - tw.z()) <= tw.radius() + 1.0;
            }

            int floor = this.kind[c] != NONE ? this.y[c] : this.planHeight(x, z);
            if (!nearTower && piece.top() - floor >= 4) {
               this.blocks.add(new ChunkWork.Block(x, piece.top(), z, Material.WALL, Material.Shape.SLAB_TOP, -1));
            }
         }
      }
   }

   /**
    * The Pattern Book's T-17 (the user's pick, 2026-10-14): on the outer face of a stone wall, a string course of
    * upside-down stairs level with the walk, under the battlements, and stairs sloping out along its foot (a battered
    * foot), all along it but at towers, gates, water, streets and anything already there. Laid along each piece as the
    * ledge is, so chunks agree at their edges.
    */
   private void courses(int[] wallTop) {
      for (WallLayout.Piece piece : this.b.walls.pieces) {
         // (Nor on a slanting wall, where the stairs would step sideways block by block: user, 2026-10-15, "less stairs
         // that on sides of walls that are diagonal".)
         if (piece.kind() != WallLayout.Kind.STONE || piece.half() < 1.4 || piece.timber() > 0 || WallStairs.slanting(piece)) {
            continue; // (not on a parapet, nor a stone-and-timber wall)
         }

         double dx = piece.bx() - piece.ax();
         double dz = piece.bz() - piece.az();
         double len = Fast.hypot(dx, dz);
         double r = piece.half() + 3.0;
         if (len < 1e-6 || Math.max(piece.ax(), piece.bx()) < this.x0 - r || Math.min(piece.ax(), piece.bx()) > this.x0 + 16 + r
            || Math.max(piece.az(), piece.bz()) < this.z0 - r || Math.min(piece.az(), piece.bz()) > this.z0 + 16 + r) {
            continue;
         }

         int toWall = facing(-piece.ox(), -piece.oz());
         java.util.Set<Long> done = new java.util.HashSet<>();
         for (double t = 0.0; t <= len; t += 0.5) {
            double sx = piece.ax() + dx * t / len;
            double sz = piece.az() + dz * t / len;
            int x = (int)Math.floor(sx + piece.ox() * (piece.half() + 0.7));
            int z = (int)Math.floor(sz + piece.oz() * (piece.half() + 0.7));
            int c = this.index(x, z);
            if (c < 0 || !done.add(((long)x << 32) ^ (z & 0xffffffffL)) || wallTop[c] != Integer.MIN_VALUE || this.stairs[c]
               || this.gateOpening(x + 0.5, z + 0.5) > 0 || this.beforeGate(x + 0.5, z + 0.5)) {
               continue;
            }

            boolean nearTower = false;
            for (WallLayout.Tower tw : this.towers()) {
               nearTower |= Fast.hypot(x + 0.5 - tw.x(), z + 0.5 - tw.z()) <= tw.radius() + 1.5;
            }

            if (nearTower) {
               continue;
            }

            // The wall's own block inward must be its face (not a gap, a tower or another piece's higher wall).
            int inward = this.index(x + (toWall == 1 ? 1 : toWall == 3 ? -1 : 0), z + (toWall == 2 ? 1 : toWall == 0 ? -1 : 0));
            if (inward >= 0 && wallTop[inward] != piece.top()) {
               continue;
            }

            int ground = this.kind[c] != NONE ? this.y[c] : this.planHeight(x, z);
            int course = piece.top();
            int fx = x;
            int fz = z;
            if (course - ground >= 4 && this.blocks.stream().noneMatch(bl -> bl.x() == fx && bl.z() == fz && bl.y() == course)) {
               this.blocks.add(new ChunkWork.Block(x, course, z, Material.WALL, Material.Shape.STAIRS_TOP, toWall));
            }

            if (this.kind[c] != STREET && this.kind[c] != MOAT && !this.wet(c, x, z) && course - ground >= 3
               && this.blocks.stream().noneMatch(bl -> bl.x() == fx && bl.z() == fz && bl.y() == ground + 1)) {
               this.blocks.add(new ChunkWork.Block(x, ground + 1, z, Material.WALL_DARK, Material.Shape.STAIRS, toWall));
            }
         }
      }
   }

   /** A gallery's posts stand this many blocks apart along it. */
   static final int GALLERY_POSTS = 8;

   /**
    * Where a wall is open over the water (a river runs on through it: user, 2026-10-14), a timber gallery carries its
    * walk across at the walk's height (the user's twelfth list, item 6: "a real drawbridge between two shores where a
    * wall has to be joined across water"): a plank deck on beams along its faces, fence rails on both faces, and a post
    * down to the bed on each face every GALLERY_POSTS blocks, boats passing under it between them.
    */
   private void gallery(int c, int x, int z, int top, double depth, double span, int along, double ox, double oz) {
      boolean edge = depth <= 1.0 || depth >= span - 1.0;
      int ground = this.real.ground(x, z);
      if (top - ground < 3) {
         return;
      }

      this.blocks.add(new ChunkWork.Block(x, top, z, Material.DOCK));
      if (edge) {
         this.blocks.add(new ChunkWork.Block(x, top + 1, z, Material.TIMBER_RAIL));
         if (Math.floorMod(along, GALLERY_POSTS) == 0 && top - ground <= FILL_DEPTH + 8) {
            for (int k = ground + 1; k < top; k++) {
               this.blocks.add(new ChunkWork.Block(x, k, z, Material.DOCK_POST));
            }
         } else {
            this.blocks.add(new ChunkWork.Block(x, top - 1, z, Material.BEAM, Material.Shape.FULL, Math.abs(oz) >= Math.abs(ox) ? 1 : 2));
         }
      }
   }

   /** On the town's outermost wall: the block outside (the way the wall faces) lies outside the town. */
   private boolean outermost(int x, int z, double ox, double oz) {
      if (this.outerWall == null || ox == 0.0 && oz == 0.0) {
         return false;
      }

      int sx = Math.abs(ox) >= Math.abs(oz) ? (ox > 0 ? 1 : -1) : 0;
      int sz = sx == 0 ? (oz > 0 ? 1 : -1) : 0;
      return !Shapes.inside(this.outerWall, x + sx + 0.5, z + sz + 0.5);
   }

   /**
    * A buttress against the outside of a stone wall every seven blocks. On a castle's wall a stepped pier (the user's pick
    * of LIST-31, 1c.2 and 1c.13): of the wall's own stone, two wide, two deep at the foot and one from halfway up, each
    * step capped with a stair sloping off the wall, the top three under the walk (its gallery's beams or its corbels over).
    */
   private void buttresses(int[] wallTop) {
      for (WallLayout.Piece piece : this.b.walls.pieces) {
         if (piece.kind() != WallLayout.Kind.STONE) {
            continue;
         }

         boolean castle = this.castleSide(piece) != 0;
         int in = facing(-piece.ox(), -piece.oz());

         double dx = piece.bx() - piece.ax();
         double dz = piece.bz() - piece.az();
         double len = Fast.hypot(dx, dz);
         // (A castle's stepped piers on its straight walls only, none on slanted or curved stretches: the user's 32nd list,
         // 1d.1, "buttresses etc is the reason for the issue on the outside of the city wall".)
         if (castle && !square(dx, dz)) {
            continue;
         }
         double r = piece.half() + 3.0;
         if (len < 1e-6 || Math.max(piece.ax(), piece.bx()) < this.x0 - r || Math.min(piece.ax(), piece.bx()) > this.x0 + 16 + r
            || Math.max(piece.az(), piece.bz()) < this.z0 - r || Math.min(piece.az(), piece.bz()) > this.z0 + 16 + r) {
            continue;
         }

         for (int a = (int)Math.ceil(piece.along()); a < piece.along() + len; a++) {
            double t = (a - piece.along()) / len;
            double sx = piece.ax() + dx * t;
            double sz = piece.az() + dz * t;
            int at = Math.floorMod(a, 7);
            if (castle ? at > 1 : at != 0) {
               continue;
            }

            // (None where the castle's template stands on this face or lays its own piers by it: two rows of piers out of
            // step on one face, the user's 33rd list, 1e.2 and 1e.3, "dublicate butress pillars".)
            if (castle && this.templateFace(sx, sz, dx / len, dz / len, piece)) {
               continue;
            }

            for (int d = 1; d <= (castle ? 2 : 1); d++) {
               // Outside: a pier against the wall, up to its walkway.
               int x = (int)Math.floor(sx + piece.ox() * (piece.half() + d - 0.25));
               int z = (int)Math.floor(sz + piece.oz() * (piece.half() + d - 0.25));
               int c = this.index(x, z);
               if (c < 0 || wallTop[c] != Integer.MIN_VALUE || this.beforeGate(x + 0.5, z + 0.5) || this.wet(c, x, z)) {
                  continue;
               }

               int floor = this.kind[c] != NONE ? this.y[c] : this.real.ground(x, z);
               if (castle) {
                  // (The inner row to three under the walk, the outer to halfway; a stair on each.)
                  int crown = piece.top() - 3;
                  int cap = d == 1 ? crown : floor + (crown - floor) / 2;
                  for (int k = floor + 1; k < cap; k++) {
                     this.blocks.add(new ChunkWork.Block(x, k, z, Material.WALL));
                  }

                  if (cap > floor) {
                     this.blocks.add(new ChunkWork.Block(x, cap, z, Material.WALL, Material.Shape.STAIRS, in));
                  }

                  continue;
               }

               // As high as the wall (user, 2026-10-13: "buttresses should be the same height as the walls"), and
               // darker than it: dark stone against stone, logs against the timber of a stone-and-timber wall
               // (user: "for wooden walls, the buttresses could be made of log instead of planks").
               for (int k = floor + 1; k <= piece.top(); k++) {
                  this.blocks.add(new ChunkWork.Block(x, k, z, piece.timber() > 0 && k >= floor + piece.timber() ? Material.BUTTRESS_LOG : Material.WALL_DARK));
               }
            }
         }
      }
   }

   /**
    * Whether a castle template has blocks on a castle wall's face near (sx, sz) on its line: in the wall's outer row or
    * the two rows out from it, three blocks either way along (u). There the template brings its own face, piers and all.
    */
   private boolean templateFace(double sx, double sz, double ux, double uz, WallLayout.Piece p) {
      for (int s = -3; s <= 3; s++) {
         for (int d = 0; d <= 2; d++) {
            double off = d == 0 ? p.half() - 0.75 : p.half() + d - 0.25;
            int x = (int)Math.floor(sx + ux * s + p.ox() * off);
            int z = (int)Math.floor(sz + uz * s + p.oz() * off);
            if (this.b.castleOwns(x, z)) {
               return true;
            }
         }
      }

      return false;
   }

   /** A big settlement's dock ends in a head this deep, reaching HEAD_WING further out each side than the jetty. */
   static final int HEAD_DEEP = 4;
   static final double HEAD_WING = 3.0;
   /** A city's or capital's main dock has a stone quay this far along the wall either side of it. */
   static final double QUAY_HALF = 12.0;
   /** The quay's crane stands this far along it from the dock's middle (on one side). */
   static final int CRANE_AT = 7;

   /**
    * The side of a city's main dock its quay's crane stands on (1 or -1 across the dock): the first whose post and stone
    * base are clear of the walls and their towers (a tower stood on the crane's place in two of six test cities, and the
    * quay had no crane). Worked out from the plan, so every chunk agrees.
    */
   private int craneSide(WallLayout.Dock d) {
      for (int side : new int[]{1, -1}) {
         double a = d.start() + 1.5;
         double s = side * (CRANE_AT + 0.5);
         double px = d.x() + d.ox() * a - d.oz() * s;
         double pz = d.z() + d.oz() * a + d.ox() * s;
         boolean clear = true;
         for (WallLayout.Piece p : this.b.walls.pieces) {
            clear &= segment(px, pz, p.ax(), p.az(), p.bx(), p.bz()) > p.half() + 2.0;
         }

         for (WallLayout.Tower t : this.b.walls.towers) {
            clear &= Fast.hypot(px - t.x(), pz - t.z()) > t.radius() + 2.0;
         }

         if (clear) {
            return side;
         }
      }

      return 1;
   }

   /** The main dock's head (the one on the open water: WallLayout.mainDock), in any settlement. */
   static final int MAIN_HEAD_DEEP = 5;
   static final double MAIN_HEAD_WING = 4.0;

   /**
    * The docks at the water gates (M6's docks, first part; `docs/DOCKS.md`; user, 2026-10-13: "completely redo the dock
    * generator, needs fences on the sides and more barrels etc."), built as real ones are, in three layers: posts down
    * to the bed every three blocks along each side and at the corners (piling), stripped-log beams under the long sides
    * and across every three blocks (framing), and the plank deck with a worn board here and there (decking). Fenced along
    * both sides. In towns and up a jetty long enough ends in a T head reaching out each side, fenced but on the seaward
    * edge, where boats lie: bollards at its corners (a lantern on one), cargo on its wings (barrels, stacked barrels,
    * hay, chests) clear of the walk beside the jetty's middle. Elsewhere a lantern on a post at the far end.
    */
   /** The ships by the docks (Ships) where their boxes meet this chunk: Gemini's templates, made the town's (Ships.TOWN). */
   private void ships() {
      this.boats();
      for (Ships.Ship s : this.b.ships) {
         if (s.x() <= this.x0 + 15 && s.x() + s.w() - 1 >= this.x0 && s.z() <= this.z0 + 15 && s.z() + s.d() - 1 >= this.z0) {
            if (Ships.WHARF_WALK.equals(s.kind())) {
               this.wharfWalk(s);
               continue;
            }

            List<Prebuilt.Entry> forms = Prebuilt.of(s.kind(), this.b.style.climate());
            if (!forms.isEmpty()) {
               // (A cove's as the pirates left them.)
               String mark = "cove".equals(this.b.plan.tier()) ? Ships.PIRATE : Ships.TOWN + this.colour();
               this.templates.add(ChunkWork.Template.prebuilt(forms.get(0).id() + mark, s.x(), s.y(), s.z(), s.turns(), s.w(), s.d()));
               this.dredge(s);
            }
         }
      }
   }

   /** 1n.11: blocks of water kept under a ship's keel. */
   static final int KEEL_WATER = 3;
   /** 1n.11: true leaves the sea floor as it is under the ships (tests compare). */
   static final ThreadLocal<Boolean> NO_DREDGE = ThreadLocal.withInitial(() -> Boolean.FALSE);

   /**
    * Water under a ship's keel (1n.11, the user: "ships should sit a few blocks above the ground(they should be floating)"):
    * the sea floor in the ship's box, in this chunk's columns, dug out so that KEEL_WATER blocks of water lie under the
    * keel (water blocks set over the sand and gravel). Only open water columns: not where a dock, a quay or any other block
    * of ours stands, nor on the shore (a column without water over its ground).
    */
   private void dredge(Ships.Ship s) {
      if (NO_DREDGE.get() || !Ships.hull(s.kind())) {
         return;
      }

      int floor = s.y() - KEEL_WATER;
      java.util.Set<Long> taken = new java.util.HashSet<>();
      for (ChunkWork.Block k : this.blocks) {
         if (k.material() != Material.WATER && k.y() < s.y() + 2 && k.y() >= floor - 2) {
            taken.add((long)k.x() << 32 ^ (k.z() & 0xffffffffL));
         }
      }

      for (int x = Math.max(s.x(), this.x0); x <= Math.min(s.x() + s.w() - 1, this.x0 + 15); x++) {
         for (int z = Math.max(s.z(), this.z0); z <= Math.min(s.z() + s.d() - 1, this.z0 + 15); z++) {
            int c = (x - this.x0) * 16 + z - this.z0;
            if (this.kind[c] != NONE || !this.real.water(x, z) || taken.contains((long)x << 32 ^ (z & 0xffffffffL))) {
               continue;
            }

            for (int k = floor; k <= this.real.ground(x, z); k++) {
               this.blocks.add(new ChunkWork.Block(x, k, z, Material.WATER));
            }
         }
      }
   }

   /**
    * A cove wharf's walk back to the beach (Ships.walk, LIST-34 1f.28): the wharf's own cross-section carried on, a plank
    * deck at its deck's height with a rail along both edges, posts down to the bed on the edges every third row and a beam
    * under it elsewhere; nothing where the beach already stands as high as the deck.
    */
   private void wharfWalk(Ships.Ship s) {
      boolean alongX = s.turns() % 2 == 1;
      int deck = s.y();
      for (int x = Math.max(s.x(), this.x0); x <= Math.min(s.x() + s.w() - 1, this.x0 + 15); x++) {
         for (int z = Math.max(s.z(), this.z0); z <= Math.min(s.z() + s.d() - 1, this.z0 + 15); z++) {
            int ground = this.real.ground(x, z);
            if (ground >= deck) {
               continue;
            }

            int row = alongX ? x : z;
            int across = alongX ? z - s.z() : x - s.x();
            boolean edge = across == 0 || across == (alongX ? s.d() : s.w()) - 1;
            this.blocks.add(new ChunkWork.Block(x, deck, z, Material.DOCK));
            if (edge) {
               this.blocks.add(new ChunkWork.Block(x, deck + 1, z, Material.TIMBER_RAIL));
            }

            if (edge && Math.floorMod(row, 3) == 0) {
               for (int k = ground + 1; k < deck; k++) {
                  this.blocks.add(new ChunkWork.Block(x, k, z, Material.DOCK_POST));
               }
            } else if (deck - 1 > ground) {
               this.blocks.add(new ChunkWork.Block(x, deck - 1, z, Material.BEAM, Material.Shape.FULL, alongX ? 1 : 2));
            }
         }
      }
   }

   /**
    * Rowing boats moored by the docks (the user's pick for 1a.5, "villages and down get minecraft boats"; every
    * settlement's since the 35th list's 1g.23 and 1g.3, "i dont see any boats nearby", their pick "at the docks"): two a
    * dock, either side of its stem near its end (before a main dock's head), a hamlet's one; only where the water is.
    * (A river quay's own along its edge: riverQuay.)
    */
   private void boats() {
      String tier = this.b.plan.tier();
      boolean village = !"hamlet".equals(tier);
      for (WallLayout.Dock d : this.b.walls.docks) {
         // (Not at a finger quay: its boats lie in its slips, and its old jetty's end is under its house or a slip.)
         if (this.b.walls.finger != null && this.b.walls.docks.indexOf(d) == this.b.walls.finger.dock()) {
            continue;
         }

         // (Any dock's head, as docks() draws it: its wings are deck too, so the boats lie before it, beside the stem; 1j.19,
         // a boat on a town's head.)
         int deep = d.main() ? MAIN_HEAD_DEEP : HEAD_DEEP;
         boolean big = "town".equals(tier) || "city".equals(tier) || "capital".equals(tier);
         boolean head = (big || d.main()) && d.river() == 0 && d.length() - d.start() >= deep + 2;
         double along = head ? d.length() - deep - 2.0 : d.length() - 1.5;
         int facing = Math.abs(d.ox()) >= Math.abs(d.oz()) ? (d.ox() > 0 ? 1 : 3) : (d.oz() > 0 ? 2 : 0);
         for (int side : village ? new int[]{1, -1} : new int[]{1}) {
            double across = side * (d.half() + 1.5);
            int x = (int)Math.floor(d.x() + d.ox() * along - d.oz() * across);
            int z = (int)Math.floor(d.z() + d.oz() * along + d.ox() * across);
            // (Only a boat that can lie in this chunk: finding its spot reads the water round it, and a chunk's build may
            // read only its own land and its neighbours' (ChunkReachTest; every chunk asked of every dock's water before,
            // and the chunks far from them were left unbuilt). The walk below moves it a block at most.)
            if (x < this.x0 - 2 || x > this.x0 + 17 || z < this.z0 - 2 || z > this.z0 + 17) {
               continue;
            }

            // (On a river beside the jetty's landing, past the quay: further out while the quay is there.)
            for (double a = along; d.river() > 0 && this.dockDeck(x, z, d) && a < d.length() - 0.5; ) {
               a += 1.0;
               x = (int)Math.floor(d.x() + d.ox() * a - d.oz() * across);
               z = (int)Math.floor(d.z() + d.oz() * a + d.ox() * across);
            }

            if (this.dockDeck(x, z, d)) {
               continue;
            }

            if (x >= this.x0 && x < this.x0 + 16 && z >= this.z0 && z < this.z0 + 16 && this.real.water(x, z)) {
               // (On the water's surface block, a block under the deck: 1j.19, the user, 2026-11-14, "the dock boats are
               // floating ... if there is ice then the boat should spawn on top of the ice": the mod sets it on the water's top,
               // or the ice's, where it stands.)
               this.things.add(new ChunkWork.Thing(ChunkWork.Thing.BOAT, x, d.deck() - 1, z, facing, 0));
            }
         }
      }
   }

   /** How far (blocks) either side of its dock a river's quay runs along the bank (1f.1). */
   private static final double RIVER_QUAY_HALF = 12.0;

   /**
    * A river's quay (the user's 34th list, 1f.1, their pick "Quay along the bank": "a plank quay 3 wide along the shore's
    * curve on posts, bollards/barrels/crates; short jetties out only on the sea and lakes, never across a river"): on
    * water block x, z within RIVER_QUAY_HALF either side of dock d and its quay's depth of the near bank (following the
    * bank's own line), the deck at the dock's height; posts down every third block along its outer edge, a beam under
    * the rest; on its bank side now and then a barrel, a crate (hay) or a bollard. Whether it laid one.
    */
   private boolean riverQuay(int x, int z, WallLayout.Dock d, double along, double across) {
      int deep = Math.max(2, Math.min(WallLayout.QUAY_DEEP, d.river() / 3));
      if (Math.abs(across) > RIVER_QUAY_HALF || along < d.start() - RIVER_QUAY_HALF || along > d.start() + deep + RIVER_QUAY_HALF / 2.0
         || !this.real.water(x, z)) {
         return false;
      }

      // The nearest dry block of the near bank (along no further out than the dock's start: not the far bank).
      int near = this.quayNear(x, z, d, deep);
      if (near > deep) {
         return false;
      }

      int deck = d.deck();
      int ground = this.real.ground(x, z);
      int step = (int)Math.floor(across);
      this.blocks.add(new ChunkWork.Block(x, deck, z, Material.DOCK));
      boolean outer = near == deep;
      boolean bollard = outer && Math.floorMod(step, 6) == 0;
      if (outer && Math.floorMod(step, 3) == 0) {
         for (int k = ground + 1; k < deck; k++) {
            this.blocks.add(new ChunkWork.Block(x, k, z, Material.DOCK_POST));
         }

         // A bollard on every other post.
         if (bollard) {
            this.blocks.add(new ChunkWork.Block(x, deck + 1, z, Material.DOCK_POST));
         }
      } else if (deck - 1 > ground) {
         this.blocks.add(new ChunkWork.Block(x, deck - 1, z, Material.BEAM, Material.Shape.FULL, Math.abs(d.ox()) >= Math.abs(d.oz()) ? 2 : 1));
      }

      // A fence along its outer edge (the 35th list's 1g.23, "i dont see propper connected fences"), open where a boat is
      // moored (a gap to step aboard), a post filling each step of the bank's curve where two of its blocks meet only at a
      // corner (fences join only side to side).
      int[] out = outer ? this.quayOut(x, z, d, deep) : null;
      boolean berth = outer && !bollard && out != null && Math.floorMod(step, 8) == 4;
      if (outer && !bollard && !berth) {
         this.blocks.add(new ChunkWork.Block(x, deck + 1, z, Material.TIMBER_RAIL));
      } else if (berth) {
         // (A rowing boat on the water before the gap: 1g.3, the user's pick "at the docks".)
         int bx = x + out[0];
         int bz = z + out[1];
         if (!this.dockDeck(bx, bz, d) && bx >= this.x0 && bx < this.x0 + 16 && bz >= this.z0 && bz < this.z0 + 16) {
            this.things.add(new ChunkWork.Thing(ChunkWork.Thing.BOAT, bx, deck - 1, bz, facing(-d.oz(), d.ox()), 0));
         }
      }

      boolean filler = !outer && this.quayStep(x, z, d, deep);
      if (filler) {
         this.blocks.add(new ChunkWork.Block(x, deck + 1, z, Material.TIMBER_RAIL));
      }

      if (near == 1 && !outer && !filler) {
         // Cargo on the bank side: barrels, a crate (hay), a chest (1g.23, "i dont see any barrels or chests").
         int roll = hash(x, deck + 1, z);
         if (roll < 8) {
            this.blocks.add(new ChunkWork.Block(x, deck + 1, z, Material.BARREL));
         } else if (roll < 11) {
            this.blocks.add(new ChunkWork.Block(x, deck + 1, z, Material.BARREL));
            this.blocks.add(new ChunkWork.Block(x, deck + 2, z, Material.BARREL));
         } else if (roll < 15) {
            this.blocks.add(new ChunkWork.Block(x, deck + 1, z, Material.HAY));
         } else if (roll < 19) {
            this.blocks.add(new ChunkWork.Block(x, deck + 1, z, Material.CHEST, Material.Shape.FULL, facing(d.ox(), d.oz())));
         }
      }

      return true;
   }

   /** How far (in rings) block x, z of dock d's river quay is from its near bank, or Integer.MAX_VALUE off the quay. */
   private int quayNear(int x, int z, WallLayout.Dock d, int deep) {
      double rx = x + 0.5 - d.x();
      double rz = z + 0.5 - d.z();
      double along = rx * d.ox() + rz * d.oz();
      double across = -rx * d.oz() + rz * d.ox();
      if (Math.abs(across) > RIVER_QUAY_HALF || Math.abs(across) <= d.half() || along < d.start() - RIVER_QUAY_HALF
         || along > d.start() + deep + RIVER_QUAY_HALF / 2.0 || !this.real.water(x, z)) {
         return Integer.MAX_VALUE;
      }

      // (Where two docks' quays meet, each block is the nearer dock's, and never on another's jetty or a ship's wharf or
      // hull: their decks one, no fence through the middle of a deck.)
      if (this.inShip(x, z)) {
         return Integer.MAX_VALUE;
      }

      for (WallLayout.Dock o : this.b.walls.docks) {
         if (o == d || o.river() <= 0) {
            continue;
         }

         double oa = (x + 0.5 - o.x()) * o.ox() + (z + 0.5 - o.z()) * o.oz();
         double oc = Math.abs(-(x + 0.5 - o.x()) * o.oz() + (z + 0.5 - o.z()) * o.ox());
         if (oa >= 0.0 && oa <= o.length() && oc <= o.half()) {
            return Integer.MAX_VALUE;
         }

         int odeep = Math.max(2, Math.min(WallLayout.QUAY_DEEP, o.river() / 3));
         boolean covers = oc <= RIVER_QUAY_HALF && oc > o.half() && oa >= o.start() - RIVER_QUAY_HALF && oa <= o.start() + odeep + RIVER_QUAY_HALF / 2.0;
         if (covers && (oc < Math.abs(across) || oc == Math.abs(across) && this.b.walls.docks.indexOf(o) < this.b.walls.docks.indexOf(d))) {
            return Integer.MAX_VALUE;
         }
      }

      int near = Integer.MAX_VALUE;
      for (int dx = -deep; dx <= deep; dx++) {
         for (int dz = -deep; dz <= deep; dz++) {
            int qx = x + dx;
            int qz = z + dz;
            double qa = (qx + 0.5 - d.x()) * d.ox() + (qz + 0.5 - d.z()) * d.oz();
            if (!this.real.water(qx, qz) && qa <= d.start() + 1.0) {
               near = Math.min(near, Math.max(Math.abs(dx), Math.abs(dz)));
            }
         }
      }

      return near > deep ? Integer.MAX_VALUE : near;
   }

   /** Whether block x, z lies in a ship's box (the ship, or a wharf walk beside one). */
   private boolean inShip(int x, int z) {
      for (Ships.Ship s : this.b.ships) {
         if (x >= s.x() && x < s.x() + s.w() && z >= s.z() && z < s.z() + s.d()) {
            return true;
         }
      }

      return false;
   }

   /** Whether block x, z is decked by dock d's jetty, or by any dock's jetty or river quay, or is a ship's. */
   private boolean dockDeck(int x, int z, WallLayout.Dock d) {
      if (this.inShip(x, z)) {
         return true;
      }

      double rx = x + 0.5 - d.x();
      double rz = z + 0.5 - d.z();
      double along = rx * d.ox() + rz * d.oz();
      double across = -rx * d.oz() + rz * d.ox();
      if (along >= 0.0 && along <= d.length() && Math.abs(across) <= d.half()) {
         return true;
      }

      for (WallLayout.Dock o : this.b.walls.docks) {
         double oa = (x + 0.5 - o.x()) * o.ox() + (z + 0.5 - o.z()) * o.oz();
         double oc = Math.abs(-(x + 0.5 - o.x()) * o.oz() + (z + 0.5 - o.z()) * o.ox());
         if (o != d && oa >= 0.0 && oa <= o.length() && oc <= o.half()
            || o.river() > 0 && this.quayNear(x, z, o, Math.max(2, Math.min(WallLayout.QUAY_DEEP, o.river() / 3))) != Integer.MAX_VALUE) {
            return true;
         }
      }

      return false;
   }

   /** The way (dx, dz) from an outer block of a river quay to the open water beside it (off the quay), or null. */
   private int[] quayOut(int x, int z, WallLayout.Dock d, int deep) {
      for (int[] w : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
         if (this.real.water(x + w[0], z + w[1]) && this.quayNear(x + w[0], z + w[1], d, deep) == Integer.MAX_VALUE
            && w[0] * d.ox() + w[1] * d.oz() > 0.3) {
            return w;
         }
      }

      return null;
   }

   /**
    * Whether inner block x, z of a river quay fills a step of its outer fence: two fenced blocks beside it on two sides
    * (the quay's outer edge, or the jetty's side where the quay runs past the jetty's end) meet only at a corner (the
    * block across that corner is fenced by neither). Worked out from the plan alone, so alike in either chunk of a pair.
    */
   private boolean quayStep(int x, int z, WallLayout.Dock d, int deep) {
      for (int sx : new int[]{1, -1}) {
         for (int sz : new int[]{1, -1}) {
            if (this.quayFenced(x + sx, z, d, deep) && this.quayFenced(x, z + sz, d, deep) && !this.quayFenced(x + sx, z + sz, d, deep)) {
               return true;
            }
         }
      }

      return false;
   }

   /** Whether block x, z by dock d's river quay is fenced: on the quay's outer edge, or on the jetty's side rail. */
   private boolean quayFenced(int x, int z, WallLayout.Dock d, int deep) {
      if (this.quayNear(x, z, d, deep) == deep) {
         return true;
      }

      double rx = x + 0.5 - d.x();
      double rz = z + 0.5 - d.z();
      double along = rx * d.ox() + rz * d.oz();
      double across = Math.abs(-rx * d.oz() + rz * d.ox());
      // (A river's jetty has no head: docks.)
      return along >= 0.0 && along <= d.length() && across > d.half() - 1.0 && across <= d.half()
         && (along >= d.start() || this.real.water(x, z)) && !this.besideInnerQuay(x, z, d, -rx * d.oz() + rz * d.ox());
   }

   /**
    * Whether jetty block x, z (across of dock d's line) has its river quay's deck inside the quay's fence beside it, out
    * across (so no fence between: the jetty and the quay are one deck there, the 35th list's 1g.24).
    */
   private boolean besideInnerQuay(int x, int z, WallLayout.Dock d, double across) {
      if (d.river() <= 0) {
         return false;
      }

      int sign = across >= 0.0 ? 1 : -1;
      int nx = Math.abs(d.ox()) >= Math.abs(d.oz()) ? 0 : -sign * (int)Math.signum(d.oz());
      int nz = Math.abs(d.ox()) >= Math.abs(d.oz()) ? sign * (int)Math.signum(d.ox()) : 0;
      int deep = Math.max(2, Math.min(WallLayout.QUAY_DEEP, d.river() / 3));
      int near = this.quayNear(x + nx, z + nz, d, deep);
      return near < deep;
   }

   private void docks() {
      boolean big = "town".equals(this.b.plan.tier()) || "city".equals(this.b.plan.tier()) || "capital".equals(this.b.plan.tier());
      DockSlips.Place fp = this.b.walls.finger;
      for (int di = 0; di < this.b.walls.docks.size(); di++) {
         WallLayout.Dock d = this.b.walls.docks.get(di);
         // (The dock with a finger quay (DockSlips, the user's sketch of 2026-11-13): its jetty only from the gate to the
         // house's land edge, stepping down to the house's floor; no head, quay or crane of its own: dockHouse.)
         boolean house = fp != null && fp.dock() == di;
         int length = house ? fp.first() : d.length();
         double ex = d.x() + d.ox() * length;
         double ez = d.z() + d.oz() * length;
         if (Math.max(d.x(), ex) < this.x0 - 14 || Math.min(d.x(), ex) > this.x0 + 30 || Math.max(d.z(), ez) < this.z0 - 14
            || Math.min(d.z(), ez) > this.z0 + 30) {
            continue;
         }

         // A city's or capital's main dock: a stone quay along the wall's foot either side of it, with a crane (docs/DOCKS.md:
         // "a stone quay (the wall's foot) ... mooring bollards ... a treadwheel crane").
         boolean stone = !house && d.main() && ("city".equals(this.b.plan.tier()) || "capital".equals(this.b.plan.tier()));
         // A town's main dock: a timber quay (pile and plank) with two finger piers off it (docs/DOCKS.md).
         boolean timber = !house && d.main() && "town".equals(this.b.plan.tier()) && d.river() == 0;
         boolean quay = stone || timber;
         int deep = d.main() ? MAIN_HEAD_DEEP : HEAD_DEEP;
         // (No head on a river's jetty: its quay runs along the bank either side, 1g.24.)
         boolean head = !house && (big || d.main()) && d.river() == 0 && d.length() - d.start() >= deep + 2;
         int headFrom = d.length() - deep;
         double reach = d.half() + (d.main() ? MAIN_HEAD_WING : HEAD_WING);
         int along1 = Math.abs(d.ox()) >= Math.abs(d.oz()) ? 1 : 2;
         int across1 = 3 - along1;
         int craneSide = stone ? this.craneSide(d) : 1;
         // (A gabled roof over the walk where the jetty meets its head: the user's 1h.25, pick B of 2026-11-18.)
         boolean shelter = head && headFrom - SHELTER_BACK > d.start() + 1;

         for (int lx = 0; lx < 16; lx++) {
            for (int lz = 0; lz < 16; lz++) {
               int x = this.x0 + lx;
               int z = this.z0 + lz;
               double rx = x + 0.5 - d.x();
               double rz = z + 0.5 - d.z();
               double along = rx * d.ox() + rz * d.oz();
               double across = -rx * d.oz() + rz * d.ox();
               boolean inHead = head && along >= headFrom;
               boolean quayCell = quay && Math.abs(across) > d.half() && Math.abs(across) <= QUAY_HALF && along > d.face() && along <= d.start() + 2.0;
               // (The crane's jib reaches out over the water past the quay's edge.)
               boolean jib = stone && across * craneSide > 0.0 && (int)Math.floor(across * craneSide) == CRANE_AT && along > d.start() + 2.0
                  && along <= d.start() + 5.0;
               boolean finger = timber && along > d.start() + 2.0 && along <= d.start() + 2.0 + FINGER_LEN && Math.abs(Math.abs(across) - FINGER_AT) <= 1.5;
               // (On a river a quay along the bank either side of the jetty, 1f.1.)
               if (!house && d.river() > 0 && Math.abs(across) > d.half() && this.riverQuay(x, z, d, along, across)) {
                  continue;
               }
               if (shelter && along >= headFrom - SHELTER_BACK && along < headFrom + SHELTER_ON && Math.abs(across) <= d.half() + 2.0) {
                  this.dockShelter(x, z, d, along, across, headFrom, inHead);
               }
               // (A ladder up some of the jetty's piles from the water, the rail open above it: the user's 1h.25 of
               // 2026-11-18, "ladders on pillars so players can climb it up to reach the dock platform from the water".)
               if (!house && Math.abs(across) > d.half() && Math.abs(across) <= d.half() + 1.0
                  && dockLadder(d, (int)Math.floor(along), across > 0.0, ladderBefore(d, head)) && this.real.water(x, z)) {
                  int deck = jettyDeck(d, along);
                  int out = facing(across * -d.oz(), across * d.ox());
                  for (int k = this.real.ground(x, z) + 1; k <= deck; k++) {
                     this.blocks.add(new ChunkWork.Block(x, k, z, Material.LADDER, Material.Shape.FULL, out));
                  }
               }
               // (And one up the pile at the middle of its seaward end, where a swimmer or a boat comes in.)
               if (!house && along >= d.length() && along < d.length() + 1.0 && Math.round(across) == 0 && axial(d) && this.real.water(x, z)) {
                  int deck = jettyDeck(d, d.length() - 0.5);
                  for (int k = this.real.ground(x, z) + 1; k <= deck; k++) {
                     this.blocks.add(new ChunkWork.Block(x, k, z, Material.LADDER, Material.Shape.FULL, facing(d.ox(), d.oz())));
                  }
               }
               if (along < 0.0 || (house ? along >= length : along > d.length()) || !quayCell && !jib && !finger
                  && Math.abs(across) > (inHead ? reach : d.half())) {
                  continue;
               }

               int c = lx * 16 + lz;
               if (quayCell) {
                  this.quay(c, x, z, d, along, across, stone, craneSide);
               }

               if (finger) {
                  this.finger(x, z, d, along, across);
               }

               if (jib) {
                  // The jib: fences at the crane post's top out over the water, a chain hanging from its far end.
                  int a = (int)Math.floor(along);
                  this.blocks.add(new ChunkWork.Block(x, d.deck() + 5, z, Material.TIMBER_RAIL));
                  if (a == d.start() + 4) {
                     this.blocks.add(new ChunkWork.Block(x, d.deck() + 4, z, Material.CHAIN));
                     this.blocks.add(new ChunkWork.Block(x, d.deck() + 3, z, Material.CHAIN));
                  }
               }

               if (quayCell || jib || finger) {
                  continue;
               }
               if (along < d.start() && !this.real.water(x, z)) {
                  // The path from the water gate across the shore: down from the gate's floor at the wall's face a block
                  // a block to the deck's height (user, 2026-10-14: "dock gates are stil broken": the path lay on the
                  // ground as it was, blocks below the gate), the ground built up or cut to it.
                  // (Level with the gate up to the face, wherever the slanting wall's own blocks end.)
                  if (this.kind[c] != WALL && this.kind[c] != MOAT) {
                     this.kind[c] = EASED;
                     this.y[c] = house ? houseDeck(d, fp, along) : jettyDeck(d, along);
                     this.top[c] = Material.DIRT_PATH;
                     // A stair on each step down, facing up toward the street (the user's 0y.20, "docks should start at
                     // the ground level and reach the ocean water level with stairs"): the block nearer the shore a block
                     // higher.
                     int higher = house ? houseDeck(d, fp, along - 1.0) : jettyDeck(d, along - 1.0);
                     if (higher == this.y[c] + 1 && Math.abs(across) <= d.half()) {
                        this.blocks.add(new ChunkWork.Block(x, this.y[c] + 1, z, Material.STAIR_WOOD, Material.Shape.STAIRS, facing(-d.ox(), -d.oz())));
                     }
                  }

                  continue;
               }

               // The head's wings only over water.
               boolean wing = Math.abs(across) > d.half();
               if (wing && !this.real.water(x, z)) {
                  continue;
               }

               int a = (int)Math.floor(along);
               boolean end = !house && along > d.length() - 1.0;
               boolean side = !inHead && Math.abs(across) > d.half() - 1.0;
               boolean outer = inHead && Math.abs(across) > reach - 1.0;
               boolean shoreRow = inHead && along < headFrom + 1.0;
               boolean path = Math.abs(across) <= d.half() - 1.0;
               int deck = house ? houseDeck(d, fp, along) : jettyDeck(d, along);
               int ground = this.real.ground(x, z);
               if (path && (house ? houseDeck(d, fp, along - 1.0) : jettyDeck(d, along - 1.0)) == deck + 1) {
                  // (Down to the house or the low deck a block a row, a stair on each step as on the shore: 1j.20.)
                  this.blocks.add(new ChunkWork.Block(x, deck + 1, z, Material.STAIR_WOOD, Material.Shape.STAIRS, facing(-d.ox(), -d.oz())));
               }

               // Decking: planks, a worn board (a slab) here and there on the walk.
               boolean worn = path && !end && hash(x, deck, z) < 10;
               this.blocks.add(worn ? new ChunkWork.Block(x, deck, z, Material.DOCK, Material.Shape.SLAB, 0) : new ChunkWork.Block(x, deck, z, Material.DOCK));
               // Piling: posts down to the bed every three along the sides, at the jetty's end and the head's corners.
               boolean post = side && (a % 3 == 0 || end) || outer && (end || shoreRow)
                  || end && Math.round(across) == 0 && axial(d) && this.real.water(x + (int)Math.round(d.ox()), z + (int)Math.round(d.oz()));
               if (post) {
                  for (int k = ground + 1; k < deck; k++) {
                     this.blocks.add(new ChunkWork.Block(x, k, z, Material.DOCK_POST));
                  }
               } else if (deck - 1 > ground) {
                  // Framing: a beam under each long side, and across every three blocks (and under the head's edges).
                  if (side) {
                     this.blocks.add(new ChunkWork.Block(x, deck - 1, z, Material.BEAM, Material.Shape.FULL, along1));
                  } else if (!inHead && a % 3 == 0 || inHead && (end || shoreRow)) {
                     this.blocks.add(new ChunkWork.Block(x, deck - 1, z, Material.BEAM, Material.Shape.FULL, across1));
                  }
               }

               // Sides: a fence along the jetty, and round the head's wings but their seaward edge (boats lie there).
               int top = deck + 1;
               if (side && !inHead && this.besideInnerQuay(x, z, d, across)) {
                  // (On a river no fence between the jetty and the quay beside it: one deck, 1g.24.)
               } else if (side && !inHead && !house && dockLadder(d, a, across > 0.0, ladderBefore(d, head))
                  && this.real.water(x + (int)Math.round(Math.signum(across) * -d.oz()), z + (int)Math.round(Math.signum(across) * d.ox()))) {
                  // (The rail open over a ladder's pile.)
               } else if (inHead && outer && end) {
                  // A bollard at each seaward corner, a lantern on one.
                  this.blocks.add(new ChunkWork.Block(x, top, z, Material.DOCK_POST));
                  if (across > 0.0) {
                     this.blocks.add(new ChunkWork.Block(x, top + 1, z, Material.LANTERN));
                  }
               } else if (side || inHead && wing && (outer || shoreRow)) {
                  if (!head && end && across > 0.0) {
                     // (No head: a lantern on a post at the far end.)
                     this.blocks.add(new ChunkWork.Block(x, top, z, Material.LAMP_POST));
                     this.blocks.add(new ChunkWork.Block(x, top + 1, z, Material.LANTERN));
                  } else {
                     this.blocks.add(new ChunkWork.Block(x, top, z, Material.TIMBER_RAIL));
                  }
               } else if (inHead && wing && !end && Math.abs(across) > d.half() + 1.0) {
                  // Cargo on the wings, clear of the walk beside the jetty's middle.
                  int roll = hash(x, top, z);
                  int toWalk = facing(-across * -d.oz(), -across * d.ox());
                  if (roll < 40) {
                     this.blocks.add(new ChunkWork.Block(x, top, z, Material.BARREL));
                  } else if (roll < 55) {
                     this.blocks.add(new ChunkWork.Block(x, top, z, Material.BARREL));
                     this.blocks.add(new ChunkWork.Block(x, top + 1, z, Material.BARREL));
                  } else if (roll < 70) {
                     this.blocks.add(new ChunkWork.Block(x, top, z, Material.HAY));
                  } else if (roll < 80) {
                     this.blocks.add(new ChunkWork.Block(x, top, z, Material.CHEST, Material.Shape.FULL, toWalk));
                  }
               }
            }
         }
      }
   }

   /**
    * The deck of a jetty `along` its dock d (the user's 1j.20, 2026-11-14: the deck one block over the water, "a ramp or
    * stair from the gates"): down from the gate's floor at the wall's face a block a row, on the shore and over the water,
    * to the dock's own deck (the water's plank), no lower.
    */
   static int jettyDeck(WallLayout.Dock d, double along) {
      return Math.max(d.deck(), d.floor() - (int)Math.floor(Math.max(0.0, along - d.face())));
   }

   /** The rows of a dock's junction shelter on the jetty before its head, and on the head (1h.25). */
   static final int SHELTER_BACK = 4;
   static final int SHELTER_ON = 3;

   /**
    * One block of the gabled shelter over a dock's walk where its jetty meets its head (the user's 1h.25 of 2026-11-18,
    * pick B, `docs/picks/dock-shelter-2026-11-18.json`): four posts on their own piles a block outside the jetty's sides,
    * a roof of wooden stairs rising from eaves two blocks outside them to a ridge of planks and slabs over the walk, the
    * gable ends boarded under it, a lantern hanging under the ridge. Rows headFrom - SHELTER_BACK to headFrom +
    * SHELTER_ON - 1, the walk under it clear two high.
    */
   private void dockShelter(int x, int z, WallLayout.Dock d, double along, double across, int headFrom, boolean inHead) {
      int a = (int)Math.floor(along);
      int first = headFrom - SHELTER_BACK;
      int last = headFrom + SHELTER_ON - 1;
      int deck = jettyDeck(d, along);
      // (Blocks out from the walk's middle block: the dock's line need not run down a block's middle.)
      int r = (int)Math.abs(Math.round(across));
      int lvl = (int)Math.floor(d.half() + 2.0 - r);
      int roof = deck + 3 + lvl;
      if (r == 0) {
         this.blocks.add(new ChunkWork.Block(x, roof - 1, z, Material.DOCK));
         this.blocks.add(new ChunkWork.Block(x, roof, z, Material.DOCK, Material.Shape.SLAB, 0));
      } else {
         this.blocks.add(new ChunkWork.Block(x, roof, z, Material.STAIR_WOOD, Material.Shape.STAIRS, facing(-across * -d.oz(), -across * d.ox())));
      }

      // The gable ends boarded under the roof's upper rows.
      if ((a == first || a == last) && lvl >= 2) {
         for (int k = deck + 4; k < (r == 0 ? roof - 1 : roof); k++) {
            this.blocks.add(new ChunkWork.Block(x, k, z, Material.DOCK));
         }
      }

      // The posts, a block outside the jetty's sides, on piles of their own off the head.
      if ((a == first + 1 || a == last - 1) && Math.abs(across) > d.half() && Math.abs(across) <= d.half() + 1.0) {
         if (!inHead) {
            for (int k = this.real.ground(x, z) + 1; k < deck; k++) {
               this.blocks.add(new ChunkWork.Block(x, k, z, Material.DOCK_POST));
            }
            this.blocks.add(new ChunkWork.Block(x, deck, z, Material.DOCK));
         }
         for (int k = deck + 1; k <= deck + 3; k++) {
            this.blocks.add(new ChunkWork.Block(x, k, z, Material.DOCK_POST));
         }
      }

      // A lantern on a chain under the ridge, over the walk's middle a row before the head.
      if (a == headFrom - 1 && r == 0) {
         this.blocks.add(new ChunkWork.Block(x, deck + 3, z, Material.LANTERN_HANGING));
         for (int k = deck + 4; k < roof - 1; k++) {
            this.blocks.add(new ChunkWork.Block(x, k, z, Material.CHAIN));
         }
      }
   }

   /**
    * Whether the pile of a dock's jetty in row `a`, on its `plus` side, carries a ladder from the water (1h.25: "ladders
    * on pillars so players can climb it up to reach the dock platform from the water"): every pile row (three blocks),
    * the sides taking turns, clear of the shore's quay, rows before `before` (ladderBefore: clear of a head and
    * its shelter); on docks along an axis.
    */
   static boolean dockLadder(WallLayout.Dock d, int a, boolean plus, int before) {
      return axial(d) && a % 3 == 0 && (a / 3 % 2 == 0) == plus && a > d.start() + 2
         && a < d.length() - 1 && a < before;
   }

   /** Whether dock d runs along an axis (a ladder's block faces one way). */
   static boolean axial(WallLayout.Dock d) {
      return Math.abs(d.ox()) > 0.99 || Math.abs(d.oz()) > 0.99;
   }

   /** The first jetty row of dock d past its ladders: clear of its head (`head`) and of the shelter before it. */
   static int ladderBefore(WallLayout.Dock d, boolean head) {
      if (!head) {
         return Integer.MAX_VALUE;
      }

      int headFrom = d.length() - (d.main() ? MAIN_HEAD_DEEP : HEAD_DEEP);
      return headFrom - SHELTER_BACK > d.start() + 1 ? headFrom - SHELTER_BACK - 1 : headFrom - 1;
   }

   /**
    * The deck of a finger quay's jetty `along` its dock d: down from the gate's floor at the wall's face a block a row to
    * the house's floor (DockSlips.clear keeps the house far enough out for it).
    */
   static int houseDeck(WallLayout.Dock d, DockSlips.Place p, double along) {
      return Math.max(p.y() + 1, DockSlips.top(d) - (int)Math.floor(Math.max(0.0, along - d.face())));
   }

   /**
    * The dock house of a finger quay (DockSlips.place, `walls.finger`) where its box meets this chunk: its template (made
    * the town's: DockSlips.MARK and the colour, its piles carried to the bed by the mod), the ground under its part on
    * the bank eased to its bottom layer (the template stores few of its air cells). Its wings: the next step.
    */
   private void dockHouse() {
      DockSlips.Place p = this.b.walls.finger;
      int r = HOUSE_SHORE;
      if (p == null || p.x() - r > this.x0 + 15 || p.x() + p.w() - 1 + r < this.x0 || p.z() - r > this.z0 + 15 || p.z() + p.d() - 1 + r < this.z0) {
         return;
      }

      // (1k.46: the shore round the box may lie in a chunk the box misses.)
      if (p.x() > this.x0 + 15 || p.x() + p.w() - 1 < this.x0 || p.z() > this.z0 + 15 || p.z() + p.d() - 1 < this.z0) {
         if (!Prebuilt.of(p.slips().house.id, this.b.style.climate()).isEmpty()) {
            this.dockHouseShore(p);
         }

         return;
      }

      List<Prebuilt.Entry> forms = Prebuilt.of(p.slips().house.id, this.b.style.climate());
      if (forms.isEmpty()) {
         return;
      }

      this.templates.add(ChunkWork.Template.prebuilt(forms.get(0).id() + DockSlips.MARK + this.colour(), p.x(), p.y(), p.z(), p.turns(), p.w(), p.d()));
      for (int x = Math.max(p.x(), this.x0); x <= Math.min(p.x() + p.w() - 1, this.x0 + 15); x++) {
         for (int z = Math.max(p.z(), this.z0); z <= Math.min(p.z() + p.d() - 1, this.z0 + 15); z++) {
            int c = (x - this.x0) * 16 + (z - this.z0);
            if (this.kind[c] != WALL && this.kind[c] != MOAT && !this.real.water(x, z)) {
               this.kind[c] = EASED;
               this.y[c] = p.y();
               this.top[c] = Material.GRASS;
            }
         }
      }

      this.dockHouseShore(p);
   }

   /** How far round a dock house's box its bank is eased down to its deck (dockHouseShore). */
   static final int HOUSE_SHORE = 4;

   /**
    * The dock house's wharf joined to the shore (the 39th list's 1k.46, the user's answer of 2026-11-14, "join the wharf to
    * the shore"; in the save the wharf's deck stood two under the bank beside it, a barrel and a slab the only way up, and a
    * block of water between it and the shore by the wall): round its box, HOUSE_SHORE out, the bank cut down to the deck's
    * height at the box and rising a block a block from there; the water a block from the box with dry land beside it
    * decked over at the deck's height. The open bank, the eased ground and the streets (the way to the gate) only: not
    * on the walls, the moat, a lot or a field.
    */
   private void dockHouseShore(DockSlips.Place p) {
      int deck = p.y() + 1;
      for (int x = Math.max(p.x() - HOUSE_SHORE, this.x0); x <= Math.min(p.x() + p.w() - 1 + HOUSE_SHORE, this.x0 + 15); x++) {
         for (int z = Math.max(p.z() - HOUSE_SHORE, this.z0); z <= Math.min(p.z() + p.d() - 1 + HOUSE_SHORE, this.z0 + 15); z++) {
            int dist = Math.max(Math.max(p.x() - x, x - (p.x() + p.w() - 1)), Math.max(p.z() - z, z - (p.z() + p.d() - 1)));
            int c = (x - this.x0) * 16 + (z - this.z0);
            byte k = this.kind[c];
            if (dist < 1 || k != NONE && k != EASED && k != STREET || onWall(this.b.walls, x + 0.5, z + 0.5)) {
               continue;
            }

            if (this.real.water(x, z)) {
               boolean land = !this.real.water(x + 1, z) || !this.real.water(x - 1, z) || !this.real.water(x, z + 1) || !this.real.water(x, z - 1);
               if (dist == 1 && land) {
                  this.blocks.add(new ChunkWork.Block(x, deck, z, Material.DOCK));
                  for (int h = this.real.ground(x, z) + 1; h < deck; h++) {
                     this.blocks.add(new ChunkWork.Block(x, h, z, Material.DOCK_POST));
                  }
               }

               continue;
            }

            int most = deck - 1 + dist;
            if ((k == NONE ? this.real.ground(x, z) : this.y[c]) > most) {
               this.y[c] = most;
               if (k == NONE) {
                  this.kind[c] = EASED;
                  this.top[c] = Material.NATURAL;
               }
            }
         }
      }
   }

   /**
    * The finger quay's wings (DockWings, the user's sketch of 2026-11-13: "each wing should align independantly"): each
    * wing's quay along its shore at the house's floor, its fingers out from the quay's water edge (straight, or square to
    * a slanting shore), the slips between them left open water. Planks over the water (on the bank the ground eased under
    * them), posts to the bed every three blocks along the water edge and the fingers' sides and at their ends, bollards on
    * the quay's water edge between the fingers and at the fingers' ends. A wing ends at the walls (wingColumns).
    */
   private void dockWings() {
      DockSlips.Place p = this.b.walls.finger;
      if (p == null || p.wings() == null) {
         return;
      }

      WallLayout.Dock d = this.b.walls.docks.get(p.dock());
      int[] box = p.box(d);
      if (box[0] > this.x0 + 15 || box[2] < this.x0 || box[1] > this.z0 + 15 || box[3] < this.z0) {
         return;
      }

      int deck = p.y() + 1;
      int half = p.slips().house.half();
      for (DockWings.Wing w : p.wings()) {
         int n = wingColumns(this.b.walls, d, w);
         int reach = half + n;
         List<DockWings.Piece> fingers = new ArrayList<>();
         for (DockWings.Piece f : w.fingers()) {
            if (Math.max(Math.abs(f.lo()), Math.abs(f.hi())) <= reach) {
               fingers.add(f);
            }
         }

         for (int i = 0; i < n; i++) {
            DockWings.Column c = w.quay().get(i);
            int a = Math.abs(c.across());
            boolean end = i == n - 1;
            boolean nearFinger = false;
            for (DockWings.Piece f : fingers) {
               nearFinger |= c.across() >= f.lo() - 1 && c.across() <= f.hi() + 1;
            }

            for (int r = c.from(); r <= c.to(); r++) {
               boolean edge = r == c.to();
               this.wingDeck(d, r, c.across(), deck, edge && (a % 3 == 0 || end) || end && r == c.from(), edge && !nearFinger && (a % 4 == 0 || end));
            }
         }

         for (DockWings.Piece f : fingers) {
            int last = f.from() + f.length() - 1;
            for (int r = f.from(); r <= last; r++) {
               for (int a = f.lo(); a <= f.hi(); a++) {
                  boolean side = a == f.lo() || a == f.hi();
                  this.wingDeck(d, r, a, deck, side && ((r - f.from()) % 3 == 2 || r == last), side && r == last);
               }
            }
         }

         int[] crane = craneAt(this.b.plan.tier(), p, d, this.b.walls);
         if (crane != null && p.wings().get(crane[0]) == w) {
            this.wingCrane(d, w, n, crane[1], crane[2], deck);
         }

         for (DockWings.Slant s : w.slantFingers()) {
            if (slantReach(s) > reach) {
               continue;
            }

            int[] b = slantBox(s);
            for (int a = b[0]; a <= b[1]; a++) {
               for (int r = b[2]; r <= b[3]; r++) {
                  if (s.contains(a, r)) {
                     boolean border = !s.contains(a + 1, r) || !s.contains(a - 1, r) || !s.contains(a, r + 1) || !s.contains(a, r - 1);
                     this.wingDeck(d, r, a, deck, border && Math.floorMod(a + r, 3) == 0, false);
                  }
               }
            }
         }
      }
   }

   /**
    * The quay columns of finger-quay wing w kept, out from the house: up to the first whose blocks all stand on the walls
    * or a tower (the wall often stands at the water: the quay runs along its foot, its blocks on the wall left out), from
    * the plan alone so every chunk agrees.
    */
   static int wingColumns(WallLayout walls, WallLayout.Dock d, DockWings.Wing w) {
      for (int i = 0; i < w.quay().size(); i++) {
         DockWings.Column c = w.quay().get(i);
         boolean any = false;
         for (int r = c.from(); r <= c.to(); r++) {
            any |= !onWall(walls, DockSlips.cellX(d, r, c.across()) + 0.5, DockSlips.cellZ(d, r, c.across()) + 0.5);
         }

         if (!any) {
            return i;
         }
      }

      return w.quay().size();
   }

   /** A wing's crane stands on its quay this many columns out from the house. */
   static final int WING_CRANE = 3;

   /**
    * Where a city's or capital's crane stands on its village dock house's wings (the user's pick of 2026-11-13, "Crane on
    * a wing": the old stone quay's treadwheel crane kept): {wing, row, across} of its post, a block in from the water
    * edge (on it where the quay is a block deep) of the first quay column from the WING_CRANE'th out, a kept column each
    * side, its post's block off the walls, on the first wing with one (straight ones first); null where there is none (another tier, the town dock, no such wing).
    */
   static int[] craneAt(String tier, DockSlips.Place p, WallLayout.Dock d, WallLayout walls) {
      if (p == null || p.wings() == null || p.slips().house != DockSlips.House.VILLAGE || !"city".equals(tier) && !"capital".equals(tier)) {
         return null;
      }

      for (boolean slanted : new boolean[]{false, true}) {
         for (int i = 0; i < p.wings().size(); i++) {
            DockWings.Wing w = p.wings().get(i);
            if (w.slanted() != slanted) {
               continue;
            }

            int n = wingColumns(walls, d, w);
            for (int k = WING_CRANE - 1; k < n - 1; k++) {
               DockWings.Column c = w.quay().get(k);
               int row = Math.max(c.from(), c.to() - 1);
               if (!onWall(walls, DockSlips.cellX(d, row, c.across()) + 0.5, DockSlips.cellZ(d, row, c.across()) + 0.5)) {
                  return new int[]{i, row, c.across()};
               }
            }
         }
      }

      return null;
   }

   /**
    * The wing's treadwheel crane as the old stone quay's (quay): its post five high, a stone slab round its foot on the
    * quay, the jib out over the water three blocks from the post's top, a chain hanging from its end.
    */
   private void wingCrane(WallLayout.Dock d, DockWings.Wing w, int n, int row, int across, int deck) {
      for (int dr = -1; dr <= 1; dr++) {
         for (int da = -1; da <= 1; da++) {
            int r = row + dr;
            int a = across + da;
            boolean quay = false;
            for (int i = 0; i < n; i++) {
               DockWings.Column c = w.quay().get(i);
               quay |= c.across() == a && r >= c.from() && r <= c.to();
            }

            if (dr == 0 && da == 0) {
               for (int k = deck + 1; k <= deck + 5; k++) {
                  this.wingBlock(d, r, a, k, Material.DOCK_POST);
               }
            } else if (quay && !onWall(this.b.walls, DockSlips.cellX(d, r, a) + 0.5, DockSlips.cellZ(d, r, a) + 0.5)) {
               this.wingBlock(d, r, a, deck + 1, Material.BRIDGE, Material.Shape.SLAB);
            }
         }
      }

      for (int k = 1; k <= 3; k++) {
         this.wingBlock(d, row + k, across, deck + 5, Material.TIMBER_RAIL);
      }

      this.wingBlock(d, row + 3, across, deck + 4, Material.CHAIN);
      this.wingBlock(d, row + 3, across, deck + 3, Material.CHAIN);
   }

   private void wingBlock(WallLayout.Dock d, int r, int across, int y, Material m) {
      this.wingBlock(d, r, across, y, m, Material.Shape.FULL);
   }

   /** A block at dock d's row r and `across`, height y, where it falls in this chunk. */
   private void wingBlock(WallLayout.Dock d, int r, int across, int y, Material m, Material.Shape shape) {
      int x = DockSlips.cellX(d, r, across);
      int z = DockSlips.cellZ(d, r, across);
      if (x >= this.x0 && x <= this.x0 + 15 && z >= this.z0 && z <= this.z0 + 15) {
         this.blocks.add(shape == Material.Shape.FULL ? new ChunkWork.Block(x, y, z, m) : new ChunkWork.Block(x, y, z, m, shape, 0));
      }
   }

   /** Whether the block whose middle is at x, z stands on a wall or a tower. */
   static boolean onWall(WallLayout walls, double x, double z) {
      return walls.onWall(x, z);
   }

   /** A slanting finger's cells' range: {across min, across max, row min, row max}. */
   static int[] slantBox(DockWings.Slant s) {
      double a0 = Double.MAX_VALUE;
      double a1 = -Double.MAX_VALUE;
      double r0 = Double.MAX_VALUE;
      double r1 = -Double.MAX_VALUE;
      for (double t : new double[]{0.0, s.width()}) {
         for (double n : new double[]{0.0, s.length()}) {
            double a = s.across() + s.ua() * t + s.na() * n;
            double r = s.row() + s.ur() * t + s.nr() * n;
            a0 = Math.min(a0, a);
            a1 = Math.max(a1, a);
            r0 = Math.min(r0, r);
            r1 = Math.max(r1, r);
         }
      }

      return new int[]{(int)Math.floor(a0) - 1, (int)Math.ceil(a1) + 1, (int)Math.floor(r0) - 1, (int)Math.ceil(r1) + 1};
   }

   /**
    * The rowing boats in a finger quay's slips (1m.45, the user's pick of 2026-11-20, "Boats in shallow slips": a slip too
    * shallow for a ship, on Free TerraForged's shallow shelf, takes rowing boats; its ship anchors out where the water is
    * deep): in every slip of a kept wing column (wingColumns) deep enough for a boat and holding no ship, two boats a
    * block off the quay's water edge, one by each side, bows out (one in a slip under three wide); in a slanting wing's
    * slips one at its near middle, bow out square to the shore. A boats-only quay's slips (villages, narrow rivers) the
    * same. From the plan alone: {x, z, facing} of each, every chunk agreeing.
    */
   static List<int[]> slipBoats(DockSlips.Place p, WallLayout.Dock d, WallLayout walls, List<Ships.Ship> ships) {
      List<int[]> boats = new ArrayList<>();
      if (p == null || p.wings() == null) {
         return boats;
      }

      int half = p.slips().house.half();
      int out = facing(d.ox(), d.oz());
      for (DockWings.Wing w : p.wings()) {
         int reach = half + wingColumns(walls, d, w);
         for (DockWings.Piece s : w.slips()) {
            if (!s.boat() || Math.max(Math.abs(s.lo()), Math.abs(s.hi())) > reach || slipShip(s, d, ships)) {
               continue;
            }

            int[][] at = s.hi() - s.lo() < 2 ? new int[][]{{(s.lo() + s.hi()) / 2, s.from() + 1}}
               : new int[][]{{s.lo() + 1, s.from() + 1}, {s.hi() - 1, s.from() + 3}};
            for (int[] c : at) {
               boats.add(new int[]{DockSlips.cellX(d, c[1], c[0]), DockSlips.cellZ(d, c[1], c[0]), out});
            }
         }

         for (DockWings.Slant s : w.slantSlips()) {
            if (!s.ok() || slantReach(s) > reach) {
               continue;
            }

            double t = s.width() / 2.0;
            double n = Math.min(1.5, s.length() / 2.0);
            int a = (int)Math.floor(s.across() + s.ua() * t + s.na() * n);
            int r = (int)Math.floor(s.row() + s.ur() * t + s.nr() * n);
            if (s.contains(a, r)) {
               // (The bow out square to the shore: the slip's own way out, (na, nr) in the dock's frame, in the world.)
               double dx = d.ox() * s.nr() - d.oz() * s.na();
               double dz = d.oz() * s.nr() + d.ox() * s.na();
               boats.add(new int[]{DockSlips.cellX(d, r, a), DockSlips.cellZ(d, r, a), facing(dx, dz)});
            }
         }
      }

      return boats;
   }

   /** Whether a ship's box meets straight slip s of dock d. */
   private static boolean slipShip(DockWings.Piece s, WallLayout.Dock d, List<Ships.Ship> ships) {
      int x0 = Integer.MAX_VALUE;
      int z0 = Integer.MAX_VALUE;
      int x1 = Integer.MIN_VALUE;
      int z1 = Integer.MIN_VALUE;
      for (int r : new int[]{s.from(), s.from() + s.length() - 1}) {
         for (int a : new int[]{s.lo(), s.hi()}) {
            x0 = Math.min(x0, DockSlips.cellX(d, r, a));
            z0 = Math.min(z0, DockSlips.cellZ(d, r, a));
            x1 = Math.max(x1, DockSlips.cellX(d, r, a));
            z1 = Math.max(z1, DockSlips.cellZ(d, r, a));
         }
      }

      for (Ships.Ship o : ships) {
         if (o.x() <= x1 && x0 <= o.x() + o.w() - 1 && o.z() <= z1 && z0 <= o.z() + o.d() - 1) {
            return true;
         }
      }

      return false;
   }

   /** This chunk's slip boats (slipBoats), each on the water. */
   private void slipBoats() {
      DockSlips.Place p = this.b.walls.finger;
      if (p == null || p.wings() == null) {
         return;
      }

      WallLayout.Dock d = this.b.walls.docks.get(p.dock());
      int[] box = p.box(d);
      if (box[0] > this.x0 + 15 || box[2] < this.x0 || box[1] > this.z0 + 15 || box[3] < this.z0) {
         return;
      }

      for (int[] b : slipBoats(p, d, this.b.walls, this.b.ships)) {
         if (b[0] >= this.x0 && b[0] <= this.x0 + 15 && b[1] >= this.z0 && b[1] <= this.z0 + 15 && this.real.water(b[0], b[1])
            && !onWall(this.b.walls, b[0] + 0.5, b[1] + 0.5)) {
            // (On the water's top, a block under the house's deck; the mod sets it on the water, or the ice.)
            this.things.add(new ChunkWork.Thing(ChunkWork.Thing.BOAT, b[0], p.y(), b[1], b[2], 0));
         }
      }
   }

   private static int slantReach(DockWings.Slant s) {
      int[] b = slantBox(s);
      return Math.max(Math.abs(b[0] + 1), Math.abs(b[1] - 1));
   }

   /**
    * One block of a finger quay's wing, dock d's row r and `across`, where it falls in this chunk and off the walls and
    * the moat: a plank at the deck (on the bank the ground eased to the block under it), a post down to the bed under it
    * when `post`, a bollard on it when `bollard`.
    */
   private void wingDeck(WallLayout.Dock d, int r, int across, int deck, boolean post, boolean bollard) {
      int x = DockSlips.cellX(d, r, across);
      int z = DockSlips.cellZ(d, r, across);
      if (x < this.x0 || x > this.x0 + 15 || z < this.z0 || z > this.z0 + 15) {
         return;
      }

      int c = (x - this.x0) * 16 + (z - this.z0);
      if (this.kind[c] == WALL || this.kind[c] == MOAT || onWall(this.b.walls, x + 0.5, z + 0.5)) {
         return;
      }

      boolean water = this.real.water(x, z);
      if (!water) {
         this.kind[c] = EASED;
         this.y[c] = deck - 1;
         this.top[c] = Material.GRASS;
      }

      this.blocks.add(new ChunkWork.Block(x, deck, z, Material.DOCK));
      if (water && post) {
         for (int k = this.real.ground(x, z) + 1; k < deck; k++) {
            this.blocks.add(new ChunkWork.Block(x, k, z, Material.DOCK_POST));
         }
      }

      if (bollard) {
         this.blocks.add(new ChunkWork.Block(x, deck + 1, z, Material.DOCK_POST));
      }
   }

   /**
    * Joins the docks' fences where two of them meet only at a corner (the 35th list's 1g.23, "i dont see propper
    * connected fences": a fence joins only side to side, so a jetty's rail ending beside a quay's, or a rail stepping
    * round the bank's curve, stood apart): a fence on one of the two blocks beside both, the one on a plank deck with
    * nothing on it yet, or where neither is (beside a water gate's grate) a post in its place. Every fence standing on dock
    * planks (the docks, the ships' wharf walks, the moat's gate bridges). (A quay's steps across a
    * chunk's edge are filled by riverQuay itself: quayStep.)
    */
   private void dockCorners() {
      java.util.Set<Long> rails = new java.util.HashSet<>();
      java.util.Set<Long> taken = new java.util.HashSet<>();
      java.util.Set<Long> decks = new java.util.HashSet<>();
      java.util.Set<Long> anyRail = new java.util.HashSet<>();
      for (ChunkWork.Block k : this.blocks) {
         if (k.material() != Material.AIR && k.material() != Material.WATER) {
            taken.add(key3(k.x(), k.y(), k.z()));
         }

         if (k.material() == Material.TIMBER_RAIL) {
            anyRail.add(key3(k.x(), k.y(), k.z()));
         }
      }

      for (int i = 0; i < this.blocks.size(); i++) {
         ChunkWork.Block k = this.blocks.get(i);
         if (k.material() == Material.DOCK && k.shape() == Material.Shape.FULL) {
            decks.add(key3(k.x(), k.y(), k.z()));
         }
      }

      List<Integer> lone = new ArrayList<>();
      for (int i = 0; i < this.blocks.size(); i++) {
         ChunkWork.Block k = this.blocks.get(i);
         if (k.material() == Material.TIMBER_RAIL && decks.contains(key3(k.x(), k.y() - 1, k.z()))) {
            rails.add(key3(k.x(), k.y(), k.z()));
            lone.add(i);
         }
      }

      for (int i : lone) {
         ChunkWork.Block k = this.blocks.get(i);
         int x = k.x();
         int y = k.y();
         int z = k.z();
         boolean side = false;
         for (int[] w : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
            side |= taken.contains(key3(x + w[0], y, z + w[1]));
         }

         if (side) {
            continue;
         }

         boolean corner = false;
         for (int[] w : new int[][]{{1, 1}, {1, -1}, {-1, 1}, {-1, -1}}) {
            if (!rails.contains(key3(x + w[0], y, z + w[1])) && !anyRail.contains(key3(x + w[0], y, z + w[1]))) {
               continue;
            }

            corner = true;

            for (int[] f : new int[][]{{x + w[0], z}, {x, z + w[1]}}) {
               long fk = key3(f[0], y, f[1]);
               if (this.index(f[0], f[1]) >= 0 && !taken.contains(fk) && decks.contains(key3(f[0], y - 1, f[1]))) {
                  this.blocks.add(new ChunkWork.Block(f[0], y, f[1], Material.TIMBER_RAIL));
                  taken.add(fk);
                  rails.add(fk);
                  side = true;
                  break;
               }
            }

            if (side) {
               break;
            }
         }

         if (corner && !side) {
            // (Nowhere to join it, as beside a water gate's grate: a post instead, which stands alone well.)
            this.blocks.set(i, new ChunkWork.Block(x, y, z, Material.DOCK_POST));
         }
      }
   }

   private static long key3(int x, int y, int z) {
      return ((long)(x & 0x3ffffff) << 38) | ((long)(z & 0x3ffffff) << 12) | (y & 0xfff);
   }

   /** The chunk index of block (x, z), or -1 outside the chunk. */
   /**
    * A fence, hedge or field wall post that meets another only at a corner (they never join so: a slanting lot's, yard's or
    * garden's side stepped diagonally) given a post of its own between them, on the free one of the two blocks beside both,
    * on its own ground and off the ways and the door paths: the 39th list's 1k.29, the user's "the fences are not connected
    * on the fnece posts that goes around farm fields, connect them" (most were the lot gardens' and the yards' fences, the
    * fields' own had their rule, fieldGap). Within this chunk: a pair across its edge is left.
    */
   private void joinCorners() {
      java.util.Map<Long, ChunkWork.Block> posts = new java.util.HashMap<>();
      java.util.Set<Long> taken = new java.util.HashSet<>();
      for (ChunkWork.Block k : this.blocks) {
         taken.add(cornerKey(k.x(), k.y(), k.z()));
         if (fieldEdge(k.material())) {
            posts.put(cornerKey(k.x(), k.y(), k.z()), k);
         }
      }

      // (A tree grown out of a hedge, FarmlandDress since 2026-11-16, stands in the hedge's line: no post on its trunk, and
      // a post beside it is joined.)
      java.util.Set<Long> trunks = new java.util.HashSet<>();
      for (ChunkWork.Tree t : this.trees) {
         for (int dy = 0; dy <= 1; dy++) {
            taken.add(cornerKey(t.x(), t.y() + dy, t.z()));
            trunks.add(cornerKey(t.x(), t.y() + dy, t.z()));
         }
      }

      List<ChunkWork.Block> added = new ArrayList<>();
      for (ChunkWork.Block k : posts.values()) {
         boolean side = false;
         for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
            for (int dy = -1; dy <= 1; dy++) {
               side |= posts.containsKey(cornerKey(k.x() + d[0], k.y() + dy, k.z() + d[1])) || trunks.contains(cornerKey(k.x() + d[0], k.y() + dy, k.z() + d[1]));
            }
         }

         if (side) {
            continue;
         }

         for (int[] d : new int[][]{{1, 1}, {1, -1}, {-1, 1}, {-1, -1}}) {
            boolean corner = false;
            for (int dy = -1; dy <= 1; dy++) {
               corner |= posts.containsKey(cornerKey(k.x() + d[0], k.y() + dy, k.z() + d[1]));
            }

            if (!corner) {
               continue;
            }

            for (int[] q : new int[][]{{k.x() + d[0], k.z()}, {k.x(), k.z() + d[1]}}) {
               int c = this.index(q[0], q[1]);
               if (c < 0 || this.kind[c] == NONE || this.y[c] != k.y() - 1 || this.pathed.contains(c) || this.top[c] != null && this.top[c].snowFree()
                  || taken.contains(cornerKey(q[0], k.y(), q[1])) || taken.contains(cornerKey(q[0], k.y() + 1, q[1]))) {
                  continue;
               }

               ChunkWork.Block post = new ChunkWork.Block(q[0], k.y(), q[1], k.material());
               added.add(post);
               taken.add(cornerKey(q[0], k.y(), q[1]));
               if (k.material() == Material.FIELD_HEDGE || posts.containsKey(cornerKey(k.x(), k.y() + 1, k.z()))) {
                  added.add(new ChunkWork.Block(q[0], k.y() + 1, q[1], k.material()));
                  taken.add(cornerKey(q[0], k.y() + 1, q[1]));
               }

               break;
            }
         }
      }

      this.blocks.addAll(added);
   }

   private static long cornerKey(int x, int y, int z) {
      return ((long)x << 38) ^ ((long)(y & 0xfff) << 26) ^ (z & 0x3ffffffL);
   }

   private int index(int x, int z) {
      int lx = x - this.x0;
      int lz = z - this.z0;
      return lx < 0 || lz < 0 || lx >= 16 || lz >= 16 ? -1 : lx * 16 + lz;
   }

   /**
    * Whether town bridge b's ramp point i is a stair step (1m.44, the user's pick of 2026-11-20, "Short ramps with steps"):
    * off the water, its next point a whole block higher; the facing up to it, else -1.
    */
   static int rampStep(StreetLayout.Bridge b, int i) {
      if (i >= b.waterFrom() && i <= b.waterTo()) {
         return -1;
      }

      double[] h = b.heights();
      for (int j : new int[]{i + 1, i - 1}) {
         if (j >= 0 && j < h.length && h[j] - h[i] >= 1.0 - 1e-6) {
            double[] p = b.line().get(i);
            double[] q = b.line().get(j);
            return facing(q[0] - p[0], q[1] - p[1]);
         }
      }

      return -1;
   }

   /** The facing (0 north, 1 east, 2 south, 3 west) nearest a direction. */
   private static int facing(double dx, double dz) {
      return Math.abs(dx) >= Math.abs(dz) ? dx >= 0.0 ? 1 : 3 : dz >= 0.0 ? 2 : 0;
   }

   /** The share (of 100) of a village's or hamlet's dirt path laid as coarse dirt (LIST-38 1j.8). */
   static final int PATH_COARSE = 34;

   /** A hash of a block position (0 to 99), for the palette's and the walls' variety. */
   static int hash(int x, int y, int z) {
      return Math.floorMod((int)((x * 734287L ^ y * 912367L ^ z * 438289L) >>> 3), 100);
   }

   /**
    * A gate shut (user, 2026-10-13: "gates need a closed look with a door in the middle"): planks fill the opening
    * from the floor to the arch (a palisade's top) on a line of blocks along the middle of the wall (behind the portcullis), joined side
    * to side so there is no gap even where the wall runs at a slant; a door in the middle, facing through the wall.
    * Whether the block is on the leaf.
    */
   private boolean gateLeaf(int x, int z, int floor, int open) {
      for (WallLayout.Gate g : this.b.walls.gates) {
         double px = x + 0.5;
         double pz = z + 0.5;
         double along = (px - g.x()) * g.dx() + (pz - g.z()) * g.dz();
         double across = -(px - g.x()) * g.dz() + (pz - g.z()) * g.dx();
         if (Math.abs(along) > g.half() || Math.abs(across) > 4.0) {
            continue;
         }

         // Only a gate square to the world is shut (user, 2026-10-13: doors only on gates at 90 degrees); a slanting
         // one stays open.
         if (!square(g) || !leaf(g, x, z)) {
            return false;
         }

         // A double door in the middle two blocks (the gate's middle is on a block edge), if the opening is two high;
         // each door hinged on its outer side.
         boolean door = open >= 3 && Math.abs(along) < 1.0;
         int facing = facing(-g.dz(), g.dx());
         if (door) {
            int partner = along > 0.0 ? facing(-g.dx(), -g.dz()) : facing(g.dx(), g.dz());
            facing |= partner == (facing + 3) % 4 ? Material.HINGE_RIGHT : 0;
         }

         for (int k = floor + 1; k <= floor + open; k++) {
            if (door && k == floor + 1) {
               this.blocks.add(new ChunkWork.Block(x, k, z, Material.DOOR_LOWER, Material.Shape.FULL, facing));
            } else if (door && k == floor + 2) {
               this.blocks.add(new ChunkWork.Block(x, k, z, Material.DOOR_UPPER, Material.Shape.FULL, facing));
            } else {
               this.blocks.add(new ChunkWork.Block(x, k, z, Material.GATE_LEAF));
            }
         }

         return true;
      }

      return false;
   }

   /** Whether a gate runs along x or z (its leaf and doors are built only then). */
   static boolean square(WallLayout.Gate g) {
      return Math.max(Math.abs(g.dx()), Math.abs(g.dz())) > 0.999;
   }

   /**
    * The gate frame at a column of wall: {the height of the beam over the gate, 1 for a post at a side of the opening
    * (logs from the floor to the beam) or 0 for the beam alone}, or null away from any square gate.
    */
   private int[] frame(int x, int z, int floor) {
      for (WallLayout.Gate g : this.b.walls.gates) {
         double px = x + 0.5;
         double pz = z + 0.5;
         double along = (px - g.x()) * g.dx() + (pz - g.z()) * g.dz();
         double across = -(px - g.x()) * g.dz() + (pz - g.z()) * g.dx();
         if (!square(g) || Math.abs(along) > g.half() + 1.0 || Math.abs(across) > GATE_DEPTH) {
            continue;
         }

         return new int[]{floor + g.height() + 1, Math.abs(along) > g.half() ? 1 : 0};
      }

      return null;
   }

   /**
    * Whether a block is on a gate's leaf: in its opening, its middle within half a block's width across the wall's
    * line (measured across the line, so a slanting leaf is still one block thick and edge to edge).
    */
   private static boolean leaf(WallLayout.Gate g, int x, int z) {
      double px = x + 0.5;
      double pz = z + 0.5;
      double along = (px - g.x()) * g.dx() + (pz - g.z()) * g.dz();
      double across = -(px - g.x()) * g.dz() + (pz - g.z()) * g.dx();
      double w = (Math.abs(g.dx()) + Math.abs(g.dz())) / 2.0;
      return Math.abs(along) <= g.half() && across > -w && across <= w;
   }

   /**
    * How far a gate's opening runs either side of its wall's line (blocks): through the deepest gatehouse, a capital's,
    * 8 deep since its walls are 6 thick (the user's WL-1, 2026-10-18); 4 left its last row standing across the way.
    */
   static final double GATE_DEPTH = 5.0;

   /** How many blocks of a gate's opening stand over the column (0 where there is no gate). */
   /** The floor of the gate whose opening holds a point (Integer.MIN_VALUE: none). */
   private int gateFloor(double px, double pz) {
      for (WallLayout.Gate g : this.b.walls.gates) {
         double along = (px - g.x()) * g.dx() + (pz - g.z()) * g.dz();
         double across = -(px - g.x()) * g.dz() + (pz - g.z()) * g.dx();
         if (Math.abs(along) <= g.half() && Math.abs(across) <= GATE_DEPTH) {
            return g.floor();
         }
      }

      return Integer.MIN_VALUE;
   }

   private int gateOpening(double px, double pz) {
      for (WallLayout.Gate g : this.b.walls.gates) {
         double along = (px - g.x()) * g.dx() + (pz - g.z()) * g.dz();
         double across = -(px - g.x()) * g.dz() + (pz - g.z()) * g.dx();
         if (Math.abs(along) <= g.half() && Math.abs(across) <= GATE_DEPTH) {
            return g.height();
         }
      }

      return 0;
   }

   /** How far before and behind a gate its way is kept clear (blocks from the wall's line). */
   static final double GATE_WAY = 14.0;

   /**
    * In a gate's way: its width and a block and a half each side, GATE_WAY before and behind it (user, 2026-10-14:
    * "some gates still have a pillar in front of them": a street lamp or a buttress stood in the way through).
    */
   private boolean beforeGate(double px, double pz) {
      for (WallLayout.Gate g : this.b.walls.gates) {
         double along = (px - g.x()) * g.dx() + (pz - g.z()) * g.dz();
         double across = -(px - g.x()) * g.dz() + (pz - g.z()) * g.dx();
         if (Math.abs(along) <= g.half() + 1.5 && Math.abs(across) <= GATE_WAY) {
            return true;
         }
      }

      return false;
   }

   // ------------------------------------------------------------------ lamps and bridges

   private void lamps() {
      // (None in a pillagers' camp: its fire is its light.)
      if (Camps.loot(this.plan.tier()) >= 0) {
         return;
      }

      // The doors standing in this chunk (houses' and landmarks'): no lamp right before one (user, 2026-10-15: "lamp
      // post infront of a door", 13158 148 10601).
      java.util.List<int[]> doors = new ArrayList<>();
      for (ChunkWork.Block k : this.blocks) {
         if (k.material() == Material.DOOR_LOWER) {
            doors.add(new int[]{k.x(), k.y(), k.z()});
         }
      }

      for (StreetLayout.Lamp planned : this.b.streets.lamps) {
         int lx = planned.x() - this.x0;
         int lz = planned.z() - this.z0;
         if (lx < 0 || lz < 0 || lx >= 16 || lz >= 16) {
            continue;
         }

         // A post at the side of its way, never in the middle of it (the user's screenshot of 2026-11-01, "lamp posts in
         // the middle of path, they should be on the side of the paths"): moved within SIDE_REACH to a block of the way
         // with a lot, wall or the land beside it and two of the way left past it; on a way too narrow for that, a
         // lantern on a house wall or none. (Squares keep theirs where they stand: a brazier in the open.)
         StreetLayout.Lamp lamp = planned;
         if (!this.inSquare(planned.x() + 0.5, planned.z() + 0.5)) {
            int floor0 = this.y[lx * 16 + lz];
            int[] side = toSide(lx, lz, (a, b) -> this.wayAt(a, b, floor0));
            if (side == null) {
               if (this.kind[lx * 16 + lz] == STREET && !Houses.POOR.contains(this.wardAt(planned.x() + 0.5, planned.z() + 0.5))) {
                  this.bracketNear(lx, lz, floor0, false);
               }

               continue;
            }

            lx = side[0];
            lz = side[1];
            lamp = new StreetLayout.Lamp(this.x0 + lx, this.z0 + lz, planned.floor());
         }

         boolean byDoor = false;
         for (int[] d : doors) {
            byDoor |= Math.max(Math.abs(d[0] - lamp.x()), Math.abs(d[2] - lamp.z())) <= 1 && Math.abs(d[1] - (this.y[lx * 16 + lz] + 1)) <= 2;
         }

         if (byDoor) {
            continue;
         }

         int c = lx * 16 + lz;
         // (Not in a barbican's court either: user, 2026-10-15, a lamp in a gate's court at 15921 116 9183.)
         if (this.kind[c] != STREET || this.stairs[c] || this.pway[(lx + 1) * 18 + lz + 1] != null || this.beforeGate(lamp.x() + 0.5, lamp.z() + 0.5)
            || this.inBarbican(lamp.x() + 0.5, lamp.z() + 0.5)) {
            continue;
         }

         // A lamp only where its blocks are free: it takes nothing away (user, 2026-10-14: "a pillar in front of them and
         // pillar shaped hole in them", "roofs ... have holes": a lamp cleared its whole column, through a gate's leaf
         // and the wall over the arch, or a roof's eaves over the street).
         int floor = this.y[c];
         // The lamp by its place (docs/LAMPS.md, the user's picks of 2026-10-15): a brazier in a square (L-4), a torch on
         // a plain post in a poor ward (L-8), a lantern on a bracket from a house wall in a lane (L-1), an iron cresset
         // on a house wall for every other lamp of a rich ward (L-2), two arms at a main streets' crossing (L-3); the
         // posts' wood and foot by the climate (L-6, in the palette).
         double px = lamp.x() + 0.5;
         double pz = lamp.z() + 0.5;
         String ward = this.wardAt(px, pz);
         if (this.inSquare(px, pz)) {
            if (this.lampFree(lamp.x(), lamp.z(), floor, 3)) {
               this.brazier(lamp.x(), lamp.z(), floor);
            }

            continue;
         }

         // (The 38th list's 1j.6, the user's pick: the town's free-standing lamp posts are TongDaWay's and RoadWeaver's by
         // its size, B3 in cities and capitals, B1 in towns and market towns, C3 in villages and hamlets, as the roads'
         // lamps; the braziers in squares and the lanterns and cressets on house walls stay ours.)
         int start = Math.floorMod(lamp.x() * 31 + lamp.z() * 17, 4);
         boolean poor = Houses.POOR.contains(ward);
         boolean bracketed = !poor && (this.lane(px, pz) && this.bracketNear(lx, lz, floor, false)
            || Houses.RICH.contains(ward) && hash(lamp.x(), 0, lamp.z()) < 50 && this.bracketNear(lx, lz, floor, true));
         if (bracketed) {
            continue;
         }

         if (this.lampTemplate(lampPost(this.plan.tier()), lamp.x(), lamp.z(), floor, start)
            || this.lampTemplate(RoadPosts.Post.LAMP_VILLAGE, lamp.x(), lamp.z(), floor, start)) {
            continue;
         }

         if (poor) {
            if (this.lampFree(lamp.x(), lamp.z(), floor, 3)) {
               this.blocks.add(new ChunkWork.Block(lamp.x(), floor + 1, lamp.z(), Material.LAMP_POST));
               this.blocks.add(new ChunkWork.Block(lamp.x(), floor + 2, lamp.z(), Material.LAMP_POST));
               this.blocks.add(new ChunkWork.Block(lamp.x(), floor + 3, lamp.z(), Material.TORCH));
            }

            continue;
         }

         // (Where no template has room: the old posts. Every other lamp of a rich ward by a hash of its place, above: by
         // x + z's parity until 2026-10-17, and a city's lamps all stood on odd squares, so no cressets at all.)
         boolean crossing = this.crossing(px, pz);
         // The Pattern Book's T-20: a dark oak fence post on a stone foot (stripped logs until 2026-10-15, "logs are too
         // ugly"; a stone column for a morning; then the user's pick, "Dark oak fence post"), a fence arm at its top over
         // the street, and a lantern hung from it on a chain, above head height; the arm toward a street block on the
         // same level (and the street going on beyond it), in this chunk. The old fence post and lantern where there is
         // no room.
         boolean armed = false;
         if (this.lampFree(lamp.x(), lamp.z(), floor, LAMP_HEIGHT)) {
            int[][] ways = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
            // (At a crossing both arms of a pair, where both have room; else one, as everywhere.)
            for (int pass = crossing ? 0 : 1; pass < 2 && !armed; pass++) {
               for (int t = 0; t < 4 && !armed; t++) {
                  int n = (start + t) % 4;
                  boolean one = this.armRoom(lx, lz, n, floor);
                  if (!one || pass == 0 && (n > 1 || !this.armRoom(lx, lz, n + 2, floor))) {
                     continue;
                  }

                  this.blocks.add(new ChunkWork.Block(lamp.x(), floor + 1, lamp.z(), Material.LAMP_FOOT));
                  for (int k = 2; k <= LAMP_HEIGHT; k++) {
                     this.blocks.add(new ChunkWork.Block(lamp.x(), floor + k, lamp.z(), k == LAMP_HEIGHT ? Material.LAMP_CAP : Material.LAMP_PILLAR));
                  }

                  for (int m : pass == 0 ? new int[]{n, n + 2} : new int[]{n}) {
                     int ax = this.x0 + lx + ways[m][0];
                     int az = this.z0 + lz + ways[m][1];
                     this.blocks.add(new ChunkWork.Block(ax, floor + LAMP_HEIGHT, az, Material.LAMP_POST));
                     this.blocks.add(new ChunkWork.Block(ax, floor + LAMP_HEIGHT - 1, az, Material.CHAIN));
                     this.blocks.add(new ChunkWork.Block(ax, floor + LAMP_HEIGHT - 2, az, Material.LANTERN_HANGING));
                  }

                  armed = true;
               }
            }
         }

         if (!armed && this.lampFree(lamp.x(), lamp.z(), floor, 3)) {
            this.blocks.add(new ChunkWork.Block(lamp.x(), floor + 1, lamp.z(), Material.LAMP_POST));
            this.blocks.add(new ChunkWork.Block(lamp.x(), floor + 2, lamp.z(), Material.LAMP_POST));
            this.blocks.add(new ChunkWork.Block(lamp.x(), floor + 3, lamp.z(), Material.LANTERN));
         }
      }
   }

   /** How far a street lamp may move to stand at its way's side (blocks, each way). */
   static final int SIDE_REACH = 3;

   /**
    * What lies at chunk block (lx, lz) for a lamp on a way at one floor (see toSide): 1 the way (a street block of that
    * floor, no stair), 0 its side (a lot, a wall, the land), -1 unknown (outside the chunk's ring) or a way at another floor.
    */
   private int wayAt(int lx, int lz, int floor) {
      if (lx < -1 || lz < -1 || lx > 16 || lz > 16) {
         return -1;
      }

      int p = (lx + 1) * 18 + lz + 1;
      if (this.pkind[p] != STREET) {
         return 0;
      }

      if (lx < 0 || lz < 0 || lx > 15 || lz > 15) {
         return this.py[p] == floor ? 1 : -1;
      }

      int c = lx * 16 + lz;
      return this.y[c] == floor && !this.stairs[c] ? 1 : -1;
   }

   /**
    * The block nearest (lx, lz) in the chunk, within SIDE_REACH, where a lamp post stands at the side of its way: on the
    * way, with its side (`at` 0) next to it one way and two blocks of the way the other; (lx, lz) itself where it is one;
    * null where there is none (a way too narrow for a post at its side). `at` as wayAt.
    */
   static int[] toSide(int lx, int lz, java.util.function.BiFunction<Integer, Integer, Integer> at) {
      int[][] ways = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
      int[] best = null;
      int bestD = Integer.MAX_VALUE;
      for (int dx = -SIDE_REACH; dx <= SIDE_REACH; dx++) {
         for (int dz = -SIDE_REACH; dz <= SIDE_REACH; dz++) {
            int x = lx + dx;
            int z = lz + dz;
            int d = dx * dx + dz * dz;
            if (x < 0 || z < 0 || x > 15 || z > 15 || d >= bestD || at.apply(x, z) != 1) {
               continue;
            }

            for (int[] w : ways) {
               if (at.apply(x + w[0], z + w[1]) == 0 && at.apply(x - w[0], z - w[1]) == 1 && at.apply(x - 2 * w[0], z - 2 * w[1]) == 1) {
                  best = new int[]{x, z};
                  bestD = d;
                  break;
               }
            }
         }
      }

      // (In the open middle of a way wide every way, two blocks of it all round, a post is in nobody's path: kept.)
      if (best == null && at.apply(lx, lz) == 1) {
         boolean open = true;
         for (int[] w : ways) {
            open &= at.apply(lx + w[0], lz + w[1]) == 1 && at.apply(lx + 2 * w[0], lz + 2 * w[1]) == 1;
         }

         if (open) {
            best = new int[]{lx, lz};
         }
      }

      return best;
   }

   /** The town's lamp post by its size (1j.6, the user's pick): B3 in cities and capitals, B1 in towns and market towns, C3 else. */
   static RoadPosts.Post lampPost(String tier) {
      return switch (tier) {
         case "city", "capital" -> RoadPosts.Post.LAMP_CITY;
         case "town", "market_town" -> RoadPosts.Post.LAMP_TOWN;
         default -> RoadPosts.Post.LAMP_VILLAGE;
      };
   }

   /** How high a lamp template's columns must be free over the street (the tallest, the city's, is 7). */
   static final int LAMP_ROOM = 7;

   /**
    * The lamp post template (RoadPosts, the roads' own, in the climate's wood and stone) standing at x, z on the street at
    * `floor`, turned the first way from `start` whose every column lies in this chunk, is free LAMP_ROOM up and has no
    * ground over the street's but a block; false where none has room.
    */
   private boolean lampTemplate(RoadPosts.Post post, int x, int z, int floor, int start) {
      for (int t = 0; t < 4; t++) {
         int arm = (start + t) % 4;
         int[] box = {Integer.MAX_VALUE, Integer.MAX_VALUE, Integer.MIN_VALUE, Integer.MIN_VALUE};
         boolean room = true;
         for (int[] c : RoadPosts.cells(post, x, z, arm)) {
            int cx = c[0] - this.x0;
            int cz = c[1] - this.z0;
            if (cx < 0 || cz < 0 || cx >= 16 || cz >= 16 || this.y[cx * 16 + cz] > floor + 1 || !this.lampFree(c[0], c[1], floor, LAMP_ROOM)) {
               room = false;
               break;
            }

            box[0] = Math.min(box[0], c[0]);
            box[1] = Math.min(box[1], c[1]);
            box[2] = Math.max(box[2], c[0]);
            box[3] = Math.max(box[3], c[1]);
         }

         if (room) {
            this.templates.add(ChunkWork.Template.prebuilt(LAMP_PREFIX + RoadPosts.name(post, this.b.style.climate()), box[0], floor + 1, box[1],
               RoadPosts.turns(arm), box[2] - box[0] + 1, box[3] - box[1] + 1));
            return true;
         }
      }

      return false;
   }

   /** Where the town's lamp templates are (copies of the roads' ones, so a town has them without the Roads mod). */
   static final String LAMP_PREFIX = "settlements2:";

   /** A street lamp's height over its street (T-20): the arm at the top, the lantern two under it, above a head. */
   static final int LAMP_HEIGHT = 5;

   /** Whether a lamp's arm may reach way n from block lx, lz: a street block on its level there, the street going on beyond. */
   private boolean armRoom(int lx, int lz, int n, int floor) {
      int[][] ways = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
      int ax = lx + ways[n][0];
      int az = lz + ways[n][1];
      int bx = ax + ways[n][0];
      int bz = az + ways[n][1];
      if (ax < 0 || az < 0 || ax >= 16 || az >= 16) {
         return false;
      }

      int a = ax * 16 + az;
      boolean beyond = bx < 0 || bz < 0 || bx >= 16 || bz >= 16 || this.kind[bx * 16 + bz] == STREET;
      return this.kind[a] == STREET && !this.stairs[a] && this.y[a] == floor && beyond && this.lampFree(this.x0 + ax, this.z0 + az, floor, LAMP_HEIGHT);
   }

   /** A brazier (L-4, L-5): a fire on a pillar of the walls' stone, two high. */
   private void brazier(int x, int z, int floor) {
      this.blocks.add(new ChunkWork.Block(x, floor + 1, z, Material.WALL));
      this.blocks.add(new ChunkWork.Block(x, floor + 2, z, Material.WALL));
      this.blocks.add(new ChunkWork.Block(x, floor + 3, z, Material.FIRE_BASKET));
   }

   /**
    * A light on a house wall beside block lx, lz (L-1, L-2): where a house's wall stands next to it on the same level,
    * a fence arm out of the wall four up with a lantern under it, or (`fire`) a stone bracket three up with a fire on it
    * (an iron cresset). Whether it was set.
    */
   private boolean bracket(int lx, int lz, int floor, boolean fire) {
      int x = this.x0 + lx;
      int z = this.z0 + lz;
      if (!this.lampFree(x, z, floor, 4)) {
         return false;
      }

      int[][] ways = {{0, -1}, {1, 0}, {0, 1}, {-1, 0}};
      for (int n = 0; n < 4; n++) {
         int p = (lx + 1 + ways[n][0]) * 18 + lz + 1 + ways[n][1];
         if (this.pkind[p] != LOT || !this.pfoot[p] || this.py[p] != floor) {
            continue;
         }

         if (fire) {
            this.blocks.add(new ChunkWork.Block(x, floor + 3, z, Material.WALL, Material.Shape.STAIRS_TOP, n));
            this.blocks.add(new ChunkWork.Block(x, floor + 4, z, Material.FIRE_BASKET));
         } else {
            this.blocks.add(new ChunkWork.Block(x, floor + 4, z, Material.LAMP_POST));
            this.blocks.add(new ChunkWork.Block(x, floor + 3, z, Material.LANTERN_HANGING));
         }

         return true;
      }

      return false;
   }

   /** A wall light's reach: it goes on the nearest house wall within this many blocks of its lamp's place, on the street (4 since 2026-10-31: the streets between wards six wide, 0y.24). */
   static final int BRACKET_REACH = 4;

   /** A light on a house wall (see bracket) from the street block nearest lx, lz (within BRACKET_REACH) where one fits. */
   private boolean bracketNear(int lx, int lz, int floor, boolean fire) {
      for (int r = 0; r <= BRACKET_REACH; r++) {
         for (int a = -r; a <= r; a++) {
            for (int b = -r; b <= r; b++) {
               int ax = lx + a;
               int az = lz + b;
               if (Math.max(Math.abs(a), Math.abs(b)) != r || ax < 0 || az < 0 || ax >= 16 || az >= 16) {
                  continue;
               }

               int c = ax * 16 + az;
               if (this.kind[c] == STREET && !this.stairs[c] && this.y[c] == floor && !this.beforeGate(this.x0 + ax + 0.5, this.z0 + az + 0.5)
                  && this.bracket(ax, az, floor, fire)) {
                  return true;
               }
            }
         }
      }

      return false;
   }

   /** The ward at a point (its type), or "". */
   private String wardAt(double px, double pz) {
      for (CityPlan.Ward w : this.plan.wards()) {
         if (Shapes.inside(w.outline(), px, pz)) {
            return w.type();
         }
      }

      return "";
   }

   /** Whether a point is in a square (paved, a market's or a church's). */
   private boolean inSquare(double px, double pz) {
      for (List<double[]> sq : this.plan.squares()) {
         if (Shapes.inside(sq, px, pz)) {
            return true;
         }
      }

      return false;
   }

   /** Whether a point is on a lane, off the streets. */
   private boolean lane(double px, double pz) {
      for (List<double[]> s : this.plan.streets()) {
         if (Shapes.polyline(px, pz, s) <= STREET_HALF + 1.0) {
            return false;
         }
      }

      for (List<double[]> l : this.lanes) {
         if (Shapes.polyline(px, pz, l) <= LANE_HALF + 0.5) {
            return true;
         }
      }

      return false;
   }

   /** Whether two of the main streets meet near a point (within CROSSING blocks of both). */
   static final double CROSSING = 4.0;

   private boolean crossing(double px, double pz) {
      int n = 0;
      for (List<double[]> s : this.plan.streets()) {
         n += Shapes.polyline(px, pz, s) <= CROSSING ? 1 : 0;
      }

      return n >= 2;
   }

   /**
    * A brazier either side of each stone gate's way on its outer side (L-5, "a fire basket either side of each gate's
    * way, on the gatehouse front"), just before the gatehouse, where the ground is open and free (not in a moat, a
    * barbican's court or water).
    */
   private void gateFires() {
      if (this.outerWall == null) {
         return;
      }

      for (WallLayout.Gate g : this.b.walls.gates) {
         if (g.kind() != WallLayout.Kind.STONE) {
            continue;
         }

         // (The way's direction out of the town: across the wall, toward the side outside the outer wall.)
         double ox = -g.dz();
         double oz = g.dx();
         boolean plus = Shapes.inside(this.outerWall, g.x() + ox * GATE_FIRE_OUT, g.z() + oz * GATE_FIRE_OUT);
         boolean minus = Shapes.inside(this.outerWall, g.x() - ox * GATE_FIRE_OUT, g.z() - oz * GATE_FIRE_OUT);
         if (plus == minus) {
            continue; // an inner ring's gate
         }

         double sx = plus ? -ox : ox;
         double sz = plus ? -oz : oz;
         for (int side = -1; side <= 1; side += 2) {
            double fx = g.x() + sx * GATE_FIRE_OUT + g.dx() * (g.half() + 2.0) * side;
            double fz = g.z() + sz * GATE_FIRE_OUT + g.dz() * (g.half() + 2.0) * side;
            int x = (int)Math.floor(fx);
            int z = (int)Math.floor(fz);
            int c = this.index(x, z);
            if (c < 0 || this.kind[c] == NONE || this.kind[c] == WALL || this.kind[c] == MOAT || this.wet(c, x, z) || this.stairs[c]
               || this.inBarbican(x + 0.5, z + 0.5) || !this.lampFree(x, z, this.y[c], 3)) {
               continue;
            }

            this.brazier(x, z, this.y[c]);
         }
      }
   }

   /** The gate fires stand this far out from the wall's line (past the gatehouse, which reaches 5.5). */
   static final double GATE_FIRE_OUT = 7.0;

   /** Whether no block is laid at x, z from a block over `floor` up to `height` over it. */
   private boolean lampFree(int x, int z, int floor, int height) {
      for (ChunkWork.Block bl : this.blocks) {
         if (bl.x() == x && bl.z() == z && bl.y() > floor && bl.y() <= floor + height) {
            return false;
         }
      }

      return true;
   }

   /**
    * Bridges (StreetLayout.Bridge; docs/BRIDGES.md, the user's picks of 2026-10-17): a stone bridge on its arches and piers
    * (BR-1, BR-3: the masonry from each arch's curve up to the deck, the piers from the bed or the ground), the ground
    * left open under the arches on land for the way along the bank (BR-2); a stair cornice under the deck's edge; over the
    * water each pier's cutwaters carried up as a refuge in the parapet with a lantern or a bench by turns (BR-4); the
    * stone weathered by the palette (BR-5). A timber trestle on posts and beams (BR-10); a packhorse bridge on its one
    * humped arch, low-railed (BR-9). The ramps where they run low built solid on the street (a slab on each half block).
    */
   private void bridges() {
      for (StreetLayout.Bridge bridge : this.b.streets.bridges) {
         if (!this.near(bridge.line(), bridge.half() + StreetLayout.CHAPEL_DEEP + 4.0)) {
            continue;
         }

         boolean timber = bridge.kind() == StreetLayout.TIMBER;
         boolean packhorse = bridge.kind() == StreetLayout.PACKHORSE;
         // (A stone bridge running slantwise: no cornice of stairs (they zigzag block by block) and a parapet of whole blocks
         // (wall blocks stood as single posts corner to corner): the 35th list's 1g.21, the user's "Clean stone arch".)
         double[] lineA = bridge.line().get(0);
         double[] lineB = bridge.line().get(bridge.line().size() - 1);
         double lineLen = Fast.hypot(lineB[0] - lineA[0], lineB[1] - lineA[1]);
         boolean slant = lineLen > 1e-6 && Math.min(Math.abs(lineB[0] - lineA[0]), Math.abs(lineB[1] - lineA[1])) / lineLen > 0.26;
         List<double[]> line = bridge.line();
         // (The deck's ends and middle, for its lanterns: L-7.)
         int deckA = -1;
         int deckB = -1;
         for (int i = 0; i < line.size(); i++) {
            if (bridge.heights()[i] >= bridge.deck() - 1e-6) {
               deckA = deckA < 0 ? i : deckA;
               deckB = i;
            }
         }

         int deckMid = (deckA + deckB) / 2;
         for (int lx = 0; lx < 16; lx++) {
            for (int lz = 0; lz < 16; lz++) {
               int x = this.x0 + lx;
               int z = this.z0 + lz;
               double px = x + 0.5;
               double pz = z + 0.5;
               double d = Shapes.polyline(px, pz, line);
               if (d > bridge.half() + StreetLayout.CHAPEL_DEEP + 2.5) {
                  continue;
               }

               int index = nearestIndex(line, px, pz);
               // Its built width here: the deck, wider under a great bridge's tower, chapel and houses (BR-6, BR-7, BR-8).
               double[] l0 = line.get(Math.max(0, index - 1));
               double[] l1 = line.get(Math.min(line.size() - 1, index + 1));
               int side = (-(l1[1] - l0[1])) * (px - line.get(index)[0]) + (l1[0] - l0[0]) * (pz - line.get(index)[1]) >= 0.0 ? 1 : -1;
               double reach = bridge.edge(index, side);
               if (d > reach + 2.5) {
                  continue;
               }

               double h = bridge.heights()[index];
               int top = (int)Math.floor(h);
               boolean slab = h - top >= 0.5;
               boolean wet = this.real.water(x, z);
               int c = lx * 16 + lz;
               // The ground under it: the river's bed, else the street as laid or the land.
               int floor = wet || this.kind[c] == NONE ? this.real.ground(x, z) : this.y[c];
               int[] pier = bridge.pier(index);
               StreetLayout.Arch arch = bridge.arch(index);
               boolean carried = !timber && (pier != null || arch != null);
               // (Toward the bridge's line: for the cornice's and the refuges' stairs.)
               double[] q = line.get(index);
               int inward = facing(q[0] - px, q[1] - pz);
               // A refuge over a pier's cutwaters (BR-4): the pier's middle blocks, over the water, on a stone bridge.
               boolean refuge = !timber && !packhorse && pier != null && wet && pier[1] - pier[0] >= 2 && reach == bridge.half();
               boolean refugeMiddle = refuge && index > pier[0] && index < pier[1];
               if (d > reach + 0.5) {
                  boolean band1 = d <= reach + 1.5;
                  if (refuge && (band1 || refugeMiddle)) {
                     // The cutwater from the bed, the refuge's floor level with the deck, its parapet round its outer side and
                     // ends; in the first band at the pier's middle a lantern on a post or a bench, by the pier's number.
                     for (int k = floor + 1; k <= top; k++) {
                        this.blocks.add(new ChunkWork.Block(x, k, z, Material.BRIDGE));
                     }

                     int deckTop = top;
                     if (slab) {
                        this.blocks.add(new ChunkWork.Block(x, top + 1, z, Material.BRIDGE, Material.Shape.SLAB, 0));
                        deckTop = top + 1;
                     }

                     if (!band1 || index == pier[0] || index == pier[1]) {
                        this.blocks.add(new ChunkWork.Block(x, deckTop + 1, z, Material.BRIDGE_RAIL));
                     } else if (index == (pier[0] + pier[1]) / 2) {
                        if (bridge.piers().indexOf(pier) % 2 == 0) {
                           this.blocks.add(new ChunkWork.Block(x, deckTop + 1, z, Material.LAMP_POST));
                           this.blocks.add(new ChunkWork.Block(x, deckTop + 2, z, Material.LANTERN));
                        } else {
                           this.blocks.add(new ChunkWork.Block(x, deckTop + 1, z, Material.STAIR_WOOD, Material.Shape.STAIRS, (inward + 2) % 4));
                        }
                     }
                  } else if (band1 && carried && !packhorse && !slant && top - 1 > floor + 1) {
                     // The cornice (CIR's archCornice): an upside-down stair under the deck's edge along the arches.
                     this.blocks.add(new ChunkWork.Block(x, top - 1, z, Material.BRIDGE, Material.Shape.STAIRS_TOP, inward));
                  }

                  continue;
               }

               if (wet && timber) {
                  // A timber span: planks on beams along its edges and across every three blocks, posts down to the bed
                  // at its edges every three.
                  boolean edge = d > bridge.half() - 0.5;
                  int along1 = Math.abs(line.get(line.size() - 1)[0] - line.get(0)[0]) >= Math.abs(line.get(line.size() - 1)[1] - line.get(0)[1]) ? 1 : 2;
                  this.blocks.add(new ChunkWork.Block(x, top, z, Material.DOCK));
                  if (edge && index % 3 == 0) {
                     for (int k = floor + 1; k < top; k++) {
                        this.blocks.add(new ChunkWork.Block(x, k, z, Material.DOCK_POST));
                     }
                  } else if (top - 1 > floor && (edge || index % 3 == 0)) {
                     this.blocks.add(new ChunkWork.Block(x, top - 1, z, Material.BEAM, Material.Shape.FULL, edge ? along1 : 3 - along1));
                  }
               } else if (carried) {
                  // On its arches and piers: a pier solid from the ground, over an arch the masonry from its curve up; the
                  // ground under an arch on land left as it is (the way along the bank, BR-2).
                  int from = pier != null ? floor + 1 : Math.max(floor + 1, (int)Math.floor(arch.top(index)) + 1);
                  int lowest = from;
                  this.blocks.removeIf(bl -> bl.x() == x && bl.z() == z && bl.y() >= lowest && bl.y() <= top + 3);
                  for (int k = from; k <= top; k++) {
                     this.blocks.add(new ChunkWork.Block(x, k, z, Material.BRIDGE));
                  }
               } else {
                  // A ramp: solid from the ground (or the street) up to its surface, where that is above it; a stair at its
                  // top where the ramp climbs a whole block to its next point (a short ramp's steps, 1m.44).
                  if (top + (slab ? 1 : 0) <= floor) {
                     continue;
                  }

                  int up = slab ? -1 : rampStep(bridge, index);
                  this.blocks.removeIf(bl -> bl.x() == x && bl.z() == z && bl.y() > floor);
                  for (int k = floor + 1; k <= top; k++) {
                     this.blocks.add(k == top && up >= 0 ? new ChunkWork.Block(x, k, z, Material.BRIDGE, Material.Shape.STAIRS, up) : new ChunkWork.Block(x, k, z, Material.BRIDGE));
                  }
               }

               int deckTop = top;
               if (slab) {
                  this.blocks.add(new ChunkWork.Block(x, top + 1, z, timber && wet ? Material.DOCK : Material.BRIDGE, Material.Shape.SLAB, 0));
                  deckTop = top + 1;
               }

               // (Not round its ends: past the line's first or last point the distance curves round the end, and where a ramp's
               // foot stands a slab over the street the parapet closed the bridge's mouth, a step of two to the street, the
               // castle of city-mountain_valley-2 out of reach on foot, 2026-11-06.)
               boolean past = false;
               if (index == 0 || index == line.size() - 1) {
                  double[] e = line.get(index);
                  double[] f = line.get(index == 0 ? 1 : line.size() - 2);
                  past = (px - e[0]) * (e[0] - f[0]) + (pz - e[1]) * (e[1] - f[1]) > 0.0;
               }

               // The parapet along both edges (open into a refuge; none where buildings stand on it); a packhorse bridge's a
               // slab high.
               if (d > bridge.half() - 0.5 && !refugeMiddle && reach == bridge.half() && !past) {
                  // (A stone parapet a block over the walk everywhere: on a ramp's half-block slab a block and a slab on it, so
                  // its top steps by half blocks with the deck (it jumped a whole block at every slab: 1g.21).)
                  int railTop = deckTop + 1;
                  if (packhorse) {
                     this.blocks.add(new ChunkWork.Block(x, deckTop + 1, z, Material.BRIDGE, Material.Shape.SLAB, 0));
                  } else if (!timber && slab) {
                     this.blocks.removeIf(bl -> bl.x() == x && bl.z() == z && bl.y() == top + 1);
                     this.blocks.add(new ChunkWork.Block(x, top + 1, z, slant ? Material.BRIDGE : Material.BRIDGE_RAIL));
                     this.blocks.add(new ChunkWork.Block(x, top + 2, z, Material.BRIDGE, Material.Shape.SLAB, 0));
                  } else {
                     this.blocks.add(new ChunkWork.Block(x, deckTop + 1, z, timber ? Material.TIMBER_RAIL : slant ? Material.BRIDGE : Material.BRIDGE_RAIL));
                  }

                  // A lantern on the parapet at each end of the deck and over its middle (L-7): on a short post on stone.
                  if (!packhorse && deckA >= 0 && d <= bridge.half() + 0.5 && (index == deckA || index == deckB || index == deckMid) && Math.abs(d - bridge.half()) < 0.75) {
                     if (timber) {
                        this.blocks.add(new ChunkWork.Block(x, railTop + 1, z, Material.LANTERN));
                     } else {
                        this.blocks.add(new ChunkWork.Block(x, railTop + 1, z, Material.LAMP_POST));
                        this.blocks.add(new ChunkWork.Block(x, railTop + 2, z, Material.LANTERN));
                     }
                  }
               }
            }
         }
      }

      // A great bridge's buildings (BR-6, BR-7, BR-8), once every bridge's deck is laid: a deck laid after them (another
      // bridge's, or its own half-block slab where its road rises) took the place of a house's front wall and door, two
      // houses on city 5's great bridge with no door (GreatBridgeTest, 2026-11-10).
      for (StreetLayout.Bridge bridge : this.b.streets.bridges) {
         if (!this.near(bridge.line(), bridge.half() + StreetLayout.CHAPEL_DEEP + 4.0)) {
            continue;
         }

         if (bridge.towerAt() >= 0) {
            this.bridgeTower(bridge);
         }

         if (bridge.chapelAt() >= 0) {
            this.bridgeChapel(bridge);
         }

         for (int h = 0; h < bridge.houses().size(); h++) {
            this.bridgeHouse(bridge, bridge.houses().get(h), h);
         }
      }
   }

   /** A bridge's gate tower rises this many blocks over its deck. */
   static final int BRIDGE_TOWER = 10;

   /**
    * A great bridge's gate tower at its town end (BR-6; Charles Bridge, Monnow Bridge): square, over the deck and
    * TOWER_OUT past its edges, of the bridge's weathered stone, BRIDGE_TOWER high with battlements; the road through it
    * under a vaulted passage four high with a lantern, arrow slits in its outer faces.
    */
   private void bridgeTower(StreetLayout.Bridge bridge) {
      int[] ax = bridge.axis();
      double[] c = bridge.line().get(bridge.towerAt());
      int deck = bridge.deck();
      double half = bridge.half();
      int out = (int)Math.round(half + StreetLayout.TOWER_OUT);
      for (int a = -StreetLayout.TOWER_HALF; a <= StreetLayout.TOWER_HALF; a++) {
         for (int bb = -out; bb <= out; bb++) {
            int x = (int)Math.floor(c[0] + ax[0] * a - ax[1] * bb);
            int z = (int)Math.floor(c[1] + ax[1] * a + ax[0] * bb);
            if (this.index(x, z) < 0) {
               continue;
            }

            boolean road = Math.abs(bb) <= half - 0.5;
            boolean ring = Math.abs(a) == StreetLayout.TOWER_HALF || Math.abs(bb) == out;
            this.blocks.removeIf(bl -> bl.x() == x && bl.z() == z && bl.y() > deck && bl.y() <= deck + BRIDGE_TOWER + 3);
            for (int k = deck + 1; k <= deck + BRIDGE_TOWER; k++) {
               boolean passage = road && k <= deck + 4;
               boolean room = road && !ring && k > deck + 5 && k < deck + BRIDGE_TOWER;
               boolean slit = Math.abs(bb) == out && a == 0 && (k == deck + 3 || k == deck + 7);
               if (!passage && !room && !slit) {
                  this.blocks.add(new ChunkWork.Block(x, k, z, Material.BRIDGE));
               }
            }

            if (road && a == 0 && bb == 0) {
               this.blocks.add(new ChunkWork.Block(x, deck + 4, z, Material.LANTERN_HANGING));
            }

            if (ring && Math.floorMod(a + bb, 2) == 0) {
               this.blocks.add(new ChunkWork.Block(x, deck + BRIDGE_TOWER + 1, z, Material.BRIDGE));
            }
         }
      }
   }

   /**
    * A great bridge's chapel on a pier over the water (BR-8; the chapels of Old London Bridge and Wakefield Bridge): a
    * small stone chapel CHAPEL_DEEP out from the deck, its door on the road, windows in its sides and its end, a slate
    * roof pitched along the bridge, a bell on its far gable, an altar with a candle and a lantern within.
    */
   private void bridgeChapel(StreetLayout.Bridge bridge) {
      int[] ax = bridge.axis();
      double[] c = bridge.line().get(bridge.chapelAt());
      int deck = bridge.deck();
      int s = bridge.chapelSide();
      int from = (int)Math.round(bridge.half()) + 1;
      int to = (int)Math.round(bridge.half() + StreetLayout.CHAPEL_DEEP);
      int ch = StreetLayout.CHAPEL_HALF;
      for (int a = -ch; a <= ch; a++) {
         for (int bb = from; bb <= to; bb++) {
            int x = (int)Math.floor(c[0] + ax[0] * a - ax[1] * bb * s);
            int z = (int)Math.floor(c[1] + ax[1] * a + ax[0] * bb * s);
            if (this.index(x, z) < 0) {
               continue;
            }

            this.blocks.removeIf(bl -> bl.x() == x && bl.z() == z && bl.y() > deck && bl.y() <= deck + 9);
            boolean wall = Math.abs(a) == ch || bb == from || bb == to;
            int aa = Math.abs(a);
            // The roof: stairs up from the side walls to the ridge over the middle, along the chapel's depth.
            int toward = facing(-ax[0] * Integer.signum(a), -ax[1] * Integer.signum(a));
            if (aa == ch) {
               this.blocks.add(new ChunkWork.Block(x, deck + 5, z, Material.ROOF_DARK, Material.Shape.STAIRS, toward));
            } else if (aa == 1) {
               this.blocks.add(new ChunkWork.Block(x, deck + 6, z, Material.ROOF_DARK, Material.Shape.STAIRS, toward));
            } else {
               this.blocks.add(new ChunkWork.Block(x, deck + 7, z, Material.ROOF_DARK, Material.Shape.SLAB, 0));
            }

            if (wall) {
               for (int k = deck + 1; k <= deck + 4; k++) {
                  boolean door = bb == from && a == 0 && k <= deck + 2;
                  boolean window = k >= deck + 2 && k <= deck + 3 && (bb == to && aa == 1 || aa == ch && bb > from + 1 && bb < to - 1 && bb % 2 == 0);
                  if (door) {
                     this.blocks.add(new ChunkWork.Block(x, k, z, k == deck + 1 ? Material.DOOR_LOWER : Material.DOOR_UPPER, Material.Shape.FULL,
                        facing(ax[1] * s, -ax[0] * s)));
                  } else {
                     this.blocks.add(new ChunkWork.Block(x, k, z, window ? Material.WINDOW : Material.HOUSE_WALL_RICH));
                  }
               }

               // The gables, and the bell-cote on the far one.
               if ((bb == from || bb == to) && aa < ch) {
                  for (int k = deck + 5; k <= deck + (aa == 0 ? 6 : 5); k++) {
                     this.blocks.add(new ChunkWork.Block(x, k, z, Material.HOUSE_WALL_RICH));
                  }
               }

               if (bb == to && a == 0) {
                  this.blocks.add(new ChunkWork.Block(x, deck + 8, z, Material.BELL));
               }
            } else if (bb == to - 1 && a == 0) {
               this.blocks.add(new ChunkWork.Block(x, deck + 1, z, Material.HOUSE_WALL_RICH, Material.Shape.SLAB, 0));
               this.blocks.add(new ChunkWork.Block(x, deck + 2, z, Material.CANDLE));
            } else if (bb == (from + to) / 2 && a == 0) {
               this.blocks.add(new ChunkWork.Block(x, deck + 4, z, Material.LANTERN_HANGING));
            }
         }
      }
   }

   /**
    * A house or shop on a great bridge (BR-7; Old London Bridge, Ponte Vecchio): our own house (Houses) on its footprint by
    * the deck, two storeys, its door and shop front on the road, standing on the bridge's widened masonry.
    */
   private void bridgeHouse(StreetLayout.Bridge bridge, List<double[]> fp, int n) {
      double[] box = Shapes.box(fp);
      if (box[2] + 2 < this.x0 || box[0] - 2 > this.x0 + 15 || box[3] + 2 < this.z0 || box[1] - 2 > this.z0 + 15) {
         return;
      }

      int deck = bridge.deck();
      List<double[]> front = List.of(fp.get(0), fp.get(1));
      CityPlan.Plot plot = new CityPlan.Plot(n % 2 == 0 ? "shop" : "house", null, null, 2, "craftsmen", fp, front, "street", fp, List.of());
      Houses.Around around = new Houses.Around() {
         private boolean road(int x, int z) {
            // (The whole deck, its edge row too: no parapet where the houses stand.)
            return !Shapes.inside(fp, x + 0.5, z + 0.5) && Shapes.polyline(x + 0.5, z + 0.5, bridge.line()) <= bridge.half() + 0.5;
         }

         @Override
         public int height(int x, int z) {
            return Shapes.inside(fp, x + 0.5, z + 0.5) || this.road(x, z) ? deck : BLOCKED;
         }

         @Override
         public boolean street(int x, int z) {
            return this.road(x, z);
         }

         @Override
         public Material paving(int x, int z) {
            return Material.BRIDGE;
         }

         @Override
         public String tier() {
            return ChunkLayout.this.plan.tier();
         }

         @Override
         public boolean walled() {
            return !ChunkLayout.this.b.walls.pieces.isEmpty();
         }

         @Override
         public boolean ringed(CityPlan.Plot plot) {
            return Houses.ringed(ChunkLayout.this.plan, plot);
         }

         @Override
         public boolean hot() {
            return ChunkLayout.this.b.style.climate() == Style.Climate.HOT;
         }

         @Override
         public boolean cold() {
            return ChunkLayout.this.b.style.climate() == Style.Climate.COLD;
         }
      };
      Houses.blocks(plot, deck, false, around, this.x0, this.z0, this.blocks, this.boards, this.things);
   }

   private static int nearestIndex(List<double[]> line, double x, double z) {
      int best = 0;
      double bestD = Double.MAX_VALUE;
      for (int i = 0; i < line.size(); i++) {
         double d = Fast.hypot(line.get(i)[0] - x, line.get(i)[1] - z);
         if (d < bestD) {
            bestD = d;
            best = i;
         }
      }

      return best;
   }
}
