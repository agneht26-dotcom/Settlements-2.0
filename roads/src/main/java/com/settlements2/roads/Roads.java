/*
 * Settlements 2.0: Roads - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.roads;

import com.mojang.logging.LogUtils;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import org.slf4j.Logger;

/**
 * Settlements 2.0: Roads (docs/ROADS.md §11, the user's R15 of 2026-11-11): the roads between Settlements 2's
 * settlements, planned when a new world is made (over Settlements 2's radius, after its towns) and built as the chunks
 * generate. Step 0: the mod, its settings and its bar on the loading screen; the routing comes in the steps after.
 */
@Mod(Roads.MOD_ID)
public final class Roads {
   public static final String MOD_ID = "settlements2_roads";
   public static final Logger LOGGER = LogUtils.getLogger();

   public Roads(IEventBus modBus, ModContainer container) {
      container.registerConfig(net.neoforged.fml.config.ModConfig.Type.COMMON, RoadsConfig.SPEC);
      // (1h.10: the settings on the mods list's Config button, NeoForge's own screen; client only.)
      if (net.neoforged.fml.loading.FMLEnvironment.dist == net.neoforged.api.distmarker.Dist.CLIENT) {
         com.settlements2.roads.client.RoadsClient.init(container);
      }
      // (Started before Settlements 2's own handler, so both bars are on the screen from the start; the waiting and the
      // road planning in the last handler, after every other mod's setup, see RoadService.)
      NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, Roads::onLevelLoad);
      NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, Roads::onLevelLoadLast);
      NeoForge.EVENT_BUS.addListener(Roads::onServerStopped);
      // (1h.16: the structures foreseen checked as their chunks are made.)
      NeoForge.EVENT_BUS.addListener(StructureKeep::onChunkLoad);
      // (1h.18: /s2 roads, finding hubs, signposts, milestones, bridges, inns and camps.)
      NeoForge.EVENT_BUS.addListener(RoadCommands::register);
      // (Step 5: the roads built into each chunk as it is decorated, after its settlements.)
      com.settlements2.world.Decoration.addLayer(new RoadBuilder());
      // (Step 9: the smoke run builds a roadside inn and a camp too.)
      if (com.settlements2.Smoke.on()) {
         com.settlements2.Smoke.AFTER.add(Roadside::smoke);
         // (1h.16: the structures foreseen checked on a sample of chunks.)
         com.settlements2.Smoke.AFTER.add(StructureKeep::sample);
      }
      LOGGER.info("Settlements 2.0: Roads {} loaded (roads over Settlements 2's radius)", container.getModInfo().getVersion());
   }

   private static void onLevelLoad(LevelEvent.Load event) {
      if (event.getLevel() instanceof ServerLevel level && level.dimension() == Level.OVERWORLD && RoadsConfig.ENABLED.get()) {
         RoadService.start(level);
      }
   }

   private static void onLevelLoadLast(LevelEvent.Load event) {
      if (event.getLevel() instanceof ServerLevel level && level.dimension() == Level.OVERWORLD && RoadsConfig.ENABLED.get()) {
         RoadService.plan(level);
      }
   }

   private static void onServerStopped(ServerStoppedEvent event) {
      StructureKeep.report();
      RoadService.stop();
   }
}
