package dev.obot.pvpbot;

/**
 * One difficulty setting. Every field changes how the bot fights, not its stats:
 * a bot has the same health, gear, reach, speed and knockback as a player on
 * every difficulty. A higher difficulty only plays better.
 *
 * @param aimErrorDegrees  how far the bot's aim can miss, in degrees
 * @param reactionTicks    ticks between two aim updates
 * @param attackCooldownTicks ticks between clicks; the bot never hits faster than the weapon allows
 * @param strafe           how much the bot strafes, 0 to 1
 * @param jumpChance       chance per movement tick to jump for a critical hit
 * @param learning         0 = never adapt, 1 = adapt fully to the player
 * @param prediction       how much the bot aims at the player's future position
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
