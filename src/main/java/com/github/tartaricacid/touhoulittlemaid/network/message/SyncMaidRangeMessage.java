package com.github.tartaricacid.touhoulittlemaid.network.message;

import com.github.tartaricacid.touhoulittlemaid.TouhouLittleMaid;
import com.github.tartaricacid.touhoulittlemaid.client.event.MaidAreaRenderEvent;
import com.github.tartaricacid.touhoulittlemaid.config.subconfig.MaidConfig;
import com.github.tartaricacid.touhoulittlemaid.network.NetworkHandler;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.event.OnDatapackSyncEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.PacketDistributor;

import java.util.function.Supplier;

@Mod.EventBusSubscriber(modid = TouhouLittleMaid.MOD_ID)
public record SyncMaidRangeMessage(int work, int idle, int sleep) {
    public static SyncMaidRangeMessage fromConfig() {
        return new SyncMaidRangeMessage(MaidConfig.MAID_WORK_RANGE.get(), MaidConfig.MAID_IDLE_RANGE.get(), MaidConfig.MAID_SLEEP_RANGE.get());
    }

    @SubscribeEvent
    public static void onDatapackSync(OnDatapackSyncEvent event) {
        SyncMaidRangeMessage ranges = fromConfig();
        if (event.getPlayer() != null) {
            ranges.sendTo(event.getPlayer());
        } else {
            event.getPlayerList().getPlayers().forEach(ranges::sendTo);
        }
    }

    private void sendTo(ServerPlayer player) {
        if (NetworkHandler.MAID_RANGE.isRemotePresent(player.connection.connection)) {
            NetworkHandler.MAID_RANGE.send(PacketDistributor.PLAYER.with(() -> player), this);
        }
    }

    public static void encode(SyncMaidRangeMessage message, FriendlyByteBuf buf) {
        buf.writeVarInt(message.work);
        buf.writeVarInt(message.idle);
        buf.writeVarInt(message.sleep);
    }

    public static SyncMaidRangeMessage decode(FriendlyByteBuf buf) {
        return new SyncMaidRangeMessage(buf.readVarInt(), buf.readVarInt(), buf.readVarInt());
    }

    public static void handle(SyncMaidRangeMessage message, Supplier<NetworkEvent.Context> contextSupplier) {
        NetworkEvent.Context context = contextSupplier.get();
        context.enqueueWork(() -> MaidAreaRenderEvent.setRanges(message));
        context.setPacketHandled(true);
    }
}
