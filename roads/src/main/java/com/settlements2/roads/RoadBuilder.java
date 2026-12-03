/*
 * Settlements 2.0: Roads - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.roads;

import com.settlements2.core.road.BridgeChunk;
import com.settlements2.core.road.RoadChunk;
import com.settlements2.core.road.RoadClass;
import com.settlements2.core.road.RoadEdges;
import com.settlements2.core.road.RoadFurniture;
import com.settlements2.core.road.RoadHubs;
import com.settlements2.core.road.RoadLife;
import com.settlements2.core.road.RoadPosts;
import com.settlements2.core.road.Waystations;
import com.settlements2.core.road.RoadLine;
import com.settlements2.core.road.RoadSigns;
import com.settlements2.core.world.BuildPlan;
import com.settlements2.core.world.ChunkWork;
import com.settlements2.core.world.GroundPlan;
import com.settlements2.core.world.Material;
import com.settlements2.core.world.RealGround;
import com.settlements2.core.world.Style;
import com.settlements2.world.ChunkBuilder;
import com.settlements2.world.Decoration;
import com.settlements2.world.Palette;
import com.settlements2.world.PlanService;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;

/**
 * Roads step 5 (docs/ROADS.md §11.14): the roads built into each chunk as it is decorated, after its settlements
 * (Settlements 2's Decoration layer): RoadChunk's columns laid with vanilla blocks, the chunk's own columns only; the
 * world's trees kept off the roads (and plants, lakes and rocks off the paving and verges).
 */
final class RoadBuilder implements Decoration.Layer {
   /** Block updates sent to clients, no neighbour updates (worldgen, as Settlements 2's ChunkBuilder). */
   private static final int FLAGS = 2 | 16;
   /** Chunks with roads built and columns laid (the smoke run logs them). */
   static final AtomicInteger CHUNKS = new AtomicInteger();
   static final AtomicLong COLUMNS = new AtomicLong();
   static final AtomicLong NANOS = new AtomicLong();
   static final AtomicLong BRIDGE_BLOCKS = new AtomicLong();
   static final AtomicInteger SIGNS = new AtomicInteger();
   /** BEWARE signs whose place is in a chunk made (built or not: owned land, a block in the way). */
   static final AtomicInteger SIGNS_HERE = new AtomicInteger();
   /** The BEWARE signs of the roads now kept (worked out once for them all), and those roads. */
   private static volatile List<RoadSigns.Sign> signs = List.of();
   private static volatile List<RoadLine> signed;
   /** The lamps and milestones of the roads now kept (step 7, worked out once for them all), and those roads. */
   private static volatile List<RoadFurniture.Piece> furniture = List.of();
   private static volatile List<RoadLine> furnished;
   /** The inns' and camps' lamps (1h.40, RoadFurniture.roadside), and the roads and the inns and camps they are of. */
   private static volatile List<RoadFurniture.Piece> roadsideLamps = List.of();
   private static volatile List<RoadLine> roadsideLines;
   private static volatile Roadside.All roadsideOf;
   /**
    * 1h.40's lamps for the smoke log, by kind (bridge, town, gate, inn, camp): [2 k] those standing in the chunks made
    * (a town's or a gate's: its chosen place), [2 k + 1] those built (the rest on a town, water or an embankment, or
    * their blocks taken).
    */
   static final java.util.concurrent.atomic.AtomicIntegerArray LIT = new java.util.concurrent.atomic.AtomicIntegerArray(10);
   /** Lamps and milestones built (the smoke run logs them). */
   static final AtomicInteger LAMPS = new AtomicInteger();
   static final AtomicInteger MILESTONES = new AtomicInteger();
   static final AtomicInteger SIGNPOSTS = new AtomicInteger();
   static final AtomicInteger WELCOMES = new AtomicInteger();
   /**
    * For the smoke log, signposts and welcome boards in the chunks made and why some were not built: signposts here,
    * boards here, a board's road end not on a town, its posts on a town, its ground, its blocks taken; a signpost on a
    * town, water or an embankment, its blocks taken.
    */
   static final java.util.concurrent.atomic.AtomicIntegerArray WHY = new java.util.concurrent.atomic.AtomicIntegerArray(8);
   /** 1h.15's hubs of the roads now kept (worked out once for them all), those roads, and whether each fits (decided once). */
   private static volatile List<RoadHubs.Hub> hubs = List.of();
   private static volatile List<RoadLine> hubbed;
   private static final Map<RoadHubs.Hub, Boolean> FITS = new java.util.concurrent.ConcurrentHashMap<>();
   /** Hubs' parts built into chunks (for the smoke log). */
   static final AtomicInteger HUB_PARTS = new AtomicInteger();
   /** A hub's plaza is cleared this high over its paving (the pavilion is nine high). */
   static final int HUB_CLEAR = 10;
   private static final Map<RoadChunk.Top, Block> BLOCKS = new EnumMap<>(RoadChunk.Top.class);
   private static final Map<RoadChunk.Top, Block> SLABS = new EnumMap<>(RoadChunk.Top.class);

   static {
      BLOCKS.put(RoadChunk.Top.STONE_BRICKS, Blocks.STONE_BRICKS);
      BLOCKS.put(RoadChunk.Top.MOSSY_STONE_BRICKS, Blocks.MOSSY_STONE_BRICKS);
      BLOCKS.put(RoadChunk.Top.CRACKED_STONE_BRICKS, Blocks.CRACKED_STONE_BRICKS);
      BLOCKS.put(RoadChunk.Top.COBBLESTONE, Blocks.COBBLESTONE);
      BLOCKS.put(RoadChunk.Top.MOSSY_COBBLESTONE, Blocks.MOSSY_COBBLESTONE);
      BLOCKS.put(RoadChunk.Top.ANDESITE, Blocks.ANDESITE);
      BLOCKS.put(RoadChunk.Top.GRAVEL, Blocks.GRAVEL);
      BLOCKS.put(RoadChunk.Top.COARSE_DIRT, Blocks.COARSE_DIRT);
      BLOCKS.put(RoadChunk.Top.DIRT_PATH, Blocks.DIRT_PATH);
      BLOCKS.put(RoadChunk.Top.PACKED_MUD, Blocks.PACKED_MUD);
      BLOCKS.put(RoadChunk.Top.SANDSTONE, Blocks.SANDSTONE);
      BLOCKS.put(RoadChunk.Top.SMOOTH_SANDSTONE, Blocks.SMOOTH_SANDSTONE);
      BLOCKS.put(RoadChunk.Top.CUT_SANDSTONE, Blocks.CUT_SANDSTONE);
      BLOCKS.put(RoadChunk.Top.BIRCH_PLANKS, Blocks.BIRCH_PLANKS);
      BLOCKS.put(RoadChunk.Top.GRASS_BLOCK, Blocks.GRASS_BLOCK);
      SLABS.put(RoadChunk.Top.STONE_BRICKS, Blocks.STONE_BRICK_SLAB);
      SLABS.put(RoadChunk.Top.MOSSY_STONE_BRICKS, Blocks.MOSSY_STONE_BRICK_SLAB);
      SLABS.put(RoadChunk.Top.COBBLESTONE, Blocks.COBBLESTONE_SLAB);
      SLABS.put(RoadChunk.Top.MOSSY_COBBLESTONE, Blocks.MOSSY_COBBLESTONE_SLAB);
      SLABS.put(RoadChunk.Top.ANDESITE, Blocks.ANDESITE_SLAB);
      SLABS.put(RoadChunk.Top.SANDSTONE, Blocks.SANDSTONE_SLAB);
      SLABS.put(RoadChunk.Top.SMOOTH_SANDSTONE, Blocks.SMOOTH_SANDSTONE_SLAB);
      SLABS.put(RoadChunk.Top.CUT_SANDSTONE, Blocks.CUT_SANDSTONE_SLAB);
      SLABS.put(RoadChunk.Top.BIRCH_PLANKS, Blocks.BIRCH_SLAB);
   }

   @Override
   public Decoration.Keeper build(WorldGenLevel level, ChunkAccess chunk, List<BuildPlan> plans) {
      List<RoadLine> lines = RoadService.lines();
      if (lines.isEmpty() || !RoadsConfig.ENABLED.get()) {
         return null;
      }

      int cx = chunk.getPos().x;
      int cz = chunk.getPos().z;
      double x0 = cx * 16.0;
      double z0 = cz * 16.0;
      List<RoadLine> near = RoadChunk.near(lines, x0, z0, x0 + 15.0, z0 + 15.0);
      // (Step 9: the travellers' camps beside the trade roads, whose chunks may have no road in them.)
      List<Waystations.Camp> camps = new java.util.ArrayList<>(0);
      for (Waystations.Camp c : Roadside.camps()) {
         if (c.touches(cx, cz)) {
            camps.add(c);
         }
      }

      // (1h.15: the road hubs whose plazas reach this chunk, a block round them.)
      List<RoadHubs.Hub> hubsHere = new java.util.ArrayList<>(0);
      for (RoadHubs.Hub h : hubs(lines)) {
         int[] b = h.plaza();
         if (b[0] - 1 <= x0 + 15.0 && b[2] + 1 >= x0 && b[1] - 1 <= z0 + 15.0 && b[3] + 1 >= z0) {
            hubsHere.add(h);
         }
      }

      if (near.isEmpty() && camps.isEmpty() && hubsHere.isEmpty()) {
         return null;
      }

      long t0 = System.nanoTime();
      RealGround real = ChunkBuilder.real(level);
      RoadChunk.Land land = new RoadChunk.Land() {
         @Override
         public int ground(int x, int z) {
            return real.ground(x, z);
         }

         @Override
         public boolean water(int x, int z) {
            return real.water(x, z);
         }
      };
      com.settlements2.core.terrain.TerrainSource planned = planned(x0, z0);
      // (The settlements round the chunk too: the road's band and apron read their ground past the chunk's edge, and every
      // chunk must read the same there, 1h.32.)
      List<BuildPlan> around = around(level, cx, cz, plans);
      RoadChunk.Owner owner = (x, z) -> owned(around, x, z);
      RoadChunk.Town town = (x, z) -> town(around, x, z);
      RoadChunk.Climates climates = (x, z) -> climate(level, x, z);
      // (The settlements' ground anywhere: a road's line is walked from its end to where it leaves a settlement's ground,
      // the worn funnel's seam, which may lie past the chunks round this one; every chunk reads the same there.)
      Map<Long, List<BuildPlan>> plansAt = new java.util.HashMap<>();
      RoadChunk.Owner anywhere = (x, z) -> owned(plansAt.computeIfAbsent((long)(x >> 4) << 32 | (z >> 4) & 0xFFFFFFFFL,
         k -> PlanService.forChunk(level.getLevel(), x >> 4, z >> 4)), x, z);
      // (The settlements' own ways round the chunk: a worn fan where one meets a road from the side, 1h.32.)
      List<List<double[]>> ways = new java.util.ArrayList<>();
      for (BuildPlan b : around) {
         ways.addAll(b.plan.streets());
         ways.addAll(b.plan.lanes());
         ways.addAll(b.plan.roads());
      }

      hubsHere.removeIf(h -> !fits(h, anywhere));
      List<RoadChunk.Column> columns = RoadChunk.chunk(near, cx, cz, land, owner, town, anywhere, ways, climates, planned);
      BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
      for (RoadChunk.Column c : columns) {
         this.lay(level, c, real.ground(c.x(), c.z()), pos);
      }

      // (Step 6c: the bridges, after the paving, as Settlements 2 builds its towns' stone bridges, in its palette.)
      // (Over a settlement's water too, its streets and lots only left to it: LIST-39 1k.20, BridgeChunk.leftToTown.)
      RoadChunk.Owner overWater = (x, z) -> {
         for (BuildPlan plan : around) {
            GroundPlan g = plan.ground;
            if (g.covers(x + 0.5, z + 0.5) && BridgeChunk.leftToTown(g.kind(x + 0.5, z + 0.5))) {
               return true;
            }
         }

         return false;
      };
      List<BridgeChunk.Laid> bridges = BridgeChunk.chunk(near, cx, cz, land, overWater, climates);
      for (BridgeChunk.Laid laid : bridges) {
         Palette palette = Palette.of(new Style(laid.climate(), 0));
         for (ChunkWork.Block b : laid.blocks()) {
            pos.set(b.x(), b.y(), b.z());
            if (b.material() == Material.AIR) {
               if (!level.getBlockState(pos).isAir()) {
                  level.setBlock(pos, Blocks.AIR.defaultBlockState(), FLAGS);
               }
            } else {
               // (LIST-41 1o.5, the user: "the stone fence on bridges are not connecting to nearby": the parapet's walls join
               // their neighbours once the chunk is finished, as every other wall and fence does.)
               BlockState rail = palette.block(b.material(), b.shape(), b.facing(), b.x(), b.y(), b.z());
               level.setBlock(pos, rail, FLAGS);
               join(level, rail, pos);
            }
         }

         BRIDGE_BLOCKS.addAndGet(laid.blocks().size());
      }

      // (Step 8: the BEWARE signs on the pillagers' tracks, R12.)
      for (RoadSigns.Sign s : RoadSigns.in(signs(lines), cx, cz)) {
         SIGNS_HERE.incrementAndGet();
         if (!owner.owns(s.x(), s.z())) {
            sign(level, real.ground(s.x(), s.z()), s, climates.at(s.x(), s.z()));
         }
      }

      // (1h.15: the hubs' plazas over the roads' paving, their pavilions on them; before their signposts and lamps.)
      Map<Long, Integer> roadTops = new java.util.HashMap<>();
      if (!hubsHere.isEmpty()) {
         for (RoadChunk.Column c : columns) {
            roadTops.put(BlockPos.asLong(c.x(), 0, c.z()), c.y());
         }
      }

      for (RoadHubs.Hub h : hubsHere) {
         this.hub(level, h, cx, cz, real, climates, pos, roadTops);
      }

      // (Step 7: the royal roads' lamps, the towns' T-20, and the milestones, R5; no names or text yet. 1h.40: the lamps by
      // bridges, towns, gates, inns and camps too.)
      List<RoadFurniture.Piece> here = new java.util.ArrayList<>(RoadFurniture.in(furniture(lines), cx, cz));
      here.addAll(RoadFurniture.in(roadside(lines), cx, cz));
      Roadside.All camped = Roadside.all();
      for (RoadFurniture.Piece p : here) {
         int lit = p.kind().ordinal() - RoadFurniture.Kind.BRIDGE_LAMP.ordinal();
         // (No road lamp on a travellers' camp or right before it: the 39th list's 1k.32.)
         if (camped != null && RoadFurniture.beforeCamp(p, camped.camps())) {
            continue;
         }

         if (p.kind() == RoadFurniture.Kind.TOWN_LAMP || p.kind() == RoadFurniture.Kind.GATE_LAMP) {
            // (Of the places offered for it, the first off the towns' ground; a town's lamp only where its board's road
            // end is on a town, as the board.)
            if (!RoadFurniture.chosen(furniture(lines), p, q -> !owner.owns(q.x(), q.z()))
               || p.kind() == RoadFurniture.Kind.TOWN_LAMP && !endOnTown(p, owner)) {
               continue;
            }
         }

         if (lit >= 0) {
            LIT.incrementAndGet(2 * lit);
         }

         if (p.kind() == RoadFurniture.Kind.WELCOME) {
            WHY.incrementAndGet(1);
            // (Of the places offered for this road end's board, the first whose posts are off the towns' ground.)
            if (RoadFurniture.chosen(furniture(lines), p, q -> !onTown(q, owner))) {
               this.welcome(level, p, real, owner, pos, climates.at(p.x(), p.z()));
            }

            continue;
         }

         WHY.addAndGet(0, p.kind() == RoadFurniture.Kind.SIGNPOST ? 1 : 0);
         // (On a hub's plaza: its paving, laid above; a hub that does not fit has none of its own.)
         RoadHubs.Hub plaza = RoadHubs.at(hubs(lines), p.x(), p.z(), 0.0);
         if (plaza != null && !hubsHere.contains(plaza)) {
            continue;
         }

         int ground = plaza != null ? plaza.y() : real.ground(p.x(), p.z());
         int floor = RoadFurniture.floor(p, ground);
         if (floor < 0 || owner.owns(p.x(), p.z()) || plaza == null && real.water(p.x(), p.z())) {
            WHY.addAndGet(6, p.kind() == RoadFurniture.Kind.SIGNPOST ? 1 : 0);
            continue;
         }

         Style.Climate climate = climates.at(p.x(), p.z());
         if (p.kind().lamp()) {
            if (this.lamp(level, p, ground, floor, climate, classAt(near, p.toX(), p.toZ()), pos) && lit >= 0) {
               LIT.incrementAndGet(2 * lit + 1);
            }
         } else if (p.kind() == RoadFurniture.Kind.MILESTONE) {
            this.milestone(level, p, ground, floor, pos, climate, classAt(near, p.toX(), p.toZ()));
         } else {
            this.signpost(level, p, ground, floor, pos, climate, classAt(near, p.toX(), p.toZ()));
         }
      }

      // (1j.6: now and then a bench, a small campfire, a shrine, a well, a cart or a picnic past a road's verge.)
      for (RoadLife.Spot s : RoadLife.in(life(lines), cx, cz)) {
         this.spot(level, s, real, owner, camps, climates.at(s.x(), s.z()), pos);
      }

      // (1h.17/20/21/22: hedges and fences along the roads' sides by class, on the land or the banks laid above.)
      Map<Long, Integer> tops = new java.util.HashMap<>();
      for (RoadChunk.Column c : columns) {
         if (!c.slab()) {
            tops.put(BlockPos.asLong(c.x(), 0, c.z()), c.y());
         }
      }

      for (RoadEdges.Edge e : RoadEdges.in(near, cx, cz)) {
         EDGES.incrementAndGet(2 * e.kind().ordinal());
         if (RoadHubs.at(hubsHere, e.x(), e.z(), 1.0) == null && this.edge(level, e, tops, real, owner, camps, pos, climates.at(e.x(), e.z()))) {
            EDGES.incrementAndGet(2 * e.kind().ordinal() + 1);
         }
      }

      for (Waystations.Camp c : camps) {
         this.camp(level, c, cx, cz, real, owner, pos);
      }

      if (!columns.isEmpty() || !bridges.isEmpty()) {
         CHUNKS.incrementAndGet();
         COLUMNS.addAndGet(columns.size());
      }

      NANOS.addAndGet(System.nanoTime() - t0);
      return (x, z, tree) -> RoadChunk.keeps(near, x, z, tree) || inCamp(camps, x, z, tree) || RoadHubs.at(hubsHere, x, z, tree ? CAMP_TREES : 0.0) != null;
   }

   /** The hubs of these roads, worked out again only when the roads are new (and whether each fits, decided anew). */
   static List<RoadHubs.Hub> hubs(List<RoadLine> lines) {
      if (hubbed != lines) {
         synchronized (RoadBuilder.class) {
            if (hubbed != lines) {
               FITS.clear();
               hubs = RoadHubs.of(lines);
               hubbed = lines;
            }
         }
      }

      return hubs;
   }

   /** Whether a hub has been found not to fit (not built; /s2 roads leaves it out, 1h.18). */
   static boolean unfit(RoadHubs.Hub h) {
      return Boolean.FALSE.equals(FITS.get(h));
   }

   /** How many hubs have been decided so far, fitting or not (for the smoke log). */
   static int reached() {
      return FITS.size();
   }

   /** How many hubs have been found to fit so far (for the smoke log). */
   static int fitting() {
      return (int)FITS.values().stream().filter(b -> b).count();
   }

   /**
    * Whether a hub is built: none of its plaza (and a block round it) on a settlement's ground, no travellers' camp or
    * roadside inn on it. Decided once for the whole plaza, from the settlements' plans and the inns and camps, so every
    * chunk it reaches builds its part or none does.
    */
   private static boolean fits(RoadHubs.Hub h, RoadChunk.Owner anywhere) {
      return FITS.computeIfAbsent(h, k -> {
         int[] b = k.plaza();
         for (int x = b[0] - 1; x <= b[2] + 1; x++) {
            for (int z = b[1] - 1; z <= b[3] + 1; z++) {
               if (anywhere.owns(x, z)) {
                  return false;
               }
            }
         }

         for (Waystations.Camp c : Roadside.camps()) {
            int[] cb = c.box();
            if (cb[0] <= b[2] + 2 && cb[2] >= b[0] - 2 && cb[1] <= b[3] + 2 && cb[3] >= b[1] - 2) {
               return false;
            }
         }

         Roadside.All all = Roadside.all();
         if (all != null) {
            for (Roadside.Inn inn : all.inns()) {
               double[] ib = inn.box();
               if (ib[0] <= b[2] + 2 && ib[2] >= b[0] - 2 && ib[1] <= b[3] + 2 && ib[3] >= b[1] - 2) {
                  return false;
               }
            }

            for (Roadside.Light light : all.lights()) {
               double[] ib = light.box();
               if (ib[0] <= b[2] + 2 && ib[2] >= b[0] - 2 && ib[1] <= b[3] + 2 && ib[3] >= b[1] - 2) {
                  return false;
               }
            }

            for (Roadside.Dock dock : all.docks()) {
               double[] ib = dock.box();
               if (ib[0] <= b[2] + 2 && ib[2] >= b[0] - 2 && ib[1] <= b[3] + 2 && ib[3] >= b[1] - 2) {
                  return false;
               }
            }
         }

         return true;
      });
   }

   /**
    * A hub's part in this chunk (1h.15; the user's picks of 2026-11-12): its plaza laid level at the road's height, paved
    * as the road met (filled with the land's soil under it, cut down where higher, cleared above), then TongDaWay's
    * pavilion in the climate's palette (hub_normal, hub_cold, hub_hot) on it, its well under the roof. (1m.25, the user:
    * "remove the extra blocks around the hub structure, or place them on the same y level as roads": the plaza's edge,
    * more than a block out from the pavilion, left to the road's own paving where the road lies at another height.)
    */
   private void hub(WorldGenLevel level, RoadHubs.Hub h, int cx, int cz, RealGround real, RoadChunk.Climates climates, BlockPos.MutableBlockPos pos,
      Map<Long, Integer> roadTops) {
      int[] b = h.plaza();
      int y = h.y();
      Style.Climate climate = climates.at((int)Math.floor(h.midX()), (int)Math.floor(h.midZ()));
      for (int x = Math.max(b[0], cx * 16); x <= Math.min(b[2], cx * 16 + 15); x++) {
         for (int z = Math.max(b[1], cz * 16); z <= Math.min(b[3], cz * 16 + 15); z++) {
            boolean edge = x < h.x() - 1 || x > h.x() + RoadHubs.SIZE || z < h.z() - 1 || z > h.z() + RoadHubs.SIZE;
            Integer road = roadTops.get(BlockPos.asLong(x, 0, z));
            if (edge && road != null && road != y) {
               continue;
            }

            int ground = real.ground(x, z);
            BlockState was = level.getBlockState(pos.set(x, ground, z));
            BlockState soil = real.water(x, z) || !was.getFluidState().isEmpty() ? Blocks.DIRT.defaultBlockState() : soil(was);
            for (int fy = Math.min(ground + 1, y); fy < y; fy++) {
               level.setBlock(pos.set(x, fy, z), soil, FLAGS);
            }

            level.setBlock(pos.set(x, y, z), BLOCKS.get(RoadHubs.paving(h, climate, x, z)).defaultBlockState(), FLAGS);
            for (int fy = y + 1; fy <= Math.max(ground, y) + HUB_CLEAR; fy++) {
               if (!level.getBlockState(pos.set(x, fy, z)).isAir()) {
                  level.setBlock(pos, Blocks.AIR.defaultBlockState(), FLAGS);
               }
            }
         }
      }

      String name = climate == Style.Climate.COLD ? "cold" : climate == Style.Climate.HOT ? "hot" : "normal";
      var found = level.getLevel().getStructureManager().get(net.minecraft.resources.ResourceLocation.parse("settlements2_roads:hub_" + name));
      if (found.isEmpty()) {
         return;
      }

      var box = new net.minecraft.world.level.levelgen.structure.BoundingBox(cx * 16, level.getMinBuildHeight(), cz * 16, cx * 16 + 15,
         level.getMaxBuildHeight(), cz * 16 + 15);
      var settings = new net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings()
         .setBoundingBox(box)
         .setIgnoreEntities(true)
         .setKnownShape(true);
      BlockPos at = new BlockPos(h.x(), y, h.z());
      found.get().placeInWorld(level, at, at, settings, net.minecraft.util.RandomSource.create(h.x() * 341873128712L ^ h.z() * 132897987541L), 2);
      HUB_PARTS.incrementAndGet();
   }

   /** Travellers' camps built into chunks (for the log). */
   static final AtomicInteger CAMPS = new AtomicInteger();
   /** A camp's ground is cleared this high over its base (its tents are seven high), and trees kept this far off it. */
   static final int CAMP_CLEAR = 9;
   static final double CAMP_TREES = 3.0;

   /** Whether a feature at x, z is kept off a camp: a tree within CAMP_TREES of it, anything else on it. */
   private static boolean inCamp(List<Waystations.Camp> camps, double x, double z, boolean tree) {
      double m = tree ? CAMP_TREES : 0.0;
      for (Waystations.Camp c : camps) {
         int[] b = c.box();
         if (x >= b[0] - m && x < b[2] + 1 + m && z >= b[1] - m && z < b[3] + 1 + m) {
            return true;
         }
      }

      return false;
   }

   /**
    * A travellers' camp's part in this chunk (Roads step 9; the user's picks of 2026-11-11): its ground laid level at its
    * base (filled with the soil under it, cut down where higher, cleared above), then its tents, fire and stores
    * (Camps.travellers) in the palette of its climate; its barrels with food, its chests with a traveller's stores. Not on
    * a town's ground (a column there is left as it is). A pond the planned land did not know of (the 4096 run's camp at
    * 474, 1591 had one in its back corner) is filled to the camp's ground with the land of its dry part.
    */
   private void camp(WorldGenLevel level, Waystations.Camp c, int cx, int cz, RealGround real, RoadChunk.Owner owner, BlockPos.MutableBlockPos pos) {
      int[] b = c.box();
      int base = c.base();
      boolean any = false;
      // (The land of a dry column, for the ponds' fill; the camp's base where every column here is wet.)
      BlockState dry = null;
      for (int x = Math.max(b[0], cx * 16); x <= Math.min(b[2], cx * 16 + 15) && dry == null; x++) {
         for (int z = Math.max(b[1], cz * 16); z <= Math.min(b[3], cz * 16 + 15) && dry == null; z++) {
            if (!owner.owns(x, z) && !real.water(x, z)) {
               dry = level.getBlockState(pos.set(x, real.ground(x, z), z));
            }
         }
      }

      for (int x = Math.max(b[0], cx * 16); x <= Math.min(b[2], cx * 16 + 15); x++) {
         for (int z = Math.max(b[1], cz * 16); z <= Math.min(b[3], cz * 16 + 15); z++) {
            if (owner.owns(x, z)) {
               continue;
            }

            any = true;
            int ground = real.ground(x, z);
            BlockState was = real.water(x, z) && dry != null ? dry : level.getBlockState(pos.set(x, ground, z));
            BlockState soil = soil(was);
            for (int y = ground + 1; y < base; y++) {
               level.setBlock(pos.set(x, y, z), soil, FLAGS);
            }

            if (ground != base) {
               level.setBlock(pos.set(x, base, z), land(was), FLAGS);
            }

            for (int y = base + 1; y <= Math.max(ground, base) + CAMP_CLEAR; y++) {
               if (!level.getBlockState(pos.set(x, y, z)).isAir()) {
                  level.setBlock(pos, Blocks.AIR.defaultBlockState(), FLAGS);
               }
            }
         }
      }

      // (LIST-38 1j.22, the user: "there should be a pathgoing to the camp from the road": the lane's way out across the gap to the
      // road's verge, dirt path on the land as it lies.)
      for (int[] p : com.settlements2.core.world.Camps.approach(c.x(), c.z(), c.way(), Waystations.CAMP_GAP, cx * 16, cz * 16)) {
         if (!owner.owns(p[0], p[1]) && !real.water(p[0], p[1])) {
            pos.set(p[0], real.ground(p[0], p[1]), p[1]);
            if (level.getBlockState(pos).isSolid()) {
               level.setBlock(pos, Blocks.DIRT_PATH.defaultBlockState(), FLAGS);
            }
         }
      }

      if (!any) {
         return;
      }

      // (The camp's ground, LIST-38 1j.22, the user: "the camp gound should be made of coarse dirt an dirt path blocks, and
      // should be blender well": coarse dirt and dirt path, its edge ragged into the grass, laid before the tents.)
      for (ChunkWork.Block k : com.settlements2.core.world.Camps.ground(c.x(), c.z(), c.way(), base, cx * 16, cz * 16)) {
         if (!owner.owns(k.x(), k.z()) && !real.water(k.x(), k.z())) {
            level.setBlock(pos.set(k.x(), k.y(), k.z()), k.material() == Material.DIRT_PATH ? Blocks.DIRT_PATH.defaultBlockState()
               : Blocks.COARSE_DIRT.defaultBlockState(), FLAGS);
         }
      }

      // (The 36th list's 1h.8, the user's "the roadside structure pallete/variant should be based on the biome its in": the
      // camp's own climate, read at its middle, so a camp over two chunks of two climates is built in one; it was each
      // chunk's middle. The inns take theirs from their own place too, PlanService.style, and the hubs from their middle.)
      Palette palette = Palette.of(new Style(climate(level, c.x(), c.z()), 0));
      for (ChunkWork.Block k : com.settlements2.core.world.Camps.travellers(c.x(), c.z(), c.way(), base, cx * 16, cz * 16)) {
         if (owner.owns(k.x(), k.z()) || real.water(k.x(), k.z())) {
            continue;
         }

         BlockState state = palette.block(k.material(), k.shape(), k.facing(), k.x(), k.y(), k.z());
         level.setBlock(pos.set(k.x(), k.y(), k.z()), state, FLAGS);
         join(level, state, pos);
         if (k.material() == Material.BARREL) {
            ChunkBuilder.food(level, pos.immutable());
         } else if (k.material() == Material.CHEST) {
            stores(level, pos.immutable());
         }
      }

      CAMPS.incrementAndGet();
   }

   /** A traveller's chest: bread, torches, leather, string and coal, now and then an emerald; by its place. */
   private static void stores(WorldGenLevel level, BlockPos pos) {
      if (level.getBlockEntity(pos) instanceof net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity chest) {
         int roll = Math.floorMod(pos.getX() * 31 + pos.getZ() * 17 + pos.getY() * 7, 60);
         chest.setItem(3, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.BREAD, 3 + roll % 6));
         chest.setItem(5, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.TORCH, 4 + roll % 9));
         chest.setItem(11, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.LEATHER, 1 + roll % 3));
         chest.setItem(13, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.STRING, 2 + roll % 4));
         chest.setItem(15, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.COAL, 2 + roll % 5));
         if (roll % 5 == 0) {
            chest.setItem(22, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.EMERALD, 1 + roll % 2));
         }
      }
   }

   /**
    * The edge points a chunk's walls are judged by lie up to this far outside it (RoadChunk.edgeStep: the verge's outer
    * edge, half a royal road and its verges out).
    */
   static final double EDGE_REACH = 8.0;

   /**
    * The land as it will be round a chunk (x0, z0 its first block): every settlement's ground shaped that may reach within
    * EDGE_REACH of it, not only the chunk's own (a ground starting past the chunk's edge changed a wall's height at the
    * border: one side walled, the other not). Every point then reads the same land whichever chunk asks, on a reopened
    * world too. Null before the land is read.
    */
   private static com.settlements2.core.terrain.TerrainSource planned(double x0, double z0) {
      com.settlements2.core.world.Atlas atlas = PlanService.atlas();
      if (PlanService.terrain() == null || atlas == null) {
         return null;
      }

      List<GroundPlan> grounds = new java.util.ArrayList<>();
      for (com.settlements2.core.world.Atlas.Site site : atlas.forBox(x0 - EDGE_REACH, z0 - EDGE_REACH, x0 + 15.0 + EDGE_REACH, z0 + 15.0 + EDGE_REACH)) {
         BuildPlan b = PlanService.plan(site);
         if (b != null) {
            grounds.add(b.ground);
         }
      }

      return new com.settlements2.core.road.FutureGround(PlanService.terrain(), grounds);
   }

   /** One column laid: its fill, its top (and slab), the air over it. */
   private void lay(WorldGenLevel level, RoadChunk.Column c, int ground, BlockPos.MutableBlockPos pos) {
      if (c.retop()) {
         this.retop(level, c, pos);
         return;
      }

      BlockState was = level.getBlockState(pos.set(c.x(), ground, c.z()));
      BlockState soil = soil(was);
      BlockState fill = c.fill() == RoadChunk.Top.LAND ? soil : BLOCKS.get(c.fill()).defaultBlockState();
      for (int y = c.from(); y < c.y(); y++) {
         level.setBlock(pos.set(c.x(), y, c.z()), fill, FLAGS);
      }

      BlockState top = c.top() == RoadChunk.Top.LAND ? land(was) : BLOCKS.get(c.top()).defaultBlockState();
      level.setBlock(pos.set(c.x(), c.y(), c.z()), top, FLAGS);
      if (c.snowFree()) {
         // (1k.11: no snow on a road's paving, as the towns' squares and streets: NoSnow, BiomeSnowMixin.)
         com.settlements2.world.NoSnow.mark(c.x(), c.z());
      }

      int above = c.y() + 1;
      if (c.slab() && SLABS.containsKey(c.top())) {
         level.setBlock(pos.set(c.x(), above, c.z()), SLABS.get(c.top()).defaultBlockState(), FLAGS);
         above++;
      }

      BlockState air = Blocks.AIR.defaultBlockState();
      for (int y = above; y <= c.clear(); y++) {
         if (!level.getBlockState(pos.set(c.x(), y, c.z())).isAir()) {
            level.setBlock(pos, air, FLAGS);
         }
      }
   }

   /** How many BEWARE signs all these roads have (for the smoke log: the run builds only the chunks round its town). */
   static int planned(List<RoadLine> lines) {
      return lines.isEmpty() ? 0 : signs(lines).size();
   }

   /** The lamps and milestones of all these roads, worked out again only when the roads are new. */
   static List<RoadFurniture.Piece> furniture(List<RoadLine> lines) {
      if (furnished != lines) {
         synchronized (RoadBuilder.class) {
            if (furnished != lines) {
               furniture = RoadFurniture.of(lines);
               furnished = lines;
            }
         }
      }

      return furniture;
   }

   /** How many lamps and milestones all these roads have (for the smoke log). */
   static int furnished(List<RoadLine> lines) {
      return lines.isEmpty() ? 0 : furniture(lines).size();
   }

   /**
    * A lamp by the size of the settlement the road serves (RoadPosts.lamp: TongDaWay's streetlights, RoadWeaver's lantern;
    * the user's picks of 2026-11-14, LIST-38 1j.6), in the climate's wood and stone: its foot built up from the ground,
    * its template on it. Not where any of its blocks is taken.
    */
   private boolean lamp(WorldGenLevel level, RoadFurniture.Piece p, int ground, int floor, Style.Climate climate, RoadClass cls, BlockPos.MutableBlockPos pos) {
      if (!this.post(level, RoadPosts.lamp(cls), climate, p.x(), p.z(), ground, floor, p.arm(), pos, null, null, List.of())) {
         return false;
      }

      LAMPS.incrementAndGet();
      return true;
   }

   /** The template pieces' blocks' places (x, y, z in the template), by template name, read once. */
   private static final Map<String, int[][]> CELLS = new java.util.concurrent.ConcurrentHashMap<>();

   private static int[][] cells(net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate template, String name) {
      return CELLS.computeIfAbsent(name, k -> {
         net.minecraft.nbt.ListTag list = template.save(new net.minecraft.nbt.CompoundTag()).getList("blocks", 10);
         int[][] out = new int[list.size()][];
         for (int i = 0; i < out.length; i++) {
            net.minecraft.nbt.ListTag at = list.getCompound(i).getList("pos", 3);
            out[i] = new int[]{at.getInt(0), at.getInt(1), at.getInt(2)};
         }

         return out;
      });
   }

   /** The block a piece's foot is built of down to the road: the town lamp's and the signpost's cobble, the others' brick. */
   private static Block foot(RoadPosts.Post post, Style.Climate climate) {
      boolean rough = post == RoadPosts.Post.LAMP_TOWN || post == RoadPosts.Post.SIGNPOST;
      return switch (climate) {
         case COLD -> rough ? Blocks.COBBLED_DEEPSLATE : Blocks.DEEPSLATE_BRICKS;
         case HOT -> rough ? Blocks.SANDSTONE : Blocks.CUT_SANDSTONE;
         default -> rough ? Blocks.COBBLESTONE : Blocks.STONE_BRICKS;
      };
   }

   /**
    * A template piece (RoadPosts) standing at x, z with the road on side `arm`, on a foot built up from the ground to
    * `floor` (a post) or on its own ground (a roadside piece, `real` and `owner` given): placed turned about its stand,
    * inside the chunk and the ones round it (as the welcome board's far post may). It takes nothing away: none of its
    * blocks may be taken or in water; a roadside piece (a bench, a well) also needs every one of its columns off the
    * towns' ground, inns' and camps', dry and within a block of the road's height. False where it is not built.
    */
   private boolean post(WorldGenLevel level, RoadPosts.Post post, Style.Climate climate, int x, int z, int ground, int floor, int arm,
      BlockPos.MutableBlockPos pos, RealGround real, RoadChunk.Owner owner, List<Waystations.Camp> camps) {
      String name = RoadPosts.name(post, climate);
      var found = level.getLevel().getStructureManager().get(net.minecraft.resources.ResourceLocation.parse("settlements2_roads:" + name));
      if (found.isEmpty()) {
         return false;
      }

      int base = post.dig ? floor : floor + 1;
      // (Every block's column; the roadside ones' ground is checked column by column.)
      Map<Long, int[]> columns = new java.util.LinkedHashMap<>();
      for (int[] c : cells(found.get(), name)) {
         int[] w = RoadPosts.at(post, x, z, arm, c[0], c[2]);
         int wx = w[0];
         int wz = w[1];
         if (!(post.dig && c[1] == 0)) {
            if (!level.getBlockState(pos.set(wx, base + c[1], wz)).canBeReplaced() || !level.getFluidState(pos).isEmpty()) {
               return false;
            }
         }

         columns.putIfAbsent(BlockPos.asLong(wx, 0, wz), new int[]{wx, wz});
      }

      if (post.roadside()) {
         for (int[] c : columns.values()) {
            int g = real.ground(c[0], c[1]);
            if (owner.owns(c[0], c[1]) || inCamp(camps, c[0], c[1], false) || real.water(c[0], c[1]) || g > floor || g < floor - 1) {
               return false;
            }
         }

         // (Filled under with the land's own soil where the ground lies a block under.)
         for (int[] c : columns.values()) {
            int g = real.ground(c[0], c[1]);
            BlockState soil = soil(level.getBlockState(pos.set(c[0], g, c[1])));
            for (int y = g + 1; y < base; y++) {
               level.setBlock(pos.set(c[0], y, c[1]), soil, FLAGS);
            }
         }
      } else {
         for (int y = ground + 1; y <= floor; y++) {
            if (!level.getBlockState(pos.set(x, y, z)).canBeReplaced() || !level.getFluidState(pos).isEmpty()) {
               return false;
            }
         }

         BlockState foot = foot(post, climate).defaultBlockState();
         for (int y = ground + 1; y <= floor; y++) {
            level.setBlock(pos.set(x, y, z), foot, FLAGS);
         }
      }

      int cx = Math.floorDiv(x, 16);
      int cz = Math.floorDiv(z, 16);
      var box = new net.minecraft.world.level.levelgen.structure.BoundingBox((cx - 1) * 16, level.getMinBuildHeight(), (cz - 1) * 16, (cx + 2) * 16 - 1,
         level.getMaxBuildHeight(), (cz + 2) * 16 - 1);
      var settings = new net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings()
         .setBoundingBox(box)
         .setIgnoreEntities(true)
         .setKnownShape(true)
         .setRotation(net.minecraft.world.level.block.Rotation.values()[RoadPosts.turns(arm)])
         .setRotationPivot(new BlockPos(post.ax, 0, post.az));
      BlockPos at = new BlockPos(x - post.ax, base, z - post.az);
      found.get().placeInWorld(level, at, at, settings, net.minecraft.util.RandomSource.create(x * 341873128712L ^ z * 132897987541L), 2);
      return true;
   }

   /** Roadside life built (the smoke log). */
   static final AtomicInteger LIFE = new AtomicInteger();
   private static volatile List<RoadLife.Spot> lifeSpots = List.of();
   private static volatile List<RoadLine> lifeLines;

   /** The roadside pieces of all these roads (1j.6, RoadLife), worked out again only when the roads are new. */
   static List<RoadLife.Spot> life(List<RoadLine> lines) {
      if (lifeLines != lines) {
         synchronized (RoadBuilder.class) {
            if (lifeLines != lines) {
               lifeSpots = com.settlements2.core.road.RoadOptions.world().milestones() ? RoadLife.of(lines, furniture(lines), hubs(lines)) : List.of();
               lifeLines = lines;
            }
         }
      }

      return lifeSpots;
   }

   /** One roadside piece (RoadLife.Spot) where its land allows. */
   private void spot(WorldGenLevel level, RoadLife.Spot s, RealGround real, RoadChunk.Owner owner, List<Waystations.Camp> camps, Style.Climate climate,
      BlockPos.MutableBlockPos pos) {
      int ground = real.ground(s.x(), s.z());
      int floor = RoadFurniture.floor(new RoadFurniture.Piece(RoadFurniture.Kind.MILESTONE, s.x(), s.z(), s.toX(), s.toZ(), s.y(), s.arm()), ground);
      if (floor < 0 || owner.owns(s.x(), s.z()) || real.water(s.x(), s.z())) {
         return;
      }

      if (this.post(level, s.post(), climate, s.x(), s.z(), ground, floor, s.arm(), pos, real, owner, camps)) {
         LIFE.incrementAndGet();
      }
   }

   /** An edge's top this many blocks over or under the road's height at most (none high on a bank or down a cutting). */
   static final int EDGE_STEP = 2;
   /** The roads' edges for the smoke log, by kind (hedge, fence, banner): [2 k] those in the chunks made, [2 k + 1] built. */
   static final java.util.concurrent.atomic.AtomicIntegerArray EDGES = new java.util.concurrent.atomic.AtomicIntegerArray(6);

   /**
    * 1h.17/20/21/22: a road's edge (RoadEdges) on its column's top, the road's bank or wall where it laid one, else the
    * land: a hedge of the climate's leaves (the fields' hedge, FIELD_HEDGE), a fence post of the climate's wood (as the
    * signposts'), or such a post with the pillagers' ominous banner on it, turned to the road. None on a town's or an
    * inn's ground, in a camp, on water, more than EDGE_STEP off the road's height, or where anything stands.
    */
   private boolean edge(WorldGenLevel level, RoadEdges.Edge e, Map<Long, Integer> tops, RealGround real, RoadChunk.Owner owner, List<Waystations.Camp> camps,
      BlockPos.MutableBlockPos pos, Style.Climate climate) {
      if (owner.owns(e.x(), e.z()) || inCamp(camps, e.x(), e.z(), false) || real.water(e.x(), e.z())) {
         return false;
      }

      Integer laid = tops.get(BlockPos.asLong(e.x(), 0, e.z()));
      int top = laid != null ? laid : real.ground(e.x(), e.z());
      if (Math.abs(top - (int)Math.floor(e.y())) > EDGE_STEP) {
         return false;
      }

      BlockState under = level.getBlockState(pos.set(e.x(), top, e.z()));
      if (under.canBeReplaced() || !level.getFluidState(pos).isEmpty()) {
         return false;
      }

      int high = e.kind() == RoadEdges.Kind.BANNER ? 2 : 1;
      for (int y = top + 1; y <= top + high; y++) {
         if (!level.getBlockState(pos.set(e.x(), y, e.z())).canBeReplaced() || !level.getFluidState(pos).isEmpty()) {
            return false;
         }
      }

      BlockState state;
      if (e.kind() == RoadEdges.Kind.HEDGE) {
         ChunkWork.Block b = new ChunkWork.Block(e.x(), top + 1, e.z(), Material.FIELD_HEDGE);
         state = Palette.of(new Style(climate, 0)).block(b.material(), b.shape(), b.facing(), b.x(), b.y(), b.z());
      } else {
         state = wood(climate)[0].defaultBlockState();
      }

      level.setBlock(pos.set(e.x(), top + 1, e.z()), state, FLAGS);
      join(level, state, pos);
      if (e.kind() == RoadEdges.Kind.BANNER) {
         // (Standing on the post, facing the road: a banner's rotation 0 faces south, 4 west, 8 north, 12 east.)
         int rotation = new int[]{8, 12, 0, 4}[e.face()];
         level.setBlock(pos.set(e.x(), top + 2, e.z()), Blocks.WHITE_BANNER.defaultBlockState()
            .setValue(net.minecraft.world.level.block.BannerBlock.ROTATION, rotation), FLAGS);
         ChunkBuilder.ominous(level, pos.immutable());
      }

      return true;
   }

   /** Whether a town's lamp's road end lies on a town's ground (as its welcome board's: `welcome`). */
   private static boolean endOnTown(RoadFurniture.Piece p, RoadChunk.Owner owner) {
      int ex = (int)Math.floor(p.toX());
      int ez = (int)Math.floor(p.toZ());
      for (int[] d : new int[][]{{0, 0}, {2, 0}, {-2, 0}, {0, 2}, {0, -2}}) {
         if (owner.owns(ex + d[0], ez + d[1])) {
            return true;
         }
      }

      return false;
   }

   /**
    * 1h.40: the lamps by the roadside inns' lanes and the travellers' camps (RoadFurniture.roadside), worked out again
    * only when the roads or the inns and camps are new; none until those are known.
    */
   private static List<RoadFurniture.Piece> roadside(List<RoadLine> lines) {
      Roadside.All all = Roadside.all();
      if (all == null) {
         return List.of();
      }

      if (roadsideOf != all || roadsideLines != lines) {
         synchronized (RoadBuilder.class) {
            if (roadsideOf != all || roadsideLines != lines) {
               List<Waystations.Site> sites = new java.util.ArrayList<>();
               for (Roadside.Inn inn : all.inns()) {
                  sites.add(inn.site());
               }

               roadsideLamps = RoadFurniture.roadside(lines, furniture(lines), sites, all.camps());
               roadsideLines = lines;
               roadsideOf = all;
            }
         }
      }

      return roadsideLamps;
   }

   /**
    * A milestone (the user's pick, 2026-11-11; LIST-38 1j.6: TongDaWay's, mossy brick, chiseled stone, a wall, a lantern and
    * a blank waxed sign of the climate's wood on the face toward the road), in the climate's stone, on a foot to the ground.
    */
   private void milestone(WorldGenLevel level, RoadFurniture.Piece p, int ground, int floor, BlockPos.MutableBlockPos pos, Style.Climate climate, RoadClass cls) {
      if (this.post(level, RoadPosts.Post.MILESTONE, climate, p.x(), p.z(), ground, floor, p.arm(), pos, null, null, List.of())) {
         MILESTONES.incrementAndGet();
      }
   }

   /**
    * A junction's signpost (R18; 7b; LIST-38 1j.6: TongDaWay's sign_0, a tall post with a lantern on a log cap and a blank
    * hanging sign on each arm, in the climate's wood), its signs along the road facing the crossing; names and ways come later.
    */
   private void signpost(WorldGenLevel level, RoadFurniture.Piece p, int ground, int floor, BlockPos.MutableBlockPos pos, Style.Climate climate, RoadClass cls) {
      if (this.post(level, RoadPosts.Post.SIGNPOST, climate, p.x(), p.z(), ground, floor, p.arm(), pos, null, null, List.of())) {
         SIGNPOSTS.incrementAndGet();
      } else {
         WHY.incrementAndGet(7);
      }
   }

   /**
    * A welcome board (7c, the user's pick "Gate board"), only where its road's end is on a town's ground (the end of the
    * town's gate road; a road ending at a shore is on none): two spruce fence posts BOARD apart from their own ground
    * to the board's height, a fence rail over them, a blank waxed spruce hanging sign under the middle facing the
    * traveller coming in. All its blocks free and off the town's ground, the ground under its posts near the road's
    * height, or none. Its far post may stand in the next chunk (within a chunk, as the towns' blocks may).
    */
   private void welcome(WorldGenLevel level, RoadFurniture.Piece p, RealGround real, RoadChunk.Owner owner, BlockPos.MutableBlockPos pos, Style.Climate climate) {
      int ex = (int)Math.floor(p.toX());
      int ez = (int)Math.floor(p.toZ());
      boolean town = false;
      for (int[] d : new int[][]{{0, 0}, {2, 0}, {-2, 0}, {0, 2}, {0, -2}}) {
         town |= owner.owns(ex + d[0], ez + d[1]);
      }

      int[] w = {p.span() == 1 ? 1 : p.span() == 3 ? -1 : 0, p.span() == 2 ? 1 : p.span() == 0 ? -1 : 0};
      int[] gx = new int[RoadFurniture.BOARD + 1];
      int[] gz = new int[RoadFurniture.BOARD + 1];
      int[] ground = new int[RoadFurniture.BOARD + 1];
      boolean free = true;
      for (int b = 0; b <= RoadFurniture.BOARD; b++) {
         gx[b] = p.x() + w[0] * b;
         gz[b] = p.z() + w[1] * b;
         free &= !owner.owns(gx[b], gz[b]);
      }

      if (!town || !free) {
         WHY.incrementAndGet(town ? 3 : 2);
         return;
      }

      int floor = -1;
      for (int b = 0; b <= RoadFurniture.BOARD; b++) {
         ground[b] = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.OCEAN_FLOOR_WG, gx[b], gz[b]) - 1;
         if (b == 0) {
            ground[b] = real.ground(gx[b], gz[b]);
            floor = RoadFurniture.floor(p, ground[b]);
         }
      }

      if (floor < 0) {
         WHY.incrementAndGet(4);
         return;
      }

      for (int b = 0; b <= RoadFurniture.BOARD; b++) {
         if (ground[b] > floor + 1 || ground[b] < floor - RoadFurniture.MOST_FILL) {
            WHY.incrementAndGet(4);
            return;
         }

         for (int y = ground[b] + 1; y <= floor + 3; y++) {
            if (!level.getBlockState(pos.set(gx[b], y, gz[b])).canBeReplaced() || !level.getFluidState(pos).isEmpty()) {
               WHY.incrementAndGet(5);
               return;
            }
         }
      }

      BlockState fence = wood(climate)[0].defaultBlockState();
      for (int b = 0; b <= RoadFurniture.BOARD; b++) {
         boolean post = b == 0 || b == RoadFurniture.BOARD;
         for (int y = post ? ground[b] + 1 : floor + 3; y <= floor + 3; y++) {
            level.setBlock(pos.set(gx[b], y, gz[b]), fence, FLAGS);
            join(level, fence, pos);
         }
      }

      int[] f = {p.arm() == 1 ? 1 : p.arm() == 3 ? -1 : 0, p.arm() == 2 ? 1 : p.arm() == 0 ? -1 : 0};
      int rotation = Math.floorMod((int)Math.round(Math.toDegrees(Math.atan2(-f[0], f[1])) / 22.5), 16);
      BlockPos at = new BlockPos(gx[1], floor + 2, gz[1]);
      level.setBlock(at, wood(climate)[2].defaultBlockState().setValue(net.minecraft.world.level.block.CeilingHangingSignBlock.ROTATION, rotation), FLAGS);
      waxed(level, at, List.of());
      WELCOMES.incrementAndGet();
   }

   /** Whether any of a welcome board's posts stands on a town's streets, lots or water. */
   private static boolean onTown(RoadFurniture.Piece p, RoadChunk.Owner owner) {
      int[] w = {p.span() == 1 ? 1 : p.span() == 3 ? -1 : 0, p.span() == 2 ? 1 : p.span() == 0 ? -1 : 0};
      for (int b = 0; b <= RoadFurniture.BOARD; b++) {
         if (owner.owns(p.x() + w[0] * b, p.z() + w[1] * b)) {
            return true;
         }
      }

      return false;
   }

   /** Fences and walls join their neighbours once the chunk is finished (no updates are sent while generating). */
   private static void join(WorldGenLevel level, BlockState state, BlockPos pos) {
      if (state.getBlock() instanceof net.minecraft.world.level.block.CrossCollisionBlock || state.getBlock() instanceof net.minecraft.world.level.block.WallBlock) {
         level.getChunk(pos).markPosForPostprocessing(pos.immutable());
      }
   }

   /** A sign's lines (none: blank) written and waxed through its block entity's saved data, as Settlements 2 writes its signs. */
   private static void waxed(WorldGenLevel level, BlockPos pos, List<String> lines) {
      if (level.getBlockEntity(pos) instanceof net.minecraft.world.level.block.entity.SignBlockEntity be) {
         net.minecraft.world.level.block.entity.SignText text = be.getFrontText();
         for (int i = 0; i < Math.min(4, lines.size()); i++) {
            text = text.setMessage(i, net.minecraft.network.chat.Component.literal(lines.get(i)));
         }

         net.minecraft.core.HolderLookup.Provider registries = level.registryAccess();
         net.minecraft.nbt.CompoundTag tag = be.saveWithoutMetadata(registries);
         tag.put("front_text", net.minecraft.world.level.block.entity.SignText.DIRECT_CODEC.encodeStart(net.minecraft.nbt.NbtOps.INSTANCE, text).getOrThrow());
         tag.putBoolean("is_waxed", true);
         be.loadWithComponents(tag, registries);
      }
   }

   /** The BEWARE signs of all these roads, worked out again only when the roads are new. */
   private static List<RoadSigns.Sign> signs(List<RoadLine> lines) {
      if (signed != lines) {
         synchronized (RoadBuilder.class) {
            if (signed != lines) {
               signs = RoadSigns.beware(lines);
               signed = lines;
            }
         }
      }

      return signs;
   }

   /**
    * A sign on a dark oak post on the land beside a road, its face toward the traveller (RoadSigns), its text waxed;
    * written through the block entity's saved data, as Settlements 2 writes its signs while a chunk is made.
    */
   private static void sign(WorldGenLevel level, int ground, RoadSigns.Sign s, Style.Climate climate) {
      BlockPos foot = new BlockPos(s.x(), ground + 1, s.z());
      if (!level.getBlockState(foot).canBeReplaced() || !level.getFluidState(foot).isEmpty() || !level.getBlockState(foot.above()).canBeReplaced()) {
         return;
      }

      level.setBlock(foot, wood(climate)[0].defaultBlockState(), FLAGS);
      BlockPos pos = foot.above();
      double dx = s.toX() - (s.x() + 0.5);
      double dz = s.toZ() - (s.z() + 0.5);
      int rotation = Math.floorMod((int)Math.round(Math.toDegrees(Math.atan2(-dx, dz)) / 22.5), 16);
      level.setBlock(pos, wood(climate)[1].defaultBlockState().setValue(net.minecraft.world.level.block.StandingSignBlock.ROTATION, rotation), FLAGS);
      if (level.getBlockEntity(pos) instanceof net.minecraft.world.level.block.entity.SignBlockEntity be) {
         net.minecraft.world.level.block.entity.SignText text = be.getFrontText();
         for (int i = 0; i < Math.min(4, s.lines().size()); i++) {
            text = text.setMessage(i, net.minecraft.network.chat.Component.literal(s.lines().get(i)));
         }

         net.minecraft.core.HolderLookup.Provider registries = level.registryAccess();
         net.minecraft.nbt.CompoundTag tag = be.saveWithoutMetadata(registries);
         tag.put("front_text", net.minecraft.world.level.block.entity.SignText.DIRECT_CODEC.encodeStart(net.minecraft.nbt.NbtOps.INSTANCE, text).getOrThrow());
         tag.putBoolean("is_waxed", true);
         be.loadWithComponents(tag, registries);
      }

      SIGNS.incrementAndGet();
   }

   /** Where the land's own soil is wanted: dirt under grass and paths; sand, gravel, clay, terracotta and stone as they are. */
   private static BlockState soil(BlockState was) {
      if (was.is(BlockTags.SAND) || was.is(Blocks.GRAVEL) || was.is(Blocks.CLAY) || was.is(BlockTags.TERRACOTTA) || was.is(BlockTags.BASE_STONE_OVERWORLD)) {
         return was;
      }

      return Blocks.DIRT.defaultBlockState();
   }

   /** The land's own top (a ploughed or trodden one grassed over). */
   private static BlockState land(BlockState was) {
      return was.is(Blocks.FARMLAND) || was.is(Blocks.DIRT_PATH) || was.isAir() || !was.getFluidState().isEmpty() ? Blocks.GRASS_BLOCK.defaultBlockState() : was;
   }

   /** Whether a settlement owns a column: its streets and ways, its lots and walls, its water (the roads cross its fields). */
   /**
    * A gate stretch's paving on a town's ground (1h.37): set on the town's own top where that is earth, sand, gravel or
    * grass (the town's dirt way, its eased ground, a field's verge), the plants or snow on it cleared; nothing filled or
    * cut, and anything the town built (a floor, a wall, farmland, a fence, a lamp) left as it is.
    */
   private void retop(WorldGenLevel level, RoadChunk.Column c, BlockPos.MutableBlockPos pos) {
      BlockState was = level.getBlockState(pos.set(c.x(), c.y(), c.z()));
      if (!earthy(was)) {
         return;
      }

      BlockState above = level.getBlockState(pos.set(c.x(), c.y() + 1, c.z()));
      if (!above.isAir()) {
         if (!above.canBeReplaced() || !above.getFluidState().isEmpty()) {
            return;
         }

         level.setBlock(pos, Blocks.AIR.defaultBlockState(), FLAGS);
      }

      level.setBlock(pos.set(c.x(), c.y(), c.z()), BLOCKS.get(c.top()).defaultBlockState(), FLAGS);
      if (c.snowFree()) {
         com.settlements2.world.NoSnow.mark(c.x(), c.z());
      }
   }

   /** Whether a town's top is plain ground a gate stretch may pave: earth, sand, gravel, grass, snow. */
   private static boolean earthy(BlockState s) {
      return s.is(Blocks.DIRT_PATH) || s.is(Blocks.GRASS_BLOCK) || s.is(Blocks.DIRT) || s.is(Blocks.COARSE_DIRT) || s.is(Blocks.ROOTED_DIRT)
         || s.is(Blocks.PODZOL) || s.is(Blocks.MYCELIUM) || s.is(Blocks.GRAVEL) || s.is(Blocks.SAND) || s.is(Blocks.RED_SAND) || s.is(Blocks.MUD)
         || s.is(Blocks.PACKED_MUD) || s.is(Blocks.SNOW_BLOCK) || s.is(Blocks.CLAY);
   }

   /**
    * What the settlements' ground is at a column, for the gate stretches (RoadChunk.Town): KEPT on a lot or water, STREET
    * on a street, SETTLED on its eased ground or fields, else FREE; the most kept of the settlements here.
    */
   static int town(List<BuildPlan> plans, int x, int z) {
      // (A wall's gate KEPT too: 1m.23, BuildPlan.roadGround.)
      return BuildPlan.roadGround(plans, x, z);
   }

   /**
    * The climate's one wood for the roads' signposts, boards, lamps and BEWARE posts (the 36th list's 1h.39, "One wood
    * per climate"; the lamps' own, Palette.LAMP_POST): {fence, sign, hanging sign}; dark oak, spruce in the cold lands,
    * acacia in the hot.
    */
   static Block[] wood(Style.Climate climate) {
      return switch (climate) {
         case COLD -> new Block[]{Blocks.SPRUCE_FENCE, Blocks.SPRUCE_SIGN, Blocks.SPRUCE_HANGING_SIGN};
         case HOT -> new Block[]{Blocks.ACACIA_FENCE, Blocks.ACACIA_SIGN, Blocks.ACACIA_HANGING_SIGN};
         default -> new Block[]{Blocks.DARK_OAK_FENCE, Blocks.DARK_OAK_SIGN, Blocks.DARK_OAK_HANGING_SIGN};
      };
   }

   /**
    * A road's own stone for its milestones and the feet of its posts (1h.39, RoadChunk.kerb's): {block, chiseled, wall};
    * a royal road's stone bricks, the others' cobblestone, sandstone in the hot lands.
    */
   static Block[] stone(RoadClass cls, Style.Climate climate) {
      if (climate == Style.Climate.HOT) {
         return new Block[]{Blocks.SANDSTONE, Blocks.CHISELED_SANDSTONE, Blocks.SANDSTONE_WALL};
      }

      return cls == RoadClass.ROYAL ? new Block[]{Blocks.STONE_BRICKS, Blocks.CHISELED_STONE_BRICKS, Blocks.STONE_BRICK_WALL}
         : new Block[]{Blocks.COBBLESTONE, Blocks.MOSSY_COBBLESTONE, Blocks.COBBLESTONE_WALL};
   }

   /** The class of the road nearest a point (a piece's road), royal where none is near. */
   private static RoadClass classAt(List<RoadLine> lines, double x, double z) {
      RoadClass best = RoadClass.ROYAL;
      double d = Double.MAX_VALUE;
      for (RoadLine l : lines) {
         double[] n = l.nearest(x, z, 12.0);
         if (n != null && n[0] < d && !l.gate) {
            d = n[0];
            best = l.cls;
         }
      }

      return best;
   }

   /** The chunk's settlements and those of the eight chunks round it (each once). */
   private static List<BuildPlan> around(WorldGenLevel level, int cx, int cz, List<BuildPlan> plans) {
      List<BuildPlan> out = new java.util.ArrayList<>(plans);
      for (int i = -1; i <= 1; i++) {
         for (int j = -1; j <= 1; j++) {
            if (i == 0 && j == 0) {
               continue;
            }

            for (BuildPlan b : PlanService.forChunk(level.getLevel(), cx + i, cz + j)) {
               boolean seen = false;
               for (BuildPlan o : out) {
                  seen |= o == b;
               }

               if (!seen) {
                  out.add(b);
               }
            }
         }
      }

      return out;
   }

   static boolean owned(List<BuildPlan> plans, int x, int z) {
      for (BuildPlan plan : plans) {
         // (Its street, lot and water ground, and its walls' gates: LIST-39 1k.22, BuildPlan.roadKeepsOff.)
         if (plan.roadKeepsOff(x, z)) {
            return true;
         }
      }

      return false;
   }

   /** A column's climate by its biome, as Settlements 2 tells a town's (PlanService.style: cold under 0.15, hot from 1.5). */
   private static Style.Climate climate(WorldGenLevel level, int x, int z) {
      // (From the biome source, as a town's climate is (PlanService.style): a bridge's is read at its middle, which may be
      // in a chunk not there yet; the level's own biomes asked there stopped the chunk, "Requested chunk unavailable".)
      var source = level.getLevel().getChunkSource();
      int y = net.minecraft.core.QuartPos.fromBlock(level.getSeaLevel() + 8);
      float t = source.getGenerator().getBiomeSource().getNoiseBiome(net.minecraft.core.QuartPos.fromBlock(x), y, net.minecraft.core.QuartPos.fromBlock(z),
         source.randomState().sampler()).value().getBaseTemperature();
      return t < 0.15f ? Style.Climate.COLD : t >= 1.5f ? Style.Climate.HOT : Style.Climate.TEMPERATE;
   }
}
