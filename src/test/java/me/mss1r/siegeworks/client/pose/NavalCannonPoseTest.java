package me.mss1r.siegeworks.client.pose;

import me.mss1r.siegeworks.client.pose.generated.GeneratedNavalCannonPose;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NavalCannonPoseTest {
    @Test
    void handsMoveInwardFromVanillaShoulderPivots() {
        var pose = GeneratedNavalCannonPose.PUSH;
        float rightHand = -5.0F + pose.rightArm().rotate(0.0F, 11.0F, 0.0F).x();
        float leftHand = 5.0F + pose.leftArm().rotate(0.0F, 11.0F, 0.0F).x();
        assertTrue(rightHand > -5.0F && rightHand < 0.0F);
        assertTrue(leftHand < 5.0F && leftHand > 0.0F);
        assertEquals(-rightHand, leftHand, 0.0001F);
    }

    @Test
    void rotatingArmsKeepsTheInnerShoulderEdgeAgainstTorso() {
        var pose = GeneratedNavalCannonPose.PUSH;
        assertShoulderSeamIsFixed(pose, pose.rightArm(), -1);
        assertShoulderSeamIsFixed(pose, pose.leftArm(), 1);
    }

    private static void assertShoulderSeamIsFixed(SiegePoseDefinition pose, SiegePoseRotation arm, int side) {
        float pivotX = side * 5.0F;
        var anchor = ShoulderSeam.anchor(-pivotX, 0.0F, side);
        var offset = ShoulderSeam.offset(pose.upperBody(), arm, anchor);
        var rotated = pose.upperBody().composedWith(arm).rotate(anchor.x(), anchor.y(), anchor.z());
        var expected = pose.upperBody().rotate(anchor.x(), anchor.y(), anchor.z());
        assertEquals(expected.x(), offset.x() + rotated.x(), 0.0001F);
        assertEquals(expected.y(), offset.y() + rotated.y(), 0.0001F);
        assertEquals(expected.z(), offset.z() + rotated.z(), 0.0001F);
    }
}
