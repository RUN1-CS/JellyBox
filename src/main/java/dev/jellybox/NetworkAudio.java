package dev.jellybox;

import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.SourceDataLine;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;

public final class NetworkAudio {
    private static final Map<String, Source> SOURCES = new ConcurrentHashMap<>();

    private NetworkAudio() {
    }

    static void update(Minecraft mc, float volume) {
        if (mc.level == null || mc.player == null) return;
        String dimension = mc.level.dimension().location().toString();
        Camera camera = mc.gameRenderer.getMainCamera();
        Vec3 cameraPos = camera.getPosition();
        Vector3f side = camera.getLeftVector();
        for (Source source : SOURCES.values()) {
            if (!dimension.equals(source.dimension)) {
                source.left = source.right = 0;
                continue;
            }
            Vec3 to = source.location.subtract(cameraPos);
            double distance = to.length();
            float gain = distance >= 32 ? 0 : volume * (float) (1 - distance / 32);
            Vec3 dir = to.normalize();
            float pan = (float) -(dir.x * side.x() + dir.y * side.y() + dir.z * side.z());
            source.left = gain * (pan > 0 ? 1 - 0.7f * pan : 1);
            source.right = gain * (pan < 0 ? 1 + 0.7f * pan : 1);
        }
    }

    static void receive(AudioChunk chunk) {
        Source source = SOURCES.computeIfAbsent(chunk.sourceKey(), k -> new Source());
        source.dimension = chunk.dimension();
        source.location = new Vec3(chunk.x(), chunk.y(), chunk.z());
        source.queue.add(new Chunk(chunk.rate(), chunk.pcm()));
    }

    private static final class Source {
        volatile String dimension = "";
        volatile Vec3 location = Vec3.ZERO;
        volatile float left, right;
        final ConcurrentLinkedQueue<Chunk> queue = new ConcurrentLinkedQueue<>();

        Source() {
            Thread thread = new Thread(this::run, "Jellybox network audio");
            thread.setDaemon(true);
            thread.start();
        }

        private void run() {
            SourceDataLine line = null;
            int lineRate = 0;
            while (true) {
                Chunk chunk = queue.poll();
                if (chunk == null) {
                    try {
                        Thread.sleep(5);
                    } catch (InterruptedException ignored) {
                    }
                    continue;
                }
                if (chunk.rate == 0) {
                    if (line != null) {
                        line.stop();
                        line.flush();
                        lineRate = 0;
                    }
                    continue;
                }
                if (line == null || lineRate != chunk.rate) {
                    if (line != null) line.close();
                    try {
                        AudioFormat format = new AudioFormat(chunk.rate, 16, 2, true, false);
                        line = AudioSystem.getSourceDataLine(format);
                        line.open(format, chunk.rate / 2);
                        line.start();
                        lineRate = chunk.rate;
                    } catch (Exception e) {
                        line = null;
                        continue;
                    }
                }
                int frames = chunk.pcm.length / 4;
                short[] samples = new short[frames * 2];
                ByteBuffer.wrap(chunk.pcm).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(samples);
                byte[] out = new byte[frames * 4];
                float l = left, r = right;
                for (int i = 0; i < frames; i++) {
                    int leftValue = Math.max(-32768, Math.min(32767,
                            Math.round(samples[i * 2] * l)));
                    int rightValue = Math.max(-32768, Math.min(32767,
                            Math.round(samples[i * 2 + 1] * r)));
                    out[i * 4] = (byte) leftValue;
                    out[i * 4 + 1] = (byte) (leftValue >> 8);
                    out[i * 4 + 2] = (byte) rightValue;
                    out[i * 4 + 3] = (byte) (rightValue >> 8);
                }
                line.write(out, 0, out.length);
            }
        }
    }

    private record Chunk(int rate, byte[] pcm) {
    }
}
