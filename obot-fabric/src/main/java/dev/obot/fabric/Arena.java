package dev.obot.fabric;

/** A duel arena defined only by coordinates inside a dimension. */
public final class Arena {
    public String name;
    public String dimension = "minecraft:overworld";
    /** Bounds of the arena box. */
    public double minX;
    public double minY;
    public double minZ;
    public double maxX;
    public double maxY;
    public double maxZ;
    /** Where the player starts the duel. */
    public double spawnX;
    public double spawnY;
    public double spawnZ;
    public float spawnYaw;
    public float spawnPitch;
    /** Optional fixed bot start point. */
    public boolean hasBotSpawn;
    public double botX;
    public double botY;
    public double botZ;
    public float botYaw;
    public float botPitch;

    public Arena() {
    }

    public Arena(String name) {
        this.name = name;
    }

    public boolean contains(double x, double y, double z) {
        return x >= minX - 0.01 && x <= maxX + 0.01
                && y >= minY - 0.01 && y <= maxY + 0.01
                && z >= minZ - 0.01 && z <= maxZ + 0.01;
    }

    public void normalise() {
        double ax = Math.min(minX, maxX);
        double bx = Math.max(minX, maxX);
        double ay = Math.min(minY, maxY);
        double by = Math.max(minY, maxY);
        double az = Math.min(minZ, maxZ);
        double bz = Math.max(minZ, maxZ);
        minX = ax;
        maxX = bx;
        minY = ay;
        maxY = by;
        minZ = az;
        maxZ = bz;
    }
}
