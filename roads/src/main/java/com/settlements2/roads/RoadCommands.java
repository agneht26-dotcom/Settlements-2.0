/*
 * Settlements 2.0: Roads - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.roads;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.settlements2.S2Events;
import com.settlements2.core.road.RoadFinds;
import com.settlements2.core.road.RoadFurniture;
import com.settlements2.core.road.RoadHubs;
import com.settlements2.core.road.RoadLine;
import com.settlements2.core.road.Waystations;
import java.util.Arrays;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

/**
 * `/s2 roads` (the 36th list's 1h.18, the user's "/s2 roads find commands for road mod, to find hubs, signs, road
 * bridges etc."): on its own the nearest of each kind and how many there are; `/s2 roads <hubs, signposts, milestones,
 * bridges, inns, camps>` the five nearest of one, nearest first, each with Settlements 2's green coordinates that fill in
 * a teleport. Operators only, as every /s2 command (it joins Settlements 2's /s2).
 */
final class RoadCommands {
   /** How many of one kind are shown. */
   static final int SHOWN = 5;

   private RoadCommands() {
   }

   static void register(RegisterCommandsEvent event) {
      var roads = Commands.literal("roads")
         .executes(ctx -> each(ctx))
         .then(Commands.argument("what", StringArgumentType.word())
            .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(Arrays.stream(RoadFinds.What.values()).map(w -> w.word), builder))
            .executes(ctx -> find(ctx, StringArgumentType.getString(ctx, "what"))));
      // (Brigadier joins this /s2 to Settlements 2's own, whichever is registered first: one /s2, operators only.)
      event.getDispatcher().register(Commands.literal("s2").requires(source -> source.hasPermission(2)).then(roads));
   }

   /** Every place of a kind on the roads as planned now (none before the roads are). */
   private static List<RoadFinds.Found> all(RoadFinds.What what) {
      List<RoadLine> lines = RoadService.lines();
      if (lines.isEmpty()) {
         return List.of();
      }

      List<RoadHubs.Hub> hubs = what == RoadFinds.What.HUB || what == RoadFinds.What.SIGNPOST
         ? RoadBuilder.hubs(lines).stream().filter(h -> !RoadBuilder.unfit(h)).toList() : List.of();
      List<RoadFurniture.Piece> pieces = what == RoadFinds.What.SIGNPOST || what == RoadFinds.What.MILESTONE ? RoadBuilder.furniture(lines) : List.of();
      Roadside.All sites = roadside(what) ? Roadside.ready() : null;
      List<Waystations.Site> inns = sites == null ? List.of() : sites.inns().stream().map(Roadside.Inn::site).toList();
      List<Waystations.Camp> camps = sites == null ? List.of() : sites.camps();
      List<com.settlements2.core.road.Lighthouses.Site> lights = sites == null ? List.of() : sites.lights().stream().map(Roadside.Light::site).toList();
      return RoadFinds.of(what, lines, hubs, pieces, inns, camps, lights);
   }

   /** Whether a kind is one Roadside works out (on the side, after the roads). */
   private static boolean roadside(RoadFinds.What what) {
      return what == RoadFinds.What.INN || what == RoadFinds.What.CAMP || what == RoadFinds.What.LIGHTHOUSE;
   }

   private static int find(CommandContext<CommandSourceStack> ctx, String word) {
      RoadFinds.What what = RoadFinds.What.of(word);
      if (what == null) {
         ctx.getSource().sendFailure(Component.literal("No \"" + word + "\" on the roads. Finds: "
            + String.join(", ", Arrays.stream(RoadFinds.What.values()).map(w -> w.word).toList()) + "."));
         return 0;
      }

      if (RoadService.lines().isEmpty()) {
         ctx.getSource().sendSuccess(() -> Component.literal("No roads planned yet."), false);
         return 0;
      }

      List<RoadFinds.Found> all = all(what);
      if (all.isEmpty()) {
         String why = roadside(what) && Roadside.ready() == null ? " (still being worked out)" : "";
         ctx.getSource().sendSuccess(() -> Component.literal("No " + what.word + " on the roads" + why + "."), false);
         return 0;
      }

      Vec3 at = ctx.getSource().getPosition();
      int count = all.size();
      ctx.getSource().sendSuccess(() -> Component.literal("The nearest road " + what.word + ", nearest first (" + count + " in all):"), false);
      for (RoadFinds.Found f : RoadFinds.nearest(all, at.x, at.z, SHOWN)) {
         Component line = Component.literal(f.name()).withStyle(ChatFormatting.GOLD)
            .append(Component.literal(" at ").withStyle(ChatFormatting.RESET))
            .append(S2Events.coordinates(ctx, f.x(), f.z(), at));
         ctx.getSource().sendSuccess(() -> line, false);
      }

      return count;
   }

   /** `/s2 roads`: the nearest of each kind, with how many there are. */
   private static int each(CommandContext<CommandSourceStack> ctx) {
      if (RoadService.lines().isEmpty()) {
         ctx.getSource().sendSuccess(() -> Component.literal("No roads planned yet."), false);
         return 0;
      }

      Vec3 at = ctx.getSource().getPosition();
      int shown = 0;
      ctx.getSource().sendSuccess(() -> Component.literal("The nearest on the roads (/s2 roads <" + String.join(", ",
         Arrays.stream(RoadFinds.What.values()).map(w -> w.word).toList()) + "> for the " + SHOWN + " nearest of one):"), false);
      for (RoadFinds.What what : RoadFinds.What.values()) {
         List<RoadFinds.Found> all = all(what);
         if (all.isEmpty()) {
            ctx.getSource().sendSuccess(() -> Component.literal("No " + what.word + "."), false);
            continue;
         }

         RoadFinds.Found f = RoadFinds.nearest(all, at.x, at.z, 1).get(0);
         int count = all.size();
         Component line = Component.literal(f.name()).withStyle(ChatFormatting.GOLD)
            .append(Component.literal(" (" + count + " in all) at ").withStyle(ChatFormatting.RESET))
            .append(S2Events.coordinates(ctx, f.x(), f.z(), at));
         ctx.getSource().sendSuccess(() -> line, false);
         shown++;
      }

      return shown;
   }
}
