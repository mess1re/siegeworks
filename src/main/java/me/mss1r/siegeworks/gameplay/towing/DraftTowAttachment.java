package me.mss1r.siegeworks.gameplay.towing;

import me.mss1r.siegeworks.entity.base.AbstractSiegeEntity;

/** The animal remains an independent entity; this link does not change its passenger tree. */
public interface DraftTowAttachment {
    AbstractSiegeEntity siegeworks$towedEngine();
    boolean siegeworks$hasTowAttachment();
    void siegeworks$setTowAttachment(AbstractSiegeEntity engine);
}
