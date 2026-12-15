package me.mss1r.siegeworks.gameplay.ownership;

public enum SiegeRelation {
    OWNER,
    FRIENDLY,
    NEUTRAL,
    HOSTILE;

    public boolean sameSide() { return this == OWNER || this == FRIENDLY; }
}
