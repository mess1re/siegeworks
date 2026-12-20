package me.mss1r.siegeworks.gameplay.firearm;

public record FirearmLoad(Charge charge, boolean wound) {
    public static final FirearmLoad EMPTY = new FirearmLoad(Charge.EMPTY, false);

    public enum Charge { EMPTY, PREPARED, POWDER, BALL, RAMMED, PRIMING, PRIMED, READY }
    public enum FireRequirement { CHARGE, KEY, IGNITER, NONE }
    public enum Operation {
        PREPARE, POWDER, BALL, RAM, RAM_STORED, WIND, PRIME, SET_LOCK, FIRE,
        STOW_RAMROD, TAKE_RAMROD;

        public boolean usesFreeHand() {
            return this == PREPARE || this == PRIME || this == SET_LOCK;
        }
    }

    public FirearmLoad {
        if (charge == null || (charge != Charge.READY && wound != (charge == Charge.PRIMING || charge == Charge.PRIMED))) {
            throw new IllegalArgumentException("Invalid load");
        }
    }

    public Operation lockAction(boolean wheellock) {
        if (!wheellock) return charge == Charge.RAMMED ? Operation.PRIME : null;
        return switch (charge) {
            case EMPTY -> Operation.PREPARE;
            case PRIMING -> Operation.PRIME;
            case PRIMED -> Operation.SET_LOCK;
            default -> null;
        };
    }

    public String chargeKey(boolean wheellock) {
        if (!wheellock && charge == Charge.RAMMED) return "firearm.siegeworks.charge.needs_priming";
        if (wheellock && charge == Charge.EMPTY) return "firearm.siegeworks.charge.unprepared";
        return "firearm.siegeworks.charge." + charge.name().toLowerCase(java.util.Locale.ROOT);
    }

    public boolean accepts(Operation operation, boolean wheellock) {
        return switch (operation) {
            case PREPARE, PRIME, SET_LOCK -> operation == lockAction(wheellock);
            case POWDER -> charge == (wheellock ? Charge.PREPARED : Charge.EMPTY);
            case BALL -> charge == Charge.POWDER;
            case RAM -> charge == Charge.BALL;
            case RAM_STORED -> wheellock && charge == Charge.BALL;
            case STOW_RAMROD, TAKE_RAMROD -> wheellock;
            case WIND -> wheellock && charge == Charge.RAMMED;
            case FIRE -> charge == Charge.READY && (!wheellock || wound);
        };
    }

    public FireRequirement fireRequirement(boolean wheellock, boolean igniter) {
        if (wheellock && charge == Charge.RAMMED) return FireRequirement.KEY;
        if (charge != Charge.READY) return FireRequirement.CHARGE;
        if (wheellock && !wound) return FireRequirement.KEY;
        if (!wheellock && !igniter) return FireRequirement.IGNITER;
        return FireRequirement.NONE;
    }

    public FirearmLoad complete(Operation operation, boolean wheellock) {
        if (!accepts(operation, wheellock)) throw new IllegalStateException("Cannot " + operation + " with " + this);
        return switch (operation) {
            case PREPARE -> new FirearmLoad(Charge.PREPARED, false);
            case POWDER -> new FirearmLoad(Charge.POWDER, false);
            case BALL -> new FirearmLoad(Charge.BALL, false);
            case RAM, RAM_STORED -> new FirearmLoad(Charge.RAMMED, false);
            case STOW_RAMROD, TAKE_RAMROD -> this;
            case WIND -> new FirearmLoad(Charge.PRIMING, true);
            case PRIME -> new FirearmLoad(wheellock ? Charge.PRIMED : Charge.READY, wheellock);
            case SET_LOCK -> new FirearmLoad(Charge.READY, true);
            case FIRE -> EMPTY;
        };
    }

    /*
     * Matchlock arquebus only. Keep the cord separate from the wheellock's spanner.
     * The old save keys were MatchShots and MatchLit. Full implementation: 4b0f4e8.
     *
     * static final int SHOTS_PER_MATCH = 16;
     * if (matchShots == 0 && material.is(Items.STRING)) return INSERT_MATCH;
     * if (matchShots > 0 && !matchLit && material.is(Items.FLINT_AND_STEEL)) return LIGHT_MATCH;
     * if (matchLit && player.isShiftKeyDown() && material.isEmpty()) return EXTINGUISH_MATCH;
     *
     * // Spend one string on insertion and one flint and steel use on lighting.
     * // Going underwater also extinguishes the match. Keep the remaining shots.
     * case INSERT_MATCH -> new FirearmLoad(charge, SHOTS_PER_MATCH, false);
     * case LIGHT_MATCH -> new FirearmLoad(charge, matchShots, true);
     * case EXTINGUISH_MATCH -> new FirearmLoad(charge, matchShots, false);
     * // Requires charge == Charge.READY && matchLit.
     * case FIRE -> new FirearmLoad(Charge.EMPTY, matchShots - 1, matchShots > 1);
     */
}
