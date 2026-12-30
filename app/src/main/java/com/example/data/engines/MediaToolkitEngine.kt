package com.example.data.engines

import android.graphics.Bitmap
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import kotlin.coroutines.coroutineContext

data class MediaCodecReport(
    val durationMs: Long,
    val width: Int,
    val height: Int,
    val bitrateBps: Int,
    val videoMime: String?,
    val audioMime: String?,
    val frameRate: String?,
    val sampleRate: String?
)

/**
 * Pure Android SDK lossless Video/Audio Trimmer (stream-copy MediaExtractor + MediaMuxer),
 * deep codec inspector, and PNG frame grabber — zero FFmpeg bloat.
 */
class MediaToolkitEngine {

    suspend fun inspect(filePath: String): Result<MediaCodecReport> = withContext(Dispatchers.IO) {
        runCatching {
            val retriever = MediaMetadataRetriever()
            var durationMs = 0L
            var width = 0
            var height = 0
            var bitrate = 0
            try {
                retriever.setDataSource(filePath)
                durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
                height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
                bitrate = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toIntOrNull() ?: 0
            } finally {
                runCatching { retriever.release() }
            }

            var vMime: String? = null
            var aMime: String? = null
            var fps: String? = null
            var sampleRate: String? = null
            val extractor = MediaExtractor()
            try {
                extractor.setDataSource(filePath)
                for (i in 0 until extractor.trackCount) {
                    val fmt = extractor.getTrackFormat(i)
                    val mime = fmt.getString(MediaFormat.KEY_MIME) ?: continue
                    if (mime.startsWith("video/") && vMime == null) {
                        vMime = mime
                        if (fmt.containsKey(MediaFormat.KEY_FRAME_RATE)) {
                            fps = "${fmt.getInteger(MediaFormat.KEY_FRAME_RATE)} fps"
                        }
                    } else if (mime.startsWith("audio/") && aMime == null) {
                        aMime = mime
                        if (fmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                            sampleRate = "${fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)} Hz"
                        }
                    }
                }
            } finally {
                runCatching { extractor.release() }
            }

            MediaCodecReport(durationMs, width, height, bitrate, vMime, aMime, fps, sampleRate)
        }
    }

    suspend fun grabFrameAsPng(filePath: String, timestampMs: Long, outputPngPath: String): Result<File> =
        withContext(Dispatchers.IO) {
            runCatching {
                val retriever = MediaMetadataRetriever()
                val bmp: Bitmap?
                try {
                    retriever.setDataSource(filePath)
                    bmp = retriever.getFrameAtTime(timestampMs * 1000L, MediaMetadataRetriever.OPTION_CLOSEST)
                        ?: error("Could not decode frame at ${timestampMs}ms")
                } finally {
                    runCatching { retriever.release() }
                }
                val out = File(outputPngPath)
                out.parentFile?.mkdirs()
                try {
                    FileOutputStream(out).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
                } finally {
                    bmp.recycle()
                }
                out
            }
        }

    /**
     * Near-instant lossless stream-copy trim for MP4/M4A/AAC clips.
     */
    suspend fun trimLossless(
        inputPath: String,
        outputPath: String,
        startMs: Long,
        endMs: Long
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            if (endMs <= startMs) error("End time must be after start time")
            val outFile = File(outputPath)
            outFile.parentFile?.mkdirs()

            val extractor = MediaExtractor()
            var muxer: MediaMuxer? = null
            try {
                extractor.setDataSource(inputPath)
                val trackCount = extractor.trackCount
                if (trackCount <= 0) error("No media tracks found")

                muxer = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
                val indexMap = HashMap<Int, Int>(trackCount)
                var maxBufferSize = 256 * 1024

                for (i in 0 until trackCount) {
                    val format = extractor.getTrackFormat(i)
                    val mime = format.getString(MediaFormat.KEY_MIME) ?: continue
                    if (mime.startsWith("video/") || mime.startsWith("audio/")) {
                        extractor.selectTrack(i)
                        val dstIndex = muxer.addTrack(format)
                        indexMap[i] = dstIndex
                        if (format.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) {
                            maxBufferSize = maxOf(maxBufferSize, format.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE))
                        }
                    }
                }
                if (indexMap.isEmpty()) error("No supported video/audio tracks")

                val startUs = startMs * 1000L
                val endUs = endMs * 1000L
                extractor.seekTo(startUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC)

                val dstBuf = ByteBuffer.allocate(maxBufferSize.coerceAtMost(2 * 1024 * 1024))
                val bufferInfo = MediaCodec.BufferInfo()
                muxer.start()

                while (true) {
                    coroutineContext.ensureActive()
                    bufferInfo.offset = 0
                    bufferInfo.size = extractor.readSampleData(dstBuf, 0)
                    if (bufferInfo.size < 0) break
                    val sampleTime = extractor.sampleTime
                    if (sampleTime > endUs) break
                    if (sampleTime >= startUs) {
                        bufferInfo.presentationTimeUs = sampleTime - startUs
                        bufferInfo.flags = if ((extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0) {
                            MediaCodec.BUFFER_FLAG_KEY_FRAME
                        } else 0
                        val srcTrack = extractor.sampleTrackIndex
                        indexMap[srcTrack]?.let { dstTrack ->
                            muxer.writeSampleData(dstTrack, dstBuf, bufferInfo)
                        }
                    }
                    extractor.advance()
                }
                muxer.stop()
                outFile
            } finally {
                runCatching { muxer?.release() }
                runCatching { extractor.release() }
            }
        }
    }
}
