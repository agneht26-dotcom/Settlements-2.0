/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.world;

import com.settlements2.core.world.BuildPlan;
import com.settlements2.core.world.ChunkWork;
import com.settlements2.core.world.Material;
import com.settlements2.core.world.RealGround;
import com.settlements2.core.world.Style;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * Builds a settlement's share of a chunk as the world generates it (1.0's TownBuilder ground shaping, applied to the
 * planner's {@link ChunkWork}): each column cut down or built up to its planned height, the land's own surface kept
 * where the plan says so; trees standing on cut ground, or reaching over the town, cleared whole (M4-11); then the
 * walls, towers, markers, lamps and bridges. The ground is read as the top solid block, logs, leaves, plants and snow
 * not counted (M4-6).
 */
public final class ChunkBuilder {
   /** Block updates sent to clients, no neighbour updates (worldgen). */
   private static final int FLAGS = 2 | 16;

   private ChunkBuilder() {
   }

   /** The chunk's land as generated: the top solid block, and whether water stands over it. */
   public static RealGround real(WorldGenLevel level) {
      return new RealGround() {
         @Override
         public int ground(int x, int z) {
            return groundTop(level, x, z);
         }

         @Override
         public boolean water(int x, int z) {
            return !level.getFluidState(new BlockPos(x, groundTop(level, x, z) + 1, z)).isEmpty();
         }

         @Override
         public boolean river(int x, int z) {
            BlockPos above = new BlockPos(x, groundTop(level, x, z) + 1, z);
            return !level.getFluidState(above).isEmpty() && level.getBiome(above).is(net.minecraft.tags.BiomeTags.IS_RIVER);
         }
      };
   }

   public static void build(WorldGenLevel level, BuildPlan plan, int cx, int cz) {
      ChunkWork work = plan.chunk(cx, cz, real(level));
      if (work.isEmpty()) {
         return;
      }

      Palette palette = Palette.of(plan.style);
      // (A desert castle in plain sandstone, as the desert's own structures, whatever the town's walls are: the 26th list's
      // 0x.23, "the desert castle should also use normal sandstone for the primary block palette"; its trim red brick, the
      // user's word of 2026-10-28; castle land kept by column.)
      Palette castle = Palette.castle(plan.style);
      java.util.Map<Long, Boolean> land = new java.util.HashMap<>();
      BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
      boolean wildGround = pillager(plan);
      for (ChunkWork.Column c : work.columns) {
         shape(level, c, pos, palette, plan, wildGround);
      }

      // (The castles from their NBT (CastlePieces) on the shaped ground, before the blocks: the roofing chosen for the
      // town is laid over them.)
      for (ChunkWork.CastlePiece p : work.castles) {
         long t = System.nanoTime();
         try {
            CastlePieces.place(level, p, cx, cz, plan);
         } catch (RuntimeException e) {
            com.settlements2.Settlements2.LOGGER.warn("Settlements 2: could not set castle {} at {}, {}, {}", p.id(), p.x(), p.y(), p.z(), e);
         }

         CastlePieces.timed(System.nanoTime() - t);
      }

      java.util.List<ChunkWork.Block> pods = new java.util.ArrayList<>();
      // What this build has placed: a log of its own (a house's post, a palisade's stake, a gate's frame) is never
      // taken for a tree when another block goes in its place (user, 2026-10-14: "some gates still have ... pillar
      // shaped hole in them": a portcullis on a gate frame's log felled the whole frame as a tree; palisades holed).
      it.unimi.dsi.fastutil.longs.LongOpenHashSet placed = new it.unimi.dsi.fastutil.longs.LongOpenHashSet();
      for (ChunkWork.Block b : work.blocks) {
         Palette by = castle == palette || !land.computeIfAbsent(((long)b.x() << 32) ^ (b.z() & 0xffffffffL), k -> plan.castleLand(b.x(), b.z()))
            ? palette : castle;
         BlockState state = by.block(b.material(), b.shape(), b.facing(), b.x(), b.y(), b.z());
         BlockState was = level.getBlockState(pos.set(b.x(), b.y(), b.z()));
         // A crop only where it can stand: on its field's ploughed ground (the light it needs is not worked out yet
         // while the world generates, so that is not asked); a bush or a cactus by its own rule (room round a cactus).
         if (b.material() == Material.CROP) {
            int crop = b.facing() & 15;
            if (crop == Material.CROP_COCOA) {
               pods.add(b); // after their posts
               continue;
            }

            boolean stands = crop == Material.CROP_FRUIT || crop == Material.CROP_HIVE || crop == Material.CROP_COCOA_POST
               || (crop == Material.CROP_BUSH || crop == Material.CROP_FLOWER || crop == Material.CROP_SAPLING || crop == Material.CROP_MEADOW
               ? state.canSurvive(level, pos)
               : level.getBlockState(pos.below()).is(Blocks.FARMLAND));
            if (!stands) {
               continue;
            }
         }

         // Into water only what is built to stand in it (bridges, docks), or what stands on ground the plan filled in.
         if (!was.getFluidState().isEmpty() && b.material() != Material.BRIDGE && b.material() != Material.BRIDGE_RAIL && b.material() != Material.DOCK
            && b.material() != Material.DOCK_POST && b.material() != Material.WRECK && b.material() != Material.LADDER
            && !level.getFluidState(pos.below()).isEmpty()) {
            continue;
         }

         // (A dock pile's ladder in the water stays wet: 1h.25.)
         if (b.material() == Material.LADDER && was.getFluidState().isSource()) {
            state = state.setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.WATERLOGGED, true);
         }

         if (was.is(BlockTags.LOGS) && !placed.contains(pos.asLong())) {
            removeTree(level, pos.immutable(), plan);
         }

         level.setBlock(pos.set(b.x(), b.y(), b.z()), state, FLAGS);
         placed.add(pos.asLong());
         if (b.material() == Material.SUPPLY_CHEST) {
            supplies(level, pos);
         } else if (b.material() == Material.OMINOUS_BANNER) {
            ominous(level, pos);
         }

         // (A castle treasury's barrels hold its treasure as its chests do; every other barrel in a castle holds food, the
         // 26th list's 0x.27.)
         boolean treasury = b.material() == Material.BARREL && b.facing() >= 0 && (b.facing() >> 2 & 15) == Material.LOOT_TREASURY;
         int tier = b.facing() >> 2 & 15;
         if (treasury || b.material() == Material.LOOT_CHEST && b.facing() >= 0 && (tier == Material.LOOT_TREASURY || tier == Material.LOOT_RECORDS)) {
            Treasure.fill(level, pos, tier, plan); // by the town's place (Castles v2 S4f3, the user's pick CR-33)
         } else if (b.material() == Material.LOOT_CHEST) {
            loot(level, pos, b.facing() >> 2);
         } else if (b.material() == Material.BARREL && plan.castleLand(b.x(), b.z())) {
            food(level, pos);
         } else if (state.is(net.minecraft.world.level.block.Blocks.BEEHIVE)) {
            bees(level, pos);
         }

         // Fences, walls and bars join their neighbours once the chunk is finished (user, 2026-10-13: "fences placed on
         // wall top is not autoconnecting till i place or break one of them"): no updates are sent while generating.
         if (state.getBlock() instanceof net.minecraft.world.level.block.CrossCollisionBlock
            || state.getBlock() instanceof net.minecraft.world.level.block.WallBlock) {
            level.getChunk(pos).markPosForPostprocessing(pos);
         }
      }

      // Cocoa pods, once their posts stand: only in the air beside a jungle log.
      for (ChunkWork.Block b : pods) {
         BlockState state = palette.block(b.material(), b.shape(), b.facing(), b.x(), b.y(), b.z());
         if (level.getBlockState(pos.set(b.x(), b.y(), b.z())).isAir() && state.canSurvive(level, pos)) {
            level.setBlock(pos, state, FLAGS);
         }
      }

      // The sign posts, last (nothing else stands on them).
      for (ChunkWork.Sign sign : work.signs) {
         Signs.place(level, sign);
      }

      // The buildings' name boards, on the walls they hang from.
      for (ChunkWork.Board board : work.boards) {
         Signs.board(level, board);
      }

      // The bandits' and pirates' maps (M8): a token in the chief's chest, made a map when first opened (TreasureMaps).
      for (ChunkWork.TreasureMap m : work.maps) {
         if (level.getBlockEntity(pos.set(m.x(), m.y(), m.z())) instanceof net.minecraft.world.level.block.entity.ChestBlockEntity chest) {
            chest.setItem(13, TreasureMaps.token(m));
         }
      }

      // Structure templates (the outposts' watchtower, P-4): their part in this chunk.
      for (ChunkWork.Template t : work.templates) {
         try {
            template(level, t, cx, cz, plan.style.walls());
         } catch (RuntimeException e) {
            com.settlements2.Settlements2.LOGGER.warn("Settlements 2: could not set {} at {}, {}, {}", t.id(), t.x(), t.y(), t.z(), e);
         }
      }

      // The decorations' paintings, item frames and armour stands (D-1 to D-3), once the walls stand.
      for (ChunkWork.Thing thing : work.things) {
         try {
            Things.place(level, thing);
         } catch (RuntimeException e) {
            com.settlements2.Settlements2.LOGGER.warn("Settlements 2: could not set a decoration at {}, {}, {}", thing.x(), thing.y(), thing.z(), e);
         }
      }

      // The planted trees, real Minecraft trees (1f.16), once all else of the chunk stands: their blocks kept out of it.
      for (ChunkWork.Tree t : work.trees) {
         VanillaTrees.place(level, t, plan.style.climate(), cx, cz);
      }

      // Last, the tops of two-block plants whose lower half was dug away or built over (0w.66, the user's screenshot
      // "floating grass in pillager citadel settlement": tall grass standing on the edges of stepped streets).
      loneTops(level, cx, cz, pos);
      // (The smoke's check of the castles laid from their NBT against the old way.)
      for (ChunkWork.CastlePiece p : work.castles) {
         if (p.check() != null) {
            CastlePieces.check(level, p, castle, cx, cz);
         }
      }
   }

   /**
    * The upper halves of tall grass, large ferns, tall flowers and tall seagrass in chunk cx, cz left without their lower
    * half (no block updates while the world generates, so nothing else takes them away): air, or water where they stood
    * in it. Each column from its top down 32 blocks.
    */
   private static void loneTops(WorldGenLevel level, int cx, int cz, BlockPos.MutableBlockPos pos) {
      for (int x = cx * 16; x < cx * 16 + 16; x++) {
         for (int z = cz * 16; z < cz * 16 + 16; z++) {
            int top = level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z);
            for (int y = top; y >= top - 32 && y > level.getMinBuildHeight(); y--) {
               BlockState s = level.getBlockState(pos.set(x, y, z));
               if (s.getBlock() instanceof net.minecraft.world.level.block.DoublePlantBlock
                  && s.getValue(net.minecraft.world.level.block.DoublePlantBlock.HALF) == net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER
                  && !level.getBlockState(pos.set(x, y - 1, z)).is(s.getBlock())) {
                  level.setBlock(pos.set(x, y, z), s.getFluidState().isEmpty() ? Blocks.AIR.defaultBlockState() : Blocks.WATER.defaultBlockState(), FLAGS);
               }
            }
         }
      }
   }

   /** One column cut down or built up to its planned height (1.0's shapeTo). */
   /**
    * A watchtower's supply chest (user, 2026-10-14: "a chest with spyglass and supplies like arrows and bread"): a
    * spyglass, two to three dozen arrows and six to eleven loaves, by the chest's place.
    */
   /**
    * A dock house's piles (DockSlips.MARK): each solid block of its bottom layer `y` inside the chunk box carried down
    * through the water (or air) under it to the bed, so its posts stand on the bottom.
    */
   private static void piles(WorldGenLevel level, net.minecraft.world.level.levelgen.structure.BoundingBox placed,
      net.minecraft.world.level.levelgen.structure.BoundingBox box, int y) {
      for (int x = Math.max(placed.minX(), box.minX()); x <= Math.min(placed.maxX(), box.maxX()); x++) {
         for (int z = Math.max(placed.minZ(), box.minZ()); z <= Math.min(placed.maxZ(), box.maxZ()); z++) {
            BlockPos top = new BlockPos(x, y, z);
            BlockState b = level.getBlockState(top);
            if (!b.isSolidRender(level, top)) {
               continue;
            }

            for (int k = y - 1; k > level.getMinBuildHeight(); k--) {
               BlockPos at = new BlockPos(x, k, z);
               BlockState s = level.getBlockState(at);
               if (!s.isAir() && !s.is(Blocks.WATER) && !s.canBeReplaced()) {
                  break;
               }

               level.setBlock(at, b, 2);
            }
         }
      }
   }

   /**
    * A template's part in chunk cx, cz (P-4: the vanilla watchtower), turned about its middle, its jigsaw blocks made
    * what they stand for, no entities (the user: "Empty until M9"); its chests filled with the outposts' loot (tier 1).
    */
   private static void template(WorldGenLevel level, ChunkWork.Template t, int cx, int cz, int walls) {
      // (A prebuilt one in the rich palette carries Prebuilt.RICH after its id: RichPalette.)
      // (A ship by the docks carries Ships.TOWN and the town's colour, or Ships.PIRATE, after its id: ShipTemplates.)
      String raw = t.id();
      int town = -1;
      boolean ship = false;
      int mark = raw.indexOf(com.settlements2.core.world.Ships.TOWN);
      if (mark >= 0) {
         ship = true;
         town = Integer.parseInt(raw.substring(mark + com.settlements2.core.world.Ships.TOWN.length()));
         raw = raw.substring(0, mark);
      } else if (raw.endsWith(com.settlements2.core.world.Ships.PIRATE)) {
         ship = true;
         raw = raw.substring(0, raw.length() - com.settlements2.core.world.Ships.PIRATE.length());
      }

      // (A dock house carries DockSlips.MARK and the town's colour: recoloured, its piles carried down to the bed.)
      boolean dock = false;
      int dockMark = raw.indexOf(com.settlements2.core.world.DockSlips.MARK);
      if (dockMark >= 0) {
         dock = true;
         town = Integer.parseInt(raw.substring(dockMark + com.settlements2.core.world.DockSlips.MARK.length()));
         raw = raw.substring(0, dockMark);
      }

      // (A pillagers' one in a pirates' cove carries Prebuilt.COVE last: PirateLook.)
      boolean cove = raw.endsWith(com.settlements2.core.world.Prebuilt.COVE);
      if (cove) {
         raw = raw.substring(0, raw.length() - com.settlements2.core.world.Prebuilt.COVE.length());
      }

      // (One inside a town's walls carries Prebuilt.TOWN next: TownLook, there only; 2026-11-10.)
      boolean townLook = raw.endsWith(com.settlements2.core.world.Prebuilt.TOWN);
      if (townLook) {
         raw = raw.substring(0, raw.length() - com.settlements2.core.world.Prebuilt.TOWN.length());
      }

      // (Or Prebuilt.VILLAGE there: the houses' roof of a village, a hamlet or an inn, RoofLookProcessor.)
      boolean villageLook = raw.endsWith(com.settlements2.core.world.Prebuilt.VILLAGE);
      if (villageLook) {
         raw = raw.substring(0, raw.length() - com.settlements2.core.world.Prebuilt.VILLAGE.length());
      }

      boolean walledLook = raw.endsWith(com.settlements2.core.world.Prebuilt.WALLED);
      if (walledLook) {
         raw = raw.substring(0, raw.length() - com.settlements2.core.world.Prebuilt.WALLED.length());
      }

      boolean rich = raw.endsWith(com.settlements2.core.world.Prebuilt.RICH);
      String id = rich ? raw.substring(0, raw.length() - com.settlements2.core.world.Prebuilt.RICH.length()) : raw;
      var found = level.getLevel().getStructureManager().get(net.minecraft.resources.ResourceLocation.parse(id));
      if (found.isEmpty()) {
         com.settlements2.Settlements2.LOGGER.warn("Settlements 2: no template {} for {} at {}, {}", id, t.id(), t.x(), t.z());
         return;
      }

      var template = found.get();
      int half = t.size() / 2;
      var box = new net.minecraft.world.level.levelgen.structure.BoundingBox(cx * 16, level.getMinBuildHeight(), cz * 16, cx * 16 + 15,
         level.getMaxBuildHeight(), cz * 16 + 15);
      if (t.prebuilt()) {
         // A prebuilt landmark (Prebuilt): turned about its own corner, set from where that corner lands so the turned box's
         // lowest corner is t's; its chests, books, item frames and armour stands as ChatGPT made them.
         var size = template.getSize();
         int r = t.rotation() & 3;
         int ax = t.x() + (r == 1 ? size.getZ() - 1 : r == 2 ? size.getX() - 1 : 0);
         int az = t.z() + (r == 2 ? size.getZ() - 1 : r == 3 ? size.getX() - 1 : 0);
         var settings = new net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings()
            .setRotation(net.minecraft.world.level.block.Rotation.values()[r])
            .setRotationPivot(BlockPos.ZERO)
            .setBoundingBox(box)
            .setIgnoreEntities(false)
            .setKnownShape(true)
            .addProcessor(LitCandles.INSTANCE)
            .addProcessor(FrameAnchors.INSTANCE)
            .addProcessor(TradeSigns.INSTANCE);
         if (rich) {
            settings.addProcessor(new RichPalette(template, id.endsWith("_cold") ? "cold" : id.endsWith("_hot") ? "hot" : "normal"));
         }
         if (town >= 0) {
            settings.addProcessor(new ShipTemplates.Town(town, dock));
         }
         if (cove) {
            settings.addProcessor(new PirateLook(id.endsWith("_cold") ? "cold" : id.endsWith("_hot") ? "hot" : "normal"));
         }
         // (ChatGPT's own town landmarks in the town wall's stone, weathered, their floors laid by room: 1a.7, TownLook; only
         // inside a town's walls since 2026-11-10, the user: villages and hamlets keep the templates' own look.)
         // (Its roof the houses' roof there, before the stone is changed: 1j.10, 1j.13, RoofLook.)
         if ((townLook || villageLook || walledLook) && !rich && com.settlements2.core.world.RoofLook.applies(id)) {
            settings.addProcessor(new RoofLookProcessor(id, villageLook ? com.settlements2.core.world.RoofLook.Mode.VILLAGE : com.settlements2.core.world.RoofLook.Mode.TOWN));
         }
         if (townLook && !rich && TownLook.applies(id, walls)) {
            settings.addProcessor(new TownLook(id, walls, net.minecraft.world.level.block.Rotation.values()[r]));
         }
         BlockPos at = new BlockPos(ax, t.y(), az);
         template.placeInWorld(level, at, at, settings, net.minecraft.util.RandomSource.create(t.x() * 341873128712L ^ t.z() * 132897987541L), 2);
         joinUp(level, template.getBoundingBox(settings, at), box);
         // (A tree farm's plots grown: cherries, azaleas, the biome's trees and its own wood; 1a.12, 1a.1.)
         if (TreeFarms.is(id)) {
            try {
               TreeFarms.grow(level, template, net.minecraft.world.level.block.Rotation.values()[r], at, box,
                  id.endsWith("_cold") ? com.settlements2.core.world.Style.Climate.COLD
                     : id.endsWith("_hot") ? com.settlements2.core.world.Style.Climate.HOT : com.settlements2.core.world.Style.Climate.TEMPERATE, cx, cz);
            } catch (RuntimeException e) {
               com.settlements2.Settlements2.LOGGER.warn("Settlements 2: could not grow the tree farm {} at {}, {}", id, t.x(), t.z(), e);
            }
         }
         if (ship) {
            ShipTemplates.pump(level, id, template, settings, at, box);
         }
         if (town >= 0 && !dock) {
            ShipTemplates.cargo(level, template, settings, at, box);
         }
         if (dock) {
            piles(level, template.getBoundingBox(settings, at), box, t.y());
         }
         return;
      }
      var settings = new net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings()
         .setRotation(net.minecraft.world.level.block.Rotation.values()[t.rotation() & 3])
         .setRotationPivot(new BlockPos(half, 0, half))
         .setBoundingBox(box)
         .setIgnoreEntities(true)
         .addProcessor(net.minecraft.world.level.levelgen.structure.templatesystem.JigsawReplacementProcessor.INSTANCE)
         .addProcessor(LitCandles.INSTANCE);
      BlockPos at = new BlockPos(t.x(), t.y(), t.z());
      template.placeInWorld(level, at, at, settings, net.minecraft.util.RandomSource.create(t.x() * 341873128712L ^ t.z() * 132897987541L), 2);
      joinUp(level, template.getBoundingBox(settings, at), box);
      // (Our own loot by tier, the user's answer of 2026-10-15, in place of the vanilla table's.)
      BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
      for (int x = Math.max(t.x(), cx * 16); x <= Math.min(t.x() + t.size() - 1, cx * 16 + 15); x++) {
         for (int z = Math.max(t.z(), cz * 16); z <= Math.min(t.z() + t.size() - 1, cz * 16 + 15); z++) {
            for (int y = t.y(); y < t.y() + 32; y++) {
               if (level.getBlockEntity(p.set(x, y, z)) instanceof net.minecraft.world.level.block.entity.ChestBlockEntity chest) {
                  chest.setLootTable(null);
                  loot(level, p.immutable(), 1);
               }
            }
         }
      }
   }

   /**
    * A template's fences, walls, iron bars and glass panes in this chunk's part of `placed` (`chunk`) set to join their
    * neighbours once the chunk is finished, as our own blocks are: a prebuilt one keeps the states it was saved with
    * (setKnownShape), and Gemini's and the vanilla watchtower's were saved standing alone (LIST-34's 1f.18, 1f.23, 1f.31,
    * 1f.33: "fence walls not connecting to the nearby fence walls on pillager and pirate structures").
    */
   private static void joinUp(WorldGenLevel level, net.minecraft.world.level.levelgen.structure.BoundingBox placed,
      net.minecraft.world.level.levelgen.structure.BoundingBox chunk) {
      if (!placed.intersects(chunk)) {
         return;
      }

      BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
      for (int x = Math.max(placed.minX(), chunk.minX()); x <= Math.min(placed.maxX(), chunk.maxX()); x++) {
         for (int z = Math.max(placed.minZ(), chunk.minZ()); z <= Math.min(placed.maxZ(), chunk.maxZ()); z++) {
            for (int y = Math.max(placed.minY(), level.getMinBuildHeight()); y <= Math.min(placed.maxY(), level.getMaxBuildHeight() - 1); y++) {
               BlockState state = level.getBlockState(p.set(x, y, z));
               if (state.getBlock() instanceof net.minecraft.world.level.block.CrossCollisionBlock
                  || state.getBlock() instanceof net.minecraft.world.level.block.WallBlock) {
                  level.getChunk(p).markPosForPostprocessing(p);
               }
            }
         }
      }
   }

   /** A pillagers' palisade's banner (1.0's Life.ominousBanner): the raid captain's pattern on the white banner. */
   public static void ominous(WorldGenLevel level, BlockPos pos) {
      if (level.getBlockEntity(pos) instanceof net.minecraft.world.level.block.entity.BannerBlockEntity banner) {
         net.minecraft.world.item.ItemStack stack = net.minecraft.world.entity.raid.Raid.getLeaderBannerInstance(
            level.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.BANNER_PATTERN));
         banner.fromItem(stack, net.minecraft.world.item.DyeColor.WHITE);
      }
   }

   /**
    * A pillagers' camp's chest (M8; the user, 2026-10-15: "Our own by tier"): by the camp's tier (0 a scout camp), arrows
    * and bread, a few emeralds and iron nuggets, a crossbow in one camp in three; by the chest's place. A castle crypt's
    * (LOOT_CRYPT): its grave goods. (A castle treasury's chests are Treasure's.)
    */
   static void loot(WorldGenLevel level, BlockPos pos, int tier) {
      if (level.getBlockEntity(pos) instanceof net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity chest) {
         int roll = Math.floorMod(pos.getX() * 31 + pos.getZ() * 17 + pos.getY(), 60);
         if (tier == Material.LOOT_CRYPT) {
            // A castle crypt's grave goods (step E3): bones, a few gold nuggets, candles, now and then an old sword or helm.
            chest.setItem(4, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.BONE, 3 + roll % 6));
            chest.setItem(12, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.GOLD_NUGGET, 2 + roll % 7));
            chest.setItem(20, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.CANDLE, 1 + roll % 3));
            if (roll % 3 == 0) {
               net.minecraft.world.item.ItemStack sword = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.IRON_SWORD);
               sword.setDamageValue(sword.getMaxDamage() * 2 / 3);
               chest.setItem(13, sword);
            }

            if (roll % 4 == 1) {
               net.minecraft.world.item.ItemStack helm = new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.IRON_HELMET);
               helm.setDamageValue(helm.getMaxDamage() / 2);
               chest.setItem(15, helm);
            }

            return;
         }

         int more = tier + 1;
         chest.setItem(2, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.ARROW, Math.min(64, (8 + roll % 13) * more)));
         chest.setItem(6, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.BREAD, Math.min(64, (2 + roll % 4) * more)));
         chest.setItem(11, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.EMERALD, Math.min(64, (1 + roll % 3) * more)));
         chest.setItem(15, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.IRON_NUGGET, Math.min(64, (3 + roll % 7) * more)));
         if (roll % 3 == 0) {
            chest.setItem(13, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.CROSSBOW));
         }
      }
   }

   /**
    * A castle's barrel of food (the 26th list's 0x.27, "all the barrels should contain some food items aswell, like fis,
    * bread, and ocassional golden apple"): bread and cooked fish in each, apples in half of them, baked potatoes or
    * carrots in a third, a golden apple in about one in sixteen; by the barrel's place, so neighbouring chunks agree.
    */
   public static void food(WorldGenLevel level, BlockPos pos) {
      if (level.getBlockEntity(pos) instanceof net.minecraft.world.level.block.entity.RandomizableContainerBlockEntity barrel) {
         int roll = Math.floorMod(pos.getX() * 31 + pos.getZ() * 17 + pos.getY() * 7, 96);
         barrel.setItem(4, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.BREAD, 3 + roll % 8));
         barrel.setItem(10, new net.minecraft.world.item.ItemStack(roll % 2 == 0 ? net.minecraft.world.item.Items.COOKED_COD
            : net.minecraft.world.item.Items.COOKED_SALMON, 2 + roll % 5));
         if (roll % 2 == 1) {
            barrel.setItem(16, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.APPLE, 2 + roll % 4));
         }

         if (roll % 3 == 0) {
            barrel.setItem(22, new net.minecraft.world.item.ItemStack(roll % 6 == 0 ? net.minecraft.world.item.Items.BAKED_POTATO
               : net.minecraft.world.item.Items.CARROT, 3 + roll % 6));
         }

         if (roll % 16 == 5) {
            barrel.setItem(13, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.GOLDEN_APPLE));
         }
      }
   }

   /**
    * A hive's bees (the user's 0q.33, "bees in the beehives"): two or three inside, by the hive's place, as the world's own
    * hives on trees are given theirs; they come out by day to the flowers round them.
    */
   private static void bees(WorldGenLevel level, BlockPos pos) {
      if (level.getBlockEntity(pos) instanceof net.minecraft.world.level.block.entity.BeehiveBlockEntity hive && hive.isEmpty()) {
         int roll = Math.floorMod(pos.getX() * 31 + pos.getZ() * 17 + pos.getY() * 7, 600);
         for (int k = 0; k < 2 + roll % 2; k++) {
            hive.storeBee(net.minecraft.world.level.block.entity.BeehiveBlockEntity.Occupant.create((roll + k * 211) % 599));
         }
      }
   }

   static void supplies(WorldGenLevel level, BlockPos pos) {
      if (level.getBlockEntity(pos) instanceof net.minecraft.world.level.block.entity.ChestBlockEntity chest) {
         int roll = Math.floorMod(pos.getX() * 31 + pos.getZ() * 17 + pos.getY(), 12);
         chest.setItem(4, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.SPYGLASS));
         chest.setItem(11, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.ARROW, 24 + roll));
         chest.setItem(13, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.ARROW, 12));
         chest.setItem(15, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.BREAD, 6 + roll % 6));
      }
   }

   private static void shape(WorldGenLevel level, ChunkWork.Column c, BlockPos.MutableBlockPos pos, Palette palette, BuildPlan plan,
      boolean pillager) {
      int x = c.x();
      int z = c.z();
      int ground = groundTop(level, x, z);
      int target = c.y();
      // Sea ice and icebergs are left alone, as the water under them is (the user's 31st list, 1c.19, "dont replace the
      // frozen ocean ice with dirt": a cold town's edge dressing had turned an iceberg's top and steps to dirt). A frozen
      // pond the plan fills under the town is still filled, as before.
      if (onWater(level, x, ground, z, pos) && (!c.fill() || level.getBiome(pos.set(x, ground, z)).is(net.minecraft.tags.BiomeTags.IS_OCEAN)
         || level.getBiome(pos).is(net.minecraft.tags.BiomeTags.IS_RIVER))) {
         return;
      }

      if (!level.getFluidState(pos.set(x, ground + 1, z)).isEmpty()) {
         if (!c.fill()) {
            return; // water is left alone, unless the plan fills it in (a pond or shallow shore under the town)
         }

         // A river is never filled, even where the plan read the land as dry (user, 2026-10-13: settlements must not
         // stop Free TerraForged's rivers): it keeps flowing through the town, and nothing is built in it.
         if (level.getBiome(pos.set(x, ground + 1, z)).is(net.minecraft.tags.BiomeTags.IS_RIVER)) {
            return;
         }

         // Any water left above the new ground goes (no updates are sent, so the water round it stays put).
         for (int y = target + 1; y <= target + 16 && !level.getFluidState(pos.set(x, y, z)).isEmpty(); y++) {
            level.setBlock(pos, Blocks.AIR.defaultBlockState(), FLAGS);
         }
      }

      BlockState old = level.getBlockState(pos.set(x, ground, z));
      boolean snowy = level.getBlockState(pos.set(x, ground + 1, z)).is(Blocks.SNOW);
      BlockState surface;
      // (A pillagers' site's grass is the biome's own ground, docs/PILLAGERS-REDESIGN.md and 0s.20: "no grass in the
      // badlands"; red sand or terracotta there, podzol in a taiga; the palette's grass where the top was bare stone.)
      boolean wild = c.top() == Material.GRASS && pillager;
      if (c.top() == Material.NATURAL || wild) {
         // (Ground cut down through a desert's smooth sandstone ridges: sand on top, as round it.)
         surface = old.is(Blocks.SMOOTH_SANDSTONE) || old.is(Blocks.CUT_SANDSTONE) ? Blocks.SAND.defaultBlockState()
            : old.is(Blocks.SMOOTH_RED_SANDSTONE) || old.is(Blocks.CUT_RED_SANDSTONE) ? Blocks.RED_SAND.defaultBlockState()
            : naturalGround(old) && !old.is(Blocks.STONE) && !old.is(Blocks.DEEPSLATE) ? old
            : wild ? palette.block(Material.GRASS) : Blocks.GRASS_BLOCK.defaultBlockState();
      } else {
         surface = palette.block(c.top());
      }

      // Sand under sand (user, 2026-10-14: no sandstone "for terrain smoothing"), deeper stone.
      BlockState fill = surface.is(Blocks.RED_SAND) ? Blocks.RED_SAND.defaultBlockState()
         : surface.is(BlockTags.SAND) ? Blocks.SAND.defaultBlockState() : Blocks.DIRT.defaultBlockState();
      // Trees on this column go whole: on cut ground they would float, over a street or a pad they are in the way.
      for (int y = ground + 1; y <= Math.max(ground, target) + 12; y++) {
         BlockState s = level.getBlockState(pos.set(x, y, z));
         if (s.is(BlockTags.LOGS) || s.is(BlockTags.LEAVES)) {
            removeTree(level, pos.immutable(), plan);
         }
      }

      if (ground > target) {
         for (int y = ground + 2; y > target; y--) {
            BlockState s = level.getBlockState(pos.set(x, y, z));
            if (!s.isAir() && (clearable(s) || s.is(Blocks.WATER) || s.is(Blocks.LAVA) || s.is(Blocks.ICE))) {
               level.setBlock(pos, Blocks.AIR.defaultBlockState(), FLAGS);
            }
         }

         level.setBlock(pos.set(x, target, z), surface, FLAGS);
      } else {
         BlockState plant = level.getBlockState(pos.set(x, ground + 1, z));
         if (!plant.isAir() && plant.canBeReplaced() && plant.getFluidState().isEmpty()) {
            level.setBlock(pos, Blocks.AIR.defaultBlockState(), FLAGS);
         }

         for (int y = ground; y <= target; y++) {
            BlockState here = level.getBlockState(pos.set(x, y, z));
            if (y == ground ? naturalGround(here) || here.isAir() : replaceable(here)) {
               level.setBlock(pos, y == target ? surface : target - y > 4 ? Blocks.STONE.defaultBlockState() : fill, FLAGS);
            }
         }
      }

      // A paved square, a street or a path is kept off snow from now on (1h.13, 1k.11: NoSnow, BiomeSnowMixin); the coarse
      // dirt too, a third of every village's, hamlet's and pillagers' path (1j.8), the trodden yards with it (the user's list
      // of 2026-11-19, 1m.41: "there shouldnt be any snow blocks on top of settlement paths"; a dirt path holds no snow).
      if (c.top().snowFree() || c.top() == Material.YARD_COARSE) {
         NoSnow.mark(x, z);
      }

      // Nothing growing on paving, foundations and paths.
      if (c.top() != Material.NATURAL && c.top() != Material.GRASS) {
         BlockState above = level.getBlockState(pos.set(x, target + 1, z));
         if (!above.isAir() && above.canBeReplaced() && above.getFluidState().isEmpty()) {
            level.setBlock(pos, Blocks.AIR.defaultBlockState(), FLAGS);
         }
      } else if (snowy && level.getBlockState(pos.set(x, target + 1, z)).isAir()) {
         level.setBlock(pos.set(x, target + 1, z), Blocks.SNOW.defaultBlockState(), FLAGS);
      }

      // Cave mouths and hollows just under the new ground: filled (earth, deeper stone), so nothing stands over a hole.
      for (int y = target - 1; y >= target - 12; y--) {
         BlockState here = level.getBlockState(pos.set(x, y, z));
         if (here.isAir() || here.is(Blocks.CAVE_AIR)) {
            level.setBlock(pos, y >= target - 3 ? fill : Blocks.STONE.defaultBlockState(), FLAGS);
         }
      }
   }

   /**
    * Y of the top block of the ground: from the top down, past air, water, logs, leaves, plants, snow layers and
    * mushroom blocks (M4-6: trees are not ground).
    */
   /**
    * Whether a column's top is ice standing on water: sea ice, or an iceberg (packed and blue ice, its snow cap) in the
    * sea, down through the ice to water, or any ice in an ocean (an iceberg resting on a shallow sea's floor) (1c.19).
    * Snow and ice on land end on earth or stone.
    */
   static boolean onWater(LevelAccessor level, int x, int ground, int z, BlockPos.MutableBlockPos pos) {
      int y = ground;
      while (y > level.getMinBuildHeight() && ground - y < 96 && icy(level.getBlockState(pos.set(x, y, z)))) {
         y--;
      }

      return y < ground && (!level.getFluidState(pos.set(x, y, z)).isEmpty() || level.getBiome(pos.set(x, ground, z)).is(net.minecraft.tags.BiomeTags.IS_OCEAN));
   }

   /** Ice of any kind, and the snow blocks capping an iceberg. */
   private static boolean icy(BlockState state) {
      return state.is(Blocks.ICE) || state.is(Blocks.PACKED_ICE) || state.is(Blocks.BLUE_ICE) || state.is(Blocks.SNOW_BLOCK) || state.is(Blocks.POWDER_SNOW);
   }

   public static int groundTop(LevelAccessor level, int x, int z) {
      BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
      int y = Math.max(level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z)) - 1;
      while (y > level.getMinBuildHeight()) {
         BlockState s = level.getBlockState(pos.set(x, y, z));
         if (!s.isAir() && s.getFluidState().isEmpty() && !s.is(BlockTags.LOGS) && !s.is(BlockTags.LEAVES) && !s.canBeReplaced()
            && !s.is(Blocks.MUSHROOM_STEM) && !s.is(Blocks.BROWN_MUSHROOM_BLOCK) && !s.is(Blocks.RED_MUSHROOM_BLOCK) && !s.is(Blocks.SNOW)) {
            return y;
         }

         y--;
      }

      return y;
   }

   /** Whether a chunk's blocks may be read and written: while generating, the chunk and the ring round it. */
   /** Whether a block stands on the plan's own ground (a lot, a street, a wall's line, water), where logs are built. */
   private static boolean built(BuildPlan plan, BlockPos p) {
      if (plan == null || !plan.ground.covers(p.getX() + 0.5, p.getZ() + 0.5)) {
         return false;
      }

      byte kind = plan.ground.kind(p.getX() + 0.5, p.getZ() + 0.5);
      return kind == com.settlements2.core.world.GroundPlan.LOT || kind == com.settlements2.core.world.GroundPlan.STREET
         || kind == com.settlements2.core.world.GroundPlan.WATER;
   }

   private static boolean readable(LevelAccessor level, int chunkX, int chunkZ) {
      if (level instanceof WorldGenRegion region) {
         return Math.abs(chunkX - region.getCenter().x) <= 1 && Math.abs(chunkZ - region.getCenter().z) <= 1;
      }

      return level.hasChunk(chunkX, chunkZ);
   }

   /**
    * A whole tree removed (M4-11, 1.0's removeTree): its logs found from `start` (within twelve blocks), its leaves
    * reached from them through leaves (at most seven out), what grows on it; leaves another tree holds stay.
    */
   /**
    * A tree, felled whole from one of its logs or leaves. With `plan`, its logs are followed on the plan's own ground
    * (lots, streets, walls, water) only where they are of a kind the settlement does not build with: of the kinds it
    * does, the logs there are its buildings', not a tree's. (Until 2026-10-15 none were followed there, and a tree's
    * branches reaching over a lot or a street stayed in the air with their leaves when its trunk was cut: the user's
    * floating blossom crowns.)
    */
   static void removeTree(WorldGenLevel level, BlockPos start, BuildPlan plan) {
      java.util.Set<net.minecraft.world.level.block.Block> ours = plan == null ? java.util.Set.of() : Palette.of(plan.style).logs();
      it.unimi.dsi.fastutil.longs.LongOpenHashSet logs = new it.unimi.dsi.fastutil.longs.LongOpenHashSet();
      java.util.ArrayDeque<BlockPos> queue = new java.util.ArrayDeque<>();
      BlockState first = level.getBlockState(start);
      if (first.is(BlockTags.LOGS)) {
         logs.add(start.asLong());
         queue.add(start);
      } else {
         // From a leaf: the logs it belongs to are those within reach.
         for (int dx = -4; dx <= 4 && queue.isEmpty(); dx++) {
            for (int dy = -4; dy <= 4 && queue.isEmpty(); dy++) {
               for (int dz = -4; dz <= 4 && queue.isEmpty(); dz++) {
                  BlockPos p = start.offset(dx, dy, dz);
                  if (readable(level, p.getX() >> 4, p.getZ() >> 4) && tree(level.getBlockState(p), plan, p, ours)) {
                     logs.add(p.asLong());
                     queue.add(p);
                  }
               }
            }
         }

         if (queue.isEmpty()) {
            // A stray leaf: just it.
            level.setBlock(start, Blocks.AIR.defaultBlockState(), FLAGS);
            return;
         }
      }

      BlockPos origin = queue.peek();
      while (!queue.isEmpty() && logs.size() < 512) {
         BlockPos at = queue.poll();
         for (int dx = -1; dx <= 1; dx++) {
            for (int dy = -1; dy <= 1; dy++) {
               for (int dz = -1; dz <= 1; dz++) {
                  BlockPos next = at.offset(dx, dy, dz);
                  if (Math.abs(next.getX() - origin.getX()) > 12 || Math.abs(next.getZ() - origin.getZ()) > 12 || logs.contains(next.asLong())
                     || !readable(level, next.getX() >> 4, next.getZ() >> 4)) {
                     continue;
                  }

                  if (tree(level.getBlockState(next), plan, next, ours)) {
                     logs.add(next.asLong());
                     queue.add(next);
                  }
               }
            }
         }
      }

      it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap crown = new it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap();
      java.util.ArrayDeque<Long> leaves = new java.util.ArrayDeque<>();
      for (long log : logs) {
         crown.put(log, 0);
         leaves.add(log);
      }

      while (!leaves.isEmpty() && crown.size() < 8192) {
         long packed = leaves.poll();
         int depth = crown.get(packed);
         BlockPos at = BlockPos.of(packed);
         // A vine hangs on from its leaf however long it is, and goes with it (the user's screenshot of 2026-10-17,
         // "floating vines above farms": the strands' lower ends stayed in the air when their crowns were felled).
         boolean vine = depth > 0 && level.getBlockState(at).is(Blocks.VINE);
         if (depth >= 7 && !vine) {
            continue;
         }

         for (Direction d : Direction.values()) {
            BlockPos next = at.relative(d);
            long key = next.asLong();
            if (crown.containsKey(key) || !readable(level, next.getX() >> 4, next.getZ() >> 4)) {
               continue;
            }

            BlockState s = level.getBlockState(next);
            if (vine ? s.is(Blocks.VINE) : (s.is(BlockTags.LEAVES) || s.is(Blocks.VINE) || s.is(Blocks.COCOA) || s.is(Blocks.BEE_NEST)) && !s.is(BlockTags.LOGS)) {
               crown.put(key, vine ? depth : depth + 1);
               leaves.add(key);
            }
         }
      }

      BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
      for (long log : logs) {
         level.setBlock(pos.set(log), Blocks.AIR.defaultBlockState(), FLAGS);
         clearSnowAbove(level, pos);
      }

      for (it.unimi.dsi.fastutil.longs.Long2IntMap.Entry e : crown.long2IntEntrySet()) {
         if (e.getIntValue() > 0) {
            level.setBlock(pos.set(e.getLongKey()), Blocks.AIR.defaultBlockState(), FLAGS);
            clearSnowAbove(level, pos);
         }
      }
   }

   /** Whether a block is a tree's log: off the plan's own ground any log, on it one of a kind the settlement does not build with. */
   private static boolean tree(BlockState s, BuildPlan plan, BlockPos p, java.util.Set<net.minecraft.world.level.block.Block> ours) {
      // (Never a log in a building's footprint, of whatever wood: a great building's timber felled with a tree beside it
      // left it in pieces, the user's screenshot of 2026-10-18, "broken church in a village".)
      return s.is(BlockTags.LOGS) && !(plan != null && plan.inBuilding(p.getX(), p.getZ())) && (!built(plan, p) || !ours.contains(s.getBlock()));
   }

   private static void clearSnowAbove(WorldGenLevel level, BlockPos at) {
      BlockPos up = at.above();
      if (level.getBlockState(up).is(Blocks.SNOW)) {
         level.setBlock(up, Blocks.AIR.defaultBlockState(), FLAGS);
      }
   }

   /** Earth, stone, plants and trees: may be dug away (not water, not anything built). */
   static boolean clearable(BlockState state) {
      if (state.isAir() || !state.getFluidState().isEmpty() || state.hasBlockEntity()) {
         return false;
      }

      return naturalGround(state) || state.is(BlockTags.LOGS) || state.is(BlockTags.LEAVES) || state.canBeReplaced() || state.is(BlockTags.FLOWERS)
         || state.is(BlockTags.SAPLINGS) || state.is(Blocks.SNOW) || state.is(Blocks.SWEET_BERRY_BUSH) || state.is(Blocks.CACTUS) || state.is(Blocks.SUGAR_CANE)
         || state.is(Blocks.BAMBOO) || state.is(Blocks.VINE) || state.is(Blocks.PUMPKIN) || state.is(Blocks.MELON);
   }

   /** Air, water and plants: may be filled with earth. */
   static boolean replaceable(BlockState state) {
      return state.isAir() || !state.getFluidState().isEmpty() || state.canBeReplaced() || state.is(BlockTags.FLOWERS) || state.is(BlockTags.LEAVES);
   }

   /**
    * The world's own ground. Smooth and cut sandstone too (user, 2026-10-15: "theres sand everywhere in a desert
    * settlements": the terrain's smooth sandstone ridges were left standing in cut lots, fields and courts, as if built).
    */
   /** Whether the plan is a pillagers' site (outposts up to citadels, hideouts and coves; not a siege on its town's plan). */
   private static boolean pillager(BuildPlan plan) {
      if (plan != null) {
         for (com.settlements2.core.city.archetype.Tier t : com.settlements2.core.city.archetype.Tier.values()) {
            if (t.id.equals(plan.plan.tier())) {
               return t.pillager;
            }
         }
      }

      return false;
   }

   static boolean naturalGround(BlockState state) {
      return state.is(BlockTags.DIRT) || state.is(BlockTags.BASE_STONE_OVERWORLD) || state.is(BlockTags.SAND) || state.is(Blocks.GRAVEL)
         || state.is(BlockTags.TERRACOTTA) || state.is(Blocks.SANDSTONE) || state.is(Blocks.RED_SANDSTONE) || state.is(Blocks.CLAY)
         || state.is(Blocks.SMOOTH_SANDSTONE) || state.is(Blocks.SMOOTH_RED_SANDSTONE) || state.is(Blocks.CUT_SANDSTONE) || state.is(Blocks.CUT_RED_SANDSTONE)
         || state.is(Blocks.SNOW_BLOCK) || state.is(Blocks.PACKED_ICE) || state.is(Blocks.CALCITE) || state.is(BlockTags.STONE_ORE_REPLACEABLES)
         || state.is(BlockTags.COAL_ORES) || state.is(BlockTags.IRON_ORES) || state.is(BlockTags.COPPER_ORES) || state.is(Blocks.MOSS_BLOCK)
         || state.is(Blocks.POWDER_SNOW);
   }
}
