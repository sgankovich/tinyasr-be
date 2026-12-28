package by.tinyasr.dictation

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.View
import android.widget.AdapterView
import android.widget.ArrayAdapter
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import by.tinyasr.dictation.databinding.ActivityMainBinding
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : AppCompatActivity() {
    private enum class UiState { IDLE, PREPARING, RECORDING, RECOGNIZING }

    private lateinit var binding: ActivityMainBinding
    private val engine by lazy { TinyAsrEngine(applicationContext) }
    private val preferences by lazy { getSharedPreferences("dictation", Context.MODE_PRIVATE) }
    private val languages = Language.entries.toList()
    private var selectedLanguage = Language.BE
    private var state = UiState.IDLE
    private var dictationJob: Job? = null
    private var activeRecorder: PcmRecorder? = null

    private val microphonePermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            startDictation()
        } else {
            binding.statusText.setText(R.string.status_permission_denied)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        selectedLanguage = Language.fromCode(preferences.getString("language", Language.BE.code))
        setupLanguageSpinner()

        binding.recordButton.setOnClickListener {
            when (state) {
                UiState.IDLE -> requestMicrophone()
                UiState.RECORDING -> stopRecording()
                else -> Unit
            }
        }
        binding.copyButton.setOnClickListener { copyText() }
        binding.clearButton.setOnClickListener { clearText() }
        binding.shareButton.setOnClickListener { shareText() }
        setState(UiState.IDLE)
    }

    private fun setupLanguageSpinner() {
        val adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_item,
            languages.map { getString(it.labelRes) }
        )
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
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
        binding.outputText.text = ""
        dictationJob = lifecycleScope.launch {
            var pcmFile: File? = null
            try {
                setState(UiState.PREPARING)
                binding.statusText.setText(R.string.status_preparing)
                withContext(Dispatchers.IO) { engine.prepareModels() }

                val recordingFile = withContext(Dispatchers.IO) {
                    File.createTempFile("dictation-", ".pcm", cacheDir)
                }
                pcmFile = recordingFile
                val recorder = PcmRecorder(applicationContext, recordingFile)
                activeRecorder = recorder
                setState(UiState.RECORDING)
                binding.statusText.setText(R.string.status_recording)

                val samples = withContext(Dispatchers.IO) { recorder.recordBlocking() }
                activeRecorder = null
                if (samples == 0L) {
                    binding.statusText.setText(R.string.status_no_speech)
                    return@launch
                }

                setState(UiState.RECOGNIZING)
                binding.statusText.setText(R.string.status_recognizing)
                val text = withContext(Dispatchers.IO) {
                    engine.transcribe(language, recordingFile)
                }
                binding.outputText.text = text
                binding.statusText.setText(
                    if (text.isBlank()) R.string.status_no_speech else R.string.status_ready
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                binding.statusText.text = getString(
                    R.string.status_error,
                    error.localizedMessage ?: error.javaClass.simpleName
                )
            } finally {
                runCatching { activeRecorder?.stop() }
                activeRecorder = null
                pcmFile?.delete()
                setState(UiState.IDLE)
            }
        }
    }

    private fun stopRecording() {
        binding.recordButton.isEnabled = false
        binding.statusText.setText(R.string.status_stopping)
        try {
            activeRecorder?.stop()
        } catch (error: IllegalStateException) {
            binding.statusText.text = getString(
                R.string.status_error,
                error.localizedMessage ?: error.javaClass.simpleName
            )
        }
    }

    private fun setState(newState: UiState) {
        state = newState
        binding.recordButton.setText(
            if (newState == UiState.RECORDING) R.string.stop else R.string.record
        )
        binding.recordButton.isEnabled = newState == UiState.IDLE || newState == UiState.RECORDING
        binding.languageSpinner.isEnabled = newState == UiState.IDLE
        binding.progressBar.visibility = if (newState == UiState.IDLE) View.GONE else View.VISIBLE
        updateActionButtons()
    }

    private fun updateActionButtons() {
        val enabled = state == UiState.IDLE && binding.outputText.text.isNotBlank()
        binding.copyButton.isEnabled = enabled
        binding.clearButton.isEnabled = enabled
        binding.shareButton.isEnabled = enabled
    }

    private fun copyText() {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(
            ClipData.newPlainText(getString(R.string.app_name), binding.outputText.text)
        )
        binding.statusText.setText(R.string.status_copied)
    }

    private fun clearText() {
        binding.outputText.text = ""
        binding.statusText.setText(R.string.status_idle)
        updateActionButtons()
    }

    private fun shareText() {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, binding.outputText.text.toString())
        }
        startActivity(Intent.createChooser(send, getString(R.string.share_title)))
    }

    override fun onDestroy() {
        runCatching { activeRecorder?.stop() }
        dictationJob?.cancel()
        super.onDestroy()
    }
}
