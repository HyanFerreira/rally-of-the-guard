package net.hfstack.rallyguard.event;

import dev.sterner.guardvillagers.common.entity.GuardEntity;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.hfstack.rallyguard.config.RallyConfig;
import net.hfstack.rallyguard.combat.GuardCombatState;
import net.hfstack.rallyguard.combat.ProtectedAllyPolicy;
import net.hfstack.rallyguard.combat.RallyCombatPolicy;
import net.hfstack.rallyguard.contract.GuardOwnership;
import net.hfstack.rallyguard.effect.ModEffects;
import net.hfstack.rallyguard.order.GuardOrders;
import net.hfstack.rallyguard.order.GuardRoutes;
import net.hfstack.rallyguard.order.RallyFormationSlots;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.registry.Registries;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class RallyFormationTicker {
    private RallyFormationTicker() {
    }

    private static final Identifier GUARD_ID = Identifier.of("guardvillagers", "guard");
    private static final int TICK_INTERVAL = 2;
    private static final double HOLD_DISTANCE_SQUARED = 0.75 * 0.75;
    private static final double FORMATION_DISTANCE_SQUARED = 1.2 * 1.2;
    private static final Map<UUID, FormationAnchor> ANCHORS = new HashMap<>();

    private record FormationAnchor(BlockPos block, float yaw, boolean inFront) {
    }

    public static void register() {
        ServerTickEvents.END_WORLD_TICK.register(world -> {
            if (world.getTime() % TICK_INTERVAL != 0) return;
            tickWorld(world);
        });
    }

    public static void startRally(ServerPlayerEntity player) {
        ANCHORS.put(player.getUuid(), new FormationAnchor(player.getBlockPos(), player.getYaw(), true));
    }

    public static void stopRally(ServerPlayerEntity player) {
        ANCHORS.remove(player.getUuid());
    }

    private static void tickWorld(ServerWorld world) {
        for (ServerPlayerEntity player : world.getPlayers()) {
            if (!player.hasStatusEffect(ModEffects.RALLY_COMMANDER)) continue;
            refreshRallyCommanderEffect(player);
            tickPlayerFormation(world, player);
        }
    }

    private static void refreshRallyCommanderEffect(ServerPlayerEntity player) {
        StatusEffectInstance effect = player.getStatusEffect(ModEffects.RALLY_COMMANDER);
        int durationTicks = RallyConfig.rallyEffectTimerSeconds() * 20;
        int refreshThresholdTicks = Math.max(1, Math.min(durationTicks - 1, durationTicks / 3));
        if (effect == null || effect.getDuration() > refreshThresholdTicks) return;

        player.addStatusEffect(new StatusEffectInstance(
                ModEffects.RALLY_COMMANDER,
                durationTicks,
                effect.getAmplifier(),
                false,
                false,
                true
        ));
    }

    private static void tickPlayerFormation(ServerWorld world, ServerPlayerEntity player) {
        List<GuardEntity> guards = ralliedGuards(world, player);
        FormationAnchor anchor = anchorFor(player);

        for (int i = 0; i < guards.size(); i++) {
            GuardEntity guard = guards.get(i);
            LivingEntity target = guard.getTarget();
            boolean hasLiveTarget = target != null && target.isAlive();
            boolean protectedTarget = hasLiveTarget
                    && ProtectedAllyPolicy.isProtectedAlly(player.getUuid(), target);
            RallyCombatPolicy.Decision combatDecision = RallyCombatPolicy.decide(
                    hasLiveTarget,
                    protectedTarget,
                    RallyConfig.rallyRetreatEnabled(),
                    guard.squaredDistanceTo(player),
                    RallyConfig.rallyRetreatDistance()
            );
            if (combatDecision == RallyCombatPolicy.Decision.CONTINUE_COMBAT) continue;

            GuardCombatState.disengage(guard);
            if (!RallyConfig.rallyFormationEnabled()) {
                guard.setPatrolling(false);
                guard.setFollowing(true);
                continue;
            }

            Vec3d slot = RallyFormationSlots.safeEscortSlot(world, player, i, anchor.yaw(), anchor.inFront());
            double distance = guard.squaredDistanceTo(slot.x, slot.y, slot.z);
            guard.setFollowing(false);
            guard.setPatrolling(false);

            double teleportDistance = RallyConfig.formationTeleportDistance();
            if (RallyConfig.rallyTeleportEnabled() && distance > teleportDistance * teleportDistance) {
                guard.refreshPositionAndAngles(slot.x, slot.y, slot.z, guard.getYaw(), guard.getPitch());
                guard.setVelocity(0.0, 0.0, 0.0);
                guard.getNavigation().stop();
                continue;
            }

            if (distance <= HOLD_DISTANCE_SQUARED) {
                holdSlot(guard, player);
                continue;
            }

            if (distance > FORMATION_DISTANCE_SQUARED) {
                guard.getNavigation().startMovingTo(slot.x, slot.y, slot.z, RallyConfig.formationReturnSpeed());
            } else {
                guard.getNavigation().stop();
                guard.setVelocity(0.0, guard.getVelocity().y, 0.0);
            }
        }
    }

    private static void holdSlot(GuardEntity guard, ServerPlayerEntity player) {
        guard.getNavigation().stop();
        guard.setVelocity(0.0, guard.getVelocity().y, 0.0);
        guard.lookAtEntity(player, 30.0F, 30.0F);
    }

    private static FormationAnchor anchorFor(ServerPlayerEntity player) {
        BlockPos current = player.getBlockPos();
        FormationAnchor anchor = ANCHORS.get(player.getUuid());
        if (anchor == null) {
            anchor = new FormationAnchor(current, player.getYaw(), true);
            ANCHORS.put(player.getUuid(), anchor);
            return anchor;
        }

        if (current.equals(anchor.block())) {
            return anchor;
        }

        int dx = current.getX() - anchor.block().getX();
        int dz = current.getZ() - anchor.block().getZ();
        float yaw = movementYaw(dx, dz, anchor.yaw());
        FormationAnchor moved = new FormationAnchor(current, yaw, false);
        ANCHORS.put(player.getUuid(), moved);
        return moved;
    }

    private static float movementYaw(int dx, int dz, float fallback) {
        if (dx == 0 && dz == 0) return fallback;
        return (float) Math.toDegrees(Math.atan2(-dx, dz));
    }

    private static List<GuardEntity> ralliedGuards(ServerWorld world, ServerPlayerEntity player) {
        List<? extends Entity> entities = world.getEntitiesByType(
                Registries.ENTITY_TYPE.get(GUARD_ID),
                entity -> entity instanceof GuardEntity guard
                        && GuardOwnership.isOwnedBy(entity, player.getUuid())
                        && GuardOrders.isRallied(guard)
                        && !guard.isPatrolling()
                        && !GuardOrders.isWaiting(guard)
                        && !GuardRoutes.get(guard).active()
        );

        List<GuardEntity> guards = new ArrayList<>(entities.size());
        for (Entity entity : entities) {
            if (entity instanceof GuardEntity guard) {
                guards.add(guard);
            }
        }
        guards.sort(Comparator.comparingInt(Entity::getId));
        return guards;
    }
}
