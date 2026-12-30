package dev.jellybox;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record AudioUpload(byte type, String sourceKey, String dimension, BlockPos pos,
                          int rate, byte[] pcm) implements CustomPacketPayload {
    public static final Type<AudioUpload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath("jellybox", "audio_upload"));
    public static final StreamCodec<RegistryFriendlyByteBuf, AudioUpload> STREAM_CODEC =
            StreamCodec.of(
                    (b, p) -> {
                        b.writeByte(p.type);
                        b.writeUtf(p.sourceKey);
                        b.writeUtf(p.dimension);
                        b.writeBoolean(p.pos != null);
                        if (p.pos != null) b.writeBlockPos(p.pos);
                        b.writeInt(p.rate);
                        b.writeByteArray(p.pcm);
                    },
                    b -> {
                        byte type = b.readByte();
                        String sourceKey = b.readUtf();
                        String dimension = b.readUtf();
                        BlockPos pos = b.readBoolean() ? b.readBlockPos() : null;
                        return new AudioUpload(type, sourceKey, dimension, pos, b.readInt(), b.readByteArray());
                    });

    @Override
    public Type<AudioUpload> type() {
        return TYPE;
    }
}
