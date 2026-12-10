package app.breatheprana

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(
                colorScheme = lightColorScheme(
                    primary = Color(0xFF00796B),
                    secondary = Color(0xFF00897B),
                    background = Color(0xFFF4F8F7),
                    surface = Color.White,
                    onPrimary = Color.White,
                    onBackground = Color(0xFF1A2B2A),
                    onSurface = Color(0xFF1A2B2A)
                )
            ) {
                BreathePranaApp()
            }
        }
    }
}

@Composable
fun BreathePranaApp() {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()

    val presets = remember {
        listOf(
            BreathPattern("Calm 4-4-6", inhaleSec = 4, holdInSec = 4, exhaleSec = 6, holdOutSec = 0),
            BreathPattern("Box 4-4-4-4", inhaleSec = 4, holdInSec = 4, exhaleSec = 4, holdOutSec = 4),
            BreathPattern("Relax 4-7-8", inhaleSec = 4, holdInSec = 7, exhaleSec = 8, holdOutSec = 0),
            BreathPattern("Equal 6-0-6", inhaleSec = 6, holdInSec = 0, exhaleSec = 6, holdOutSec = 0)
        )
    }

    var selectedPresetIndex by remember { mutableIntStateOf(0) }
    var inhaleSec by remember { mutableIntStateOf(presets[0].inhaleSec) }
    var holdInSec by remember { mutableIntStateOf(presets[0].holdInSec) }
    var exhaleSec by remember { mutableIntStateOf(presets[0].exhaleSec) }
    var holdOutSec by remember { mutableIntStateOf(presets[0].holdOutSec) }
    var patternTitle by remember { mutableStateOf(presets[0].name) }

    var selectedSound by remember { mutableStateOf(SoundPreset.OCEAN) }
    var customAudioUri by remember { mutableStateOf<Uri?>(null) }
    var customAudioName by remember { mutableStateOf("No file selected") }
    var volume by remember { mutableFloatStateOf(0.30f) }
    var soundCuesEnabled by remember { mutableStateOf(true) }

    var showSettings by remember { mutableStateOf(false) }
    var showPatternSheet by remember { mutableStateOf(false) }

    val audioEngines = remember { AudioEngines(context) }

    val breathEngine = remember {
        BreathEngine(
            scope = coroutineScope,
            onPhaseTransition = { phase ->
                audioEngines.playPhaseChime(phase, soundCuesEnabled)
            },
            onEnvelopeChanged = { envelope ->
                audioEngines.setBreathEnvelope(envelope, sessionActive = true)
            }
        )
    }

    val uiState by breathEngine.uiState.collectAsState()

    DisposableEffect(Unit) {
        onDispose {
            breathEngine.stop()
            audioEngines.stopAll()
        }
    }

    val audioPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: Exception) {
            }
            customAudioUri = uri
            customAudioName = uri.lastPathSegment?.substringAfterLast('/') ?: "Custom Track"
            selectedSound = SoundPreset.CUSTOM
            audioEngines.setUserVolume(volume)
            audioEngines.startSound(SoundPreset.CUSTOM, uri, sessionActive = false)
        }
    }

    fun stopSessionCompletely() {
        breathEngine.stop()
        audioEngines.stopAll()
    }

    if (showSettings) {
        SettingsScreen(
            inhaleSec = inhaleSec,
            holdInSec = holdInSec,
            exhaleSec = exhaleSec,
            holdOutSec = holdOutSec,
            selectedSound = selectedSound,
            customAudioName = customAudioName,
            volume = volume,
            soundCuesEnabled = soundCuesEnabled,
            onTimingChanged = { newIn, newHoldIn, newEx, newHoldOut ->
                inhaleSec = newIn
                holdInSec = newHoldIn
                exhaleSec = newEx
                holdOutSec = newHoldOut
                patternTitle = "Custom ($newIn-$newHoldIn-$newEx${if (newHoldOut > 0) "-$newHoldOut" else ""})"
            },
            onSelectSound = { preset ->
                selectedSound = preset
                audioEngines.setUserVolume(volume)
                if (preset == SoundPreset.SILENT) {
                    audioEngines.stopAll()
                } else {
                    audioEngines.startSound(preset, customAudioUri, sessionActive = false)
                }
            },
            onPickCustomAudio = {
                audioPickerLauncher.launch(arrayOf("audio/*"))
            },
            onVolumeChanged = { newVol ->
                volume = newVol
                audioEngines.setUserVolume(newVol)
            },
            onToggleCues = { enabled ->
                soundCuesEnabled = enabled
            },
            onBack = {
                audioEngines.stopAll()
                showSettings = false
            }
        )
    } else {
        HomeScreen(
            patternTitle = patternTitle,
            inhaleSec = inhaleSec,
            holdInSec = holdInSec,
            exhaleSec = exhaleSec,
            holdOutSec = holdOutSec,
            uiState = uiState,
            onToggleStartStop = {
                if (uiState.isRunning) {
                    stopSessionCompletely()
                } else {
                    val activePattern = BreathPattern(
                        name = patternTitle,
                        inhaleSec = inhaleSec,
                        holdInSec = holdInSec,
                        exhaleSec = exhaleSec,
                        holdOutSec = holdOutSec
                    )
                    audioEngines.setUserVolume(volume)
                    audioEngines.setBreathEnvelope(0f, sessionActive = true)
                    audioEngines.startSound(selectedSound, customAudioUri, sessionActive = true)
                    breathEngine.start(activePattern)
                }
            },
            onOpenPatternPicker = {
                stopSessionCompletely()
                showPatternSheet = true
            },
            onOpenSettings = {
                stopSessionCompletely()
                showSettings = true
            }
        )
    }

    if (showPatternSheet) {
        AlertDialog(
            onDismissRequest = { showPatternSheet = false },
            title = { Text("Select Breathing Pattern", fontWeight = FontWeight.SemiBold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    presets.forEachIndexed { index, preset ->
                        val timingLabel = if (preset.holdOutSec > 0) {
                            "${preset.inhaleSec}s In • ${preset.holdInSec}s Hold • ${preset.exhaleSec}s Out • ${preset.holdOutSec}s Hold"
                        } else {
                            "${preset.inhaleSec}s In • ${preset.holdInSec}s Hold • ${preset.exhaleSec}s Out"
                        }
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    selectedPresetIndex = index
                                    inhaleSec = preset.inhaleSec
                                    holdInSec = preset.holdInSec
                                    exhaleSec = preset.exhaleSec
                                    holdOutSec = preset.holdOutSec
                                    patternTitle = preset.name
                                    showPatternSheet = false
                                },
                            color = if (selectedPresetIndex == index) Color(0xFFE0F2F1) else Color(0xFFF7FAFA),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(preset.name, fontWeight = FontWeight.Bold, color = Color(0xFF00695C))
                                Text(timingLabel, fontSize = 13.sp, color = Color(0xFF4F6362))
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showPatternSheet = false }) {
                    Text("Close")
                }
            }
        )
    }
}

@Composable
fun HomeScreen(
    patternTitle: String,
    inhaleSec: Int,
    holdInSec: Int,
    exhaleSec: Int,
    holdOutSec: Int,
    uiState: BreathUiState,
    onToggleStartStop: () -> Unit,
    onOpenPatternPicker: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val targetScale = when {
        !uiState.isRunning -> 0.58f
        uiState.phase == BreathPhase.INHALE -> 0.58f + (0.42f * uiState.phaseProgress)
        uiState.phase == BreathPhase.HOLD_IN -> 1.0f
        uiState.phase == BreathPhase.EXHALE -> 1.0f - (0.42f * uiState.phaseProgress)
        else -> 0.58f
    }

    val animatedScale by animateFloatAsState(
        targetValue = targetScale,
        animationSpec = tween(durationMillis = 80),
        label = "BreathCircleScale"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFFF4F8F7))
            .padding(horizontal = 20.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        // Top Bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(
                    text = "Breathe Prana",
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF004D40)
                )
                Text(
                    text = if (uiState.isRunning) "Cycle ${uiState.cycleCount + 1}" else "Offline Guided Pranayama",
                    fontSize = 13.sp,
                    color = Color(0xFF546E7A)
                )
            }
            IconButton(
                onClick = onOpenSettings,
                modifier = Modifier
                    .size(44.dp)
                    .background(Color.White, CircleShape)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Settings,
                    contentDescription = "Settings",
                    tint = Color(0xFF00695C)
                )
            }
        }

        // Pattern Card
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = Color.White,
            shadowElevation = 2.dp
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = patternTitle,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 16.sp,
                        color = Color(0xFF1A2B2A)
                    )
                    val summary = if (holdOutSec > 0) {
                        "In ${inhaleSec}s • Hold ${holdInSec}s • Out ${exhaleSec}s • Hold ${holdOutSec}s"
                    } else {
                        "In ${inhaleSec}s • Hold ${holdInSec}s • Out ${exhaleSec}s"
                    }
                    Text(text = summary, fontSize = 13.sp, color = Color(0xFF546E7A))
                }
                TextButton(onClick = onOpenPatternPicker) {
                    Text("Change Pattern", fontWeight = FontWeight.SemiBold, color = Color(0xFF00796B))
                }
            }
        }

        // Animated Breathing Circle
        Box(
            modifier = Modifier.size(290.dp),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val maxRadius = size.minDimension / 2f
                val activeRadius = maxRadius * animatedScale
                drawCircle(
                    color = Color(0x1A00897B),
                    radius = maxRadius,
                    center = Offset(size.width / 2f, size.height / 2f)
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color(0xFF4DB6AC), Color(0xFF00796B)),
                        center = Offset(size.width / 2f, size.height / 2f),
                        radius = activeRadius.coerceAtLeast(10f)
                    ),
                    radius = activeRadius,
                    center = Offset(size.width / 2f, size.height / 2f)
                )
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = uiState.phase.label,
                    fontSize = 30.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
                if (uiState.isRunning) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "${uiState.secondsRemaining}s",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Medium,
                        color = Color(0xFFE0F2F1)
                    )
                }
            }
        }

        // Start / Stop Button
        Button(
            onClick = onToggleStartStop,
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp),
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = if (uiState.isRunning) Color(0xFFD84315) else Color(0xFF00796B)
            )
        ) {
            Text(
                text = if (uiState.isRunning) "Stop Session" else "Start Breathing",
                fontSize = 18.sp,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
fun SettingsScreen(
    inhaleSec: Int,
    holdInSec: Int,
    exhaleSec: Int,
    holdOutSec: Int,
    selectedSound: SoundPreset,
    customAudioName: String,
    volume: Float,
    soundCuesEnabled: Boolean,
    onTimingChanged: (Int, Int, Int, Int) -> Unit,
    onSelectSound: (SoundPreset) -> Unit,
    onPickCustomAudio: () -> Unit,
    onVolumeChanged: (Float) -> Unit,
    onToggleCues: (Boolean) -> Unit,
    onBack: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFFF4F8F7))
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Header
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.Rounded.ArrowBack,
                    contentDescription = "Back",
                    tint = Color(0xFF004D40)
                )
            }
            Text(
                text = "Settings",
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFF004D40)
            )
        }

        // Timing Controls Card (up to 18s with manual input + slider)
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = Color.White,
            shadowElevation = 2.dp
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Breath Timings (Seconds)", fontWeight = FontWeight.Bold, fontSize = 16.sp)

                TimingSliderRow(
                    label = "Inhale",
                    value = inhaleSec,
                    minVal = 1,
                    maxVal = 18,
                    onValueChange = { onTimingChanged(it, holdInSec, exhaleSec, holdOutSec) }
                )
                TimingSliderRow(
                    label = "Hold (After Inhale)",
                    value = holdInSec,
                    minVal = 0,
                    maxVal = 18,
                    onValueChange = { onTimingChanged(inhaleSec, it, exhaleSec, holdOutSec) }
                )
                TimingSliderRow(
                    label = "Exhale",
                    value = exhaleSec,
                    minVal = 1,
                    maxVal = 18,
                    onValueChange = { onTimingChanged(inhaleSec, holdInSec, it, holdOutSec) }
                )
                TimingSliderRow(
                    label = "Hold (After Exhale)",
                    value = holdOutSec,
                    minVal = 0,
                    maxVal = 18,
                    onValueChange = { onTimingChanged(inhaleSec, holdInSec, exhaleSec, it) }
                )
            }
        }

        // Sound Selection Card
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = Color.White,
            shadowElevation = 2.dp
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Breath-Synced Ambient Sound", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Text(
                    text = "Rises gently during Inhale, holds steady during Hold, and fades down during Exhale.",
                    fontSize = 12.sp,
                    color = Color(0xFF546E7A)
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val presets = listOf(
                        SoundPreset.SILENT,
                        SoundPreset.OCEAN,
                        SoundPreset.RIVER,
                        SoundPreset.WARM
                    )
                    presets.forEach { preset ->
                        val isSelected = selectedSound == preset
                        FilterChip(
                            selected = isSelected,
                            onClick = { onSelectSound(preset) },
                            label = { Text(preset.label) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                OutlinedButton(
                    onClick = onPickCustomAudio,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(
                        text = if (selectedSound == SoundPreset.CUSTOM) {
                            "Custom Audio: $customAudioName"
                        } else {
                            "Choose Custom MP3 / WAV"
                        }
                    )
                }

                // Volume Slider
                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Peak Breath Volume", fontWeight = FontWeight.Medium)
                        Text("${(volume * 100).roundToInt()}%", fontWeight = FontWeight.Bold, color = Color(0xFF00796B))
                    }
                    Slider(
                        value = volume,
                        onValueChange = onVolumeChanged,
                        valueRange = 0f..1f
                    )
                }

                // Phase Transition Cues Toggle
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Phase Transition Bell Cues", fontWeight = FontWeight.Medium)
                        Text("Soft chime at each phase change", fontSize = 12.sp, color = Color(0xFF546E7A))
                    }
                    Switch(
                        checked = soundCuesEnabled,
                        onCheckedChange = onToggleCues
                    )
                }
            }
        }
    }
}

@Composable
fun TimingSliderRow(
    label: String,
    value: Int,
    minVal: Int,
    maxVal: Int,
    onValueChange: (Int) -> Unit
) {
    var textValue by remember(value) { mutableStateOf(value.toString()) }

    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(label, fontWeight = FontWeight.Medium, fontSize = 14.sp)
            OutlinedTextField(
                value = textValue,
                onValueChange = { raw ->
                    textValue = raw.filter { it.isDigit() }.take(2)
                    val parsed = textValue.toIntOrNull()
                    if (parsed != null) {
                        onValueChange(parsed.coerceIn(minVal, maxVal))
                    }
                },
                modifier = Modifier.width(68.dp),
                singleLine = true,
                textStyle = LocalTextStyle.current.copy(textAlign = TextAlign.Center, fontSize = 14.sp),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
            )
        }
        Slider(
            value = value.toFloat(),
            onValueChange = { onValueChange(it.roundToInt().coerceIn(minVal, maxVal)) },
            valueRange = minVal.toFloat()..maxVal.toFloat()
        )
    }
}
