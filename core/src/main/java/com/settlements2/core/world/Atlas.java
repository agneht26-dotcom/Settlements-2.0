/*
 * Settlements 2 - licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.world;

import com.settlements2.core.Fast;
import com.settlements2.core.city.CityPlan;
import com.settlements2.core.city.Territory;
import com.settlements2.core.city.archetype.CityPlanner;
import com.settlements2.core.city.archetype.Recipe;
import com.settlements2.core.city.archetype.Recipes;
import com.settlements2.core.city.archetype.SiteFeatures;
import com.settlements2.core.city.archetype.StageRandom;
import com.settlements2.core.city.archetype.Tier;
import com.settlements2.core.terrain.TerrainSource;
import com.settlements2.core.watabou.util.Rnd;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * The atlas pass (PLAN §3.2, simplified for M4; M7 adds realms, borders and roads): the area is read once on a coarse
 * grid, then sites are chosen tier by tier, largest first, on dry, fairly level land, apart enough that each keeps its
 * town and near fields (the land farther out is shared with the neighbours: see {@link #territory}). Deterministic
 * from the world seed and the land.
 */
public final class Atlas {
   /** Grid spacing of the atlas (blocks). */
   public static final int CELL = 64;
   /**
    * No settlement within this many blocks of a swamp (1m.21, the user's screenshots of 2026-11-19, "swamps shouldnt get
    * any settlement around 500 block dsitance, they always get wierd bugs that is too hard to fix").
    */
   public static final double SWAMP_CLEAR = 500.0;
   /**
    * No settlement's land, nor a structure, within this many blocks of a Free TerraForged wetland (1m.67, the user's
    * screenshot of 2026-11-20, "dont put any strucutres or settlements on freeterraforged wetland terrain regions", their
    * pick "200 blocks away"): from the site, its land's reach (and the fifth its plan may move) and this.
    */
   public static final double WETLAND_CLEAR = 200.0;
   /**
    * LIST-40 1n.14 (the user: "make settlements not generate on ftf beaches and coastlines, unless its a ocean settlement
    * like harbour or pirate cove, etc."; their pick "All of it, 16 back", docs/picks/list40-answers-2026-11-26.json): a
    * settlement's whole land, its fields too, stays off the beaches and at least this many blocks back from the sea. A
    * pirates' cove keeps to its shore as before; a villagers' town the harbour fits (harbourReady) may stand by the sea as
    * a sea site, planned as a harbour (Site.sea); every other site is refused there, the next candidate tried.
    */
   public static final double COAST_BACK = 16.0;
   /**
    * How much farther the atlas keeps a site's land from the nearest coast cell it reads than COAST_BACK (1n.14): the grid
    * reads the land every CELL blocks, so the water's edge may lie up to about a cell and a half nearer than the nearest
    * cell in it (AtlasCoastTest's world: the sea 565 blocks off a market town, its nearest cell 640).
    */
   static final double COAST_SLACK = 1.5 * CELL;
   /** Whether plan() keeps the settlements off the coast (COAST_BACK, 1n.14); per thread, for tests. */
   static final ThreadLocal<Boolean> COAST = ThreadLocal.withInitial(() -> true);
   /**
    * The user, 2026-11-29 ("dont generate settlements of any kind on isalnds", docs/picks/no-island-settlements-2026-11-29.json):
    * no site of any tier, the pillagers' and the coves too, on an island: land the sea (an ocean's water, a frozen one's
    * too) closes round inside the area, ISLAND_MAX cells or fewer. Land that runs to the area's edge may go on past it and
    * is taken for the mainland, as is a landmass bigger than ISLAND_MAX (a continent). Lakes and rivers join the land.
    */
   static final ThreadLocal<Boolean> ISLANDS = ThreadLocal.withInitial(() -> true);
   /** The most cells (CELL x CELL each) an island may have (1024: about 4 km², 2.3 km across if round); a bigger one a continent. */
   static final int ISLAND_MAX = 1024;

   /** The harbour's recipe (its tiers, how near its sea must be), read once for the sea sites (1n.14). */
   private static final class Harbour {
      static final Recipe RECIPE = Recipes.load("harbour");
   }

   /**
    * How near the open sea must be to a sea site of this tier and seed for its harbour to fit (1n.14): the harbour's
    * requirement (its `water` max_distance) times the walled radius its planner measures it by (its seed's patches); 0 for a
    * tier no harbour is (villages, hamlets, the pillagers').
    */
   static double harbourReach(Tier tier, long seed) {
      if (tier.pillager || !tier.walled() || !Harbour.RECIPE.tiers.contains(tier)) {
         return 0.0;
      }

      return Harbour.RECIPE.requires.waterMaxDistance() * SiteFeatures.radius(CityPlanner.patches(tier, seed), com.settlements2.core.city.Site.DENSE_UNIT);
   }

   /**
    * Whether open sea (an ocean's water at the sea level, not frozen: what the harbour wants, SiteFeatures.measureWater)
    * lies within `reach` of (x, z), read on three rings, HARBOUR_RAYS each, the outer a tenth inside `reach` (the planner
    * reads the land more finely and may find it a little farther): a few dozen samples, only for a site placed by the sea.
    */
   static boolean harbourReady(TerrainSource t, double x, double z, double reach) {
      for (double f : new double[]{0.3, 0.6, 0.9}) {
         for (int k = 0; k < HARBOUR_RAYS; k++) {
            double a = k * 2.0 * Math.PI / HARBOUR_RAYS;
            double px = x + Math.cos(a) * reach * f;
            double pz = z + Math.sin(a) * reach * f;
            // (The biomes first, kept once read, the land only on the sea's: a coastal map's capitals and cities read every
            // ray of thousands of spots refused, 2026-11-29's smoke land reads 180 s.)
            if (!t.ocean(px, pz) || t.frozenOcean(px, pz)) {
               continue;
            }

            double w = t.waterSurface(px, pz);
            if (!Double.isNaN(w) && Math.abs(w - t.seaLevel()) < 1.5) {
               return true;
            }
         }
      }

      return false;
   }

   static final int HARBOUR_RAYS = 24;

   /**
    * LIST-40 1n.3 (the user: "dont generate any  large settlements on areas with 2 rivers at the same place"; their pick
    * "Market towns and up", docs/picks/list40-answers-2026-11-26.json): no market town, town, city or capital where two
    * rivers meet, or two run, round its walls. Rings round the site (RIVER_RINGS: shares of riverRing) are read every
    * RIVER_STEP blocks and the separate runs of a river's water on each counted (riverRuns; since the pick "Rivers only" of
    * 2026-11-29 not a lake's or a pond's): one river through crosses a ring twice, a meeting of two three times or more, on
    * two rings (riverMeets). Villages and hamlets may stay.
    */
   static final java.util.Set<Tier> RIVER_TIERS = java.util.EnumSet.of(Tier.MARKET_TOWN, Tier.TOWN, Tier.CITY, Tier.CAPITAL);
   /** As many runs of water round a site as a meeting of two rivers makes (1n.3). */
   static final int RIVER_MEET = 3;
   /** How far apart the ring's samples are (1n.3; blocks): the atlas's grid, a cell apart, misses Free TerraForged's narrow rivers. */
   static final double RIVER_STEP = 12.0;
   /** Whether plan() keeps the market towns and up off the meetings of rivers (1n.3); per thread, for tests. */
   static final ThreadLocal<Boolean> RIVER_MEETS = ThreadLocal.withInitial(() -> true);
   /**
    * The rings read, as shares of riverRing (1n.3): since the user's pick "Rivers only" (2026-11-29) a meeting shows on two
    * of them (RIVER_RINGS_MET), so one winding river crossing a ring three or four times is none; the last, outside the
    * walls' reach, the partner of the one at it, so a meeting by the walls' edge is still seen.
    */
   static final double[] RIVER_RINGS = {0.25, 0.5, 0.75, 1.0, 1.25};
   /** On how many rings RIVER_MEET runs make a meeting (1n.3, the pick "Rivers only"). */
   static final int RIVER_RINGS_MET = 2;

   /**
    * The outer ring a site of this tier is read on for rivers (1n.3; blocks from it): where its walls may come, the fifth of
    * its reach its plan may move its middle and twice its biggest walled radius (a town's wards grow round a river that
    * takes some of them), no farther than its walls may ever stand (Tier.wallReach): a market town's 299 (the user's market
    * town 150 stood across a meeting about 300 blocks from its site), a town's 430, a city's 664, a capital's 825.
    */
   static double riverRing(Tier tier) {
      return Math.min(tier.wallReach(), tier.maxMove() + 2.0 * SiteFeatures.radius(tier.maxPatches, com.settlements2.core.city.Site.DENSE_UNIT));
   }

   /**
    * Whether two rivers meet, or two run, within `ring` of (x, z) (1n.3): RIVER_MEET runs on RIVER_RINGS_MET of the rings
    * (RIVER_RINGS, the last a quarter outside `ring`). A river that rises inside the rings crosses none of them and is not read (a short
    * stream: AtlasRiverMeetTest's first streams, 560 long, slipped between rings of 440 and 880); the rivers that meet in
    * Free TerraForged come from far off.
    */
   static boolean riverMeets(TerrainSource t, double x, double z, double ring) {
      int met = 0;
      for (int k = 0; k < RIVER_RINGS.length; k++) {
         met += riverRuns(t, x, z, ring * RIVER_RINGS[k]) >= RIVER_MEET ? 1 : 0;
         if (met >= RIVER_RINGS_MET) {
            return true;
         }

         // (Not enough rings left to make a meeting.)
         if (met + RIVER_RINGS.length - 1 - k < RIVER_RINGS_MET) {
            return false;
         }
      }

      return false;
   }

   /**
    * How many separate runs of water that is not the sea's (a river's, a lake's) a ring of `radius` round (x, z) crosses
    * (1n.3), read every RIVER_STEP blocks: up to two dry samples between two wet ones (a sandbar, an island) one run, and
    * a run of fewer than RIVER_RUN samples (a brook, a pond) none.
    */
   static int riverRuns(TerrainSource t, double x, double z, double radius) {
      int n = Math.max(24, (int)Math.ceil(2.0 * Math.PI * radius / RIVER_STEP));
      boolean[] wet = new boolean[n];
      for (int k = 0; k < n; k++) {
         double a = k * 2.0 * Math.PI / n;
         double px = x + Math.cos(a) * radius;
         double pz = z + Math.sin(a) * radius;
         // (A river's water only, the pick "Rivers only" of 2026-11-29: not a lake or a pond; TerrainSource.riverWater reads the
         // biome before the land.)
         wet[k] = t.riverWater(px, pz);
      }

      boolean[] joined = wet.clone();
      for (int k = 0; k < n; k++) {
         if (!wet[k] && wet[(k - 1 + n) % n] && (wet[(k + 1) % n] || wet[(k + 2) % n])) {
            joined[k] = true;
            joined[(k + 1) % n] = true;
         }
      }

      // (From a dry sample round the ring and back to it: each run closed by the dry one after it.)
      int start = -1;
      for (int k = 0; k < n && start < 0; k++) {
         start = joined[k] ? -1 : k;
      }

      if (start < 0) {
         return 1;
      }

      int runs = 0;
      int length = 0;
      for (int s = 1; s <= n; s++) {
         if (joined[(start + s) % n]) {
            length++;
         } else {
            runs += length >= RIVER_RUN ? 1 : 0;
            length = 0;
         }
      }

      return runs;
   }

   /**
    * The fewest samples of a run of water a ring counts (1n.3): the rivers meant are wider than RIVER_STEP (the user's
    * screenshot, two of 40 to 80 blocks); a brook or a pond narrower is not one (a synthetic world's rings crossed them
    * by the dozen).
    */
   static final int RIVER_RUN = 2;

   /** A chosen site: its tier, centre, its own seed, and how far its plan may reach (blocks). */
   /**
    * A settlement's place; `moat`: a moat town (0s.10: its walls get a moat, the land round them flattened for it); `sea`: a
    * villagers' town let near the sea as a harbour (LIST-40 1n.14, COAST_BACK: planned as one where the harbour fits,
    * SettlementPlanner.builtIn(sea)).
    */
   public record Site(int id, Tier tier, double x, double z, long seed, double reach, boolean moat, boolean sea) {
      /** A site that is no sea site (the roads' stand-ins, the tests); the atlas's own always say which they are. */
      public Site(int id, Tier tier, double x, double z, long seed, double reach, boolean moat) {
         this(id, tier, x, z, seed, reach, moat, false);
      }

      /** Whether the site's plan may touch the square of blocks [minX, maxX] x [minZ, maxZ]. */
      public boolean touches(double minX, double minZ, double maxX, double maxZ) {
         double dx = Math.max(0.0, Math.max(minX - this.x, this.x - maxX));
         double dz = Math.max(0.0, Math.max(minZ - this.z, this.z - maxZ));
         // (By its land: Tier.landFactor.)
         double land = this.reach * this.tier.landFactor();
         return dx * dx + dz * dz <= land * land;
      }
   }

   /** Settings: the area (a square of half-size `half` round the centre) and how many of each tier per area. */
   public static final class Options {
      public double centreX;
      public double centreZ;
      public double half = 4096.0;
      /** Multiplies every tier's count (1: PLAN §4.1). */
      public double density = 1.0;
      /** Whether hamlets and villages are placed (the realm layer can leave them to M7). */
      public boolean small = true;
      /**
       * The kinds of settlement the world leaves out (the config's settlements section, the user's pick of 2026-11-19
       * "Per-kind on/off"); none by default.
       */
      public java.util.Set<Tier> off = java.util.EnumSet.noneOf(Tier.class);
      /** Whether the towns, cities and capitals have their castles (CastleWalls.CASTLES). */
      public boolean castles = true;
      /**
       * The most of a site's square that may be rugged ground (Grid.RUGGED_CELL) before the site is refused (Grid.RUGGED_SHARE; 1
       * allows all: the mean slope alone, as before).
       */
      public double ruggedShare = Grid.RUGGED_SHARE;
      /**
       * Whether the villagers' settlements but the capitals are likelier the nearer a capital (the kingdoms, 1h.3: the user's
       * pick "B: denser near the capital", Atlas.near); off, by their land alone as before.
       */
      public boolean nearCapital = true;
   }

   public final List<Site> sites;
   public final double centreX;
   public final double centreZ;
   public final double half;
   /**
    * For the log: by tier, the candidates refused for the coast (COAST_BACK, 1n.14; no harbour fits, or its harbour not
    * ready) and for a meeting of rivers (1n.3), of those tried; and the islands kept empty (ISLANDS). Empty where none was.
    */
   public String refusals = "";
   /** How many islands the area has, kept empty (ISLANDS; not saved: 0 for an atlas read back). */
   public int islands;
   /** Each site's territory, by id. */
   private final List<Territory> territories;

   /** The format of `encode`; a saved atlas of another format is planned afresh. */
   // (2 since 2026-10-15: the pillagers' camps; 3: their outposts, placed before the camps; 4: their war camps, placed
   // before both. An atlas saved before is planned afresh: its villages the same, its camps moved where new ones stand.)
   // (5: their fortresses; fortresses and war camps placed before the villages, which may move from where they stood.)
   // (6: the warlords' citadels, placed before the fortresses; 7: the bandits' hideouts; 8: the pirates' coves.)
   // (9: the moat towns, one or two a region: the sites are where they were.)
   public static final int FORMAT = 9;

   /** A region's side (blocks): every two side by side (along x) share one moat town (see moats). */
   static final double REGION = 4096.0;
   /**
    * No moat town where the land round its walls is steeper than this (mean slope, as `Grid.roughness`; the user's
    * 0w.54: "if the terrain is too steep dont generate a moat settlement there, meaning u can ignore 1 moat settlement per
    * 2 region rule"). Hilly land here runs about 0.035, plains under 0.01.
    */
   static final double MOAT_STEEP = 0.08;
   /**
    * The most water a capital's or a city's land round it should hold (the others: 0.45). Capital 1 of the roads' 4096
    * world (-1222, -63, 2026-11-11) stood on wet land (up to 0.45 allowed) and found no city ("Too little land" 142 times); the
    * user's pick of 2026-11-12, "Both": drier spots for them, and one that still fails planned a size smaller
    * (SettlementPlanner.smaller).
    */
   static final double BIG_WET = 0.25;
   /** Added to the score of a capital's or a city's spot wetter than BIG_WET: after every drier one (under 1e8, kept). */
   static final double WETTER = 1e6;
   /** The tiers that may be moat towns (the walls a moat goes round: WallLayout). */
   static final java.util.Set<Tier> MOAT_TIERS = java.util.EnumSet.of(Tier.TOWN, Tier.CITY, Tier.CAPITAL);

   /**
    * The atlas as text, to be saved with the world (PLAN M4: "plans saved with the world instead of worked out again at
    * each start"): a header line with the format and the options, then a line per site.
    */
   public String encode(Options o) {
      StringBuilder b = new StringBuilder();
      b.append(FORMAT).append(' ').append(o.centreX).append(' ').append(o.centreZ).append(' ').append(o.half).append(' ').append(o.density)
         .append(' ').append(o.small);
      String more = more(o);
      if (more != null) {
         b.append(' ').append(more);
      }

      b.append('\n');
      for (Site s : this.sites) {
         b.append(s.id()).append(' ').append(s.tier().name()).append(' ').append(s.x()).append(' ').append(s.z()).append(' ').append(s.seed())
            .append(' ').append(s.reach()).append(' ').append(s.moat());
         // (A sea site's line an eighth word, LIST-40 1n.14: the other lines as before, so a world saved before reads the
         // same, and its format is not changed, which would plan its atlas afresh.)
         if (s.sea()) {
            b.append(" sea");
         }

         b.append('\n');
      }

      return b.toString();
   }

   /**
    * The header's seventh field (since 2026-11-19): the kinds left out and the castles switch, as
    * "off=VILLAGE+HAMLET;castles=false"; null when all are on, and the header then keeps its six fields (a world saved
    * before decodes as it was).
    */
   static String more(Options o) {
      if (o.off.isEmpty() && o.castles) {
         return null;
      }

      StringBuilder b = new StringBuilder("off=");
      for (Tier t : Tier.values()) {
         if (o.off.contains(t)) {
            b.append(b.length() > 4 ? "+" : "").append(t.name());
         }
      }

      return b.append(";castles=").append(o.castles).toString();
   }

   /** An atlas saved by `encode`, or null if there is none, its format is another or it was made with other options. */
   public static Atlas decode(String text, Options o) {
      if (text == null || text.isBlank()) {
         return null;
      }

      String[] lines = text.split("\n");
      String[] head = lines[0].trim().split(" ");
      try {
         String more = more(o);
         if (head.length != (more == null ? 6 : 7) || more != null && !more.equals(head[6]) || Integer.parseInt(head[0]) != FORMAT || Double.parseDouble(head[1]) != o.centreX
            || Double.parseDouble(head[2]) != o.centreZ || Double.parseDouble(head[3]) != o.half || Double.parseDouble(head[4]) != o.density
            || Boolean.parseBoolean(head[5]) != o.small) {
            return null;
         }

         List<Site> sites = new ArrayList<>();
         for (int i = 1; i < lines.length; i++) {
            String[] f = lines[i].trim().split(" ");
            if (f.length != 7 && f.length != 8) {
               continue;
            }

            sites.add(new Site(Integer.parseInt(f[0]), Tier.valueOf(f[1]), Double.parseDouble(f[2]), Double.parseDouble(f[3]), Long.parseLong(f[4]),
               Double.parseDouble(f[5]), Boolean.parseBoolean(f[6]), f.length == 8 && "sea".equals(f[7])));
         }

         return new Atlas(sites, o);
      } catch (RuntimeException e) {
         return null;
      }
   }

   private Atlas(List<Site> sites, Options o) {
      this.sites = List.copyOf(sites);
      this.centreX = o.centreX;
      this.centreZ = o.centreZ;
      this.half = o.half;
      List<Territory> t = new ArrayList<>();
      for (Site site : this.sites) {
         t.add(this.share(site));
      }

      this.territories = List.copyOf(t);
   }

   /** How far each tier's plan reaches from its centre, fields included (blocks; the plan is cut there). */
   public static double reach(Tier tier) {
      return tier.reach;
   }

   /**
    * How far apart two sites must be: their cores (see {@link Territory}) apart, with the plan's margin on each side.
    * Their reaches may overlap; the land between is shared (see {@link #territory}).
    */
   public static double apart(double a, double b) {
      return Territory.CORE * (a + b) + 2.0 * CityPlan.CLIP_MARGIN;
   }

   /** Two large settlements (towns, cities, capitals) stand at least this many times their reaches apart. */
   public static final double LARGE_APART = 1.1;

   /**
    * How far apart two sites of these tiers must be: as {@link #apart(double, double)}, and two large settlements
    * (towns and up) further, so their lands never meet (user, 2026-10-13: "a minimum distance between bigger
    * settlements so no two large settlements are too close to each other").
    */
   public static double apart(Tier ta, double a, Tier tb, double b) {
      double need = apart(a, b);
      if (!ta.pillager && !tb.pillager && ta.ordinal() >= Tier.TOWN.ordinal() && tb.ordinal() >= Tier.TOWN.ordinal()) {
         need = Math.max(need, LARGE_APART * (a + b));
      }

      // (Two pillagers' or pirates' sites of one kind as far apart as two large settlements: the 39th list's 1k.5, the
      // user, 2026-11-14: "the minimum distance between same type of settlements should apply to pillager and pirate
      // settlements too". A saved atlas keeps its sites.)
      if (ta == tb && ta.pillager) {
         need = Math.max(need, LARGE_APART * (a + b));
      }

      // A pillagers' camp keeps CAMP_APART from a villager town or bigger's walls (docs/PILLAGERS.md: "P1 to P3 at
      // least 400 blocks from any villager town or bigger").
      Tier camp = ta.pillager ? ta : tb.pillager ? tb : null;
      Tier town = camp == ta ? tb : ta;
      // (And a pillagers' site's land never meets a villagers' settlement's, of any size: the 29th list's 1a.6, "pillager
      // settlements further away from the villager settlements, right now they are overlaping"; the user's pick "Apart,
      // keep 1 in 6". Not the bandits' hideouts and the pirates' coves, which are not the pillagers'.)
      if (camp != null && !town.pillager && camp != Tier.HIDEOUT && camp != Tier.COVE) {
         need = Math.max(need, PILLAGER_APART * (a + b));
      }

      if (camp != null && !town.pillager && town.ordinal() >= Tier.TOWN.ordinal() && town.ordinal() <= Tier.CAPITAL.ordinal()) {
         need = Math.max(need, (camp == ta ? b : a) * 0.5 + CAMP_APART);
      }

      need = Math.max(need, foeApart(ta, a, tb, b));
      // A fortress or a citadel keeps FORT_APART from a capital ("P4 and P5 at least 1000 from a capital").
      if ((camp == Tier.FORTRESS || camp == Tier.CITADEL) && town == Tier.CAPITAL) {
         need = Math.max(need, (camp == ta ? b : a) * 0.5 + FORT_APART);
      }

      return need;
   }

   /**
    * Every pillagers' and pirates' site FOE_CLEAR from a town's, a city's and a capital's land, boundary to boundary (1m.34,
    * docs/picks/foes-apart-2026-11-19.json; a cove COVE_CLEAR), from their full reaches (an outpost's closer() is for its
    * other neighbours); 0 for any other pair.
    */
   static double foeApart(Tier ta, double a, Tier tb, double b) {
      Tier camp = ta.pillager ? ta : tb.pillager ? tb : null;
      Tier town = camp == ta ? tb : ta;
      if (camp != null && !town.pillager && town.ordinal() >= Tier.TOWN.ordinal() && town.ordinal() <= Tier.CAPITAL.ordinal()) {
         return Territory.CORE * (a + b) + foeClear(camp);
      }

      return 0.0;
   }

   /** A pillagers' site and a villagers' settlement stand at least this many times their reaches apart (1a.6). */
   public static final double PILLAGER_APART = 1.0;
   /** A pillagers' camp stands this many blocks off a villager town's walls (about half its reach from its middle). */
   public static final double CAMP_APART = 400.0;
   /**
    * A pillagers' or pirates' site's land stands this many blocks off a town's, a city's or a capital's (their lands'
    * boundaries, Territory.CORE of their reaches) and off the royal roads (1m.34, the user's list of 2026-11-19 morning:
    * "no pillager settlements or pirate settlements in 1000 block distance of cities, castles or royal roads"; their
    * answer "1000 blocks from towns, cities, castles. but should be measured from the boundaries and not the center of
    * the settlement").
    */
   public static final double FOE_CLEAR = 1000.0;
   /**
    * A pirates' cove's land keeps only this many (the user's "Coves 500 clear", docs/picks/coves-clear-2026-11-19.json: at
    * FOE_CLEAR the coasts, where the towns and royal roads crowd, kept 9 coves of 23).
    */
   public static final double COVE_CLEAR = 500.0;

   /**
    * A road lighthouse and a roadside dock keep this many blocks off every pillagers' and pirates' site's land (1m.33,
    * the user's "500 blocks", docs/picks/lights-docks-foes-2026-11-19.json).
    */
   public static final double ROADSIDE_FOE_GAP = 500.0;

   /**
    * Whether the box {minX, minZ, maxX, maxZ} comes within `gap` of a pillagers' or pirates' site's land (Territory.CORE of
    * its reach round its middle).
    */
   public boolean nearFoe(double[] b, double gap) {
      for (Site s : this.sites) {
         if (s.tier().pillager) {
            double dx = Math.max(0.0, Math.max(b[0] - s.x(), s.x() - b[2]));
            double dz = Math.max(0.0, Math.max(b[1] - s.z(), s.z() - b[3]));
            if (Fast.hypot(dx, dz) < gap + Territory.CORE * s.reach()) {
               return true;
            }
         }
      }

      return false;
   }

   /** Whether the box {minX, minZ, maxX, maxZ} comes within `gap` of any site's land (Territory.CORE of its reach). */
   public boolean nearLand(double[] b, double gap) {
      for (Site s : this.sites) {
         double dx = Math.max(0.0, Math.max(b[0] - s.x(), s.x() - b[2]));
         double dz = Math.max(0.0, Math.max(b[1] - s.z(), s.z() - b[3]));
         if (Fast.hypot(dx, dz) < gap + Territory.CORE * s.reach()) {
            return true;
         }
      }

      return false;
   }

   /** How far a pillagers' or pirates' site of this tier keeps its land off the towns' lands and the royal roads. */
   public static double foeClear(Tier camp) {
      return camp == Tier.COVE ? COVE_CLEAR : FOE_CLEAR;
   }

   /**
    * The royal roads as the atlas sees them before they are planned: straight lines joining the cities and capitals
    * placed so far, a tree of the shortest (Network joins them with a spanner of these and more; the roads bend round the
    * land, so FOE_CLEAR has room to spare).
    */
   static List<double[]> royalLines(List<Site> sites) {
      List<Site> big = new ArrayList<>();
      for (Site s : sites) {
         if (s.tier() == Tier.CITY || s.tier() == Tier.CAPITAL) {
            big.add(s);
         }
      }

      List<double[]> lines = new ArrayList<>();
      if (big.size() < 2) {
         return lines;
      }

      boolean[] in = new boolean[big.size()];
      in[0] = true;
      for (int k = 1; k < big.size(); k++) {
         int bi = -1;
         int bj = -1;
         double best = Double.MAX_VALUE;
         for (int i = 0; i < big.size(); i++) {
            if (!in[i]) {
               continue;
            }

            for (int j = 0; j < big.size(); j++) {
               if (in[j]) {
                  continue;
               }

               double d = Fast.hypot(big.get(i).x() - big.get(j).x(), big.get(i).z() - big.get(j).z());
               if (d < best) {
                  best = d;
                  bi = i;
                  bj = j;
               }
            }
         }

         in[bj] = true;
         lines.add(new double[]{big.get(bi).x(), big.get(bi).z(), big.get(bj).x(), big.get(bj).z()});
      }

      return lines;
   }

   /**
    * The sites without the pillagers' and pirates' within FOE_CLEAR of a royal road (a city placed in a later pass than
    * theirs joins the roads after they stood), numbered again in order (1m.34).
    */
   static List<Site> clearOfRoyal(List<Site> sites) {
      List<double[]> royal = royalLines(sites);
      List<Site> kept = new ArrayList<>();
      for (Site s : sites) {
         boolean near = false;
         for (double[] l : royal) {
            near |= s.tier().pillager && Shapes.segment(s.x(), s.z(), new double[]{l[0], l[1]}, new double[]{l[2], l[3]}) < foeClear(s.tier()) + Territory.CORE * s.reach();
         }

         if (!near) {
            kept.add(new Site(kept.size(), s.tier(), s.x(), s.z(), s.seed(), s.reach(), s.moat(), s.sea()));
         }
      }

      return kept;
   }

   /** A fortress or a citadel stands this many blocks off a capital's walls. */
   public static final double FORT_APART = 1000.0;

   /** The land a site's plan may use: its reach, shared with the sites whose reach overlaps it. */
   public Territory territory(Site site) {
      return this.territories.get(site.id());
   }

   private Territory share(Site site) {
      List<double[]> others = new ArrayList<>();
      // (Each by its land, villages' and hamlets' wider than their spacing: Tier.landFactor. Every site's the same way, so
      // the land between two is shared once.)
      double mine = site.reach() * site.tier().landFactor();
      for (Site t : this.sites) {
         double theirs = t.reach() * t.tier().landFactor();
         if (t != site && Fast.hypot(t.x() - site.x(), t.z() - site.z()) < theirs + mine) {
            others.add(new double[]{t.x(), t.z(), theirs * Territory.CORE});
         }
      }

      return new Territory(site.x(), site.z(), mine, others);
   }

   /**
    * One of each tier for every so many square blocks (PLAN §4.1): the realm's numbers (a realm about 6000 blocks across),
    * spread into kingdoms (spread()).
    */
   static double areaPer(Tier tier) {
      return realmAreaPer(tier) * spread(tier);
   }

   /**
    * The kingdoms (the 36th list's 1h.3; the user's picks of 2026-11-25, docs/picks/kingdoms-2026-11-25.json): a capital
    * about every 12 km ("1/4 or one per 12 km seams good"), and the rest "Big 1/4, small ones 1/2": capitals, cities and
    * towns a quarter as many for the area as the realm's numbers, market towns, villages and hamlets half; about 660
    * villagers' settlements in the 24 km square of the new 12000 radius, as many as the 16 km one of 8192 had. The pillagers'
    * sites keep their one in six (oneInSix): spread as the villagers are (FOE_SPREAD), so the citadels and fortresses placed
    * before the market towns, which oneInSix never thins, are as many for the villagers as before.
    */
   static double spread(Tier tier) {
      if (tier.pillager) {
         return FOE_SPREAD;
      }

      return tier.ordinal() >= Tier.TOWN.ordinal() ? 4.0 : 2.0;
   }

   /**
    * How much wider the pillagers' (and the bandits' and pirates') sites are spread: the villagers' settlements a realm's
    * numbers give for an area against the kingdoms' (spread()), 2.459 against 1.143 a square kilometre.
    */
   static final double FOE_SPREAD = 2.15;

   /** The realm's numbers (before the kingdoms, 1h.3): one of each tier for every so many square blocks. */
   private static double realmAreaPer(Tier tier) {
      return switch (tier) {
         // (Fewer hamlets and villages since the pillagers' land stands wholly apart from theirs, which left the pillagers'
         // sites placed after the villages less room: the 29th list's 1a.6 and the user's pick "Apart, keep 1 in 6", their
         // one in six kept. They were one per 350 and 600 blocks square, more than found room.)
         case HAMLET -> 1300.0 * 1300.0;
         case VILLAGE -> 1100.0 * 1100.0;
         case MARKET_TOWN -> 1200.0 * 1200.0;
         case TOWN -> 2000.0 * 2000.0;
         case CITY -> 6000.0 * 6000.0 / 2.5;
         case CAPITAL -> 6000.0 * 6000.0;
         // About one pillagers' site for every six settlements (the user's pick "1 in 6", citadel_3 of 2026-11-03; it was
         // one in four), scout camps the most of them.
         // (Fewer scout camps since outposts stand nearer their neighbours, closer(): still one in six, the user's pick
         // "Keep 1 in 6" of 2026-11-04; 61 a whole world, now about 42.)
         case SCOUT_CAMP -> 2530.0 * 2530.0;
         case OUTPOST -> 3450.0 * 3450.0;
         case WAR_CAMP -> 3800.0 * 3800.0;
         // (Fortresses and citadels one or two a region: the user, 2026-10-15.)
         case FORTRESS -> 4500.0 * 4500.0;
         case CITADEL -> 6000.0 * 6000.0;
         // (Bandits' hideouts in the woods, outside the pillagers' one in four: P-11.)
         case HIDEOUT -> 2400.0 * 2400.0;
         // (Pirates' coves on the sea coasts, about as many as outposts there: P-12.)
         case COVE -> 2400.0 * 2400.0;
      };
   }

   /**
    * How much nearer its neighbours a new site of this tier may stand (its reach times this): outposts, placed after the
    * villages, found room for 4 to 9 in a whole world against 19 war camps (the user's "yes more outposts", 2026-11-04);
    * at 0.8 all 23 wanted stand, the villages and war camps as many as before, fewer scout camps keeping the pillagers'
    * one in six (areaPer; the user's "Keep 1 in 6"), the hideouts 21-28 (26) and the hamlets about as before.
    */
   static double closer(Tier tier) {
      return tier == Tier.OUTPOST ? 0.8 : 1.0;
   }

   public static Atlas plan(TerrainSource terrain, long worldSeed, Options o) {
      Grid g = new Grid(terrain, o);
      List<Site> sites = new ArrayList<>();
      // (The big pillagers' sites before the villages, the small ones after, the hamlets last: the user's pick "Big sites,
      // then villages" of 2026-11-03. Town-sized citadels after the towns and fortresses before the market towns find
      // room; placed after the villages none did, and all of them before the villages left a map 80 villagers'
      // settlements of its 105.)
      Tier[] order = {Tier.CAPITAL, Tier.CITY, Tier.TOWN, Tier.CITADEL, Tier.FORTRESS, Tier.MARKET_TOWN, Tier.WAR_CAMP, Tier.VILLAGE,
         Tier.OUTPOST, Tier.SCOUT_CAMP, Tier.HIDEOUT, Tier.COVE, Tier.HAMLET};
      double area = 4.0 * o.half * o.half;
      List<Placing> placings = new ArrayList<>();
      List<Placing> every = new ArrayList<>();
      for (Tier tier : order) {
         if (!o.small && !tier.walled() && !tier.pillager || o.off.contains(tier)) {
            continue;
         }

         int wanted = (int)Math.max(tier == Tier.CAPITAL ? 1 : 0, Math.round(area / areaPer(tier) * o.density));
         // (The 36th list's 1h.11: at least one of every tier where there is room, unless the world turned them off.)
         int quota = o.density > 0.0 ? Math.max(1, wanted) : wanted;
         if (quota <= 0) {
            continue;
         }

         Rnd rnd = StageRandom.of(worldSeed, "atlas " + tier.id);
         double reach = reach(tier);
         // The land is judged over the town and its near fields (a little over half the reach).
         int radius = (int)Math.ceil(reach * 0.55 / CELL);
         // Candidates: every dry cell, scored by the land round it (lower is better), a little jitter to vary them; and the
         // kind of place it is (its setting and climate, 1h.11).
         List<double[]> candidates = new ArrayList<>();
         List<Site> caps = new ArrayList<>();
         if (o.nearCapital && !tier.pillager && tier != Tier.CAPITAL) {
            for (Site s : sites) {
               if (s.tier() == Tier.CAPITAL) {
                  caps.add(s);
               }
            }
         }

         for (int i = radius; i < g.n - radius; i++) {
            for (int j = radius; j < g.n - radius; j++) {
               double score = g.score(i, j, radius, tier);
               if (score < 1e8) {
                  // A lone capital is put near the centre of the area (the spawn), so its realm is close; more are aimed at a
                  // grid over the area (capitals(), the kingdoms).
                  double fromCentre = Fast.hypot(g.x(i) - o.centreX, g.z(j) - o.centreZ) / o.half;
                  double own = score + rnd.nextFloat() * 0.6 + (caps.isEmpty() ? 0.0 : near(g.x(i), g.z(j), caps, rnd));
                  candidates.add(new double[]{own + (tier == Tier.CAPITAL ? fromCentre * 3.0 : 0.0), i, j, g.kind(i, j, radius), own});
               }
            }
         }

         candidates.sort(Comparator.comparingDouble(c -> c[0]));
         Placing p = new Placing(tier, quota, rnd, reach, candidates);
         every.add(p);
         if (tier == Tier.CAPITAL) {
            // (The kingdoms, 1h.3: every capital placed before the other tiers are scored, spread apart.)
            p.ownApart = capitalApart(o);
            capitals(p, g, terrain, sites, worldSeed, o);
         } else {
            placings.add(p);
         }
      }

      // The 36th list's 1h.11 (the user: "biggest first, like capital, 1 of each type, then city, 1 of each type etc. once
      // one of each is done (spawned or not) then fill in the rest with the appropriate numbers"; their answers: "layout and
      // climate, if the radius doesn't have enough space for that ... then 1 capital then 1 city then whatever is the next
      // biggest", and "Keep the usual counts", docs/picks/list36-doubts-2026-11-12.json). First one of every tier,
      // biggest first; then, still biggest first, each tier's sites over the kinds of place its candidates offer (its
      // setting and climate, Grid.kind), the best of each kind not yet had, while its usual number allows; then the rest
      // of each tier by the land's score as before.
      for (Placing p : placings) {
         for (int c = 0; c < p.candidates.size() && p.placed < 1; c++) {
            p.tryAt(c, g, terrain, sites, worldSeed);
         }
      }

      for (Placing p : placings) {
         java.util.Set<Integer> had = new java.util.HashSet<>();
         for (int c = 0; c < p.candidates.size(); c++) {
            if (p.made[c]) {
               had.add((int)p.candidates.get(c)[3]);
            }
         }

         for (int c = 0; c < p.candidates.size() && p.placed < p.quota; c++) {
            int kind = (int)p.candidates.get(c)[3];
            if (!had.contains(kind) && p.tryAt(c, g, terrain, sites, worldSeed)) {
               had.add(kind);
            }
         }
      }

      for (Placing p : placings) {
         for (int c = 0; c < p.candidates.size() && p.placed < p.quota; c++) {
            p.tryAt(c, g, terrain, sites, worldSeed);
         }
      }

      List<Site> kept = clearOfRoyal(outranked(sites));
      Atlas atlas = new Atlas(moats(ONE_IN_SIX.get() ? oneInSix(kept) : kept, g), o);
      StringBuilder why = new StringBuilder();
      for (Placing p : every) {
         if (p.coastRefused + p.harbourRefused + p.riverRefused > 0) {
            why.append(why.length() == 0 ? "" : ", ").append(p.tier).append(" coast ").append(p.coastRefused).append(" harbour ").append(p.harbourRefused)
               .append(" rivers ").append(p.riverRefused).append(" of ").append(p.triedCount);
         }
      }

      if (g.islands > 0) {
         why.append(why.length() == 0 ? "" : ", ").append("islands kept empty ").append(g.islands).append(" (").append(g.islandCells).append(" cells)");
      }

      atlas.refusals = why.toString();
      atlas.islands = g.islands;
      return atlas;
   }

   /**
    * The capitals (the kingdoms, the 36th list's 1h.3; the user's picks of 2026-11-25: "1/4 or one per 12 km seams good",
    * and after the real planner's map "2x2, none at spawn", docs/picks/kingdoms-2026-11-25.json): all placed before the
    * other tiers, each aimed at its own spot of a grid over the area (capitalTargets: four in a 2 x 2, each in the middle of
    * its quarter), its land and a kind of place not had yet (1h.11) moving it off its spot; none nearer another than
    * capitalApart(). A world with one capital keeps it near the centre (the spawn), as before.
    */
   private static void capitals(Placing p, Grid g, TerrainSource terrain, List<Site> sites, long worldSeed, Options o) {
      if (p.quota <= 1) {
         for (int c = 0; c < p.candidates.size() && p.placed < 1; c++) {
            p.tryAt(c, g, terrain, sites, worldSeed);
         }

         if (p.placed < 1) {
            List<double[]> wet = new ArrayList<>();
            for (int c = 0; c < p.candidates.size(); c++) {
               wet.add(new double[]{c, c});
            }

            riversLast(p, wet, g, terrain, sites, worldSeed);
         }

         return;
      }

      double spacing = capitalSpacing(o);
      java.util.Set<Integer> had = new java.util.HashSet<>();
      for (double[] at : capitalTargets(p.quota, o)) {
         List<double[]> keyed = new ArrayList<>();
         for (int c = 0; c < p.candidates.size(); c++) {
            if (p.tried[c]) {
               continue;
            }

            double[] cand = p.candidates.get(c);
            double off = Fast.hypot(g.x((int)cand[1]) - at[0], g.z((int)cand[2]) - at[1]);
            keyed.add(new double[]{cand[4] + SPREAD_PULL * off / spacing - (had.contains((int)cand[3]) ? 0.0 : KIND_PULL), c});
         }

         keyed.sort(Comparator.comparingDouble(k -> k[0]));
         boolean put = false;
         for (double[] k : keyed) {
            if (p.tryAt((int)k[1], g, terrain, sites, worldSeed)) {
               had.add((int)p.candidates.get((int)k[1])[3]);
               put = true;
               break;
            }
         }

         if (!put) {
            // (No spot left on the map but where rivers meet: the best of those for this spot, as for a lone capital.)
            List<double[]> wet = new ArrayList<>();
            for (int c = 0; c < p.candidates.size(); c++) {
               if (p.rivers[c]) {
                  double[] cand = p.candidates.get(c);
                  wet.add(new double[]{cand[4] + SPREAD_PULL * Fast.hypot(g.x((int)cand[1]) - at[0], g.z((int)cand[2]) - at[1]) / spacing, c});
               }
            }

            wet.sort(Comparator.comparingDouble(k -> k[0]));
            int c = riversLast(p, wet, g, terrain, sites, worldSeed);
            if (c >= 0) {
               had.add((int)p.candidates.get(c)[3]);
            }
         }
      }
   }

   /**
    * A capital's last resort (LIST-40 1n.3; every map keeps its capitals, as with BIG_WET: put last, not refused): where
    * every spot left was refused, the first of `order` ({key, candidate}) refused only for a meeting of rivers round it
    * that stands apart from the sites so far; its candidate, or -1. Never on Free TerraForged's land in the tests' worlds
    * (BigWetTest's map, water stripes everywhere, has nothing else).
    */
   private static int riversLast(Placing p, List<double[]> order, Grid g, TerrainSource terrain, List<Site> sites, long worldSeed) {
      p.riversLoose = true;
      try {
         for (double[] k : order) {
            int c = (int)k[1];
            if (p.rivers[c]) {
               p.rivers[c] = false;
               p.tried[c] = false;
               if (p.tryAt(c, g, terrain, sites, worldSeed)) {
                  return c;
               }
            }
         }

         return -1;
      } finally {
         p.riversLoose = false;
      }
   }

   /**
    * The spots the capitals are aimed at (capitals()): a grid over the area as square as their number allows, each spot in
    * the middle of its cell (four: a 2 x 2, each 6000 blocks from the centre along both axes at the 12000 radius); a last
    * row short of spots spread along its width.
    */
   static List<double[]> capitalTargets(int n, Options o) {
      int cols = (int)Math.ceil(Math.sqrt(n));
      int rows = (int)Math.ceil(n / (double)cols);
      List<double[]> out = new ArrayList<>();
      for (int r = 0; r < rows; r++) {
         int inRow = Math.min(cols, n - r * cols);
         for (int c = 0; c < inRow; c++) {
            out.add(new double[]{o.centreX - o.half + (c + 0.5) * 2.0 * o.half / inRow, o.centreZ - o.half + (r + 0.5) * 2.0 * o.half / rows});
         }
      }

      return out;
   }

   /**
    * A candidate's nearness to a capital, added to its score (the kingdoms, 1h.3; the user's pick "B: denser near the capital"
    * after the map mock-ups, docs/previews/kingdoms/): its distance from the nearest capital in KINGDOM_FALL steps plus a
    * random part (a Gumbel draw, ln(-ln u)), times NEAR_WEIGHT. Sorted by it, the candidates come in a random order, each
    * the likelier the nearer a capital (as e^(-d / KINGDOM_FALL): the mock-up's distance from a capital, gamma(2, 1250)),
    * its land weighed as before; not tied to a town. With the tiers' numbers to place, the land near the capitals fills
    * first and the rest spreads outward.
    */
   static double near(double x, double z, List<Site> caps, Rnd rnd) {
      double d = Double.MAX_VALUE;
      for (Site s : caps) {
         d = Math.min(d, Fast.hypot(s.x() - x, s.z() - z));
      }

      double u = Math.min(1.0 - 1e-9, Math.max(1e-9, rnd.nextFloat()));
      return NEAR_WEIGHT * (d / KINGDOM_FALL + Math.log(-Math.log(u)));
   }

   /** How quickly the villagers' settlements thin out away from a capital (near()): e times fewer every so many blocks. */
   static final double KINGDOM_FALL = 1250.0;
   /** How much a capital's nearness and its random part weigh against the land's score (near()). */
   static final double NEAR_WEIGHT = 0.5;

   /** How far apart the capitals stand on the average: one a square this many blocks across (areaPer, the world's density). */
   static double capitalSpacing(Options o) {
      return Math.sqrt(areaPer(Tier.CAPITAL) / Math.max(0.01, o.density));
   }

   /** No two capitals nearer than this (the kingdoms, 1h.3): three quarters of their spacing, 9000 blocks at density 1. */
   static double capitalApart(Options o) {
      return 0.75 * capitalSpacing(o);
   }

   /** How much a capital's distance from its spot (in capital spacings) outweighs its land's score (capitals()). */
   static final double SPREAD_PULL = 6.0;
   /** How much a kind of place a capital has not had yet (1h.11) outweighs its land's score (capitals()). */
   static final double KIND_PULL = 0.5;

   /**
    * The pillagers' and pirates' sites (not the bandits' hideouts) at about one for every six villagers' settlements (the
    * user's pick "Keep 1 in 6", 2026-11-04): since 1m.69's wider spacing (their pick "Looser cap (75%)", 2026-11-21) fewer
    * villagers' settlements find room while the pillagers' quotas stay per area (CampTest: 14 for 51). The last placed
    * leave first, scout camps before outposts, war camps and coves; one of each kind always kept (1h.11). Numbered again.
    */
   /** Whether plan() holds the foes to one in six villagers (oneInSix); per thread, for tests. */
   static final ThreadLocal<Boolean> ONE_IN_SIX = ThreadLocal.withInitial(() -> true);

   static List<Site> oneInSix(List<Site> sites) {
      int villagers = 0;
      int foes = 0;
      java.util.Map<Tier, Integer> per = new java.util.EnumMap<>(Tier.class);
      for (Site s : sites) {
         if (!s.tier().pillager) {
            villagers++;
         } else if (s.tier() != Tier.HIDEOUT) {
            foes++;
            per.merge(s.tier(), 1, Integer::sum);
         }
      }

      int extra = foes - Math.max(1, (int)Math.round(villagers / 6.0));
      java.util.Set<Site> out = new java.util.HashSet<>();
      for (Tier t : new Tier[]{Tier.SCOUT_CAMP, Tier.OUTPOST, Tier.WAR_CAMP, Tier.COVE}) {
         for (int i = sites.size() - 1; i >= 0 && extra > 0; i--) {
            Site s = sites.get(i);
            if (s.tier() == t && per.get(t) > 1) {
               out.add(s);
               per.merge(t, -1, Integer::sum);
               extra--;
            }
         }
      }

      if (out.isEmpty()) {
         return sites;
      }

      List<Site> kept = new ArrayList<>();
      for (Site s : sites) {
         if (!out.contains(s)) {
            kept.add(new Site(kept.size(), s.tier(), s.x(), s.z(), s.seed(), s.reach(), s.moat(), s.sea()));
         }
      }

      return kept;
   }

   /**
    * A site's size for the collisions (1m.69): its plan's tier (a pillagers' site the villagers' one it reuses), the
    * villagers' before the pillagers' of the same size.
    */
   static int rank(Tier t) {
      return t.planAs().ordinal() * 2 + (t.pillager ? 0 : 1);
   }

   /** The land a site always keeps from its neighbours (Territory's core: its land's CORE share). */
   static double core(Tier t) {
      return t.reach * t.landFactor() * Territory.CORE;
   }

   /**
    * How far its walls (its built town) may stand from a site: a walled one's Tier.wallReach (its plan's tier's), any
    * other's its core less the plan's margin (1m.69).
    */
   static double wallReach(Tier t) {
      return t.planAs().walled() ? Math.max(t.planAs().wallReach(), core(t) - CityPlan.CLIP_MARGIN) : core(t) - CityPlan.CLIP_MARGIN;
   }

   /**
    * How far apart two sites must stand not to collide (1m.69, the user's screenshot of 2026-11-20, "missing walls and
    * structures on a settlement", and their picks "make it so that never collide ... any colliding settlement should
    * generate only the highest tier" and "Middle"): the land between two sites is shared at the middle of the gap between
    * their cores (Territory); that line must stand CityPlan.CLIP_MARGIN past each one's wallReach, or the part of a town
    * past it loses its lots and the chunks there never build its walls (a market town's east end, 2026-11-20).
    */
   public static double collide(Tier a, Tier b) {
      double ca = core(a);
      double cb = core(b);
      return Math.max(2.0 * (wallReach(a) + CityPlan.CLIP_MARGIN) - ca + cb, 2.0 * (wallReach(b) + CityPlan.CLIP_MARGIN) - cb + ca);
   }

   /**
    * The sites with every one that collides with a bigger one placed after it left out (1m.69: the highest tier generates,
    * the lower is skipped; placing never puts a site where one of its size or bigger already stands too near, Placing.tryAt).
    */
   static List<Site> outranked(List<Site> sites) {
      List<Site> order = new ArrayList<>(sites);
      order.sort(Comparator.comparingInt((Site s) -> -rank(s.tier())).thenComparingInt(Site::id));
      List<Site> kept = new ArrayList<>();
      java.util.Set<Integer> out = new java.util.HashSet<>();
      for (Site s : order) {
         boolean hit = false;
         for (Site k : kept) {
            double need = collide(k.tier(), s.tier());
            hit |= (k.x() - s.x()) * (k.x() - s.x()) + (k.z() - s.z()) * (k.z() - s.z()) < need * need;
         }

         if (hit) {
            out.add(s.id());
         } else {
            kept.add(s);
         }
      }

      List<Site> left = new ArrayList<>();
      for (Site s : sites) {
         if (!out.contains(s.id())) {
            left.add(s);
         }
      }

      return left;
   }

   /** One tier's placing (1h.11): its candidates in order of their score, those tried, how many placed of how many. */
   private static final class Placing {
      final Tier tier;
      final int quota;
      final Rnd rnd;
      final double reach;
      /** {score, i, j, kind}, best first. */
      final List<double[]> candidates;
      /** Those tried (placed or not apart: a site placed since cannot make one apart again) and those placed. */
      final boolean[] tried;
      final boolean[] made;
      int placed;
      /** No two sites of this tier nearer than this (the capitals, capitalApart; 0 for the others: apart() alone). */
      double ownApart;
      /** Those refused for a meeting of rivers round them (1n.3): a capital's last resort (riversLast). */
      final boolean[] rivers;
      /** Whether tryAt lets a meeting of rivers be (riversLast: a capital where the map has no other spot). */
      boolean riversLoose;
      /** For the log (Atlas.refusals): the candidates tried, and those refused for the coast, its harbour, rivers. */
      int triedCount;
      int coastRefused;
      int harbourRefused;
      int riverRefused;

      Placing(Tier tier, int quota, Rnd rnd, double reach, List<double[]> candidates) {
         this.tier = tier;
         this.quota = quota;
         this.rnd = rnd;
         this.reach = reach;
         this.candidates = candidates;
         this.tried = new boolean[candidates.size()];
         this.made = new boolean[candidates.size()];
         this.rivers = new boolean[candidates.size()];
      }

      /** Places a site at candidate c if it is not tried yet and stands apart from every site so far. */
      boolean tryAt(int c, Grid g, TerrainSource terrain, List<Site> sites, long worldSeed) {
         if (this.tried[c]) {
            return false;
         }

         this.tried[c] = true;
         int i = (int)this.candidates.get(c)[1];
         int j = (int)this.candidates.get(c)[2];
         double x = g.x(i) + (this.rnd.nextFloat() - 0.5) * CELL * 0.5;
         double z = g.z(j) + (this.rnd.nextFloat() - 0.5) * CELL * 0.5;
         if (terrain.unfit(x, z)) {
            // The jitter must not put a site in the water (or on barren ground, 1o.14): the cell's middle (dry) instead.
            x = g.x(i);
            z = g.z(j);
         }

         // (No settlement near a swamp, 1m.21; nor its land, and the structures round it, within WETLAND_CLEAR of a wetland,
         // 1m.67.)
         if (g.swampNear(x, z) || g.wetlandNear(x, z, this.reach * this.tier.landFactor() * 1.2 + WETLAND_CLEAR)) {
            return false;
         }

         // (No pillagers' or pirates' site's land within FOE_CLEAR of a royal road, 1m.34.)
         if (this.tier.pillager) {
            for (double[] l : royalLines(sites)) {
               if (Shapes.segment(x, z, new double[]{l[0], l[1]}, new double[]{l[2], l[3]}) < foeClear(this.tier) + com.settlements2.core.city.Territory.CORE * this.reach) {
                  return false;
               }
            }
         }

         for (Site s : sites) {
            // (Its own kind kept at its full reach, 1k.5: closer() is for its neighbours of other kinds.)
            double need = apart(s.tier(), s.reach(), this.tier, this.reach * (s.tier() == this.tier ? 1.0 : closer(this.tier)));
            // (Foes kept FOE_CLEAR off at the outpost's full reach: AtlasFoesTest's outposts 983-993 from a town, 2026-11-21.)
            need = Math.max(need, foeApart(s.tier(), s.reach(), this.tier, this.reach));
            // (Not colliding with a site of its size or bigger, 1m.69; a smaller one it collides with is left out after the
            // placing, `outranked`: the highest tier generates.)
            if (rank(s.tier()) >= rank(this.tier)) {
               need = Math.max(need, collide(s.tier(), this.tier));
            }

            if (s.tier() == this.tier) {
               need = Math.max(need, this.ownApart);
            }

            if ((s.x() - x) * (s.x() - x) + (s.z() - z) * (s.z() - z) < need * need) {
               return false;
            }
         }

         // (For the log: a candidate apart from the sites so far, read for the coast and rivers.)
         this.triedCount++;
         long seed = StageRandom.seed(worldSeed, "site " + this.tier.id + " " + this.placed);
         // (LIST-40 1n.14: its whole land, fields too, off the beaches and COAST_BACK back from the sea, as the grid reads it,
         // COAST_SLACK more; but a cove, and a villagers' town the harbour fits, a sea site. Read last: its harbour's samples
         // only for a site placed otherwise.)
         boolean sea = false;
         // (A market town or bigger: only where its walls may come, the user's pick "Only the walls checked" of 2026-11-29,
         // docs/picks/atlas-coast-rivers-2026-11-29.json; its whole land kept 16 back left a coastal map 20 market towns of
         // 78 and no city, and its fields may reach the beach as before 1n.14.)
         double land = RIVER_TIERS.contains(this.tier) ? riverRing(this.tier) : this.reach * this.tier.landFactor();
         if (COAST.get() && this.tier != Tier.COVE && g.coastNear(terrain, x, z, land + COAST_BACK + COAST_SLACK)) {
            double harbour = harbourReach(this.tier, seed);
            if (harbour <= 0.0) {
               this.coastRefused++;
               return false;
            }

            if (!harbourReady(terrain, x, z, harbour)) {
               this.harbourRefused++;
               return false;
            }

            sea = true;
         }

         // (LIST-40 1n.3: no market town or bigger where two rivers meet round its walls. Last too: its ring's samples only
         // for a site placed otherwise, and none where the grid has no water near.)
         if (RIVER_MEETS.get() && !this.riversLoose && RIVER_TIERS.contains(this.tier) && g.wetNear(x, z, riverRing(this.tier))
            && riverMeets(terrain, x, z, riverRing(this.tier))) {
            this.rivers[c] = true;
            this.riverRefused++;
            return false;
         }

         sites.add(new Site(sites.size(), this.tier, x, z, seed, this.reach, false, sea));
         this.made[c] = true;
         this.placed++;
         return true;
      }
   }

   /**
    * The moat towns (0s.10; the user, 2026-10-15: "moat settlements are really rare now, so u can try to flatten a good
    * enough area to generate 1"; 0w.27, 2026-10-18: "decrease the moat settlement amout to just 1 per 2 region"; it was
    * one or two a region): of the towns, cities and capitals of each two regions side by side (see moatArea) the one on
    * the levellest land round its walls, none where all stand on land steeper than MOAT_STEEP (0w.54). Their land is
    * flattened for the moat (GroundPlan) and their walls get one where it stays shallow enough (WallLayout); the others
    * have none.
    */
   static List<Site> moats(List<Site> sites, Grid g) {
      java.util.Map<Long, List<Site>> regions = new java.util.HashMap<>();
      for (Site s : sites) {
         if (MOAT_TIERS.contains(s.tier()) && g.roughness(s.x(), s.z(), s.reach()) <= MOAT_STEEP) {
            regions.computeIfAbsent(moatArea(s.x(), s.z()), k -> new ArrayList<>()).add(s);
         }
      }

      java.util.Set<Integer> moat = new java.util.HashSet<>();
      for (List<Site> region : regions.values()) {
         region.sort(Comparator.comparingDouble((Site s) -> g.roughness(s.x(), s.z(), s.reach())).thenComparingInt(Site::id));
         moat.add(region.get(0).id());
      }

      List<Site> out = new ArrayList<>();
      for (Site s : sites) {
         out.add(moat.contains(s.id()) ? new Site(s.id(), s.tier(), s.x(), s.z(), s.seed(), s.reach(), true, s.sea()) : s);
      }

      return out;
   }

   /** The key of the two regions side by side that share a moat town (0w.27): two REGIONs along x, one along z. */
   static long moatArea(double x, double z) {
      return ((long)Math.floorDiv((long)Math.floor(x), (long)(2.0 * REGION)) << 32) ^ (Math.floorDiv((long)Math.floor(z), (long)REGION) & 0xffffffffL);
   }

   /**
    * The sites whose plans may touch a chunk (16 x 16 blocks at chunk coordinates cx, cz): those whose territory
    * reaches it. A chunk then waits only for the plans that can build in it, not for every neighbour whose reach
    * overlaps (a plan builds nothing outside its territory).
    */
   public List<Site> forChunk(int cx, int cz) {
      List<Site> out = new ArrayList<>();
      double mx = cx * 16.0 + 8.0;
      double mz = cz * 16.0 + 8.0;
      for (Site s : this.sites) {
         // Owned with a negative margin of the chunk's half-diagonal: some block of the chunk may belong here.
         if (s.touches(cx * 16.0, cz * 16.0, cx * 16.0 + 15.0, cz * 16.0 + 15.0) && this.territories.get(s.id()).owns(mx, mz, -12.0)) {
            out.add(s);
         }
      }

      return out;
   }

   /**
    * The sites whose plans may use land in the box [minX, maxX] x [minZ, maxZ] (whose territory reaches it), like
    * {@link #forChunk} for any box.
    */
   public List<Site> forBox(double minX, double minZ, double maxX, double maxZ) {
      List<Site> out = new ArrayList<>();
      double mx = (minX + maxX) / 2.0;
      double mz = (minZ + maxZ) / 2.0;
      double half = Fast.hypot(maxX - minX, maxZ - minZ) / 2.0;
      for (Site s : this.sites) {
         if (s.touches(minX, minZ, maxX, maxZ) && this.territories.get(s.id()).owns(mx, mz, -half)) {
            out.add(s);
         }
      }

      return out;
   }

   /** The land on the atlas grid: heights, water, slope, and sums for fast averages over squares. */
   private static final class Grid {
      final int n;
      final double minX;
      final double minZ;
      final double[] height;
      final boolean[] water;
      /** Prefix sums of wet cells and of slope, for averages over a square. */
      final double[] wetSum;
      /**
       * LIST-41 1o.14 (the user: "there shouldnt be structures or roads or settlements parts on this biome"): the barren
       * cells (TerrainSource.barren: a frozen ocean's icebergs, ice spikes, mushroom fields), never a site's cell, and their
       * share of a site's square counted with the water's (prefix sums, as the others).
       */
      final boolean[] barren;
      final double[] barrenSum;
      /** And of woodland cells (TerrainSource.forest: the bandits' hideouts), and of the sea's (the pirates' coves). */
      final double[] forestSum;
      final double[] seaSum;
      /** And of FTF's wetland cells (TerrainSource.wetland: 1m.67). */
      final double[] wetlandSum;
      /** And of swamp cells (TerrainSource.swamp: no settlement within SWAMP_CLEAR of one, 1m.21). */
      final double[] swampSum;
      /** Water at the sea level (within 1.5 of it): the sea, not a lake up in the hills. */
      final boolean[] sea;
      final double[] slopeSum;
      /** Prefix sums of the rugged cells (slope over RUGGED_CELL), and the share of a site's square that may be. */
      final double[] ruggedSum;
      final double ruggedShare;
      final int seaLevel;
      /** Each cell's climate (TerrainSource.climate: Style.Climate's ordinal, -1 unknown), for 1h.11's one of each. */
      final byte[] climate;
      /**
       * The coast (LIST-40 1n.14): each cell's nearest cell of the sea (an ocean's water at the sea level, a frozen one too)
       * or of a beach, as i * n + j (-1: none in the area), by two sweeps each cell taking its neighbours' nearest (the
       * dead reckoning of a distance map, near enough to exact for a cell's slack).
       */
      final int[] coastAt;
      /** The coast cells themselves (1n.14: the sea's, a frozen one's too, and the beaches'). */
      final boolean[] coast;
      /** coastNear's cells past the area's edge, read once (key: i << 32 ^ j). */
      final java.util.Map<Long, Boolean> beyond = new java.util.concurrent.ConcurrentHashMap<>();
      /** The cells on an island (ISLANDS: no site there), and how many islands and cells, for the log. */
      final boolean[] island;
      int islands;
      int islandCells;

      Grid(TerrainSource t, Options o) {
         this.n = (int)Math.ceil(o.half * 2.0 / CELL) + 1;
         this.minX = o.centreX - o.half;
         this.minZ = o.centreZ - o.half;
         this.seaLevel = t.seaLevel();
         this.height = new double[this.n * this.n];
         this.water = new boolean[this.n * this.n];
         this.sea = new boolean[this.n * this.n];
         this.barren = new boolean[this.n * this.n];
         this.barrenSum = new double[(this.n + 1) * (this.n + 1)];
         this.coast = new boolean[this.n * this.n];
         boolean[] coast = this.coast;
         // (The ocean's cells alone, before coast takes the beaches too: what closes round an island, ISLANDS.)
         boolean[] ocean = new boolean[this.n * this.n];
         for (int i = 0; i < this.n; i++) {
            for (int j = 0; j < this.n; j++) {
               double[] hw = t.sample(this.x(i), this.z(j));
               this.height[i * this.n + j] = hw[0];
               this.water[i * this.n + j] = !Double.isNaN(hw[1]);
               // (A frozen ocean's cells no sea for a pirates' cove: the 29th list's 1a.48, "no water settlement including
               // coves should spawn in the ocean if its a frozen ocean".)
               // (And only an ocean's: LIST-38 1j.1, the user 2026-11-14: "coves should only spawn near ocean, not river.": a river
               // or a lake at the sea's level is no shore for a cove.)
               // (A frozen one still the sea a settlement keeps back from, LIST-40 1n.14.)
               boolean salt = !Double.isNaN(hw[1]) && Math.abs(hw[1] - this.seaLevel) < 1.5 && t.ocean(this.x(i), this.z(j));
               this.sea[i * this.n + j] = salt && !t.frozenOcean(this.x(i), this.z(j));
               coast[i * this.n + j] = salt;
               ocean[i * this.n + j] = salt;
            }
         }

         this.wetSum = new double[(this.n + 1) * (this.n + 1)];
         this.slopeSum = new double[(this.n + 1) * (this.n + 1)];
         this.ruggedSum = new double[(this.n + 1) * (this.n + 1)];
         this.ruggedShare = o.ruggedShare;
         this.forestSum = new double[(this.n + 1) * (this.n + 1)];
         this.seaSum = new double[(this.n + 1) * (this.n + 1)];
         this.swampSum = new double[(this.n + 1) * (this.n + 1)];
         this.wetlandSum = new double[(this.n + 1) * (this.n + 1)];
         this.climate = new byte[this.n * this.n];
         for (int i = 0; i < this.n; i++) {
            for (int j = 0; j < this.n; j++) {
               this.climate[i * this.n + j] = (byte)t.climate(this.x(i), this.z(j));
               double s = this.slope(i, j);
               int k = (i + 1) * (this.n + 1) + j + 1;
               double wood = t.forest(this.x(i), this.z(j)) ? 1.0 : 0.0;
               this.forestSum[k] = wood + this.forestSum[k - 1] + this.forestSum[k - this.n - 1] - this.forestSum[k - this.n - 2];
               this.barren[i * this.n + j] = t.barrenLand(this.x(i), this.z(j));
               this.barrenSum[k] = (this.barren[i * this.n + j] ? 1.0 : 0.0) + this.barrenSum[k - 1] + this.barrenSum[k - this.n - 1]
                  - this.barrenSum[k - this.n - 2];
               double bog = t.swamp(this.x(i), this.z(j)) ? 1.0 : 0.0;
               this.swampSum[k] = bog + this.swampSum[k - 1] + this.swampSum[k - this.n - 1] - this.swampSum[k - this.n - 2];
               // (A beach's cell the coast, 1n.14: read beside the other biomes, the same cached biome in game.)
               coast[i * this.n + j] |= COAST.get() && t.beach(this.x(i), this.z(j));
               double fen = t.wetland(this.x(i), this.z(j)) ? 1.0 : 0.0;
               this.wetlandSum[k] = fen + this.wetlandSum[k - 1] + this.wetlandSum[k - this.n - 1] - this.wetlandSum[k - this.n - 2];
               double salt = this.sea[i * this.n + j] ? 1.0 : 0.0;
               this.seaSum[k] = salt + this.seaSum[k - 1] + this.seaSum[k - this.n - 1] - this.seaSum[k - this.n - 2];
               this.wetSum[k] = (this.water[i * this.n + j] ? 1.0 : 0.0) + this.wetSum[k - 1] + this.wetSum[k - this.n - 1] - this.wetSum[k - this.n - 2];
               this.slopeSum[k] = s + this.slopeSum[k - 1] + this.slopeSum[k - this.n - 1] - this.slopeSum[k - this.n - 2];
               this.ruggedSum[k] = (s > RUGGED_CELL ? 1.0 : 0.0) + this.ruggedSum[k - 1] + this.ruggedSum[k - this.n - 1] - this.ruggedSum[k - this.n - 2];
            }
         }

         this.island = new boolean[this.n * this.n];
         if (ISLANDS.get()) {
            this.islands(ocean);
         }

         this.coastAt = new int[this.n * this.n];
         for (int k = 0; k < coast.length; k++) {
            this.coastAt[k] = coast[k] ? k : -1;
         }

         // (Forward, then back: each cell the nearest of its own and its four neighbours' already swept.)
         int[][] back = {{-1, -1}, {-1, 0}, {-1, 1}, {0, -1}};
         for (int i = 0; i < this.n; i++) {
            for (int j = 0; j < this.n; j++) {
               this.nearer(i, j, back);
            }
         }

         int[][] ahead = {{1, 1}, {1, 0}, {1, -1}, {0, 1}};
         for (int i = this.n - 1; i >= 0; i--) {
            for (int j = this.n - 1; j >= 0; j--) {
               this.nearer(i, j, ahead);
            }
         }
      }

      /** A land cell's four neighbours (islands()). */
      private static final int[][] NEXT = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

      /**
       * The islands (ISLANDS): each landmass, the cells not of the ocean joined by their four neighbours (the sea by its
       * eight: a strait one cell wide, its cells meeting only corner to corner where the shore bends, still parts an island
       * from the mainland; joined by eight, an island under ~128 blocks off the shore was read as the mainland), that keeps
       * off the area's edge and has ISLAND_MAX cells or fewer, its cells marked in `island`.
       */
      private void islands(boolean[] ocean) {
         int[] mass = new int[this.n * this.n];
         int[] queue = new int[this.n * this.n];
         int label = 0;
         for (int start = 0; start < mass.length; start++) {
            if (ocean[start] || mass[start] != 0) {
               continue;
            }

            label++;
            int head = 0;
            int tail = 0;
            queue[tail++] = start;
            mass[start] = label;
            boolean edge = false;
            while (head < tail) {
               int k = queue[head++];
               int i = k / this.n;
               int j = k % this.n;
               edge |= i == 0 || j == 0 || i == this.n - 1 || j == this.n - 1;
               for (int[] d : NEXT) {
                  int a = i + d[0];
                  int b = j + d[1];
                  if (a < 0 || b < 0 || a >= this.n || b >= this.n) {
                     continue;
                  }

                  int m = a * this.n + b;
                  if (!ocean[m] && mass[m] == 0) {
                     mass[m] = label;
                     queue[tail++] = m;
                  }
               }
            }

            // (The queue holds the landmass's cells, 0 to tail.)
            if (!edge && tail <= ISLAND_MAX) {
               this.islands++;
               this.islandCells += tail;
               for (int q = 0; q < tail; q++) {
                  this.island[queue[q]] = true;
               }
            }
         }
      }

      /** Cell i, j's nearest coast cell made the nearest of its own and those of the neighbours at `steps` (coastAt). */
      private void nearer(int i, int j, int[][] steps) {
         int k = i * this.n + j;
         int best = this.coastAt[k];
         long bestD = best < 0 ? Long.MAX_VALUE : dist2(i, j, best);
         for (int[] d : steps) {
            int a = i + d[0];
            int b = j + d[1];
            if (a < 0 || b < 0 || a >= this.n || b >= this.n) {
               continue;
            }

            int c = this.coastAt[a * this.n + b];
            if (c >= 0) {
               long dc = dist2(i, j, c);
               if (dc < bestD) {
                  bestD = dc;
                  best = c;
               }
            }
         }

         this.coastAt[k] = best;
      }

      /** The squared distance in cells from cell i, j to cell c (i * n + j). */
      private long dist2(int i, int j, int c) {
         long di = c / this.n - i;
         long dj = c % this.n - j;
         return di * di + dj * dj;
      }

      /**
       * Whether the square round (x, z), `r` and a cell more each way, may hold water (1n.3): a wet cell in it, or part of
       * it past the area's edge (not read). None: a ring there needs no reading.
       */
      boolean wetNear(double x, double z, double r) {
         int c = (int)Math.ceil(r / CELL) + 1;
         int i = (int)Math.round((x - this.minX) / CELL);
         int j = (int)Math.round((z - this.minZ) / CELL);
         if (i - c < 0 || j - c < 0 || i + c > this.n - 1 || j + c > this.n - 1) {
            return true;
         }

         return this.mean(this.wetSum, i - c, j - c, i + c, j + c) > 0.0;
      }

      /** How far (x, z) is from the nearest coast cell (1n.14; blocks, the cell's middle): MAX_VALUE where none is in the area. */
      double coastDistance(double x, double z) {
         int i = Math.max(0, Math.min(this.n - 1, (int)Math.round((x - this.minX) / CELL)));
         int j = Math.max(0, Math.min(this.n - 1, (int)Math.round((z - this.minZ) / CELL)));
         int c = this.coastAt[i * this.n + j];
         return c < 0 ? Double.MAX_VALUE : Fast.hypot(this.x(c / this.n) - x, this.z(c % this.n) - z);
      }

      /**
       * Whether a coast cell lies within `r` of (x, z) (1n.14): the distance map first (it reads from the site's cell, a
       * cell or so off: nothing within two cells more, done), then every cell in the circle; where it passes the area's
       * edge, the land beyond read on the same grid (a site near the edge, its fields by a sea outside).
       */
      boolean coastNear(TerrainSource t, double x, double z, double r) {
         int i0 = (int)Math.floor((x - r - this.minX) / CELL);
         int i1 = (int)Math.ceil((x + r - this.minX) / CELL);
         int j0 = (int)Math.floor((z - r - this.minZ) / CELL);
         int j1 = (int)Math.ceil((z + r - this.minZ) / CELL);
         boolean inside = i0 >= 0 && j0 >= 0 && i1 < this.n && j1 < this.n;
         if (inside && this.coastDistance(x, z) >= r + 2.0 * CELL) {
            return false;
         }

         for (int i = i0; i <= i1; i++) {
            for (int j = j0; j <= j1; j++) {
               if (Fast.hypot(this.x(i) - x, this.z(j) - z) >= r) {
                  continue;
               }

               if (i >= 0 && j >= 0 && i < this.n && j < this.n) {
                  if (this.coast[i * this.n + j]) {
                     return true;
                  }

                  continue;
               }

               // (A cell past the area's edge read once (beyond), the biomes before the land: every candidate near the edge
               // read the same cells again.)
               long key = (long)i << 32 ^ j & 0xffffffffL;
               Boolean known = this.beyond.get(key);
               if (known == null) {
                  double bx = this.x(i);
                  double bz = this.z(j);
                  boolean shore = t.beach(bx, bz);
                  if (!shore && t.ocean(bx, bz)) {
                     double w = t.waterSurface(bx, bz);
                     shore = !Double.isNaN(w) && Math.abs(w - this.seaLevel) < 1.5;
                  }

                  known = shore;
                  this.beyond.put(key, known);
               }

               if (known) {
                  return true;
               }
            }
         }

         return false;
      }

      double x(int i) {
         return this.minX + i * CELL;
      }

      double z(int j) {
         return this.minZ + j * CELL;
      }

      double slope(int i, int j) {
         int i0 = Math.max(0, i - 1);
         int i1 = Math.min(this.n - 1, i + 1);
         int j0 = Math.max(0, j - 1);
         int j1 = Math.min(this.n - 1, j + 1);
         double dx = (this.height[i1 * this.n + j] - this.height[i0 * this.n + j]) / ((i1 - i0) * (double)CELL);
         double dz = (this.height[i * this.n + j1] - this.height[i * this.n + j0]) / ((j1 - j0) * (double)CELL);
         return Fast.hypot(dx, dz);
      }

      /** Whether a swamp cell lies within SWAMP_CLEAR of (x, z) (the square round it). */
      boolean swampNear(double x, double z) {
         int r = (int)Math.ceil(SWAMP_CLEAR / CELL);
         int i = (int)Math.round((x - this.minX) / CELL);
         int j = (int)Math.round((z - this.minZ) / CELL);
         return this.mean(this.swampSum, Math.max(0, i - r), Math.max(0, j - r), Math.min(this.n - 1, i + r), Math.min(this.n - 1, j + r)) > 0.0;
      }

      /** Whether a wetland cell lies within `clear` of (x, z) (the square round it, a cell more: 1m.67). */
      boolean wetlandNear(double x, double z, double clear) {
         int r = (int)Math.ceil(clear / CELL) + 1;
         int i = (int)Math.round((x - this.minX) / CELL);
         int j = (int)Math.round((z - this.minZ) / CELL);
         return this.mean(this.wetlandSum, Math.max(0, i - r), Math.max(0, j - r), Math.min(this.n - 1, i + r), Math.min(this.n - 1, j + r)) > 0.0;
      }

      /** How rough the land is round a site's walls: the mean slope over the square of its near fields (as placed). */
      double roughness(double x, double z, double reach) {
         int r = (int)Math.ceil(reach * 0.55 / CELL);
         int i = (int)Math.round((x - this.minX) / CELL);
         int j = (int)Math.round((z - this.minZ) / CELL);
         return this.mean(this.slopeSum, Math.max(0, i - r), Math.max(0, j - r), Math.min(this.n - 1, i + r), Math.min(this.n - 1, j + r));
      }

      /** Average of a prefix-summed field over the square of cells i0..i1, j0..j1. */
      private double mean(double[] sum, int i0, int j0, int i1, int j1) {
         int w = this.n + 1;
         double s = sum[(i1 + 1) * w + j1 + 1] - sum[i0 * w + j1 + 1] - sum[(i1 + 1) * w + j0] + sum[i0 * w + j0];
         return s / ((i1 - i0 + 1) * (j1 - j0 + 1));
      }

      /**
       * How well a tier sits at cell i, j (lower is better; 1e9 where it cannot): the middle dry and not a peak, the
       * square round it mostly dry and level, water near for towns.
       */
      /** The most of a pillagers' site's square that may be water (a stray wet cell at its edge, no more). */
      static final double PILLAGER_WET = 0.03;
      /**
       * That square, so far each way from the middle (blocks): the camp's heart. Since the redesign (2026-11-03) their
       * sites reach as far as the villagers' they reuse the plans of, which plan round water at their edges as theirs do.
       */
      static final double PILLAGER_DRY = 90.0;
      /**
       * Rough land (the user's 0y.8, LIST-27: "try not to generate settlements if the terrain is too rough, but if there
       * is a settlement that specificaly generate on rough terrain like on top of a mountain ... u can"; their pick
       * "Stricter, peaks kept"): no site where the land's mean slope round it is over ROUGH (was STEEP for all), but a
       * town or bigger on a peak (PEAK_RISE over the lowest of its square, none of the cells round it higher) keeps the
       * old STEEP: the planner builds it as the terraced acropolis (CityPlanner.ROUGH).
       */
      static final double ROUGH = 0.30;
      static final double STEEP = 0.45;
      static final double PEAK_RISE = 25.0;
      /**
       * S2: (LIST-38 1j.29, "the overall structure area is too rugged, not a good place to generate a settlement": a mean slope
       * under ROUGH hid cliffs and gullies between flatter ground.) A cell is rugged over RUGGED_CELL (about 27 degrees); no site
       * where more than RUGGED_SHARE of its square is, a peak's town or bigger excepted as with ROUGH.
       */
      static final double RUGGED_CELL = 0.5;
      static final double RUGGED_SHARE = 0.25;
      static final java.util.Set<Tier> PEAK_TIERS = java.util.EnumSet.of(Tier.TOWN, Tier.CITY, Tier.CAPITAL);

      /** Whether cell i, j is a peak: none of the eight round it higher, PEAK_RISE over the lowest of its square. */
      boolean peak(int i, int j, int i0, int j0, int i1, int j1) {
         double h = this.height[i * this.n + j];
         double low = h;
         for (int a = Math.max(0, i0); a <= Math.min(this.n - 1, i1); a++) {
            for (int b = Math.max(0, j0); b <= Math.min(this.n - 1, j1); b++) {
               double v = this.height[a * this.n + b];
               low = Math.min(low, v);
               if (Math.abs(a - i) <= 1 && Math.abs(b - j) <= 1 && v > h) {
                  return false;
               }
            }
         }

         return h - low >= PEAK_RISE;
      }

      /** The settings a site may have (1h.11), the land its layouts need (the archetypes' `requires`). */
      static final int SEA = 0;
      static final int RIVER = 1;
      static final int HILL = 2;
      static final int FLAT = 3;
      static final int PLAIN = 4;
      /** Flat land: its mean slope under this (the bastide's max_slope). */
      static final double FLAT_SLOPE = 0.12;
      /** A coast or a river: this much of the cells round it the sea's, or water. */
      static final double NEAR_WATER = 0.02;

      /**
       * 1h.11: the kind of place cell i, j is for a site judged over r cells round it: its setting (a sea coast, a river,
       * a hill, flat land or plain land, the first that holds; a setting makes those layouts possible, CityPlanner
       * choosing among the layouts that fit) times three, plus its climate (temperate where unknown).
       */
      int kind(int i, int j, int r) {
         int i0 = Math.max(0, i - 3);
         int i1 = Math.min(this.n - 1, i + 3);
         int j0 = Math.max(0, j - 3);
         int j1 = Math.min(this.n - 1, j + 3);
         int setting = this.mean(this.seaSum, i0, j0, i1, j1) > NEAR_WATER ? SEA
            : this.mean(this.wetSum, i0, j0, i1, j1) > NEAR_WATER ? RIVER
            : this.peak(i, j, i - r, j - r, i + r, j + r) ? HILL
            : this.mean(this.slopeSum, i - r, j - r, i + r, j + r) < FLAT_SLOPE ? FLAT : PLAIN;
         return setting * 3 + Math.max(0, this.climate[i * this.n + j]);
      }

      double score(int i, int j, int r, Tier tier) {
         // (No site of any kind on an island, ISLANDS.)
         if (this.water[i * this.n + j] || this.island[i * this.n + j] || this.barren[i * this.n + j]) {
            return 1e9;
         }

         double h = this.height[i * this.n + j];
         if (h > this.seaLevel + 90) {
            return 1e9; // high mountains are left alone
         }

         int i0 = i - r;
         int i1 = i + r;
         int j0 = j - r;
         int j1 = j + r;
         // (Barren ground counts as water here, 1o.14: a site does not stand where its land is largely icebergs or spikes.)
         double wet = this.mean(this.wetSum, i0, j0, i1, j1) + this.mean(this.barrenSum, i0, j0, i1, j1);
         double slope = this.mean(this.slopeSum, i0, j0, i1, j1);
         double inner = this.mean(this.slopeSum, Math.max(0, i - 1), Math.max(0, j - 1), Math.min(this.n - 1, i + 1), Math.min(this.n - 1, j + 1));
         if (wet > 0.45 || inner > 0.35 || slope > STEEP) {
            return 1e9;
         }

         // A capital or a city on land at most a quarter water where the map has such a spot; a wetter one only when no
         // drier is left (put last, not refused: every map keeps its capital). See BIG_WET.
         double wetter = (tier == Tier.CAPITAL || tier == Tier.CITY) && wet > BIG_WET ? WETTER : 0.0;

         if ((slope > ROUGH || inner > ROUGH || this.mean(this.ruggedSum, i0, j0, i1, j1) > this.ruggedShare)
            && !(PEAK_TIERS.contains(tier) && this.peak(i, j, i0, j0, i1, j1))) {
            return 1e9;
         }

         // A pillagers' or outlaws' site on dry ground (the user's screenshot "pillager settlement spawning in water", 2026-10-16:
         // a palisaded camp with a river running through it): no water in its square but a cove's (its sea is its shore).
         int dry = Math.min(r, (int)Math.ceil(PILLAGER_DRY / CELL));
         if (tier.pillager && tier != Tier.COVE && this.mean(this.wetSum, i - dry, j - dry, i + dry, j + dry) > PILLAGER_WET) {
            return 1e9;
         }

         // A bandits' hideout in the woods (P-11; the user: "Forests via biome hint"): half its ground woodland or more.
         if (tier == Tier.HIDEOUT && this.mean(this.forestSum, i0, j0, i1, j1) < 0.5) {
            return 1e9;
         }

         // A pirates' cove on a sea coast (P-12; the user: "Sea coasts, like outposts"): sea in the cells round it.
         if (tier == Tier.COVE && this.mean(this.seaSum, Math.max(0, i - 1), Math.max(0, j - 1), Math.min(this.n - 1, i + 1),
            Math.min(this.n - 1, j + 1)) < 0.2) {
            return 1e9;
         }

         // Towns like water near (a river, a coast), but not to be surrounded by it.
         double nearWater = this.mean(this.wetSum, Math.max(0, i - 3), Math.max(0, j - 3), Math.min(this.n - 1, i + 3), Math.min(this.n - 1, j + 3));
         double waterBonus = tier.walled() && nearWater > 0.02 ? -0.8 : 0.0;
         return slope * 6.0 + inner * 4.0 + wet * 3.0 + waterBonus + wetter;
      }
   }
}
