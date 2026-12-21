package dev.obot.fabric;

/**
 * One difficulty setting. Every field changes how the bot fights, not its stats:
 * a bot has the same health, gear, reach, speed and knockback as a player on
 * every difficulty. A higher difficulty only plays better.
 */
public record Difficulty(
        String id,
        String displayName,
        double aimErrorDegrees,
        int reactionTicks,
        int attackCooldownTicks,
        double strafe,
        double jumpChance,
        double learning,
        double prediction) {
}
