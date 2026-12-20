package me.mss1r.siegeworks.integration.recruits;

import com.talhanation.recruits.entities.SiegeEngineerEntity;
import com.talhanation.recruits.init.ModEntityTypes;
import com.talhanation.recruits.world.RecruitsGroup;
import com.talhanation.recruits.world.RecruitsGroupsSaveData;
import me.mss1r.recruitsrtscommand.api.FireZoneShape;
import me.mss1r.recruitsrtscommand.api.RecruitsRTSCommandApi;
import me.mss1r.recruitsrtscommand.common.command.CommandUnitSnapshot;
import me.mss1r.recruitsrtscommand.common.command.CommandUnitType;
import me.mss1r.recruitsrtscommand.common.command.MapCommandOrderService;
import me.mss1r.siegeworks.entity.base.AbstractSiegeEntity;
import me.mss1r.siegeworks.gameplay.firearm.FirearmLoad;
import me.mss1r.siegeworks.gameplay.firearm.FirearmStack;
import me.mss1r.siegeworks.gametest.SiegeGameTestPlayers;
import me.mss1r.siegeworks.registry.SiegeworksEntities;
import me.mss1r.siegeworks.registry.SiegeworksItems;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Exercises the registered RTS API listeners and providers, not their private implementations. */
public final class RtsIntegrationGameTests {
    @GameTest(template = "empty")
    public static void firearmOrders(GameTestHelper helper) {
        var player = commander(helper);
        var unit = engineer(helper, player, 2);
        var weapon = new ItemStack(SiegeworksItems.ARQUEBUS.get());
        FirearmStack.save(weapon, new FirearmLoad(FirearmLoad.Charge.READY, true));
        unit.setItemInHand(InteractionHand.MAIN_HAND, weapon);
        unit.setShouldRanged(true);
        var goal = new RecruitsFirearmGoal(unit);
        var members = List.of(unit.getUUID());
        var group = new RecruitsGroup("Gunners", player, 0);
        group.addMember(unit.getUUID());
        var selection = group.getUUID();
        unit.setGroupUUID(selection);
        var groups = RecruitsGroupsSaveData.get(player.serverLevel().getServer().overworld()).getAllGroups();
        var orders = MapCommandOrderService.INSTANCE;
        groups.add(group);
        try {
            var shooter = onMap(player, unit);
            helper.assertTrue(shooter.canVolley(), "Map did not offer volley fire for the arquebusier");
            helper.assertTrue(shooter.type() == CommandUnitType.RANGED, "Map classified an arquebusier as infantry");
            orders.submitStrategicFireOrder(player, selection, members, helper.absolutePos(new BlockPos(2, 1, 12)),
                    2, 2, FireZoneShape.CIRCLE.ordinal());
            helper.assertTrue(unit.getShouldStrategicFire() && goal.canUse(), "RTS fire order missed the gunner");
            orders.submitStrategicFireHoldOrder(player, selection, members);
            helper.assertTrue(!unit.getShouldStrategicFire() && !goal.canUse(), "RTS hold order missed the gunner");

            unit.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(SiegeworksItems.HAND_CANNON.get()));
            helper.assertTrue(onMap(player, unit).canVolley(), "Map did not offer volley fire for the hand cannon");
            unit.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            var unarmed = onMap(player, unit);
            helper.assertTrue(!unarmed.canVolley() && unarmed.type() == CommandUnitType.INFANTRY,
                    "Map kept an unarmed engineer in the firing line");
        } finally {
            orders.clearPlayerOrders(player.getUUID());
            groups.remove(group);
            unit.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void selectedMapEngineers(GameTestHelper helper) {
        var commander = commander(helper);
        var owned = engineer(helper, commander, 2);
        var unselected = engineer(helper, commander, 3);
        var foreign = engineer(helper, SiegeGameTestPlayers.create(helper.getLevel()), 4);
        var guns = List.of(artillery(helper, owned), artillery(helper, unselected), artillery(helper, foreign));
        BlockPos center = helper.absolutePos(new BlockPos(8, 1, 8));
        try {
            RecruitsRTSCommandApi.areaFireOrdered(commander,
                    List.of(owned.getUUID(), owned.getUUID(), foreign.getUUID()), center, 8, 3, FireZoneShape.RECTANGLE);
            helper.assertTrue(RecruitsFireZone.hasZone(owned), "Registered RTS listener did not set an engineer's fire zone");
            helper.assertTrue(!RecruitsFireZone.hasZone(unselected) && !RecruitsFireZone.hasZone(foreign),
                    "Map order changed an unselected or foreign engineer");
            for (int sample = 0; sample < 32; sample++) {
                var target = RecruitsFireZone.resolveTarget(owned, 0, 0, sample);
                helper.assertTrue(target != null && Math.abs(target.x - .5 - center.getX()) <= 8
                                && Math.abs(target.z - .5 - center.getZ()) <= 3,
                        "RTS rectangle dimensions were lost when generating a shot target: " + target);
            }
        } finally { owned.discard(); unselected.discard(); foreign.discard(); guns.forEach(AbstractSiegeEntity::discard); }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void clearSelectedZone(GameTestHelper helper) {
        var commander = commander(helper);
        var selected = engineer(helper, commander, 2);
        var retained = engineer(helper, commander, 3);
        var guns = List.of(artillery(helper, selected), artillery(helper, retained));
        try {
            RecruitsRTSCommandApi.areaFireOrdered(commander, List.of(selected.getUUID(), retained.getUUID()),
                    helper.absolutePos(new BlockPos(8, 1, 8)), 5, 5, FireZoneShape.CIRCLE);
            helper.assertTrue(RecruitsFireZone.hasZone(selected) && RecruitsFireZone.hasZone(retained), "RTS setup did not create both zones");
            RecruitsRTSCommandApi.areaFireCleared(commander, List.of(selected.getUUID()));
            helper.assertTrue(!RecruitsFireZone.hasZone(selected) && RecruitsFireZone.hasZone(retained),
                    "RTS clear ignored the selected member list");
        } finally { selected.discard(); retained.discard(); guns.forEach(AbstractSiegeEntity::discard); }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void mapCommandOwnership(GameTestHelper helper) {
        var commander = commander(helper);
        var mantlet = SiegeworksEntities.MANTLET_ENTITY.get().create(helper.getLevel());
        mantlet.setPos(commander.position());
        mantlet.claimOwnership(commander.getUUID());
        helper.getLevel().addFreshEntity(mantlet);
        var driver = engineer(helper, commander, 2);
        man(driver, mantlet);
        try {
            var object = RecruitsRTSCommandApi.collectObjects(commander).stream()
                    .filter(snapshot -> snapshot.id().equals(mantlet.getUUID())).findFirst().orElseThrow();
            var actions = RecruitsRTSCommandApi.withActions(commander, object, List.of()).actions();
            helper.assertTrue(actions.stream().anyMatch(action -> action.id().equals("siegeworks:flap_open")),
                    "RTS map object did not expose the mantlet action");
            RecruitsRTSCommandApi.performObjectAction(commander, mantlet.getUUID(), List.of(), "siegeworks:flap_open");
            helper.assertTrue(RecruitsCompat.flapOpen(mantlet), "RTS action did not open the mantlet");
            var foreign = SiegeGameTestPlayers.create(helper.getLevel());
            foreign.setPos(commander.position());
            RecruitsRTSCommandApi.performObjectAction(foreign, mantlet.getUUID(), List.of(), "siegeworks:flap_close");
            helper.assertTrue(RecruitsCompat.flapOpen(mantlet), "Foreign RTS order operated an owned machine");
        } finally { driver.discard(); mantlet.discard(); }
        helper.succeed();
    }

    private static CommandUnitSnapshot onMap(ServerPlayer commander, SiegeEngineerEntity unit) {
        return MapCommandOrderService.INSTANCE.buildSnapshots(commander).stream()
                .flatMap(squad -> squad.units().stream())
                .filter(member -> member.unitId().equals(unit.getUUID()))
                .findFirst().orElseThrow();
    }

    private static ServerPlayer commander(GameTestHelper helper) {
        var player = SiegeGameTestPlayers.create(helper.getLevel());
        player.setPos(helper.absoluteVec(new net.minecraft.world.phys.Vec3(4, 1, 4)));
        return player;
    }

    private static AbstractSiegeEntity artillery(GameTestHelper helper, SiegeEngineerEntity unit) {
        var gun = SiegeworksEntities.TOWER_CROSSBOW_ENTITY.get().create(helper.getLevel());
        gun.setPos(unit.position());
        gun.claimOwnership(unit.getOwnerUUID());
        helper.getLevel().addFreshEntity(gun);
        man(unit, gun);
        return gun;
    }

    private static void man(SiegeEngineerEntity unit, AbstractSiegeEntity machine) {
        unit.startRiding(machine, true);
        machine.setOperator(unit);
        unit.siegeController = new SiegeworksRecruitController(unit, machine);
    }

    private static SiegeEngineerEntity engineer(GameTestHelper helper, ServerPlayer owner, int x) {
        var unit = ModEntityTypes.SIEGE_ENGINEER.get().create(helper.getLevel());
        unit.setPos(helper.absoluteVec(new net.minecraft.world.phys.Vec3(x, 1, 4)));
        unit.setNoAi(true);
        unit.setOwnerUUID(Optional.of(owner.getUUID()));
        unit.setIsOwned(true);
        unit.setListen(true);
        unit.setGroupUUID(UUID.randomUUID());
        helper.getLevel().addFreshEntity(unit);
        return unit;
    }
}
