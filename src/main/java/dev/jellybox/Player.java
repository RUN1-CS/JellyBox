package dev.jellybox;

import javazoom.jl.decoder.*;
import net.minecraft.client.Camera;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import net.minecraft.client.Minecraft;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.BufferUtils;
import org.lwjgl.stb.STBVorbis;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.libc.LibCStdlib;

import javax.sound.sampled.*;
import java.io.*;
import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.nio.ShortBuffer;
import java.util.*;

/** Playlist controls run on the client thread; decoding runs on one worker per track. */
public class Player {
    private volatile float left = 1f, right = 1f;
    private volatile Output output = Output.headphones();
    public volatile String status = "Stopped";
    public boolean shuffle;

    private List<Track> queue = List.of();
    private int index;
    private Session session;

    private static final class Session {
        volatile boolean stopped, paused;
        volatile InputStream in;
        SourceDataLine line;
        Equalizer eq;
    }

    public Output output() {
        return output;
    }

    /** Moves the sound to another device; playback carries on. */
    public void setOutput(Output o) {
        output = o;
    }

    /** Called every client tick to position the sound. */
    public void update(Minecraft mc, float volume) {
        float l = volume, r = volume;
        if (mc.level == null || mc.player == null) {
            stop();
            return;
        }
        if (output.type() == Output.Type.BOOMBOX
                && !mc.player.getInventory().contains(new ItemStack(Jellybox.BOOMBOX.get()))) {
            stop();
            output = Output.headphones();
        } else if (output.type() == Output.Type.RADIO) {
            BlockPos pos = output.pos();
            if (!mc.level.dimension().equals(output.dimension())) {
                l = r = 0;
            } else if (mc.level.isLoaded(pos) && !mc.level.getBlockState(pos).is(Jellybox.RADIO.get())) {
                stop();
                output = Output.headphones();
            } else {
                Camera camera = mc.gameRenderer.getMainCamera();
                Vec3 to = Vec3.atCenterOf(pos).subtract(camera.getPosition());
                float gain = volume * (float) Math.max(0, 1 - to.length() / 32);
                Vec3 dir = to.normalize();
                Vector3f side = camera.getLeftVector();
                float pan = (float) -(dir.x * side.x() + dir.y * side.y() + dir.z * side.z());
                l = gain * (pan > 0 ? 1 - 0.7f * pan : 1);
                r = gain * (pan < 0 ? 1 + 0.7f * pan : 1);
            }
        }
        left = l;
        right = r;
    }

    public void play(List<Track> tracks, int i) {
        queue = List.copyOf(tracks);
        index = i;
        start();
    }

    public void skip(int step) {
        if (queue.isEmpty()) return;
        index = shuffle && step > 0 ? new Random().nextInt(queue.size())
                : Math.floorMod(index + step, queue.size());
        start();
    }

    public void togglePause() {
        if (session != null) session.paused = !session.paused;
    }

    public boolean hasTrack() {
        return session != null;
    }

    public boolean isActive() {
        return session != null && !session.paused;
    }

    public void stop() {
        if (session != null) sendEnd();
        if (session != null) {
            session.stopped = true;
            try {
                if (session.in != null) session.in.close();
            } catch (IOException ignored) {
            }
            session = null;
        }
        status = "Stopped";
    }

    private void start() {
        stop();
        Track track = queue.get(index);
        Session s = session = new Session();
        status = "Playing: " + track.name();
        Thread t = new Thread(() -> run(s, track), "Jellybox player");
        t.setDaemon(true);
        t.start();
    }

    private void run(Session s, Track track) {
        try (InputStream in = new BufferedInputStream(track.source().open(), 65536)) {
            s.in = in;
            if (s.stopped) return;
            switch (track.format()) {
                case "mp3" -> mp3(s, in);
                case "ogg" -> ogg(s, in);
                default -> wav(s, in);
            }
            if (!s.stopped && s.line != null) s.line.drain();
            // Auto-advance, unless the user picked something else meanwhile
            Minecraft.getInstance().execute(() -> {
                if (session == s) skip(1);
            });
        } catch (Exception e) {
            Minecraft.getInstance().execute(() -> {
                if (session != s) return;
                stop();
                status = "Error: " + e.getMessage();
            });
        } finally {
            if (s.line != null) s.line.close();
        }
    }

    private void mp3(Session s, InputStream in) throws Exception {
        Bitstream stream = new Bitstream(in);
        Decoder decoder = new Decoder();
        Header header;
        while (!s.stopped && (header = stream.readFrame()) != null) {
            SampleBuffer out = (SampleBuffer) decoder.decodeFrame(header, stream);
            write(s, out.getBuffer(), out.getBufferLength(), out.getSampleFrequency(), out.getChannelCount());
            stream.closeFrame();
        }
    }

    private void ogg(Session s, InputStream in) throws Exception {
        byte[] bytes = in.readAllBytes();
        ByteBuffer data = BufferUtils.createByteBuffer(bytes.length).put(bytes).flip();
        try (MemoryStack stack = MemoryStack.stackPush()) {
            IntBuffer channels = stack.mallocInt(1), rate = stack.mallocInt(1);
            ShortBuffer pcm = STBVorbis.stb_vorbis_decode_memory(data, channels, rate);
            if (pcm == null) throw new IOException("Not a valid OGG Vorbis file");
            try {
                short[] chunk = new short[4096];
                while (!s.stopped && pcm.hasRemaining()) {
                    int n = Math.min(chunk.length, pcm.remaining());
                    pcm.get(chunk, 0, n);
                    write(s, chunk, n, rate.get(0), channels.get(0));
                }
            } finally {
                LibCStdlib.free(pcm);
            }
        }
    }

    private void wav(Session s, InputStream in) throws Exception {
        AudioInputStream src = AudioSystem.getAudioInputStream(in);
        AudioFormat f = src.getFormat();
        AudioFormat target = new AudioFormat(f.getSampleRate(), 16, f.getChannels(), true, false);
        try (AudioInputStream pcm = AudioSystem.getAudioInputStream(target, src)) {
            byte[] bytes = new byte[8192];
            int n;
            while (!s.stopped && (n = pcm.readNBytes(bytes, 0, bytes.length)) > 0) {
                short[] samples = new short[n / 2];
                ByteBuffer.wrap(bytes).order(java.nio.ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                        .get(samples);
                write(s, samples, samples.length, (int) f.getSampleRate(), f.getChannels());
            }
        }
    }

    private void write(Session s, short[] samples, int count, int rate, int channels) throws Exception {
        if (s.line == null) {
            AudioFormat format = new AudioFormat(rate, 16, 2, true, false);
            s.line = AudioSystem.getSourceDataLine(format);
            s.line.open(format, rate / 2); // about 125 ms, so sliders respond quickly
            s.line.start();
            s.eq = new Equalizer(rate);
        }
        if (s.paused) {
            s.line.stop();
            while (s.paused && !s.stopped) Thread.sleep(30);
            s.line.start();
        }
        if (s.stopped) return;
        boolean boombox = output.type() == Output.Type.BOOMBOX;
        if (boombox) s.eq.set(JellyboxClient.LOW.get(), JellyboxClient.MID.get(), JellyboxClient.HIGH.get());
        float[] gain = {left, right};
        int frames = count / channels;
        byte[] raw = new byte[frames * 4];
        byte[] out = new byte[frames * 4];
        for (int i = 0; i < frames; i++) {
            for (int c = 0; c < 2; c++) {
                float x = samples[i * channels + Math.min(c, channels - 1)];
                if (boombox) x = s.eq.process(c, x);
                int rawY = Math.max(-32768, Math.min(32767, Math.round(x)));
                int y = Math.max(-32768, Math.min(32767, Math.round(rawY * gain[c])));
                raw[i * 4 + c * 2] = (byte) rawY;
                raw[i * 4 + c * 2 + 1] = (byte) (rawY >> 8);
                out[i * 4 + c * 2] = (byte) y;
                out[i * 4 + c * 2 + 1] = (byte) (y >> 8);
            }
        }
        sendNetwork(raw, rate);
        s.line.write(out, 0, out.length);
    }

    private void sendNetwork(byte[] pcm, int rate) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || output.type() == Output.Type.HEADPHONES) return;
        String dimension = output.type() == Output.Type.RADIO
                ? output.dimension().location().toString()
                : mc.level.dimension().location().toString();
        String sourceKey = output.type() == Output.Type.RADIO
                ? dimension + ":" + output.pos().toShortString()
                : mc.player.getUUID().toString();
        PacketDistributor.sendToServer(new AudioUpload(
                output.type() == Output.Type.RADIO ? Network.RADIO : Network.BOOMBOX,
                sourceKey, dimension, output.type() == Output.Type.RADIO ? output.pos() : null,
                rate, pcm));
    }

    private void sendEnd() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || output.type() == Output.Type.HEADPHONES) return;
        String dimension = output.type() == Output.Type.RADIO
                ? output.dimension().location().toString()
                : mc.level.dimension().location().toString();
        String sourceKey = output.type() == Output.Type.RADIO
                ? dimension + ":" + output.pos().toShortString()
                : mc.player.getUUID().toString();
        PacketDistributor.sendToServer(new AudioUpload(
                output.type() == Output.Type.RADIO ? Network.RADIO : Network.BOOMBOX,
                sourceKey, dimension, output.type() == Output.Type.RADIO ? output.pos() : null,
                0, new byte[0]));
    }
}
