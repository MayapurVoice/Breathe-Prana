package app.breatheprana

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.viewmodel.compose.viewModel

private val SkyTop = Color(0xFFFFF4DC)
private val SkyMid = Color(0xFFFFDF9E)
private val SkyHorizon = Color(0xFFF6B26B)
private val SaffronAccent = Color(0xFFE68A00)
private val SaffronDeep = Color(0xFFCC7000)
private val TextBrown = Color(0xFF4A2500)
private val TextMutedBrown = Color(0xFF7A5328)
private val CreamOrb = Color(0xFFFFFAF0)
private val SettingsSurface = Color(0xFFFFF3DC)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        setContent {
            MaterialTheme(
                colorScheme = lightColorScheme(
                    background = SkyTop,
                    surface = SettingsSurface,
                    primary = SaffronAccent,
                    onPrimary = Color.White,
                    onBackground = TextBrown,
                    onSurface = TextBrown
                )
            ) {
                BreathePranaApp()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BreathePranaApp(vm: BreathViewModel = viewModel()) {
    var showSettings by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP && !vm.backgroundPlayEnabled) {
                vm.stopSession()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    fun openSettingsAndStopSession() {
        vm.stopSession()
        showSettings = true
    }

    val audioPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            try {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: Exception) {}
            val name = queryFileName(context, uri) ?: "Custom Audio"
            vm.updateCustomAudio(uri, name, previewInSettings = showSettings)
        }
    }

    val targetScale = when (vm.currentPhase) {
        BreathPhase.READY -> 0.52f
        BreathPhase.INHALE -> 0.42f + (0.50f * vm.phaseProgress)
        BreathPhase.HOLD -> 0.92f
        BreathPhase.EXHALE -> 0.92f - (0.50f * vm.phaseProgress)
    }

    val animatedScale by animateFloatAsState(
        targetValue = targetScale,
        animationSpec = tween(durationMillis = 80, easing = FastOutSlowInEasing),
        label = "breathScale"
    )

    Box(modifier = Modifier.fillMaxSize()) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(SkyTop, SkyMid, SkyHorizon)
                )
            )
            val sunCenter = Offset(size.width * 0.5f, size.height * 0.76f)
            val sunRadius = size.width * 0.24f

            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFFFFF8DC).copy(alpha = 0.85f),
                        Color(0xFFFFD54F).copy(alpha = 0.35f),
                        Color.Transparent
                    ),
                    center = sunCenter,
                    radius = sunRadius * 2.4f
                ),
                radius = sunRadius * 2.4f,
                center = sunCenter
            )

            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFFFFFDE7),
                        Color(0xFFFFECB3).copy(alpha = 0.92f)
                    ),
                    center = sunCenter,
                    radius = sunRadius
                ),
                radius = sunRadius,
                center = sunCenter
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 14.dp, bottom = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Breathe Prana",
                    fontSize = 24.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = TextBrown
                )
                FilledTonalIconButton(
                    onClick = { openSettingsAndStopSession() },
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = CreamOrb.copy(alpha = 0.88f),
                        contentColor = SaffronDeep
                    )
                ) {
                    Icon(Icons.Rounded.Settings, contentDescription = "Settings")
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = CircleShape,
                    color = SaffronAccent,
                    shadowElevation = 2.dp
                ) {
                    Text(
                        text = "Current Pattern: ${vm.patternCode}",
                        color = Color.White,
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                    )
                }

                OutlinedButton(
                    onClick = { openSettingsAndStopSession() },
                    shape = CircleShape,
                    border = BorderStroke(1.dp, SaffronDeep.copy(alpha = 0.45f)),
                    colors = ButtonDefaults.outlinedButtonColors(
                        containerColor = CreamOrb.copy(alpha = 0.85f),
                        contentColor = TextBrown
                    ),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp)
                ) {
                    Text(
                        text = "Change Pattern",
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }

            Spacer(modifier = Modifier.weight(1f))

            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.size(290.dp)
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val center = Offset(size.width / 2f, size.height / 2f)
                    val maxRadius = size.minDimension / 2f
                    val currentRadius = maxRadius * animatedScale

                    drawCircle(
                        color = SaffronDeep.copy(alpha = 0.25f),
                        radius = maxRadius * 0.92f,
                        center = center,
                        style = Stroke(width = 2.dp.toPx())
                    )

                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                SaffronAccent.copy(alpha = 0.30f),
                                Color(0xFFFFB74D).copy(alpha = 0.12f),
                                Color.Transparent
                            ),
                            center = center,
                            radius = (currentRadius * 1.16f).coerceAtLeast(1f)
                        ),
                        radius = currentRadius * 1.16f,
                        center = center
                    )

                    drawCircle(
                        color = CreamOrb.copy(alpha = 0.92f),
                        radius = currentRadius,
                        center = center
                    )
                    drawCircle(
                        color = SaffronDeep,
                        radius = currentRadius,
                        center = center,
                        style = Stroke(width = 3.5.dp.toPx(), cap = StrokeCap.Round)
                    )
                }

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = vm.currentPhase.label,
                        fontSize = if (vm.isRunning) 25.sp else 22.sp,
                        fontWeight = FontWeight.Medium,
                        color = TextBrown,
                        textAlign = TextAlign.Center
                    )
                    if (vm.isRunning) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "${vm.secondsLeftInPhase}s",
                            fontSize = 38.sp,
                            fontWeight = FontWeight.Bold,
                            color = SaffronDeep,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.weight(1f))

            if (vm.completedCycles > 0 || vm.isRunning) {
                Text(
                    text = "Completed Cycles: ${vm.completedCycles}",
                    color = TextBrown,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(bottom = 12.dp)
                )
            }

            Button(
                onClick = { vm.toggleSession() },
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (vm.isRunning) SaffronDeep else SaffronAccent,
                    contentColor = Color.White
                ),
                modifier = Modifier
                    .height(58.dp)
                    .width(196.dp)
            ) {
                Icon(
                    imageVector = if (vm.isRunning) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                    contentDescription = null
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (vm.isRunning) "Stop" else "Begin",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(68.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Courtesy - Mayapur Voice",
                    color = Color.White,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center
                )
            }
        }
    }

    if (showSettings) {
        ModalBottomSheet(
            onDismissRequest = {
                vm.stopPreviewIfNotRunning()
                showSettings = false
            },
            containerColor = SettingsSurface
        ) {
            SettingsContent(
                vm = vm,
                onPickAudio = { audioPicker.launch(arrayOf("audio/mpeg", "audio/wav", "audio/x-wav", "audio/*")) }
            )
        }
    }
}

@Composable
private fun SettingsContent(vm: BreathViewModel, onPickAudio: () -> Unit) {
    val isCustom = vm.selectedPreset == PatternPreset.CUSTOM

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 6.dp)
            .padding(bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Breathing Pattern",
            fontSize = 18.sp,
            fontWeight = FontWeight.SemiBold,
            color = TextBrown
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            PatternPreset.entries.forEach { preset ->
                val selected = vm.selectedPreset == preset
                Button(
                    onClick = { vm.selectPreset(preset) },
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (selected) SaffronAccent else CreamOrb,
                        contentColor = if (selected) Color.White else TextBrown
                    ),
                    border = if (selected) null else BorderStroke(1.dp, SaffronDeep.copy(alpha = 0.35f)),
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = preset.label,
                        fontSize = if (preset == PatternPreset.CUSTOM) 12.5.sp else 13.5.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Clip
                    )
                }
            }
        }

        Text(
            text = "Choose Custom to set your own timings (max 18s).",
            fontSize = 12.5.sp,
            color = TextMutedBrown
        )

        TimingSliderWithInput(
            label = "Inhale",
            value = vm.inhaleSec,
            range = 1..18,
            enabled = isCustom
        ) { vm.updateCustomTimings(it, vm.holdSec, vm.exhaleSec) }

        TimingSliderWithInput(
            label = "Hold",
            value = vm.holdSec,
            range = 0..18,
            enabled = isCustom
        ) { vm.updateCustomTimings(vm.inhaleSec, it, vm.exhaleSec) }

        TimingSliderWithInput(
            label = "Exhale",
            value = vm.exhaleSec,
            range = 1..18,
            enabled = isCustom
        ) { vm.updateCustomTimings(vm.inhaleSec, vm.holdSec, it) }

        HorizontalDivider(color = SaffronDeep.copy(alpha = 0.18f))

        Text(
            text = "Background Nature & Custom Audio",
            fontSize = 18.sp,
            fontWeight = FontWeight.SemiBold,
            color = TextBrown
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf(NaturePreset.NONE, NaturePreset.OCEAN, NaturePreset.RIVER, NaturePreset.WARM).forEach { preset ->
                val selected = vm.selectedNature == preset
                Button(
                    onClick = { vm.updateNaturePreset(preset, previewInSettings = true) },
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (selected) SaffronAccent else CreamOrb,
                        contentColor = if (selected) Color.White else TextBrown
                    ),
                    border = if (selected) null else BorderStroke(1.dp, SaffronDeep.copy(alpha = 0.35f)),
                    contentPadding = PaddingValues(horizontal = 4.dp, vertical = 9.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = preset.label,
                        fontSize = 13.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Clip
                    )
                }
            }
        }

        OutlinedButton(
            onClick = onPickAudio,
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, SaffronDeep.copy(alpha = 0.45f)),
            colors = ButtonDefaults.outlinedButtonColors(
                containerColor = CreamOrb,
                contentColor = TextBrown
            ),
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Rounded.AudioFile, contentDescription = null, tint = SaffronDeep)
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = if (vm.selectedNature == NaturePreset.CUSTOM) "Selected: ${vm.customAudioName}" else "Upload Custom MP3 / WAV",
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Column {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Background Audio Volume", color = TextMutedBrown, fontSize = 14.sp)
                Text("${(vm.natureVolume * 100).toInt()}%", color = SaffronDeep, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            }
            Slider(
                value = vm.natureVolume,
                onValueChange = { vm.updateNatureVolume(it) },
                colors = SliderDefaults.colors(
                    thumbColor = SaffronAccent,
                    activeTrackColor = SaffronAccent
                )
            )
        }

        HorizontalDivider(color = SaffronDeep.copy(alpha = 0.18f))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Phase Transition Bell Cues", fontSize = 16.sp, color = TextBrown)
            Switch(
                checked = vm.cuesEnabled,
                onCheckedChange = {
                    vm.cuesEnabled = it
                    vm.saveSettings()
                },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color.White,
                    checkedTrackColor = SaffronAccent
                )
            )
        }

        if (vm.cuesEnabled) {
            Column {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Cue Chime Volume", color = TextMutedBrown, fontSize = 14.sp)
                    Text("${(vm.cueVolume * 100).toInt()}%", color = SaffronDeep, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                }
                Slider(
                    value = vm.cueVolume,
                    onValueChange = {
                        vm.cueVolume = it
                        vm.saveSettings()
                    },
                    colors = SliderDefaults.colors(
                        thumbColor = SaffronAccent,
                        activeTrackColor = SaffronAccent
                    )
                )
            }
        }

        HorizontalDivider(color = SaffronDeep.copy(alpha = 0.18f))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                Text("Play in Background", fontSize = 16.sp, color = TextBrown)
                Text(
                    text = "Keep audio running when switching apps or locking screen",
                    fontSize = 12.sp,
                    color = TextMutedBrown
                )
            }
            Switch(
                checked = vm.backgroundPlayEnabled,
                onCheckedChange = {
                    vm.backgroundPlayEnabled = it
                    vm.saveSettings()
                },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = Color.White,
                    checkedTrackColor = SaffronAccent
                )
            )
        }

        Spacer(modifier = Modifier.height(18.dp))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "No Ads. No Account.",
                color = TextMutedBrown,
                fontSize = 13.sp,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(8.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Courtesy - Mayapur Voice",
                    color = Color(0xFF9C6615),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Composable
private fun TimingSliderWithInput(
    label: String,
    value: Int,
    range: IntRange,
    enabled: Boolean,
    onChange: (Int) -> Unit
) {
    val labelColor = if (enabled) TextBrown else TextMutedBrown.copy(alpha = 0.45f)
    val boxTextColor = if (enabled) SaffronDeep else TextMutedBrown.copy(alpha = 0.45f)
    val boxBorderColor = if (enabled) SaffronDeep.copy(alpha = 0.55f) else Color.Gray.copy(alpha = 0.30f)
    val boxBgColor = if (enabled) CreamOrb else CreamOrb.copy(alpha = 0.45f)
    val focusManager = LocalFocusManager.current

    var textValue by remember(value) { mutableStateOf(value.toString()) }

    fun commitText() {
        val parsed = textValue.toIntOrNull()
        if (parsed != null) {
            val clamped = parsed.coerceIn(range.first, range.last)
            textValue = clamped.toString()
            onChange(clamped)
        } else {
            textValue = value.toString()
        }
    }

    Column {
        Text(
            text = label,
            color = labelColor,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Slider(
                value = value.toFloat(),
                onValueChange = {
                    val v = it.toInt()
                    textValue = v.toString()
                    onChange(v)
                },
                valueRange = range.first.toFloat()..range.last.toFloat(),
                enabled = enabled,
                colors = SliderDefaults.colors(
                    thumbColor = SaffronAccent,
                    activeTrackColor = SaffronAccent,
                    disabledThumbColor = Color.Gray.copy(alpha = 0.45f),
                    disabledActiveTrackColor = Color.Gray.copy(alpha = 0.30f),
                    disabledInactiveTrackColor = Color.Gray.copy(alpha = 0.18f)
                ),
                modifier = Modifier.weight(1f)
            )

            Surface(
                shape = RoundedCornerShape(10.dp),
                color = boxBgColor,
                border = BorderStroke(1.2.dp, boxBorderColor),
                modifier = Modifier
                    .width(52.dp)
                    .height(40.dp)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.fillMaxSize()
                ) {
                    BasicTextField(
                        value = textValue,
                        onValueChange = { raw ->
                            val digits = raw.filter { it.isDigit() }.take(2)
                            textValue = digits
                            val parsed = digits.toIntOrNull()
                            if (parsed != null && parsed in range) {
                                onChange(parsed)
                            }
                        },
                        enabled = enabled,
                        singleLine = true,
                        textStyle = TextStyle(
                            color = boxTextColor,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center
                        ),
                        cursorBrush = SolidColor(SaffronAccent),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Number,
                            imeAction = ImeAction.Done
                        ),
                        keyboardActions = KeyboardActions(
                            onDone = {
                                commitText()
                                focusManager.clearFocus()
                            }
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .onFocusChanged { focusState ->
                                if (!focusState.isFocused) {
                                    commitText()
                                }
                            }
                    )
                }
            }

            Text(
                text = "s",
                color = labelColor,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium
            )
        }
    }
}

private fun queryFileName(context: android.content.Context, uri: Uri): String? {
    context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
        val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
        if (cursor.moveToFirst() && nameIdx >= 0) return cursor.getString(nameIdx)
    }
    return uri.lastPathSegment
}
