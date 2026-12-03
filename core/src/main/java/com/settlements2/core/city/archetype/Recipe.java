/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.city.archetype;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.settlements2.core.watabou.building.Model;
import com.settlements2.core.watabou.wards.WardType;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * An archetype recipe (PLAN §6.3): which sites and tiers it suits, and the ranges its city is planned from. Recipes
 * are JSON in `data/settlements2/archetype/`; values given as [min, max] are sampled per city.
 */
public final class Recipe {
   /** Where the city's middle goes. */
   public enum Centre {
      /** Dry, flat, near the middle of the site. */
      FLAT,
      /** On a bank of the river near the middle, so the city grows over both banks. */
      RIVER,
      /** Inside a river loop. */
      MEANDER,
      /** On the shore of the sea or a lake, at a bay if there is one. */
      SHORE,
      /** On top of the hill. */
      PEAK,
      /** At the foot of the hill, on flat ground, with the hill to one side. */
      HILL_FOOT
   }

   /** Where the citadel goes. */
   public enum Citadel {
      HIGH_EDGE,
      CENTRE,
      /** Facing the neck of land (river loops, spurs). */
      NECK,
      /** On the side facing the hill. */
      TOWARD_PEAK
   }

   /** Hard requirements on the site; every one given must hold. */
   public record Requires(double riverMinWidth, double riverMaxWidth, double riverMaxDistance, double meanderMinScore,
      boolean water, double waterMaxDistance, double peakMinProminence, double peakMaxDistance, double maxSlope, boolean sea) {
      static Requires parse(JsonObject o) {
         JsonObject river = obj(o, "river");
         JsonObject meander = obj(o, "meander");
         JsonObject water = obj(o, "water");
         JsonObject peak = obj(o, "peak");
         JsonObject flat = obj(o, "flat");
         return new Requires(
            river == null ? -1.0 : num(river, "min_width", 4.0),
            river == null ? -1.0 : num(river, "max_width", 1000.0),
            river == null ? -1.0 : num(river, "max_distance", 0.5),
            meander == null ? -1.0 : num(meander, "min_score", 0.5),
            water != null,
            water == null ? -1.0 : num(water, "max_distance", 1.0),
            peak == null ? -1.0 : num(peak, "min_prominence", 15.0),
            peak == null ? -1.0 : num(peak, "max_distance", 1.0),
            flat == null ? -1.0 : num(flat, "max_slope", 0.15),
            // ("sea": true, that water the open sea, an ocean biome: the user's 0y.6, "harbor settlements should only
            // generate near ocean".)
            water != null && water.has("sea") && water.get("sea").getAsBoolean());
      }
   }

   public final String id;
   public final String name;
   public final Set<Tier> tiers;
   public final double weight;
   public final Requires requires;
   /** Soft fit: the weight is multiplied by each factor whose site feature is present (flat, hilly, river, ...). */
   public final Map<String, Double> fit;
   public final Centre centre;
   public final Model.SeedPattern seeds;
   /** GRID: rectangle length over width; AXIS: cost across the street over cost along it. */
   public final Range aspect;
   /** GRID and AXIS: "random", or "valley" (along the land's easiest direction). */
   public final String axis;
   public final Model.Growth growth;
   public final double slopeWeight;
   public final double riverCrossing;
   /** Rings per tier (the tier's usual count if absent). */
   public final Map<Tier, Range> rings;
   public final double[] ringShares;
   public final double citadelChance;
   public final Citadel citadel;
   public final double plazaChance;
   public final Range bridges;
   public final Range gates;
   public final double merge;
   /** Ward weights for the inner city (absent: the original's list). */
   public final Map<WardType, Double> wards;

   private Recipe(JsonObject o) {
      this.id = o.get("id").getAsString();
      this.name = o.has("name") ? o.get("name").getAsString() : this.id;
      this.tiers = EnumSet.noneOf(Tier.class);
      if (o.has("tiers")) {
         for (JsonElement t : o.getAsJsonArray("tiers")) {
            this.tiers.add(Tier.byId(t.getAsString()));
         }
      } else {
         for (Tier t : Tier.values()) {
            if (t.walled()) {
               this.tiers.add(t);
            }
         }
      }

      this.weight = num(o, "weight", 10.0);
      this.requires = Requires.parse(o.has("requires") ? o.getAsJsonObject("requires") : new JsonObject());
      this.fit = new LinkedHashMap<>();
      if (o.has("fit")) {
         for (Map.Entry<String, JsonElement> e : o.getAsJsonObject("fit").entrySet()) {
            this.fit.put(e.getKey(), e.getValue().getAsDouble());
         }
      }

      this.centre = Centre.valueOf(str(o, "centre", "flat").toUpperCase(Locale.ROOT));
      JsonObject seeds = obj(o, "seeds");
      this.seeds = Model.SeedPattern.valueOf(seeds == null ? "SPIRAL" : str(seeds, "pattern", "spiral").toUpperCase(Locale.ROOT));
      this.aspect = Range.parse(seeds == null ? null : seeds.get("aspect"), Range.of(1.0));
      this.axis = seeds == null ? "random" : str(seeds, "axis", "random");
      JsonObject growth = obj(o, "growth");
      this.growth = Model.Growth.valueOf(growth == null ? "DISTANCE" : str(growth, "mode", "distance").toUpperCase(Locale.ROOT));
      this.slopeWeight = growth == null ? 30.0 : num(growth, "slope", 30.0);
      this.riverCrossing = growth == null ? 3.0 : num(growth, "river_crossing", 3.0);
      this.rings = new EnumMap<>(Tier.class);
      JsonObject rings = obj(o, "rings");
      double[] shares = null;
      if (rings != null) {
         JsonObject count = obj(rings, "count");
         if (count != null) {
            for (Map.Entry<String, JsonElement> e : count.entrySet()) {
               this.rings.put(Tier.byId(e.getKey()), Range.parse(e.getValue(), Range.of(1.0)));
            }
         }

         if (rings.has("shares")) {
            var a = rings.getAsJsonArray("shares");
            shares = new double[a.size()];
            for (int i = 0; i < shares.length; i++) {
               shares[i] = a.get(i).getAsDouble();
            }
         }
      }

      this.ringShares = shares;
      JsonObject citadel = obj(o, "citadel");
      this.citadelChance = citadel == null ? 0.5 : num(citadel, "chance", 0.5);
      this.citadel = Citadel.valueOf(citadel == null ? "HIGH_EDGE" : str(citadel, "placement", "high_edge").toUpperCase(Locale.ROOT));
      this.plazaChance = num(o, "plaza", 1.0);
      this.bridges = Range.parse(o.get("bridges"), Range.of(3.0));
      this.gates = Range.parse(o.get("gates"), Range.of(0.0));
      this.merge = num(o, "merge", 0.6);
      if (o.has("wards")) {
         this.wards = new EnumMap<>(WardType.class);
         for (Map.Entry<String, JsonElement> e : o.getAsJsonObject("wards").entrySet()) {
            this.wards.put(WardType.valueOf(e.getKey().toUpperCase(Locale.ROOT)), e.getValue().getAsDouble());
         }
      } else {
         this.wards = null;
      }
   }

   public static Recipe parse(String json) {
      return new Recipe(JsonParser.parseString(json).getAsJsonObject());
   }

   /** The number of rings for a tier. */
   public Range rings(Tier tier) {
      return this.rings.getOrDefault(tier, Range.of(tier.rings));
   }

   /** The short name of the id ("settlements2:river_split" gives "river_split"). */
   public String path() {
      int colon = this.id.indexOf(':');
      return colon < 0 ? this.id : this.id.substring(colon + 1);
   }

   @Override
   public String toString() {
      return this.id;
   }

   private static JsonObject obj(JsonObject o, String key) {
      return o.has(key) && o.get(key).isJsonObject() ? o.getAsJsonObject(key) : null;
   }

   private static double num(JsonObject o, String key, double fallback) {
      return o.has(key) ? o.get(key).getAsDouble() : fallback;
   }

   private static String str(JsonObject o, String key, String fallback) {
      return o.has(key) ? o.get(key).getAsString() : fallback;
   }
}
