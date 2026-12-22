package app.m3uvod

import android.app.ActivityManager
import android.content.Context
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy

enum class Mode { VOD, LIVE, MULTI }

fun isLowEnd(ctx: Context): Boolean {
    val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
    return am.isLowRamDevice || am.memoryClass < 128
}

fun mediaItemFor(e: Entry): MediaItem {
    val u = e.url.substringBefore('?').lowercase()
    val mime = when {
        u.endsWith(".m3u8") -> MimeTypes.APPLICATION_M3U8
        u.endsWith(".mp4") || u.endsWith(".m4v") -> MimeTypes.VIDEO_MP4
        u.endsWith(".mkv") -> MimeTypes.VIDEO_MATROSKA
        u.endsWith(".webm") -> MimeTypes.VIDEO_WEBM
        e.kind == Kind.LIVE && !u.endsWith(".ts") -> MimeTypes.APPLICATION_M3U8
        else -> null
    }
    return MediaItem.Builder().setUri(e.url).apply { if (mime != null) setMimeType(mime) }.build()
}

/**
 * Player con buffer tarato per evitare blocchi: finestra di buffer ampia (adattata alla RAM del dispositivo),
 * ripartenza dopo rebuffering solo con qualche secondo accumulato, timeout di rete generosi,
 * molti tentativi sui segmenti, fallback del decoder e, in multi-visione, video limitato a SD.
 */
fun buildPlayer(ctx: Context, mode: Mode): ExoPlayer {
    val low = isLowEnd(ctx)
    val http = DefaultHttpDataSource.Factory()
        .setConnectTimeoutMs(15_000).setReadTimeoutMs(20_000)
        .setAllowCrossProtocolRedirects(true)
        .setUserAgent("Mozilla/5.0 (Linux; Android) M3UVodPlayer")
    val (minMs, maxMs, startMs, rebufMs, bytes) = when (mode) {
        Mode.VOD -> if (low) Buf(20_000, 40_000, 2_000, 5_000, 24) else Buf(30_000, 90_000, 2_500, 6_000, 64)
        Mode.LIVE -> if (low) Buf(12_000, 30_000, 2_000, 4_000, 16) else Buf(20_000, 50_000, 2_500, 5_000, 32)
        Mode.MULTI -> Buf(8_000, 16_000, 1_500, 3_000, 8)
    }
    val load = DefaultLoadControl.Builder()
        .setBufferDurationsMs(minMs, maxMs, startMs, rebufMs)
        .setTargetBufferBytes(bytes * 1024 * 1024)
        .setPrioritizeTimeOverSizeThresholds(false)
        .setBackBuffer(if (mode == Mode.VOD && !low) 30_000 else 0, false)
        .build()
    val selector = DefaultTrackSelector(ctx).apply {
        parameters = buildUponParameters().apply {
            if (mode == Mode.MULTI || low) setMaxVideoSizeSd()
        }.build()
    }
    val sources = DefaultMediaSourceFactory(DefaultDataSource.Factory(ctx, http))
        .setLoadErrorHandlingPolicy(DefaultLoadErrorHandlingPolicy(6))
    return ExoPlayer.Builder(ctx)
        .setRenderersFactory(DefaultRenderersFactory(ctx).setEnableDecoderFallback(true))
        .setLoadControl(load)
        .setTrackSelector(selector)
        .setMediaSourceFactory(sources)
        .setAudioAttributes(AudioAttributes.Builder().setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).setUsage(C.USAGE_MEDIA).build(), mode != Mode.MULTI)
        .setHandleAudioBecomingNoisy(true)
        .build()
}

private data class Buf(val min: Int, val max: Int, val start: Int, val rebuf: Int, val mb: Int)
private operator fun Buf.component1() = min
private operator fun Buf.component2() = max
private operator fun Buf.component3() = start
private operator fun Buf.component4() = rebuf
private operator fun Buf.component5() = mb
