package me.mss1r.siegeworks.gametest;

import me.mss1r.siegeworks.entity.base.AbstractSiegeEntity;
import me.mss1r.siegeworks.gameplay.towing.*;
import me.mss1r.siegeworks.registry.SiegeworksEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.animal.horse.Horse;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
//? if forge {
/*import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
*///?} else {
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
//?}

@GameTestHolder("siegeworks_articulated")
@PrefixGameTestTemplate(false)
public final class ArticulatedTowGameTests {
    private record Team(AbstractSiegeEntity cart, Horse horse) {}

    private static Team team(GameTestHelper helper, boolean onager) {
        for (var pos : BlockPos.betweenClosed(new BlockPos(1, 1, 1), new BlockPos(38, 6, 37)))
            helper.setBlock(pos, pos.getY() == 1 ? Blocks.STONE : Blocks.AIR);
        AbstractSiegeEntity cart = onager ? SiegeworksEntities.ONAGER_ENTITY.get().create(helper.getLevel())
                : SiegeworksEntities.CULVERIN_ENTITY.get().create(helper.getLevel());
        cart.setPos(helper.absoluteVec(new Vec3(20.5, 2, 8.5))); cart.applyYaw(0);
        helper.getLevel().addFreshEntity(cart);
        Horse horse = EntityType.HORSE.create(helper.getLevel());
        horse.setPos(cart.position()); horse.setTamed(true);
        helper.getLevel().addFreshEntity(horse);
        helper.assertTrue(cart.towingController().attachMount(horse), "The new hitch must accept its horse");
        return new Team(cart, horse);
    }
    private static void step(Team team, float heading, double distance) {
        heading = ArticulatedTowPhysics.steer(team.cart, team.horse, heading);
        team.horse.setYRot(heading); team.horse.setYBodyRot(heading);
        Vec3 motion = ArticulatedTowPhysics.forward(heading).scale(distance).add(0, -.08, 0);
        team.horse.move(MoverType.SELF, motion);
        ArticulatedTowPhysics.follow(team.cart, team.horse);
    }
    @GameTest(template = "empty")
    public static void shaftsKeepTheirLengthsAndSpacingWhenTheHarnessTurns(GameTestHelper helper) {
        TowShaftFrame rest = new TowShaftFrame(new Vec3(.5, .5625, 1.4375), new Vec3(-.5, .5625, 1.4375),
                new Vec3(.4375, 1.0625, 4.625), new Vec3(-.4375, 1.0625, 4.625));
        Vec3[] before = {rest.leftBase(), rest.rightBase(), rest.leftTip(), rest.rightTip()};
        for (int yaw = -30; yaw <= 30; yaw += 5) {
            for (int rise = -1; rise <= 1; rise++) {
                TowShaftFrame frame = rest.pitched(Math.toRadians(yaw));
                helper.assertTrue(frame.leftBase().equals(rest.leftBase()) && frame.rightBase().equals(rest.rightBase()),
                        "The shaft roots moved away from the carriage");
                Vec3[] after = {frame.leftBase(), frame.rightBase(), frame.leftTip(), frame.rightTip()};
                for (int a = 0; a < 4; a++) for (int b = a + 1; b < 4; b++)
                    helper.assertTrue(Math.abs(before[a].distanceTo(before[b]) - after[a].distanceTo(after[b])) < 1E-6,
                            "Turning or climbing stretched or crossed the shaft frame");
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void lookingAcrossTheRearSeamDoesNotReverseTheSteeringLock(GameTestHelper helper) {
        Team team = team(helper, true);
        team.horse.setYRot(team.cart.towingController().maximumJointAngle(team.horse));
        float before = ArticulatedTowPhysics.steer(team.cart, team.horse, 179);
        float after = ArticulatedTowPhysics.steer(team.cart, team.horse, 181);
        helper.assertTrue(Math.abs(before - after) < .001 && after > 0,
                "Crossing the rear camera seam reversed the shafts");
        float towardLeft = ArticulatedTowPhysics.steer(team.cart, team.horse, -90);
        helper.assertTrue(Math.abs(towardLeft - team.horse.getYRot()) <= team.cart.getSteeringSpeedDegrees(team.horse) + .001,
                "A sudden look turned the horse faster than the configured steering speed");
        helper.assertTrue(towardLeft >= -team.cart.towingController().maximumJointAngle(team.horse),
                "Steering exceeded the shaft articulation limit");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void mountingAndRehitchingDoNotInheritRemoteInterpolationVelocity(GameTestHelper helper) {
        Team team = team(helper, false);
        var towing = team.cart.towingController();
        towing.acceptHorsePosition(team.horse.position().add(0, 0, 2));
        towing.beginHorseTick(team.horse);
        helper.assertTrue(towing.lastHorseTravel().lengthSqr() == 0 && towing.lastHorsePosition().equals(team.horse.position()),
                "A new controller inherited network interpolation as velocity");
        towing.acceptHorsePosition(team.horse.position().add(0, 0, 2));
        towing.detachMount();
        helper.assertTrue(towing.attachMount(team.horse) && towing.lastHorseTravel().lengthSqr() == 0,
                "Rehitching the same horse inherited the previous hitch velocity");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void changingDirectionCannotBypassTheLoadedAcceleration(GameTestHelper helper) {
        Team team = team(helper, false);
        for (int i = 0; i < 30; i++) step(team, 0, .12);
        Vec3 previous = team.cart.towingController().lastHorseTravel().multiply(1, 0, 1);
        Vec3 side = ArticulatedTowPhysics.limitAcceleration(team.cart, team.horse,
                new Vec3(previous.horizontalDistance(), -.08, 0));
        double maximum = Math.max(team.cart.getDriveAcceleration(team.horse), team.cart.getDriveDeceleration(team.horse));
        helper.assertTrue(side.multiply(1, 0, 1).distanceTo(previous) <= maximum + 1E-6,
                "Sideways input bypassed the hitch acceleration");
        helper.assertTrue(side.y == -.08, "The horizontal acceleration limiter changed gravity");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void turningInsideTheYokeDoesNotRotateTheParkedCarriage(GameTestHelper helper) {
        Team team = team(helper, true);
        Vec3 position = team.cart.position();
        float yaw = team.cart.getYRot();
        float limit = team.cart.towingController().maximumJointAngle(team.horse);
        for (int side : new int[]{-1, 1}) {
            team.horse.setYRot(yaw + side * limit);
            team.horse.setYBodyRot(team.horse.getYRot());
            ArticulatedTowPhysics.follow(team.cart, team.horse);
        }
        helper.assertTrue(team.cart.position().distanceTo(position) < 1E-4 && Math.abs(team.cart.getYRot() - yaw) < 1E-4,
                "Turning inside the yoke dragged the parked carriage");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aHorseIsIndependentAndTheTrailerDevelopsItsOwnHeading(GameTestHelper helper) {
        Team team = team(helper, true);
        helper.assertTrue(!team.horse.isPassenger() && team.cart.getPassengers().isEmpty(),
                "The hitch must not use the horse as a passenger");
        helper.assertTrue(SiegeTowingController.engineFor(team.horse) == team.cart,
                "The horse must resolve its own linked machine");
        for (int i = 0; i < 25; i++) step(team, Math.min(45, i * 2), .1);
        double angle = Math.abs(net.minecraft.util.Mth.wrapDegrees(team.horse.getYRot() - team.cart.getYRot()));
        helper.assertTrue(angle > 3 && angle < team.cart.towingController().maximumJointAngle(team.horse),
                "The horse and machine must have distinct, bounded headings: " + angle);
        double separation = team.horse.position().distanceTo(ArticulatedTowPhysics.shaftHingeWorld(team.cart));
        helper.assertTrue(Math.abs(separation - ArticulatedTowPhysics.drawbarLength(team.cart)) < .002,
                "Turning changed the axle-to-hitch distance: " + separation);
        helper.succeed();
    }
    @GameTest(template = "empty")
    public static void backwardTravelMovesTheTrailerBackwardWithoutTurningItAround(GameTestHelper helper) {
        Team team = team(helper, false);
        double startZ = team.cart.getZ();
        for (int i = 0; i < 25; i++) step(team, 0, -.08);
        helper.assertTrue(team.cart.getZ() < startZ - .2, "The machine must follow reverse movement");
        helper.assertTrue(Math.abs(team.cart.getYRot()) < .1, "Reversing turned the machine through 180 degrees");
        helper.succeed();
    }
    @GameTest(template = "empty")
    public static void aMachineObstacleRestrictsItsHorseEvenWhenTheHorseHasClearance(GameTestHelper helper) {
        Team team = team(helper, false);
        for (var pos : BlockPos.betweenClosed(new BlockPos(21, 2, 12), new BlockPos(21, 5, 14)))
            helper.setBlock(pos, Blocks.NETHER_BRICK_FENCE);
        double startZ = team.horse.getZ();
        for (int i = 0; i < 160; i++) step(team, 0, .12);
        double stoppedZ = team.horse.getZ();
        for (int i = 0; i < 20; i++) step(team, 0, .12);
        helper.assertTrue(stoppedZ > startZ + .1 && Math.abs(team.horse.getZ() - stoppedZ) < .02,
                "The blocked machine let its horse keep walking: " + (team.horse.getZ() - stoppedZ));
        helper.assertTrue(!helper.getLevel().getBlockCollisions(team.horse,
                team.horse.getBoundingBox().deflate(.001)).iterator().hasNext(), "The constraint pushed the horse into a block");
        helper.succeed();
    }
    @GameTest(template = "empty")
    public static void horseAndMachineClimbAOneBlockStepInSequence(GameTestHelper helper) {
        Team team = team(helper, false);
        for (var pos : BlockPos.betweenClosed(new BlockPos(1, 2, 20), new BlockPos(38, 2, 37)))
            helper.setBlock(pos, Blocks.STONE);
        double ground = team.cart.getY();
        boolean horseAhead = false;
        for (int i = 0; i < 200; i++) {
            step(team, 0, .12);
            if (team.horse.getY() > ground + .9 && team.cart.getY() < ground + .5) horseAhead = true;
        }
        helper.assertTrue(horseAhead && team.cart.getY() > ground + .9,
                "The horse and machine did not independently climb the step: horse=" + team.horse.position() + " cart=" + team.cart.position());
        helper.succeed();
    }
    @GameTest(template = "empty", timeoutTicks = 45)
    public static void bothSidesOfTheHitchRestoreAfterSeparateEntityLoads(GameTestHelper helper) {
        Team team = team(helper, false);
        CompoundTag cartTag = new CompoundTag(), horseTag = new CompoundTag();
        team.cart.save(cartTag); team.horse.save(horseTag);
        team.cart.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
        team.horse.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
        helper.runAfterDelay(3, () -> {
            var horse = (Horse)EntityType.loadEntityRecursive(horseTag, helper.getLevel(), e -> e);
            var cart = (AbstractSiegeEntity)EntityType.loadEntityRecursive(cartTag, helper.getLevel(), e -> e);
            helper.getLevel().addFreshEntity(horse);
            helper.getLevel().addFreshEntity(cart);
            cart.towingController().tick();
            helper.assertTrue(cart.getTowingMount() == horse && SiegeTowingController.engineFor(horse) == cart,
                    "The independent entities failed to restore their bidirectional link");
            helper.assertTrue(!horse.isPassenger(), "Loading restored the obsolete passenger relationship");
            cart.towingController().detachMount();
            helper.assertTrue(!((DraftTowAttachment)horse).siegeworks$hasTowAttachment() && !cart.isTowed(),
                    "Unhitching left a stale link on an entity");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 45)
    public static void legacyPassengerHitchesUpgradeWithoutTurningTheMachine(GameTestHelper helper) {
        Team initial = team(helper, true);
        initial.cart.towingController().detachMount();
        initial.horse.startRiding(initial.cart, true);
        initial.cart.positionRider(initial.horse);
        float yaw = initial.cart.collisionTransform().yawDegrees();
        CompoundTag saved = new CompoundTag();
        initial.cart.save(saved);
        initial.horse.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
        initial.cart.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
        helper.runAfterDelay(3, () -> {
            var cart = (AbstractSiegeEntity)EntityType.loadEntityRecursive(saved, helper.getLevel(), e -> e);
            helper.getLevel().addFreshEntityWithPassengers(cart);
            cart.towingController().tick();
            helper.assertTrue(cart.towingController().articulated() && !cart.getTowingMount().isPassenger(),
                    "The loaded passenger hitch was not upgraded");
            helper.assertTrue(Math.abs(net.minecraft.util.Mth.wrapDegrees(cart.collisionTransform().yawDegrees()-yaw)) < .001,
                    "Upgrading a saved hitch turned the model");
            helper.succeed();
        });
    }

    @GameTest(template = "empty")
    public static void theDrawbarBoundsVerticalSeparationAndRemovalReleasesBothSides(GameTestHelper helper) {
        Team team = team(helper, false);
        Vec3 accepted = ArticulatedTowPhysics.constrain(team.cart, team.horse, new Vec3(0, -20, 0));
        helper.assertTrue(Math.abs(accepted.y) < ArticulatedTowPhysics.drawbarLength(team.cart),
                "The hitch allowed a twenty-block vertical separation");
        team.horse.remove(Entity.RemovalReason.KILLED);
        helper.assertTrue(!team.cart.isTowed(), "Removing the animal left the machine bound");
        helper.succeed();
    }
}
