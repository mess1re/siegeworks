package me.mss1r.siegeworks.integration.recruits;

import com.talhanation.recruits.entities.SiegeEngineerEntity;
import me.mss1r.siegeworks.entity.base.AbstractSiegeEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayDeque;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

final class RecruitsDriveOrders {
    private static final int ORDER_LIFETIME_TICKS = 6000;
    static final int MAX_LEGS = 16;

    private static final Map<UUID, Order> BY_MACHINE = new HashMap<>();

    private RecruitsDriveOrders() {
    }

    static boolean issue(ServerPlayer player, AbstractSiegeEntity machine, BlockPos destination,
                         boolean dryRun, boolean append) {
        UUID commander = player.getUUID();
        Order order = append ? current(machine) : null;
        if (order != null && !order.commander.equals(commander)) order = null;
        if (order != null && order.legs.size() >= MAX_LEGS) return false;

        SiegeEngineerEntity operator = RecruitsCompat.commandedOperator(player, machine);
        SiegeEngineerEntity driver = operator != null ? operator : freeEngineerFor(player, machine);
        if (driver == null) return false;
        // The command menu checks availability before the player picks a destination.
        if (dryRun) return true;
        if (destination == null) return false;
        if (operator == null && !RecruitBoarding.board(driver, machine)) return false;

        if (order == null) {
            order = new Order(commander);
            BY_MACHINE.put(machine.getUUID(), order);
            if (operator != null) operator.setShouldMovePos(false);
        }
        order.issuedGameTime = gameTime(machine);
        order.legs.addLast(destination.immutable());
        return true;
    }

    private static void startLeg(SiegeEngineerEntity engineer, BlockPos target) {
        if (engineer.siegeController instanceof SiegeworksRecruitController controller) {
            controller.setDeploymentOverride(null);
        }
        engineer.setFollowState(0);
        engineer.setMovePos(target.immutable());
        engineer.setShouldMovePos(true);
    }

    private static SiegeEngineerEntity freeEngineerFor(ServerPlayer player, AbstractSiegeEntity siege) {
        return player.serverLevel().getEntitiesOfClass(SiegeEngineerEntity.class,
                        siege.getBoundingBox().inflate(RecruitsCompat.COMMAND_RANGE),
                        engineer -> !engineer.isPassenger()
                                && RecruitsCompat.commandable(player, engineer)
                                && !RecruitWork.busy(engineer)
                                && (!RecruitBoarding.isBoarding(engineer) || RecruitBoarding.isBoardingOn(engineer, siege)))
                .stream()
                .min(Comparator.comparing((SiegeEngineerEntity engineer) -> !RecruitBoarding.isBoardingOn(engineer, siege))
                        .thenComparingDouble(engineer -> engineer.distanceToSqr(siege)))
                .orElse(null);
    }

    private static Order current(AbstractSiegeEntity machine) {
        Order order = BY_MACHINE.get(machine.getUUID());
        if (order != null && gameTime(machine) - order.issuedGameTime > ORDER_LIFETIME_TICKS) {
            BY_MACHINE.remove(machine.getUUID());
            return null;
        }
        return order;
    }

    static List<BlockPos> route(AbstractSiegeEntity machine, UUID commander) {
        Order order = current(machine);
        return order != null && order.commander.equals(commander) ? List.copyOf(order.legs) : List.of();
    }

    static boolean any(AbstractSiegeEntity machine) {
        return current(machine) != null;
    }

    static boolean any(AbstractSiegeEntity machine, UUID commander) {
        Order order = current(machine);
        return order != null && order.commander.equals(commander);
    }

    static void forget(AbstractSiegeEntity machine) {
        BY_MACHINE.remove(machine.getUUID());
    }

    static boolean forget(AbstractSiegeEntity machine, UUID commander) {
        Order order = BY_MACHINE.get(machine.getUUID());
        return order != null && order.commander.equals(commander)
                && BY_MACHINE.remove(machine.getUUID(), order);
    }

    static void clear() {
        BY_MACHINE.clear();
    }

    static boolean tick(SiegeEngineerEntity engineer) {
        AbstractSiegeEntity machine = RecruitsCompat.workedMachine(engineer);
        if (machine == null || !machine.isOperator(engineer)) {
            return false;
        }

        Order order = current(machine);
        if (order == null) return false;

        if (!engineer.isEffectedByCommand(order.commander)) {
            BY_MACHINE.remove(machine.getUUID());
            return false;
        }

        if (order.started && engineer.getShouldMovePos()) {
            return true;
        }

        if (!commanderPresent(engineer, machine, order)) {
            return false;
        }

        BlockPos leg = order.legs.peekFirst();
        if (leg == null) {
            BY_MACHINE.remove(machine.getUUID());
            return false;
        }

        order.started = true;
        order.issuedGameTime = gameTime(machine);
        startLeg(engineer, leg);
        return true;
    }

    static boolean legReached(SiegeEngineerEntity engineer, BlockPos reached) {
        AbstractSiegeEntity machine = RecruitsCompat.workedMachine(engineer);
        if (machine == null || !machine.isOperator(engineer)) {
            return false;
        }

        Order order = current(machine);
        if (order == null || !order.started) {
            return false;
        }

        BlockPos leg = order.legs.peekFirst();
        if (leg == null || !leg.equals(reached)) {
            return false;
        }

        order.legs.pollFirst();
        BlockPos next = order.legs.peekFirst();
        if (next == null || !commanderPresent(engineer, machine, order)) {
            BY_MACHINE.remove(machine.getUUID());
            return false;
        }

        order.issuedGameTime = gameTime(machine);
        startLeg(engineer, next);
        return true;
    }

    private static boolean commanderPresent(SiegeEngineerEntity engineer, AbstractSiegeEntity machine,
                                             Order order) {
        if (engineer.level().getServer() == null
                || engineer.level().getServer().getPlayerList().getPlayer(order.commander) == null
                || !engineer.isEffectedByCommand(order.commander)) {
            BY_MACHINE.remove(machine.getUUID());
            return false;
        }
        return true;
    }

    private static long gameTime(AbstractSiegeEntity machine) {
        return machine.level().getGameTime();
    }

    private static final class Order {
        private final Deque<BlockPos> legs = new ArrayDeque<>();
        private final UUID commander;
        private long issuedGameTime;
        private boolean started;

        private Order(UUID commander) {
            this.commander = commander;
        }
    }
}
