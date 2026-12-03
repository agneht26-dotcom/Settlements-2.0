/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2;

import com.mojang.logging.LogUtils;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import org.slf4j.Logger;

/**
 * Settlements 2: realms with capitals, cities, towns, villages and hamlets, pillager lands between them, and the roads
 * joining them, generated with the world. See docs/PLAN.md. M4: settlements are planned when the overworld first
 * generates and built chunk by chunk as ground, streets, walls and marked-out lots (buildings come in M5).
 */
@Mod(Settlements2.MOD_ID)
public final class Settlements2 {
   public static final String MOD_ID = "settlements2";
   public static final Logger LOGGER = LogUtils.getLogger();

   public Settlements2(IEventBus modBus, ModContainer container) {
      container.registerConfig(net.neoforged.fml.config.ModConfig.Type.COMMON, S2Config.SPEC);
      // The castles in the world are the prebuilt templates (Castles v2 P10c, `docs/CASTLES-PREBUILT-PLAN.md`); the planner's
      // own castle code only authors them.
      com.settlements2.core.world.CastleWalls.PREBUILT = true;
      // (And laid from their NBT where the mod carries it, the user's pick of 2026-11-05 "Castles become NBT like mansions";
      // the smoke checks them against the old way.)
      com.settlements2.core.world.CastleBlocks.CASTLE_NBT = com.settlements2.world.CastlePieces::carried;
      com.settlements2.core.world.CastleBlocks.CASTLE_CHECK = Smoke.on();
      // The mods list's Config button: the settings and the changelog (client only).
      if (net.neoforged.fml.loading.FMLEnvironment.dist == net.neoforged.api.distmarker.Dist.CLIENT) {
         com.settlements2.client.S2Client.init(container);
      }

      if (Smoke.on()) {
         Smoke.watch();
      }

      LOGGER.info("Settlements 2 {} loaded (planner core: watabou's city generator, ported)", container.getModInfo().getVersion());
   }
}
