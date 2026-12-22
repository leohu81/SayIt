package tw.jackle.sayit.core.audio

import android.content.Context
import android.os.Build
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import java.util.Locale
import tw.jackle.sayit.core.text.TranscriptLanguage

/**
 * 建立「離線優先」的語音辨識器，供長按「開始說話／短語」的純本地聽寫使用。
 *
 * - Android 12+ 且裝置支援離線自由聽寫：用 [SpeechRecognizer.createOnDeviceSpeechRecognizer]，
 *   音訊留在裝置、不經 Groq、不經 AI 修飾。
 * - 否則：回落 [SpeechRecognizer.createSpeechRecognizer]（系統通用辨識器，可能走網路）。
 *
 * `createOnDeviceSpeechRecognizer` 與 `isOnDeviceLanguageModel` 都是 API 31，
 * 專案 minSdk 是 26，故以反射呼叫，讓低版本也能編譯、執行。
 */
class OfflineSpeechRecognizer(
    context: Context,
    language: TranscriptLanguage,
) {
    val recognizer: SpeechRecognizer
    /** 用的是真離線模型（false 代表已回落系統通用辨識器，可能走網路）。 */
    val usedOnDevice: Boolean

    init {
        val onDevice = canUseOnDevice()
        recognizer = if (onDevice) createOnDevice(context) else SpeechRecognizer.createSpeechRecognizer(context)
        usedOnDevice = onDevice
    }

    companion object {
        private val S = Build.VERSION_CODES.S

        /** 僅在 Android 12+ 且系統支援離線自由聽寫時啟用。 */
        private fun canUseOnDevice(): Boolean {
            if (Build.VERSION.SDK_INT < S) return false
            return runCatching {
                val cls = Class.forName("android.speech.SpeechRecognizer")
                val m = cls.getMethod("isOnDeviceLanguageModel", String::class.java)
                (m.invoke(null, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM) as? Boolean) ?: false
            }.getOrDefault(false)
        }

        private fun createOnDevice(context: Context): SpeechRecognizer {
            if (Build.VERSION.SDK_INT < S) return SpeechRecognizer.createSpeechRecognizer(context)
            return runCatching {
                val cls = Class.forName("android.speech.SpeechRecognizer")
                val m = cls.getMethod("createOnDeviceSpeechRecognizer", Context::class.java)
                m.invoke(null, context) as SpeechRecognizer
            }.getOrDefault(SpeechRecognizer.createSpeechRecognizer(context))
        }

        /** 送進辨識 intent 的語言 tag。 */
        fun languageTag(language: TranscriptLanguage): String = when (language) {
            TranscriptLanguage.AUTO -> Locale.getDefault().toString()
            TranscriptLanguage.ZH_TW -> "zh-TW"
            TranscriptLanguage.ZH_CN -> "zh-CN"
            TranscriptLanguage.YUE -> "zh-yue"
            TranscriptLanguage.EN -> "en"
            TranscriptLanguage.JA -> "ja"
            TranscriptLanguage.KO -> "ko"
        }
    }
}
