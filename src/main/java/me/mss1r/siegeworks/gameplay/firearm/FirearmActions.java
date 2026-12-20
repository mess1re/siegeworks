package me.mss1r.siegeworks.gameplay.firearm;

import me.mss1r.siegeworks.item.PowderFlaskItem;
import dev.architectury.event.EventResult;
import dev.architectury.event.events.common.EntityEvent;
import dev.architectury.event.events.common.PlayerEvent;
import dev.architectury.event.events.common.TickEvent;
import me.mss1r.siegeworks.data.profile.SiegeProfileCatalogs;
import me.mss1r.siegeworks.entity.projectile.FirearmProjectile;
import me.mss1r.siegeworks.item.FirearmItem;
import me.mss1r.siegeworks.item.RoundShotItem;
import me.mss1r.siegeworks.platform.MinecraftVersionCompat;
import me.mss1r.siegeworks.registry.SiegeworksEntities;
import me.mss1r.siegeworks.registry.SiegeworksItems;
import me.mss1r.siegeworks.registry.SiegeworksSounds;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import java.util.Map;
import java.util.WeakHashMap;
import static me.mss1r.siegeworks.gameplay.firearm.FirearmLoad.Operation.*;

/** One server-owned operation per wielder. The material is checked again at the point of consumption. */
public final class FirearmActions {
    public static final int HAND_CANNON_IGNITION_TICK = 12;
    public static final int HAND_CANNON_FUSE_TICKS = 20;
    public static final int HAND_CANNON_SHOT_TICK = HAND_CANNON_IGNITION_TICK + HAND_CANNON_FUSE_TICKS;

    private static final Map<LivingEntity, Session> SESSIONS = new WeakHashMap<>();
    private static final class Session {
        final ItemStack weapon, material;
        final FirearmLoad.Operation operation;
        final long start;
        final InventorySwap swap;
        boolean committed, ignited;
        int soundTick = -1;

        boolean crossed(int tick, int age) {
            return soundTick < tick && age >= tick;
        }

        Session(ItemStack weapon, ItemStack material, FirearmLoad.Operation operation, long start, InventorySwap swap) {
            this.weapon = weapon; this.material = material.copy(); this.operation = operation; this.start = start;
            this.swap = swap;
        }

        boolean validMaterial(LivingEntity user, FirearmItem item) {
            if (swap != null && (!(user instanceof Player player) || !swap.intact(player))) return false;
            if (operation.usesFreeHand() || operation == RAM_STORED || operation == FIRE && item.wheellock()) return true;
            var held = user.getOffhandItem();
            if (material.isEmpty()) return held.isEmpty();
            return held.getCount() >= material.getCount() && MinecraftVersionCompat.isSameItemAndData(held, material);
        }
    }

    private record Selection(FirearmLoad.Operation operation, int inventorySlot) {}

    private record InventorySwap(int slot, ItemStack borrowed, ItemStack displaced) {
        static InventorySwap take(Player player, int slot) {
            if (slot < 0) return null;
            Inventory inventory = player.getInventory();
            var swap = new InventorySwap(slot, inventory.getItem(slot), player.getOffhandItem());
            inventory.setItem(slot, swap.displaced);
            player.setItemInHand(InteractionHand.OFF_HAND, swap.borrowed);
            inventory.setChanged();
            return swap;
        }

        boolean intact(Player player) {
            return sameStack(player.getInventory().getItem(slot), displaced)
                    && sameStack(player.getOffhandItem(), borrowed);
        }

        void restore(Player player) {
            if (!intact(player)) return;
            player.getInventory().setItem(slot, player.getOffhandItem());
            player.setItemInHand(InteractionHand.OFF_HAND, displaced);
            player.getInventory().setChanged();
        }

        private static boolean sameStack(ItemStack current, ItemStack expected) {
            return current == expected || current.isEmpty() && expected.isEmpty();
        }
    }

    private FirearmActions() {}

    public static void register() {
        TickEvent.PLAYER_POST.register(player -> {
            if (player.level().isClientSide) return;
            var session = SESSIONS.get(player);
            if (session != null && (!player.isUsingItem() || player.getUseItem() != session.weapon
                    || player.getMainHandItem() != session.weapon)) cancelActive(player);
        });
        PlayerEvent.PLAYER_QUIT.register(FirearmActions::cancelActive);
        EntityEvent.LIVING_DEATH.register((entity, source) -> {
            if (!entity.level().isClientSide) cancelActive(entity);
            return EventResult.pass();
        });
    }

    public static void cancelActive(LivingEntity player) {
        var session = SESSIONS.get(player);
        if (session != null) cancel(player, session.weapon);
    }

    public static int caliber(FirearmItem item) {
        return (int) Math.round(SiegeProfileCatalogs.PROJECTILES.get(item.profile()).diameter().orElse(0.0) * 1000);
    }

    public static boolean begin(Player player, ItemStack stack, FirearmItem item) {
        if (player.isSpectator() || player.isUsingItem() || me.mss1r.siegeworks.gameplay.ladder.LadderCarry.isCarrying(player)) return false;
        cancelActive(player);
        var load = FirearmStack.load(stack);
        var selection = select(player, load, item);
        if (selection == null && load.charge() != FirearmLoad.Charge.READY) {
            player.displayClientMessage(nextActionHint(player, item), true);
            return false;
        }
        start(player, stack, selection == null ? null : selection.operation(),
                selection == null ? null : InventorySwap.take(player, selection.inventorySlot()));
        return true;
    }

    public static Component nextActionHint(Player player, FirearmItem item) {
        var load = FirearmStack.load(player.getMainHandItem());
        if (load.charge() == FirearmLoad.Charge.READY) {
            var requirement = fireRequirement(player, item);
            if (requirement != FirearmLoad.FireRequirement.NONE) {
                return Component.translatable("firearm.siegeworks.require." + requirement.name().toLowerCase(java.util.Locale.ROOT));
            }
        }
        if (load.charge() == FirearmLoad.Charge.POWDER) {
            return Component.translatable("firearm.siegeworks.ball_caliber", caliber(item));
        }
        if (load.lockAction(item.wheellock()) == PREPARE && select(player, load, item) == null) {
            return Component.translatable("firearm.siegeworks.charge.empty");
        }
        return Component.translatable(load.chargeKey(item.wheellock()));
    }

    public static boolean canBegin(Player player, ItemStack stack, FirearmItem item) {
        var load = FirearmStack.load(stack);
        return !player.isSpectator() && !me.mss1r.siegeworks.gameplay.ladder.LadderCarry.isCarrying(player)
                && (load.charge() == FirearmLoad.Charge.READY || select(player, load, item) != null);
    }

    private static Selection select(Player player, FirearmLoad load, FirearmItem item) {
        ItemStack offhand = player.getOffhandItem();
        if (item.wheellock()) {
            boolean stored = FirearmStack.hasRod(player.getMainHandItem());
            if (player.isShiftKeyDown()) {
                if (stored && offhand.isEmpty()) return new Selection(TAKE_RAMROD, -1);
                if (!stored && offhand.is(SiegeworksItems.FIREARM_RAMROD.get())) return new Selection(STOW_RAMROD, -1);
            }
            if (stored && load.accepts(RAM_STORED, true)) return new Selection(RAM_STORED, -1);
        }
        var lock = load.lockAction(item.wheellock());
        Inventory inventory = player.getInventory();
        if (lock == PREPARE || load.accepts(POWDER, item.wheellock())) {
            int slot = -1;
            if (!PowderFlaskItem.available(offhand)) {
                slot = 0;
                while (slot < Inventory.INVENTORY_SIZE && !PowderFlaskItem.available(inventory.getItem(slot))) slot++;
                if (slot == Inventory.INVENTORY_SIZE) return null;
            }
            // The hand stays free until the lock is clear.
            return lock == PREPARE ? new Selection(PREPARE, -1) : new Selection(POWDER, slot);
        }
        if (lock != null) return new Selection(lock, -1);
        var manual = operation(load, item, offhand);
        if (manual != null) return new Selection(manual, -1);
        for (int slot = 0; slot < Inventory.getSelectionSize(); slot++) {
            if (slot == inventory.selected) continue;
            var candidate = operation(load, item, inventory.getItem(slot));
            if (candidate != null) return new Selection(candidate, slot);
        }
        return null;
    }

    public static FirearmLoad.Operation operation(FirearmLoad load, FirearmItem item, ItemStack material) {
        if (material.isEmpty()) return null;
        boolean wheellock = item.wheellock();
        if (load.accepts(RAM, wheellock) && material.is(SiegeworksItems.FIREARM_RAMROD.get())) return RAM;
        if (load.accepts(POWDER, wheellock) && PowderFlaskItem.available(material)) return POWDER;
        if (load.accepts(BALL, wheellock) && matchesBall(material, item)) return BALL;
        if (load.accepts(WIND, wheellock) && material.is(SiegeworksItems.WHEELLOCK_SPANNER.get())) return WIND;
        return null;
    }

    private static boolean matchesBall(ItemStack material, FirearmItem item) {
        return material.is(SiegeworksItems.CANNON_BALL.get()) && RoundShotItem.caliber(material) == caliber(item);
    }

    private static int hotbarIgniter(Player player) {
        Inventory inventory = player.getInventory();
        for (int slot = 0; slot < Inventory.getSelectionSize(); slot++) {
            if (slot != inventory.selected && inventory.getItem(slot).is(Items.FLINT_AND_STEEL)) return slot;
        }
        return -1;
    }

    public static FirearmLoad.FireRequirement fireRequirement(LivingEntity player, FirearmItem item) {
        boolean igniter = item.wheellock() || player.getOffhandItem().is(Items.FLINT_AND_STEEL)
                || player instanceof Player human && hotbarIgniter(human) >= 0;
        return FirearmStack.load(player.getMainHandItem()).fireRequirement(item.wheellock(), igniter);
    }

    private static void start(LivingEntity player, ItemStack stack, FirearmLoad.Operation operation, InventorySwap swap) {
        long time = player.level().getGameTime();
        SESSIONS.put(player, new Session(stack, player.getOffhandItem(), operation, time, swap));
        MinecraftVersionCompat.editCustomData(stack, tag -> {
            tag.putString("FirearmAction", operation == null ? "AIM" : operation.name());
            tag.putLong("FirearmActionStart", time);
        });
    }

    /** Begins an AI-controlled loading operation, or aiming when operation is null. */
    public static boolean beginOperation(LivingEntity user, FirearmLoad.Operation operation) {
        if (user.level().isClientSide || user.isUsingItem()
                || !(user.getMainHandItem().getItem() instanceof FirearmItem item)) return false;
        ItemStack stack = user.getMainHandItem();
        var load = FirearmStack.load(stack);
        if (operation != null && operation.usesFreeHand()) {
            if (!load.accepts(operation, item.wheellock())) return false;
        } else if (operation == RAM_STORED) {
            if (!load.accepts(operation, item.wheellock()) || !FirearmStack.hasRod(stack)) return false;
        } else if (operation == null ? load.charge() != FirearmLoad.Charge.READY
                : operation == FIRE || operation(load, item, user.getOffhandItem()) != operation) return false;
        cancelActive(user);
        start(user, stack, operation, null);
        user.startUsingItem(InteractionHand.MAIN_HAND);
        return true;
    }

    public static void requestFire(LivingEntity player) {
        var session = SESSIONS.get(player);
        if (session == null || session.operation != null || !player.isUsingItem()
                || player.getUseItem() != session.weapon || player.getMainHandItem() != session.weapon
                || !(session.weapon.getItem() instanceof FirearmItem item)) return;
        if (fireRequirement(player, item) != FirearmLoad.FireRequirement.NONE) {
            if (player instanceof Player human) human.displayClientMessage(nextActionHint(human, item), true);
            return;
        }
        int slot = item.wheellock() || player.getOffhandItem().is(Items.FLINT_AND_STEEL) ? -1
                : player instanceof Player human ? hotbarIgniter(human) : -1;
        start(player, session.weapon, FIRE, player instanceof Player human ? InventorySwap.take(human, slot) : null);
        if (item.wheellock()) tick(player, session.weapon, item);
    }

    public static int duration(FirearmLoad.Operation operation, boolean wheellock) {
        return switch (operation) {
            case PREPARE -> 24;
            case POWDER -> 62;
            case BALL -> wheellock ? 31 : 54;
            case RAM -> wheellock ? 139 : 150;
            case RAM_STORED -> 139;
            case STOW_RAMROD -> 44;
            case TAKE_RAMROD -> 42;
            case WIND -> 48;
            case PRIME -> wheellock ? 44 : 36;
            case SET_LOCK -> 15;
            case FIRE -> commitTick(operation, wheellock) + 32;
        };
    }

    public static int commitTick(FirearmLoad.Operation operation, boolean wheellock) {
        return switch (operation) {
            case FIRE -> wheellock ? 0 : HAND_CANNON_SHOT_TICK;
            // Commit at the pour, the ball's insertion and the end of the ramrod push.
            case POWDER -> 35;
            case BALL -> wheellock ? 18 : 30;
            case RAM, RAM_STORED -> wheellock ? 75 : 90;
            default -> duration(operation, wheellock);
        };
    }

    public static void tick(LivingEntity player, ItemStack stack, FirearmItem item) {
        var session = SESSIONS.get(player);
        if (session == null || session.weapon != stack || player.getMainHandItem() != stack) {
            player.stopUsingItem(); return;
        }
        if (session.operation == null) return;
        int age = (int) (player.level().getGameTime() - session.start);
        if (age % 4 == 0 && player instanceof Player human) {
            String gesture = session.operation.name().toLowerCase(java.util.Locale.ROOT);
            human.displayClientMessage(net.minecraft.network.chat.Component.translatable(
                    "firearm.siegeworks.action_progress",
                    net.minecraft.network.chat.Component.translatable("firearm.siegeworks.action."
                            + gesture),
                    me.mss1r.axiomata.loading.LoadingProgress.bar(age, duration(session.operation, item.wheellock()))), true);
        }
        if (!item.wheellock() && session.operation == FIRE && age >= HAND_CANNON_IGNITION_TICK && !session.ignited) {
            if (!player.getOffhandItem().is(Items.FLINT_AND_STEEL)) {
                player.stopUsingItem(); cancel(player, stack); return;
            }
            player.level().playSound(null, player.blockPosition(), SoundEvents.FLINTANDSTEEL_USE,
                    SoundSource.PLAYERS, .7F, 1);
            session.ignited = true;
        }
        if (!session.committed) {
            if (!session.validMaterial(player, item)) {
                player.stopUsingItem();
                cancel(player, stack);
                return;
            }
            if (age >= commitTick(session.operation, item.wheellock())) {
                if (!commit(player, item, session) || stack.isEmpty()) {
                    player.stopUsingItem();
                    cancel(player, stack);
                    return;
                }
                session.committed = true;
            }
        }
        playLoadingSounds(player, session, age, item.wheellock());
        if (age >= duration(session.operation, item.wheellock())) {
            boolean loading = switch (session.operation) {
                case PREPARE, POWDER, BALL, RAM, RAM_STORED, WIND, PRIME -> true;
                default -> false;
            };
            cancel(player, stack);
            if (loading && player instanceof Player human && !human.isShiftKeyDown()) {
                // Keep use held across stages. Release still cancels the current stage.
                var next = select(human, FirearmStack.load(stack), item);
                if (next != null) {
                    start(human, stack, next.operation(), InventorySwap.take(human, next.inventorySlot()));
                    return;
                }
            }
            player.stopUsingItem();
        }
    }

    private static boolean commit(LivingEntity user, FirearmItem item, Session session) {
        var stack = session.weapon;
        var load = FirearmStack.load(stack);
        var held = user.getOffhandItem();
        boolean creative = user instanceof Player player && player.getAbilities().instabuild;
        if (!load.accepts(session.operation, item.wheellock())) return false;

        switch (session.operation) {
            case STOW_RAMROD -> {
                if (FirearmStack.hasRod(stack) || held.getCount() != 1 || !held.is(SiegeworksItems.FIREARM_RAMROD.get())) return false;
                FirearmStack.setRod(stack, user, held);
                user.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
                return true;
            }
            case TAKE_RAMROD, RAM_STORED -> {
                var rod = FirearmStack.rod(stack, user);
                if (!rod.is(SiegeworksItems.FIREARM_RAMROD.get())) return false;
                if (session.operation == TAKE_RAMROD) {
                    if (!held.isEmpty()) return false;
                    FirearmStack.setRod(stack, user, ItemStack.EMPTY);
                    user.setItemInHand(InteractionHand.OFF_HAND, rod);
                    return true;
                }
                if (!creative) {
                    MinecraftVersionCompat.damageHeldItem(rod, 1, user, InteractionHand.OFF_HAND);
                    FirearmStack.setRod(stack, user, rod);
                }
            }
            case POWDER -> {
                if (!PowderFlaskItem.spend(held, creative)) return false;
            }
            case BALL -> {
                if (!matchesBall(held, item)) return false;
                if (!creative) held.shrink(1);
            }
            case RAM, WIND -> {
                if (!creative) MinecraftVersionCompat.damageHeldItem(held, 1, user, InteractionHand.OFF_HAND);
            }
            case FIRE -> {
                if (!shoot(user, item)) return false;
                if (!creative) {
                    if (!item.wheellock()) MinecraftVersionCompat.damageHeldItem(held, 1, user, InteractionHand.OFF_HAND);
                    // The last use can erase the stack and its custom data.
                    var rod = FirearmStack.rod(stack, user);
                    MinecraftVersionCompat.damageHeldItem(stack, 1, user, InteractionHand.MAIN_HAND);
                    if (stack.isEmpty()) {
                        if (!rod.isEmpty() && (!(user instanceof Player owner) || !owner.addItem(rod))) user.spawnAtLocation(rod);
                        return true;
                    }
                }
            }
        }
        FirearmStack.save(stack, load.complete(session.operation, item.wheellock()));
        return true;
    }

    private static void playLoadingSounds(LivingEntity player, Session session, int age, boolean wheellock) {
        if (player.level().isClientSide) return;
        switch (session.operation) {
            case FIRE -> {
                if (wheellock && session.crossed(1, age))
                    play(player, SiegeworksSounds.ARQUEBUS_SPIN.get(), .65F, 1.12F);
            }
            case WIND -> {
                if (session.crossed(20, age))
                    play(player, SiegeworksSounds.ARQUEBUS_WHEEL.get(), .76F, 1F);
                if (session.crossed(38, age))
                    play(player, SiegeworksSounds.ARQUEBUS_CLICK.get(), .65F, 1.28F);
            }
            case PREPARE -> {
                if (session.crossed(7, age))
                    play(player, SiegeworksSounds.LOCK_LIFT.get(), .64F, 1F);
                if (session.crossed(13, age))
                    play(player, SiegeworksSounds.PAN_CLOSE.get(), .56F, 1.05F);
            }
            case SET_LOCK -> {
                if (session.crossed(5, age))
                    play(player, SiegeworksSounds.LOCK_LOWER.get(), .64F, 1.06F);
            }
            case PRIME -> {
                if (wheellock && session.crossed(5, age))
                    play(player, SiegeworksSounds.PAN_SLIDE.get(), .48F, 1.1F);
                if (session.crossed(wheellock ? 20 : 17, age))
                    play(player, SiegeworksSounds.FIREARM_PRIME.get(), .31F, 1F);
                if (session.crossed(wheellock ? 27 : 25, age))
                    play(player, SiegeworksSounds.FIREARM_PRIME.get(), .26F, 1.12F);
                if (wheellock && session.crossed(37, age))
                    play(player, SiegeworksSounds.PAN_CLOSE.get(), .56F, 1.05F);
            }
            case POWDER -> {
                if (!PowderFlaskItem.isOpen(session.material)) {
                    if (session.crossed(5, age))
                        play(player, SiegeworksSounds.FLASK_OPEN.get(), .5F, .91F);
                    // The cap seats at 58. The sample has about three ticks of lead-in.
                    if (session.crossed(54, age))
                        play(player, SiegeworksSounds.FLASK_CLOSE.get(), .5F, .9F);
                }
                if (session.crossed(21, age))
                    play(player, SiegeworksSounds.FIREARM_POWDER.get(), .25F, 1F);
            }
            case BALL -> {
                if (session.crossed(commitTick(BALL, wheellock), age))
                    play(player, SiegeworksSounds.FIREARM_BALL.get(), .48F, wheellock ? 1.15F : .93F);
            }
            case STOW_RAMROD, TAKE_RAMROD -> {
                boolean stow = session.operation == STOW_RAMROD;
                if (session.crossed(stow ? 16 : 12, age))
                    play(player, (stow ? SiegeworksSounds.RAMROD_STOW : SiegeworksSounds.RAMROD_DRAW).get(), .42F, stow ? .92F : .97F);
                if (stow && session.crossed(31, age))
                    play(player, SiegeworksSounds.RAMROD_TAP.get(), .3F, 1.15F);
            }
            case RAM, RAM_STORED -> {
                int duration = duration(session.operation, wheellock);
                var motion = FirearmRamming.RAM;
                boolean stored = session.operation == RAM_STORED;
                if (stored && session.crossed(7, age))
                    play(player, SiegeworksSounds.RAMROD_DRAW.get(), .4F, 1.06F);
                for (int stroke = 0; stroke < motion.strokeCount(); stroke++) {
                    if (motion.isTamping(stroke)) {
                        if (session.crossed(motion.contactTick(stroke, duration), age))
                            play(player, SiegeworksSounds.RAMROD_TAP.get(), .56F, stroke % 2 == 0 ? 1F : .92F);
                    } else if (session.crossed(motion.strokeTick(stroke, duration), age)) {
                        play(player, SiegeworksSounds.RAMROD_SLIDE.get(), .36F, 1F + .06F * stroke);
                    }
                }
                for (int pull = 0; pull < motion.pullCount(); pull++) {
                    if (session.crossed(motion.pullTick(pull, duration), age))
                        play(player, SiegeworksSounds.RAMROD_SLIDE.get(), .38F - .025F * pull,
                                pull == motion.pullCount() - 1 ? .7F : .9F + .05F * pull);
                }
                // The rod flips over first. Only the last six ticks slide it into the stock.
                if (stored && session.crossed(127, age))
                    play(player, SiegeworksSounds.RAMROD_STOW.get(), .4F, 1.94F);
                if (stored && session.crossed(134, age))
                    play(player, SiegeworksSounds.RAMROD_TAP.get(), .3F, 1.15F);
            }
        }
        session.soundTick = age;
    }

    private static void play(LivingEntity player, SoundEvent sound, float volume, float pitch) {
        player.level().playSound(null, player.getX(), player.getY() + 1, player.getZ(), sound, SoundSource.PLAYERS, volume, pitch);
    }

    public static void cancel(LivingEntity player, ItemStack stack) {
        var session = SESSIONS.get(player);
        if (session != null && session.weapon == stack) {
            SESSIONS.remove(player);
            if (session.swap != null && player instanceof Player human) session.swap.restore(human);
            if (session.operation != null && player instanceof Player human) human.displayClientMessage(net.minecraft.network.chat.Component.empty(), true);
        }
        if (MinecraftVersionCompat.customData(stack).contains("FirearmAction")) {
            MinecraftVersionCompat.editCustomData(stack, tag -> {
                tag.remove("FirearmAction"); tag.remove("FirearmActionStart");
            });
        }
    }

    private static boolean shoot(LivingEntity player, FirearmItem item) {
        if (!(player.level() instanceof ServerLevel level)) return false;
        var physics = SiegeProfileCatalogs.PROJECTILES.get(item.profile());
        double speed = physics.directHit().referenceSpeed().orElse(0.0);
        if (!(speed > 0) || physics.directHit().damage().isEmpty()) return false;
        Vec3 eye = player.getEyePosition(), direction = player.getLookAngle();
        // Clip the short muzzle offset too: the projectile must not start beyond a wall.
        Vec3 muzzle = eye.add(direction.scale(0.4));
        var hit = level.clip(new ClipContext(eye, muzzle, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        if (hit.getType() != HitResult.Type.MISS) muzzle = eye;
        FirearmProjectile shot = new FirearmProjectile(SiegeworksEntities.FIREARM_BALL.get(), level);
        shot.setPhysicsProfile(item.profile()); shot.setOwner(player);
        shot.reachBlocksAs(player instanceof Player ? player.getUUID()
                : me.mss1r.siegeworks.api.SiegePlayerAttributionRegistry.playerOwnerOf(player));
        shot.setFiredFromArquebus(item.wheellock());
        shot.setBaseDamage(physics.directHit().damage().get()); shot.setReferenceSpeed(speed);
        shot.setPos(muzzle.x, muzzle.y, muzzle.z);
        shot.shoot(direction.x, direction.y, direction.z, (float) (speed / 20), item.wheellock() ? 0.6F : 1.5F);
        if (!level.addFreshEntity(shot)) return false;
        MinecraftVersionCompat.editCustomData(player.getMainHandItem(),
                tag -> tag.putLong("FirearmShotAt", level.getGameTime()));
        level.playSound(null, muzzle.x, muzzle.y, muzzle.z,
                SiegeworksSounds.FIREARM_FIRE.get(),
                SoundSource.PLAYERS, 3, item.wheellock() ? 1.02F : .90F);
        return true;
    }
}
