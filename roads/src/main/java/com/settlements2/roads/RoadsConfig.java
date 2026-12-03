/*
 * Settlements 2.0: Roads - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.roads;

import com.settlements2.core.road.RoadOptions;
import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * The Roads mod's settings (config/settlements2_roads-common.toml, and the mods list's Config button). The 36th list's
 * 1h.10 (the user's picks of 2026-11-13: "Each piece on/off", "Spacing", "Which get roads", "Road widths"): each new
 * world takes them as it is made and keeps them, saved with its roads (RoadOptions).
 */
public final class RoadsConfig {
   public static final ModConfigSpec SPEC;
   public static final ModConfigSpec.BooleanValue ENABLED;
   public static final ModConfigSpec.IntValue RADIUS;

   private static final String NEW_WORLDS = "New worlds only: each world keeps the settings it was made with.";

   public static final ModConfigSpec.BooleanValue LAMPS;
   public static final ModConfigSpec.BooleanValue MILESTONES;
   public static final ModConfigSpec.BooleanValue SIGNPOSTS;
   public static final ModConfigSpec.BooleanValue WELCOME;
   public static final ModConfigSpec.BooleanValue HUBS;
   public static final ModConfigSpec.BooleanValue EDGES;
   public static final ModConfigSpec.BooleanValue INNS;
   public static final ModConfigSpec.BooleanValue CAMPS;
   public static final ModConfigSpec.BooleanValue BEWARE;
   public static final ModConfigSpec.BooleanValue TRESTLES;
   public static final ModConfigSpec.BooleanValue LIGHTHOUSES;
   public static final ModConfigSpec.BooleanValue DOCKS;

   public static final ModConfigSpec.IntValue LAMP_APART;
   public static final ModConfigSpec.IntValue ROYAL_MILE;
   public static final ModConfigSpec.IntValue TRADE_MILE;
   public static final ModConfigSpec.IntValue INN_APART;
   public static final ModConfigSpec.IntValue CAMP_APART;
   public static final ModConfigSpec.IntValue LIGHTHOUSE_APART;
   public static final ModConfigSpec.IntValue DOCK_APART;

   public static final ModConfigSpec.BooleanValue CAPITALS;
   public static final ModConfigSpec.BooleanValue CITIES;
   public static final ModConfigSpec.BooleanValue MARKET_TOWNS;
   public static final ModConfigSpec.BooleanValue TOWNS;
   public static final ModConfigSpec.BooleanValue VILLAGES;
   public static final ModConfigSpec.BooleanValue HAMLETS;
   public static final ModConfigSpec.BooleanValue PILLAGERS;

   public static final ModConfigSpec.IntValue ROYAL_WIDTH;
   public static final ModConfigSpec.IntValue TRADE_WIDTH;
   public static final ModConfigSpec.IntValue LANE_WIDTH;
   public static final ModConfigSpec.IntValue TRACK_WIDTH;

   static {
      ModConfigSpec.Builder b = new ModConfigSpec.Builder();
      RoadOptions d = RoadOptions.DEFAULT;
      // (The order of 2026-11-19, the user's pick "Keep the 4 sections": the keys as they were, the sections in the order a
      // player thinks of them: which places get roads, how wide, what stands along them, how often.)
      ENABLED = b.comment("Plan and build roads in new worlds.").define("enabled", true);
      // (The user, 2026-11-11: "use the same radius for it ... also let users know it uses settlements radius if settlements
      // mod is installed".)
      RADIUS = b.comment("Roads are planned within this many blocks of the world's centre (a square of this half-size).",
         "NOT used when Settlements 2.0 is installed: the roads then use its radius (settlements2-common.toml, [world] radius),",
         "so roads and settlements cover the same area.").defineInRange("radius", 12000, 512, 30000);
      // (12000 since 2026-11-25 as Settlements 2.0's, the user: "set it to the same radius as settlements".)

      b.comment("Which kinds of settlement the roads join, and by what kind of road.", NEW_WORLDS).push("joined");
      CAPITALS = b.comment("Capitals, by royal roads.", NEW_WORLDS).define("capitals", d.capitals());
      CITIES = b.comment("Cities, by royal roads.", NEW_WORLDS).define("cities", d.cities());
      TOWNS = b.comment("Towns, by trade roads.", NEW_WORLDS).define("towns", d.towns());
      MARKET_TOWNS = b.comment("Market towns, by trade roads.", NEW_WORLDS).define("marketTowns", d.marketTowns());
      VILLAGES = b.comment("Villages, by lanes.", NEW_WORLDS).define("villages", d.villages());
      HAMLETS = b.comment("Hamlets, by tracks.", NEW_WORLDS).define("hamlets", d.hamlets());
      PILLAGERS = b.comment("The pillagers' camps, outposts and fortresses, by rough tracks with BEWARE signs.", NEW_WORLDS)
         .define("pillagerSites", d.pillagers());
      b.pop();

      b.comment("How wide each kind of road is paved, in blocks.", NEW_WORLDS).push("widths");
      ROYAL_WIDTH = b.comment("Royal roads, between the capitals and cities.", NEW_WORLDS).defineInRange("royalWidth", d.royalWidth(), 5, 9);
      TRADE_WIDTH = b.comment("Trade roads, to the towns and market towns.", NEW_WORLDS).defineInRange("tradeWidth", d.tradeWidth(), 3, 7);
      LANE_WIDTH = b.comment("Lanes, to the villages.", NEW_WORLDS).defineInRange("laneWidth", d.laneWidth(), 2, 7);
      TRACK_WIDTH = b.comment("Tracks, to the hamlets.", NEW_WORLDS).defineInRange("trackWidth", d.trackWidth(), 1, 7);
      b.pop();

      b.comment("What stands along the roads, each on or off.", NEW_WORLDS).push("pieces");
      LAMPS = b.comment("Lamp posts along the royal and trade roads, and at bridges, town gates, inns and camps.", NEW_WORLDS).define("lamps", d.lamps());
      MILESTONES = b.comment("Milestones beside the royal and trade roads.", NEW_WORLDS).define("milestones", d.milestones());
      SIGNPOSTS = b.comment("Signposts where roads meet.", NEW_WORLDS).define("signposts", d.signposts());
      WELCOME = b.comment("Welcome boards where a road reaches a town.", NEW_WORLDS).define("welcomeBoards", d.welcome());
      EDGES = b.comment("Hedges, fences and banners along stretches of road.", NEW_WORLDS).define("hedgesAndFences", d.edges());
      TRESTLES = b.comment("Timber trestles over narrow water on the lanes and tracks. Off: stone arch bridges there too.", NEW_WORLDS)
         .define("timberTrestles", d.trestles());
      HUBS = b.comment("Road hubs: a paved plaza with a roofed crossroads pavilion and its well, where a royal or trade road joins another.",
         NEW_WORLDS).define("roadHubs", d.hubs());
      INNS = b.comment("Roadside inns beside the royal roads: a small waystation of inn, stable, well and fields.", NEW_WORLDS).define("inns", d.inns());
      CAMPS = b.comment("Travellers' camps beside the trade roads.", NEW_WORLDS).define("camps", d.camps());
      DOCKS = b.comment("Roadside docks: a fisher hamlet and a village dock with its boats, where a road runs near the sea or a river 40 or more",
         "blocks wide, with a track from the road.", NEW_WORLDS).define("roadsideDocks", d.docks());
      LIGHTHOUSES = b.comment("Lighthouses on headlands near the roads (a ridge or headland with the sea on three sides), with a track from the",
         "nearest road.", NEW_WORLDS).define("lighthouses", d.lighthouses());
      BEWARE = b.comment("\"BEWARE! Pillagers ahead\" signs on the tracks to the pillagers' sites.", NEW_WORLDS).define("bewareSigns", d.beware());
      b.pop();

      b.comment("How far apart things stand along the roads, in blocks.", NEW_WORLDS).push("spacing");
      LAMP_APART = b.comment("Between lamp posts on the royal and trade roads (they alternate sides).", NEW_WORLDS)
         .defineInRange("lampSpacing", d.lampApart(), 16, 128);
      ROYAL_MILE = b.comment("Between milestones on a royal road.", NEW_WORLDS).defineInRange("royalMilestoneSpacing", d.royalMile(), 64, 2048);
      TRADE_MILE = b.comment("Between milestones on a trade road.", NEW_WORLDS).defineInRange("tradeMilestoneSpacing", d.tradeMile(), 64, 4096);
      INN_APART = b.comment("About this far between roadside inns, over all the royal roads.", NEW_WORLDS)
         .defineInRange("innSpacing", d.innApart(), 300, 8000);
      CAMP_APART = b.comment("About this far between travellers' camps, over all the trade roads.", NEW_WORLDS)
         .defineInRange("campSpacing", d.campApart(), 300, 8000);
      DOCK_APART = b.comment("At least this far between roadside docks.", NEW_WORLDS).defineInRange("dockSpacing", d.dockApart(), 300, 8000);
      LIGHTHOUSE_APART = b.comment("At least this far between lighthouses.", NEW_WORLDS).defineInRange("lighthouseSpacing", d.lighthouseApart(), 300,
         8000);
      b.pop();
      SPEC = b.build();
   }

   private RoadsConfig() {
   }

   /** The settings for a world being made, as the config says now. */
   static RoadOptions options() {
      return new RoadOptions(LAMPS.get(), MILESTONES.get(), SIGNPOSTS.get(), WELCOME.get(), HUBS.get(), EDGES.get(), INNS.get(), CAMPS.get(), BEWARE.get(),
         TRESTLES.get(), LAMP_APART.get(), ROYAL_MILE.get(), TRADE_MILE.get(), INN_APART.get(), CAMP_APART.get(), CAPITALS.get(), CITIES.get(), MARKET_TOWNS.get(),
         TOWNS.get(), VILLAGES.get(), HAMLETS.get(), PILLAGERS.get(), ROYAL_WIDTH.get(), TRADE_WIDTH.get(), LANE_WIDTH.get(), TRACK_WIDTH.get(),
         LIGHTHOUSES.get(), LIGHTHOUSE_APART.get(), DOCKS.get(), DOCK_APART.get());
   }
}
