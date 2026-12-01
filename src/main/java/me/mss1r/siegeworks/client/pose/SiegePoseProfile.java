package me.mss1r.siegeworks.client.pose;

public record SiegePoseProfile(
        SiegePoseDefinition definition,
        SiegeAimBinding aimBinding,
        SiegeHeadPolicy headPolicy,
        float legSwingScale,
        boolean anchorInnerShoulders
) {
    public SiegePoseProfile(SiegePoseDefinition definition, SiegeAimBinding aimBinding,
                            SiegeHeadPolicy headPolicy, float legSwingScale) {
        this(definition, aimBinding, headPolicy, legSwingScale, false);
    }
}
