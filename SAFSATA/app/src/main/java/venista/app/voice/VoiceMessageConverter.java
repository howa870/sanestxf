package venista.app.voice;

import android.content.Context;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMuxer;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.ShortBuffer;
import java.util.ArrayDeque;

/**
 * Converts any audio file the device can decode (mp3, ogg, wav, m4a, opus, flac...) into a
 * mono 44.1 kHz AAC-LC file in an MP4 container (.mp4, the format of Instagram's mode-0 voice recorder), plus a waveform and duration, i.e. the data a voice
 * message needs. Pure Android framework APIs, no external libraries.
 *
 * Call {@link #convert} from a background thread, or use {@link #convertAsync}.
 */
public final class VoiceMessageConverter {

    public static final String OUT_MIME = "audio/mp4";
    public static final int OUT_SAMPLE_RATE = 44100;
    public static final int OUT_BITRATE = 64000;
    public static final int DEFAULT_WAVEFORM_BARS = 64;
    public static final long DEFAULT_MAX_DURATION_MS = 5L * 60L * 1000L;

    private static final String AAC = MediaFormat.MIMETYPE_AUDIO_AAC;
    /** Never block on one codec while another has work; the loop naps only when all are idle. */
    private static final long TIMEOUT_US = 0L;

    private VoiceMessageConverter() {}

    public static final class Result {
        public final File file;
        public final long durationMs;
        public final int[] waveform; // values 0..100, fixed number of bars (for previews)
        public final float[] levels; // values 0..1, one per ~100 ms (what Instagram's recorder produces)
        public final String mimeType = OUT_MIME;

        Result(File file, long durationMs, int[] waveform, float[] levels) {
            this.file = file;
            this.durationMs = durationMs;
            this.waveform = waveform;
            this.levels = levels;
        }
    }

    /**
     * For a file that is already an AAC voice message (a voice note being forwarded): no
     * re-encoding and no length limit. The length comes from the file, and the waveform from the
     * size of each compressed frame (louder audio takes more bytes), so nothing is decoded.
     * Returns null when the file is not AAC; the caller then converts it normally.
     */
    public static Result passThrough(File file, int waveformBars) {
        android.media.MediaExtractor ex = new android.media.MediaExtractor();
        try {
            ex.setDataSource(file.getAbsolutePath());
            int track = -1;
            for (int i = 0; i < ex.getTrackCount(); i++) {
                String mime = ex.getTrackFormat(i).getString(MediaFormat.KEY_MIME);
                if ("audio/mp4a-latm".equals(mime)) { track = i; break; }
            }
            if (track < 0) return null;
            MediaFormat f = ex.getTrackFormat(track);
            ex.selectTrack(track);
            java.util.ArrayList<long[]> frames = new java.util.ArrayList<>(); // {timeUs, bytes}
            long last = 0;
            while (true) {
                int size = (int) ex.getSampleSize();
                if (size < 0) break;
                last = ex.getSampleTime();
                frames.add(new long[]{last, size});
                ex.advance();
            }
            if (frames.isEmpty()) return null;
            long durationMs = f.containsKey(MediaFormat.KEY_DURATION) ? f.getLong(MediaFormat.KEY_DURATION) / 1000 : last / 1000;
            // levels: one per 100 ms, from bytes per frame, scaled to the loudest stretch
            int n = (int) Math.max(1, durationMs / 100);
            float[] levels = new float[n];
            for (long[] fr : frames) {
                int k = (int) Math.min(n - 1, fr[0] / 100_000);
                levels[k] += fr[1];
            }
            float max = 1;
            for (float v : levels) max = Math.max(max, v);
            float min = max;
            for (float v : levels) if (v > 0) min = Math.min(min, v);
            for (int i = 0; i < n; i++) levels[i] = levels[i] <= 0 ? 0 : Math.max(0f, Math.min(1f, (levels[i] - min * 0.8f) / (max - min * 0.8f)));
            int[] bars = new int[waveformBars];
            for (int b = 0; b < waveformBars; b++) {
                int from = b * n / waveformBars, to = Math.max(from + 1, (b + 1) * n / waveformBars);
                float peak = 0;
                for (int i = from; i < to && i < n; i++) peak = Math.max(peak, levels[i]);
                bars[b] = Math.round(peak * 100);
            }
            return new Result(file, durationMs, bars, levels);
        } catch (Throwable t) {
            return null;
        } finally {
            ex.release();
        }
    }

    public interface Callback {
        void onSuccess(Result result);
        void onError(Exception error);
    }

    /** Runs the conversion on a worker thread and reports back on the main thread. */
    public static void convertAsync(final Context context, final Uri source, final long maxDurationMs,
                                    final Callback callback) {
        final Context appContext = context.getApplicationContext();
        final Handler main = new Handler(Looper.getMainLooper());
        Thread worker = new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    long t0 = android.os.SystemClock.elapsedRealtime();
                    final Result r = convert(appContext, source, maxDurationMs, DEFAULT_WAVEFORM_BARS);
                    venista.app.diag.Diag.note("voice.convert", r.durationMs + " ms of audio in "
                            + (android.os.SystemClock.elapsedRealtime() - t0) + " ms, " + r.file.length() + " bytes");
                    main.post(new Runnable() {
                        @Override public void run() { callback.onSuccess(r); }
                    });
                } catch (final Exception e) {
                    main.post(new Runnable() {
                        @Override public void run() { callback.onError(e); }
                    });
                }
            }
        }, "ifl-voice-convert");
        worker.setPriority(Thread.MAX_PRIORITY - 1);
        worker.start();
    }

    public static Result convert(Context context, Uri source, long maxDurationMs, int waveformBars)
            throws IOException {
        File outDir = new File(context.getCacheDir(), "ifl_voice");
        if (!outDir.exists() && !outDir.mkdirs()) {
            throw new IOException("Cannot create " + outDir);
        }
        File outFile = new File(outDir, "ifl_voice_" + System.currentTimeMillis() + "_voice_message.mp4");

        MediaExtractor extractor = new MediaExtractor();
        MediaCodec decoder = null;
        MediaCodec encoder = null;
        MediaMuxer muxer = null;
        boolean muxerStarted = false;
        boolean success = false;

        try {
            extractor.setDataSource(context, source, null);

            int trackIndex = -1;
            MediaFormat inFormat = null;
            for (int i = 0; i < extractor.getTrackCount(); i++) {
                MediaFormat f = extractor.getTrackFormat(i);
                String mime = f.getString(MediaFormat.KEY_MIME);
                if (mime != null && mime.startsWith("audio/")) {
                    trackIndex = i;
                    inFormat = f;
                    break;
                }
            }
            if (trackIndex < 0) throw new IOException("No audio track found in file");
            extractor.selectTrack(trackIndex);

            decoder = MediaCodec.createDecoderByType(inFormat.getString(MediaFormat.KEY_MIME));
            decoder.configure(inFormat, null, null, 0);
            decoder.start();

            MediaFormat encFormat = MediaFormat.createAudioFormat(AAC, OUT_SAMPLE_RATE, 1);
            encFormat.setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC);
            encFormat.setInteger(MediaFormat.KEY_BIT_RATE, OUT_BITRATE);
            encFormat.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384);
            encoder = MediaCodec.createEncoderByType(AAC);
            encoder.configure(encFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
            encoder.start();

            muxer = new MediaMuxer(outFile.getAbsolutePath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);
            int muxTrack = -1;

            int inRate = inFormat.containsKey(MediaFormat.KEY_SAMPLE_RATE)
                    ? inFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE) : OUT_SAMPLE_RATE;
            int channels = inFormat.containsKey(MediaFormat.KEY_CHANNEL_COUNT)
                    ? inFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT) : 1;
            PcmUtils.Resampler resampler = new PcmUtils.Resampler(inRate, OUT_SAMPLE_RATE);
            PcmUtils.WaveformBuilder waveform = new PcmUtils.WaveformBuilder(OUT_SAMPLE_RATE);

            final long maxSamples = maxDurationMs <= 0 ? Long.MAX_VALUE : maxDurationMs * OUT_SAMPLE_RATE / 1000L;
            long samplesProduced = 0;   // mono output samples queued for the encoder
            long samplesToEncoder = 0;  // mono output samples already handed to the encoder

            ArrayDeque<short[]> pending = new ArrayDeque<>();
            int pendingOffset = 0;

            MediaCodec.BufferInfo decInfo = new MediaCodec.BufferInfo();
            MediaCodec.BufferInfo encInfo = new MediaCodec.BufferInfo();

            boolean extractorDone = false;
            boolean decoderDone = false;
            boolean encoderInputDone = false;
            boolean encoderDone = false;

            // Every stage is drained greedily on each pass, so the codecs never wait on us. When
            // nothing moved, the loop blocks briefly on the encoder output instead of spinning.
            while (!encoderDone) {
                boolean progressed = false;

                // 1) extractor -> decoder: every free input buffer
                while (!extractorDone) {
                    int inIdx = decoder.dequeueInputBuffer(0);
                    if (inIdx < 0) break;
                    progressed = true;
                    ByteBuffer buf = decoder.getInputBuffer(inIdx);
                    int n = buf == null ? -1 : extractor.readSampleData(buf, 0);
                    if (n < 0 || samplesProduced >= maxSamples) {
                        decoder.queueInputBuffer(inIdx, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                        extractorDone = true;
                    } else {
                        decoder.queueInputBuffer(inIdx, 0, n, extractor.getSampleTime(), 0);
                        extractor.advance();
                    }
                }

                // 2) decoder -> pending mono PCM, while the backlog stays small
                while (!decoderDone && pending.size() < 32) {
                    int outIdx = decoder.dequeueOutputBuffer(decInfo, 0);
                    if (outIdx == MediaCodec.INFO_TRY_AGAIN_LATER) break;
                    progressed = true;
                    if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        MediaFormat of = decoder.getOutputFormat();
                        int newRate = of.containsKey(MediaFormat.KEY_SAMPLE_RATE)
                                ? of.getInteger(MediaFormat.KEY_SAMPLE_RATE) : inRate;
                        int newCh = of.containsKey(MediaFormat.KEY_CHANNEL_COUNT)
                                ? of.getInteger(MediaFormat.KEY_CHANNEL_COUNT) : channels;
                        if (newRate != inRate) {
                            inRate = newRate;
                            resampler = new PcmUtils.Resampler(inRate, OUT_SAMPLE_RATE);
                        }
                        channels = newCh;
                        continue;
                    }
                    if (outIdx < 0) continue; // output buffers changed (old devices)
                    if (decInfo.size > 0) {
                        ByteBuffer ob = decoder.getOutputBuffer(outIdx);
                        ob.position(decInfo.offset);
                        ob.limit(decInfo.offset + decInfo.size);
                        ShortBuffer sb = ob.order(ByteOrder.nativeOrder()).asShortBuffer();
                        short[] interleaved = new short[sb.remaining()];
                        sb.get(interleaved);

                        short[] mono = new short[interleaved.length];
                        int monoN = PcmUtils.downmixToMono(interleaved, interleaved.length, channels, mono);
                        short[] res = new short[PcmUtils.Resampler.maxOutputSamples(monoN, inRate, OUT_SAMPLE_RATE)];
                        int resN = resampler.process(mono, monoN, res);

                        long room = maxSamples - samplesProduced;
                        if (resN > room) resN = (int) Math.max(0, room);
                        if (resN > 0) {
                            short[] chunk = new short[resN];
                            System.arraycopy(res, 0, chunk, 0, resN);
                            waveform.add(chunk, resN);
                            pending.add(chunk);
                            samplesProduced += resN;
                        }
                    }
                    boolean eos = (decInfo.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
                    decoder.releaseOutputBuffer(outIdx, false);
                    if (eos) decoderDone = true;
                    // enough audio for the requested length: stop decoding the rest of the file
                    if (samplesProduced >= maxSamples) decoderDone = true;
                }

                // 3) pending PCM -> encoder: every free input buffer
                while (!encoderInputDone && (!pending.isEmpty() || decoderDone)) {
                    int inIdx = encoder.dequeueInputBuffer(0);
                    if (inIdx < 0) break;
                    progressed = true;
                    ByteBuffer eb = encoder.getInputBuffer(inIdx);
                    eb.clear();
                    eb.order(ByteOrder.nativeOrder());
                    ShortBuffer view = eb.asShortBuffer();
                    int capShorts = view.remaining();
                    int written = 0;
                    while (written < capShorts && !pending.isEmpty()) {
                        short[] head = pending.peek();
                        int take = Math.min(head.length - pendingOffset, capShorts - written);
                        view.put(head, pendingOffset, take);
                        written += take;
                        pendingOffset += take;
                        if (pendingOffset >= head.length) {
                            pending.poll();
                            pendingOffset = 0;
                        }
                    }
                    long ptsUs = samplesToEncoder * 1_000_000L / OUT_SAMPLE_RATE;
                    if (written > 0) {
                        encoder.queueInputBuffer(inIdx, 0, written * 2, ptsUs, 0);
                        samplesToEncoder += written;
                    } else {
                        encoder.queueInputBuffer(inIdx, 0, 0, ptsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                        encoderInputDone = true;
                    }
                }

                // 4) encoder -> muxer: everything that is ready; wait a little only when idle
                while (!encoderDone) {
                    int encIdx = encoder.dequeueOutputBuffer(encInfo, progressed ? 0 : 3000);
                    if (encIdx == MediaCodec.INFO_TRY_AGAIN_LATER) break;
                    progressed = true;
                    if (encIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        if (muxerStarted) throw new IOException("Encoder format changed twice");
                        muxTrack = muxer.addTrack(encoder.getOutputFormat());
                        muxer.start();
                        muxerStarted = true;
                        continue;
                    }
                    if (encIdx < 0) continue;
                    ByteBuffer data = encoder.getOutputBuffer(encIdx);
                    if ((encInfo.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0) {
                        encInfo.size = 0;
                    }
                    if (encInfo.size > 0 && muxerStarted) {
                        data.position(encInfo.offset);
                        data.limit(encInfo.offset + encInfo.size);
                        muxer.writeSampleData(muxTrack, data, encInfo);
                    }
                    boolean eos = (encInfo.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
                    encoder.releaseOutputBuffer(encIdx, false);
                    if (eos) encoderDone = true;
                }
                if (Thread.interrupted()) throw new IOException("Conversion interrupted");
            }

            if (!muxerStarted || samplesToEncoder == 0) {
                throw new IOException("Nothing was encoded");
            }

            long durationMs = samplesToEncoder * 1000L / OUT_SAMPLE_RATE;
            float[] levels = waveform.buildLevels();
            Result result = new Result(outFile, durationMs, waveform.build(waveformBars), levels);
            success = true;
            return result;
        } finally {
            try { if (decoder != null) { decoder.stop(); } } catch (Exception ignored) { }
            try { if (decoder != null) { decoder.release(); } } catch (Exception ignored) { }
            try { if (encoder != null) { encoder.stop(); } } catch (Exception ignored) { }
            try { if (encoder != null) { encoder.release(); } } catch (Exception ignored) { }
            try { if (muxer != null && muxerStarted) { muxer.stop(); } } catch (Exception ignored) { }
            try { if (muxer != null) { muxer.release(); } } catch (Exception ignored) { }
            try { extractor.release(); } catch (Exception ignored) { }
            if (!success && outFile.exists()) {
                //noinspection ResultOfMethodCallIgnored
                outFile.delete();
            }
        }
    }
}
