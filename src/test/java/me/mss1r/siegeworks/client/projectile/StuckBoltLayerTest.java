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
}
