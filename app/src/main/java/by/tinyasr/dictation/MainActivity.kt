package by.tinyasr.dictation

import android.Manifest
import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.animation.ValueAnimator
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.AdapterView
import android.widget.ArrayAdapter
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import by.tinyasr.dictation.databinding.ActivityMainBinding
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.snackbar.Snackbar
import java.io.File
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : AppCompatActivity() {
    private enum class UiState { IDLE, PREPARING, DECODING, RECORDING, RECOGNIZING }

    private lateinit var binding: ActivityMainBinding
    private val engine by lazy { TinyAsrEngine(applicationContext) }
    private val audioFileProcessor by lazy { AudioFileProcessor(applicationContext) }
    private val preferences by lazy { getSharedPreferences("dictation", Context.MODE_PRIVATE) }
    private val languages = Language.entries.toList()
    private var selectedLanguage = Language.BE
    private var state = UiState.IDLE
    private var dictationJob: Job? = null
    private var timerJob: Job? = null
    private var activeRecorder: PcmRecorder? = null
    private var recordStartedAt = 0L
    private var pulseAnimators: List<AnimatorSet> = emptyList()

    private val microphonePermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            startDictation()
        } else {
            showStatus(getString(R.string.status_permission_denied), isError = true)
            Snackbar.make(binding.root, R.string.status_permission_denied, Snackbar.LENGTH_LONG)
                .setAnchorView(binding.bottomBar)
                .setAction(R.string.settings_title) { openSystemSettings() }
                .show()
        }
    }

    private val audioFilePicker = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null && state == UiState.IDLE) {
            startAudioTranscription(uri)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        selectedLanguage = Language.fromCode(preferences.getString("language", Language.BE.code))
        setupLanguageSpinner()
        setupOutputText()
        applyWindowInsets()

        binding.micFab.setOnClickListener {
            when (state) {
                UiState.IDLE -> requestMicrophone()
                UiState.RECORDING -> stopRecording()
                else -> Unit
            }
        }
        binding.audioFileButton.setOnClickListener {
            if (state == UiState.IDLE && dictationJob?.isActive != true) {
                audioFilePicker.launch(arrayOf("audio/*"))
            }
        }
        binding.copyButton.setOnClickListener { copyText() }
        binding.copyIconButton.setOnClickListener { copyText() }
        binding.clearButton.setOnClickListener { clearText() }
        binding.shareButton.setOnClickListener { shareText() }
        binding.editButton.setOnClickListener { editText() }
        binding.settingsButton.setOnClickListener { showSettings() }
        binding.languageCard.setOnClickListener {
            if (binding.languageSpinner.isEnabled) {
                binding.languageSpinner.performClick()
            }
        }
        setState(UiState.IDLE)
        showStatus(getString(R.string.status_idle))
        updateCounter()
    }

    private fun setupLanguageSpinner() {
        val adapter = ArrayAdapter(
            this,
            R.layout.item_language,
            languages.map { getString(it.labelRes) }
        )
        adapter.setDropDownViewResource(R.layout.item_language_dropdown)
        binding.languageSpinner.adapter = adapter
        binding.languageSpinner.setSelection(languages.indexOf(selectedLanguage))
        binding.languageSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(
                parent: AdapterView<*>?,
                view: View?,
                position: Int,
                id: Long
            ) {
                selectedLanguage = languages[position]
                preferences.edit().putString("language", selectedLanguage.code).apply()
            }

            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }
    }

    private fun setupOutputText() {
        binding.outputText.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) {
                updateCounter()
                updateActionButtons()
            }
        })
    }

    private fun applyWindowInsets() {
        val initialScrollTop = binding.scrollView.paddingTop
        val initialScrollBottom = binding.scrollView.paddingBottom
        val initialBarBottom = binding.bottomBar.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { _, windowInsets ->
            val systemBars = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars())
            val ime = windowInsets.getInsets(WindowInsetsCompat.Type.ime())
            binding.scrollView.setPadding(
                binding.scrollView.paddingLeft,
                initialScrollTop + systemBars.top,
                binding.scrollView.paddingRight,
                initialScrollBottom
            )
            binding.bottomBar.setPadding(
                binding.bottomBar.paddingLeft,
                binding.bottomBar.paddingTop,
                binding.bottomBar.paddingRight,
                initialBarBottom + maxOf(systemBars.bottom, ime.bottom)
            )
            windowInsets
        }
        ViewCompat.requestApplyInsets(binding.root)
    }

    private fun requestMicrophone() {
        if (dictationJob?.isActive == true) {
            return
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            startDictation()
        } else {
            microphonePermission.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    private fun startDictation() {
        if (dictationJob?.isActive == true) {
            return
        }

        val language = selectedLanguage
        binding.outputText.text.clear()
        dictationJob = lifecycleScope.launch {
            var pcmFile: File? = null
            try {
                setState(UiState.PREPARING)
                showStatus(getString(R.string.status_preparing))
                withContext(Dispatchers.IO) { engine.prepareModels() }

                val recordingFile = withContext(Dispatchers.IO) {
                    File.createTempFile("dictation-", ".pcm", cacheDir)
                }
                pcmFile = recordingFile
                val recorder = PcmRecorder(applicationContext, recordingFile)
                activeRecorder = recorder
                setState(UiState.RECORDING)
                showStatus(getString(R.string.status_recording))

                val samples = withContext(Dispatchers.IO) { recorder.recordBlocking() }
                activeRecorder = null
                if (samples == 0L) {
                    showStatus(getString(R.string.status_no_speech), isError = true)
                    return@launch
                }

                recognizePcmFile(language, recordingFile)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                showStatus(
                    getString(
                        R.string.status_error,
                        error.localizedMessage ?: error.javaClass.simpleName
                    ),
                    isError = true
                )
            } finally {
                runCatching { activeRecorder?.stop() }
                activeRecorder = null
                pcmFile?.delete()
                setState(UiState.IDLE)
            }
        }
    }

    private fun startAudioTranscription(uri: Uri) {
        if (dictationJob?.isActive == true) {
            return
        }

        val language = selectedLanguage
        binding.outputText.text.clear()
        dictationJob = lifecycleScope.launch {
            var pcmFile: File? = null
            try {
                setState(UiState.PREPARING)
                showStatus(getString(R.string.status_preparing))
                withContext(Dispatchers.IO) { engine.prepareModels() }

                setState(UiState.DECODING)
                showStatus(getString(R.string.status_decoding))
                val audioFile = withContext(Dispatchers.IO) {
                    File.createTempFile("audio-", ".pcm", cacheDir)
                }
                pcmFile = audioFile
                val samples = withContext(Dispatchers.IO) {
                    audioFileProcessor.process(uri, audioFile)
                }
                if (samples == 0L) {
                    showStatus(getString(R.string.status_audio_empty), isError = true)
                    return@launch
                }

                recognizePcmFile(language, audioFile)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (unsupported: UnsupportedAudioException) {
                showStatus(getString(R.string.status_audio_unsupported), isError = true)
            } catch (error: Exception) {
                showStatus(
                    getString(
                        R.string.status_error,
                        error.localizedMessage ?: error.javaClass.simpleName
                    ),
                    isError = true
                )
            } finally {
                pcmFile?.delete()
                setState(UiState.IDLE)
            }
        }
    }

    private suspend fun recognizePcmFile(language: Language, pcmFile: File) {
        setState(UiState.RECOGNIZING)
        showStatus(getString(R.string.status_recognizing))
        val text = withContext(Dispatchers.IO) {
            engine.transcribe(language, pcmFile)
        }
        binding.outputText.setText(text)
        binding.scrollView.post {
            binding.scrollView.smoothScrollTo(0, binding.actionRow.bottom)
        }
        showStatus(
            getString(if (text.isBlank()) R.string.status_no_speech else R.string.status_ready),
            isError = text.isBlank()
        )
    }

    private fun stopRecording() {
        binding.micFab.isEnabled = false
        showStatus(getString(R.string.status_stopping))
        try {
            activeRecorder?.stop()
        } catch (error: IllegalStateException) {
            showStatus(
                getString(
                    R.string.status_error,
                    error.localizedMessage ?: error.javaClass.simpleName
                ),
                isError = true
            )
        }
    }

    private fun setState(newState: UiState) {
        state = newState
        val idle = newState == UiState.IDLE
        val recording = newState == UiState.RECORDING
        val busy = newState == UiState.PREPARING ||
            newState == UiState.DECODING ||
            newState == UiState.RECOGNIZING

        binding.micFab.isEnabled = idle || recording
        binding.languageSpinner.isEnabled = idle
        binding.audioFileButton.isEnabled = idle
        when (newState) {
            UiState.IDLE -> {
                binding.micFab.backgroundTintList =
                    ColorStateList.valueOf(ContextCompat.getColor(this, R.color.mic_idle))
                binding.micFab.imageTintList =
                    ColorStateList.valueOf(ContextCompat.getColor(this, R.color.mic_idle_icon))
                binding.micFab.setImageResource(R.drawable.ic_mic)
                binding.micFab.contentDescription = getString(R.string.record)
                binding.micLabel.setText(R.string.record)
            }
            UiState.RECORDING -> {
                binding.micFab.backgroundTintList =
                    ColorStateList.valueOf(ContextCompat.getColor(this, R.color.mic_recording))
                binding.micFab.imageTintList =
                    ColorStateList.valueOf(ContextCompat.getColor(this, R.color.mic_recording_icon))
                binding.micFab.setImageResource(R.drawable.ic_stop)
                binding.micFab.contentDescription = getString(R.string.stop)
                binding.micLabel.setText(R.string.stop)
            }
            UiState.PREPARING -> showBusyFab(R.string.mic_preparing)
            UiState.DECODING -> showBusyFab(R.string.mic_decoding)
            UiState.RECOGNIZING -> showBusyFab(R.string.mic_recognizing)
        }
        binding.micProgress.visibility = if (busy) View.VISIBLE else View.GONE
        binding.timerText.visibility = if (recording) View.VISIBLE else View.GONE
        if (recording) {
            startPulse()
            if (timerJob == null) {
                recordStartedAt = SystemClock.elapsedRealtime()
                updateTimer()
                timerJob = lifecycleScope.launch {
                    while (true) {
                        delay(TIMER_STEP_MS)
                        updateTimer()
                    }
                }
            }
        } else {
            stopPulse()
            timerJob?.cancel()
            timerJob = null
        }
        updateActionButtons()
    }

    private fun showBusyFab(labelRes: Int) {
        binding.micFab.backgroundTintList =
            ColorStateList.valueOf(ContextCompat.getColor(this, R.color.mic_processing))
        binding.micFab.setImageDrawable(null)
        binding.micFab.contentDescription = getString(labelRes)
        binding.micLabel.setText(labelRes)
    }

    private fun startPulse() {
        if (pulseAnimators.isEmpty()) {
            pulseAnimators = listOf(binding.pulseRing1, binding.pulseRing2).mapIndexed { index, ring ->
                val scaleX = ObjectAnimator.ofFloat(ring, View.SCALE_X, 1f, PULSE_SCALE).apply {
                    duration = PULSE_DURATION_MS
                    repeatCount = ValueAnimator.INFINITE
                }
                val scaleY = ObjectAnimator.ofFloat(ring, View.SCALE_Y, 1f, PULSE_SCALE).apply {
                    duration = PULSE_DURATION_MS
                    repeatCount = ValueAnimator.INFINITE
                }
                val alpha = ObjectAnimator.ofFloat(ring, View.ALPHA, PULSE_ALPHA, 0f).apply {
                    duration = PULSE_DURATION_MS
                    repeatCount = ValueAnimator.INFINITE
                }
                AnimatorSet().apply {
                    playTogether(scaleX, scaleY, alpha)
                    startDelay = index * (PULSE_DURATION_MS / 2)
                }
            }
        }
        binding.pulseRing1.visibility = View.VISIBLE
        binding.pulseRing2.visibility = View.VISIBLE
        pulseAnimators.forEach { it.start() }
    }

    private fun stopPulse() {
        pulseAnimators.forEach { it.cancel() }
        listOf(binding.pulseRing1, binding.pulseRing2).forEach { ring ->
            ring.visibility = View.GONE
            ring.scaleX = 1f
            ring.scaleY = 1f
            ring.alpha = 1f
        }
    }

    private fun updateTimer() {
        val elapsedSeconds = (SystemClock.elapsedRealtime() - recordStartedAt) / 1000
        binding.timerText.text = String.format(
            Locale.getDefault(),
            "%02d:%02d",
            elapsedSeconds / 60,
            elapsedSeconds % 60
        )
    }

    private fun updateCounter() {
        val text = binding.outputText.text.toString()
        val words = text.trim().split(Regex("\\s+")).count { it.isNotEmpty() }
        val chars = text.length
        val wordsText = resources.getQuantityString(R.plurals.word_count, words, words)
        val charsText = resources.getQuantityString(R.plurals.char_count, chars, chars)
        binding.counterText.text = getString(R.string.counter_format, wordsText, charsText)
    }

    private fun updateActionButtons() {
        val enabled = state == UiState.IDLE && binding.outputText.text.isNotBlank()
        binding.copyButton.isEnabled = enabled
        binding.clearButton.isEnabled = enabled
        binding.shareButton.isEnabled = enabled
        binding.copyIconButton.isEnabled = enabled
        binding.editButton.isEnabled = enabled
    }

    private fun showStatus(message: String, isError: Boolean = false) {
        binding.statusText.text = message
        binding.statusText.setTextColor(
            ContextCompat.getColor(
                this,
                if (isError) R.color.md_error else R.color.md_on_surface_variant
            )
        )
    }

    private fun copyText() {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(
            ClipData.newPlainText(getString(R.string.app_name), binding.outputText.text)
        )
        Snackbar.make(binding.root, R.string.status_copied, Snackbar.LENGTH_SHORT)
            .setAnchorView(binding.bottomBar)
            .show()
    }

    private fun clearText() {
        binding.outputText.text.clear()
        showStatus(getString(R.string.status_idle))
        updateActionButtons()
    }

    private fun editText() {
        binding.outputText.requestFocus()
        binding.outputText.setSelection(binding.outputText.text.length)
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.showSoftInput(binding.outputText, InputMethodManager.SHOW_IMPLICIT)
        binding.scrollView.post {
            binding.scrollView.smoothScrollTo(0, binding.outputCard.bottom)
        }
    }

    private fun shareText() {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, binding.outputText.text.toString())
        }
        startActivity(Intent.createChooser(send, getString(R.string.share_title)))
    }

    private fun showSettings() {
        val version = runCatching {
            @Suppress("DEPRECATION")
            packageManager.getPackageInfo(packageName, 0).versionName
        }.getOrNull() ?: "—"
        MaterialAlertDialogBuilder(this)
            .setTitle(R.string.settings_title)
            .setMessage(getString(R.string.settings_about, version))
            .setPositiveButton(R.string.settings_open_system) { _, _ -> openSystemSettings() }
            .setNegativeButton(R.string.settings_close, null)
            .show()
    }

    private fun openSystemSettings() {
        startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", packageName, null)
            }
        )
    }

    override fun onDestroy() {
        runCatching { activeRecorder?.stop() }
        dictationJob?.cancel()
        timerJob?.cancel()
        pulseAnimators.forEach { it.cancel() }
        super.onDestroy()
    }

    companion object {
        private const val TIMER_STEP_MS = 250L
        private const val PULSE_DURATION_MS = 1400L
        private const val PULSE_SCALE = 1.35f
        private const val PULSE_ALPHA = 0.7f
    }
}
