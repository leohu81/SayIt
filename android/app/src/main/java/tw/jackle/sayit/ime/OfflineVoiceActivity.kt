package tw.jackle.sayit.ime

import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.Manifest
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.widget.Toast
import tw.jackle.sayit.SayItApplication
import tw.jackle.sayit.core.audio.OfflineSpeechRecognizer
import tw.jackle.sayit.core.text.SnippetMatcher
import tw.jackle.sayit.core.text.TranscriptLanguage

/**
 * 於前景運行的透明語音聆聽 Activity。
 * 完整處理 SpeechRecognizer 的生命週期清理與錯誤碼（如 code 11 太頻繁、code 12 語言不支援），
 * 自動降級與重試，確保聆聽體驗流暢穩定。
 */
class OfflineVoiceActivity : Activity() {
    private var speechRecognizer: SpeechRecognizer? = null
    private var isSnippet = false
    private val mainHandler = Handler(Looper.getMainLooper())

    companion object {
        var pendingTextResult: String? = null
        private const val PERMISSION_REQUEST_CODE = 100
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        isSnippet = intent.getBooleanExtra("is_snippet", false)

        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), PERMISSION_REQUEST_CODE)
            return
        }

        startRecognition(preferOffline = true)
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == PERMISSION_REQUEST_CODE) {
            if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                startRecognition(preferOffline = true)
            } else {
                Toast.makeText(this, "需要麥克風權限才能進行聽寫", Toast.LENGTH_SHORT).show()
                finish()
            }
        }
    }

    private fun startRecognition(preferOffline: Boolean) {
        if (preferOffline) {
            Toast.makeText(this, "請說話...", Toast.LENGTH_SHORT).show()
        }

        runCatching {
            speechRecognizer?.stopListening()
            speechRecognizer?.destroy()
        }
        speechRecognizer = null

        val app = application as SayItApplication
        val prefLang = app.preferences.transcriptLanguage
        val langTag = if (prefLang == TranscriptLanguage.AUTO || prefLang == TranscriptLanguage.ZH_TW) {
            "zh-TW"
        } else {
            OfflineSpeechRecognizer.languageTag(prefLang)
        }

        speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this)

        val listener = object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onPartialResults(partialResults: Bundle?) {}

            override fun onResults(results: Bundle?) {
                val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                val spoken = matches?.firstOrNull()?.trim()
                if (spoken.isNullOrEmpty()) {
                    Toast.makeText(this@OfflineVoiceActivity, "沒有聽懂，請再試一次", Toast.LENGTH_SHORT).show()
                    finish()
                    return
                }

                if (isSnippet) {
                    val snippets = app.snippetStore.list()
                    val converted = app.openCc.convert(spoken)
                    val hit = SnippetMatcher.match(converted, snippets)
                    if (hit == null) {
                        Toast.makeText(this@OfflineVoiceActivity, "找不到短語：「${converted.trim()}」", Toast.LENGTH_SHORT).show()
                    } else {
                        pendingTextResult = hit.content
                    }
                } else {
                    pendingTextResult = spoken
                }
                finish()
            }

            override fun onError(error: Int) {
                // Code 11 (TOO_MANY_REQUESTS) 或 Code 12 (LANGUAGE_NOT_SUPPORTED) 自動延遲重試
                if (error == 11 || error == 12 || error == SpeechRecognizer.ERROR_NETWORK) {
                    runCatching {
                        speechRecognizer?.stopListening()
                        speechRecognizer?.destroy()
                    }
                    speechRecognizer = null
                    mainHandler.postDelayed({
                        startRecognition(preferOffline = false)
                    }, 400L)
                    return
                }

                val msg = when (error) {
                    SpeechRecognizer.ERROR_NO_MATCH,
                    SpeechRecognizer.ERROR_SPEECH_TIMEOUT,
                    SpeechRecognizer.ERROR_SERVER -> "沒有聽懂，請再試一次"
                    else -> "聽寫中斷 (code $error)"
                }
                Toast.makeText(this@OfflineVoiceActivity, msg, Toast.LENGTH_SHORT).show()
                finish()
            }

            override fun onEvent(eventType: Int, params: Bundle?) {}
        }

        speechRecognizer?.setRecognitionListener(listener)
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, langTag)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, langTag)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, preferOffline)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }
        try {
            speechRecognizer?.startListening(intent)
        } catch (_: Exception) {
            Toast.makeText(this, "聽寫無法啟動", Toast.LENGTH_SHORT).show()
            finish()
        }
    }

    override fun onDestroy() {
        runCatching {
            speechRecognizer?.stopListening()
            speechRecognizer?.destroy()
        }
        speechRecognizer = null
        mainHandler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }
}
