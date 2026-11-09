package me.eren.advancedbans.event;

import me.eren.advancedbans.model.Punishment;
import org.bukkit.Bukkit;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

import java.util.UUID;

public final class PunishIssueEvent extends Event implements Cancellable {

    private static final HandlerList HANDLERS = new HandlerList();
    private final Punishment punishment;
    private boolean cancelled;

    public PunishIssueEvent(Punishment punishment) {
        super(!Bukkit.isPrimaryThread());
        this.punishment = punishment;
    }

    public Punishment getPunishment() {
        return punishment;
    }

    public UUID getTargetUuid() {
        return punishment.targetUuid();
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
