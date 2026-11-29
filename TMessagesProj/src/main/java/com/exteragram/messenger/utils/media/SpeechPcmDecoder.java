/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.utils.media;

import android.media.AudioFormat;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;

import androidx.annotation.NonNull;

import org.telegram.ui.Dictation.DictationAudio;

import java.io.FileInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;

public final class SpeechPcmDecoder {

    private static final int SAMPLE_RATE = DictationAudio.SAMPLE_RATE;

    private static final long DEQUEUE_TIMEOUT_US = 10_000;
    private static final int MAX_IDLE_POLLS = 500;

    private SpeechPcmDecoder() {
    }

    public static boolean isOgg(@NonNull String path) {
        try (FileInputStream in = new FileInputStream(path)) {
            final byte[] magic = new byte[4];
            return in.read(magic) == 4 && magic[0] == 'O' && magic[1] == 'g' && magic[2] == 'g' && magic[3] == 'S';
        } catch (IOException e) {
            return false;
        }
    }

    @NonNull
    public static float[] decode(@NonNull String path, long maxBytes) throws IOException {
        final MediaExtractor extractor = new MediaExtractor();
        MediaCodec codec = null;
        try {
            extractor.setDataSource(path);
            MediaFormat format = null;
            for (int i = 0; i < extractor.getTrackCount(); i++) {
                final MediaFormat trackFormat = extractor.getTrackFormat(i);
                final String mime = trackFormat.getString(MediaFormat.KEY_MIME);
                if (mime != null && mime.startsWith("audio/")) {
                    extractor.selectTrack(i);
                    format = trackFormat;
                    break;
                }
            }
            if (format == null) {
                throw new IOException("no audio track");
            }

            codec = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME));
            codec.configure(format, null, null, 0);
            codec.start();

            final long maxSamples = maxBytes / 4;
            final long durationUs = format.containsKey(MediaFormat.KEY_DURATION) ? format.getLong(MediaFormat.KEY_DURATION) : 0;
            final Output output = new Output(Math.min(maxSamples, durationUs * SAMPLE_RATE / 1_000_000L + SAMPLE_RATE), maxSamples);

            final MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            boolean inputDone = false;
            boolean formatKnown = false;
            int idlePolls = 0;
            while (true) {
                boolean progressed = false;
                if (!inputDone) {
                    final int inputIndex = codec.dequeueInputBuffer(DEQUEUE_TIMEOUT_US);
                    if (inputIndex >= 0) {
                        final ByteBuffer input = codec.getInputBuffer(inputIndex);
                        final int size = input == null ? -1 : extractor.readSampleData(input, 0);
                        if (size < 0) {
                            codec.queueInputBuffer(inputIndex, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            inputDone = true;
                        } else {
                            codec.queueInputBuffer(inputIndex, 0, size, extractor.getSampleTime(), 0);
                            extractor.advance();
                        }
                        progressed = true;
                    }
                }

                final int outputIndex = codec.dequeueOutputBuffer(info, DEQUEUE_TIMEOUT_US);
                if (outputIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    output.setFormat(codec.getOutputFormat());
                    formatKnown = true;
                    progressed = true;
                } else if (outputIndex >= 0) {
                    final ByteBuffer buffer = codec.getOutputBuffer(outputIndex);
                    if (buffer != null && info.size > 0) {
                        if (!formatKnown) {
                            output.setFormat(codec.getOutputFormat());
                            formatKnown = true;
                        }
                        buffer.position(info.offset);
                        buffer.limit(info.offset + info.size);
                        output.write(buffer.order(ByteOrder.nativeOrder()));
                    }
                    codec.releaseOutputBuffer(outputIndex, false);
                    if ((info.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        break;
                    }
                    progressed = true;
                }

                if (progressed) {
                    idlePolls = 0;
                } else if (++idlePolls > MAX_IDLE_POLLS) {
                    if (inputDone) {
                        break;
                    }
                    throw new IOException("decoder stalled");
                }
            }
            return output.toArray();
        } finally {
            if (codec != null) {
                try {
                    codec.stop();
                } catch (Exception ignore) {

                }
                codec.release();
            }
            extractor.release();
        }
    }

    private static final class Output {

        private final long maxSamples;
        private float[] samples;
        private int count;

        private int channels = 1;
        private int encoding = AudioFormat.ENCODING_PCM_16BIT;
        private double step = 1.0;

        private double windowSum;
        private double windowFilled;
        private float previous;
        private double position;
        private boolean started;

        Output(long capacity, long maxSamples) {
            this.maxSamples = maxSamples;
            samples = new float[(int) Math.max(SAMPLE_RATE, Math.min(capacity, Integer.MAX_VALUE - 8))];
        }

        void setFormat(MediaFormat format) throws IOException {
            final int sampleRate = format.containsKey(MediaFormat.KEY_SAMPLE_RATE) ? format.getInteger(MediaFormat.KEY_SAMPLE_RATE) : 0;
            final int channelCount = format.containsKey(MediaFormat.KEY_CHANNEL_COUNT) ? format.getInteger(MediaFormat.KEY_CHANNEL_COUNT) : 0;
            if (sampleRate <= 0 || channelCount <= 0) {
                throw new IOException("bad audio format " + format);
            }
            final int pcmEncoding = format.containsKey(MediaFormat.KEY_PCM_ENCODING) ? format.getInteger(MediaFormat.KEY_PCM_ENCODING) : AudioFormat.ENCODING_PCM_16BIT;
            if (pcmEncoding != AudioFormat.ENCODING_PCM_16BIT && pcmEncoding != AudioFormat.ENCODING_PCM_FLOAT) {
                throw new IOException("unsupported pcm encoding " + pcmEncoding);
            }
            final double newStep = sampleRate / (double) SAMPLE_RATE;
            if (newStep != step) {
                windowSum = 0;
                windowFilled = 0;
                position = 0;
                started = false;
            }
            step = newStep;
            channels = channelCount;
            encoding = pcmEncoding;
        }

        void write(ByteBuffer buffer) throws IOException {
            final int frameSize = channels * (encoding == AudioFormat.ENCODING_PCM_FLOAT ? 4 : 2);
            final int frames = buffer.remaining() / frameSize;
            for (int frame = 0; frame < frames; frame++) {
                float mono = 0;
                if (encoding == AudioFormat.ENCODING_PCM_FLOAT) {
                    for (int channel = 0; channel < channels; channel++) {
                        mono += buffer.getFloat();
                    }
                } else {
                    for (int channel = 0; channel < channels; channel++) {
                        mono += buffer.getShort() / 32768f;
                    }
                }
                push(mono / channels);
            }
        }

        private void push(float sample) throws IOException {
            if (step >= 1.0) {
                double remaining = 1.0;
                while (windowFilled + remaining >= step) {
                    final double part = step - windowFilled;
                    add((float) ((windowSum + sample * part) / step));
                    windowSum = 0;
                    windowFilled = 0;
                    remaining -= part;
                }
                windowSum += sample * remaining;
                windowFilled += remaining;
            } else {
                if (!started) {
                    started = true;
                    previous = sample;
                }
                while (position < 1.0) {
                    add((float) (previous + (sample - previous) * position));
                    position += step;
                }
                position -= 1.0;
                previous = sample;
            }
        }

        private void add(float sample) throws IOException {
            if (count >= maxSamples) {
                throw new IOException("audio is too long");
            }
            if (count == samples.length) {
                samples = Arrays.copyOf(samples, (int) Math.min(Math.min(maxSamples, Integer.MAX_VALUE - 8), samples.length + (long) (samples.length >> 1) + SAMPLE_RATE));
            }
            samples[count++] = sample;
        }

        float[] toArray() throws IOException {
            if (count == 0) {
                throw new IOException("no audio decoded");
            }
            return count == samples.length ? samples : Arrays.copyOf(samples, count);
        }
    }
}
