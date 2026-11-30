package me.eren.izbans.model;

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
        String liftedReason,
        String serverId,
        String scope
) {

    public Punishment(String id, PunishmentType type, UUID targetUuid, String targetName, String targetIp,
                      String reason, String staffUuid, String staffName, long created, Long expires,
                      PunishmentStatus status, String liftedBy, String liftedReason) {
        this(id, type, targetUuid, targetName, targetIp, reason, staffUuid, staffName, created, expires,
                status, liftedBy, liftedReason, "", "network");
    }

    public boolean isActiveAt(long now) {
        return status == PunishmentStatus.ACTIVE && (expires == null || expires > now);
    }

    public boolean appliesTo(String thisServerId) {
        if (scope == null || scope.isBlank() || "network".equalsIgnoreCase(scope)) {
            return true;
        }
        return serverId != null && serverId.equalsIgnoreCase(thisServerId);
    }
}
