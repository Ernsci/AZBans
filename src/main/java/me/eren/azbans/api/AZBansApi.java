package me.eren.azbans.api;

import me.eren.azbans.model.Punishment;
import me.eren.azbans.model.PunishmentType;

import java.util.UUID;

public interface AZBansApi {

    Punishment activeDirectBan(UUID uuid);

    Punishment activeMute(UUID uuid);

    boolean isMuted(UUID uuid);

    Punishment tempBan(UUID target, String targetName, long durationMillis, String reason, String staffName);

    Punishment permBan(UUID target, String targetName, String reason, String staffName);

    Punishment tempMute(UUID target, String targetName, long durationMillis, String reason, String staffName);

    boolean unban(UUID target, String liftedBy, String reason);

    boolean unmute(UUID target, String liftedBy, String reason);
}
