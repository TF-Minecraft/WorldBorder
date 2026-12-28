package net.tfminecraft.worldborder.border;

import net.tfminecraft.worldborder.cache.Cache;

/** All deadlines use server ticks. Crossing back and forth cannot renew the grace or retreat budget. */
final class Journey {
    Region region;
    VehicleInset ride;
    long nextLookup;
    double previous = Double.NaN;
    long expires, warnAfter, displayAfter, nextHit, resetAt;
    boolean armed = true;
    boolean outside;
    private long started = -1;
    private long lastOutside;
    private final long[] sampledAt = new long[20];
    private final double[] recent = new double[20];
    private int protectedSeconds;
    private boolean returning;
    private String lastKey = "";

    Journey(Region region) {
        this.region = region;
    }

    boolean approach(long now, double distance, int inset) {
        if (distance >= inset + 16) armed = true;
        if (distance <= inset && distance < previous && armed && now >= warnAfter) {
            armed = false;
            warnAfter = now + 1200;
            return true;
        }
        return false;
    }

    boolean inside(long now) {
        boolean crossed = outside;
        if (outside) {
            outside = false;
            resetAt = now + 200;
            returning = false;
        }
        if (now >= resetAt) started = -1;
        return crossed;
    }

    boolean display(String key, long now) {
        if (lastKey.equals(key) && now < displayAfter) return false;
        lastKey = key;
        displayAfter = now + 10;
        return true;
    }

    int secondsLeft(long now) {
        return (int) Math.max(0, (started + Cache.graceTicks - now + 19) / 20);
    }

    String status(long now) {
        return returning ? "returning" : secondsLeft(now) > 0 ? "grace" : "hurt";
    }

    double damage(long now, double depth) {
        if (!outside) {
            if (started < 0 || now >= resetAt) {
                started = now;
                protectedSeconds = 0;
                nextHit = now + Cache.graceTicks;
            }
            outside = true;
            armed = false;
            java.util.Arrays.fill(sampledAt, Long.MIN_VALUE);
        } else if (now - lastOutside > 20) {
            // Time offline neither advances the damage stage nor renews grace.
            long gap = now - lastOutside;
            started += gap;
            nextHit += gap;
            java.util.Arrays.fill(sampledAt, Long.MIN_VALUE);
        }
        lastOutside = now;
        int index = (int) (now % 20);
        boolean fresh = sampledAt[index] == now - 20;
        sampledAt[index] = now;
        double sampleDepth = recent[index];
        recent[index] = depth;
        if (now < nextHit) return 0;
        nextHit = now + 20;
        returning = fresh && sampleDepth - depth >= 1 && protectedSeconds < 10;
        if (returning) {
            protectedSeconds++;
            return 0;
        }
        long elapsed = now - started - Cache.graceTicks;
        return Math.max(0, Cache.damage) * (elapsed < 100 ? .25 : elapsed < 200 ? .5 : elapsed < 300 ? 1 : 2);
    }

    static String route(Region r, double x, double z) {
        double dx = Math.clamp(x, r.minX, r.maxX) - x;
        double dz = Math.clamp(z, r.minZ, r.maxZ) - z;
        String eastWest = dx == 0 ? "" : blocks(dx) + (dx > 0 ? " east" : " west");
        String northSouth = dz == 0 ? "" : blocks(dz) + (dz > 0 ? " south" : " north");
        return eastWest + (dx != 0 && dz != 0 ? ", " : "") + northSouth;
    }

    static String blocks(double distance) {
        int n = (int) Math.ceil(Math.abs(distance));
        return n + (n == 1 ? " block" : " blocks");
    }
}
