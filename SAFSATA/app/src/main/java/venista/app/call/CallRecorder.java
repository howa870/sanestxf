package venista.app.call;

import venista.app.ui.Txt;
import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.content.SharedPreferences;
import android.media.AudioRecord;
import android.media.AudioTrack;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.MediaStore;
import android.widget.Toast;

import venista.app.R;
import venista.app.diag.Diag;

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * Records both sides of an Instagram call: your microphone and the other person's voice.
 *
 * The patch hooks the two places where Instagram's bundled WebRTC hands audio over: the
 * playout loop (the other person) and the record loop (your microphone). The design follows
 * the call recorder of the entinyGram fork: a sample queue per side, mixed on the wall clock so
 * both voices stay in step, then encoded to AAC in an .m4a file.
 *
 * A call is only recorded while the switch in the Venista menu is on, and every recording
 * shows a notice on screen when it starts.
 */
public final class CallRecorder {

    private static final String PREFS = "ifl_call_recording";
    private static final String KEY_ENABLED = "enabled";
    private static final int OUT_RATE = 48000;
    private static final int CHUNK = OUT_RATE / 100;            // 10 ms
    private static final int LATENCY = OUT_RATE * 80 / 1000;    // stay 80 ms behind the clock
    private static final int MAX_BACKLOG = OUT_RATE * 160 / 1000;
    private static final long IDLE_END_MS = 5000;               // no audio for this long = call over
    private static final int BITRATE = 96000;

    private static volatile Boolean enabled;
    private static volatile Session session;
    private static final Object LOCK = new Object();

    private CallRecorder() {}

    // ---- switch -------------------------------------------------------------------------------

    /** When Instagram's call screen was last closed (0 while it is open). */
    private static volatile long callScreenGoneAt;
    private static boolean watching;

    /** Ends a recording when the call screen closes, instead of waiting for silence. */
    public static void watch(android.app.Application app) {
        if (watching) return;
        watching = true;
        app.registerActivityLifecycleCallbacks(new android.app.Application.ActivityLifecycleCallbacks() {
            private int open;
            private boolean isCall(android.app.Activity a) { return a.getClass().getName().contains("RtcCallActivity"); }
            @Override public void onActivityCreated(android.app.Activity a, android.os.Bundle b) {
                if (isCall(a)) { open++; callScreenGoneAt = 0; }
            }
            @Override public void onActivityDestroyed(android.app.Activity a) {
                if (isCall(a) && --open <= 0) { open = 0; callScreenGoneAt = System.currentTimeMillis(); }
            }
            @Override public void onActivityStarted(android.app.Activity a) { }
            @Override public void onActivityResumed(android.app.Activity a) { }
            @Override public void onActivityPaused(android.app.Activity a) { }
            @Override public void onActivityStopped(android.app.Activity a) { }
            @Override public void onActivitySaveInstanceState(android.app.Activity a, android.os.Bundle b) { }
        });
    }

    public static boolean isEnabled() {
        Boolean cached = enabled;
        if (cached != null) return cached;
        try {
            Context app = app();
            if (app == null) return false;
            boolean v = prefs(app).getBoolean(KEY_ENABLED, false);
            enabled = v;
            return v;
        } catch (Throwable t) {
            return false;
        }
    }

    public static void setEnabled(Context context, boolean on) {
        enabled = on;
        prefs(context.getApplicationContext()).edit().putBoolean(KEY_ENABLED, on).apply();
    }

    // ---- hooks called from patched Instagram code (must never throw) ---------------------------

    /** The other person's voice from WebRTC's playout thread, just before it is written to the speaker. */
    public static void onPlayout(AudioTrack track, ByteBuffer buffer, int sizeInBytes) {
        try {
            Diag.hit("call.peer_webrtc_calls");
            if (!isEnabled() || track == null || buffer == null || sizeInBytes <= 0) return;
            feed(false, true, toMono(buffer, sizeInBytes, track.getChannelCount()), track.getSampleRate());
        } catch (Throwable t) {
            Diag.fail("call.error", t);
        }
    }

    /** The other person's voice from Instagram's own call player (AndroidAudioEnhancementHybrid). */
    public static void onPlayoutHybrid(AudioTrack track, ByteBuffer buffer, int sizeInBytes) {
        try {
            Diag.hit("call.peer_hybrid_calls");
            if (!isEnabled() || track == null || buffer == null || sizeInBytes <= 0) return;
            feed(false, true, toMono(buffer, sizeInBytes, track.getChannelCount()), track.getSampleRate());
        } catch (Throwable t) {
            Diag.fail("call.error", t);
        }
    }

    /** Any other AudioTrack.write(ByteBuffer) in the app; used only while a call recording is already running. */
    public static void onPlayoutAny(AudioTrack track, ByteBuffer buffer, int sizeInBytes) {
        try {
            if (session == null) return; // the common case: no call is being recorded
            if (!isEnabled() || session == null || track == null || buffer == null || sizeInBytes <= 0) return;
            Diag.hit("call.other_used");
            feed(false, false, toMono(buffer, sizeInBytes, track.getChannelCount()), track.getSampleRate());
        } catch (Throwable t) {
            Diag.fail("call.error", t);
        }
    }

    /** AudioTrack.write(byte[], offset, length[, mode]) anywhere in the app. */
    public static void onPlayoutBytes(AudioTrack track, byte[] data, int offset, int length) {
        try {
            if (session == null) return; // the common case: no call is being recorded
            if (!isEnabled() || session == null || track == null || data == null || length <= 0) return;
            if (offset < 0 || offset + length > data.length) return;
            Diag.hit("call.other_used");
            ByteBuffer bb = ByteBuffer.wrap(data, offset, length).slice();
            feed(false, false, toMono(bb, length, track.getChannelCount()), track.getSampleRate());
        } catch (Throwable t) {
            Diag.fail("call.error", t);
        }
    }

    /** AudioTrack.write(short[], offset, length[, mode]) anywhere in the app. */
    public static void onPlayoutShorts(AudioTrack track, short[] data, int offset, int length) {
        try {
            if (session == null) return; // the common case: no call is being recorded
            if (!isEnabled() || session == null || track == null || data == null || length <= 0) return;
            if (offset < 0 || offset + length > data.length) return;
            Diag.hit("call.other_used");
            short[] part = new short[length];
            System.arraycopy(data, offset, part, 0, length);
            int ch = track.getChannelCount();
            feed(false, false, ch <= 1 ? part : downmix(part, ch), track.getSampleRate());
        } catch (Throwable t) {
            Diag.fail("call.error", t);
        }
    }

    /** AudioTrack.write(float[], offset, length, mode) anywhere in the app. */
    public static void onPlayoutFloats(AudioTrack track, float[] data, int offset, int length) {
        try {
            if (session == null) return; // the common case: no call is being recorded
            if (!isEnabled() || session == null || track == null || data == null || length <= 0) return;
            if (offset < 0 || offset + length > data.length) return;
            Diag.hit("call.other_used");
            short[] part = new short[length];
            for (int k = 0; k < length; k++) {
                float v = data[offset + k];
                part[k] = (short) Math.max(-32768, Math.min(32767, Math.round(v * 32767f)));
            }
            int ch = track.getChannelCount();
            feed(false, false, ch <= 1 ? part : downmix(part, ch), track.getSampleRate());
        } catch (Throwable t) {
            Diag.fail("call.error", t);
        }
    }

    /** Your microphone, right after it was read. */
    public static void onMic(AudioRecord record, ByteBuffer buffer, int bytesRead) {
        try {
            Diag.hit("call.mic_calls");
            if (!isEnabled() || record == null || buffer == null || bytesRead <= 0) return;
            feed(true, true, toMono(buffer, bytesRead, record.getChannelCount()), record.getSampleRate());
        } catch (Throwable t) {
            Diag.fail("call.error", t);
        }
    }

    /** @param opens true for sources that belong to a call and may start a recording by themselves. */
    private static void feed(boolean mic, boolean opens, short[] mono, int rate) {
        Session s = session;
        if (s == null) {
            if (!opens) return;
            synchronized (LOCK) {
                s = session;
                if (s == null) {
                    s = Session.open();
                    session = s;
                    if (s != null) Diag.hit("call.sessions");
                }
            }
            if (s == null) return;
        }
        Diag.hit(mic ? "call.frames_mic" : "call.frames_peer");
        s.offer(mic, opens, mono, rate);
    }

    private static short[] downmix(short[] all, int channels) {
        short[] mono = new short[all.length / channels];
        for (int i = 0; i < mono.length; i++) {
            int sum = 0;
            for (int c = 0; c < channels; c++) sum += all[i * channels + c];
            mono[i] = (short) (sum / channels);
        }
        return mono;
    }

    private static short[] toMono(ByteBuffer buffer, int size, int channels) {
        ByteBuffer dup = buffer.duplicate().order(ByteOrder.LITTLE_ENDIAN);
        int start = dup.position();
        int end = Math.min(start + size, dup.capacity());
        if (end <= start) return new short[0];
        dup.limit(end);
        dup.position(start);
        short[] all = new short[(end - start) / 2];
        dup.asShortBuffer().get(all);
        if (channels <= 1) return all;
        short[] mono = new short[all.length / channels];
        for (int i = 0; i < mono.length; i++) {
            int sum = 0;
            for (int c = 0; c < channels; c++) sum += all[i * channels + c];
            mono[i] = (short) (sum / channels);
        }
        return mono;
    }

    // ---- helpers --------------------------------------------------------------------------------

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static Context app() throws Exception {
        Class<?> at = Class.forName("android.app.ActivityThread");
        Method m = at.getMethod("currentApplication");
        return (Context) m.invoke(null);
    }

    static void toast(final int resId, final Object... args) {
        try {
            final Context c = app();
            if (c == null) return;
            final String text = Txt.s(resId, args);
            new Handler(Looper.getMainLooper()).post(new Runnable() {
                @Override public void run() { Toast.makeText(c, Txt.s(text), Toast.LENGTH_LONG).show(); }
            });
        } catch (Throwable ignored) { }
    }

    // ---- one recording --------------------------------------------------------------------------

    private static final class Frame {
        final boolean mic;
        final short[] pcm;
        final int rate;
        Frame(boolean mic, short[] pcm, int rate) { this.mic = mic; this.pcm = pcm; this.rate = rate; }
    }

    /** Sample FIFO; the recorder thread takes 10 ms from each side by the wall clock. */
    private static final class Fifo {
        private short[] buf = new short[OUT_RATE];
        private int head;
        int size;

        void push(short[] src) {
            if (size + src.length > buf.length) {
                short[] grown = new short[Math.max(buf.length * 2, size + src.length)];
                for (int k = 0; k < size; k++) grown[k] = buf[(head + k) % buf.length];
                buf = grown;
                head = 0;
            }
            for (short v : src) {
                buf[(head + size) % buf.length] = v;
                size++;
            }
        }

        void take(float[] out) {
            for (int k = 0; k < out.length; k++) {
                if (size > 0) {
                    out[k] = buf[head];
                    head = (head + 1) % buf.length;
                    size--;
                } else {
                    out[k] = 0f;
                }
            }
        }

        void drop(int n) {
            int d = Math.min(n, size);
            head = (head + d) % buf.length;
            size -= d;
        }
    }

    /** Linear resampler that keeps its position across chunks. */
    private static final class Resampler {
        private int from;
        private double pos;
        private float last;

        short[] run(short[] src, int rate) {
            if (rate <= 0 || rate == OUT_RATE) return src;
            if (rate != from) {
                from = rate;
                pos = 0;
            }
            double step = (double) rate / OUT_RATE;
            int cap = (int) (src.length / step) + 3;
            short[] out = new short[cap];
            int n = 0;
            while (pos < src.length && n < cap) {
                int a = (int) pos;
                float t = (float) (pos - a);
                float s0 = a == 0 ? last : src[a - 1];
                float s1 = src[a];
                out[n++] = (short) (s0 + (s1 - s0) * t);
                pos += step;
            }
            pos -= src.length;
            if (src.length > 0) last = src[src.length - 1];
            short[] trimmed = new short[n];
            System.arraycopy(out, 0, trimmed, 0, n);
            return trimmed;
        }
    }

    private static final class Session extends Thread {
        private final LinkedBlockingQueue<Frame> queue = new LinkedBlockingQueue<>();
        private final File file;
        private final Fifo micFifo = new Fifo();
        private final Fifo peerFifo = new Fifo();
        private final Resampler micResampler = new Resampler();
        private final Resampler peerResampler = new Resampler();
        private final float[] micChunk = new float[CHUNK];
        private final float[] peerChunk = new float[CHUNK];
        private MediaCodec codec;
        private MediaMuxer muxer;
        private int track = -1;
        private boolean muxing;
        private long framesWritten;
        private long startedAt;
        private long emitted;
        private volatile long lastFrameAt = System.currentTimeMillis();
        private long lastSnapshot;
        private final long startedWall = System.currentTimeMillis();
        private long lastStep;

        private Session(File file) {
            super("IflCallRecorder");
            this.file = file;
        }

        static Session open() {
            try {
                Context c = app();
                if (c == null) return null;
                File dir = new File(c.getCacheDir(), "ifl_calls");
                if (!dir.isDirectory() && !dir.mkdirs()) return null;
                String stamp = new SimpleDateFormat("yyyy-MM-dd_HH-mm-ss", Locale.US).format(new Date());
                Session s = new Session(new File(dir, "call_" + stamp + ".m4a"));
                venista.app.trace.Trace.step("call", "recording started");
                s.start();
                toast(R.string.ifl_call_started);
                return s;
            } catch (Throwable t) {
                return null;
            }
        }

        void offer(boolean mic, boolean ofCall, short[] pcm, int rate) {
            // only the call's own audio keeps the recording open: other sounds of the app (a reel
            // played after hanging up) kept it running forever, so it was never saved
            if (ofCall) lastFrameAt = System.currentTimeMillis();
            queue.offer(new Frame(mic, pcm, rate));
        }

        @Override
        public void run() {
            boolean saved = false;
            try {
                openEncoder();
                while (true) {
                    Frame f = null;
                    try { f = queue.poll(5, TimeUnit.MILLISECONDS); } catch (InterruptedException ignored) { }
                    if (f != null) {
                        if (startedAt == 0) startedAt = System.nanoTime();
                        if (f.mic) micFifo.push(micResampler.run(f.pcm, f.rate));
                        else peerFifo.push(peerResampler.run(f.pcm, f.rate));
                    }
                    pump(false);
                    long nowMs = System.currentTimeMillis();
                    if (nowMs - lastSnapshot > 3000) {
                        lastSnapshot = nowMs;
                        snapshotPlayers();
                    }
                    if (queue.isEmpty() && nowMs - lastFrameAt > IDLE_END_MS) break;
                    // the call screen closed and did not come back: the call is over
                    long gone = callScreenGoneAt;
                    if (gone > startedWall && nowMs - gone > 1500 && nowMs - lastFrameAt > 1500) { Diag.note("call.end", "call screen closed"); break; }
                    if (nowMs - lastStep > 5000) {
                        lastStep = nowMs;
                        venista.app.trace.Trace.step("call", "mic frames " + Diag.get("call.frames_mic") + ", other sound frames " + Diag.get("call.frames_peer")
                                + ", webrtc " + Diag.get("call.peer_webrtc_calls") + ", hybrid " + Diag.get("call.peer_hybrid_calls") + ", queue " + queue.size());
                    }
                }
                pump(true);
            } catch (Throwable t) {
                // fall through to close(), which keeps whatever was recorded
            } finally {
                synchronized (LOCK) { if (session == this) session = null; }
                saved = close();
            }
            Diag.note("call.last", "frames=" + framesWritten + " (" + (framesWritten * 1000 / OUT_RATE) + " ms) saved=" + saved
                    + " micFrames=" + Diag.get("call.frames_mic") + " peerFrames=" + Diag.get("call.frames_peer"));
            if (saved) publish();
        }

        /**
         * Notes which players Android sees during the call: their usage and kind (Java AudioTrack,
         * AAudio, OpenSL). Tells where the other person's voice is played, when no hook sees it.
         */
        private void snapshotPlayers() {
            try {
                Context c = app();
                if (c == null) return;
                android.media.AudioManager am = (android.media.AudioManager) c.getSystemService(Context.AUDIO_SERVICE);
                if (am == null) return;
                StringBuilder sb = new StringBuilder();
                for (android.media.AudioPlaybackConfiguration pc : am.getActivePlaybackConfigurations()) {
                    android.media.AudioAttributes aa = pc.getAudioAttributes();
                    String type = "?";
                    try {
                        Method m = pc.getClass().getMethod("getPlayerType");
                        int t = (Integer) m.invoke(pc);
                        type = t == 1 ? "AudioTrack" : t == 2 ? "MediaPlayer" : t == 3 ? "OpenSL-player" : t == 11 ? "OpenSL-bufferq"
                                : t == 13 ? "AAudio" : t == 14 ? "HW-source" : t == 15 ? "external" : String.valueOf(t);
                    } catch (Throwable ignored) { }
                    sb.append('[').append(type).append(" usage=").append(aa == null ? -1 : aa.getUsage()).append(']');
                }
                Diag.note("call.players", sb.length() == 0 ? "none" : sb.toString());
                Diag.note("call.mode", "audioMode=" + am.getMode() + " speaker=" + am.isSpeakerphoneOn());
            } catch (Throwable t) {
                Diag.note("call.players", "failed: " + t);
            }
        }

        private void pump(boolean flush) {
            if (startedAt == 0) return;
            long due = flush ? emitted + Math.max(micFifo.size, peerFifo.size)
                    : (System.nanoTime() - startedAt) * OUT_RATE / 1_000_000_000L - LATENCY;
            if (micFifo.size > MAX_BACKLOG) micFifo.drop(micFifo.size - LATENCY);
            if (peerFifo.size > MAX_BACKLOG) peerFifo.drop(peerFifo.size - LATENCY);
            while (emitted + CHUNK <= due || (flush && emitted < due)) {
                micFifo.take(micChunk);
                peerFifo.take(peerChunk);
                emitted += CHUNK;
                short[] out = new short[CHUNK];
                for (int k = 0; k < CHUNK; k++) out[k] = limit(micChunk[k] + peerChunk[k]);
                encode(out, false);
            }
        }

        /** Soft knee limiter: untouched below the knee, bent smoothly toward full scale above it. */
        private short limit(float v) {
            final float knee = 24000f, full = 32767f;
            float a = Math.abs(v);
            if (a <= knee) return (short) v;
            float over = a - knee, room = full - knee;
            float bent = knee + room * over / (over + room);
            return (short) (v < 0 ? -bent : bent);
        }

        private void openEncoder() throws IOException {
            MediaFormat format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, OUT_RATE, 1);
            format.setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC);
            format.setInteger(MediaFormat.KEY_BIT_RATE, BITRATE);
            format.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384);
            codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC);
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
            codec.start();
            muxer = new MediaMuxer(file.getAbsolutePath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
        }

        private void encode(short[] pcm, boolean end) {
            MediaCodec c = codec;
            if (c == null) return;
            ByteBuffer bytes = ByteBuffer.allocate(pcm.length * 2).order(ByteOrder.LITTLE_ENDIAN);
            bytes.asShortBuffer().put(pcm);
            byte[] data = bytes.array();
            int offset = 0;
            int tries = 0;
            do {
                int index = c.dequeueInputBuffer(10000);
                if (index < 0) {
                    drain(false);
                    if (++tries > 200) return;
                    continue;
                }
                ByteBuffer input = c.getInputBuffer(index);
                if (input == null) return;
                input.clear();
                int length = Math.min(data.length - offset, input.remaining());
                input.put(data, offset, length);
                long pts = framesWritten * 1_000_000L / OUT_RATE;
                framesWritten += length / 2;
                offset += length;
                boolean last = end && offset >= data.length;
                c.queueInputBuffer(index, 0, length, pts, last ? MediaCodec.BUFFER_FLAG_END_OF_STREAM : 0);
                drain(false);
            } while (offset < data.length);
            if (end) drain(true);
        }

        private void drain(boolean end) {
            MediaCodec c = codec;
            MediaMuxer m = muxer;
            if (c == null || m == null) return;
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            int idle = 0;
            while (true) {
                int out = c.dequeueOutputBuffer(info, end ? 10000 : 0);
                if (out == MediaCodec.INFO_TRY_AGAIN_LATER) {
                    if (!end || ++idle > 100) return;
                } else if (out == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    if (!muxing) {
                        track = m.addTrack(c.getOutputFormat());
                        m.start();
                        muxing = true;
                    }
                } else if (out >= 0) {
                    ByteBuffer buffer = c.getOutputBuffer(out);
                    if (buffer != null && muxing && info.size > 0 && (info.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0) {
                        buffer.position(info.offset);
                        buffer.limit(info.offset + info.size);
                        m.writeSampleData(track, buffer, info);
                    }
                    c.releaseOutputBuffer(out, false);
                    if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) return;
                }
            }
        }

        /** @return true if a usable file was written. */
        private boolean close() {
            try { if (codec != null) encode(new short[0], true); } catch (Throwable ignored) { }
            try { if (codec != null) codec.stop(); } catch (Throwable ignored) { }
            try { if (codec != null) codec.release(); } catch (Throwable ignored) { }
            try { if (muxing && muxer != null) muxer.stop(); } catch (Throwable ignored) { }
            try { if (muxer != null) muxer.release(); } catch (Throwable ignored) { }
            if (!muxing || framesWritten == 0) {
                file.delete();
                return false;
            }
            return true;
        }

        /** Moves the finished file to Music/Venista/Calls where the gallery and file apps can see it. */
        private void publish() {
            try {
                Context c = app();
                if (c == null) return;
                String where;
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    ContentResolver resolver = c.getContentResolver();
                    String rel = Environment.DIRECTORY_MUSIC + "/INSTAVION/Calls";
                    ContentValues v = new ContentValues();
                    v.put(MediaStore.MediaColumns.DISPLAY_NAME, file.getName());
                    v.put(MediaStore.MediaColumns.MIME_TYPE, "audio/mp4");
                    v.put(MediaStore.MediaColumns.RELATIVE_PATH, rel);
                    v.put(MediaStore.MediaColumns.IS_PENDING, 1);
                    Uri uri = resolver.insert(MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), v);
                    if (uri == null) throw new IOException("MediaStore refused the file");
                    try (InputStream in = new FileInputStream(file); OutputStream out = resolver.openOutputStream(uri)) {
                        if (out == null) throw new IOException("Cannot open the destination");
                        byte[] buf = new byte[64 * 1024];
                        int n;
                        while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                    }
                    v.clear();
                    v.put(MediaStore.MediaColumns.IS_PENDING, 0);
                    resolver.update(uri, v, null, null);
                    file.delete();
                    where = rel + "/" + file.getName();
                } else {
                    File dir = c.getExternalFilesDir(Environment.DIRECTORY_MUSIC);
                    if (dir == null) throw new IOException("No external storage");
                    File dest = new File(dir, file.getName());
                    if (!file.renameTo(dest)) throw new IOException("Cannot move the recording");
                    where = dest.getAbsolutePath();
                }
                Diag.note("call.saved", where);
                toast(R.string.ifl_call_saved, where);
            } catch (Throwable t) {
                Diag.fail("call.save_failed", t);
                toast(R.string.ifl_call_save_failed, String.valueOf(t.getMessage()));
            }
        }
    }
}
