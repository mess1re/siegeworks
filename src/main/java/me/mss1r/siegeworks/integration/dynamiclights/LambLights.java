package me.mss1r.siegeworks.integration.dynamiclights;

import dev.lambdaurora.lambdynlights.api.DynamicLightsContext;
import dev.lambdaurora.lambdynlights.api.DynamicLightsInitializer;
import dev.lambdaurora.lambdynlights.api.behavior.DynamicLightBehavior;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;

public final class LambLights implements DynamicLightsInitializer {
    @Override
    public void onInitializeDynamicLights(DynamicLightsContext context) {
        var manager = context.dynamicLightBehaviorManager();
        SiegeLights.setAdapter(point -> {
            var light = new Light(point);
            manager.add(light);
            return () -> manager.remove(light);
        });
    }

    // Lamb's legacy initializer has no access to the behavior manager.
    @SuppressWarnings("removal")
    @Override
    //? if <1.21 {
    /*public void onInitializeDynamicLights() {}
    *///?} else {
    public void onInitializeDynamicLights(dev.lambdaurora.lambdynlights.api.item.ItemLightSourceManager items) {}
    //?}

    private static final class Light implements DynamicLightBehavior {
        private final SiegeLights.Point point;
        private Vec3 previous;
        private int brightness;

        Light(SiegeLights.Point point) {
            this.point = point;
        }

        @Override
        public double lightAtPos(BlockPos pos, double falloffRatio) {
            return Math.max(0, point.brightness - falloffRatio * Math.sqrt(
                    point.at.distanceToSqr(pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5)));
        }

        @Override
        public BoundingBox getBoundingBox() {
            BlockPos pos = BlockPos.containing(point.at);
            int x = pos.getX(), y = pos.getY(), z = pos.getZ();
            return new BoundingBox(x, y, z, x + 1, y + 1, z + 1);
        }

        @Override
        public boolean hasChanged() {
            if (previous != null && brightness == point.brightness && previous.distanceToSqr(point.at) < .0625) return false;
            previous = point.at;
            brightness = point.brightness;
            return true;
        }

        @Override
        public boolean isRemoved() {
            return point.brightness == 0;
        }
    }
}
