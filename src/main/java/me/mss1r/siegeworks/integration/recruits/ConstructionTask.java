package me.mss1r.siegeworks.integration.recruits;

import com.talhanation.recruits.entities.AbstractRecruitEntity;
import com.talhanation.recruits.entities.SiegeEngineerEntity;
import me.mss1r.axiomata.blueprint.api.BlueprintPermissions;
import me.mss1r.axiomata.blueprint.api.BlueprintStacks;
import me.mss1r.axiomata.blueprint.api.construction.ConstructionDeployer;
import me.mss1r.axiomata.blueprint.api.construction.ConstructionWork;
import me.mss1r.axiomata.blueprint.api.construction.UnderConstruction;
import me.mss1r.axiomata.blueprint.api.definition.BlueprintDefinition;
import me.mss1r.axiomata.blueprint.api.definition.BlueprintDefinitions;
import me.mss1r.siegeworks.Siegeworks;
import me.mss1r.siegeworks.entity.base.AbstractSiegeEntity;
import me.mss1r.siegeworks.platform.MinecraftVersionCompat;
import me.mss1r.siegeworks.platform.SiegePlatform;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;

final class ConstructionTask {
    private static final String SITE_TAG = "SiegeworksConstructionSite";
    private static final String SITE_POS_TAG = "SiegeworksConstructionSitePos";
    private static final String BLOCK_REASON_TAG = "SiegeworksConstructionBlockReason";
    private static final double APPROACH_SPEED = 1.05D;
    private static final double STAND_OFFSET = 1.75D;
    private static final double WORK_RANGE_SQR = 1.8D * 1.8D;

    private ConstructionTask() {
    }

    static boolean hasTask(SiegeEngineerEntity engineer) {
        return SiegePlatform.persistentData(engineer).hasUUID(SITE_TAG);
    }

    @Nullable
    static Component build(ServerPlayer player, List<AbstractRecruitEntity> recruits, BlockPos targetPos,
                           boolean dryRun) {
        if (!RecruitsCompat.isValidCommandTarget(player, targetPos)) {
            return Component.translatable("message.siegeworks.recruits.build_invalid_location");
        }

        ItemStack blueprint = player.getOffhandItem();
        String recipeId = BlueprintStacks.definitionId(blueprint);
        BlueprintDefinition recipe = recipeId == null ? null : BlueprintDefinitions.get(recipeId);
        if (recipe == null || !recipe.buildsInWorld()) {
            return Component.translatable("message.siegeworks.recruits.build_requires_blueprint");
        }
        ItemStack result = BlueprintStacks.createResult(recipe);
        if (result.isEmpty() || !Siegeworks.MOD_ID.equals(BuiltInRegistries.ITEM.getKey(result.getItem()).getNamespace())) {
            return Component.translatable("message.siegeworks.recruits.build_requires_blueprint");
        }
        if (!BlueprintPermissions.canUse(player, recipe, recipeId)
                || !player.serverLevel().mayInteract(player, targetPos)
                || !player.mayUseItemAt(targetPos, Direction.UP, blueprint)) {
            return Component.translatable("gui.axiomata.no_permission");
        }

        Vec3 center = Vec3.atCenterOf(targetPos);
        SiegeEngineerEntity engineer = RecruitWork.findEngineer(recruits, recruit -> true, center, null);
        if (engineer == null) {
            return Component.translatable("message.siegeworks.recruits.build_requires_engineer");
        }
        if (RecruitWork.hammerSlot(engineer) < 0) {
            return Component.translatable("message.siegeworks.recruits.build_requires_hammer");
        }
        if (dryRun) return null;

        Entity site = ConstructionDeployer.deploy(player.serverLevel(), recipeId, blueprint, result,
                targetPos, Direction.UP, center.add(0, 0.5D, 0), player.getYRot());
        if (site == null) {
            return Component.translatable("message.siegeworks.recruits.build_invalid_location");
        }
        if (!player.getAbilities().instabuild) blueprint.shrink(1);
        if (site instanceof AbstractSiegeEntity siege) siege.claimOwnership(player.getUUID());
        assign(engineer, site);
        player.displayClientMessage(
                Component.translatable("message.siegeworks.recruits.build_started", result.getHoverName()), false);
        return null;
    }

    private static void assign(SiegeEngineerEntity engineer, Entity site) {
        CompoundTag data = SiegePlatform.persistentData(engineer);
        data.putUUID(SITE_TAG, site.getUUID());
        data.putLong(SITE_POS_TAG, site.blockPosition().asLong());
        data.remove(BLOCK_REASON_TAG);
        RecruitWork.beginTask(engineer);
    }

    static boolean tick(SiegeEngineerEntity engineer) {
        CompoundTag data = SiegePlatform.persistentData(engineer);
        if (!data.hasUUID(SITE_TAG)) {
            return false;
        }
        if (!(engineer.level() instanceof ServerLevel serverLevel)) {
            return true;
        }

        BlockPos sitePos = BlockPos.of(data.getLong(SITE_POS_TAG));
        Entity assignedEntity = serverLevel.getEntity(data.getUUID(SITE_TAG));
        if (assignedEntity == null && !serverLevel.hasChunkAt(sitePos)) {
            RecruitsWalkOrders.walkTo(engineer, net.minecraft.world.phys.Vec3.atBottomCenterOf(sitePos), APPROACH_SPEED);
            return true;
        }
        if (!(assignedEntity instanceof UnderConstruction machine) || assignedEntity.isRemoved()
                || machine.isFullyBuilt()) {
            clear(engineer);
            return false;
        }

        if (engineer.isPassenger()) {
            engineer.stopRiding();
            engineer.dismount = 180;
        }
        engineer.shouldMount(false, null);
        engineer.setTarget(null);

        Vec3 workTarget = assignedEntity.position().add(0.0D, assignedEntity.getBbHeight() * 0.6D, 0.0D);
        Vec3 standPosition = getStandPosition(assignedEntity);
        engineer.getLookControl().setLookAt(workTarget.x, workTarget.y, workTarget.z, 30.0F, 30.0F);

        if (horizontalDistanceSqr(engineer.position(), standPosition) > WORK_RANGE_SQR
                || Math.abs(engineer.getY() - standPosition.y) > 1.5D) {
            RecruitsWalkOrders.walkTo(engineer, standPosition, APPROACH_SPEED);
            return true;
        }

        RecruitsWalkOrders.stop(engineer);
        if (!RecruitWork.equipHammer(engineer)) {
            reportBlocked(engineer, "hammer", Component.translatable(
                    "message.siegeworks.recruits.build_missing_hammer", engineer.getDisplayName()));
            return true;
        }

        Container materials = RecruitsSupplyInventory.resolve(engineer, assignedEntity.position());
        ConstructionWork.Result result = ConstructionWork.strike(machine, materials);
        if (result.status() == ConstructionWork.Status.MISSING_MATERIAL) {
            reportBlocked(engineer, "material:" + result.missing().key(), Component.translatable(
                    "message.siegeworks.recruits.build_missing_material",
                    engineer.getDisplayName(), result.missing().displayName()));
            return true;
        }
        if (!result.worked()) {
            return true;
        }
        data.remove(BLOCK_REASON_TAG);

        engineer.swing(InteractionHand.MAIN_HAND);
        ItemStack hammer = engineer.getMainHandItem();
        if (hammer.isDamageableItem()) {
            MinecraftVersionCompat.damageHeldItem(hammer, 1, engineer, InteractionHand.MAIN_HAND);
        }
        return true;
    }

    private static Vec3 getStandPosition(Entity machine) {
        float yaw = machine.getYRot() * ((float) Math.PI / 180.0F);
        double offsetX = -Math.sin(yaw) * -STAND_OFFSET;
        double offsetZ = Math.cos(yaw) * -STAND_OFFSET;
        return machine.position().add(offsetX, 0.0D, offsetZ);
    }

    private static void reportBlocked(SiegeEngineerEntity engineer, String reason, Component message) {
        CompoundTag data = SiegePlatform.persistentData(engineer);
        if (reason.equals(data.getString(BLOCK_REASON_TAG))) {
            return;
        }
        data.putString(BLOCK_REASON_TAG, reason);

        Player owner = engineer.getOwner();
        if (owner != null) {
            owner.displayClientMessage(message, false);
        }
    }

    private static double horizontalDistanceSqr(Vec3 first, Vec3 second) {
        double dx = first.x - second.x;
        double dz = first.z - second.z;
        return dx * dx + dz * dz;
    }

    private static void clear(SiegeEngineerEntity engineer) {
        CompoundTag data = SiegePlatform.persistentData(engineer);
        data.remove(SITE_TAG);
        data.remove(SITE_POS_TAG);
        data.remove(BLOCK_REASON_TAG);
        RecruitWork.endTask(engineer);
    }

    static boolean cancelTask(SiegeEngineerEntity engineer) {
        if (!hasTask(engineer)) {
            return false;
        }
        clear(engineer);
        return true;
    }
}
