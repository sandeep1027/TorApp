package com.torapp.player

import android.content.Context
import android.os.Looper
import androidx.media3.common.Format
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.text.SubtitleDecoderFactory
import androidx.media3.exoplayer.text.TextOutput
import androidx.media3.exoplayer.text.TextRenderer
import androidx.media3.extractor.text.SubtitleDecoder
import androidx.media3.extractor.text.SubtitleInputBuffer
import androidx.media3.extractor.text.SubtitleOutputBuffer
import java.util.concurrent.atomic.AtomicLong

@UnstableApi
class OffsetRenderersFactory(
    context: Context,
    private val offsetUs: () -> Long,
) : DefaultRenderersFactory(context) {
    override fun buildTextRenderers(
        context: Context,
        output: TextOutput,
        outputLooper: Looper,
        extensionRendererMode: Int,
        out: ArrayList<Renderer>,
    ) {
        out.add(TextRenderer(output, outputLooper, OffsetSubtitleDecoderFactory(offsetUs)))
    }
}

/**
 * Wraps every subtitle decoder and shifts cue/event timestamps by a live
 * offset. This applies to embedded text tracks and sidecar SRT/VTT/SSA files.
 */
@UnstableApi
class OffsetSubtitleDecoderFactory(
    private val offsetUs: () -> Long,
    private val delegate: SubtitleDecoderFactory = SubtitleDecoderFactory.DEFAULT,
) : SubtitleDecoderFactory {
    override fun supportsFormat(format: Format): Boolean = delegate.supportsFormat(format)

    override fun createDecoder(format: Format): SubtitleDecoder =
        OffsetSubtitleDecoder(delegate.createDecoder(format), offsetUs)
}

@UnstableApi
private class OffsetSubtitleDecoder(
    private val delegate: SubtitleDecoder,
    private val offsetUs: () -> Long,
) : SubtitleDecoder {
    override fun getName(): String = delegate.name

    override fun setOutputStartTimeUs(timeUs: Long) = delegate.setOutputStartTimeUs(timeUs)

    override fun dequeueInputBuffer(): SubtitleInputBuffer? = delegate.dequeueInputBuffer()

    override fun queueInputBuffer(inputBuffer: SubtitleInputBuffer) =
        delegate.queueInputBuffer(inputBuffer)

    override fun dequeueOutputBuffer(): SubtitleOutputBuffer? =
        delegate.dequeueOutputBuffer()?.let { buffer ->
            if (offsetUs() == 0L) buffer else ShiftedSubtitleOutputBuffer(buffer, offsetUs())
        }

    override fun flush() = delegate.flush()

    override fun release() = delegate.release()

    override fun setPositionUs(positionUs: Long) = delegate.setPositionUs(positionUs)
}

@UnstableApi
private class ShiftedSubtitleOutputBuffer(
    private val delegate: SubtitleOutputBuffer,
    private val offsetUs: Long,
) : SubtitleOutputBuffer() {
    init {
        timeUs = delegate.timeUs + offsetUs
        skippedOutputBufferCount = delegate.skippedOutputBufferCount
        shouldBeSkipped = delegate.shouldBeSkipped
    }

    override fun getEventTimeCount(): Int = delegate.eventTimeCount

    override fun getEventTime(index: Int): Long = delegate.getEventTime(index) + offsetUs

    override fun getNextEventTimeIndex(timeUs: Long): Int =
        delegate.getNextEventTimeIndex(timeUs - offsetUs)

    override fun getCues(timeUs: Long) = delegate.getCues(timeUs - offsetUs)

    override fun clear() {
        delegate.clear()
        super.clear()
    }

    override fun release() = delegate.release()
}

/** Mutable holder so the decoder wrapper sees UI changes without rebuilding the player. */
class SubtitleOffsetState {
    private val offset = AtomicLong(0L)

    fun setMillis(millis: Int) {
        offset.set(millis * 1_000L)
    }

    fun micros(): Long = offset.get()
}
