/*
 * Settlements 2 - Java port of watabou's TownGeneratorOS (Medieval Fantasy City Generator).
 * Original: https://github.com/watabou/TownGeneratorOS (c) watabou, GPL-3.0.
 * Modified for Settlements 2 in 2026: translated from Haxe to Java and changed (the changes are marked "S2:").
 * This port is licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.watabou.util;

import java.util.ArrayList;
import java.util.List;
import java.util.function.ToDoubleFunction;

/**
 * The original's Park-Miller generator (static there; an instance here, so several cities can be planned at once on
 * different threads), with the original's helpers on lists.
 */
public final class Rnd {
   private static final double G = 48271.0;
   private static final int N = 2147483647;
   private int seed;

   public Rnd(long seed) {
      int s = (int)Math.floorMod(seed, (long)N);
      this.seed = s == 0 ? 1 : s;
   }

   public int seed() {
      return this.seed;
   }

   private int next() {
      this.seed = (int)((this.seed * G) % N);
      return this.seed;
   }

   public double nextFloat() {
      return (double)this.next() / N;
   }

   public double normal() {
      return (this.nextFloat() + this.nextFloat() + this.nextFloat()) / 3.0;
   }

   /** min (inclusive) to max (exclusive). */
   public int nextInt(int min, int max) {
      return (int)(min + (double)this.next() / N * (max - min));
   }

   public boolean bool(double chance) {
      return this.nextFloat() < chance;
   }

   public boolean bool() {
      return this.bool(0.5);
   }

   public double fuzzy(double f) {
      return f == 0.0 ? 0.5 : (1.0 - f) / 2.0 + f * this.normal();
   }

   public <T> T pick(List<T> a) {
      return a.get((int)(this.nextFloat() * a.size()));
   }

   public <T> List<T> shuffle(List<T> a) {
      List<T> result = new ArrayList<>();
      for (T e : a) {
         result.add((int)(this.nextFloat() * (result.size() + 1)), e);
      }

      return result;
   }

   public <T> T weighted(List<T> a, double[] weights) {
      double total = 0.0;
      for (double w : weights) {
         total += w;
      }

      double z = this.nextFloat() * total;
      double acc = 0.0;
      for (int i = 0; i < a.size(); i++) {
         acc += weights[i];
         if (z <= acc) {
            return a.get(i);
         }
      }

      return a.get(0);
   }

   public static <T> T min(List<T> a, ToDoubleFunction<T> f) {
      T result = a.get(0);
      double min = f.applyAsDouble(result);
      for (int i = 1; i < a.size(); i++) {
         double m = f.applyAsDouble(a.get(i));
         if (m < min) {
            result = a.get(i);
            min = m;
         }
      }

      return result;
   }

   public static <T> T max(List<T> a, ToDoubleFunction<T> f) {
      T result = a.get(0);
      double max = f.applyAsDouble(result);
      for (int i = 1; i < a.size(); i++) {
         double m = f.applyAsDouble(a.get(i));
         if (m > max) {
            result = a.get(i);
            max = m;
         }
      }

      return result;
   }
}
