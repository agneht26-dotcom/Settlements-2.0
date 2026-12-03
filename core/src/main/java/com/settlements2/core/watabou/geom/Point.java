/*
 * Settlements 2 - Java port of watabou's TownGeneratorOS (Medieval Fantasy City Generator).
 * Original: https://github.com/watabou/TownGeneratorOS (c) watabou, GPL-3.0.
 * Modified for Settlements 2 in 2026: translated from Haxe to Java and changed (the changes are marked "S2:").
 * This port is licensed under the GNU General Public License v3.0.
 */
package com.settlements2.core.watabou.geom;

/**
 * A mutable 2D point (openfl.geom.Point). Identity matters: polygons of neighbouring patches share the same Point
 * objects, so moving one moves the common vertex of all of them. equals/hashCode are deliberately not overridden.
 */
public final class Point {
   public double x;
   public double y;

   public Point() {
   }

   public Point(double x, double y) {
      this.x = x;
      this.y = y;
   }

   public double length() {
      return Math.sqrt(this.x * this.x + this.y * this.y);
   }

   public static double distance(Point a, Point b) {
      double dx = a.x - b.x;
      double dy = a.y - b.y;
      return Math.sqrt(dx * dx + dy * dy);
   }

   public Point copy() {
      return new Point(this.x, this.y);
   }

   public void set(Point q) {
      this.x = q.x;
      this.y = q.y;
   }

   public void setTo(double x, double y) {
      this.x = x;
      this.y = y;
   }

   public void offset(double dx, double dy) {
      this.x += dx;
      this.y += dy;
   }

   public Point add(Point q) {
      return new Point(this.x + q.x, this.y + q.y);
   }

   public Point subtract(Point q) {
      return new Point(this.x - q.x, this.y - q.y);
   }

   public Point scale(double f) {
      return new Point(this.x * f, this.y * f);
   }

   /** A copy scaled to the given length (unchanged if zero). */
   public Point norm(double length) {
      Point p = this.copy();
      p.normalize(length);
      return p;
   }

   public Point norm() {
      return this.norm(1.0);
   }

   public void normalize(double length) {
      double l = this.length();
      if (l > 0.0) {
         this.x *= length / l;
         this.y *= length / l;
      }
   }

   public void addEq(Point q) {
      this.x += q.x;
      this.y += q.y;
   }

   public void subEq(Point q) {
      this.x -= q.x;
      this.y -= q.y;
   }

   public void scaleEq(double f) {
      this.x *= f;
      this.y *= f;
   }

   public double atan() {
      return Math.atan2(this.y, this.x);
   }

   public double dot(Point q) {
      return this.x * q.x + this.y * q.y;
   }

   public Point rotate90() {
      return new Point(-this.y, this.x);
   }

   @Override
   public String toString() {
      return "(" + this.x + ", " + this.y + ")";
   }
}
