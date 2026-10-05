package net.hfstack.rallyguard.combat;

import net.hfstack.rallyguard.contract.GuardOwnership;
import net.minecraft.entity.Entity;
import net.minecraft.entity.Leashable;
import net.minecraft.entity.Tameable;

import java.util.Objects;
import java.util.UUID;

public final class ProtectedAllyPolicy {
    private ProtectedAllyPolicy() {
    }

    public static boolean isProtectedAlly(UUID commanderId, Entity target) {
        Objects.requireNonNull(commanderId, "commanderId");
        Objects.requireNonNull(target, "target");

        UUID persistentOwnerId = GuardOwnership.getOwner(target);
        if (persistentOwnerId == null && target instanceof Tameable ownable) {
            var ownerReference = ownable.getOwnerReference();
            if (ownerReference != null) {
                persistentOwnerId = ownerReference.getUuid();
            }
        }

        boolean commanderRidingTarget = target.getPassengerList().stream()
                .anyMatch(passenger -> commanderId.equals(passenger.getUuid()));
        boolean targetLeashedToCommander = target instanceof Leashable leashable
                && leashable.getLeashHolder() != null
                && commanderId.equals(leashable.getLeashHolder().getUuid());

        return matchesRelationship(
                commanderId,
                target.getUuid(),
                persistentOwnerId,
                commanderRidingTarget,
                targetLeashedToCommander
        );
    }

    static boolean matchesRelationship(
            UUID commanderId,
            UUID targetId,
            UUID persistentOwnerId,
            boolean commanderRidingTarget,
            boolean targetLeashedToCommander
    ) {
        Objects.requireNonNull(commanderId, "commanderId");
        Objects.requireNonNull(targetId, "targetId");
        return commanderId.equals(targetId)
                || commanderId.equals(persistentOwnerId)
                || commanderRidingTarget
                || targetLeashedToCommander;
    }
}
