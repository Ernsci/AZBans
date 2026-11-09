package me.eren.advancedbans.service;

import java.util.Collections;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class FreezeManager {

    private final Set<UUID> frozen = ConcurrentHashMap.newKeySet();

    public boolean toggle(UUID uuid) {
        if (frozen.contains(uuid)) {
            frozen.remove(uuid);
            return false;
        }
        frozen.add(uuid);
        return true;
    }

    public boolean set(UUID uuid, boolean frozenNow) {
        if (frozenNow) {
            frozen.add(uuid);
        } else {
            frozen.remove(uuid);
        }
        return frozenNow;
    }

    public boolean isFrozen(UUID uuid) {
        return frozen.contains(uuid);
    }

    public void clear() {
        frozen.clear();
    }

    public Set<UUID> all() {
        return Collections.unmodifiableSet(frozen);
    }
}
