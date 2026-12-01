package me.mss1r.siegeworks.client.pose;

final class ShoulderSeam {
    private ShoulderSeam() {
    }

    static SiegePoseRotation.Point anchor(float torsoXFromPivot, float torsoZFromPivot, int side) {
        return new SiegePoseRotation.Point(torsoXFromPivot + side * 4.0F, -2.0F, torsoZFromPivot);
    }

    static SiegePoseRotation.Point offset(SiegePoseRotation upperBody, SiegePoseRotation arm,
                                          SiegePoseRotation.Point anchor) {
        var rest = upperBody.rotate(anchor.x(), anchor.y(), anchor.z());
        var rotated = upperBody.composedWith(arm).rotate(anchor.x(), anchor.y(), anchor.z());
        return new SiegePoseRotation.Point(rest.x() - rotated.x(), rest.y() - rotated.y(), rest.z() - rotated.z());
    }
}
