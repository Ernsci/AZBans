package me.eren.advancedbans.model;

import java.util.UUID;

public record Punishment(
        String id,
        PunishmentType type,
        UUID targetUuid,
        String targetName,
        String targetIp,
        String reason,
        String staffUuid,
        String staffName,
        long created,
        Long expires,
        PunishmentStatus status,
        String liftedBy,
        String liftedReason
) {
    public boolean isActiveAt(long now) {
        return status == PunishmentStatus.ACTIVE && (expires == null || expires > now);
    }
}
