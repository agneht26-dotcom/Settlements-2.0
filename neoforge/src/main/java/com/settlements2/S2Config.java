/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2;

import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.world.Atlas;
import java.util.EnumSet;
import java.util.Set;
import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * The mod's settings (config/settlements2-common.toml, and the mods list's Config button), in four sections by purpose
 * (the user's pick of 2026-11-19, "Sections by purpose", docs/picks/configs-2026-11-19.json): the world, the kinds of
 * settlement, the vanilla villages, performance. The world and settlements sections are saved with each world as its
 * settlements are planned: changed later, the world's settlements not yet built are planned again.
 */
public final class S2Config {
   public static final ModConfigSpec SPEC;

   private static final String SAVED = "Saved with the world: changed in a world already made, the settlements not yet built there are planned again.";

   // [world]
   public static final ModConfigSpec.BooleanValue ENABLED;
   public static final ModConfigSpec.IntValue RADIUS;
   public static final ModConfigSpec.DoubleValue DENSITY;

   // [settlements]
   public static final ModConfigSpec.BooleanValue CAPITALS;
   public static final ModConfigSpec.BooleanValue CITIES;
   public static final ModConfigSpec.BooleanValue TOWNS;
   public static final ModConfigSpec.BooleanValue MARKET_TOWNS;
   public static final ModConfigSpec.BooleanValue VILLAGES;
   public static final ModConfigSpec.BooleanValue HAMLETS;
   public static final ModConfigSpec.BooleanValue PILLAGERS;
   public static final ModConfigSpec.BooleanValue CASTLES;

   // [vanillaVillages]
   public static final ModConfigSpec.BooleanValue SUPPRESS_VILLAGES;
   public static final ModConfigSpec.IntValue VILLAGE_GAP;

   // [performance]
   public static final ModConfigSpec.BooleanValue WAIT_WHILE_LOADING;
   public static final ModConfigSpec.IntValue PLAN_THREADS;
   public static final ModConfigSpec.BooleanValue EXACT_TERRAIN;

   static {
      ModConfigSpec.Builder b = new ModConfigSpec.Builder();

      b.comment("Where settlements are made, and how many.").push("world");
      ENABLED = b.comment("Generate settlements in new chunks.").define("enabled", true);
      RADIUS = b.comment("Settlements are placed within this many blocks of the world's centre (a square of this half-size).",
         "Settlements 2.0: Roads uses the same area.", SAVED).defineInRange("radius", 12000, 512, 30000);
      // (12000 since 2026-11-25, the kingdoms, 1h.3: the user, "set the plan radius to 12km, this should be the defualt"; a
      // square 24 km across holds about four kingdoms, docs/picks/kingdoms-2026-11-25.json. It was 8192.)
      DENSITY = b.comment("How many settlements, against the plan's numbers (1: about one capital per 12 x 12 km, its kingdom's cities,",
         "towns and villages round it; 2: twice as many).", SAVED)
         .defineInRange("density", 1.0, 0.1, 3.0);
      b.pop();

      // (The user's pick of 2026-11-19, "Per-kind on/off" and "Castles on/off".)
      b.comment("Which kinds of settlement are made, each on or off.", SAVED).push("settlements");
      CAPITALS = b.comment("Capitals: the realm's biggest walled city, with its royal castle (about one per 12 x 12 km, each a kingdom).", SAVED).define("capitals", true);
      CITIES = b.comment("Cities: walled, with a castle.", SAVED).define("cities", true);
      TOWNS = b.comment("Towns: walled.", SAVED).define("towns", true);
      MARKET_TOWNS = b.comment("Market towns: walled, round a big market square.", SAVED).define("marketTowns", true);
      VILLAGES = b.comment("Villages: open, with their fields, green and church.", SAVED).define("villages", true);
      HAMLETS = b.comment("Hamlets: a few farms and cottages.", SAVED).define("hamlets", true);
      PILLAGERS = b.comment("The pillagers' sites: scout camps, outposts, war camps, fortresses, citadels, bandits' hideouts and pirates' coves.",
         SAVED).define("pillagerSites", true);
      CASTLES = b.comment("Castles in the towns, cities and capitals. Off: no castle anywhere (the rest of each town stays as it was).", SAVED)
         .define("castles", true);
      b.pop();

      // (The user's 34th list, 1f.2, "make it not replace vanila villages", the pick "Yes, with a gap"; the gap a setting
      // since the pick of 2026-11-19, "Vanilla village gap".)
      b.comment("Vanilla (and other mods') villages.").push("vanillaVillages");
      SUPPRESS_VILLAGES = b.comment("Do not generate vanilla (and modded) villages at all.",
         "Off: they generate, but none on a settlement's land or within the gap below of it.").define("disable", false);
      // (40 at least: the margin every other surface structure keeps, VillageFilter.MARGIN, so a village never spills onto
      // a settlement's land.)
      VILLAGE_GAP = b.comment("Blocks a vanilla village keeps from a settlement's land.").defineInRange("gap", 200, 40, 2000);
      b.pop();

      b.comment("How the planning runs: the settlements are the same either way.").push("performance");
      // (R17, ROADS.md §11.7: the user, "wait for everything".)
      WAIT_WHILE_LOADING = b.comment("A new world's loading screen waits (with a bar) until every settlement within the radius is planned,",
         "and Settlements 2.0: Roads' roads too when it is installed. Off: the world opens at once, settlements are planned in the background",
         "and each chunk waits for its own town's plan.").define("waitWhileLoading", true);
      PLAN_THREADS = b.comment("Threads planning settlements. 0: automatic (up to 8 while a new world's loading screen waits, up to 4 while playing).")
         .defineInRange("planThreads", 0, 0, 32);
      EXACT_TERRAIN = b.comment("Plan on the exact land (slow: milliseconds a sample) instead of the world's preliminary surface (fast, a few",
         "blocks off where the land is jagged). Each chunk's real ground is used when building either way.").define("exactTerrain", false);
      b.pop();
      SPEC = b.build();
   }

   private S2Config() {
   }

   /** The kinds of settlement the config leaves out. */
   public static Set<Tier> off() {
      Set<Tier> off = EnumSet.noneOf(Tier.class);
      if (!CAPITALS.get()) {
         off.add(Tier.CAPITAL);
      }

      if (!CITIES.get()) {
         off.add(Tier.CITY);
      }

      if (!TOWNS.get()) {
         off.add(Tier.TOWN);
      }

      if (!MARKET_TOWNS.get()) {
         off.add(Tier.MARKET_TOWN);
      }

      if (!VILLAGES.get()) {
         off.add(Tier.VILLAGE);
      }

      if (!HAMLETS.get()) {
         off.add(Tier.HAMLET);
      }

      if (!PILLAGERS.get()) {
         for (Tier t : Tier.values()) {
            if (t.pillager) {
               off.add(t);
            }
         }
      }

      return off;
   }

   /** The world's settings from the config (the area's centre is the caller's). */
   public static void into(Atlas.Options o) {
      o.half = RADIUS.get();
      o.density = DENSITY.get();
      o.off = off();
      // (Villages and hamlets were one setting, saved as `small`, until 2026-11-19: kept so a world saved before decodes.)
      o.small = VILLAGES.get() || HAMLETS.get();
      o.castles = CASTLES.get();
   }
}
