/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.speech.utils;

import android.media.AudioFormat;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

public class FormatConverter {
    private static final int TARGET_SAMPLE_RATE = 16000;
    private static final int CHUNK_SAMPLES = 32000; // 2 seconds at 16 kHz

    public interface FloatChunkConsumer {
        void onChunk(float[] pcm, int length);
    }

    public static void decodeTo16kMonoFloat(String filePath, FloatChunkConsumer consumer) throws IOException {
        MediaExtractor extractor = new MediaExtractor();
        MediaCodec codec = null;
        try {
            extractor.setDataSource(filePath);
            int audioTrack = -1;
            MediaFormat format = null;
            int trackCount = extractor.getTrackCount();
            for (int i = 0; i < trackCount; i++) {
                MediaFormat trackFormat = extractor.getTrackFormat(i);
                String mime = trackFormat.getString(MediaFormat.KEY_MIME);
                if (mime != null && mime.startsWith("audio/")) {
                    audioTrack = i;
                    format = trackFormat;
                    break;
                }
            }
            if (audioTrack < 0 || format == null) {
                throw new IOException("No audio track found in " + filePath);
            }

            extractor.selectTrack(audioTrack);
            String mime = format.getString(MediaFormat.KEY_MIME);
            codec = MediaCodec.createDecoderByType(mime);
            codec.configure(format, null, null, 0);
            codec.start();

            MediaFormat outputFormat = codec.getOutputFormat();
            int sampleRate = getIntegerOrDefault(outputFormat, MediaFormat.KEY_SAMPLE_RATE,
                    getIntegerOrDefault(format, MediaFormat.KEY_SAMPLE_RATE, 48000));
            int channelCount = Math.max(1, getIntegerOrDefault(outputFormat, MediaFormat.KEY_CHANNEL_COUNT,
                    getIntegerOrDefault(format, MediaFormat.KEY_CHANNEL_COUNT, 1)));
            int pcmEncoding = getIntegerOrDefault(outputFormat, MediaFormat.KEY_PCM_ENCODING, AudioFormat.ENCODING_PCM_16BIT);

            StreamingResampler resampler = new StreamingResampler(sampleRate, TARGET_SAMPLE_RATE, consumer);
            MediaCodec.BufferInfo bufferInfo = new MediaCodec.BufferInfo();
            boolean inputDone = false;
            boolean outputDone = false;
            float[] monoScratch = new float[0];

            while (!outputDone) {
                if (!inputDone) {
                    int inIndex = codec.dequeueInputBuffer(10000);
                    if (inIndex >= 0) {
                        ByteBuffer inputBuffer = codec.getInputBuffer(inIndex);
                        int sampleSize = inputBuffer == null ? -1 : extractor.readSampleData(inputBuffer, 0);
                        if (sampleSize < 0) {
                            codec.queueInputBuffer(inIndex, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            inputDone = true;
                        } else {
                            long pts = extractor.getSampleTime();
                            codec.queueInputBuffer(inIndex, 0, sampleSize, pts, 0);
                            extractor.advance();
                        }
                    }
                }

                int outIndex = codec.dequeueOutputBuffer(bufferInfo, 10000);
                if (outIndex >= 0) {
                    if (bufferInfo.size > 0) {
                        ByteBuffer outBuffer = codec.getOutputBuffer(outIndex);
                        if (outBuffer != null) {
                            outBuffer.position(bufferInfo.offset);
                            outBuffer.limit(bufferInfo.offset + bufferInfo.size);
                            outBuffer.order(ByteOrder.LITTLE_ENDIAN);

                            boolean isFloat = pcmEncoding == AudioFormat.ENCODING_PCM_FLOAT;
                            int bytesPerSample = isFloat ? 4 : 2;
                            int frameBytes = bytesPerSample * channelCount;
                            int frameCount = bufferInfo.size / frameBytes;

                            if (frameCount > 0) {
                                if (monoScratch.length < frameCount) {
                                    monoScratch = new float[frameCount];
                                }
                                if (isFloat) {
                                    for (int i = 0; i < frameCount; i++) {
                                        float sum = 0f;
                                        for (int c = 0; c < channelCount; c++) {
                                            sum += outBuffer.getFloat();
                                        }
                                        monoScratch[i] = sum / channelCount;
                                    }
                                } else {
                                    for (int i = 0; i < frameCount; i++) {
                                        float sum = 0f;
                                        for (int c = 0; c < channelCount; c++) {
                                            sum += outBuffer.getShort() / 32768.0f;
                                        }
                                        monoScratch[i] = sum / channelCount;
                                    }
                                }
                                resampler.push(monoScratch, frameCount);
                            }
                        }
                    }
                    codec.releaseOutputBuffer(outIndex, false);
                    if ((bufferInfo.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        outputDone = true;
                    }
                } else if (outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    MediaFormat newFormat = codec.getOutputFormat();
                    int newRate = getIntegerOrDefault(newFormat, MediaFormat.KEY_SAMPLE_RATE, sampleRate);
                    channelCount = Math.max(1, getIntegerOrDefault(newFormat, MediaFormat.KEY_CHANNEL_COUNT, channelCount));
                    pcmEncoding = getIntegerOrDefault(newFormat, MediaFormat.KEY_PCM_ENCODING, pcmEncoding);
                    if (newRate != sampleRate) {
                        resampler.flush();
                        sampleRate = newRate;
                        resampler = new StreamingResampler(sampleRate, TARGET_SAMPLE_RATE, consumer);
                    }
                }
            }

            resampler.flush();
        } finally {
            if (codec != null) {
                try {
                    codec.stop();
                } catch (Exception ignored) {
                }
                try {
                    codec.release();
                } catch (Exception ignored) {
                }
            }
            extractor.release();
        }
    }

    private static int getIntegerOrDefault(MediaFormat format, String key, int defaultValue) {
        if (format != null && format.containsKey(key)) {
            return format.getInteger(key);
        }
        return defaultValue;
    }

    private static final class StreamingResampler {
        private final int fromRate;
        private final int toRate;
        private final double step;
        private final FloatChunkConsumer consumer;
        private final float[] outBuf = new float[CHUNK_SAMPLES];
        private int outLen;
        private double srcPos;
        private float prevSample;

        StreamingResampler(int fromRate, int toRate, FloatChunkConsumer consumer) {
            this.fromRate = fromRate;
            this.toRate = toRate;
            this.step = (double) fromRate / (double) toRate;
            this.consumer = consumer;
        }

        void push(float[] in, int length) {
            if (length <= 0) {
                return;
            }
            if (fromRate == toRate) {
                int offset = 0;
                while (offset < length) {
                    int copy = Math.min(length - offset, CHUNK_SAMPLES - outLen);
                    System.arraycopy(in, offset, outBuf, outLen, copy);
                    outLen += copy;
                    offset += copy;
                    if (outLen == CHUNK_SAMPLES) {
                        consumer.onChunk(outBuf, outLen);
                        outLen = 0;
                    }
                }
                return;
            }

            while (srcPos < length - 1) {
                float sample;
                if (srcPos < 0.0) {
                    double frac = srcPos + 1.0;
                    sample = (float) (prevSample * (1.0 - frac) + in[0] * frac);
                } else {
                    int i0 = (int) srcPos;
                    double frac = srcPos - i0;
                    sample = (float) (in[i0] * (1.0 - frac) + in[i0 + 1] * frac);
                }
                outBuf[outLen++] = sample;
                if (outLen == CHUNK_SAMPLES) {
                    consumer.onChunk(outBuf, outLen);
                    outLen = 0;
                }
                srcPos += step;
            }

            prevSample = in[length - 1];
            srcPos -= length;
        }

        void flush() {
            if (outLen > 0) {
                consumer.onChunk(outBuf, outLen);
                outLen = 0;
            }
        }
    }
}
