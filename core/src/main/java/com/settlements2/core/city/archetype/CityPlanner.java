/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.city.archetype;

import com.settlements2.core.Fast;
import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.Neighbourhoods;
import com.settlements2.core.city.Site;
import com.settlements2.core.terrain.BoundedTerrain;
import com.settlements2.core.terrain.SiteAnalysis;
import com.settlements2.core.terrain.TerrainSource;
import com.settlements2.core.watabou.building.Model;
import com.settlements2.core.watabou.util.Rnd;
import java.util.ArrayList;
import java.util.List;

/**
 * Plans one walled settlement: measures the site, picks an archetype that fits it (or takes the one given), places
 * the middle as the archetype wants, samples the recipe's ranges and plans the city. Each step draws from its own
 * stage seed. A recipe that cannot be planned falls back to a concentric city on the flattest ground.
 */
public final class CityPlanner {
   public record Planned(Recipe recipe, Tier tier, Site site, SiteFeatures features, Model.Options options, Model model, boolean fallback,
      List<Neighbourhoods.Neighbourhood> neighbourhoods, long seed) {
      /** The plan in block coordinates. */
      public CityPlan blocks() {
         return CityPlan.of(this);
      }
   }

   private final List<Recipe> recipes;
   /**
    * Whether a site the harbour fits is planned as one, not rolled among the layouts that fit (LIST-40 1n.14, the user:
    * "make settlements not generate on ftf beaches and coastlines, unless its a ocean settlement like harbour or pirate
    * cove"): the atlas's sea sites (Atlas.Site.sea), the only villagers' towns it lets near the sea.
    */
   private final boolean harbour;

   public CityPlanner(List<Recipe> recipes) {
      this(recipes, false);
   }

   private CityPlanner(List<Recipe> recipes, boolean harbour) {
      this.recipes = List.copyOf(recipes);
      this.harbour = harbour;
   }

   public static CityPlanner builtIn() {
      return new CityPlanner(Recipes.builtIn());
   }

   /** This planner, planning a site the harbour fits as a harbour when `harbour` (an atlas sea site, LIST-40 1n.14). */
   public CityPlanner harbours(boolean harbour) {
      return harbour == this.harbour ? this : new CityPlanner(this.recipes, harbour);
   }

   /** Whether it plans the sites the harbour fits as harbours (harbours). */
   public boolean harbour() {
      return this.harbour;
   }

   public List<Recipe> recipes() {
      return this.recipes;
   }

   public Recipe recipe(String path) {
      for (Recipe r : this.recipes) {
         if (r.path().equals(path) || r.id.equals(path)) {
            return r;
         }
      }

      throw new IllegalArgumentException("No archetype " + path);
   }

   /** The land round (x, z) analysed for a city of this many patches. */
   public static SiteAnalysis analyse(TerrainSource terrain, double x, double z, int patches) {
      return analyse(terrain, x, z, patches, Double.MAX_VALUE);
   }

   /**
    * The same, no farther out than `limit` blocks (a little beyond the tier's reach: nothing farther is built, and in
    * game every sample of the land costs a noise column).
    */
   public static SiteAnalysis analyse(TerrainSource terrain, double x, double z, int patches, double limit) {
      double unit = Site.DENSE_UNIT;
      double reach = Math.min(limit, (60.0 + patches * 8.0 * 2.6) * unit * 0.75);
      return SiteAnalysis.of(terrain, x, z, reach, Math.max(4.0, Math.round(unit * 2.0)));
   }

   /** A site's mean slope over which it is rough land (see plan): half the atlas's limit for rough sites. */
   public static final double ROUGH = 0.15;

   /** How far out the land is analysed for a tier: a fifth beyond its reach. */
   public static double analysisLimit(Tier tier) {
      return tier.reach * 1.2;
   }

   public static int patches(Tier tier, long seed) {
      if (!tier.walled()) {
         throw new IllegalArgumentException(tier + " is planned by the village planner");
      }

      return new Range(tier.minPatches, tier.maxPatches).sampleInt(StageRandom.of(seed, "patches"));
   }

   /** The recipes that suit this site and tier, with their weights (0 for those that do not). */
   public double[] weights(SiteFeatures f, Tier tier) {
      double[] w = new double[this.recipes.size()];
      for (int i = 0; i < w.length; i++) {
         Recipe r = this.recipes.get(i);
         if (!r.tiers.contains(tier) || !f.meets(r.requires)) {
            continue;
         }

         double weight = r.weight;
         for (var e : r.fit.entrySet()) {
            if (f.has(e.getKey())) {
               weight *= e.getValue();
            }
         }

         w[i] = weight;
      }

      return w;
   }

   /** A city of the tier at (x, z), of an archetype chosen to fit the site. */
   public Planned plan(TerrainSource terrain, double x, double z, Tier tier, long seed) {
      return this.choose(terrain, x, z, tier, seed, null);
   }

   /**
    * S2: a pillagers' site laid out as the villagers' town its tier reuses the plan of (Tier.planAs; the redesign,
    * docs/PILLAGERS-REDESIGN.md: the fortress a market town's, the citadel a town's), no nobles' mansion, its buildings
    * `kinds` (landmark names, the centre first) of `rooms` in place of the villagers' landmarks (Landmarks.pillagers);
    * no castle; with `fort` (blocks inside its wall; 0 none) a square fort that wide by the market square, `fortKinds`
    * (the keep first) inside it (the citadel's, PillagerPlanner); grown for room for its buildings no wider than `wide`
    * across its walls. The plan's tier is the villagers' one; PillagerPlanner makes it the pillagers' site.
    */
   public Planned planPillagers(TerrainSource terrain, double x, double z, Tier pillager, long seed, List<String> kinds, java.util.Map<String, double[]> rooms,
      List<String> fortKinds, double fort, double wide) {
      return this.choose(terrain, x, z, pillager.planAs(), seed, new Pillagers(kinds, rooms, fortKinds, fort, wide));
   }

   /** S2: what a pillagers' site planned as a villagers' town takes in place of its landmarks (planPillagers). */
   private record Pillagers(List<String> kinds, java.util.Map<String, double[]> rooms, List<String> fortKinds, double fort, double wide) {
   }

   private Planned choose(TerrainSource terrain, double x, double z, Tier tier, long seed, Pillagers pillagers) {
      int patches = patches(tier, seed);
      SiteAnalysis analysis = analyse(terrain, x, z, patches, analysisLimit(tier));
      SiteFeatures f = SiteFeatures.measure(terrain, analysis, x, z, patches, Site.DENSE_UNIT);
      double[] w = this.weights(f, tier);
      double total = 0.0;
      for (double v : w) {
         total += v;
      }

      Recipe chosen = this.recipe("concentric");
      // (An atlas sea site, LIST-40 1n.14: the harbour where it fits, whatever the roll and before the acropolis; a town by
      // the sea is a harbour or none. Not a pillagers' site: the atlas keeps theirs off the coast.)
      if (this.harbour && pillagers == null) {
         for (Recipe r : this.recipes) {
            if (r.path().equals("harbour") && r.tiers.contains(tier) && f.meets(r.requires)) {
               return this.compact(f, tier, seed, r, null, chosen);
            }
         }
      }

      // (Rough land round a peak: the terraced acropolis, made for mountains, whatever the roll; the user's 0y.8 pick
      // "Stricter, peaks kept", Atlas.ROUGH.)
      Recipe acropolis = this.recipe("acropolis");
      if (f.meanSlope > ROUGH && acropolis != null && acropolis.tiers.contains(tier) && f.meets(acropolis.requires)) {
         return this.compact(f, tier, seed, acropolis, pillagers, chosen);
      }

      if (total > 0.0) {
         double roll = StageRandom.of(seed, "archetype").nextFloat() * total;
         for (int i = 0; i < w.length; i++) {
            roll -= w[i];
            if (roll <= 0.0 && w[i] > 0.0) {
               chosen = this.recipes.get(i);
               break;
            }
         }
      }

      return this.compact(f, tier, seed, chosen, pillagers, this.recipe("concentric"));
   }

   /**
    * S2: the plan of `recipe`; a pillagers' site with a fort (the citadel) whose plan stands wider across its walls than its
    * `wide`, or has no room for its fort, planned again as `compact` (the concentric town) and the narrower kept (the
    * 2026-11-19 list's 1m.14, the user: "some of the pillager citadel settlement varaints are still too big, so make
    * them smaller": the high street's long towns 870 to 920 across, one with no fort at 740, where the concentric ones
    * stand 620 to 740 with theirs).
    */
   private Planned compact(SiteFeatures f, Tier tier, long seed, Recipe recipe, Pillagers pillagers, Recipe compact) {
      Planned p = this.plan(f, tier, seed, recipe, pillagers);
      if (pillagers == null || pillagers.fort() <= 0.0 || compact == null || compact == recipe
         || wallWide(p) <= pillagers.wide() && p.model().fabric != null && p.model().fabric.pillagerFort != null) {
         return p;
      }

      Planned q = this.plan(f, tier, seed, compact, pillagers);
      boolean fortP = p.model().fabric != null && p.model().fabric.pillagerFort != null;
      boolean fortQ = q.model().fabric != null && q.model().fabric.pillagerFort != null;
      return fortQ && !fortP || fortQ == fortP && wallWide(q) < wallWide(p) ? q : p;
   }

   /** A city of the given archetype, whether or not the site suits it (previews). */
   public Planned plan(TerrainSource terrain, double x, double z, Tier tier, long seed, Recipe recipe) {
      int patches = patches(tier, seed);
      SiteAnalysis analysis = analyse(terrain, x, z, patches, analysisLimit(tier));
      return this.plan(SiteFeatures.measure(terrain, analysis, x, z, patches, Site.DENSE_UNIT), tier, seed, recipe, null);
   }

   /**
    * The city; if it has fewer buildings than its tier allows (water or steep land took its wards), or no room inside its
    * walls for its nobles' mansion (S2, the user's pick "inside only, make adjustments if it doesnt fit", 2026-11-03: a
    * small market town's walls held no fortified mansion), planned again with about a third more wards, up to four
    * times (S2: and twice more, two wards more each, while it is short of its tier's buildings: since no market stall
    * counts, 1g.2, a river market town of 4 wards grown four times had 90 of its 100); else the one with its mansion and
    * the most buildings is kept. (S2: a pillagers' site so too while its buildings lack room, no wider across its walls
    * than its `wide`; the one with most of them kept.)
    */
   private Planned plan(SiteFeatures f, Tier tier, long seed, Recipe recipe, Pillagers pillagers) {
      Planned best = null;
      SiteFeatures g = f;
      // (S2: a site with a fort from FORT_WARDS wards: its fort beside the market square fits none smaller.)
      if (pillagers != null && pillagers.fort() > 0.0 && f.patches < FORT_WARDS) {
         g = SiteFeatures.measure(f.terrain, analyse(f.terrain, f.x, f.z, FORT_WARDS, analysisLimit(tier)), f.x, f.z, FORT_WARDS, f.unit);
      }

      boolean bestCastled = false;
      for (int grow = 0; grow <= GROWS_SHORT; grow++) {
         Planned p;
         try {
            p = this.planOnce(g, tier, seed, recipe, pillagers);
         } catch (com.settlements2.core.watabou.building.BuildError | IllegalStateException e) {
            // (S2, 1m.69: grown past the land within its wall reach, Model.Options.townKeep: the best so far.)
            if (best != null) {
               return best;
            }

            // (S2, 1m.69: its wall reach left it too little land for any plan ("No city after 200 attempts {Too little
            // land}", PillagerNoDocksTest): planned again without it, as before 1m.69, rather than no settlement; the
            // atlas still spaces its neighbours off its wall reach, Atlas.collide.)
            if (UNKEPT.get() || !tier.walled()) {
               throw e;
            }

            UNKEPT.set(true);
            try {
               return this.plan(f, tier, seed, recipe, pillagers);
            } finally {
               UNKEPT.set(false);
            }
         }
         boolean housed = !mansionMissing(p);
         int lacking = pillagersShort(p);
         // (S2, Q-E (the user's pick of 2026-11-05, "Move it to dry ground"): in the world, a town whose castle cannot stand
         // on its castle's land (a lake or creeks across it) planned again, as for a missing mansion; a plan whose castle
         // stands first among the rest. Not a pillagers' site: it has no castle. Not a city or a capital: planned again it
         // took minutes, and still none; a town's castle stands there instead, CastleWalls.draw, the user's pick "A town's
         // castle there".)
         boolean castled = pillagers != null || !com.settlements2.core.world.CastleWalls.castles() || !com.settlements2.core.world.CastleWalls.prebuilt()
            || tier == Tier.CITY || tier == Tier.CAPITAL
            || com.settlements2.core.city.CityPlan.castleStands(p);
         if (best == null || lacking < pillagersShort(best) || lacking == pillagersShort(best) && (castled && !bestCastled || castled == bestCastled
            && (housed && mansionMissing(best) || housed == !mansionMissing(best) && p.model().buildingCount() > best.model().buildingCount()))) {
            best = p;
            bestCastled = castled;
         }

         if (p.model().buildingCount() >= tier.minBuildings && housed && lacking == 0 && castled) {
            return p;
         }

         // (The last two tries only for a town short of its buildings, not for its mansion, castle or pillagers.)
         if (grow >= GROWS && p.model().buildingCount() >= tier.minBuildings) {
            return best;
         }

         // (Grown about a sixth wider a time: no more once that would pass the pick's width. A site with a fort three
         // wards more a time: its fort fits only near the pick's width, which a third more often passed by far, a town
         // 350 across grown to 530, 2026-11-04.)
         boolean fort = pillagers != null && pillagers.fort() > 0.0;
         double step = fort ? (g.patches + FORT_GROW) / (double)g.patches : 1.35;
         if (pillagers != null && lacking > 0 && wallWide(p) * Math.sqrt(step) > pillagers.wide()) {
            return best;
         }

         // (The last two tries two wards more each: a third more there took a river market town from 90 to 214, a town's.)
         int more = fort ? g.patches + FORT_GROW : grow >= GROWS ? g.patches + 2 : Math.max(g.patches + 2, (int)Math.ceil(g.patches * 1.35));
         g = SiteFeatures.measure(f.terrain, analyse(f.terrain, f.x, f.z, more, analysisLimit(tier)), f.x, f.z, more, f.unit);
      }

      return best;
   }

   /** S2, 1m.69: set while a walled settlement is planned again without its wall reach (Model.Options.townKeep), per thread. */
   private static final ThreadLocal<Boolean> UNKEPT = ThreadLocal.withInitial(() -> Boolean.FALSE);

   /** How many times a city is planned again with more wards; while it is short of its tier's buildings, GROWS_SHORT. */
   private static final int GROWS = 4;
   private static final int GROWS_SHORT = 6;
   /** S2: how many wards a pillagers' site with a fort grows by a time, and how many it has at least (plan; 3 and 22 for the 150 fort, before 1a.36). */
   private static final int FORT_GROW = 5;
   private static final int FORT_WARDS = 30;

   /** S2: how wide a plan's walls stand, the longer side of their box in blocks (0 unwalled). */
   private static double wallWide(Planned p) {
      Model m = p.model();
      if (m.wall == null || m.wall.shape == null || m.wall.shape.isEmpty()) {
         return 0.0;
      }

      double x0 = Double.POSITIVE_INFINITY;
      double z0 = Double.POSITIVE_INFINITY;
      double x1 = Double.NEGATIVE_INFINITY;
      double z1 = Double.NEGATIVE_INFINITY;
      for (com.settlements2.core.watabou.geom.Point v : m.wall.shape) {
         x0 = Math.min(x0, v.x);
         z0 = Math.min(z0, v.y);
         x1 = Math.max(x1, v.x);
         z1 = Math.max(z1, v.y);
      }

      return Math.max(x1 - x0, z1 - z0) * p.site().unit;
   }

   /** S2: how many of a pillagers' site's buildings found no room (Fabric.pillagersShort); none for the villagers' towns. */
   private static int pillagersShort(Planned p) {
      return p.model().fabric != null ? p.model().fabric.pillagersShort.size() : 0;
   }

   /** Whether a plan's nobles' mansion found no room inside its walls (Fabric.mansionMissing). */
   private static boolean mansionMissing(Planned p) {
      return p.model().fabric != null && p.model().fabric.mansionMissing;
   }

   private Planned planOnce(SiteFeatures f, Tier tier, long seed, Recipe recipe, Pillagers pillagers) {
      try {
         return this.attempt(f, tier, seed, recipe, recipe.centre, pillagers);
      } catch (IllegalStateException e) {
         Recipe fallback = this.recipe("concentric");
         Planned p = this.attempt(f, tier, seed, fallback, Recipe.Centre.FLAT, pillagers);
         return new Planned(p.recipe(), tier, p.site(), f, p.options(), p.model(), true, p.neighbourhoods(), seed);
      }
   }

   private Planned attempt(SiteFeatures f, Tier tier, long seed, Recipe recipe, Recipe.Centre centre, Pillagers pillagers) {
      SiteFeatures.Placement at = f.place(centre);
      if (Fast.hypot(at.x() - f.x, at.z() - f.z) > tier.maxMove()) {
         // Too far from the site: the plan must stay within the tier's reach of it (the atlas keeps that clear).
         at = f.near(tier.maxMove());
      }

      // The model reads the land only within the analysed square (its outer cells reach far beyond the reach).
      Site site = new Site(BoundedTerrain.over(f.terrain, f.analysis), f.analysis, at.x(), at.z(), f.unit);
      Model.Options o = options(recipe, tier, f.patches, seed, f, at);
      // (S2: a castle grown round its building keeps to the land the site always owns, its territory's core less the
      // clipping margin, round the site itself: the plan's middle may stand off it.)
      o.citadelKeep = new double[]{(f.x - at.x()) / f.unit, (f.z - at.z()) / f.unit,
         (tier.reach * com.settlements2.core.city.Territory.CORE - com.settlements2.core.city.CityPlan.CLIP_MARGIN - 8.0) / f.unit};
      // (S2, 1m.69: its wards, so its walls, only within Tier.wallReach of the site, the land its neighbours keep off.)
      // (Planned again without it, UNKEPT: as before 1m.69.)
      if (tier.walled() && !UNKEPT.get()) {
         o.townKeep = new double[]{(f.x - at.x()) / f.unit, (f.z - at.z()) / f.unit, tier.wallReach() / f.unit};
      }
      // (S2: a pillagers' site: no castle, no nobles' mansion, their buildings in place of the landmarks; the draws as a
      // villagers' town's.)
      if (pillagers != null) {
         // (The citadel's fort not a castle's ward: that held a square of 80-100 blocks only, at the town's edge or in
         // place of its market square, 2026-11-04. Its own square, Landmarks.pillagerFort.)
         o.citadel = false;
         o.mansionPlain = null;
         o.mansionFortified = null;
         o.pillagerKinds = pillagers.kinds();
         o.pillagerRooms = pillagers.rooms();
         o.pillagerFort = pillagers.fort();
         o.pillagerFortKinds = pillagers.fortKinds();
      }

      o.site(site);
      Model model;
      try {
         model = new Model(o);
      } catch (Model.CastleMoveFailed e) {
         // (S2, 1d.10: the castle moved off its wet land and that attempt failed: the city as it was before the move.)
         o.moveCastle = false;
         model = new Model(o);
      }
      return new Planned(recipe, tier, site, f, o, model, false, Neighbourhoods.of(model, StageRandom.of(seed, "names")), seed);
   }

   /** The recipe's ranges sampled for one city. */
   public static Model.Options options(Recipe recipe, Tier tier, int patches, long seed, SiteFeatures f, SiteFeatures.Placement at) {
      Rnd r = StageRandom.of(seed, "recipe:" + recipe.id);
      Model.Options o = new Model.Options().patches(patches).seed(StageRandom.seed(seed, "model") & 0x7fffffffL);
      o.tier = tier.id;
      int rings = Math.max(1, Math.min(4, recipe.rings(tier).sampleInt(r)));
      if (recipe.ringShares != null) {
         o.ringShares = recipe.ringShares;
         rings = recipe.ringShares.length;
      }

      o.rings(rings);
      // (S2: a city and a capital always have their castle, the user's CA-1 of 2026-10-18, 200 and 250 blocks wide, CA-2;
      // the draw is made all the same, so the rest of the plan's draws stay as they were.)
      boolean plazaDrawn = r.bool(recipe.plazaChance);
      boolean citadelDrawn = r.bool(recipe.citadelChance);
      // (The world's castles switch off: no castle, the draw made all the same.)
      o.flags(plazaDrawn, com.settlements2.core.world.CastleWalls.castles() && (citadelDrawn || tier == Tier.CITY || tier == Tier.CAPITAL), true);
      // (Since 2026-10-19 the castle is one big building inside its walls, the walls grown round it: a city's about 112
      // across, a capital's about 168, a town's 60 and a market town's 50 (the user's ~19:55: towns a smaller pentagon
      // castle; 75 and 62 reshaped the towns too much), its land a bailey (narrower in towns) and a rim wider all round,
      // CASTLES.md steps B2, B3 and P2.)
      o.citadelSize = switch (tier) {
         case CAPITAL -> 168.0;
         case CITY -> 112.0;
         case TOWN -> 60.0;
         case MARKET_TOWN -> 50.0;
         default -> 0.0;
      };
      o.citadelYard = com.settlements2.core.world.CastleWalls.bailey(tier.id) + com.settlements2.core.world.CastleWalls.RIM;
      // (The nobles' mansion's room, the user's picks of 2026-11-03 (docs/picks/core-0y4-landmarks.json mansion_merge):
      // towns and up the plain one where they have their castle, every town and market town without one the fortified
      // one; Model.growMansion, Landmarks.mansion.)
      if (tier == Tier.TOWN || tier == Tier.CITY || tier == Tier.CAPITAL) {
         o.mansionPlain = com.settlements2.core.world.Prebuilt.rooms("mansion")[0];
      }

      if (tier == Tier.MARKET_TOWN || tier == Tier.TOWN || tier == Tier.CITY || tier == Tier.CAPITAL) {
         o.mansionFortified = com.settlements2.core.world.Prebuilt.rooms("mansion_fortified")[0];
      }
      o.seeds = recipe.seeds;
      o.smoothWalls = recipe.seeds != Model.SeedPattern.GRID;
      o.aspect = recipe.aspect.sample(r);
      o.axisAngle = "valley".equals(recipe.axis) ? f.valleyAngle + (r.bool() ? Math.PI : 0.0) : r.nextFloat() * 2.0 * Math.PI;
      // Grids and main streets run along the world's axes where they can, so the houses on them are square to it
      // (user, 2026-10-13): a planned grid always, a valley's street when the valley is within 20 degrees of one.
      double quarter = Math.round(o.axisAngle / (Math.PI / 2.0)) * (Math.PI / 2.0);
      if (recipe.seeds == Model.SeedPattern.GRID || !"valley".equals(recipe.axis) || Math.abs(o.axisAngle - quarter) <= Math.toRadians(20.0)) {
         o.axisAngle = quarter;
      }
      // Far fewer fields round a market town (user, 2026-10-14): nearer in, and about half the farmland farmed.
      if (tier == Tier.MARKET_TOWN) {
         o.farmReach = 1.5;
         o.farmShare = 0.5;
         // And far more shops and stalls (user, 2026-10-14): four in five street fronts shops, two rows of stalls.
         o.shopShare = 0.8;
         o.stallRows = 2;
      }

      // Half the wall's thickness by tier (as WallLayout builds it), so buildings keep two blocks from its face.
      o.wallHalf = switch (tier) {
         case CITY -> 2.5;
         case CAPITAL -> 3.0;
         default -> 1.5;
      };
      o.growth = recipe.growth;
      o.slopeWeight = recipe.slopeWeight;
      o.riverCrossing = recipe.riverCrossing;
      o.bridges = Math.max(1, recipe.bridges.sampleInt(r));
      o.maxGates = recipe.gates.sampleInt(r);
      o.mergeDiscount = recipe.merge;
      o.wardWeights = recipe.wards;
      o.citadelAt = switch (recipe.citadel) {
         case HIGH_EDGE -> Model.CitadelAt.HIGH_EDGE;
         case CENTRE -> Model.CitadelAt.CENTRE;
         case NECK, TOWARD_PEAK -> Model.CitadelAt.NECK;
      };
      o.neckAngle = at.facing();
      if (recipe.seeds == Model.SeedPattern.AXIS) {
         o.approaches = new ArrayList<>(List.of(o.axisAngle, o.axisAngle + Math.PI));
      } else {
         int wanted = o.maxGates > 0 ? Math.min(3, o.maxGates) : 3;
         o.approaches = f.approaches(at.x(), at.z(), wanted, r);
      }

      return o;
   }
}
