package me.mss1r.siegeworks.client.projectile;

import net.minecraft.client.model.HierarchicalModel;
import net.minecraft.client.model.geom.ModelPart;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class StuckBoltLayerTest {
    @Test
    void skipsHierarchicalModelsWithoutARoot() {
        var model = mock(HierarchicalModel.class);
        when(model.root()).thenReturn(null);

        assertTrue(StuckBoltLayer.findModelRoots(model).isEmpty());
    }

    @Test
    void keepsTheRootForOrdinaryHierarchicalModels() {
        var model = mock(HierarchicalModel.class);
        var root = new ModelPart(List.of(), Map.of());
        when(model.root()).thenReturn(root);

        assertEquals(List.of(root), StuckBoltLayer.findModelRoots(model));
    }
    @Test
    void cachedPartPathMatchesVanillaTraversalWithAnimatedParents() {
        var leaf = new ModelPart(List.of(mock(ModelPart.Cube.class)), Map.of());
        var branch = new ModelPart(List.of(), Map.of("hand", leaf));
        var root = new ModelPart(List.of(), Map.of("arm", branch));
        root.setPos(2, 4, -3);
        root.xRot = 0.3F;
        branch.setPos(-5, 1, 2);
        branch.yRot = -0.8F;
        leaf.setPos(0, 7, 0);
        var parts = StuckBoltLayer.partPath(root, "/arm/hand");
        assertEquals(List.of(root, branch, leaf), parts);
        assertTrue(StuckBoltLayer.partPath(root, "/missing").isEmpty());
        for (int frame = 0; frame < 5; frame++) {
            leaf.zRot = frame * 0.2F;
            var vanilla = new org.joml.Matrix4f();
            root.visit(new com.mojang.blaze3d.vertex.PoseStack(), (pose, path, index, cube) -> {
                if (path.equals("/arm/hand")) vanilla.set(pose.pose());
            });
            var actual = new com.mojang.blaze3d.vertex.PoseStack();
            for (var part : parts) part.translateAndRotate(actual);
            assertTrue(vanilla.equals(actual.last().pose(), 0.00001F));
        }
    }
}
