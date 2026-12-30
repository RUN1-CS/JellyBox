package dev.jellybox;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record AudioChunk(byte type, String sourceKey, String dimension, double x, double y,
                         double z, int rate, byte[] pcm) implements CustomPacketPayload {
    public static final Type<AudioChunk> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath("jellybox", "audio_chunk"));
    public static final StreamCodec<RegistryFriendlyByteBuf, AudioChunk> STREAM_CODEC =
            StreamCodec.of(
                    (b, p) -> {
                        b.writeByte(p.type);
                        b.writeUtf(p.sourceKey);
                        b.writeUtf(p.dimension);
                        b.writeDouble(p.x);
                        b.writeDouble(p.y);
                        b.writeDouble(p.z);
                        b.writeInt(p.rate);
                        b.writeByteArray(p.pcm);
                    },
                    b -> new AudioChunk(b.readByte(), b.readUtf(), b.readUtf(), b.readDouble(),
                            b.readDouble(), b.readDouble(), b.readInt(), b.readByteArray()));

    @Override
    public Type<AudioChunk> type() {
        return TYPE;
    }
}
