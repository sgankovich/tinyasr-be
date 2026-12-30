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
import android.content.res.Configuration
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.text.Editable
import android.text.SpannableString
import android.text.Spanned
import android.text.TextWatcher
import android.text.style.ForegroundColorSpan
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.inputmethod.InputMethodManager
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.content.ContextCompat
import androidx.core.os.LocaleListCompat
import androidx.core.view.AccessibilityDelegateCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.core.widget.ImageViewCompat
import androidx.core.widget.TextViewCompat
import androidx.lifecycle.lifecycleScope
import by.tinyasr.dictation.databinding.ActivityMainBinding
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.button.MaterialButton
import com.google.android.material.snackbar.Snackbar
import java.io.File
import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class MainActivity : AppCompatActivity() {
    private enum class UiState { IDLE, PREPARING, DECODING, RECORDING, RECOGNIZING, ERROR }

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
    private var waveformAnimator: AnimatorSet? = null
    private var imeVisible = false
    private var statusIsError = false
    private var initialHeaderBottomPadding = 0
    private var initialBodyTopPadding = 0
    private var initialScrollTopMargin = 0
    private var layoutAdaptation = LayoutAdaptation(
        useCompactChrome = false,
        hideTileSubtitles = false,
        preferScrollableOutput = false,
        stackDialogActions = false
    )
    private var bodyScrollableMode = false
    private var outputLayoutUpdatePending = false
    private var lastCounterSummary = ""
    private val updateOutputLayoutRunnable = Runnable {
        outputLayoutUpdatePending = false
        updateOutputTextMaxHeight()
    }

    private val microphonePermission = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            startDictation()
        } else {
            showStatus(getString(R.string.status_permission_denied), isError = true)
            Snackbar.make(binding.root, R.string.status_permission_denied, Snackbar.LENGTH_LONG)
                .setAction(R.string.settings_title) { openSystemSettings() }
                .show()
        }
    }

    private val audioFilePicker = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null && (state == UiState.IDLE || state == UiState.ERROR)) {
            startAudioTranscription(uri)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val isDark = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK ==
            Configuration.UI_MODE_NIGHT_YES
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = !isDark
        }
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        layoutAdaptation = LayoutAdaptation.from(
            fontScale = resources.configuration.fontScale,
            screenHeightDp = resources.configuration.screenHeightDp
        )
        applyHeaderBrand()
        applyResponsiveChrome()

        selectedLanguage = Language.fromCode(preferences.getString("language", Language.BE.code))
        binding.languageValue.text = getString(selectedLanguage.labelRes)
        setupOutputText()
        setupOutputLayout()
        applyWindowInsets()

        binding.micFab.setOnClickListener {
            when (state) {
                UiState.IDLE, UiState.ERROR -> requestMicrophone()
                UiState.RECORDING -> stopRecording()
                else -> Unit
            }
        }
        binding.audioFileCard.setOnClickListener {
            if ((state == UiState.IDLE || state == UiState.ERROR) && dictationJob?.isActive != true) {
                audioFilePicker.launch(arrayOf("audio/*"))
            }
        }
        binding.clearCard.setOnClickListener { clearText() }
        binding.copyIconButton.setOnClickListener { copyText() }
        binding.shareIconButton.setOnClickListener { shareText() }
        binding.editButton.setOnClickListener { editText() }
        binding.offlinePill.setOnClickListener { showSettings() }
        ViewCompat.setAccessibilityDelegate(
            binding.offlinePill,
            object : AccessibilityDelegateCompat() {
                override fun onInitializeAccessibilityNodeInfo(
                    host: View,
                    info: AccessibilityNodeInfoCompat
                ) {
                    super.onInitializeAccessibilityNodeInfo(host, info)
                    info.className = android.widget.Button::class.java.name
                }
            }
        )
        binding.languageCard.setOnClickListener { showLanguageSheet() }
        setState(UiState.IDLE)
        clearStatus()
        updateCounter()
        updateLayoutForState()
    }

    override fun onRestoreInstanceState(savedInstanceState: Bundle) {
        super.onRestoreInstanceState(savedInstanceState)
        updateCounter()
        updateActionButtons()
        updateLayoutForState()
        binding.outputHeaderRow.post { updateCounterPlacement() }
    }

    private fun applyHeaderBrand() {
        val prefix = getString(R.string.app_header_prefix)
        val suffix = getString(R.string.app_header_suffix)
        val wordmark = "$prefix$suffix"
        val styled = SpannableString(wordmark).apply {
            setSpan(
                ForegroundColorSpan(ContextCompat.getColor(this@MainActivity, R.color.header_brand_suffix)),
                prefix.length,
                wordmark.length,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
        }
        binding.appTitle.text = styled
        binding.appTitle.contentDescription = wordmark
    }

    private fun showLanguageSheet() {
        val dialog = BottomSheetDialog(this)
        val view = layoutInflater.inflate(R.layout.language_sheet, binding.root, false)
        val container = view.findViewById<LinearLayout>(R.id.languageSheetContainer)
        languages.forEach { language ->
            val item = layoutInflater.inflate(R.layout.item_language_choice, container, false)
            item.findViewById<TextView>(R.id.languageChoiceLabel).text = getString(language.labelRes)
            item.findViewById<ImageView>(R.id.languageChoiceCheck).visibility =
                if (language == selectedLanguage) View.VISIBLE else View.INVISIBLE
            item.setOnClickListener {
                selectedLanguage = language
                preferences.edit().putString("language", language.code).apply()
                binding.languageValue.text = getString(language.labelRes)
                dialog.dismiss()
            }
            container.addView(item)
        }
        dialog.setContentView(view)
        dialog.show()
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
        val touchSlop = ViewConfiguration.get(this).scaledTouchSlop
        var downX = 0f
        var downY = 0f
        var lastY = 0f
        var verticalDragActive = false
        binding.outputText.setOnTouchListener { view, event ->
            val canScrollUp = view.canScrollVertically(-1)
            val canScrollDown = view.canScrollVertically(1)
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.x
                    downY = event.y
                    lastY = event.y
                    verticalDragActive = false
                    val disallow = LayoutAdaptation.shouldDisallowParentIntercept(
                        bodyScrollableMode = bodyScrollableMode,
                        canScrollUp = canScrollUp,
                        canScrollDown = canScrollDown,
                        deltaY = 0f
                    )
                    view.parent?.requestDisallowInterceptTouchEvent(disallow)
                    false
                }
                MotionEvent.ACTION_MOVE -> {
                    val stepDeltaY = event.y - lastY
                    lastY = event.y
                    if (!verticalDragActive && LayoutAdaptation.isVerticalDrag(
                            totalDeltaX = event.x - downX,
                            totalDeltaY = event.y - downY,
                            touchSlopPx = touchSlop
                        )
                    ) {
                        verticalDragActive = true
                    }
                    val disallow = LayoutAdaptation.shouldDisallowParentIntercept(
                        bodyScrollableMode = bodyScrollableMode,
                        canScrollUp = canScrollUp,
                        canScrollDown = canScrollDown,
                        deltaY = stepDeltaY
                    )
                    view.parent?.requestDisallowInterceptTouchEvent(disallow)
                    false
                }
                MotionEvent.ACTION_UP -> {
                    view.parent?.requestDisallowInterceptTouchEvent(false)
                    if (verticalDragActive && !view.hasFocus() && (canScrollUp || canScrollDown)) {
                        verticalDragActive = false
                        val cancelEvent = MotionEvent.obtain(event).apply {
                            action = MotionEvent.ACTION_CANCEL
                        }
                        try {
                            view.onTouchEvent(cancelEvent)
                        } finally {
                            cancelEvent.recycle()
                        }
                        true
                    } else {
                        verticalDragActive = false
                        false
                    }
                }
                MotionEvent.ACTION_CANCEL -> {
                    verticalDragActive = false
                    view.parent?.requestDisallowInterceptTouchEvent(false)
                    false
                }
                else -> false
            }
        }
    }

    private fun scheduleOutputLayoutUpdate() {
        if (outputLayoutUpdatePending) {
            return
        }
        outputLayoutUpdatePending = true
        binding.outputSection.post(updateOutputLayoutRunnable)
    }

    private fun setupOutputLayout() {
        val scheduleOnSizeChange = View.OnLayoutChangeListener { _, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom ->
            if (right - left != oldRight - oldLeft || bottom - top != oldBottom - oldTop) {
                scheduleOutputLayoutUpdate()
            }
        }
        binding.bodyScrollView.addOnLayoutChangeListener(scheduleOnSizeChange)
        binding.outputHeaderRow.addOnLayoutChangeListener { _, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom ->
            if (right - left != oldRight - oldLeft || bottom - top != oldBottom - oldTop) {
                binding.outputHeaderRow.post { updateCounterPlacement() }
            }
        }
        binding.outputSection.addOnLayoutChangeListener(scheduleOnSizeChange)
        binding.outputActions.addOnLayoutChangeListener(scheduleOnSizeChange)
        binding.languageCard.addOnLayoutChangeListener(scheduleOnSizeChange)
        binding.fileCardRow.addOnLayoutChangeListener(scheduleOnSizeChange)
        binding.micSection.addOnLayoutChangeListener(scheduleOnSizeChange)
    }

    private fun applyResponsiveChrome() {
        val subtitleVisibility = if (layoutAdaptation.hideTileSubtitles) View.GONE else View.VISIBLE
        binding.audioFileSubtitle.visibility = subtitleVisibility
        binding.clearSubtitle.visibility = subtitleVisibility

        val overlapMetrics = LayoutAdaptation.headerOverlapMetrics(
            useCompactChrome = layoutAdaptation.useCompactChrome,
            defaultHeaderBottomPx = resources.getDimensionPixelSize(R.dimen.header_bottom_padding),
            defaultLanguageOverlapPx = resources.getDimensionPixelSize(R.dimen.language_card_overlap),
            cardTopShadowInsetPx = dp(4),
            imeVisible = false
        )
        initialHeaderBottomPadding = overlapMetrics.headerBottomPaddingPx
        initialScrollTopMargin = overlapMetrics.scrollTopMarginPx
        initialBodyTopPadding = overlapMetrics.bodyTopPaddingPx

        binding.headerBar.setPadding(
            binding.headerBar.paddingLeft,
            binding.headerBar.paddingTop,
            binding.headerBar.paddingRight,
            initialHeaderBottomPadding
        )
        (binding.bodyScrollView.layoutParams as ViewGroup.MarginLayoutParams).topMargin =
            initialScrollTopMargin
        binding.bodyContent.setPadding(
            binding.bodyContent.paddingLeft,
            initialBodyTopPadding,
            binding.bodyContent.paddingRight,
            binding.bodyContent.paddingBottom
        )

        if (resources.configuration.fontScale >= 1.5f) {
            TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(
                binding.audioFileTitle,
                14,
                22,
                1,
                TypedValue.COMPLEX_UNIT_DIP
            )
            TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(
                binding.clearTitle,
                14,
                22,
                1,
                TypedValue.COMPLEX_UNIT_DIP
            )
            TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(
                binding.appTitle,
                16,
                28,
                1,
                TypedValue.COMPLEX_UNIT_DIP
            )
            if (layoutAdaptation.hideTileSubtitles) {
                binding.audioFileCard.contentDescription =
                    "${getString(R.string.audio_file_title)}. ${getString(R.string.audio_file_subtitle)}"
                binding.clearCard.contentDescription =
                    "${getString(R.string.clear_title)}. ${getString(R.string.clear_subtitle)}"
            }
        }

        if (!layoutAdaptation.useCompactChrome) {
            return
        }

        val densePad = dp(8)
        val denseSmallGap = dp(6)
        binding.languageCardContent.setPadding(
            binding.languageCardContent.paddingLeft,
            densePad,
            binding.languageCardContent.paddingRight,
            densePad
        )
        val compactTileHeight = dp(52)
        binding.audioFileCard.minimumHeight = compactTileHeight
        binding.audioFileCardContent.minimumHeight = compactTileHeight
        binding.audioFileCardContent.setPadding(densePad, densePad, densePad, densePad)
        binding.clearCard.minimumHeight = compactTileHeight
        binding.clearCardContent.minimumHeight = compactTileHeight
        binding.clearCardContent.setPadding(densePad, densePad, densePad, densePad)

        (binding.fileCardRow.layoutParams as ViewGroup.MarginLayoutParams).topMargin = denseSmallGap
        (binding.micSection.layoutParams as ViewGroup.MarginLayoutParams).topMargin = denseSmallGap
        (binding.outputCard.layoutParams as ViewGroup.MarginLayoutParams).topMargin = dp(4)
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).roundToInt()

    private fun applyWindowInsets() {
        val headerLeft = binding.headerBar.paddingLeft
        val headerTop = binding.headerBar.paddingTop
        val headerRight = binding.headerBar.paddingRight
        val bodyLeft = binding.bodyContent.paddingLeft
        val bodyRight = binding.bodyContent.paddingRight
        val bodyBottom = binding.bodyContent.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(binding.mainContent) { _, windowInsets ->
            val systemBars = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars())
            val ime = windowInsets.getInsets(WindowInsetsCompat.Type.ime())
            imeVisible = ime.bottom > 0
            val headerBottom = if (imeVisible) {
                resources.getDimensionPixelSize(R.dimen.screen_padding_top)
            } else {
                initialHeaderBottomPadding
            }
            val bodyTop = if (imeVisible) 0 else initialBodyTopPadding
            binding.headerBar.setPadding(
                headerLeft + systemBars.left,
                headerTop + systemBars.top,
                headerRight + systemBars.right,
                headerBottom
            )
            binding.bodyContent.setPadding(
                bodyLeft + systemBars.left,
                bodyTop,
                bodyRight + systemBars.right,
                bodyBottom + maxOf(systemBars.bottom, ime.bottom)
            )
            updateLayoutForState()
            windowInsets
        }
        ViewCompat.requestApplyInsets(binding.mainContent)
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
        binding.outputText.clearFocus()
        binding.outputText.text.clear()
        dictationJob = lifecycleScope.launch {
            var pcmFile: File? = null
            var failed = false
            var stage = ErrorStage.PREPARING
            try {
                setState(UiState.PREPARING)
                showStatus(getString(R.string.status_preparing))
                withContext(Dispatchers.IO) { engine.prepareModels() }

                stage = ErrorStage.RECORDING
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

                stage = ErrorStage.RECOGNIZING
                recognizePcmFile(language, recordingFile)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                failed = true
                showStatus(getString(ErrorMapper.messageRes(error, stage)), isError = true)
            } finally {
                runCatching { activeRecorder?.stop() }
                activeRecorder = null
                pcmFile?.delete()
                setState(if (failed) UiState.ERROR else UiState.IDLE)
            }
        }
    }

    private fun startAudioTranscription(uri: Uri) {
        if (dictationJob?.isActive == true) {
            return
        }

        val language = selectedLanguage
        binding.outputText.clearFocus()
        binding.outputText.text.clear()
        dictationJob = lifecycleScope.launch {
            var pcmFile: File? = null
            var failed = false
            var stage = ErrorStage.PREPARING
            try {
                setState(UiState.PREPARING)
                showStatus(getString(R.string.status_preparing))
                withContext(Dispatchers.IO) { engine.prepareModels() }

                stage = ErrorStage.DECODING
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

                stage = ErrorStage.RECOGNIZING
                recognizePcmFile(language, audioFile)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                failed = true
                showStatus(getString(ErrorMapper.messageRes(error, stage)), isError = true)
            } finally {
                pcmFile?.delete()
                setState(if (failed) UiState.ERROR else UiState.IDLE)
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
        binding.outputText.scrollTo(0, 0)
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
            showStatus(getString(ErrorMapper.messageRes(error, ErrorStage.RECORDING)), isError = true)
        }
    }

    private fun setState(newState: UiState) {
        state = newState
        val idle = newState == UiState.IDLE || newState == UiState.ERROR
        val recording = newState == UiState.RECORDING
        val busy = newState == UiState.PREPARING ||
            newState == UiState.DECODING ||
            newState == UiState.RECOGNIZING

        binding.micFab.isEnabled = idle || recording
        binding.offlinePill.isEnabled = idle
        binding.offlinePill.alpha = if (idle) 1f else 0.5f
        binding.languageCard.isEnabled = idle
        binding.languageCard.alpha = if (idle) 1f else 0.5f
        binding.audioFileCard.isEnabled = idle
        binding.audioFileCard.alpha = if (idle) 1f else 0.5f
        when (newState) {
            UiState.IDLE -> {
                setMicBackground(R.drawable.bg_mic_idle)
                ImageViewCompat.setImageTintList(
                    binding.micFab,
                    ColorStateList.valueOf(ContextCompat.getColor(this, R.color.mic_idle_icon))
                )
                binding.micFab.setImageResource(R.drawable.ic_mic)
                binding.micFab.contentDescription = getString(R.string.record)
                binding.micLabel.setText(R.string.record)
            }
            UiState.RECORDING -> {
                setMicBackground(R.drawable.bg_mic_recording)
                ImageViewCompat.setImageTintList(
                    binding.micFab,
                    ColorStateList.valueOf(ContextCompat.getColor(this, R.color.mic_recording_icon))
                )
                binding.micFab.setImageResource(R.drawable.ic_stop)
                binding.micFab.contentDescription = getString(R.string.stop)
                binding.micLabel.setText(R.string.stop)
            }
            UiState.ERROR -> {
                setMicBackground(R.drawable.bg_mic_error)
                ImageViewCompat.setImageTintList(
                    binding.micFab,
                    ColorStateList.valueOf(ContextCompat.getColor(this, R.color.mic_error_icon))
                )
                binding.micFab.setImageResource(R.drawable.ic_warning)
                binding.micFab.contentDescription = getString(R.string.mic_error)
                binding.micLabel.setText(R.string.retry)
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
        updateStateChrome()
    }

    private fun showBusyFab(labelRes: Int) {
        setMicBackground(R.drawable.bg_mic_processing)
        ImageViewCompat.setImageTintList(binding.micFab, null)
        binding.micFab.setImageDrawable(null)
        binding.micFab.contentDescription = getString(labelRes)
        binding.micLabel.setText(labelRes)
    }

    private fun setMicBackground(drawableRes: Int) {
        val iconPadding = ((resources.getDimensionPixelSize(R.dimen.mic_button_size) -
            resources.getDimensionPixelSize(R.dimen.mic_icon_size)) / 2).coerceAtLeast(0)
        binding.micFab.setBackgroundResource(drawableRes)
        binding.micFab.setPadding(iconPadding, iconPadding, iconPadding, iconPadding)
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
        val showCounter = text.isNotBlank()
        if (!showCounter) {
            lastCounterSummary = ""
            binding.counterText.text = ""
            binding.counterText.visibility = View.GONE
            binding.counterTextStacked.text = ""
            binding.counterTextStacked.visibility = View.GONE
            return
        }
        val words = text.trim().split(Regex("\\s+")).count { it.isNotEmpty() }
        val chars = text.length
        val wordsText = resources.getQuantityString(R.plurals.word_count, words, words)
        val charsText = resources.getQuantityString(R.plurals.char_count, chars, chars)
        lastCounterSummary = getString(R.string.counter_format, wordsText, charsText)
        binding.counterText.text = lastCounterSummary
        binding.counterTextStacked.text = lastCounterSummary
        updateCounterPlacement()
    }

    private fun updateCounterPlacement() {
        if (lastCounterSummary.isEmpty()) {
            binding.counterText.visibility = View.GONE
            binding.counterTextStacked.visibility = View.GONE
            return
        }
        val rowWidth = binding.outputHeaderRow.width -
            binding.outputHeaderRow.paddingLeft - binding.outputHeaderRow.paddingRight
        if (rowWidth <= 0) {
            binding.counterText.text = lastCounterSummary
            binding.counterTextStacked.text = lastCounterSummary
            binding.counterText.visibility = View.VISIBLE
            binding.counterTextStacked.visibility = View.GONE
            return
        }
        val iconMargins = binding.outputHeaderIcon.layoutParams as ViewGroup.MarginLayoutParams
        val leadingWidth = binding.outputHeaderIcon.width +
            iconMargins.marginStart + iconMargins.marginEnd
        val counterMargins = binding.counterText.layoutParams as ViewGroup.MarginLayoutParams
        val labelWidth = binding.outputLabel.paint.measureText(binding.outputLabel.text.toString())
        val counterWidth = binding.counterText.paint.measureText(lastCounterSummary)
        val placement = LayoutAdaptation.resolveCounterPlacement(
            counterSummary = lastCounterSummary,
            availableWidthPx = rowWidth,
            leadingWidthPx = leadingWidth,
            labelWidthPx = labelWidth,
            counterWidthPx = counterWidth,
            gapPx = counterMargins.marginStart
        )
        val inlineVisibility = if (placement == LayoutAdaptation.CounterPlacement.INLINE) {
            View.VISIBLE
        } else {
            View.GONE
        }
        val stackedVisibility = if (placement == LayoutAdaptation.CounterPlacement.STACKED) {
            View.VISIBLE
        } else {
            View.GONE
        }
        val changed = binding.counterText.visibility != inlineVisibility ||
            binding.counterTextStacked.visibility != stackedVisibility
        binding.counterText.text = lastCounterSummary
        binding.counterTextStacked.text = lastCounterSummary
        binding.counterText.visibility = inlineVisibility
        binding.counterTextStacked.visibility = stackedVisibility
        if (changed) {
            binding.outputHeader.requestLayout()
            scheduleOutputLayoutUpdate()
        }
    }

    private fun updateActionButtons() {
        val idle = state == UiState.IDLE || state == UiState.ERROR
        val enabled = idle && binding.outputText.text.isNotBlank()
        binding.copyIconButton.isEnabled = enabled
        binding.copyIconButton.alpha = if (enabled) 1f else 0.4f
        binding.shareIconButton.isEnabled = enabled
        binding.shareIconButton.alpha = if (enabled) 1f else 0.4f
        binding.editButton.isEnabled = enabled
        binding.editButton.alpha = if (enabled) 1f else 0.4f
        binding.clearCard.isEnabled = enabled
        binding.clearCard.alpha = if (enabled) 1f else 0.5f
    }

    private fun updateLayoutForState() {
        val editingChanged = updateEditingMode()
        updateStateChrome()
        if (editingChanged) {
            scheduleOutputLayoutUpdate()
        }
    }

    private fun updateStateChrome() {
        val recording = state == UiState.RECORDING
        val showWaveform = recording
        binding.waveformView.visibility = if (showWaveform) View.VISIBLE else View.GONE
        if (recording) {
            binding.waveformView.setImageResource(R.drawable.ic_waveform_recording)
            startWaveformAnimation()
        } else {
            stopWaveformAnimation()
        }
        val showStatus = state != UiState.IDLE || statusIsError
        binding.statusText.visibility = if (showStatus) View.VISIBLE else View.GONE
        scheduleOutputLayoutUpdate()
    }

    private fun startWaveformAnimation() {
        if (waveformAnimator == null) {
            val scaleY = ObjectAnimator.ofFloat(binding.waveformView, View.SCALE_Y, 0.72f, 1.15f).apply {
                duration = WAVEFORM_DURATION_MS
                repeatCount = ValueAnimator.INFINITE
                repeatMode = ValueAnimator.REVERSE
            }
            val alpha = ObjectAnimator.ofFloat(binding.waveformView, View.ALPHA, 0.65f, 1f).apply {
                duration = WAVEFORM_DURATION_MS
                repeatCount = ValueAnimator.INFINITE
                repeatMode = ValueAnimator.REVERSE
            }
            waveformAnimator = AnimatorSet().apply { playTogether(scaleY, alpha) }
        }
        if (waveformAnimator?.isRunning != true) {
            waveformAnimator?.start()
        }
    }

    private fun stopWaveformAnimation() {
        waveformAnimator?.cancel()
        binding.waveformView.scaleY = 1f
        binding.waveformView.alpha = 1f
    }

    private fun updateEditingMode(): Boolean {
        val visibility = if (imeVisible) View.GONE else View.VISIBLE
        var changed = binding.languageCard.visibility != visibility ||
            binding.fileCardRow.visibility != visibility ||
            binding.micSection.visibility != visibility ||
            binding.headerWaves.visibility != visibility ||
            binding.headerFade.visibility != visibility
        binding.languageCard.visibility = visibility
        binding.fileCardRow.visibility = visibility
        binding.micSection.visibility = visibility
        binding.headerWaves.visibility = visibility
        binding.headerFade.visibility = visibility
        val desiredHeaderBottom = if (imeVisible) {
            resources.getDimensionPixelSize(R.dimen.screen_padding_top)
        } else {
            initialHeaderBottomPadding
        }
        if (binding.headerBar.paddingBottom != desiredHeaderBottom) {
            binding.headerBar.setPadding(
                binding.headerBar.paddingLeft,
                binding.headerBar.paddingTop,
                binding.headerBar.paddingRight,
                desiredHeaderBottom
            )
            changed = true
        }
        val scrollParams = binding.bodyScrollView.layoutParams as ViewGroup.MarginLayoutParams
        val desiredScrollTop = if (imeVisible) 0 else initialScrollTopMargin
        if (scrollParams.topMargin != desiredScrollTop) {
            scrollParams.topMargin = desiredScrollTop
            binding.bodyScrollView.layoutParams = scrollParams
            changed = true
        }
        val desiredBodyTop = if (imeVisible) 0 else initialBodyTopPadding
        if (binding.bodyContent.paddingTop != desiredBodyTop) {
            binding.bodyContent.setPadding(
                binding.bodyContent.paddingLeft,
                desiredBodyTop,
                binding.bodyContent.paddingRight,
                binding.bodyContent.paddingBottom
            )
            changed = true
        }
        val outputParams = binding.outputSection.layoutParams as ViewGroup.MarginLayoutParams
        val desiredTop = when {
            imeVisible -> resources.getDimensionPixelSize(R.dimen.card_header_gap)
            layoutAdaptation.useCompactChrome -> dp(6)
            else -> resources.getDimensionPixelSize(R.dimen.section_gap)
        }
        if (outputParams.topMargin != desiredTop) {
            outputParams.topMargin = desiredTop
            binding.outputSection.layoutParams = outputParams
            changed = true
        }
        return changed
    }

    private fun updateOutputTextMaxHeight() {
        if (binding.outputSection.visibility != View.VISIBLE) {
            return
        }
        val viewportHeight = binding.bodyScrollView.height -
            binding.bodyContent.paddingTop - binding.bodyContent.paddingBottom
        val headerHeight = binding.outputHeader.height
        val dividerHeight = binding.outputDivider.height
        val actionsHeight = binding.outputActions.height
        if (viewportHeight <= 0 || headerHeight <= 0 || actionsHeight <= 0) {
            return
        }
        val headerMargins = binding.outputHeader.layoutParams as ViewGroup.MarginLayoutParams
        val cardMargins = binding.outputCard.layoutParams as ViewGroup.MarginLayoutParams
        val dividerMargins = binding.outputDivider.layoutParams as ViewGroup.MarginLayoutParams
        val actionsMargins = binding.outputActions.layoutParams as ViewGroup.MarginLayoutParams
        val outputSectionMargins = binding.outputSection.layoutParams as ViewGroup.MarginLayoutParams
        val siblingHeight = listOf(binding.languageCard, binding.fileCardRow, binding.micSection)
            .filter { it.visibility == View.VISIBLE }
            .sumOf { view ->
                val lp = view.layoutParams as ViewGroup.MarginLayoutParams
                view.height + lp.topMargin + lp.bottomMargin
            }
        val fixedSectionHeight = (viewportHeight -
            siblingHeight - outputSectionMargins.topMargin - outputSectionMargins.bottomMargin)
            .coerceAtLeast(0)
        val chromeOverhead = headerHeight + headerMargins.topMargin + headerMargins.bottomMargin +
            cardMargins.topMargin + cardMargins.bottomMargin +
            binding.outputCard.paddingTop + binding.outputCard.paddingBottom +
            dividerHeight + dividerMargins.topMargin + dividerMargins.bottomMargin +
            actionsHeight + actionsMargins.topMargin + actionsMargins.bottomMargin
        val availableFixedTextHeight = (fixedSectionHeight - chromeOverhead).coerceAtLeast(0)
        val minReadableHeight = LayoutAdaptation.minReadableOutputHeightPx(
            baseMinHeightPx = resources.getDimensionPixelSize(R.dimen.output_text_min_height),
            lineHeightPx = binding.outputText.lineHeight,
            verticalPaddingPx = binding.outputText.paddingTop + binding.outputText.paddingBottom
        )
        val shouldScroll = LayoutAdaptation.shouldScrollBody(
            imeVisible = imeVisible,
            preferScrollableOutput = layoutAdaptation.preferScrollableOutput,
            availableOutputTextHeightPx = availableFixedTextHeight,
            minReadableOutputHeightPx = minReadableHeight
        )
        val modeChanged = applyBodyScrollMode(shouldScroll, minReadableHeight)

        val bounds = LayoutAdaptation.resolveOutputTextBounds(
            scrollable = shouldScroll,
            viewportHeightPx = viewportHeight,
            baseMinHeightPx = resources.getDimensionPixelSize(R.dimen.output_text_min_height),
            minReadableHeightPx = minReadableHeight,
            availableFixedTextHeightPx = availableFixedTextHeight
        )
        if (binding.outputText.minHeight != bounds.minHeightPx) {
            binding.outputText.minHeight = bounds.minHeightPx
        }
        if (binding.outputText.maxHeight != bounds.maxHeightPx) {
            binding.outputText.maxHeight = bounds.maxHeightPx
        }
        if (modeChanged) {
            scheduleOutputLayoutUpdate()
        }
    }

    private fun applyBodyScrollMode(scrollable: Boolean, minReadableHeight: Int): Boolean {
        if (bodyScrollableMode == scrollable) {
            return false
        }
        bodyScrollableMode = scrollable
        val sectionParams = binding.outputSection.layoutParams as LinearLayout.LayoutParams
        val cardParams = binding.outputCard.layoutParams as LinearLayout.LayoutParams
        val textParams = binding.outputText.layoutParams as LinearLayout.LayoutParams
        if (scrollable) {
            sectionParams.height = ViewGroup.LayoutParams.WRAP_CONTENT
            sectionParams.weight = 0f
            cardParams.height = ViewGroup.LayoutParams.WRAP_CONTENT
            cardParams.weight = 0f
            textParams.height = ViewGroup.LayoutParams.WRAP_CONTENT
            textParams.weight = 0f
            binding.outputText.minHeight = minReadableHeight
        } else {
            sectionParams.height = 0
            sectionParams.weight = 1f
            cardParams.height = 0
            cardParams.weight = 1f
            textParams.height = 0
            textParams.weight = 1f
            binding.bodyScrollView.scrollTo(0, 0)
        }
        binding.outputSection.layoutParams = sectionParams
        binding.outputCard.layoutParams = cardParams
        binding.outputText.layoutParams = textParams
        return true
    }

    private fun clearStatus() {
        statusIsError = false
        binding.statusText.text = ""
        updateStateChrome()
    }

    private fun showStatus(message: String, isError: Boolean = false) {
        statusIsError = isError
        binding.statusText.text = message
        binding.statusText.setTextColor(
            ContextCompat.getColor(
                this,
                if (isError) R.color.md_error else R.color.md_on_surface_variant
            )
        )
        updateStateChrome()
    }

    private fun copyText() {
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(
            ClipData.newPlainText(getString(R.string.app_name), binding.outputText.text)
        )
        Snackbar.make(binding.root, R.string.status_copied, Snackbar.LENGTH_SHORT)
            .show()
    }

    private fun clearText() {
        binding.outputText.text.clear()
        binding.outputText.clearFocus()
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(binding.outputText.windowToken, 0)
        clearStatus()
        updateActionButtons()
        updateLayoutForState()
    }

    private fun editText() {
        binding.outputText.requestFocus()
        binding.outputText.setSelection(binding.outputText.text.length)
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.showSoftInput(binding.outputText, InputMethodManager.SHOW_IMPLICIT)
    }

    private fun shareText() {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, binding.outputText.text.toString())
        }
        startActivity(Intent.createChooser(send, getString(R.string.share_title)))
    }

    private fun isIdleForSettings(): Boolean =
        (state == UiState.IDLE || state == UiState.ERROR) && dictationJob?.isActive != true

    private fun showSettings() {
        if (!isIdleForSettings()) {
            return
        }
        val version = runCatching {
            @Suppress("DEPRECATION")
            packageManager.getPackageInfo(packageName, 0).versionName
        }.getOrNull() ?: "—"
        val currentLocale = UiLocale.fromLanguageTags(
            AppCompatDelegate.getApplicationLocales().toLanguageTags()
        )
        val dialog = BottomSheetDialog(this)
        val view = layoutInflater.inflate(R.layout.settings_sheet, binding.root, false)
        val container = view.findViewById<LinearLayout>(R.id.uiLanguageContainer)
        UiLocale.entries.forEach { option ->
            val item = layoutInflater.inflate(R.layout.item_language_choice, container, false)
            val checked = option == currentLocale
            item.findViewById<TextView>(R.id.languageChoiceLabel).text = getString(option.labelRes)
            item.findViewById<ImageView>(R.id.languageChoiceCheck).visibility =
                if (checked) View.VISIBLE else View.INVISIBLE
            ViewCompat.setAccessibilityDelegate(
                item,
                object : AccessibilityDelegateCompat() {
                    override fun onInitializeAccessibilityNodeInfo(
                        host: View,
                        info: AccessibilityNodeInfoCompat
                    ) {
                        super.onInitializeAccessibilityNodeInfo(host, info)
                        info.className = RadioButton::class.java.name
                        info.isCheckable = true
                        info.isChecked = checked
                    }
                }
            )
            item.setOnClickListener {
                if (!isIdleForSettings()) {
                    dialog.dismiss()
                    return@setOnClickListener
                }
                dialog.dismiss()
                if (option != currentLocale) {
                    AppCompatDelegate.setApplicationLocales(
                        LocaleListCompat.forLanguageTags(UiLocale.toLanguageTags(option))
                    )
                }
            }
            container.addView(item)
        }
        view.findViewById<TextView>(R.id.settingsAboutText).text =
            getString(R.string.settings_about, version)
        val actionsRow = view.findViewById<LinearLayout>(R.id.settingsActionsRow)
        val closeButton = view.findViewById<MaterialButton>(R.id.settingsCloseButton)
        val systemButton = view.findViewById<MaterialButton>(R.id.settingsSystemButton)
        if (layoutAdaptation.stackDialogActions) {
            actionsRow.orientation = LinearLayout.VERTICAL
            actionsRow.gravity = Gravity.FILL_HORIZONTAL
            actionsRow.removeAllViews()
            actionsRow.addView(systemButton)
            actionsRow.addView(closeButton)
            systemButton.layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            closeButton.layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(8) }
        }
        closeButton.setOnClickListener {
            dialog.dismiss()
        }
        systemButton.setOnClickListener {
            dialog.dismiss()
            openSystemSettings()
        }
        dialog.setContentView(view)
        dialog.show()
    }

    private fun openSystemSettings() {
        startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", packageName, null)
            }
        )
    }

    override fun onDestroy() {
        binding.outputSection.removeCallbacks(updateOutputLayoutRunnable)
        outputLayoutUpdatePending = false
        runCatching { activeRecorder?.stop() }
        dictationJob?.cancel()
        timerJob?.cancel()
        pulseAnimators.forEach { it.cancel() }
        waveformAnimator?.cancel()
        super.onDestroy()
    }

    companion object {
        private const val TIMER_STEP_MS = 250L
        private const val PULSE_DURATION_MS = 1400L
        private const val WAVEFORM_DURATION_MS = 550L
        private const val PULSE_SCALE = 1.25f
        private const val PULSE_ALPHA = 0.7f
    }
}
