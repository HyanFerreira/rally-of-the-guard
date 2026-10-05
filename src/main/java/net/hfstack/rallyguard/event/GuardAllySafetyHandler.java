package net.hfstack.rallyguard.event;

import dev.sterner.guardvillagers.common.entity.GuardEntity;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.hfstack.rallyguard.combat.GuardCombatState;
import net.hfstack.rallyguard.combat.ProtectedAllyPolicy;
import net.hfstack.rallyguard.contract.GuardOwnership;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.registry.Registries;
import net.minecraft.util.Identifier;

import java.util.UUID;

public final class GuardAllySafetyHandler {
    private static final Identifier GUARD_ID = Identifier.of("guardvillagers", "guard");
    private static final int TICK_INTERVAL = 2;

    private GuardAllySafetyHandler() {
    }

    public static void register() {
        ServerTickEvents.END_WORLD_TICK.register(world -> {
            if (world.getTime() % TICK_INTERVAL != 0) return;

            for (Entity entity : world.getEntitiesByType(
                    Registries.ENTITY_TYPE.get(GUARD_ID),
                    candidate -> candidate instanceof GuardEntity guard
                            && GuardOwnership.hasOwner(guard)
                            && guard.getTarget() != null
                            && guard.getTarget().isAlive()
            )) {
                if (!(entity instanceof GuardEntity guard)) continue;

                UUID ownerId = GuardOwnership.getOwner(guard);
                LivingEntity target = guard.getTarget();
                boolean protectedTarget = ownerId != null
                        && target != null
                        && ProtectedAllyPolicy.isProtectedAlly(ownerId, target);
                if (shouldDisengage(ownerId != null, protectedTarget)) {
                    GuardCombatState.disengage(guard);
                }
            }
        });

        ServerLivingEntityEvents.ALLOW_DAMAGE.register((victim, source, amount) -> {
            Entity attacker = source.getAttacker();
            if (!(attacker instanceof GuardEntity)) {
                attacker = source.getSource();
            }
            if (!(attacker instanceof GuardEntity guard)) return true;

            UUID ownerId = GuardOwnership.getOwner(guard);
            boolean protectedVictim = ownerId != null
                    && ProtectedAllyPolicy.isProtectedAlly(ownerId, victim);
            return !shouldCancelDamage(ownerId != null, protectedVictim);
        });
    }

    static boolean shouldDisengage(boolean ownedGuard, boolean protectedTarget) {
        return ownedGuard && protectedTarget;
    }

    static boolean shouldCancelDamage(boolean ownedGuard, boolean protectedVictim) {
        return ownedGuard && protectedVictim;
    }
}
