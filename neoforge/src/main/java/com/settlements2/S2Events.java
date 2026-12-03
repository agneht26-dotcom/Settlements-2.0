/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2;

import com.settlements2.core.Fast;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.world.Atlas;
import com.settlements2.core.world.BuildPlan;
import com.settlements2.core.world.Finds;
import com.settlements2.world.PlanService;
import com.settlements2.world.VillageFilter;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentUtils;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;

/**
 * Server hooks and the /s2 commands: status | nearby | biggest [radius] | list | villager [size] |
 * pillager [kind] | find [castle, moat, gatehouse, landmark, dock, mill, bridge, drawbridge, well, fountain,
 * pillager_buildings or a pillagers' building].
 */
@EventBusSubscriber(modid = Settlements2.MOD_ID)
public final class S2Events {
   private S2Events() {
   }

   /** The bandits' and pirates' map tokens become maps when a player opens their chest (TreasureMaps). */
   @SubscribeEvent
   public static void onContainerOpen(net.neoforged.neoforge.event.entity.player.PlayerContainerEvent.Open event) {
      if (event.getEntity().level() instanceof net.minecraft.server.level.ServerLevel level) {
         com.settlements2.world.TreasureMaps.open(level, event.getContainer());
      }
   }

   /**
    * No animals inside a castle's walls or on its green (the 26th list's 0x.14, "no mob spawning like sheeps or cows
    * inside the castle"; the user's screenshot of chickens and a pig on a castle's green): the game's own spawns there,
    * as the chunk is made and later, are stopped. The castle's horses (Things) are not spawned this way and stay.
    */
   @SubscribeEvent
   public static void onFinalizeSpawn(net.neoforged.neoforge.event.entity.living.FinalizeSpawnEvent event) {
      net.minecraft.world.entity.MobSpawnType type = event.getSpawnType();
      if (type != net.minecraft.world.entity.MobSpawnType.NATURAL && type != net.minecraft.world.entity.MobSpawnType.CHUNK_GENERATION
         || !(event.getEntity() instanceof net.minecraft.world.entity.animal.Animal) || !S2Config.ENABLED.get()
         || event.getLevel().getLevel().dimension() != Level.OVERWORLD) {
         return;
      }

      if (PlanService.castleLand(net.minecraft.util.Mth.floor(event.getX()), net.minecraft.util.Mth.floor(event.getZ()))) {
         event.setSpawnCancelled(true);
      }
   }

   @SubscribeEvent
   public static void onServerStarted(ServerStartedEvent event) {
      VillageFilter.clearCache();
      if (S2Config.ENABLED.get() && !Smoke.castlesOnly()) {
         PlanService.start(event.getServer().overworld());
      }

      if (Smoke.on()) {
         Smoke.run(event.getServer());
      }
   }

   /**
    * The atlas is read as soon as the overworld loads, before its spawn chunks are made: structure starts (made
    * before any chunk is decorated) already need to know where the settlements are.
    */
   @SubscribeEvent
   public static void onLevelLoad(LevelEvent.Load event) {
      if (event.getLevel() instanceof ServerLevel level && level.dimension() == Level.OVERWORLD && S2Config.ENABLED.get() && !Smoke.castlesOnly()) {
         VillageFilter.clearCache();
         PlanService.start(level);
      }
   }

   /** A new world's loading screen waits until every settlement is planned (R17), after every other mod's load setup. */
   @SubscribeEvent(priority = net.neoforged.bus.api.EventPriority.LOWEST)
   public static void onLevelLoadLast(LevelEvent.Load event) {
      if (event.getLevel() instanceof ServerLevel level && level.dimension() == Level.OVERWORLD && S2Config.ENABLED.get() && !Smoke.castlesOnly()) {
         PlanService.holdNewWorld(level);
      }
   }

   /** Fields of temperate and cold settlements stay moist without water (see FieldWater). */
   @SubscribeEvent
   public static void onChunkLoad(net.neoforged.neoforge.event.level.ChunkEvent.Load event) {
      if (event.getLevel() instanceof ServerLevel level && level.dimension() == Level.OVERWORLD && S2Config.ENABLED.get()) {
         com.settlements2.world.FieldWater.load(level, event.getChunk().getPos());
      }
   }

   @SubscribeEvent
   public static void onChunkUnload(net.neoforged.neoforge.event.level.ChunkEvent.Unload event) {
      if (event.getLevel() instanceof ServerLevel level && level.dimension() == Level.OVERWORLD) {
         com.settlements2.world.FieldWater.unload(event.getChunk().getPos());
      }
   }

   @SubscribeEvent
   public static void onServerStopping(ServerStoppingEvent event) {
      PlanService.stop();
   }

   @SubscribeEvent
   public static void onServerStopped(net.neoforged.neoforge.event.server.ServerStoppedEvent event) {
      PlanService.stopped();
   }

   @SubscribeEvent
   public static void onRegisterCommands(RegisterCommandsEvent event) {
      // Operators only, every sub-command (user, 2026-10-15: "make all commands and xaero icons added by mods available
      // to the op only").
      // In three categories by their first word (the user's 31st list: "re arrange commands into categories ... eg : /s2
      // villager castle, /s2 pillager scout_camp, /s2 item bridge etc"; then the 32nd: "/s2 villagers should contain
      // villager settlement not castles or villager structures, keep the individual structure type in /s2 find", pick
      // "Merge into find"): villager (the villagers' settlements by size; finding them by layout, such as bastide, removed:
      // the user's pick of 2026-11-09, "Remove layouts"), pillager (the pillagers'
      // sites by kind) and find (single structures: castles, moats, gatehouses, landmarks, docks, mills, bridges,
      // drawbridges, wells, fountains, the pillagers' buildings); and the four over all of them.
      var s2 = Commands.literal("s2").requires(source -> source.hasPermission(2))
         .then(Commands.literal("status").executes(S2Events::status))
         .then(Commands.literal("nearby").executes(S2Events::nearby))
         // What the plan put where the player stands (LIST-38 1j.34/1j.35, 2026-11-14; logged, so it can be read from the log).
         .then(Commands.literal("here").executes(S2Events::here))
         .then(Commands.literal("biggest")
            .executes(ctx -> biggest(ctx, 4096))
            .then(Commands.argument("radius", IntegerArgumentType.integer(16, 60000))
               .executes(ctx -> biggest(ctx, IntegerArgumentType.getInteger(ctx, "radius")))))
         .then(Commands.literal("list").executes(S2Events::list))
         .then(Commands.literal("villager")
            .executes(ctx -> villager(ctx, null))
            .then(Commands.argument("what", StringArgumentType.word())
               .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(villagerWords(), builder))
               .executes(ctx -> villager(ctx, StringArgumentType.getString(ctx, "what")))))
         // The pillagers' sites and buildings (the user, 2026-11-04: "add a command to find pillager structures specificaly").
         .then(Commands.literal("pillager")
            .executes(ctx -> pillagers(ctx, null))
            .then(Commands.argument("what", StringArgumentType.word())
               .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(pillagerWords(), builder))
               .executes(ctx -> pillagers(ctx, StringArgumentType.getString(ctx, "what")))))
         .then(Commands.literal("find")
            .executes(ctx -> findOne(ctx, null))
            .then(Commands.argument("what", StringArgumentType.word())
               .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(findWords(), builder))
               .executes(ctx -> findOne(ctx, StringArgumentType.getString(ctx, "what")))));
      event.getDispatcher().register(s2);
   }

   /** What `/s2 find` finds: the towns' own works (Finds' kinds, and the moat towns); the pillagers' buildings too. */
   private static final List<String> FIND_THINGS = List.of("castle", "moat", "gatehouse", "landmark", "dock", "dock_house", "ship", "mill", "bridge", "drawbridge", "well", "fountain", "pen");
   /** The works `/s2 find` on its own gives the nearest of (castles and moats have their own lists). */
   private static final List<String> FIND_EACH = List.of("gatehouse", "landmark", "dock", "dock_house", "ship", "mill", "bridge", "drawbridge", "well", "fountain", "pen");

   /** The words `/s2 villager` takes: the sizes. */
   private static java.util.stream.Stream<String> villagerWords() {
      return java.util.Arrays.stream(Tier.values()).filter(t -> !t.pillager).map(t -> t.id);
   }

   /** The words `/s2 find` takes: the towns' works, "pillager_buildings" and each pillagers' building. */
   private static java.util.stream.Stream<String> findWords() {
      return java.util.stream.Stream.of(FIND_THINGS.stream(), Finds.ARCHETYPES.stream(), java.util.stream.Stream.of("warlords_keep", "stronghold", "pillager_buildings"),
         Finds.PILLAGER_BUILDINGS.stream()).flatMap(s -> s);
   }

   /**
    * `/s2 villager`: on its own, the nearest settlement of every size; with a size (hamlet to capital, or its plural:
    * the user, 2026-11-04, "there should be command to find capitals, cities, villages, towns, market towns, hamlets
    * spcificaly"), its five nearest; with castle or moat, those towns; with gatehouse, landmark, dock or mill, their ten
    * nearest.
    */
   private static int villager(CommandContext<CommandSourceStack> ctx, String what) {
      if (what == null) {
         int n = nearby(ctx);
         ctx.getSource().sendSuccess(() -> Component.literal("(/s2 villager <size> for the five nearest of a size; "
            + "/s2 find <castle, moat, bridge, well ...> for single structures.)").withStyle(ChatFormatting.GRAY), false);
         return n;
      }

      String w = what.toLowerCase(java.util.Locale.ROOT);
      for (Tier t : Tier.values()) {
         if (!t.pillager && (w.equals(t.id) || w.equals(plural(t.id)) || w.replace("_", "").equals(t.id.replace("_", "")))) {
            return nearestFive(ctx, t);
         }
      }

      return nearest(ctx, what);
   }

   /**
    * `/s2 find`: on its own, the nearest of each of the towns' works (gatehouse to fountain); with castle or moat, those
    * towns; with another work, its ten nearest; with pillager_buildings or one pillagers' building (such as
    * evoker_tower), those in the pillagers' sites planned so far.
    */
   private static int findOne(CommandContext<CommandSourceStack> ctx, String what) {
      if (what == null) {
         int n = find(ctx, null, FIND_EACH);
         ctx.getSource().sendSuccess(() -> Component.literal("(/s2 find <" + String.join(", ", FIND_THINGS) + "> for the nearest of one; "
            + "pillager_buildings or a building such as evoker_tower for the pillagers'.)").withStyle(ChatFormatting.GRAY), false);
         return n;
      }

      String w = what.toLowerCase(java.util.Locale.ROOT);
      String one = w.endsWith("s") && FIND_THINGS.contains(w.substring(0, w.length() - 1)) ? w.substring(0, w.length() - 1) : w;
      if (one.equals("castle")) {
         return castles(ctx);
      } else if (one.equals("moat")) {
         return moats(ctx);
      } else if (FIND_THINGS.contains(one)) {
         return find(ctx, one, null);
      }

      String layout = Finds.archetype(what);
      if (layout != null) {
         return layouts(ctx, layout);
      }

      String key = Finds.squash(what);
      if (key.equals("buildings") || key.equals("pillagerbuildings")) {
         return pillagers(ctx, "buildings");
      }

      for (String b : Finds.PILLAGER_BUILDINGS) {
         if (Finds.names(what, b)) {
            return pillagers(ctx, b);
         }
      }

      // (LIST-39 1k.10, the user: "/s2 pillager warlords keep should be under /s2 find": the pillagers' sites by kind
      // here too, the warlord's keep and the stronghold first among the words offered.)
      Tier site = Finds.pillagerSite(what);
      if (site != null) {
         return nearestFive(ctx, site);
      }

      ctx.getSource().sendFailure(Component.literal("No structure \"" + what + "\". Structures: " + String.join(", ", FIND_THINGS)
         + "; layouts: " + String.join(", ", Finds.ARCHETYPES)
         + "; pillager_buildings, or one of: " + String.join(", ", Finds.PILLAGER_BUILDINGS) + "."));
      return 0;
   }

   /**
    * `/s2 find <layout>` (LIST-38 1j.3, the user, 2026-11-14: "need /s2 find riversplit or harbour etc command."): the ten
    * nearest settlements planned in a layout (river_split, river_bend, harbour, ...), nearest first. Every settlement is
    * planned at world start, so these are all of them.
    */
   private static int layouts(CommandContext<CommandSourceStack> ctx, String layout) {
      Atlas atlas = PlanService.atlas();
      if (atlas == null || atlas.sites.isEmpty()) {
         ctx.getSource().sendSuccess(() -> Component.literal("No settlements planned yet."), false);
         return 0;
      }

      Vec3 at = ctx.getSource().getPosition();
      List<Atlas.Site> sites = new ArrayList<>();
      for (Atlas.Site s : atlas.sites) {
         if (layout.equals(layout(s))) {
            sites.add(s);
         }
      }

      int[] p = PlanService.progress();
      String planned = p[0] < p[1] ? " (" + p[0] + " of " + p[1] + " settlements planned so far)" : "";
      String name = layout.replace('_', ' ');
      if (sites.isEmpty()) {
         ctx.getSource().sendSuccess(() -> Component.literal("No " + name + " settlements in the settlements planned so far" + planned + "."), false);
         return 0;
      }

      sites.sort(java.util.Comparator.comparingDouble(s -> Fast.hypot(s.x() - at.x, s.z() - at.z)));
      int all = sites.size();
      ctx.getSource().sendSuccess(() -> Component.literal("The nearest " + name + " settlements, nearest first (" + all + " in all)" + planned + ":"), false);
      for (Atlas.Site s : sites.subList(0, Math.min(10, all))) {
         Component line = describe(ctx, s, at);
         ctx.getSource().sendSuccess(() -> line, false);
      }

      return all;
   }

   /**
    * A word's plural ("city" to "cities", "market town" to "market towns", "warlord's keep" to "warlord's keeps"; one
    * ending in s stays: "barracks", "ravager stables").
    */
   private static String plural(String word) {
      return word.endsWith("s") ? word : word.endsWith("y") ? word.substring(0, word.length() - 1) + "ies" : word + "s";
   }

   /**
    * The five nearest sites of one kind, nearest first, with how many there are in all: `/s2 villager capital` and the
    * other sizes, and `/s2 pillager <kind>`.
    */
   private static int nearestFive(CommandContext<CommandSourceStack> ctx, Tier tier) {
      Atlas atlas = PlanService.atlas();
      if (atlas == null || atlas.sites.isEmpty()) {
         ctx.getSource().sendSuccess(() -> Component.literal("No settlements planned yet."), false);
         return 0;
      }

      Vec3 at = ctx.getSource().getPosition();
      List<Atlas.Site> sites = new ArrayList<>();
      for (Atlas.Site s : atlas.sites) {
         if (s.tier() == tier) {
            sites.add(s);
         }
      }

      String what = plural(tier.label());
      if (sites.isEmpty()) {
         ctx.getSource().sendSuccess(() -> Component.literal("No " + what + " within " + (int)atlas.half + " blocks of the centre."), false);
         return 0;
      }

      sites.sort(java.util.Comparator.comparingDouble(s -> Fast.hypot(s.x() - at.x, s.z() - at.z)));
      int all = sites.size();
      ctx.getSource().sendSuccess(() -> Component.literal("The nearest " + what + ", nearest first (" + all + " in all):"), false);
      for (Atlas.Site s : sites.subList(0, Math.min(5, all))) {
         Component line = describe(ctx, s, at);
         ctx.getSource().sendSuccess(() -> line, false);
      }

      return all;
   }

   /** The words `/s2 pillager` takes: the sites' kinds (and the fortress's and citadel's names), "buildings", the buildings. */
   private static java.util.stream.Stream<String> pillagerWords() {
      return java.util.stream.Stream.of(
         java.util.Arrays.stream(Tier.values()).filter(t -> t.pillager).map(t -> t.id),
         java.util.stream.Stream.of("stronghold", "warlords_keep")).flatMap(s -> s);
   }

   /**
    * `/s2 pillager` (the user, 2026-11-04: "add a command to find pillager structures specificaly"): the nearest
    * pillagers' site of every kind (scout camp to warlord's keep, the hideout and the cove); with a kind, its five
    * nearest; with a building (one of Gemini's, such as evoker_tower), its ten nearest in the pillagers' sites planned so
    * far; with "buildings", the nearest of each building.
    */
   private static int pillagers(CommandContext<CommandSourceStack> ctx, String what) {
      Atlas atlas = PlanService.atlas();
      if (atlas == null || atlas.sites.isEmpty()) {
         ctx.getSource().sendSuccess(() -> Component.literal("No settlements planned yet."), false);
         return 0;
      }

      Vec3 at = ctx.getSource().getPosition();
      if (what == null) {
         int found = 0;
         for (Tier tier : Tier.values()) {
            Atlas.Site s = tier.pillager ? nearestOf(atlas, tier, at) : null;
            if (s != null) {
               found++;
               Component line = describe(ctx, s, at);
               ctx.getSource().sendSuccess(() -> line, false);
            }
         }

         if (found == 0) {
            ctx.getSource().sendSuccess(() -> Component.literal("No pillagers' site within " + (int)atlas.half + " blocks of the centre."), false);
            return 0;
         }

         ctx.getSource().sendSuccess(() -> Component.literal("(/s2 pillager <kind> for the five nearest of a kind; /s2 find pillager_buildings, or a building such as evoker_tower, for their buildings.)")
            .withStyle(ChatFormatting.GRAY), false);
         return found;
      }

      String key = Finds.squash(what);
      Tier site = Finds.pillagerSite(what);
      if (site != null) {
         return nearestFive(ctx, site);
      }

      String building = null;
      for (String b : Finds.PILLAGER_BUILDINGS) {
         if (Finds.names(what, b)) {
            building = b;
         }
      }

      if (building == null && !"buildings".equals(key)) {
         ctx.getSource().sendFailure(Component.literal("No pillagers' kind \"" + what + "\". Sites: "
            + String.join(", ", java.util.Arrays.stream(Tier.values()).filter(t -> t.pillager).map(t -> t.id).toList())
            + ". Buildings: " + String.join(", ", Finds.PILLAGER_BUILDINGS) + "."));
         return 0;
      }

      List<Finds.Find> found = new ArrayList<>();
      List<Atlas.Site> of = new ArrayList<>();
      int sites = 0;
      int planned = 0;
      for (Atlas.Site s : atlas.sites) {
         if (!s.tier().pillager) {
            continue;
         }

         sites++;
         BuildPlan plan = PlanService.planned(s);
         if (plan != null) {
            planned++;
            for (Finds.Find f : Finds.pillagerBuildings(plan, building)) {
               found.add(f);
               of.add(s);
            }
         }
      }

      Integer[] order = new Integer[found.size()];
      for (int i = 0; i < order.length; i++) {
         order[i] = i;
      }

      java.util.Arrays.sort(order, java.util.Comparator.comparingDouble(i -> Fast.hypot(found.get(i).x() - at.x, found.get(i).z() - at.z)));
      List<Integer> shown = new ArrayList<>();
      java.util.Set<String> kinds = new java.util.HashSet<>();
      for (int i : order) {
         if (building != null ? shown.size() < 10 : kinds.add(found.get(i).kind())) {
            shown.add(i);
         }
      }

      String counted = " (" + planned + " of " + sites + " pillagers' sites planned so far; the rest are planned as the world generates near them)";
      String name = building == null ? "pillagers' buildings" : plural(Finds.pillagerName(building));
      if (shown.isEmpty()) {
         ctx.getSource().sendSuccess(() -> Component.literal("No " + name + " in the pillagers' sites planned so far" + counted + "."), false);
         return 0;
      }

      String header = (building == null ? "The nearest of each pillagers' building" : "The nearest " + name) + ", nearest first" + counted + ":";
      ctx.getSource().sendSuccess(() -> Component.literal(header), false);
      for (int i : shown) {
         Finds.Find f = found.get(i);
         Atlas.Site s = of.get(i);
         Component line = Component.literal(f.name()).withStyle(ChatFormatting.GOLD)
            .append(Component.literal(" in " + s.tier().label() + " #" + s.id() + " at ").withStyle(ChatFormatting.RESET))
            .append(coordinates(ctx, f.x(), f.z(), at));
         ctx.getSource().sendSuccess(() -> line, false);
      }

      return shown.size();
   }

   private static int status(CommandContext<CommandSourceStack> ctx) {
      int[] p = PlanService.progress();
      Atlas atlas = PlanService.atlas();
      String message = atlas == null ? "Settlements 2: no atlas yet (it is read when the overworld first generates)."
         : "Settlements 2: " + p[1] + " sites within " + (int)atlas.half + " blocks of the centre; " + p[0] + " planned.";
      ctx.getSource().sendSuccess(() -> Component.literal(message), false);
      return 1;
   }

   /**
    * The nearest site, or the nearest of a size (hamlet, village, market_town, town, city, capital), with a green [x, y, z] that
    * fills in a teleport (like /locate).
    */
   private static int nearest(CommandContext<CommandSourceStack> ctx, String type) {
      Atlas atlas = PlanService.atlas();
      if (atlas == null || atlas.sites.isEmpty()) {
         ctx.getSource().sendSuccess(() -> Component.literal("No settlements planned yet."), false);
         return 0;
      }

      Tier tier = null;
      if (type != null) {
         for (Tier t : Tier.values()) {
            if (!t.pillager && (t.id.equalsIgnoreCase(type) || t.id.replace("_", "").equalsIgnoreCase(type))) {
               tier = t;
            }
         }

         if (tier == null) {
            ctx.getSource().sendFailure(Component.literal("No villagers' kind \"" + type + "\". Sizes: "
               + String.join(", ", java.util.Arrays.stream(Tier.values()).filter(t -> !t.pillager).map(t -> t.id).toList()) + ". Single structures: /s2 find."));
            return 0;
         }
      }

      Vec3 at = ctx.getSource().getPosition();
      Atlas.Site best = nearestOf(atlas, tier, at);
      String what = tier != null ? tier.label() : "settlement";
      if (best == null) {
         ctx.getSource().sendSuccess(() -> Component.literal("No " + what + " in the planned area."), false);
         return 0;
      }

      Component line = Component.literal("The nearest " + what + ": ").append(describe(ctx, best, at));
      ctx.getSource().sendSuccess(() -> line, false);
      return 1;
   }

   /** An archetype id without its namespace. */
   private static String name(String id) {
      return id.substring(id.indexOf(':') + 1);
   }

   /** A site's layout, once it is planned (null before). */
   private static String layout(Atlas.Site site) {
      BuildPlan plan = PlanService.planned(site);
      return plan == null ? null : name(plan.plan.archetype());
   }

   /** The nearest site of a tier (any tier for null), or null. */
   private static Atlas.Site nearestOf(Atlas atlas, Tier tier, Vec3 at) {
      Atlas.Site best = null;
      for (Atlas.Site s : atlas.sites) {
         if ((tier == null || s.tier() == tier) && (best == null || Fast.hypot(s.x() - at.x, s.z() - at.z) < Fast.hypot(best.x() - at.x, best.z() - at.z))) {
            best = s;
         }
      }

      return best;
   }

   /**
    * The nearest settlement of every size (hamlet to capital), smallest first.
    */
   /** What each settlement's plan has at the player's spot (BuildPlan.here), in chat and in the log. */
   private static int here(CommandContext<CommandSourceStack> ctx) {
      Vec3 at = ctx.getSource().getPosition();
      int bx = (int)Math.floor(at.x);
      int bz = (int)Math.floor(at.z);
      java.util.List<com.settlements2.core.world.BuildPlan> plans;
      try {
         plans = com.settlements2.world.PlanService.forChunk(ctx.getSource().getLevel(), Math.floorDiv(bx, 16), Math.floorDiv(bz, 16));
      } catch (Exception e) {
         ctx.getSource().sendFailure(Component.literal("Could not read the plans here: " + e.getMessage()));
         return 0;
      }

      int found = 0;
      for (com.settlements2.core.world.BuildPlan plan : plans) {
         String line = plan.here(bx + 0.5, bz + 0.5);
         found++;
         Settlements2.LOGGER.info("Settlements 2: here at {} {} {}: {}", bx, (int)Math.floor(at.y), bz, line);
         ctx.getSource().sendSuccess(() -> Component.literal(line), false);
      }

      if (found == 0) {
         Settlements2.LOGGER.info("Settlements 2: here at {} {} {}: no settlement's plan", bx, (int)Math.floor(at.y), bz);
         ctx.getSource().sendSuccess(() -> Component.literal("No settlement's plan reaches here."), false);
      }

      return found;
   }

   private static int nearby(CommandContext<CommandSourceStack> ctx) {
      Atlas atlas = PlanService.atlas();
      if (atlas == null || atlas.sites.isEmpty()) {
         ctx.getSource().sendSuccess(() -> Component.literal("No settlements planned yet."), false);
         return 0;
      }

      Vec3 at = ctx.getSource().getPosition();
      int found = 0;
      for (Tier tier : Tier.values()) {
         Atlas.Site s = nearestOf(atlas, tier, at);
         if (s != null) {
            found++;
            ctx.getSource().sendSuccess(() -> describe(ctx, s, at), false);
         }
      }

      return found;
   }

   /** The biggest settlement within a radius (the highest tier; of those, the nearest). */
   private static int biggest(CommandContext<CommandSourceStack> ctx, int radius) {
      Atlas atlas = PlanService.atlas();
      if (atlas == null || atlas.sites.isEmpty()) {
         ctx.getSource().sendSuccess(() -> Component.literal("No settlements planned yet."), false);
         return 0;
      }

      Vec3 at = ctx.getSource().getPosition();
      Atlas.Site best = null;
      for (Atlas.Site s : atlas.sites) {
         double d = Fast.hypot(s.x() - at.x, s.z() - at.z);
         // Villagers' settlements only (0w.4: the pillagers', bandits' and pirates' kinds come after capital in Tier, so a
         // hideout outranked every capital).
         if (d > radius || s.tier().pillager) {
            continue;
         }

         if (best == null || s.tier().ordinal() > best.tier().ordinal()
            || s.tier() == best.tier() && d < Fast.hypot(best.x() - at.x, best.z() - at.z)) {
            best = s;
         }
      }

      if (best == null) {
         ctx.getSource().sendSuccess(() -> Component.literal("No settlement within " + radius + " blocks."), false);
         return 0;
      }

      Component line = Component.literal("The biggest settlement within " + radius + " blocks: ").append(describe(ctx, best, at));
      ctx.getSource().sendSuccess(() -> line, false);
      return 1;
   }

   /**
    * The nearest settlements with a moat (user, 2026-10-14: "add a separate command for searching settlements with
    * moats"): of the sites planned so far, the five nearest whose outer wall has one.
    */
   private static int moats(CommandContext<CommandSourceStack> ctx) {
      Atlas atlas = PlanService.atlas();
      if (atlas == null || atlas.sites.isEmpty()) {
         ctx.getSource().sendSuccess(() -> Component.literal("No settlements planned yet."), false);
         return 0;
      }

      Vec3 at = ctx.getSource().getPosition();
      java.util.List<Atlas.Site> found = new java.util.ArrayList<>();
      for (Atlas.Site s : atlas.sites) {
         BuildPlan plan = PlanService.planned(s);
         if (plan != null && plan.walls.moat) {
            found.add(s);
         }
      }

      if (found.isEmpty()) {
         ctx.getSource().sendSuccess(() -> Component.literal("No settlement with a moat among those planned."), false);
         return 0;
      }

      found.sort(java.util.Comparator.comparingDouble(s -> Fast.hypot(s.x() - at.x, s.z() - at.z)));
      ctx.getSource().sendSuccess(() -> Component.literal("Settlements with a moat, nearest first:"), false);
      for (Atlas.Site s : found.subList(0, Math.min(5, found.size()))) {
         Component line = describe(ctx, s, at);
         ctx.getSource().sendSuccess(() -> line, false);
      }

      return found.size();
   }

   /**
    * The nearest castles (the user, 2026-10-19: "i cant seam to find any castles, so ad command to find them"; the
    * Core Plan pick CMD-1): of the sites planned so far, those with a castle wall, at the castle's own middle with its
    * size; and the cities and capitals not planned yet (they always have one since 2026-10-19, CA-1), at the town. The
    * five nearest, nearest first; the coordinates click to a teleport.
    */
   private static int castles(CommandContext<CommandSourceStack> ctx) {
      Atlas atlas = PlanService.atlas();
      if (atlas == null || atlas.sites.isEmpty()) {
         ctx.getSource().sendSuccess(() -> Component.literal("No settlements planned yet."), false);
         return 0;
      }

      Vec3 at = ctx.getSource().getPosition();
      // {x, z, width, depth, planned (1) or not (0)} with its site.
      java.util.List<double[]> found = new java.util.ArrayList<>();
      java.util.List<Atlas.Site> of = new java.util.ArrayList<>();
      int planned = 0;
      for (Atlas.Site s : atlas.sites) {
         BuildPlan plan = PlanService.planned(s);
         if (plan == null) {
            if (s.tier() == Tier.CITY || s.tier() == Tier.CAPITAL) {
               found.add(new double[]{s.x(), s.z(), 0, 0, 0});
               of.add(s);
            }

            continue;
         }

         for (com.settlements2.core.city.CityPlan.Wall w : plan.plan.walls()) {
            if ("castle".equals(w.kind()) && w.line().size() >= 3) {
               double[] b = com.settlements2.core.world.Shapes.box(w.line());
               found.add(new double[]{(b[0] + b[2]) / 2.0, (b[1] + b[3]) / 2.0, b[2] - b[0], b[3] - b[1], 1});
               of.add(s);
               planned++;
            }
         }
      }

      if (found.isEmpty()) {
         ctx.getSource().sendSuccess(() -> Component.literal("No castle among the settlements planned so far, and no city or capital waiting to be planned."),
            false);
         return 0;
      }

      Integer[] order = new Integer[found.size()];
      for (int i = 0; i < order.length; i++) {
         order[i] = i;
      }

      java.util.Arrays.sort(order, java.util.Comparator.comparingDouble(i -> Fast.hypot(found.get(i)[0] - at.x, found.get(i)[1] - at.z)));
      int shown = Math.min(5, order.length);
      int all = order.length;
      int known = planned;
      ctx.getSource().sendSuccess(() -> Component.literal("Castles, nearest first (" + known + " planned so far, " + (all - known)
         + " cities and capitals still to plan):"), false);
      for (int k = 0; k < shown; k++) {
         double[] c = found.get(order[k]);
         Atlas.Site s = of.get(order[k]);
         int x = (int)Math.round(c[0]);
         int z = (int)Math.round(c[1]);
         boolean loaded = ctx.getSource().getLevel().hasChunk(x >> 4, z >> 4);
         String y = loaded ? String.valueOf(ctx.getSource().getLevel().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z)) : "~";
         String up = loaded ? String.valueOf(Integer.parseInt(y) + 1) : "~";
         int distance = (int)Fast.hypot(x - at.x, z - at.z);
         Component coordinates = ComponentUtils.wrapInSquareBrackets(Component.translatable("chat.coordinates", x, y, z))
            .withStyle(style -> style.withColor(ChatFormatting.GREEN)
               .withClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, "/tp @s " + x + " " + up + " " + z))
               .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.translatable("chat.coordinates.tooltip"))));
         String what = c[4] > 0 ? "castle " + Math.round(c[2]) + " x " + Math.round(c[3]) : "castle (not planned yet: the town's middle)";
         Component line = Component.literal(what).withStyle(ChatFormatting.GOLD)
            .append(Component.literal(" of " + s.tier().label() + " #" + s.id() + " at ").withStyle(ChatFormatting.RESET))
            .append(coordinates)
            .append(Component.literal(" (" + distance + " blocks away)"));
         ctx.getSource().sendSuccess(() -> line, false);
      }

      return all;
   }

   /**
    * The nearest things of a kind in the settlements planned so far (the user's 0w.24/0w.60, Core Plan pick: "nearest
    * first with distance and click to teleport"), for `/s2 villager gatehouse` and the like and `/s2 item`: one of
    * Finds.KINDS, its ten nearest; nothing, the nearest of each kind among `among` (all kinds if null).
    */
   private static int find(CommandContext<CommandSourceStack> ctx, String what, List<String> among) {
      Atlas atlas = PlanService.atlas();
      if (atlas == null || atlas.sites.isEmpty()) {
         ctx.getSource().sendSuccess(() -> Component.literal("No settlements planned yet."), false);
         return 0;
      }

      Vec3 at = ctx.getSource().getPosition();
      String kind = what == null ? null : what.toLowerCase(java.util.Locale.ROOT);
      List<Finds.Find> found = new ArrayList<>();
      List<Atlas.Site> of = new ArrayList<>();
      for (Atlas.Site s : atlas.sites) {
         BuildPlan plan = PlanService.planned(s);
         if (plan != null) {
            for (Finds.Find f : Finds.of(plan, kind)) {
               if (among == null || among.contains(f.kind())) {
                  found.add(f);
                  of.add(s);
               }
            }
         }
      }

      Integer[] order = new Integer[found.size()];
      for (int i = 0; i < order.length; i++) {
         order[i] = i;
      }

      java.util.Arrays.sort(order, java.util.Comparator.comparingDouble(i -> Fast.hypot(found.get(i).x() - at.x, found.get(i).z() - at.z)));
      List<Integer> shown = new ArrayList<>();
      java.util.Set<String> kinds = new java.util.HashSet<>();
      for (int i : order) {
         if (kind != null ? shown.size() < 10 : kinds.add(found.get(i).kind())) {
            shown.add(i);
         }
      }

      int[] p = PlanService.progress();
      String planned = p[0] < p[1] ? " (" + p[0] + " of " + p[1] + " settlements planned so far)" : "";
      if (shown.isEmpty()) {
         ctx.getSource().sendSuccess(() -> Component.literal("No " + (kind == null ? "things" : kind + "s") + " in the settlements planned so far" + planned + "."), false);
         return 0;
      }

      ctx.getSource().sendSuccess(() -> Component.literal((kind == null ? "The nearest of each kind" : "The nearest " + kind + "s") + ", nearest first" + planned + ":"), false);
      for (int i : shown) {
         Finds.Find f = found.get(i);
         Atlas.Site s = of.get(i);
         Component line = Component.literal(f.name()).withStyle(ChatFormatting.GOLD)
            .append(Component.literal(" in " + s.tier().label() + " #" + s.id() + " at ").withStyle(ChatFormatting.RESET))
            .append(coordinates(ctx, f.x(), f.z(), at));
         ctx.getSource().sendSuccess(() -> line, false);
      }

      return shown.size();
   }

   /**
    * A place's green [x, y, z] that fills in a teleport (the height where its chunk is loaded), and how far it is (the
    * Roads mod's /s2 roads too, 1h.18).
    */
   public static Component coordinates(CommandContext<CommandSourceStack> ctx, double px, double pz, Vec3 from) {
      int x = (int)Math.floor(px);
      int z = (int)Math.floor(pz);
      boolean loaded = ctx.getSource().getLevel().hasChunk(x >> 4, z >> 4);
      String y = loaded ? String.valueOf(ctx.getSource().getLevel().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z)) : "~";
      String up = loaded ? String.valueOf(Integer.parseInt(y) + 1) : "~";
      int distance = (int)Fast.hypot(x - from.x, z - from.z);
      return ComponentUtils.wrapInSquareBrackets(Component.translatable("chat.coordinates", x, y, z))
         .withStyle(style -> style.withColor(ChatFormatting.GREEN)
            .withClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, "/tp @s " + x + " " + up + " " + z))
            .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.translatable("chat.coordinates.tooltip"))))
         .append(Component.literal(" (" + distance + " blocks away)").withStyle(ChatFormatting.RESET));
   }

   /** Every site, nearest first (operators). */
   private static int list(CommandContext<CommandSourceStack> ctx) {
      Atlas atlas = PlanService.atlas();
      if (atlas == null) {
         ctx.getSource().sendSuccess(() -> Component.literal("No settlements planned yet."), false);
         return 0;
      }

      Vec3 at = ctx.getSource().getPosition();
      java.util.List<Atlas.Site> sites = new java.util.ArrayList<>(atlas.sites);
      sites.sort(java.util.Comparator.comparingDouble(s -> Fast.hypot(s.x() - at.x, s.z() - at.z)));
      for (int i = 0; i < Math.min(20, sites.size()); i++) {
         Atlas.Site s = sites.get(i);
         ctx.getSource().sendSuccess(() -> describe(ctx, s, at), false);
      }

      return sites.size();
   }

   private static Component describe(CommandContext<CommandSourceStack> ctx, Atlas.Site site, Vec3 from) {
      int x = (int)Math.round(site.x());
      int z = (int)Math.round(site.z());
      // The height only where the chunk is loaded (like /locate: asking would generate it).
      boolean loaded = ctx.getSource().getLevel().hasChunk(x >> 4, z >> 4);
      String y = loaded ? String.valueOf(ctx.getSource().getLevel().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z)) : "~";
      String up = loaded ? String.valueOf(Integer.parseInt(y) + 1) : "~";
      int distance = (int)Fast.hypot(x - from.x, z - from.z);
      Component coordinates = ComponentUtils.wrapInSquareBrackets(Component.translatable("chat.coordinates", x, y, z))
         .withStyle(style -> style.withColor(ChatFormatting.GREEN)
            .withClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, "/tp @s " + x + " " + up + " " + z))
            .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.translatable("chat.coordinates.tooltip"))));
      String layout = layout(site);
      return Component.literal(site.tier().label() + " #" + site.id() + (layout == null ? "" : " (" + layout.replace('_', ' ') + ")"))
         .withStyle(ChatFormatting.GOLD)
         .append(Component.literal(" at ").withStyle(ChatFormatting.RESET))
         .append(coordinates)
         .append(Component.literal(" (" + distance + " blocks away)"));
   }
}
