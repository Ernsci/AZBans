package me.eren.advancedbans.event;

import me.eren.advancedbans.model.Punishment;
import org.bukkit.Bukkit;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

import java.util.UUID;

public final class PunishLiftEvent extends Event implements Cancellable {

    private static final HandlerList HANDLERS = new HandlerList();
    private final Punishment punishment;
    private final String liftedBy;
    private final String liftedReason;
    private boolean cancelled;

    public PunishLiftEvent(Punishment punishment, String liftedBy, String liftedReason) {
        super(!Bukkit.isPrimaryThread());
        this.punishment = punishment;
        this.liftedBy = liftedBy;
        this.liftedReason = liftedReason;
    }

    public Punishment getPunishment() {
        return punishment;
    }

    public UUID getTargetUuid() {
        return punishment.targetUuid();
    }

    public String getLiftedBy() {
        return liftedBy;
    }

    public String getLiftedReason() {
        return liftedReason;
    }

    @Override
    public boolean isCancelled() {
        return cancelled;
    }

    @Override
    public void setCancelled(boolean cancel) {
        this.cancelled = cancel;
    }

    @Override
    public HandlerList getHandlers() {
        return HANDLERS;
    }

    public static HandlerList getHandlerList() {
        return HANDLERS;
    }
}
