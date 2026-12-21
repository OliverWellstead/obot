package dev.obot.fabric;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;

public final class ObotFabric implements ModInitializer {
    public static final String MOD_ID = "obot";
    public static final BotManager BOTS = new BotManager();

    @Override
    public void onInitialize() {
        ObotState state = ObotState.INSTANCE;

        ServerLifecycleEvents.SERVER_STARTING.register(server -> state.ensureLoaded(server.registryAccess()));
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> {
            if (state.learner != null) {
                state.learner.save();
            }
            state.saveArenas();
        });

        CommandRegistrationCallback.EVENT.register((dispatcher, registries, environment) -> ObotCommands.register(dispatcher));

        ServerTickEvents.END_SERVER_TICK.register(BOTS::tickAll);

        ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
            Duel duel = BOTS.duelByBot(entity.getUUID());
            if (duel != null) {
                return allowBotDamage(duel, entity, source, amount);
            }
            if (entity instanceof ServerPlayer player) {
                Duel playerDuel = BOTS.duelByPlayer(player.getUUID());
                if (playerDuel != null && !playerDuel.isApplyingHit()) {
                    Entity attacker = source.getEntity();
                    if (attacker == playerDuel.bot()) {
                        // The duel applies every melee hit itself.
                        return false;
                    }
                }
            }
            return true;
        });

        ServerLivingEntityEvents.ALLOW_DEATH.register((entity, source, amount) -> {
            Duel duel = BOTS.duelByBot(entity.getUUID());
            if (duel != null) {
                return !duel.useTotem();
            }
            if (entity instanceof ServerPlayer player) {
                Duel playerDuel = BOTS.duelByPlayer(player.getUUID());
                if (playerDuel != null) {
                    // Losing a duel does not kill the player in survival.
                    playerDuel.finish(Duel.Outcome.BOT_WON);
                    return false;
                }
            }
            return true;
        });

        ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
            Duel duel = BOTS.duelByBot(entity.getUUID());
            if (duel != null) {
                duel.finish(Duel.Outcome.PLAYER_WON);
            }
        });

        ServerPlayerEvents.AFTER_RESPAWN.register((player, oldPlayer, alive) -> BOTS.onPlayerRespawn(player));

        ServerPlayerEvents.LEAVE.register(player -> {
            Duel duel = BOTS.duelByPlayer(player.getUUID());
            if (duel != null) {
                duel.finish(Duel.Outcome.ABORTED);
            }
            BOTS.clearAuto(player.getUUID());
        });
    }

    private static boolean allowBotDamage(Duel duel, LivingEntity entity, net.minecraft.world.damagesource.DamageSource source,
            float amount) {
        if (source.is(DamageTypeTags.IS_EXPLOSION)) {
            return true;
        }
        if (entity.getHealth() - amount <= 0.0f && duel.useTotem()) {
            return false;
        }
        Entity attacker = source.getEntity();
        Entity direct = source.getDirectEntity();
        boolean projectile = direct instanceof Projectile && direct != attacker;
        if (!(attacker instanceof ServerPlayer player) || player != duel.player()) {
            return false;
        }
        if (!projectile) {
            ItemStack weapon = player.getInventory().getSelectedItem();
            boolean axe = !weapon.isEmpty() && Kit.isAxe(weapon.getItem());
            if (duel.botBlocksHit(direct != null ? direct : player)) {
                if (axe && duel.godlike()) {
                    duel.onBlockedHit(true);
                } else {
                    duel.onBlockedHit(axe);
                    return false;
                }
            }
            duel.onPlayerHit(player, false);
            duel.knockbackFrom(player);
        } else {
            if (duel.botBlocksHit(direct)) {
                duel.onBlockedHit(false);
                return false;
            }
            duel.onPlayerHit(player, true);
            ItemStack weapon = player.getInventory().getSelectedItem();
            int punch = Kit.enchantLevel(weapon, net.minecraft.world.item.enchantment.Enchantments.PUNCH);
            var velocity = direct.getDeltaMovement();
            duel.knockbackFromProjectile(velocity.x, velocity.z, 0.15, player.isSprinting(), punch);
        }
        return true;
    }
}
