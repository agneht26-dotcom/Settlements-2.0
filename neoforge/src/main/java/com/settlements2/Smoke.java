/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2;

import com.settlements2.core.Fast;
import com.settlements2.core.world.Atlas;
import com.settlements2.core.world.BuildPlan;
import com.settlements2.world.PlanService;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * A check of the whole chain in a real world, for CI (run with -Dsettlements2.smoke=true, the `smoke` run): once the
 * server has started, the walled settlement nearest the world's centre is planned, the chunks over its town are
 * generated, the blocks they hold are counted and drawn from above into smoke.png (in the server's folder), and the
 * server stops. The log line "Settlements 2 smoke:" carries the result.
 */
public final class Smoke {
   private Smoke() {
   }

   public static boolean on() {
      return Boolean.getBoolean("settlements2.smoke");
   }

   /**
    * Whether a new world's loading screen is not held (R17) in this run: smoke runs, but for `runHoldSmoke`
    * (-Dsettlements2.smoke.hold=true), which waits like a new world in the game, with Roads loaded and a small radius.
    */
   public static boolean skipsHold() {
      return on() && !Boolean.getBoolean("settlements2.smoke.hold");
   }

   /**
    * Whether this smoke run only makes the castles' templates (CastleNbt): the world plans no settlements then (523 sites
    * took the whole twenty minutes the watchdog gives, and the castles need none of them).
    */
   public static boolean castlesOnly() {
      return on() && !System.getProperty("settlements2.castleNbt", "").isEmpty();
   }

   /**
    * A watchdog: the smoke run ends after twenty minutes whatever happens (CI would otherwise wait for hours);
    * -Dsettlements2.smoke.minutes for more (the hold run at the game's 8192 radius plans 523 settlements first: 425 of
    * them in 20 minutes).
    */
   public static void watch() {
      long minutes = Long.getLong("settlements2.smoke.minutes", 20L);
      Thread t = new Thread(() -> {
         try {
            Thread.sleep(minutes * 60L * 1000L);
            int[] p = PlanService.progress();
            Settlements2.LOGGER.error("Settlements 2 smoke: FAILED: timed out after {} minutes ({} of {} sites planned)", minutes, p[0], p[1]);
         } catch (InterruptedException e) {
            return;
         }

         Runtime.getRuntime().halt(1);
      }, "Settlements2-smoke-watchdog");
      t.setDaemon(true);
      t.start();
   }

   /** Checks other parts of the mod add to the smoke run, after its own (Roads step 9: a roadside inn and a camp built). */
   public static final java.util.List<java.util.function.Consumer<net.minecraft.server.level.ServerLevel>> AFTER = new java.util.concurrent.CopyOnWriteArrayList<>();

   public static void run(MinecraftServer server) {
      try {
         check(server);
         for (var after : AFTER) {
            after.accept(server.overworld());
         }
      } catch (Throwable e) {
         Settlements2.LOGGER.error("Settlements 2 smoke: FAILED", e);
      } finally {
         server.halt(false);
      }
   }

   /**
    * The prebuilt castles made vanilla structure templates (`gradlew :neoforge:runSmoke -Ps2.castleNbt=ALL`, or names):
    * CastleNbt, into `run/castle-nbt/` with their catalogue and a round trip on a few (the user's pick of 2026-11-05,
    * "Castles become NBT like mansions").
    */
   private static boolean castleNbt(MinecraftServer server) throws Exception {
      String names = System.getProperty("settlements2.castleNbt", "");
      if (names.isEmpty()) {
         return false;
      }

      java.nio.file.Path out = java.nio.file.Path.of("castle-nbt");
      int n = com.settlements2.world.CastleNbt.run(server.overworld(), names, out);
      Settlements2.LOGGER.info("Settlements 2 smoke: {} castle templates written to {}: PASSED", n, out.toAbsolutePath());
      return true;
   }

   private static void check(MinecraftServer server) throws Exception {
      if (castleNbt(server)) {
         return;
      }

      // Our procedural landmarks made templates (0y.4 step 2): -Ps2.landmarkNbt=<folder of .s2lm>.
      String landmarks = System.getProperty("settlements2.landmarkNbt", "");
      if (!landmarks.isEmpty()) {
         java.nio.file.Path dir = java.nio.file.Path.of(landmarks);
         int n = com.settlements2.world.LandmarkNbt.run(server.overworld(), dir);
         Settlements2.LOGGER.info("Settlements 2 smoke: {} landmark templates written to {}: PASSED", n, dir.resolve("nbt").toAbsolutePath());
         return;
      }

      ServerLevel level = server.overworld();
      PlanService.start(level);
      compareLand(level);
      // (Research, the user's pick of 2026-11-25 "Keep + research FTF rivers": -Ps2.riverProbe=N.)
      int riverProbe = Integer.getInteger("settlements2.smoke.riverProbe", 0);
      if (riverProbe > 0) {
         Settlements2.LOGGER.info("Settlements 2 smoke: river probe: {}", new com.settlements2.world.NoiseTerrain(level, false).riverProbe(riverProbe));
      }

      Atlas atlas = PlanService.atlas();
      // The walled sites nearest the centre first; the first that plans is drawn (any that fails is a failure).
      java.util.List<Atlas.Site> walled = new java.util.ArrayList<>();
      // (A pillagers' site only when asked for by its tier: -Ps2.smokeTier=scout_camp.)
      String want = System.getProperty("settlements2.smoke.tier", "");
      for (Atlas.Site s : atlas.sites) {
         if (s.tier().walled() || s.tier().pillager && s.tier().id.equals(want)) {
            walled.add(s);
         }
      }

      walled.sort(java.util.Comparator.comparingDouble(s -> Fast.hypot(s.x(), s.z())));
      // A place to look at (-Ps2.smokeAt=x,z, with -Ps2.smokeWorld: a site of the user's own world, as at a screenshot's
      // coordinates; LIST-35 1g.19): the walled sites nearest that place first.
      String lookAt = System.getProperty("settlements2.smoke.at", "");
      if (!lookAt.isEmpty()) {
         String[] xz = lookAt.split(",");
         double ax = Double.parseDouble(xz[0].trim());
         double az = Double.parseDouble(xz[1].trim());
         walled.sort(java.util.Comparator.comparingDouble(s -> Fast.hypot(s.x() - ax, s.z() - az)));
      }
      // A tier to look at (gradlew :neoforge:runSmoke -Ps2.smokeTier=city): moats, barbicans and sign posts are only
      // built in towns and up, the nearest walled site is often a market town.
      if (!want.isEmpty()) {
         walled.removeIf(s -> !s.tier().id.equals(want));
      }

      // A climate to look at (-Ps2.smokeClimate=hot): the walled sites of that climate only.
      String climate = System.getProperty("settlements2.smoke.climate", "");
      if (!climate.isEmpty()) {
         walled.removeIf(s -> !PlanService.style(level, s).climate().name().equalsIgnoreCase(climate));
      }
      Atlas.Site site = null;
      BuildPlan plan = null;
      int failed = 0;
      long t0 = System.nanoTime();
      for (Atlas.Site s : walled) {
         plan = PlanService.plan(s);
         if (plan != null) {
            site = s;
            break;
         }

         failed++;
      }

      long t1 = System.nanoTime();
      if (site == null) {
         Settlements2.LOGGER.error("Settlements 2 smoke: FAILED: no walled site planned ({} sites, {} walled)", atlas.sites.size(), walled.size());
         return;
      }

      // The town: its walls (the planner may have moved its middle off the site's), or its lots that are not farmland,
      // and a margin; at most 576 blocks across.
      double[] box = {Double.MAX_VALUE, Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE};
      for (var w : plan.plan.walls()) {
         for (double[] v : w.line()) {
            grow(box, v);
         }
      }

      if (box[0] > box[2]) {
         for (var p : plan.plan.plots()) {
            if (!com.settlements2.core.world.GroundPlan.farmland(p.use())) {
               for (double[] v : p.outline()) {
                  grow(box, v);
               }
            }
         }
      }

      double mx = box[0] <= box[2] ? (box[0] + box[2]) / 2.0 : plan.plan.centreX();
      double mz = box[0] <= box[2] ? (box[1] + box[3]) / 2.0 : plan.plan.centreZ();
      int half = (int)Math.max(96, Math.min(288, Math.max(box[2] - box[0], box[3] - box[1]) / 2.0 + 24));
      int x0 = (int)Math.floor(mx) - half;
      int z0 = (int)Math.floor(mz) - half;
      int span = half * 2;
      Settlements2.LOGGER.info("Settlements 2 smoke: site {} at {}, {} (reach {}); the plan's middle {}, {}; the town (walls) {} to {}, {} to {}", site.id(),
         (int)site.x(), (int)site.z(), (int)site.reach(), (int)plan.plan.centreX(), (int)plan.plan.centreZ(), (int)box[0], (int)box[2], (int)box[1], (int)box[3]);
      // (The plan's walls written beside the picture, for a fault seen in a world: each wall's kind, gates and corners;
      // 1g.19, the star of walls before a castle's gate.)
      StringBuilder wallText = new StringBuilder();
      for (var w : plan.plan.walls()) {
         wallText.append(w.kind()).append(" gates");
         for (double[] g : w.gates()) {
            wallText.append(' ').append((int)Math.floor(g[0])).append(',').append((int)Math.floor(g[1]));
         }

         wallText.append(" line");
         for (double[] v : w.line()) {
            wallText.append(' ').append((int)Math.floor(v[0])).append(',').append((int)Math.floor(v[1]));
         }

         wallText.append(System.lineSeparator());
      }

      try {
         java.nio.file.Files.writeString(java.nio.file.Paths.get("smoke-walls.txt"), wallText.toString());
      } catch (java.io.IOException e) {
         Settlements2.LOGGER.warn("Settlements 2 smoke: smoke-walls.txt not written: {}", e.toString());
      }

      Settlements2.LOGGER.info("Settlements 2 smoke: style {}; {} bridges, {} docks, {} gates, {} lamps", plan.style, plan.streets.bridges.size(),
         plan.walls.docks.size(), plan.walls.gates.size(), plan.streets.lamps.size());
      for (int cx = Math.floorDiv(x0, 16); cx <= Math.floorDiv(x0 + span - 1, 16); cx++) {
         for (int cz = Math.floorDiv(z0, 16); cz <= Math.floorDiv(z0 + span - 1, 16); cz++) {
            level.getChunk(cx, cz);
         }
      }

      long t2 = System.nanoTime();
      // The gates (user, 2026-10-13: shut, with a door in the middle): the gates in the drawn area with a whole door
      // (both halves) within four blocks of their middle, about their floor.
      int gatesIn = 0;
      int doors = 0;
      for (var g : plan.walls.gates) {
         if (g.x() < x0 || g.z() < z0 || g.x() >= x0 + span || g.z() >= z0 + span) {
            continue;
         }

         gatesIn++;
         boolean door = false;
         for (int dx = -4; dx <= 4 && !door; dx++) {
            for (int dz = -4; dz <= 4 && !door; dz++) {
               for (int dy = -1; dy <= 2 && !door; dy++) {
                  BlockPos at = new BlockPos((int)Math.floor(g.x()) + dx, g.floor() + 1 + dy, (int)Math.floor(g.z()) + dz);
                  BlockState low = level.getBlockState(at);
                  BlockState high = level.getBlockState(at.above());
                  door = low.getBlock() instanceof net.minecraft.world.level.block.DoorBlock && high.getBlock() instanceof net.minecraft.world.level.block.DoorBlock
                     && low.getValue(net.minecraft.world.level.block.DoorBlock.HALF) == net.minecraft.world.level.block.state.properties.DoubleBlockHalf.LOWER
                     && high.getValue(net.minecraft.world.level.block.DoorBlock.HALF) == net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER;
               }
            }
         }

         doors += door ? 1 : 0;
      }

      Settlements2.LOGGER.info("Settlements 2 smoke: gates shut with a door: {} of {} in the drawn area", doors, gatesIn);
      // How the built ground compares with the plan where the plan shapes it fully (the town): a lot's terrace, a
      // street's planned height. Off by more than a block, by kind and sign; the walls (built on the ground) apart.
      int shaped = 0;
      int wet = 0;
      int walls = 0;
      int[] off = new int[4]; // lots above, lots below, streets above, streets below
      StringBuilder examples = new StringBuilder();
      for (int i = 0; i < span; i += 4) {
         for (int j = 0; j < span; j += 4) {
            int bx = x0 + i;
            int bz = z0 + j;
            double px = bx + 0.5;
            double pz = bz + 0.5;
            if (!plan.ground.covers(px, pz) || plan.ground.weight(px, pz) < 0.999) {
               continue;
            }

            int top = com.settlements2.world.ChunkBuilder.groundTop(level, bx, bz);
            BlockState onTop = level.getBlockState(new BlockPos(bx, top, bz));
            if (onTop.is(net.minecraft.world.level.block.Blocks.LANTERN) || onTop.is(net.minecraft.tags.BlockTags.FENCES)) {
               continue; // a street lamp, not the ground
            }

            shaped++;
            wet += !level.getFluidState(new BlockPos(bx, top + 1, bz)).isEmpty() ? 1 : 0;
            boolean nearWall = false;
            for (var w : plan.plan.walls()) {
               nearWall |= com.settlements2.core.world.Shapes.edge(px, pz, w.line()) < 8.0;
            }

            int lot = -1;
            for (int p : plan.plots(Math.floorDiv(bx, 16), Math.floorDiv(bz, 16))) {
               if (lot < 0 && !plan.ground.ramp(px, pz) && plan.ground.terrace(p) != Integer.MIN_VALUE
                  && com.settlements2.core.world.Shapes.inside(plan.plan.plots().get(p).outline(), px, pz)) {
                  lot = p;
               }
            }

            int expected = lot >= 0 ? plan.ground.terrace(lot) : (int)Math.round(plan.ground.target(px, pz));
            int d = top - expected;
            if (Math.abs(d) <= 1) {
               continue;
            }

            if (nearWall) {
               walls++;
               continue;
            }

            off[(lot >= 0 ? 0 : 2) + (d > 0 ? 0 : 1)]++;
            if (examples.length() < 600) {
               examples.append(String.format(" (%d, %d: %s at %d, planned %d)", bx, bz, lot >= 0 ? "lot" : "street",
                  top, expected)).append(' ').append(BuiltInRegistries.BLOCK.getKey(level.getBlockState(new BlockPos(bx, top, bz)).getBlock()).getPath());
            }
         }
      }

      Settlements2.LOGGER.info("Settlements 2 smoke: town columns sampled {}: off the plan by more than a block: lots {} above, {} below; streets {} above, "
         + "{} below; by the walls {}; under water {};{}", shaped, off[0], off[1], off[2], off[3], walls, wet, examples);
      Map<String, Integer> counts = new TreeMap<>();
      int tokens = 0;
      // Wild trees' leaves (not persistent; ours are) on a castle's columns, on the rest of the town's ground and off it
      // (LIST-29 1a.24: no wild trees inside a castle; 1a.37: fewer inside the pillagers' citadels and fortresses).
      int[] wild = new int[4];
      int[] wildColumns = new int[4];
      // (Where the wild leaves on the town's streets and lots stand: their column's distance to the nearest natural ground,
      // 0-2, 3-4, 5-8 and further, and their kinds: a canopy hanging in from the edge or a tree inside.)
      int[] wildIn = new int[4];
      Map<String, Integer> wildKinds = new TreeMap<>();
      StringBuilder wildDeep = new StringBuilder();
      BufferedImage img = new BufferedImage(span, span, BufferedImage.TYPE_INT_RGB);
      BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
      for (int i = 0; i < span; i++) {
         for (int j = 0; j < span; j++) {
            int x = x0 + i;
            int z = z0 + j;
            int top = level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1;
            BlockState state = level.getBlockState(pos.set(x, top, z));
            int rgb = state.getMapColor(level, pos).col;
            // Shade by height against the west neighbour, as maps do.
            int west = level.getHeight(Heightmap.Types.WORLD_SURFACE, x - 1, z) - 1;
            double f = top > west ? 1.12 : top < west ? 0.84 : 1.0;
            img.setRGB(i, j, shade(rgb, f));
            byte groundKind = plan.ground.covers(x + 0.5, z + 0.5) ? plan.ground.kind(x + 0.5, z + 0.5) : com.settlements2.core.world.GroundPlan.NATURAL;
            int where = plan.castleOwns(x, z) ? 0 : groundKind == com.settlements2.core.world.GroundPlan.FARM ? 2
               : groundKind != com.settlements2.core.world.GroundPlan.NATURAL ? 1 : 3;
            boolean wildHere = false;
            for (int y = top; y >= top - 14; y--) {
               BlockState s = level.getBlockState(pos.set(x, y, z));
               if (s.hasProperty(net.minecraft.world.level.block.LeavesBlock.PERSISTENT) && !s.getValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT)) {
                  wild[where]++;
                  wildHere = true;
               }

               if (!s.isAir()) {
                  counts.merge(BuiltInRegistries.BLOCK.getKey(s.getBlock()).getPath(), 1, Integer::sum);
               }

               // (The bandits' and pirates' map tokens in their chiefs' chests, M8.)
               if (level.getBlockEntity(pos) instanceof net.minecraft.world.level.block.entity.ChestBlockEntity chest) {
                  for (int slot = 0; slot < chest.getContainerSize(); slot++) {
                     tokens += com.settlements2.world.TreasureMaps.isToken(chest.getItem(slot)) ? 1 : 0;
                  }
               }
            }

            wildColumns[where] += wildHere ? 1 : 0;
            if (wildHere && where == 1) {
               int d = 99;
               for (int r = 1; r <= 8 && d == 99; r++) {
                  for (int a = 0; a < 16 && d == 99; a++) {
                     double sx = x + 0.5 + r * Math.cos(a * Math.PI / 8.0);
                     double sz = z + 0.5 + r * Math.sin(a * Math.PI / 8.0);
                     boolean natural = !plan.ground.covers(sx, sz) || plan.ground.kind(sx, sz) == com.settlements2.core.world.GroundPlan.NATURAL && plan.ground.weight(sx, sz) <= 0.01;
                     d = natural ? r : d;
                  }
               }
               wildIn[d <= 2 ? 0 : d <= 4 ? 1 : d <= 8 ? 2 : 3]++;
               for (int y = top; y >= top - 14; y--) {
                  BlockState s = level.getBlockState(pos.set(x, y, z));
                  if (s.hasProperty(net.minecraft.world.level.block.LeavesBlock.PERSISTENT) && !s.getValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT)) {
                     wildKinds.merge(BuiltInRegistries.BLOCK.getKey(s.getBlock()).getPath() + (d > 8 ? " (deep)" : ""), 1, Integer::sum);
                     break;
                  }
               }
               if (d > 8 && wildDeep.length() < 400) {
                  wildDeep.append(" (").append(x).append(", ").append(z).append(')');
               }
            }
         }
      }

      Settlements2.LOGGER.info("Settlements 2 smoke: in the drawn area: signs {}, way signs {}, fence posts {}, workstations {}, sugar cane {}, water {}",
         counts.getOrDefault("spruce_sign", 0), counts.getOrDefault("way_sign", 0), counts.getOrDefault("spruce_fence", 0),
         counts.getOrDefault("blast_furnace", 0) + counts.getOrDefault("smoker", 0) + counts.getOrDefault("lectern", 0) + counts.getOrDefault("loom", 0),
         counts.getOrDefault("sugar_cane", 0), counts.getOrDefault("water", 0));
      Settlements2.LOGGER.info("Settlements 2 smoke: wild trees' leaves in the drawn area: on castles' columns {} ({} columns), on the town's streets and lots {} "
         + "({} columns), on its fields {} ({} columns), off its ground {} ({} columns)", wild[0], wildColumns[0], wild[1], wildColumns[1], wild[2], wildColumns[2],
         wild[3], wildColumns[3]);
      Settlements2.LOGGER.info("Settlements 2 smoke: wild leaves on the streets and lots by their distance to natural ground: 0-2 {}, 3-4 {}, 5-8 {}, "
         + "further {}; kinds {}; deep ones at{}", wildIn[0], wildIn[1], wildIn[2], wildIn[3], wildKinds, wildDeep);
      Settlements2.LOGGER.info("Settlements 2 smoke: trees felled near settlements: {}; treasure maps (tokens) in chests: {}",
         com.settlements2.world.Decoration.FELLED.get(), tokens);
      // (The planted trees, real Minecraft trees since the 34th list's 1f.16: those grown, those with no growth fitting.)
      Settlements2.LOGGER.info("Settlements 2 smoke: planted trees grown {}, not grown (no growth fitting its chunk) {}",
         com.settlements2.world.VanillaTrees.SET.get(), com.settlements2.world.VanillaTrees.UNSET.get());
      // (The tree farms' plots, 1a.12 and 1a.1: grown, kept saplings.)
      Settlements2.LOGGER.info("Settlements 2 smoke: tree farm plots grown {}, kept saplings {}", com.settlements2.world.TreeFarms.GROWN.get(),
         com.settlements2.world.TreeFarms.KEPT.get());
      Settlements2.LOGGER.info("Settlements 2 smoke: in the drawn area: flag cloth (wool) {}, wall banners {}, name boards {} flat and {} hanging; "
            + "mineshafts' rails and cobwebs under the ground {}",
         counts.entrySet().stream().filter(e -> e.getKey().endsWith("_wool")).mapToInt(java.util.Map.Entry::getValue).sum(),
         counts.entrySet().stream().filter(e -> e.getKey().endsWith("_wall_banner")).mapToInt(java.util.Map.Entry::getValue).sum(),
         counts.getOrDefault("spruce_wall_sign", 0), counts.getOrDefault("spruce_wall_hanging_sign", 0),
         counts.getOrDefault("rail", 0) + counts.getOrDefault("cobweb", 0));
      // (Within the 15 blocks under each column's top: the lower storeys of tall houses are missed.)
      Settlements2.LOGGER.info("Settlements 2 smoke: in the drawn area: furniture: beds {}, chests {}, crafting tables {}, furnaces {}, lanterns {}; chimney fires {}; tower bells {}",
         counts.entrySet().stream().filter(e -> e.getKey().endsWith("_bed")).mapToInt(java.util.Map.Entry::getValue).sum() / 2,
         counts.getOrDefault("chest", 0), counts.getOrDefault("crafting_table", 0), counts.getOrDefault("furnace", 0), counts.getOrDefault("lantern", 0),
         counts.getOrDefault("campfire", 0), counts.getOrDefault("bell", 0));
      Settlements2.LOGGER.info("Settlements 2 smoke: decorations: in the drawn area rugs {}, candles {}, flower pots {}, heads {}; set in the world so far "
            + "paintings {}, item frames {}, armour stands {}",
         counts.entrySet().stream().filter(e -> e.getKey().endsWith("_carpet")).mapToInt(java.util.Map.Entry::getValue).sum(), counts.getOrDefault("candle", 0),
         counts.entrySet().stream().filter(e -> e.getKey().startsWith("potted_")).mapToInt(java.util.Map.Entry::getValue).sum(),
         counts.getOrDefault("skeleton_wall_skull", 0) + counts.getOrDefault("zombie_wall_head", 0) + counts.getOrDefault("creeper_wall_head", 0),
         com.settlements2.world.Things.PAINTINGS.get(), com.settlements2.world.Things.FRAMES.get(), com.settlements2.world.Things.STANDS.get());
      Settlements2.LOGGER.info("Settlements 2 smoke: roofs and gardens in the drawn area: tile (brick, granite, mud brick) {}, {}, {}; thatch {}; slate {}; "
            + "copper {}; cherry and azalea leaves {}, jungle leaves {}",
         counts.getOrDefault("brick_stairs", 0), counts.getOrDefault("polished_granite_stairs", 0), counts.getOrDefault("mud_brick_stairs", 0),
         counts.getOrDefault("bamboo_mosaic_stairs", 0), counts.getOrDefault("deepslate_tile_stairs", 0), counts.getOrDefault("waxed_oxidized_cut_copper_stairs", 0),
         counts.getOrDefault("cherry_leaves", 0) + counts.getOrDefault("azalea_leaves", 0) + counts.getOrDefault("flowering_azalea_leaves", 0),
         counts.getOrDefault("jungle_leaves", 0));
      Settlements2.LOGGER.info("Settlements 2 smoke: backyards in the drawn area: farmland {}, mud {}, coarse dirt {}, birch trapdoors {}, composters {}",
         counts.getOrDefault("farmland", 0), counts.getOrDefault("mud", 0), counts.getOrDefault("coarse_dirt", 0), counts.getOrDefault("birch_trapdoor", 0),
         counts.getOrDefault("composter", 0));
      Settlements2.LOGGER.info("Settlements 2 smoke: {}", com.settlements2.world.CastlePieces.checked());
      // (The server directory is an empty relative path: resolved, not used as a File parent, which would be "/".)
      File out = server.getServerDirectory().resolve("smoke.png").toAbsolutePath().toFile();
      javax.imageio.ImageIO.write(img, "png", out);
      // What the settlement builds in any climate's palette (a cold city has no cobblestone or stone bricks).
      int built = 0;
      for (String b : new String[]{"cobblestone", "stone_bricks", "oak_planks", "deepslate_bricks", "cobbled_deepslate", "polished_deepslate", "deepslate_tiles",
         "tuff_bricks", "sandstone", "cut_sandstone", "smooth_sandstone", "red_sandstone", "mud_bricks", "spruce_planks", "dark_oak_planks", "acacia_planks"}) {
         built += counts.getOrDefault(b, 0);
      }
      Settlements2.LOGGER.info("Settlements 2 smoke: {} {} at {}, {}: planned in {} ms, {} chunks generated in {} ms; cobblestone {}, stone bricks {}, "
            + "oak planks (footprints) {}, lanterns {}, dirt path {}, gravel {}, spruce logs {}; {} -> {}", site.tier().id, site.id(), (int)site.x(),
         (int)site.z(), (t1 - t0) / 1000000, ((span / 16) + 1) * ((span / 16) + 1), (t2 - t1) / 1000000, counts.getOrDefault("cobblestone", 0),
         counts.getOrDefault("stone_bricks", 0), counts.getOrDefault("oak_planks", 0), counts.getOrDefault("lantern", 0),
         counts.getOrDefault("dirt_path", 0), counts.getOrDefault("gravel", 0), counts.getOrDefault("spruce_log", 0),
         (site.tier().pillager ? counts.entrySet().stream().filter(e -> e.getKey().endsWith("_wool")).mapToInt(java.util.Map.Entry::getValue).sum() > 50
            || counts.entrySet().stream().filter(e -> e.getKey().contains("blackstone")).mapToInt(java.util.Map.Entry::getValue).sum() > 300
            || built > 40 : built > 500)
            && failed == 0 ? "PASSED" : "FAILED (" + failed + " nearer walled sites could not be planned)", out.getAbsolutePath());
   }

   /**
    * How far the fast land (the preliminary surface at the calibrated threshold, at vanilla's, and the calibrated one
    * refined on the final density) is from the exact ground, on a grid of 400 points over 4000 blocks; how often they
    * disagree about water; and, near the sea level (where the planner refines), the same for those points alone.
    */
   private static void compareLand(ServerLevel level) {
      com.settlements2.world.NoiseTerrain land = new com.settlements2.world.NoiseTerrain(level, false);
      String[] names = {"calibrated threshold " + String.format("%.3f", land.threshold()), "vanilla threshold 0.39", "refined on the final density"};
      int n = 0;
      int near = 0;
      double[] sum = new double[3];
      double[] abs = new double[3];
      int[] wetWrong = new int[3];
      int[] worst = new int[3];
      double[] nearAbs = new double[3];
      int[] nearWet = new int[3];
      int sea = level.getChunkSource().getGenerator().getSeaLevel();
      long t0 = System.nanoTime();
      for (int i = -10; i < 10; i++) {
         for (int j = -10; j < 10; j++) {
            int[] c = land.compare(i * 200 + 37, j * 200 + 53);
            n++;
            boolean close = Math.abs(c[2] - (sea - 1)) <= 5;
            near += close ? 1 : 0;
            for (int k = 0; k < 3; k++) {
               int d = c[2 + k] - c[0];
               sum[k] += d;
               abs[k] += Math.abs(d);
               worst[k] = Math.max(worst[k], Math.abs(d));
               boolean fastWet = c[2 + k] < sea - 1;
               boolean wrong = fastWet != (c[1] == 1);
               wetWrong[k] += wrong ? 1 : 0;
               if (close) {
                  nearAbs[k] += Math.abs(d);
                  nearWet[k] += wrong ? 1 : 0;
               }
            }
         }
      }

      StringBuilder b = new StringBuilder();
      for (int k = 0; k < 3; k++) {
         b.append(String.format("; %s: mean %.1f, mean |d| %.1f, worst %d, water wrong %d (near the sea level: mean |d| %.1f, water wrong %d)", names[k],
            sum[k] / n, abs[k] / n, worst[k], wetWrong[k], near == 0 ? 0.0 : nearAbs[k] / near, nearWet[k]));
      }

      Settlements2.LOGGER.info("Settlements 2 smoke land: estimates minus exact ground over {} points ({} near the sea level){}", n, near, b);
      // What each costs (the planner's threads are busy meanwhile, so these are upper bounds).
      long t1 = System.nanoTime();
      for (int i = 0; i < 200; i++) {
         land.sample(i * 37.0 + 11.0, i * 53.0 - 7.0);
      }

      long t2 = System.nanoTime();
      Settlements2.LOGGER.info("Settlements 2 smoke land: {} comparisons (exact, three estimates) in {} ms; 200 planner samples in {} ms ({} refined)", n,
         (t1 - t0) / 1000000, (t2 - t1) / 1000000, land.refinedReads());
   }

   private static void grow(double[] box, double[] v) {
      box[0] = Math.min(box[0], v[0]);
      box[1] = Math.min(box[1], v[1]);
      box[2] = Math.max(box[2], v[0]);
      box[3] = Math.max(box[3], v[1]);
   }

   private static int shade(int rgb, double f) {
      int r = (int)Math.min(255, ((rgb >> 16) & 255) * f);
      int g = (int)Math.min(255, ((rgb >> 8) & 255) * f);
      int b = (int)Math.min(255, (rgb & 255) * f);
      return r << 16 | g << 8 | b;
   }
}
