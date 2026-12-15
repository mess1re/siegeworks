package me.mss1r.siegeworks.data.profile;

import me.mss1r.axiomata.data.profile.ProfileValidation;
import me.mss1r.axiomata.ballistics.profile.ImpactMaterialProfile;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import java.util.Optional;

/**
 * @param maxHealth the engine's health; when absent it keeps what its entity type was registered with
 * @param muzzleVelocity launch speed in metres per second; one block is treated as one metre
 * @param burnRate share of the engine's health a fire takes each second; wood burns until it is put out
 * @param waxHoneycomb honeycombs that wax the engine for good; 0 if it cannot be waxed
 * @param bronzeCopper copper ingots that give the engine a bronze barrel, for its looks only; 0 if it has none
 */
public record SiegeEngineProfile(Optional<Double> maxHealth, double baseDamage, double muzzleVelocity,
                                 float accuracyMultiplier,
                                 SiegeDamageRules damageRules, ScattershotProfile scattershot,
                                 RamImpactProfile ramImpact, double burnRate, int waxHoneycomb,
                                 int bronzeCopper, Optional<ImpactMaterialProfile> materialOverride, double maxSupportedMassKg) {
    /** A wooden engine left burning is gone in a little over a minute. */
    public static final double DEFAULT_BURN_RATE = 0.015D;

    public SiegeEngineProfile(Optional<Double> maxHealth, double baseDamage, double muzzleVelocity,
                              float accuracyMultiplier, SiegeDamageRules damageRules, ScattershotProfile scattershot) {
        this(maxHealth, baseDamage, muzzleVelocity, accuracyMultiplier, damageRules, scattershot,
                RamImpactProfile.DEFAULT, DEFAULT_BURN_RATE, 0, 0, Optional.empty(), Double.MAX_VALUE);
    }
    private static final double DEFAULT_MUZZLE_VELOCITY = 60.0D;
    public static final SiegeEngineProfile DEFAULT = new SiegeEngineProfile(
            Optional.empty(), 25.0D, DEFAULT_MUZZLE_VELOCITY, 1.0F, SiegeDamageRules.DEFAULT,
            ScattershotProfile.DEFAULT
    );

    public static final Codec<SiegeEngineProfile> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.DOUBLE.optionalFieldOf("maxHealth").forGetter(SiegeEngineProfile::maxHealth),
            Codec.DOUBLE.optionalFieldOf("baseDamage", 25.0D).forGetter(SiegeEngineProfile::baseDamage),
            Codec.DOUBLE.optionalFieldOf("muzzleVelocity", DEFAULT_MUZZLE_VELOCITY)
                    .forGetter(SiegeEngineProfile::muzzleVelocity),
            Codec.FLOAT.optionalFieldOf("accuracyMultiplier", 1.2F).forGetter(SiegeEngineProfile::accuracyMultiplier),
            SiegeDamageRules.CODEC.optionalFieldOf("damageConfig", SiegeDamageRules.DEFAULT)
                    .forGetter(SiegeEngineProfile::damageRules),
            ScattershotProfile.CODEC.optionalFieldOf("scattershot", ScattershotProfile.DEFAULT)
                    .forGetter(SiegeEngineProfile::scattershot),
            RamImpactProfile.CODEC.optionalFieldOf("ramImpact", RamImpactProfile.DEFAULT)
                    .forGetter(SiegeEngineProfile::ramImpact),
            Codec.DOUBLE.optionalFieldOf("burnRate", DEFAULT_BURN_RATE).forGetter(SiegeEngineProfile::burnRate),
            Codec.INT.optionalFieldOf("waxHoneycomb", 0).forGetter(SiegeEngineProfile::waxHoneycomb),
            Codec.INT.optionalFieldOf("bronzeCopper", 0).forGetter(SiegeEngineProfile::bronzeCopper),
            ImpactMaterialProfile.CODEC.optionalFieldOf("impactMaterial").forGetter(SiegeEngineProfile::materialOverride),
            Codec.DOUBLE.optionalFieldOf("max_supported_mass_kg", Double.MAX_VALUE).forGetter(SiegeEngineProfile::maxSupportedMassKg)
    ).apply(instance, SiegeEngineProfile::new));

    public ImpactMaterialProfile impactMaterial() {
        return materialOverride.orElseGet(me.mss1r.axiomata.ballistics.profile.ImpactProfiles::wood);
    }

    public Optional<String> validationError() {
        if (!Double.isFinite(maxSupportedMassKg) || maxSupportedMassKg <= 0) return Optional.of("max_supported_mass_kg must be positive");
        if (maxHealth.isPresent() && (!(maxHealth.get() > 0.0D) || !Double.isFinite(maxHealth.get()))) {
            return Optional.of("maxHealth must be greater than zero");
        }
        if (!(muzzleVelocity > 0.0D) || !Double.isFinite(muzzleVelocity)) {
            return Optional.of("muzzleVelocity must be greater than zero");
        }
        Optional<String> error = ProfileValidation.nonNegative("baseDamage", baseDamage);
        if (error.isPresent()) {
            return error;
        }
        error = ProfileValidation.nonNegative("accuracyMultiplier", accuracyMultiplier);
        if (error.isPresent()) {
            return error;
        }
        error = scattershot.validationError();
        if (error.isPresent()) return error;
        if (!(burnRate >= 0.0D && burnRate <= 1.0D)) {
            return Optional.of("burnRate must be from 0 to 1, a share of the engine's health each second");
        }
        if (waxHoneycomb < 0 || bronzeCopper < 0) {
            return Optional.of("waxHoneycomb and bronzeCopper must not be negative");
        }
        var materialError = materialOverride.flatMap(ImpactMaterialProfile::validationError);
        return materialError.isPresent() ? materialError : ramImpact.validationError();
    }
}
