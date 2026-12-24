package com.example.media

import android.content.Context
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Build
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Records voice messages strictly to a short-lived private cache file and returns its bytes
 * so they can be encrypted directly into EncryptedMediaVault and the plaintext deleted immediately.
 */
@Singleton
class VoiceNoteManager @Inject constructor(
    @ApplicationContext private val context: Context
) {
    private var recorder: MediaRecorder? = null
    private var tempRecordFile: File? = null
    private var startedAtMs: Long = 0L

    private var player: MediaPlayer? = null
    private var tempPlayFile: File? = null

    fun startRecording(): Boolean {
        stopRecordingBytes()
        return try {
            val file = File(context.cacheDir, "vn_${UUID.randomUUID()}.m4a")
            val r = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(context)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }
            r.setAudioSource(MediaRecorder.AudioSource.MIC)
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            r.setAudioEncodingBitRate(32_000)
            r.setAudioSamplingRate(16_000)
            r.setOutputFile(file.absolutePath)
            r.prepare()
            r.start()
            recorder = r
            tempRecordFile = file
            startedAtMs = System.currentTimeMillis()
            true
        } catch (_: Exception) {
            tempRecordFile?.delete()
            tempRecordFile = null
            recorder = null
            false
        }
    }

    fun stopRecordingBytes(): Pair<ByteArray, Long>? {
        val r = recorder ?: return null
        val file = tempRecordFile
        val duration = (System.currentTimeMillis() - startedAtMs).coerceAtLeast(300L)
        return try {
            r.stop()
            r.release()
            recorder = null
            val bytes = file?.takeIf { it.exists() }?.readBytes()
            file?.delete()
            tempRecordFile = null
            if (bytes != null && bytes.isNotEmpty()) bytes to duration else null
        } catch (_: Exception) {
            runCatching { r.release() }
            recorder = null
            file?.delete()
            tempRecordFile = null
            null
        }
    }

    fun cancelRecording() {
        runCatching { recorder?.stop() }
        runCatching { recorder?.release() }
        recorder = null
        tempRecordFile?.delete()
        tempRecordFile = null
    }

    fun playDecryptedBytes(
        bytes: ByteArray,
        playbackSpeed: Float = 1.0f,
        onComplete: () -> Unit
    ) {
        stopPlayback()
        try {
            val file = File(context.cacheDir, "play_${UUID.randomUUID()}.m4a")
            file.writeBytes(bytes)
            tempPlayFile = file
            player = MediaPlayer().apply {
                setDataSource(file.absolutePath)
                setOnCompletionListener {
                    stopPlayback()
                    onComplete()
                }
                prepare()
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && playbackSpeed != 1.0f) {
                    runCatching {
                        playbackParams = playbackParams.setSpeed(playbackSpeed.coerceIn(0.75f, 2.5f))
                    }
                }
                start()
            }
        } catch (_: Exception) {
            stopPlayback()
            onComplete()
        }
    }

    fun setPlaybackSpeed(speed: Float) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            player?.let { p ->
                runCatching {
                    p.playbackParams = p.playbackParams.setSpeed(speed.coerceIn(0.75f, 2.5f))
                }
            }
        }
    }

    fun stopPlayback() {
        runCatching { player?.stop() }
        runCatching { player?.release() }
        player = null
        tempPlayFile?.delete()
        tempPlayFile = null
    }
}
