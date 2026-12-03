/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.world;

import com.settlements2.core.world.Atlas;
import com.settlements2.core.world.BuildPlan;
import com.settlements2.core.world.GroundPlan;
import com.settlements2.core.world.Style;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.common.FarmlandWaterManager;
import net.neoforged.neoforge.common.ticket.AABBTicket;

/**
 * A settlement's fields need no water unless its climate is hot (user, 2026-10-14: "make it so that crop only needs
 * water if it is in a hotter biome"): each loaded chunk with farmland of a temperate or cold settlement holds one of
 * NeoForge's farmland water tickets over its whole column, so its farmland stays moist as if water were near. A chunk
 * loaded before its settlement is planned is looked at again when later chunks load.
 */
public final class FieldWater {
   private static final Map<Long, AABBTicket> TICKETS = new ConcurrentHashMap<>();
   private static final ConcurrentLinkedQueue<ChunkPos> PENDING = new ConcurrentLinkedQueue<>();

   private FieldWater() {
   }

   public static void load(ServerLevel level, ChunkPos pos) {
      // A few of the chunks that came too early, again.
      for (int k = PENDING.size(); k > 0; k--) {
         ChunkPos again = PENDING.poll();
         if (again != null && level.hasChunk(again.x, again.z)) {
            water(level, again);
         }
      }

      water(level, pos);
   }

   private static void water(ServerLevel level, ChunkPos pos) {
      Atlas atlas = PlanService.atlas();
      if (atlas == null || TICKETS.containsKey(pos.toLong())) {
         return;
      }

      for (Atlas.Site site : atlas.forChunk(pos.x, pos.z)) {
         BuildPlan plan = PlanService.planned(site);
         if (plan == null) {
            if (!PlanService.failed(site)) {
               PENDING.add(pos);
            }

            continue;
         }

         if (plan.style.climate() != Style.Climate.HOT && fields(plan, pos)) {
            TICKETS.put(pos.toLong(), FarmlandWaterManager.addAABBTicket(level, new AABB(pos.getMinBlockX(), level.getMinBuildHeight(), pos.getMinBlockZ(),
               pos.getMaxBlockX() + 1, level.getMaxBuildHeight(), pos.getMaxBlockZ() + 1)));
            return;
         }
      }
   }

   /** Whether a plan has farmland in a chunk (looked at every four blocks). */
   private static boolean fields(BuildPlan plan, ChunkPos pos) {
      for (int dx = 2; dx < 16; dx += 4) {
         for (int dz = 2; dz < 16; dz += 4) {
            double x = pos.getMinBlockX() + dx;
            double z = pos.getMinBlockZ() + dz;
            if (plan.ground.covers(x, z) && plan.ground.kind(x, z) == GroundPlan.FARM) {
               return true;
            }
         }
      }

      return false;
   }

   public static void unload(ChunkPos pos) {
      AABBTicket ticket = TICKETS.remove(pos.toLong());
      if (ticket != null) {
         ticket.invalidate();
      }
   }

   public static void clear() {
      for (AABBTicket ticket : TICKETS.values()) {
         ticket.invalidate();
      }

      TICKETS.clear();
      PENDING.clear();
   }
}
