package me.mss1r.siegeworks.integration.recruits;

import com.talhanation.recruits.entities.AbstractRecruitEntity;
import me.mss1r.siegeworks.entity.base.AbstractSiegeEntity;
import me.mss1r.siegeworks.entity.siege.MantletEntity;
import me.mss1r.siegeworks.entity.siege.SiegeTowerEntity;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.Nullable;

import java.util.function.Predicate;

/** Map tooltips use null for an available order and a translated reason otherwise. */
public final class RecruitsOrderChecks {
    private RecruitsOrderChecks() {
    }

    @Nullable
    public static Component unload(ServerPlayer player, SiegeTowerEntity tower,
                                   Predicate<AbstractRecruitEntity> chosen) {
        if (RecruitsCompat.aboard(player, tower, true, chosen) == 0) {
            return reason("nobody_inside");
        }
        return RecruitsCompat.bridgeWithinReach(player, tower) ? null : reason("no_driver");
    }

    @Nullable
    public static Component returnToTower(ServerPlayer player, SiegeTowerEntity tower,
                                          Predicate<AbstractRecruitEntity> chosen) {
        if (RecruitsCompat.awayFromTower(player, tower, chosen) == 0) {
            return reason("nobody_away");
        }
        return RecruitsCompat.bridgeWithinReach(player, tower) ? null : reason("no_driver");
    }

    @Nullable
    public static Component bridge(ServerPlayer player, SiegeTowerEntity tower) {
        return RecruitsCompat.setTowerBridge(player, tower, null, true) ? null : reason("no_driver");
    }

    @Nullable
    public static Component flap(ServerPlayer player, AbstractSiegeEntity siege) {
        if (!(siege instanceof MantletEntity) || !RecruitsCompat.commands(player, siege)) {
            return reason("not_yours");
        }
        return RecruitsCompat.commandedOperator(player, siege) == null ? reason("no_driver") : null;
    }

    @Nullable
    public static Component weapon(ServerPlayer player, AbstractSiegeEntity siege) {
        return RecruitsCompat.commandedOperator(player, siege) == null ? reason("no_layer") : null;
    }

    @Nullable
    public static Component drive(ServerPlayer player, AbstractSiegeEntity siege) {
        return RecruitsCompat.driveMachine(player, siege, null, true) ? null : reason("no_engineer");
    }

    private static Component reason(String key) {
        return Component.translatable("gui.siegeworks.rts.action." + key);
    }
}
