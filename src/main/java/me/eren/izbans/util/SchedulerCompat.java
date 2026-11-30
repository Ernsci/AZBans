package me.eren.izbans.util;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

public final class SchedulerCompat {

    private static final boolean FOLIA;

    static {
        boolean folia;
        try {
            Class.forName("io.papermc.paper.threadedregions.RegionizedServer");
            folia = true;
        } catch (Throwable t) {
            folia = false;
        }
        FOLIA = folia;
    }

    private SchedulerCompat() {}

    public static boolean isFolia() { return FOLIA; }

    public static void runGlobal(Plugin plugin, Runnable task) {
        if (FOLIA) {
            try {
                Object scheduler = Bukkit.class.getMethod("getGlobalRegionScheduler").invoke(null);
                scheduler.getClass().getMethod("execute", Plugin.class, Runnable.class).invoke(scheduler, plugin, task);
                return;
            } catch (Throwable ignored) {}
        }
        Bukkit.getScheduler().runTask(plugin, task);
    }

    public static void runAsync(Plugin plugin, Runnable task) {
        if (FOLIA) {
            try {
                Object scheduler = Bukkit.class.getMethod("getAsyncScheduler").invoke(null);
                Consumer<Object> c = st -> task.run();
                scheduler.getClass().getMethod("runNow", Plugin.class, Consumer.class).invoke(scheduler, plugin, c);
                return;
            } catch (Throwable ignored) {}
        }
        Bukkit.getScheduler().runTaskAsynchronously(plugin, task);
    }

    public static void runLater(Plugin plugin, Runnable task, long delayTicks) {
        if (FOLIA) {
            try {
                Object scheduler = Bukkit.class.getMethod("getGlobalRegionScheduler").invoke(null);
                Consumer<Object> c = st -> task.run();
                scheduler.getClass().getMethod("runDelayed", Plugin.class, Consumer.class, long.class)
                        .invoke(scheduler, plugin, c, Math.max(1, delayTicks));
                return;
            } catch (Throwable ignored) {}
        }
        Bukkit.getScheduler().runTaskLater(plugin, task, delayTicks);
    }

    public static void runTimerAsync(Plugin plugin, Runnable task, long delayTicks, long periodTicks) {
        if (FOLIA) {
            try {
                long delayMs = Math.max(1, delayTicks) * 50L;
                long periodMs = Math.max(1, periodTicks) * 50L;
                Object scheduler = Bukkit.class.getMethod("getAsyncScheduler").invoke(null);
                Consumer<Object> c = st -> task.run();
                scheduler.getClass().getMethod("runAtFixedRate", Plugin.class, Consumer.class, long.class, long.class, TimeUnit.class)
                        .invoke(scheduler, plugin, c, delayMs, periodMs, TimeUnit.MILLISECONDS);
                return;
            } catch (Throwable ignored) {}
        }
        Bukkit.getScheduler().runTaskTimerAsynchronously(plugin, task, delayTicks, periodTicks);
    }

    public static void runTimer(Plugin plugin, Runnable task, long delayTicks, long periodTicks) {
        if (FOLIA) {
            try {
                Object scheduler = Bukkit.class.getMethod("getGlobalRegionScheduler").invoke(null);
                Consumer<Object> c = st -> task.run();
                scheduler.getClass().getMethod("runAtFixedRate", Plugin.class, Consumer.class, long.class, long.class)
                        .invoke(scheduler, plugin, c, Math.max(1, delayTicks), Math.max(1, periodTicks));
                return;
            } catch (Throwable ignored) {}
        }
        Bukkit.getScheduler().runTaskTimer(plugin, task, delayTicks, periodTicks);
    }

    public static void runAtEntity(Plugin plugin, Entity entity, Runnable task) {
        if (FOLIA) {
            try {
                Object scheduler = entity.getClass().getMethod("getScheduler").invoke(entity);
                Consumer<Object> c = st -> task.run();
                Method m = scheduler.getClass().getMethod("run", Plugin.class, Consumer.class, Runnable.class);
                m.invoke(scheduler, plugin, c, null);
                return;
            } catch (Throwable ignored) {}
        }
        Bukkit.getScheduler().runTask(plugin, task);
    }

    public static void runAtLocation(Plugin plugin, Location location, Runnable task) {
        if (FOLIA) {
            try {
                Object scheduler = Bukkit.class.getMethod("getRegionScheduler").invoke(null);
                scheduler.getClass().getMethod("execute", Plugin.class, Location.class, Runnable.class)
                        .invoke(scheduler, plugin, location, task);
                return;
            } catch (Throwable ignored) {}
        }
        Bukkit.getScheduler().runTask(plugin, task);
    }

    public static void cancelTasks(Plugin plugin) {
        if (FOLIA) {
            try { Bukkit.class.getMethod("getGlobalRegionScheduler").invoke(null).getClass().getMethod("cancelTasks", Plugin.class).invoke(Bukkit.class.getMethod("getGlobalRegionScheduler").invoke(null), plugin); } catch (Throwable ignored) {}
            try { Bukkit.class.getMethod("getAsyncScheduler").invoke(null).getClass().getMethod("cancelTasks", Plugin.class).invoke(Bukkit.class.getMethod("getAsyncScheduler").invoke(null), plugin); } catch (Throwable ignored) {}
            return;
        }
        Bukkit.getScheduler().cancelTasks(plugin);
    }
}
