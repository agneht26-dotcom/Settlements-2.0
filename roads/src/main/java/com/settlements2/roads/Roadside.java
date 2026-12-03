/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.roads;

import com.settlements2.core.Fast;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.road.RoadLine;
import com.settlements2.core.road.Waystations;
import com.settlements2.core.terrain.RasterTerrain;
import com.settlements2.core.world.Atlas;
import com.settlements2.core.world.BuildPlan;
import com.settlements2.world.PlanService;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Roads step 9 in the game (docs/ROADS.md §11.17; the user's picks of 2026-11-11, docs/picks/roads-step9-*.json): the
 * roadside inns (Waystations: small hamlets beside the royal roads, planned as a hamlet's plan the towns' builder builds,
 * handed to Settlements 2 as plans beside its atlas's, PlanService.extra) and the travellers' camps on the trade roads
 * (built by RoadBuilder). Worked out from the roads as kept, on the land the towns were planned on, so a reopened world
 * finds the same ones; the inns' plans made again on each start, as the towns' are.
 */
final class Roadside {
   /** One inn: where it stands, its frame's box and its plan (made on the side; waited for by the chunks that need it). */
   record Inn(Waystations.Site site, double[] box, CompletableFuture<BuildPlan> plan) {
   }

   /** One lighthouse (1h.7): where it stands, its plot's box with its lane, and its plan (made as an inn's). */
   record Light(com.settlements2.core.road.Lighthouses.Site site, double[] box, CompletableFuture<BuildPlan> plan) {
   }

   /** One roadside dock (1h.5): where it stands, its box (the hamlet and the dock over the water) and its plan. */
   record Dock(com.settlements2.core.road.RoadsideDocks.Site site, double[] box, CompletableFuture<BuildPlan> plan) {
   }

   /** The inns, camps, lighthouses and roadside docks of the roads as kept. */
   record All(List<Inn> inns, List<Waystations.Camp> camps, List<Light> lights, List<Dock> docks) {
   }

   /** The plans' ground fades this far past their frames at most (chunks this near a frame ask for its plan). */
   static final double REACH = 48.0;
   private static volatile CompletableFuture<All> all;
   /** Inn plans that failed (logged once). */
   private static final AtomicInteger FAILED = new AtomicInteger();

   private Roadside() {
   }

   /**
    * An inn's frame and a town's ground (its shaped margin with it) keep this far apart at least: a plan's shaped ground
    * fades out 16 past its last cell (GroundPlan's FADE_CELLS of STEP). (48, the first try, found none at 4096: the
    * ground of the towns and hamlets by the royal roads took 924 of 1520 places.)
    */
   static final double TOWN_GAP = 16.0;
   /** A camp (it shapes only its own box) and a town's ground. */
   static final double CAMP_TOWN_GAP = 8.0;

   /**
    * Works them out for the roads as kept (on the side; the chunks wait for it), and hands the inns to Settlements 2. On
    * a new world (`fresh`) they are found off every town's ground (the towns' plans, all made by then) and saved with the
    * world; a reopened world reads them back (its towns are planned as they are needed, too late to find them again).
    */
   static void start(ServerLevel level, List<RoadLine> lines, boolean fresh, List<com.settlements2.core.road.Lighthouses.Site> lighthouses,
      List<com.settlements2.core.road.RoadsideDocks.Site> docks) {
      Atlas atlas = PlanService.atlas();
      RasterTerrain land = PlanService.terrain();
      if (atlas == null || land == null || lines.isEmpty()) {
         Roads.LOGGER.info("Settlements 2.0: Roads: no roadside inns or camps ({})", atlas == null ? "no atlas" : land == null ? "no land" : "no roads");
         return;
      }

      long stamp = com.settlements2.core.road.RoadStore.stamp(atlas);
      Waystations.Saved read = null;
      if (!fresh) {
         Store store = level.getDataStorage().get(Store.FACTORY, Store.NAME);
         read = store == null ? null : Waystations.decode(store.data, stamp);
         if (read == null) {
            Roads.LOGGER.info("Settlements 2.0: Roads: no roadside inns or camps were saved with this world (made before they were added, or for other settlements)");
            return;
         }
      }

      Waystations.Saved saved = read;
      all = CompletableFuture.supplyAsync(() -> {
         long t0 = System.nanoTime();
         Waystations.Saved found = saved;
         if (found == null) {
            for (int k = 0; k < 16; k++) {
               Waystations.WHY.set(k, 0);
            }

            // (Off the lighthouses too, 1h.7: found first, with the roads.)
            // (And off the roadside docks, 1h.5.)
            List<Waystations.Site> sites = Waystations.of(lines, land, b -> free(atlas, b, TOWN_GAP)
               && !com.settlements2.core.road.Lighthouses.meets(lighthouses, b, TOWN_GAP) && !com.settlements2.core.road.RoadsideDocks.meets(docks, b, TOWN_GAP));
            List<Waystations.Camp> camps = Waystations.camps(lines, land, b -> free(atlas, b, CAMP_TOWN_GAP)
               && !com.settlements2.core.road.Lighthouses.meets(lighthouses, b, CAMP_TOWN_GAP)
               && !com.settlements2.core.road.RoadsideDocks.meets(docks, b, CAMP_TOWN_GAP), sites);
            found = new Waystations.Saved(List.copyOf(sites), List.copyOf(camps));
            long[] data = Waystations.encode(sites, camps, stamp);
            level.getServer().execute(() -> {
               Store store = level.getDataStorage().computeIfAbsent(Store.FACTORY, Store.NAME);
               store.data = data;
               store.setDirty();
            });
            StringBuilder why = new StringBuilder();
            String[] names = {"by a bridge", "near an inn", "lane's foot off the road", "on a town's ground", "a road through it", "wet", "too rough", "",
               "by a bridge", "near a camp", "near an inn", "on a town's ground", "a road through it", "wet", "too rough"};
            for (int k = 0; k < names.length; k++) {
               if (k == 7) {
                  why.append("; camps:");
                  continue;
               }

               why.append(k == 0 || k == 8 ? " " : ", ").append(names[k]).append(' ').append(Waystations.WHY.get(k));
            }

            Roads.LOGGER.info("Settlements 2.0: Roads: {} roadside inns and {} travellers' camps found in {} ms, saved with the world (places turned down: inns:{})",
               sites.size(), camps.size(), (System.nanoTime() - t0) / 1_000_000L, why);
            if (com.settlements2.Smoke.on()) {
               why(level, atlas, lines, land);
               // (LIST-39 1k.20: every bridge built on the planned land; points over the water left with no deck.)
               com.settlements2.core.road.BridgeCheck.Result bc = com.settlements2.core.road.BridgeCheck.check(lines, land);
               Roads.LOGGER.info("Settlements 2.0: Roads: smoke: bridges: {}", bc);
               if (!bc.worst().isEmpty()) {
                  try {
                     java.nio.file.Files.writeString(java.nio.file.Path.of("bridge-worst.txt"), bc.worst());
                  } catch (java.io.IOException e) {
                     Roads.LOGGER.warn("Settlements 2.0: Roads: smoke: the worst bridge could not be written", e);
                  }
               }
            }
         } else {
            Roads.LOGGER.info("Settlements 2.0: Roads: {} roadside inns and {} travellers' camps read back from the world", found.sites().size(), found.camps().size());
         }

         List<Inn> inns = new ArrayList<>();
         for (Waystations.Site s : found.sites()) {
            double[] c = s.at(0.0, 40.0);
            Atlas.Site as = new Atlas.Site(-1, Tier.HAMLET, c[0], c[1], s.seed(), 80.0, false);
            inns.add(new Inn(s, s.box(), CompletableFuture.supplyAsync(() -> BuildPlan.of(Waystations.plan(s), land).withStyle(PlanService.style(level, as)))));
         }

         List<Light> lights = new ArrayList<>();
         for (com.settlements2.core.road.Lighthouses.Site s : lighthouses) {
            Atlas.Site as = new Atlas.Site(-1, Tier.HAMLET, s.x() + 0.5, s.z() + 0.5, s.seed(), 80.0, false);
            int[] b = s.box();
            lights.add(new Light(s, new double[]{b[0], b[1], b[2] + 1.0, b[3] + 1.0}, CompletableFuture.supplyAsync(() -> BuildPlan.of(
               com.settlements2.core.road.Lighthouses.plan(s), land).withStyle(PlanService.style(level, as)))));
         }

         if (!lights.isEmpty()) {
            Roads.LOGGER.info("Settlements 2.0: Roads: {} lighthouses to build", lights.size());
         }

         // (1h.5: each roadside dock's plan, in its own place's climate as the lighthouses' (1h.8).)
         List<Dock> made = new ArrayList<>();
         for (com.settlements2.core.road.RoadsideDocks.Site s : docks) {
            Atlas.Site as = new Atlas.Site(-1, Tier.HAMLET, s.x() + 0.5, s.z() + 0.5, s.seed(), 80.0, false);
            int[] b = s.box();
            made.add(new Dock(s, new double[]{b[0], b[1], b[2] + 1.0, b[3] + 1.0}, CompletableFuture.supplyAsync(() -> BuildPlan.of(
               com.settlements2.core.road.RoadsideDocks.plan(s), land).withStyle(PlanService.style(level, as)))));
         }

         if (!made.isEmpty()) {
            Roads.LOGGER.info("Settlements 2.0: Roads: {} roadside docks to build", made.size());
         }

         return new All(List.copyOf(inns), found.camps(), List.copyOf(lights), List.copyOf(made));
      });
      PlanService.extra(EXTRA);
   }

   /**
    * The smoke run: why inns fit or not along the royal roads, drawn into roadside-why.png (4 blocks a pixel): the
    * towns' ground near them by kind (lots red, fields yellow, streets white, water blue, shaped margin grey), the royal
    * roads black, and a dot 20 off the road for every place tried on each side (green fits, blue by a bridge, purple the
    * lane's foot off the road, red a town's ground, orange a road through it, cyan wet, brown rough); per line a count.
    */
   private static void why(ServerLevel level, Atlas atlas, List<RoadLine> lines, RasterTerrain land) {
      List<RoadLine> royal = new ArrayList<>();
      double[] bb = {Double.MAX_VALUE, Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE};
      for (RoadLine l : lines) {
         if (l.cls == com.settlements2.core.road.RoadClass.ROYAL) {
            royal.add(l);
            for (int k = 0; k < l.size(); k++) {
               bb[0] = Math.min(bb[0], l.x[k]);
               bb[1] = Math.min(bb[1], l.z[k]);
               bb[2] = Math.max(bb[2], l.x[k]);
               bb[3] = Math.max(bb[3], l.z[k]);
            }
         }
      }

      if (royal.isEmpty()) {
         return;
      }

      int s = 4;
      int near = 40;
      double x0 = bb[0] - 200.0;
      double z0 = bb[1] - 200.0;
      int w = (int)((bb[2] + 200.0 - x0) / s) + 1;
      int h = (int)((bb[3] + 200.0 - z0) / s) + 1;
      java.awt.image.BufferedImage img = new java.awt.image.BufferedImage(w, h, java.awt.image.BufferedImage.TYPE_INT_RGB);
      boolean[] mask = new boolean[w * h];
      for (RoadLine l : royal) {
         for (int k = 0; k < l.size(); k += 4) {
            int px = (int)((l.x[k] - x0) / s);
            int pz = (int)((l.z[k] - z0) / s);
            for (int i = Math.max(0, px - near); i <= Math.min(w - 1, px + near); i++) {
               for (int j = Math.max(0, pz - near); j <= Math.min(h - 1, pz + near); j++) {
                  mask[i * h + j] |= (i - px) * (i - px) + (j - pz) * (j - pz) <= near * near;
               }
            }
         }
      }

      for (int i = 0; i < w; i++) {
         for (int j = 0; j < h; j++) {
            double x = x0 + i * s + s / 2.0;
            double z = z0 + j * s + s / 2.0;
            int rgb = 0x6E8B5E;
            if (mask[i * h + j]) {
               rgb = land.water(x, z) ? 0x9CC3E6 : 0x8DB07A;
               for (Atlas.Site site : atlas.forBox(x - 1.0, z - 1.0, x + 1.0, z + 1.0)) {
                  BuildPlan p = PlanService.planned(site);
                  if (p == null || !p.ground.covers(x, z)) {
                     continue;
                  }

                  byte k = p.ground.kind(x, z);
                  int c = k == com.settlements2.core.world.GroundPlan.LOT ? 0xB04A3A : k == com.settlements2.core.world.GroundPlan.FARM ? 0xE0C040
                     : k == com.settlements2.core.world.GroundPlan.STREET ? 0xFFFFFF : k == com.settlements2.core.world.GroundPlan.WATER ? 0x3060D0
                     : p.uses(x - 1.0, z - 1.0, x + 1.0, z + 1.0) ? 0xA0A0A0 : -1;
                  if (c != -1) {
                     rgb = c;
                     break;
                  }
               }
            }

            img.setRGB(i, j, rgb);
         }
      }

      java.awt.Graphics2D g = img.createGraphics();
      g.setRenderingHint(java.awt.RenderingHints.KEY_ANTIALIASING, java.awt.RenderingHints.VALUE_ANTIALIAS_ON);
      g.setColor(java.awt.Color.BLACK);
      g.setStroke(new java.awt.BasicStroke(1.5f));
      for (RoadLine l : royal) {
         for (int k = 1; k < l.size(); k++) {
            g.drawLine((int)((l.x[k - 1] - x0) / s), (int)((l.z[k - 1] - z0) / s), (int)((l.x[k] - x0) / s), (int)((l.z[k] - z0) / s));
         }
      }

      int[] colours = {0x2050FF, 0, 0xA040C0, 0xFF2020, 0xFF9000, 0x00E0E0, 0x805020, 0, 0, 0, 0, 0, 0, 0, 0, 0x000000};
      for (int r = 0; r < royal.size(); r++) {
         RoadLine l = royal.get(r);
         List<double[]> tried = Waystations.tried(lines, l, land, b -> free(atlas, b, TOWN_GAP));
         int[] count = new int[17];
         for (double[] t : tried) {
            int why = (int)t[2];
            count[why + 1]++;
            g.setColor(new java.awt.Color(why < 0 ? 0x00FF40 : colours[why]));
            g.fillOval((int)((t[0] - x0) / s) - 2, (int)((t[1] - z0) / s) - 2, 5, 5);
         }

         Roads.LOGGER.info("Settlements 2.0: Roads: smoke: royal line {} from {}, {} ({} long): {} places tried: fit {}, by a bridge {}, lane's foot {}, town's ground {},"
            + " a road {}, wet {}, rough {}", r, (int)l.x[0], (int)l.z[0], (int)l.length(), tried.size(), count[0], count[1], count[3], count[4], count[5], count[6],
            count[7]);
      }

      g.dispose();
      try {
         javax.imageio.ImageIO.write(img, "png", level.getServer().getServerDirectory().resolve("roadside-why.png").toFile());
         Roads.LOGGER.info("Settlements 2.0: Roads: smoke: roadside-why.png from {}, {} at {} blocks a pixel", (int)x0, (int)z0, s);
      } catch (java.io.IOException e) {
         Roads.LOGGER.warn("Settlements 2.0: Roads: smoke: roadside-why.png not written: {}", e.toString());
      }

      // What other rules would find (the full frame found no inn at 4096: the settlements' farms and fields lie along
      // nearly all the royal roads): the inn's core only (its lane's first stretch, the inn and the stable; houses and
      // fields where they fit), a smaller gap, closer to bridges; camps on rougher land.
      double far = Waystations.RULES.offBridge();
      double core = Waystations.CORE_V;
      java.util.function.Predicate<double[]> gap16 = b -> free(atlas, b, TOWN_GAP);
      java.util.function.Predicate<double[]> gap8 = b -> free(atlas, b, 8.0);
      java.util.function.Predicate<double[]> hard4 = b -> hard(atlas, b, 4.0);
      Object[][] inns = {{"full frame, gap 16, bridges 48", Waystations.RULES, gap16}, {"full frame, gap 8, bridges 24",
         new Waystations.Rules(24.0, Waystations.RULES.deep(), 2.0), gap8}, {"core, gap 16, bridges 48", new Waystations.Rules(far, core, 2.0), gap16},
         {"core, gap 8, bridges 48", new Waystations.Rules(far, core, 2.0), gap8}, {"core, gap 16, bridges 24", new Waystations.Rules(24.0, core, 2.0), gap16},
         {"core, gap 8, bridges 24", new Waystations.Rules(24.0, core, 2.0), gap8},
         {"full frame, only lots, fields and streets, gap 4", Waystations.RULES, hard4}, {"core, only lots, fields and streets, gap 4",
         new Waystations.Rules(far, core, 2.0), hard4}, {"core, only lots, fields and streets, gap 4, bridges 24", new Waystations.Rules(24.0, core, 2.0), hard4}};
      for (Object[] v : inns) {
         @SuppressWarnings("unchecked")
         java.util.function.Predicate<double[]> f = (java.util.function.Predicate<double[]>)v[2];
         Roads.LOGGER.info("Settlements 2.0: Roads: smoke: inns by {}: {}", v[0], Waystations.of(lines, land, f, (Waystations.Rules)v[1]).size());
      }

      java.util.function.Predicate<double[]> camp8 = b -> free(atlas, b, CAMP_TOWN_GAP);
      double[][] camps = {{far, 2.0}, {far, 3.0}, {far, 4.0}, {24.0, 4.0}, {24.0, 6.0}};
      for (double[] v : camps) {
         Roads.LOGGER.info("Settlements 2.0: Roads: smoke: camps by bridges {}, rise and fall {}: {}", (int)v[0], (int)v[1],
            Waystations.camps(lines, land, camp8, List.of(), new Waystations.Rules(v[0], Waystations.RULES.deep(), v[1])).size());
      }

      int trade = 0;
      int shortTrade = 0;
      double tradeLong = 0.0;
      for (RoadLine l : lines) {
         if (l.cls == com.settlements2.core.road.RoadClass.TRADE) {
            trade++;
            // (Under 700 a line had no camp while camps were marked per line, before Waystations.spaced.)
            if (l.length() < 700.0) {
               shortTrade++;
            } else {
               tradeLong += l.length();
            }
         }
      }

      Roads.LOGGER.info("Settlements 2.0: Roads: smoke: trade lines {} ({} under 700, no camp there); {} blocks on the longer ones ({} camps at 1500)", trade,
         shortTrade, (long)tradeLong, (int)(tradeLong / 1500.0));
   }

   /** Whether no town's lots, fields or streets (its shaped margin allowed) lie within `gap` of the box (the smoke's comparison). */
   private static boolean hard(Atlas atlas, double[] b, double gap) {
      double x0 = b[0] - gap;
      double z0 = b[1] - gap;
      double x1 = b[2] + gap;
      double z1 = b[3] + gap;
      for (Atlas.Site site : atlas.forBox(x0, z0, x1, z1)) {
         BuildPlan p;
         try {
            p = PlanService.plan(site);
         } catch (RuntimeException e) {
            continue;
         }

         if (p == null || !p.uses(x0, z0, x1, z1)) {
            continue;
         }

         for (double x = x0; x <= x1; x += 2.0) {
            for (double z = z0; z <= z1; z += 2.0) {
               if (p.ground.covers(x, z)) {
                  byte k = p.ground.kind(x, z);
                  if (k == com.settlements2.core.world.GroundPlan.LOT || k == com.settlements2.core.world.GroundPlan.FARM || k == com.settlements2.core.world.GroundPlan.STREET) {
                     return false;
                  }
               }
            }
         }
      }

      return true;
   }

   /** Whether no town's planned ground (its streets, lots, fields or shaped margin) lies within `gap` of the box. */
   static boolean free(Atlas atlas, double[] b, double gap) {
      double x0 = b[0] - gap;
      double z0 = b[1] - gap;
      double x1 = b[2] + gap;
      double z1 = b[3] + gap;
      for (Atlas.Site site : atlas.forBox(x0, z0, x1, z1)) {
         BuildPlan p;
         try {
            p = PlanService.plan(site);
         } catch (RuntimeException e) {
            // (A town that could not be planned builds nothing.)
            continue;
         }

         if (p != null && p.uses(x0, z0, x1, z1)) {
            return false;
         }
      }

      return true;
   }

   /** The inns and camps saved with the world (Waystations.encode). */
   static final class Store extends net.minecraft.world.level.saveddata.SavedData {
      static final String NAME = "settlements2_roadside";
      static final Factory<Store> FACTORY = new Factory<>(Store::new, (tag, registries) -> {
         Store s = new Store();
         s.data = tag.getLongArray("roadside");
         return s;
      });
      long[] data = new long[0];

      @Override
      public net.minecraft.nbt.CompoundTag save(net.minecraft.nbt.CompoundTag tag, net.minecraft.core.HolderLookup.Provider registries) {
         tag.putLongArray("roadside", this.data);
         return tag;
      }
   }

   static void stop() {
      all = null;
      PlanService.extra(null);
   }

   /** The inns and camps (waited for), or null when there are none (no roads). */
   static All all() {
      CompletableFuture<All> f = all;
      if (f == null) {
         return null;
      }

      try {
         return f.join();
      } catch (RuntimeException e) {
         if (FAILED.getAndIncrement() == 0) {
            Roads.LOGGER.error("Settlements 2.0: Roads: the roadside inns and camps could not be worked out", e);
         }

         return null;
      }
   }

   /** The camps (waited for); none without roads. */
   /** The inns and camps if they are worked out by now, else null (never waits: /s2 roads, 1h.18). */
   static All ready() {
      CompletableFuture<All> f = all;
      return f != null && f.isDone() && !f.isCompletedExceptionally() ? f.join() : null;
   }

   static List<Waystations.Camp> camps() {
      All a = all();
      return a == null ? List.of() : a.camps();
   }

   private static BuildPlan plan(Inn inn) {
      try {
         return inn.plan().join();
      } catch (RuntimeException e) {
         if (FAILED.getAndIncrement() == 0) {
            Roads.LOGGER.error("Settlements 2.0: Roads: a roadside inn at {}, {} could not be planned", (int)inn.site().x(), (int)inn.site().z(), e);
         }

         return null;
      }
   }

   private static BuildPlan plan(Light light) {
      try {
         return light.plan().join();
      } catch (RuntimeException e) {
         if (FAILED.getAndIncrement() == 0) {
            Roads.LOGGER.error("Settlements 2.0: Roads: a lighthouse at {}, {} could not be planned", light.site().x(), light.site().z(), e);
         }

         return null;
      }
   }

   private static BuildPlan plan(Dock dock) {
      try {
         return dock.plan().join();
      } catch (RuntimeException e) {
         if (FAILED.getAndIncrement() == 0) {
            Roads.LOGGER.error("Settlements 2.0: Roads: a roadside dock at {}, {} could not be planned", dock.site().x(), dock.site().z(), e);
         }

         return null;
      }
   }

   private static boolean near(double[] box, double minX, double minZ, double maxX, double maxZ) {
      return box[2] + REACH >= minX && box[0] - REACH <= maxX && box[3] + REACH >= minZ && box[1] - REACH <= maxZ;
   }

   private static final PlanService.Extra EXTRA = new PlanService.Extra() {
      @Override
      public List<BuildPlan> forChunk(int cx, int cz) {
         All a = all();
         if (a == null) {
            return List.of();
         }

         List<BuildPlan> out = new ArrayList<>(1);
         for (Inn inn : a.inns()) {
            if (near(inn.box(), cx * 16.0, cz * 16.0, cx * 16.0 + 15.0, cz * 16.0 + 15.0)) {
               BuildPlan b = plan(inn);
               if (b != null) {
                  out.add(b);
               }
            }
         }

         for (Light light : a.lights()) {
            if (near(light.box(), cx * 16.0, cz * 16.0, cx * 16.0 + 15.0, cz * 16.0 + 15.0)) {
               BuildPlan b = plan(light);
               if (b != null) {
                  out.add(b);
               }
            }
         }

         for (Dock dock : a.docks()) {
            if (near(dock.box(), cx * 16.0, cz * 16.0, cx * 16.0 + 15.0, cz * 16.0 + 15.0)) {
               BuildPlan b = plan(dock);
               if (b != null) {
                  out.add(b);
               }
            }
         }

         return out;
      }

      @Override
      public boolean uses(double minX, double minZ, double maxX, double maxZ) {
         All a = all();
         if (a == null) {
            return false;
         }

         for (Inn inn : a.inns()) {
            if (near(inn.box(), minX, minZ, maxX, maxZ)) {
               BuildPlan b = plan(inn);
               if (b != null && b.uses(minX, minZ, maxX, maxZ)) {
                  return true;
               }
            }
         }

         for (Light light : a.lights()) {
            if (near(light.box(), minX, minZ, maxX, maxZ)) {
               BuildPlan b = plan(light);
               if (b != null && b.uses(minX, minZ, maxX, maxZ)) {
                  return true;
               }
            }
         }

         for (Dock dock : a.docks()) {
            if (near(dock.box(), minX, minZ, maxX, maxZ)) {
               BuildPlan b = plan(dock);
               if (b != null && b.uses(minX, minZ, maxX, maxZ)) {
                  return true;
               }
            }
         }

         return false;
      }
   };

   /**
    * The smoke run (runHoldSmoke): the inn and the camp nearest the middle built (their chunks made), what stands there
    * counted and logged, and each drawn from above into roadside-inn.png and roadside-camp.png beside smoke.png.
    */
   static void smoke(ServerLevel level) {
      All a = all();
      if (a == null) {
         Roads.LOGGER.info("Settlements 2.0: Roads: smoke: roadside: no roads");
         return;
      }

      Inn inn = a.inns().stream().min(java.util.Comparator.comparingDouble(i -> Fast.hypot(i.site().x(), i.site().z()))).orElse(null);
      Waystations.Camp camp = a.camps().stream().min(java.util.Comparator.comparingDouble(c -> Fast.hypot(c.x(), c.z()))).orElse(null);
      if (inn == null || camp == null) {
         Roads.LOGGER.info("Settlements 2.0: Roads: smoke: roadside: {} inns, {} camps in this world", a.inns().size(), a.camps().size());
      }

      if (inn != null) {
         double[] b = inn.box();
         int[] got = look(level, (int)Math.floor(b[0]) - 8, (int)Math.floor(b[1]) - 8, (int)Math.ceil(b[2]) + 8, (int)Math.ceil(b[3]) + 8, "roadside-inn.png");
         double[] foot = inn.site().at(0.0, 0.0);
         BlockState lane = level.getBlockState(new BlockPos((int)Math.floor(foot[0]), com.settlements2.world.ChunkBuilder.groundTop(level, (int)Math.floor(foot[0]),
            (int)Math.floor(foot[1])), (int)Math.floor(foot[1])));
         Roads.LOGGER.info("Settlements 2.0: Roads: smoke: roadside inn at {}, {} (of {}): {} doors, {} beds, {} crops, {} hay, {} bells, {} lanterns; its lane's foot {}",
            (int)inn.site().x(), (int)inn.site().z(), a.inns().size(), got[0], got[1], got[2], got[3], got[4], got[5], lane.getBlock().getDescriptionId());
      }

      if (camp != null) {
         int[] b = camp.box();
         int[] got = look(level, b[0] - 8, b[1] - 8, b[2] + 8, b[3] + 8, "roadside-camp.png");
         Roads.LOGGER.info("Settlements 2.0: Roads: smoke: travellers' camp at {}, {} (of {}): {} campfires, {} wool, {} barrels, {} chests, {} hay", camp.x(), camp.z(),
            a.camps().size(), got[6], got[7], got[8], got[9], got[3]);
      }

      // (1h.7: the lighthouse nearest the middle built, its tower's height over the ground and its door's lane read.)
      Light light = a.lights().stream().min(java.util.Comparator.comparingDouble(l -> Fast.hypot(l.site().x(), l.site().z()))).orElse(null);
      if (light == null) {
         Roads.LOGGER.info("Settlements 2.0: Roads: smoke: no lighthouses in this world");
         return;
      }

      double[] b = light.box();
      int x0 = (int)Math.floor(b[0]) - 8;
      int z0 = (int)Math.floor(b[1]) - 8;
      int x1 = (int)Math.ceil(b[2]) + 8;
      int z1 = (int)Math.ceil(b[3]) + 8;
      // (The ground: a low top round the box's edge, outside the plot (groundTop under a building is its roof); its blocks
      // counted from there up, so a tower's doors are seen under its roof. The lower quarter of the edge's tops, those of
      // chunks not made left out: hold1113h's one such column read the world's floor, "tallest 195".)
      List<Integer> edge = new ArrayList<>();
      for (int x = x0; x <= x1; x++) {
         for (int z = z0; z <= z1; z++) {
            if (x == x0 || x == x1 || z == z0 || z == z1) {
               int t = com.settlements2.world.ChunkBuilder.groundTop(level, x, z);
               if (t > level.getMinBuildHeight() + 1) {
                  edge.add(t);
               }
            }
         }
      }

      java.util.Collections.sort(edge);
      int low = edge.isEmpty() ? level.getSeaLevel() : edge.get(edge.size() / 4);

      int[] got = look(level, x0, z0, x1, z1, "roadside-lighthouse.png", low - 2);
      int tallest = 0;
      for (int x = light.site().x() - 16; x <= light.site().x() + 16; x++) {
         for (int z = light.site().z() - 16; z <= light.site().z() + 16; z++) {
            tallest = Math.max(tallest, level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE, x, z) - 1 - low);
         }
      }

      double[] door = light.site().door();
      BlockState lane = level.getBlockState(new BlockPos((int)Math.floor(door[0]), com.settlements2.world.ChunkBuilder.groundTop(level, (int)Math.floor(door[0]),
         (int)Math.floor(door[1])), (int)Math.floor(door[1])));
      Roads.LOGGER.info("Settlements 2.0: Roads: smoke: lighthouse at {}, {} (of {}, facing the land {}): its tallest {} blocks over the ground, {} doors, {} lanterns;"
         + " its track's start {}", light.site().x(), light.site().z(), a.lights().size(), light.site().way(), tallest, got[0], got[5], lane.getBlock().getDescriptionId());
   }

   /**
    * The box's chunks made, and its blocks counted: doors, beds, crops, hay, bells, lanterns, campfires, wool, barrels,
    * chests; drawn from above (the map's colours, shaded by height) into `name` beside the server.
    */
   private static int[] look(ServerLevel level, int x0, int z0, int x1, int z1, String name) {
      return look(level, x0, z0, x1, z1, name, Integer.MIN_VALUE);
   }

   /** As look above, the blocks counted from `from` up where it is given (not MIN_VALUE), not from each place's top. */
   private static int[] look(ServerLevel level, int x0, int z0, int x1, int z1, String name, int from) {
      for (int cx = Math.floorDiv(x0, 16); cx <= Math.floorDiv(x1, 16); cx++) {
         for (int cz = Math.floorDiv(z0, 16); cz <= Math.floorDiv(z1, 16); cz++) {
            level.getChunk(cx, cz);
         }
      }

      int[] got = new int[10];
      int scale = 4;
      java.awt.image.BufferedImage img = new java.awt.image.BufferedImage((x1 - x0 + 1) * scale, (z1 - z0 + 1) * scale, java.awt.image.BufferedImage.TYPE_INT_RGB);
      BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
      for (int x = x0; x <= x1; x++) {
         for (int z = z0; z <= z1; z++) {
            int top = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.WORLD_SURFACE, x, z) - 1;
            int ground = com.settlements2.world.ChunkBuilder.groundTop(level, x, z);
            for (int y = from == Integer.MIN_VALUE ? ground - 2 : from; y <= top; y++) {
               BlockState s = level.getBlockState(pos.set(x, y, z));
               got[0] += s.getBlock() instanceof net.minecraft.world.level.block.DoorBlock && s.getValue(net.minecraft.world.level.block.DoorBlock.HALF)
                  == net.minecraft.world.level.block.state.properties.DoubleBlockHalf.LOWER ? 1 : 0;
               got[1] += s.getBlock() instanceof net.minecraft.world.level.block.BedBlock && s.getValue(net.minecraft.world.level.block.BedBlock.PART)
                  == net.minecraft.world.level.block.state.properties.BedPart.HEAD ? 1 : 0;
               got[2] += s.getBlock() instanceof net.minecraft.world.level.block.CropBlock ? 1 : 0;
               got[3] += s.is(Blocks.HAY_BLOCK) ? 1 : 0;
               got[4] += s.is(Blocks.BELL) ? 1 : 0;
               got[5] += s.is(Blocks.LANTERN) ? 1 : 0;
               got[6] += s.is(Blocks.CAMPFIRE) ? 1 : 0;
               got[7] += s.is(net.minecraft.tags.BlockTags.WOOL) ? 1 : 0;
               got[8] += s.is(Blocks.BARREL) ? 1 : 0;
               got[9] += s.is(Blocks.CHEST) ? 1 : 0;
            }

            BlockState s = level.getBlockState(pos.set(x, top, z));
            int rgb = s.getMapColor(level, pos).col;
            double shade = 0.75 + Math.max(-0.2, Math.min(0.25, (top - ground) * 0.03 + ((x + z) % 2 == 0 ? 0.0 : 0.02)));
            int r = Math.min(255, (int)((rgb >> 16 & 255) * shade));
            int g = Math.min(255, (int)((rgb >> 8 & 255) * shade));
            int bl = Math.min(255, (int)((rgb & 255) * shade));
            for (int i = 0; i < scale; i++) {
               for (int j = 0; j < scale; j++) {
                  img.setRGB((x - x0) * scale + i, (z - z0) * scale + j, r << 16 | g << 8 | bl);
               }
            }
         }
      }

      try {
         javax.imageio.ImageIO.write(img, "png", level.getServer().getServerDirectory().resolve(name).toFile());
      } catch (java.io.IOException e) {
         Roads.LOGGER.warn("Settlements 2.0: Roads: smoke: {} not written: {}", name, e.toString());
      }

      return got;
   }
}
