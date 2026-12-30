package dev.jellybox;

import javazoom.jl.decoder.*;
import net.minecraft.client.Minecraft;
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
    public volatile float volume = 1f;
    public volatile String status = "Stopped";
    public boolean shuffle;

    private List<Track> queue = List.of();
    private int index;
    private Session session;

    private static final class Session {
        volatile boolean stopped, paused;
        volatile InputStream in;
        SourceDataLine line;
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
            AudioFormat format = new AudioFormat(rate, 16, channels, true, false);
            s.line = AudioSystem.getSourceDataLine(format);
            s.line.open(format);
            s.line.start();
        }
        if (s.paused) {
            s.line.stop();
            while (s.paused && !s.stopped) Thread.sleep(30);
            s.line.start();
        }
        if (s.stopped) return;
        float v = volume;
        byte[] out = new byte[count * 2];
        for (int i = 0; i < count; i++) {
            int x = (int) (samples[i] * v);
            out[i * 2] = (byte) x;
            out[i * 2 + 1] = (byte) (x >> 8);
        }
        s.line.write(out, 0, out.length);
    }
}
