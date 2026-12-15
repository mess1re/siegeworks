package me.mss1r.siegeworks.integration.recruits;

import com.talhanation.recruits.entities.AbstractRecruitEntity;
import com.talhanation.recruits.pathfinding.AsyncPath;
import me.mss1r.siegeworks.api.SiegeClimbableControl;
import me.mss1r.siegeworks.api.SiegeTransportControl;
import me.mss1r.siegeworks.entity.siege.SiegeLadderEntity;
import me.mss1r.siegeworks.entity.siege.SiegeTowerEntity;
import me.mss1r.siegeworks.gameplay.movement.ladder.LadderTraversalControl;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.Comparator;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

final class RecruitsSiegeTraversal {
    private static final double MIN_ELEVATION_CHANGE = 1.25D;
    private static final double LADDER_SEARCH_RANGE = 32.0D;
    private static final double ROUTE_ENDPOINT_PROGRESS_MARGIN = 0.15D;
    private static final double DESTINATION_CHANGE_DISTANCE_SQR = 8.0D * 8.0D;
    private static final int FAILED_ROUTE_RETRY_TICKS = 40;
    private static final int COMPLETED_ROUTE_RETRY_TICKS = 600;
    private static final int APPROACH_TIMEOUT_TICKS = 240;
    private static final double JOIN_LINE_DISTANCE_SQR = 8.0D * 8.0D;
    private static final int STALLED_LINE_TICKS = 400;
    private static final int WALK_RECHECK_TICKS = 100;
    private static final double WALK_ARRIVAL_DISTANCE_SQR = 2.0D * 2.0D;
    private static final int WALK_SEARCH_TICKS = 60;
    private static final int ROUTE_HANDOFF_TICKS = 40;
    private static final double ROUTE_HANDOFF_DISTANCE_SQR = 2.5D * 2.5D;
    private static final int GROUND_EXIT_PATIENCE_TICKS = 100;

    private static final Map<AbstractRecruitEntity, LadderRoute> LADDER_ROUTES = new WeakHashMap<>();
    private static final Map<AbstractRecruitEntity, Integer> RETRY_AFTER_TICK = new WeakHashMap<>();
    private static final Map<AbstractRecruitEntity, CompletedLadderRoute> COMPLETED_ROUTES = new WeakHashMap<>();
    private static final Map<AbstractRecruitEntity, ExitRequest> TRANSPORT_EXIT_REQUESTS = new WeakHashMap<>();
    private static final Map<AbstractRecruitEntity, TransportExitRoute> TRANSPORT_EXIT_ROUTES = new WeakHashMap<>();
    private static final Map<AbstractRecruitEntity, RouteHandoff> ROUTE_HANDOFFS = new WeakHashMap<>();
    private static final Map<AbstractRecruitEntity, WalkSearch> WALK_SEARCHES = new WeakHashMap<>();

    private RecruitsSiegeTraversal() {
    }

    static void clear() {
        LADDER_ROUTES.clear();
        RETRY_AFTER_TICK.clear();
        COMPLETED_ROUTES.clear();
        TRANSPORT_EXIT_REQUESTS.clear();
        TRANSPORT_EXIT_ROUTES.clear();
        ROUTE_HANDOFFS.clear();
        RecruitBoarding.clear();
        WALK_SEARCHES.clear();
    }

    static boolean hasTowerTraffic(SiegeTowerEntity tower) {
        UUID towerUuid = tower.getUUID();
        return TRANSPORT_EXIT_REQUESTS.values().stream()
                        .anyMatch(request -> towerUuid.equals(request.transportUuid()))
                || TRANSPORT_EXIT_ROUTES.values().stream()
                        .anyMatch(route -> towerUuid.equals(route.transportUuid()))
                || RecruitBoarding.hasTowerTraffic(towerUuid);
    }

    static String routeDescription(AbstractRecruitEntity recruit) {
        if (!RecruitsDebug.enabled()) {
            return null;
        }
        String boarding = RecruitBoarding.description(recruit);
        if (boarding != null) return boarding;
        if (TRANSPORT_EXIT_ROUTES.containsKey(recruit)) {
            return "leaving a transport";
        }
        if (TRANSPORT_EXIT_REQUESTS.containsKey(recruit)) {
            return "waiting to leave a transport";
        }
        if (ROUTE_HANDOFFS.containsKey(recruit)) {
            return "handing a route back";
        }
        LadderRoute route = LADDER_ROUTES.get(recruit);
        if (route != null) {
            return route.suspendedMoveOrder
                    ? "climbing a ladder, move order suspended"
                    : "climbing a ladder";
        }
        if (recruit.isPassenger()) {
            return "riding";
        }
        return null;
    }

    static void tick(AbstractRecruitEntity recruit) {
        if (!(recruit.level() instanceof ServerLevel serverLevel)) {
            return;
        }

        if (RecruitBoarding.tick(recruit, serverLevel)) {
            return;
        }

        if (tickTransportExitRoute(recruit, serverLevel)) {
            return;
        }

        if (recruit.getVehicle() instanceof SiegeTransportControl transport) {
            cancelLadderRoute(recruit, serverLevel);
            ExitRequest request = TRANSPORT_EXIT_REQUESTS.get(recruit);
            if (request == null) {
                return;
            }
            if (!recruit.getVehicle().getUUID().equals(request.transportUuid())) {
                TRANSPORT_EXIT_REQUESTS.remove(recruit);
                return;
            }
            Vec3 destination = getDestination(recruit);
            UUID transportUuid = recruit.getVehicle().getUUID();

            if (request.overBridge()
                    && transport.preparePassengerForAutomatedExit(recruit)
                    && transport.canPassengerExit(recruit)
                    && transport.disembarkPassenger(recruit)) {
                TRANSPORT_EXIT_REQUESTS.remove(recruit);
                recruit.shouldMount(false, transportUuid);
                TRANSPORT_EXIT_ROUTES.put(recruit, new TransportExitRoute(transportUuid, destination));
                return;
            }
            if (request.overBridge() && recruit.getVehicle() instanceof SiegeTowerEntity tower
                    && (tower.bridgeMoving() || tower.bridgeLeadsSomewhere())) {
                return;
            }
            if (request.overBridge()) {
                // When sent out over the bridge, it stays aboard instead of dropping at the tower's base.
                if (recruit.tickCount - request.createdTick() >= GROUND_EXIT_PATIENCE_TICKS) {
                    TRANSPORT_EXIT_REQUESTS.remove(recruit);
                    RecruitsDebug.tower(recruit, "found no way across the bridge and stays aboard");
                    if (recruit.getOwner() instanceof ServerPlayer owner) {
                        owner.displayClientMessage(Component.translatable(
                                "message.siegeworks.recruits.tower_unload_no_surface"), true);
                    }
                }
                return;
            }
            boolean waitedLongEnough = recruit.tickCount - request.createdTick() >= GROUND_EXIT_PATIENCE_TICKS;
            if (transport.disembarkPassengerToGround(recruit, waitedLongEnough)) {
                TRANSPORT_EXIT_REQUESTS.remove(recruit);
                recruit.shouldMount(false, transportUuid);
            }
            return;
        }

        TRANSPORT_EXIT_REQUESTS.remove(recruit);
        if (recruit.isPassenger()) {
            cancelLadderRoute(recruit, serverLevel);
            return;
        }

        if (tickRouteHandoff(recruit)) return;
        LadderRoute route = LADDER_ROUTES.get(recruit);
        if (route == null) {
            findLadder(recruit, serverLevel);
        } else {
            followLadder(recruit, serverLevel, route);
        }
    }

    private static void followLadder(AbstractRecruitEntity recruit, ServerLevel level, LadderRoute route) {
        if (!route.updateDestination(recruit)) {
            boolean redirected = route.suspendedMoveOrder && recruit.getShouldMovePos();
            cancelLadderRoute(recruit, level);
            if (redirected) RETRY_AFTER_TICK.put(recruit, recruit.tickCount + FAILED_ROUTE_RETRY_TICKS);
            return;
        }
        Entity entity = level.getEntity(route.ladderUuid);
        if (!(entity instanceof SiegeLadderEntity ladder) || !ladder.isReadyForAutomatedClimb()) {
            failRoute(recruit, level);
            return;
        }
        RecruitsDebug.ladder(recruit, ladder, route.destination);
        if (route.phase == LadderPhase.APPROACH) {
            if (Math.abs(route.destination.y - recruit.getY()) < MIN_ELEVATION_CHANGE
                    || !isUsefulRoute(recruit.position(), route.destination, ladder, route.upward)) {
                failRoute(recruit, level);
                return;
            }
            Vec3 entrance = route.upward ? ladder.getAutomatedBottomApproach() : ladder.getAutomatedTopExit();
            double distance = recruit.distanceToSqr(entrance);
            if (route.stalled(distance, recruit.tickCount, APPROACH_TIMEOUT_TICKS)) {
                failRoute(recruit, level);
                return;
            }
            if (distance > JOIN_LINE_DISTANCE_SQR) {
                LadderTraversalControl.approach(recruit, ladder);
                RecruitsWalkOrders.walkTo(recruit, entrance, 1.15D);
                return;
            }
            RecruitsWalkOrders.stop(recruit);
        }

        switch (ladder.advanceAutomatedClimber(recruit, route.upward)) {
            case WAITING -> {
                Vec3 place = ladder.getAutomatedQueuePosition(recruit, route.upward);
                if (route.queueStalled(recruit, place)) failRoute(recruit, level);
            }
            // Once off the ground, only the ladder knows when it's safe to let go.
            case IN_PROGRESS -> route.phase = LadderPhase.CLIMB;
            case FAILED -> failRoute(recruit, level);
            case COMPLETE -> {
                LADDER_ROUTES.remove(recruit);
                RETRY_AFTER_TICK.put(recruit, recruit.tickCount + FAILED_ROUTE_RETRY_TICKS);
                COMPLETED_ROUTES.put(recruit, new CompletedLadderRoute(
                        route.ladderUuid, route.upward, route.destination,
                        recruit.tickCount + COMPLETED_ROUTE_RETRY_TICKS));
                route.resumeMoveOrder(recruit);
                beginRouteHandoff(recruit, route.destination);
            }
        }
    }

    private static void findLadder(AbstractRecruitEntity recruit, ServerLevel serverLevel) {
        Integer retry = RETRY_AFTER_TICK.get(recruit);
        if (retry != null) {
            if (retry > recruit.tickCount) return;
            RETRY_AFTER_TICK.remove(recruit);
        }

        Vec3 destination = getDestination(recruit);
        if (destination == null) {
            finishWalkSearch(recruit);
            COMPLETED_ROUTES.remove(recruit);
            return;
        }

        CompletedLadderRoute completedRoute = COMPLETED_ROUTES.get(recruit);
        if (completedRoute != null && (recruit.tickCount >= completedRoute.expiresTick
                || destination.distanceToSqr(completedRoute.destination) > DESTINATION_CHANGE_DISTANCE_SQR)) {
            COMPLETED_ROUTES.remove(recruit);
            completedRoute = null;
        }

        if (Math.abs(destination.y - recruit.getY()) < MIN_ELEVATION_CHANGE) {
            finishWalkSearch(recruit);
            return;
        }

        WalkResult walk = checkWalk(recruit, destination);
        if (walk == WalkResult.PENDING) return;
        if (walk == WalkResult.REACHABLE) {
            RETRY_AFTER_TICK.put(recruit, recruit.tickCount + WALK_RECHECK_TICKS);
            return;
        }

        boolean upward = destination.y > recruit.getY();
        CompletedLadderRoute suppressedRoute = completedRoute;
        AABB searchBox = recruit.getBoundingBox().inflate(LADDER_SEARCH_RANGE);
        SiegeLadderEntity ladder = serverLevel.getEntitiesOfClass(SiegeLadderEntity.class, searchBox,
                        SiegeLadderEntity::isReadyForAutomatedClimb).stream()
                .filter(candidate -> suppressedRoute == null
                        || !suppressedRoute.matches(candidate.getUUID(), upward))
                .filter(candidate -> isUsefulRoute(recruit.position(), destination, candidate, upward))
                .filter(candidate -> candidate.canTraverse(recruit, upward))
                .min(Comparator.comparingDouble(candidate -> routeScore(recruit.position(), destination, candidate, upward)))
                .orElse(null);
        if (ladder != null) {
            LadderRoute newRoute = new LadderRoute(ladder.getUUID(), upward, destination, recruit.tickCount,
                    hasMoveOrder(recruit));
            LADDER_ROUTES.put(recruit, newRoute);
            if (newRoute.suspendedMoveOrder) {
                recruit.setShouldMovePos(false);
            }
            RecruitsWalkOrders.stop(recruit);
            LadderTraversalControl.approach(recruit, ladder);
        } else {
            // No ladder nearby. Give the pathfinder a break before trying again.
            RETRY_AFTER_TICK.put(recruit, recruit.tickCount + FAILED_ROUTE_RETRY_TICKS);
        }
    }

    private enum WalkResult { PENDING, REACHABLE, BLOCKED }

    private static WalkResult checkWalk(AbstractRecruitEntity recruit, Vec3 destination) {
        WalkSearch search = WALK_SEARCHES.get(recruit);
        if (search != null && search.destination.distanceToSqr(destination) > WALK_ARRIVAL_DISTANCE_SQR) {
            finishWalkSearch(recruit);
            search = null;
        }
        if (search == null) {
            Path path = recruit.getNavigation().createPath(BlockPos.containing(destination), 1);
            if (path == null) return WalkResult.BLOCKED;
            search = new WalkSearch(destination, path, recruit.tickCount, hasMoveOrder(recruit));
            WALK_SEARCHES.put(recruit, search);
        }
        if (search.path instanceof AsyncPath async && !async.isProcessed()) {
            if (recruit.tickCount - search.startedTick > WALK_SEARCH_TICKS) {
                finishWalkSearch(recruit);
                return WalkResult.BLOCKED;
            }
            // Recruits can mark a move complete directly below the target floor.
            if (search.suspendedMoveOrder && recruit.getShouldMovePos()) recruit.setShouldMovePos(false);
            return WalkResult.PENDING;
        }
        finishWalkSearch(recruit);
        Node end = search.path.getEndNode();
        return end != null && Vec3.atBottomCenterOf(end.asBlockPos()).distanceToSqr(destination) <= WALK_ARRIVAL_DISTANCE_SQR
                ? WalkResult.REACHABLE : WalkResult.BLOCKED;
    }

    private static void finishWalkSearch(AbstractRecruitEntity recruit) {
        WalkSearch search = WALK_SEARCHES.remove(recruit);
        if (search != null && search.suspendedMoveOrder && recruit.getFollowState() == 0
                && recruit.getMovePos() != null && !recruit.getShouldMovePos()) {
            recruit.setShouldMovePos(true);
        }
    }

    private static boolean hasMoveOrder(AbstractRecruitEntity recruit) {
        return recruit.getFollowState() == 0 && recruit.getShouldMovePos() && recruit.getMovePos() != null;
    }

    private static boolean isUsefulRoute(Vec3 origin, Vec3 destination, SiegeLadderEntity ladder, boolean upward) {
        Vec3 entrance = upward ? ladder.getAutomatedBottomApproach() : ladder.getAutomatedTopExit();
        Vec3 exit = upward ? ladder.getAutomatedTopExit() : ladder.getAutomatedBottomApproach();
        Vec3 ladderAxis = exit.subtract(entrance);
        double axisLengthSqr = ladderAxis.lengthSqr();
        if (axisLengthSqr < 1.0D) {
            return false;
        }

        double originProgress = origin.subtract(entrance).dot(ladderAxis) / axisLengthSqr;
        double destinationProgress = destination.subtract(entrance).dot(ladderAxis) / axisLengthSqr;
        boolean advancesElevation = upward ? exit.y > origin.y + 1.0D : exit.y < origin.y - 1.0D;
        return advancesElevation
                && originProgress < 0.5D + ROUTE_ENDPOINT_PROGRESS_MARGIN
                && destinationProgress > 0.5D - ROUTE_ENDPOINT_PROGRESS_MARGIN
                && destinationProgress > originProgress + ROUTE_ENDPOINT_PROGRESS_MARGIN
                && entrance.distanceToSqr(origin) <= LADDER_SEARCH_RANGE * LADDER_SEARCH_RANGE;
    }

    private static double routeScore(Vec3 origin, Vec3 destination, SiegeLadderEntity ladder, boolean upward) {
        Vec3 entrance = upward ? ladder.getAutomatedBottomApproach() : ladder.getAutomatedTopExit();
        Vec3 exit = upward ? ladder.getAutomatedTopExit() : ladder.getAutomatedBottomApproach();
        return entrance.distanceToSqr(origin) + exit.distanceToSqr(destination) * 0.25D;
    }

    private static Vec3 getDestination(AbstractRecruitEntity recruit) {
        return switch (recruit.getFollowState()) {
            case 0 -> {
                BlockPos move = recruit.getMovePos();
                if (move != null) {
                    WalkSearch search = WALK_SEARCHES.get(recruit);
                    if (recruit.getShouldMovePos() || search != null && search.suspendedMoveOrder) {
                        yield move.getCenter();
                    }
                }
                LivingEntity target = recruit.getTarget();
                yield target != null && target.isAlive() ? target.position() : null;
            }
            case 1 -> recruit.getOwner() == null ? null : recruit.getOwner().position();
            case 2, 3, 4 -> recruit.getHoldPos();
            case 5 -> recruit.getProtectingMob() == null ? null : recruit.getProtectingMob().position();
            default -> null;
        };
    }

    private static boolean tickTransportExitRoute(AbstractRecruitEntity recruit, ServerLevel serverLevel) {
        TransportExitRoute route = TRANSPORT_EXIT_ROUTES.get(recruit);
        if (route == null) {
            return false;
        }

        Entity entity = serverLevel.getEntity(route.transportUuid);
        if (!(entity instanceof SiegeTransportControl transport)) {
            TRANSPORT_EXIT_ROUTES.remove(recruit);
            return false;
        }

        SiegeTransportControl.ExitResult result = transport.advanceAutomatedExit(recruit);
        if (result == SiegeTransportControl.ExitResult.IN_PROGRESS) {
            RecruitsWalkOrders.stop(recruit);
            return true;
        }

        TRANSPORT_EXIT_ROUTES.remove(recruit);
        if (result == SiegeTransportControl.ExitResult.COMPLETE) {
            beginRouteHandoff(recruit, route.destination);
        } else {
            transport.cancelAutomatedExit(recruit);
        }
        return false;
    }

    private static void beginRouteHandoff(AbstractRecruitEntity recruit, Vec3 destination) {
        if (destination == null || recruit.position().distanceToSqr(destination) <= ROUTE_HANDOFF_DISTANCE_SQR) {
            return;
        }
        ROUTE_HANDOFFS.put(recruit, new RouteHandoff(
                recruit.position(), destination, recruit.tickCount + ROUTE_HANDOFF_TICKS));
        RecruitsWalkOrders.walkTo(recruit, destination, 1.15D);
    }

    private static boolean tickRouteHandoff(AbstractRecruitEntity recruit) {
        RouteHandoff handoff = ROUTE_HANDOFFS.get(recruit);
        if (handoff == null) {
            return false;
        }

        Vec3 destination = getDestination(recruit);
        if (destination == null || recruit.tickCount >= handoff.expiresTick
                || destination.distanceToSqr(handoff.destination) > DESTINATION_CHANGE_DISTANCE_SQR
                || recruit.position().distanceToSqr(handoff.start) >= ROUTE_HANDOFF_DISTANCE_SQR
                || recruit.position().distanceToSqr(destination) <= ROUTE_HANDOFF_DISTANCE_SQR) {
            ROUTE_HANDOFFS.remove(recruit);
            return false;
        }

        RecruitsWalkOrders.walkTo(recruit, destination, 1.15D);
        return true;
    }

    static void cancelLadderRoute(AbstractRecruitEntity recruit, ServerLevel serverLevel) {
        finishWalkSearch(recruit);
        LadderRoute route = LADDER_ROUTES.remove(recruit);
        if (route == null) {
            return;
        }
        RecruitsWalkOrders.stop(recruit);
        Entity entity = serverLevel.getEntity(route.ladderUuid);
        if (entity instanceof SiegeClimbableControl ladder) {
            ladder.cancelAutomatedClimb(recruit);
        }
        route.resumeMoveOrder(recruit);
    }

    private static void failRoute(AbstractRecruitEntity recruit, ServerLevel level) {
        cancelLadderRoute(recruit, level);
        RETRY_AFTER_TICK.put(recruit, recruit.tickCount + FAILED_ROUTE_RETRY_TICKS);
    }

    static boolean hasActiveLadderRoute(AbstractRecruitEntity recruit) {
        return LADDER_ROUTES.containsKey(recruit);
    }

    static boolean requestTransportExit(AbstractRecruitEntity recruit) {
        return requestTransportExit(recruit, true);
    }

    static boolean requestTransportExit(AbstractRecruitEntity recruit, boolean overBridge) {
        Entity vehicle = recruit.getVehicle();
        if (!(vehicle instanceof SiegeTransportControl)) {
            return false;
        }
        TRANSPORT_EXIT_REQUESTS.put(recruit,
                new ExitRequest(vehicle.getUUID(), overBridge, recruit.tickCount));
        return true;
    }

    private record ExitRequest(UUID transportUuid, boolean overBridge, int createdTick) {
    }

    private enum LadderPhase { APPROACH, QUEUE, CLIMB }

    private static final class LadderRoute {
        private final UUID ladderUuid;
        private final boolean upward;
        private final boolean suspendedMoveOrder;
        private Vec3 destination;
        private LadderPhase phase = LadderPhase.APPROACH;
        private Vec3 linePlace;
        private double closestSqr = Double.MAX_VALUE;
        private int progressTick;

        private LadderRoute(UUID ladderUuid, boolean upward, Vec3 destination, int createdTick,
                            boolean suspendedMoveOrder) {
            this.ladderUuid = ladderUuid;
            this.upward = upward;
            this.destination = destination;
            this.suspendedMoveOrder = suspendedMoveOrder;
            this.progressTick = createdTick;
        }

        boolean updateDestination(AbstractRecruitEntity recruit) {
            boolean newOrder = suspendedMoveOrder && recruit.getShouldMovePos();
            Vec3 next;
            if (suspendedMoveOrder && recruit.getFollowState() == 0) {
                BlockPos move = recruit.getMovePos();
                if (move == null) return !newOrder && phase == LadderPhase.CLIMB;
                next = newOrder ? move.getCenter() : destination;
            } else {
                next = getDestination(recruit);
            }
            if (next == null) return !newOrder && phase == LadderPhase.CLIMB;

            // Formation orders get repeated. A small correction shouldn't lose our place in line.
            boolean redirected = next.distanceToSqr(destination) > DESTINATION_CHANGE_DISTANCE_SQR;
            if (redirected && phase != LadderPhase.CLIMB) return false;
            if (newOrder || redirected) destination = next;
            if (newOrder) recruit.setShouldMovePos(false);
            return true;
        }

        void resumeMoveOrder(AbstractRecruitEntity recruit) {
            if (suspendedMoveOrder && recruit.getFollowState() == 0
                    && recruit.getMovePos() != null && !recruit.getShouldMovePos()) {
                recruit.setMovePos(BlockPos.containing(destination));
                recruit.setShouldMovePos(true);
            }
        }

        boolean queueStalled(AbstractRecruitEntity recruit, Vec3 place) {
            if (phase != LadderPhase.QUEUE || place.distanceToSqr(linePlace) > 0.25D) {
                phase = LadderPhase.QUEUE;
                linePlace = place;
                closestSqr = Double.MAX_VALUE;
                progressTick = recruit.tickCount;
            }
            return stalled(recruit.distanceToSqr(place), recruit.tickCount, STALLED_LINE_TICKS);
        }

        boolean stalled(double distanceSqr, int tick, int timeout) {
            if (distanceSqr < closestSqr - 0.25D) {
                closestSqr = distanceSqr;
                progressTick = tick;
            }
            return tick - progressTick > timeout;
        }
    }

    private record WalkSearch(Vec3 destination, Path path, int startedTick, boolean suspendedMoveOrder) {
    }

    private record CompletedLadderRoute(UUID ladderUuid, boolean upward, Vec3 destination, int expiresTick) {
        private boolean matches(UUID candidateUuid, boolean candidateUpward) {
            return ladderUuid.equals(candidateUuid) && upward == candidateUpward;
        }
    }

    private record TransportExitRoute(UUID transportUuid, Vec3 destination) {
    }

    private record RouteHandoff(Vec3 start, Vec3 destination, int expiresTick) {
    }
}
