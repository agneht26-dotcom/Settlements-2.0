/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.world;

import com.settlements2.S2Config;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.Holder;
import net.minecraft.tags.StructureTags;
import net.minecraft.world.level.levelgen.structure.Structure;

/**
 * Which structures are not generated: a vanilla (or modded) village whose start lies on a settlement's land or within
 * the config's vanillaVillages.gap of it (the user's 34th list, 1f.2, "make it not replace vanila villages", the pick "Yes, with a gap";
 * all villages only where the config's vanillaVillages.disable says so), and any other surface structure (outposts, ruined
 * portals, temples, igloos, shipwrecks...) whose start would stand on a settlement's land. Underground ones (mineshafts, strongholds, ancient cities, trial chambers) are left alone.
 */
public final class VillageFilter {
   private static final Map<Structure, Boolean> CACHE = new ConcurrentHashMap<>();

   private VillageFilter() {
   }

   public static void clearCache() {
      CACHE.clear();
   }

   /** Blocks round a structure's start chunk that it may cover (most surface structures are smaller). */
   private static final int MARGIN = 40;

   /** Whether a structure starting in this chunk of the world `generator` makes would stand on a settlement. */
   public static boolean onSettlement(Holder<Structure> structure, net.minecraft.world.level.chunk.ChunkGenerator generator,
      net.minecraft.world.level.ChunkPos pos) {
      if (structure.value().step() != net.minecraft.world.level.levelgen.GenerationStep.Decoration.SURFACE_STRUCTURES) {
         return false;
      }

      // (A village's start keeps the config's gap from a settlement's land, vanillaVillages.gap, 200 by default.)
      int m = village(structure) ? S2Config.VILLAGE_GAP.get() : MARGIN;
      return PlanService.uses(generator, pos.getMinBlockX() - m, pos.getMinBlockZ() - m, pos.getMaxBlockX() + m, pos.getMaxBlockZ() + m);
   }

   public static boolean suppressed(Holder<Structure> structure) {
      if (!S2Config.ENABLED.get() || !S2Config.SUPPRESS_VILLAGES.get()) {
         return false;
      }

      return village(structure);
   }

   /** Whether a structure is a village (vanilla's tag, or a modded one named so). */
   private static boolean village(Holder<Structure> structure) {
      return CACHE.computeIfAbsent(structure.value(), s -> {
         if (structure.is(StructureTags.VILLAGE)) {
            return true;
         }

         String id = structure.unwrapKey().map(key -> key.location().toString()).orElse("");
         return id.contains("village");
      });
   }
}
