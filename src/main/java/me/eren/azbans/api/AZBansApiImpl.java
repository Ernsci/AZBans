package me.eren.azbans.api;

import me.eren.azbans.event.PunishIssueEvent;
import me.eren.azbans.event.PunishLiftEvent;
import me.eren.azbans.model.Punishment;
import me.eren.azbans.model.PunishmentStatus;
import me.eren.azbans.model.PunishmentType;
import me.eren.azbans.service.PunishmentService;
import me.eren.azbans.util.IdGenerator;

import java.util.UUID;

public final class AZBansApiImpl implements AZBansApi {

    private final PunishmentService punishments;

    public AZBansApiImpl(PunishmentService punishments) {
        this.punishments = punishments;
    }

    @Override
    public Punishment activeDirectBan(UUID uuid) {
        return punishments.activeDirectBan(uuid);
    }

    @Override
    public Punishment activeMute(UUID uuid) {
        return punishments.activeMute(uuid);
    }

    @Override
    public boolean isMuted(UUID uuid) {
        return punishments.isMuted(uuid);
    }

    @Override
    public Punishment tempBan(UUID target, String targetName, long durationMillis, String reason, String staffName) {
        Punishment p = new Punishment(IdGenerator.nextId(), PunishmentType.TEMPBAN, target, targetName,
                null, reason, null, staffName, System.currentTimeMillis(),
                System.currentTimeMillis() + durationMillis, PunishmentStatus.ACTIVE, null, null);
        PunishIssueEvent event = new PunishIssueEvent(p);
        PunishmentService.fire(event);
        if (event.isCancelled()) {
            return null;
        }
        punishments.issue(p, false);
        return p;
    }

    @Override
    public Punishment permBan(UUID target, String targetName, String reason, String staffName) {
        Punishment p = new Punishment(IdGenerator.nextId(), PunishmentType.PERMBAN, target, targetName,
                null, reason, null, staffName, System.currentTimeMillis(), null,
                PunishmentStatus.ACTIVE, null, null);
        PunishIssueEvent event = new PunishIssueEvent(p);
        PunishmentService.fire(event);
        if (event.isCancelled()) {
            return null;
        }
        punishments.issue(p, false);
        return p;
    }

    @Override
    public Punishment tempMute(UUID target, String targetName, long durationMillis, String reason, String staffName) {
        Punishment p = new Punishment(IdGenerator.nextId(), PunishmentType.TEMPMUTE, target, targetName,
                null, reason, null, staffName, System.currentTimeMillis(),
                System.currentTimeMillis() + durationMillis, PunishmentStatus.ACTIVE, null, null);
        PunishIssueEvent event = new PunishIssueEvent(p);
        PunishmentService.fire(event);
        if (event.isCancelled()) {
            return null;
        }
        punishments.issue(p, false);
        return p;
    }

    @Override
    public boolean unban(UUID target, String liftedBy, String reason) {
        Punishment p = punishments.activeDirectBan(target);
        if (p == null) {
            return false;
        }
        PunishLiftEvent event = new PunishLiftEvent(p, liftedBy, reason);
        PunishmentService.fire(event);
        if (event.isCancelled()) {
            return false;
        }
        return punishments.liftDirectBan(target, liftedBy, reason);
    }

    @Override
    public boolean unmute(UUID target, String liftedBy, String reason) {
        Punishment p = punishments.activeMute(target);
        if (p == null) {
            return false;
        }
        PunishLiftEvent event = new PunishLiftEvent(p, liftedBy, reason);
        PunishmentService.fire(event);
        if (event.isCancelled()) {
            return false;
        }
        return punishments.liftMute(target, liftedBy, reason);
    }
}
