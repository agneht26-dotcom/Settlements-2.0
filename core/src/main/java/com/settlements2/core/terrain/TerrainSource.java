/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.terrain;

/**
 * The land a settlement is planned on, in block coordinates: the ground's height and the water. In game this reads
 * the world generator (noise heights, biomes); in previews and tests it is synthetic or a terrain dump. Must be safe
 * to call from several threads.
 */
public interface TerrainSource {
   /** Height of the ground (the top solid block) at x, z; under water, the bed. */
   double height(double x, double z);

   /** The level of the sea (and the default water level). */
   int seaLevel();

   /** The water surface at x, z, or NaN where there is no water. */
   double waterSurface(double x, double z);

   /**
    * The ground and the water surface (NaN for none) at x, z together: {height, waterSurface}. A source that reads
    * both at once (in game, two noise lookups instead of three) overrides it.
    */
   default double[] sample(double x, double z) {
      return new double[]{this.height(x, z), this.waterSurface(x, z)};
   }

   default boolean water(double x, double z) {
      return !Double.isNaN(this.waterSurface(x, z));
   }

   /**
    * The water surface at x, z read block by block where this source reads the land on a coarser grid (a
    * {@link RasterTerrain}: a stream narrower than its step is missed or misplaced there). Read only along the lines that
    * need it: a street's or road's way over water, where a bridge must stand (the user's 0y.15, 2026-11-02).
    */
   default double fineWaterSurface(double x, double z) {
      return this.waterSurface(x, z);
   }

   /**
    * The same with no pond filled ({@link PondFill} takes the broken pieces of a narrow stream for ponds): for tracing
    * the streams through a town (Streams, the user's "Keep streams open", 2026-11-02).
    */
   default double openWaterSurface(double x, double z) {
      return this.fineWaterSurface(x, z);
   }

   /**
    * Whether block x, z lies in a cave's mouth: the ground there open down into a cave from `land`, where the land would
    * lie with no cave (this source's own height there), to well under it (LIST-40 1n.6, the user: "leave the area
    * surrounding the cave entrance empty(no fields or strucures) with hede around and no roads going over the cave
    * entrance"; the world/Caves). In game read on the world generator's final density, its noise caves; the synthetic and
    * dumped lands have none. A source wrapping another passes it on (with its own water). Unknown: false.
    */
   default boolean caveMouth(double x, double z, double land) {
      return false;
   }

   /** Whether x, z lies in a swamp or mangrove swamp (no settlement near one, the atlas's 1m.21). Unknown: false. */
   default boolean swamp(double x, double z) {
      return false;
   }

   /**
    * Whether x, z lies in one of Free TerraForged's wetland regions (its own terrain kind: pools and sand islands at the
    * water's level; no settlement or structure within Atlas.WETLAND_CLEAR of one, 1m.67). Unknown or no FTF: false.
    */
   default boolean wetland(double x, double z) {
      return false;
   }

   /** Whether a wetland lies within `clear` of x, z: read every Atlas.CELL / 2 blocks over the square round it. */
   default boolean wetlandNear(double x, double z, double clear) {
      int n = (int)Math.ceil(clear / 32.0);
      for (int a = -n; a <= n; a++) {
         for (int b = -n; b <= n; b++) {
            if (this.wetland(x + a * 32.0, z + b * 32.0)) {
               return true;
            }
         }
      }

      return false;
   }

   /** Whether x, z lies in woodland: a forest, taiga or jungle biome (M8's bandit hideouts). Unknown: false. */
   default boolean forest(double x, double z) {
      return false;
   }

   /**
    * The climate at x, z by its biome's base temperature, as Style.Climate's ordinal (0 temperate, 1 cold, 2 hot; its `of`,
    * as a town's style reads it): the atlas's one of each climate (the 36th list's 1h.11). Unknown: -1.
    */
   default int climate(double x, double z) {
      return -1;
   }

   /**
    * Whether x, z lies on the sea (an ocean biome), not a river or a lake: the waterfront's ocean-only buildings (the
    * user's picks of 2026-10-31). Unknown: false.
    */
   default boolean ocean(double x, double z) {
      return false;
   }

   /**
    * Whether x, z lies on a beach or a stony shore (Free TerraForged's beaches are the vanilla beach biomes): no
    * settlement but a harbour or a pirates' cove on one (LIST-40 1n.14, the user: "make settlements not generate on ftf
    * beaches and coastlines, unless its a ocean settlement like harbour or pirate cove"; Atlas.COAST_BACK). Unknown: false.
    */
   default boolean beach(double x, double z) {
      return false;
   }

   /**
    * Whether x, z lies in a river (the river biome: Free TerraForged's rivers and vanilla's), not a lake, a pond or the
    * sea: the atlas's meetings of rivers (LIST-40 1n.3, the user's pick of 2026-11-29 "Rivers only",
    * docs/picks/atlas-coast-rivers-2026-11-29.json). Read before the land: a biome read is cheap, kept. Unknown: water
    * that is not the sea's.
    */
   default boolean riverWater(double x, double z) {
      return this.water(x, z) && !this.ocean(x, z);
   }

   /**
    * Whether x, z lies on a frozen ocean (a frozen or deep frozen ocean biome): no harbour and no cove on it (the 29th
    * list's 1a.15, "no harbour settlement, if the ocean near it is frozen ocean biome", and 1a.48). Unknown: false.
    */
   default boolean frozenOcean(double x, double z) {
      return false;
   }

   /**
    * Whether x, z lies on barren ground a settlement is never laid on (LIST-41 1o.14, the user: "there shouldnt be
    * structures or roads or settlements parts on this biome, or biome feature"; their pick: frozen ocean (its icebergs and
    * packed ice), ice spikes and mushroom fields): the biome read at the sea level. An iceberg's column is packed ice with
    * no water over it, so the land reads as dry; this says it is not. Read through {@link #barrenLand}, which the
    * {@link Barren} switch can turn off for a test. Unknown: false.
    */
   default boolean barren(double x, double z) {
      return false;
   }

   /** {@link #barren} unless the per-thread switch {@link Barren#ON} is off (a test's own land compared with and without). */
   default boolean barrenLand(double x, double z) {
      return Barren.ON.get() && this.barren(x, z);
   }

   /** Water or barren ground: where no lot, field, hedge, pen, path, road or camp is laid (1o.14). */
   default boolean unfit(double x, double z) {
      return this.water(x, z) || this.barrenLand(x, z);
   }

   /**
    * Whether it snows at x, z: the biome's base temperature under 0.15, as a settlement's cold climate is read
    * (PlanService.style); its farmland more pens and fewer fields (the 29th list's 1a.19). Unknown: false.
    */
   default boolean cold(double x, double z) {
      return false;
   }

   /** Water depth at x, z (0 on land). */
   default double waterDepth(double x, double z) {
      double w = this.waterSurface(x, z);
      return Double.isNaN(w) ? 0.0 : Math.max(0.0, w - this.height(x, z));
   }

   /** Slope at x, z (rise per block), by central differences over `step` blocks. */
   default double slope(double x, double z, double step) {
      double dx = (this.height(x + step, z) - this.height(x - step, z)) / (2.0 * step);
      double dz = (this.height(x, z + step) - this.height(x, z - step)) / (2.0 * step);
      return Math.sqrt(dx * dx + dz * dz);
   }
}
