package me.mss1r.siegeworks.network;

import dev.architectury.networking.NetworkManager;
import me.mss1r.siegeworks.platform.MinecraftVersionCompat;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import java.util.List;
//? if >=1.21 {
import me.mss1r.siegeworks.Siegeworks;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
//?}

//? if <1.21 {

/*public record OpenMaintenanceS2CPayload(
        int entityId,
        Component title,
        int health,
        int maxHealth,
        boolean hasRecipe,
        boolean dismantling,
        int dismantleProgress,
        int dismantleRequired,
        List<Component> repairCost,
        List<Component> dismantleRefund,
        byte finish,
        int waxApplied,
        int waxRequired,
        int copperApplied,
        int copperRequired,
        int weatheringLossPercent
) {
*///?} else {
public record OpenMaintenanceS2CPayload(
        int entityId, Component title, int health, int maxHealth, boolean hasRecipe,
        boolean dismantling, int dismantleProgress, int dismantleRequired,
        List<Component> repairCost, List<Component> dismantleRefund, byte finish, int waxApplied, int waxRequired,
        int copperApplied, int copperRequired, int weatheringLossPercent
) implements CustomPacketPayload {
    public static final Type<OpenMaintenanceS2CPayload> TYPE = new Type<>(MinecraftVersionCompat.id(Siegeworks.MOD_ID, "open_maintenance"));
    public static final StreamCodec<RegistryFriendlyByteBuf, OpenMaintenanceS2CPayload> STREAM_CODEC =
            StreamCodec.ofMember(OpenMaintenanceS2CPayload::write, OpenMaintenanceS2CPayload::decode);
    private void write(RegistryFriendlyByteBuf buffer) { encode(this, buffer); }
    @Override public Type<OpenMaintenanceS2CPayload> type() { return TYPE; }
    //?}
    //? if <1.21 {
    /*private static Component readText(FriendlyByteBuf buffer) { return buffer.readComponent(); }
    private static void writeText(FriendlyByteBuf buffer, Component text) { buffer.writeComponent(text); }
    *///?} else {
    private static Component readText(FriendlyByteBuf buffer) {
        return ComponentSerialization.TRUSTED_CONTEXT_FREE_STREAM_CODEC.decode(buffer);
    }

    private static void writeText(FriendlyByteBuf buffer, Component text) {
        ComponentSerialization.TRUSTED_CONTEXT_FREE_STREAM_CODEC.encode(buffer, text);
    }
    //?}

    public static void encode(OpenMaintenanceS2CPayload packet, FriendlyByteBuf buffer) {
        buffer.writeVarInt(packet.entityId);
        writeText(buffer, packet.title);
        buffer.writeVarInt(packet.health);
        buffer.writeVarInt(packet.maxHealth);
        buffer.writeBoolean(packet.hasRecipe);
        buffer.writeBoolean(packet.dismantling);
        buffer.writeVarInt(packet.dismantleProgress);
        buffer.writeVarInt(packet.dismantleRequired);
        buffer.writeCollection(packet.repairCost, OpenMaintenanceS2CPayload::writeText);
        buffer.writeCollection(packet.dismantleRefund, OpenMaintenanceS2CPayload::writeText);
        buffer.writeByte(packet.finish);
        buffer.writeVarInt(packet.waxApplied);
        buffer.writeVarInt(packet.waxRequired);
        buffer.writeVarInt(packet.copperApplied);
        buffer.writeVarInt(packet.copperRequired);
        buffer.writeVarInt(packet.weatheringLossPercent);
    }

    public static OpenMaintenanceS2CPayload decode(FriendlyByteBuf buffer) {
        return new OpenMaintenanceS2CPayload(
                buffer.readVarInt(), readText(buffer), buffer.readVarInt(), buffer.readVarInt(),
                buffer.readBoolean(), buffer.readBoolean(), buffer.readVarInt(), buffer.readVarInt(),
                buffer.readList(OpenMaintenanceS2CPayload::readText), buffer.readList(OpenMaintenanceS2CPayload::readText), buffer.readByte(), buffer.readVarInt(),
                buffer.readVarInt(), buffer.readVarInt(), buffer.readVarInt(), buffer.readVarInt());
    }

    public static void handle(OpenMaintenanceS2CPayload packet, NetworkManager.PacketContext context) {
        context.queue(() -> {
            try {
                Class<?> client = Class.forName("me.mss1r.siegeworks.client.maintenance.SiegeMaintenanceClient");
                client.getMethod("open", OpenMaintenanceS2CPayload.class).invoke(null, packet);
            } catch (ReflectiveOperationException ignored) {
            }
        });
    }
}
