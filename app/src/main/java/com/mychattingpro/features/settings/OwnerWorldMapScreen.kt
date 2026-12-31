package com.mychattingpro.features.settings

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.mychattingpro.core.common.Country
import com.mychattingpro.core.common.CountryCatalog
import com.mychattingpro.core.theme.OnlineGreen
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

private data class CountryUsageRow(
    val country: Country,
    val localizedName: String,
    val totalUsers: Int,
    val onlineUsers: Int
)

private data class StarPoint(
    val xFraction: Float,
    val yFraction: Float,
    val radiusDp: Float,
    val phase: Float
)

/**
 * Normalized (x, y) marker positions matching the pre-bundled Europe / Africa / Asia / Indian
 * subcontinent Earth satellite artwork (`R.drawable.img_real_earth_space`).
 */
private val globeMarkerPositions: Map<String, Pair<Float, Float>> = mapOf(
    "BD" to (0.71f to 0.44f),
    "IN" to (0.65f to 0.47f),
    "PK" to (0.60f to 0.39f),
    "NP" to (0.67f to 0.39f),
    "LK" to (0.67f to 0.56f),
    "MM" to (0.76f to 0.46f),
    "TH" to (0.79f to 0.50f),
    "MY" to (0.80f to 0.58f),
    "SG" to (0.81f to 0.61f),
    "ID" to (0.84f to 0.65f),
    "CN" to (0.77f to 0.34f),
    "JP" to (0.87f to 0.32f),
    "KR" to (0.84f to 0.33f),
    "PH" to (0.85f to 0.49f),
    "VN" to (0.81f to 0.48f),
    "SA" to (0.50f to 0.44f),
    "AE" to (0.55f to 0.44f),
    "QA" to (0.53f to 0.42f),
    "KW" to (0.51f to 0.39f),
    "OM" to (0.57f to 0.47f),
    "IR" to (0.56f to 0.36f),
    "IQ" to (0.49f to 0.36f),
    "JO" to (0.44f to 0.39f),
    "TR" to (0.43f to 0.30f),
    "EG" to (0.41f to 0.43f),
    "LY" to (0.32f to 0.41f),
    "DZ" to (0.24f to 0.39f),
    "MA" to (0.18f to 0.39f),
    "NG" to (0.28f to 0.55f),
    "GH" to (0.21f to 0.56f),
    "KE" to (0.45f to 0.60f),
    "ET" to (0.46f to 0.54f),
    "ZA" to (0.37f to 0.78f),
    "GB" to (0.24f to 0.22f),
    "IE" to (0.20f to 0.22f),
    "FR" to (0.27f to 0.27f),
    "ES" to (0.22f to 0.32f),
    "PT" to (0.19f to 0.33f),
    "DE" to (0.33f to 0.23f),
    "NL" to (0.29f to 0.22f),
    "BE" to (0.28f to 0.24f),
    "CH" to (0.31f to 0.27f),
    "IT" to (0.34f to 0.30f),
    "GR" to (0.39f to 0.33f),
    "PL" to (0.38f to 0.22f),
    "RO" to (0.41f to 0.27f),
    "UA" to (0.45f to 0.23f),
    "SE" to (0.36f to 0.16f),
    "NO" to (0.32f to 0.15f),
    "FI" to (0.41f to 0.15f),
    "RU" to (0.56f to 0.19f),
    "US" to (0.14f to 0.33f),
    "CA" to (0.17f to 0.23f),
    "MX" to (0.14f to 0.45f),
    "BR" to (0.16f to 0.64f),
    "AR" to (0.20f to 0.77f),
    "AU" to (0.86f to 0.73f),
    "NZ" to (0.89f to 0.80f)
)

@Composable
fun OwnerWorldMapScreen(
    viewModel: SettingsViewModel,
    onBack: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val language by viewModel.language.collectAsStateWithLifecycle()

    // Strict Owner Monitor lock guard: never display global user counts if locked
    LaunchedEffect(uiState.ownerActivity) {
        if (uiState.ownerActivity == null && !uiState.isLoadingOwnerActivity) {
            onBack()
        }
    }
    if (uiState.ownerActivity == null) {
        return
    }

    var searchQuery by remember { mutableStateOf("") }
    var showActiveOnly by remember { mutableStateOf(false) }
    var selectedCountryIso by remember { mutableStateOf<String?>(null) }
    // Countries are hidden initially; shown only when tapping the corner house icon
    var showCountryPanel by remember { mutableStateOf(false) }

    BackHandler {
        when {
            showCountryPanel -> showCountryPanel = false
            selectedCountryIso != null -> selectedCountryIso = null
            else -> onBack()
        }
    }

    val usageByIso = remember(uiState.ownerActivity?.users) {
        val users = uiState.ownerActivity?.users.orEmpty()
            .distinctBy { it.userId }
        val grouped = users.groupBy { user ->
            val liveIso = user.approxCountry
                ?.trim()
                ?.uppercase()
                ?.takeIf { it.length == 2 && it != "XX" && it != "T1" }
            liveIso ?: user.countryIso2.uppercase().ifBlank { "XX" }
        }
        grouped.mapValues { (_, list) ->
            list.size to list.count { it.isOnline }
        }
    }

    val allCountryRows = remember(usageByIso, language) {
        CountryCatalog.allCountries.map { country ->
            val counts = usageByIso[country.iso2.uppercase()] ?: (0 to 0)
            CountryUsageRow(
                country = country,
                localizedName = CountryCatalog.localizedName(country, language),
                totalUsers = counts.first,
                onlineUsers = counts.second
            )
        }.sortedWith(
            compareByDescending<CountryUsageRow> { it.totalUsers }
                .thenByDescending { it.onlineUsers }
                .thenBy { it.localizedName }
        )
    }

    val activeCountryCount = remember(allCountryRows) {
        allCountryRows.count { it.totalUsers > 0 }
    }

    val totalUsersCount = remember(uiState.ownerActivity?.summary, allCountryRows) {
        uiState.ownerActivity?.summary?.totalRegisteredUsers ?: allCountryRows.sumOf { it.totalUsers }
    }

    val selectedRow = remember(selectedCountryIso, allCountryRows) {
        val iso = selectedCountryIso ?: return@remember null
        allCountryRows.firstOrNull { it.country.iso2.equals(iso, ignoreCase = true) }
    }

    val filteredRows = remember(allCountryRows, searchQuery, showActiveOnly) {
        val q = searchQuery.trim().lowercase()
        allCountryRows.filter { row ->
            val passesFilter = !showActiveOnly || row.totalUsers > 0
            val passesSearch = q.isEmpty() ||
                row.localizedName.lowercase().contains(q) ||
                row.country.name.lowercase().contains(q) ||
                row.country.iso2.lowercase().contains(q)
            passesFilter && passesSearch
        }
    }

    val stars = remember {
        List(90) { idx ->
            val seedA = ((idx * 73 + 19) % 100) / 100f
            val seedB = ((idx * 41 + 57) % 100) / 100f
            val radius = 0.7f + (idx % 3) * 0.55f
            val phase = (idx * 0.63f) % (2f * PI.toFloat())
            StarPoint(seedA, seedB, radius, phase)
        }
    }

    val infinite = rememberInfiniteTransition(label = "world_earth_space")
    val starTime by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 7000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "star_twinkle"
    )
    val earthBreath by infinite.animateFloat(
        initialValue = 0.985f,
        targetValue = 1.015f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "earth_breath"
    )
    val pinPulse by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "pin_pulse"
    )

    // Full 3D all-direction trackball Earth rotation (quaternion — zero gimbal lock):
    // - Drag UP, DOWN, LEFT, RIGHT, or DIAGONALLY to roll/spin the sphere in EVERY direction
    // - Two-finger twist rotates around the front-to-back axis too
    // - Release/flick coasts smoothly for ~12-15 seconds in the exact 3D direction you flicked it
    // - When a country is selected, smoothly settles upright so the country pin aligns accurately
    var earthOrientation by remember { mutableStateOf(GlobeQuaternion.IDENTITY) }
    var angVelX by remember { mutableFloatStateOf(0f) } // rad/sec around +X (up/down pitch)
    var angVelY by remember { mutableFloatStateOf(0.28f) } // gentle horizontal drift (rad/sec)
    var angVelZ by remember { mutableFloatStateOf(0f) } // rad/sec around +Z (twist roll)
    var lastDriftAxisX by remember { mutableFloatStateOf(0f) }
    var lastDriftAxisY by remember { mutableFloatStateOf(1f) }
    var lastDriftAxisZ by remember { mutableFloatStateOf(0f) }
    var isDraggingGlobe by remember { mutableStateOf(false) }

    LaunchedEffect(selectedRow?.country?.iso2, isDraggingGlobe) {
        if (isDraggingGlobe) return@LaunchedEffect
        if (selectedRow != null) {
            angVelX = 0f
            angVelY = 0f
            angVelZ = 0f
            var lastNanos = withFrameNanos { it }
            var settled = false
            while (!settled) {
                val nowNanos = withFrameNanos { it }
                val dt = ((nowNanos - lastNanos) / 1_000_000_000f).coerceIn(0.001f, 0.05f)
                lastNanos = nowNanos
                val next = earthOrientation.slerpTowardIdentity((dt * 6.5f).coerceIn(0f, 1f))
                earthOrientation = next
                if (abs(next.w) > 0.9994f) {
                    earthOrientation = GlobeQuaternion.IDENTITY
                    settled = true
                }
            }
        } else {
            val minDriftRadPerSec = 0.26f
            val coastFriction = 0.22f // Very low damping => flick spins smoothly for ~12-15 seconds
            var lastNanos = withFrameNanos { it }
            while (true) {
                val nowNanos = withFrameNanos { it }
                val dt = ((nowNanos - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                lastNanos = nowNanos

                val speed = sqrt(angVelX * angVelX + angVelY * angVelY + angVelZ * angVelZ)
                if (speed > minDriftRadPerSec + 0.01f) {
                    val decay = exp(-coastFriction * dt)
                    val nextSpeed = (speed * decay).coerceAtLeast(minDriftRadPerSec)
                    val scale = nextSpeed / speed
                    angVelX *= scale
                    angVelY *= scale
                    angVelZ *= scale
                    val step = GlobeQuaternion.fromAxisAngle(angVelX, angVelY, angVelZ, speed * dt)
                    earthOrientation = (step * earthOrientation).normalized()
                } else {
                    angVelX = lastDriftAxisX * minDriftRadPerSec
                    angVelY = lastDriftAxisY * minDriftRadPerSec
                    angVelZ = lastDriftAxisZ * minDriftRadPerSec
                    val step = GlobeQuaternion.fromAxisAngle(
                        lastDriftAxisX,
                        lastDriftAxisY,
                        lastDriftAxisZ,
                        minDriftRadPerSec * dt
                    )
                    earthOrientation = (step * earthOrientation).normalized()
                }
            }
        }
    }

    val earthZoom by animateFloatAsState(
        targetValue = if (selectedRow != null) 1.045f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessLow
        ),
        label = "earth_zoom"
    )

    val spaceTop = Color(0xFF02050D)
    val spaceMid = Color(0xFF061124)
    val cyanGlow = Color(0xFF38BDF8)
    val tealAccent = Color(0xFF2DD4BF)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(spaceTop, spaceMid, spaceTop)
                )
            )
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .testTag("owner_world_map_screen")
    ) {
        // Twinkling outer space starfield
        Canvas(modifier = Modifier.fillMaxSize()) {
            stars.forEach { star ->
                val twinkle = 0.32f + 0.68f * ((sin(starTime + star.phase) + 1f) * 0.5f)
                drawCircle(
                    color = Color.White.copy(alpha = twinkle * 0.75f),
                    radius = star.radiusDp.dp.toPx(),
                    center = Offset(star.xFraction * size.width, star.yFraction * size.height)
                )
            }
        }

        // Centered spinning real Earth stage (clean, no country list shown upfront)
        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            RealEarthHeroStage(
                selectedRow = selectedRow,
                earthOrientation = earthOrientation,
                earthScale = earthBreath * earthZoom,
                orbitPhase = starTime,
                pinPulse = pinPulse,
                onDragStart = {
                    isDraggingGlobe = true
                    angVelX = 0f
                    angVelY = 0f
                    angVelZ = 0f
                },
                onRotate3D = { ax, ay, az, angleRad ->
                    val delta = GlobeQuaternion.fromAxisAngle(ax, ay, az, angleRad)
                    earthOrientation = (delta * earthOrientation).normalized()
                },
                onDragEnd3D = { wx, wy, wz ->
                    val rawSpeed = sqrt(wx * wx + wy * wy + wz * wz)
                    val maxSpeed = 18f // rad/sec cap for ultra-smooth visual spinning
                    val scale = if (rawSpeed > maxSpeed) maxSpeed / rawSpeed else 1f
                    val fwx = wx * scale
                    val fwy = wy * scale
                    val fwz = wz * scale
                    val finalSpeed = sqrt(fwx * fwx + fwy * fwy + fwz * fwz)
                    if (finalSpeed > 0.25f) {
                        angVelX = fwx
                        angVelY = fwy
                        angVelZ = fwz
                        lastDriftAxisX = fwx / finalSpeed
                        lastDriftAxisY = fwy / finalSpeed
                        lastDriftAxisZ = fwz / finalSpeed
                    } else {
                        angVelX = lastDriftAxisX * 0.26f
                        angVelY = lastDriftAxisY * 0.26f
                        angVelZ = lastDriftAxisZ * 0.26f
                    }
                    isDraggingGlobe = false
                },
                onClearSelection = { selectedCountryIso = null }
            )

            Spacer(modifier = Modifier.height(22.dp))

            AnimatedVisibility(
                visible = selectedRow != null,
                enter = fadeIn(tween(240)) + slideInVertically { it / 3 } + scaleIn(initialScale = 0.96f),
                exit = fadeOut(tween(180)) + slideOutVertically { it / 4 } + scaleOut(targetScale = 0.96f)
            ) {
                selectedRow?.let { row ->
                    AnimatedContent(
                        targetState = row,
                        transitionSpec = {
                            (fadeIn(tween(220)) + scaleIn(initialScale = 0.96f)) togetherWith
                                fadeOut(tween(160))
                        },
                        label = "country_spotlight"
                    ) { current ->
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = Color(0xFF0D2137).copy(alpha = 0.94f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .widthIn(max = 460.dp)
                                .border(
                                    width = 1.dp,
                                    color = if (current.totalUsers > 0) {
                                        tealAccent.copy(alpha = 0.65f)
                                    } else {
                                        Color.White.copy(alpha = 0.16f)
                                    },
                                    shape = RoundedCornerShape(18.dp)
                                )
                                .testTag("world_map_selected_card")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = current.country.flagEmoji,
                                    fontSize = 30.sp
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = current.localizedName,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = stringResource(
                                            R.string.world_usage_users_count,
                                            current.totalUsers
                                        ) + "  •  " + stringResource(
                                            R.string.world_usage_online_count,
                                            current.onlineUsers
                                        ),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (current.onlineUsers > 0) {
                                            OnlineGreen
                                        } else {
                                            Color(0xFF94A3B8)
                                        }
                                    )
                                }
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = Color.White.copy(alpha = 0.10f),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .clip(RoundedCornerShape(50))
                                        .clickable { selectedCountryIso = null }
                                        .testTag("world_map_reset_normal_button")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = stringResource(R.string.world_usage_reset_normal),
                                            tint = Color.White,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text(
                                            text = stringResource(R.string.world_usage_reset_normal),
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.SemiBold,
                                            color = Color.White
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Minimal top-left back arrow
        IconButton(
            onClick = onBack,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(8.dp)
                .testTag("world_map_back_button")
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = stringResource(R.string.action_back),
                tint = Color.White
            )
        }

        // Small house icon in the corner — tapping it opens/closes the country list
        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(18.dp)
                .size(48.dp)
                .clip(CircleShape)
                .background(
                    if (showCountryPanel) tealAccent.copy(alpha = 0.25f)
                    else Color(0xFF0A2033).copy(alpha = 0.90f)
                )
                .border(
                    width = 1.4.dp,
                    color = if (showCountryPanel) tealAccent else cyanGlow.copy(alpha = 0.75f),
                    shape = CircleShape
                )
                .clickable { showCountryPanel = !showCountryPanel }
                .testTag("world_map_countries_toggle_button"),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.Home,
                contentDescription = stringResource(R.string.world_usage_title),
                tint = if (showCountryPanel) Color.White else tealAccent,
                modifier = Modifier.size(22.dp)
            )
        }

        // Animated slide-up country list panel (ONLY visible after tapping the corner house icon)
        AnimatedVisibility(
            visible = showCountryPanel,
            enter = fadeIn(tween(220)) + slideInVertically(initialOffsetY = { it }),
            exit = fadeOut(tween(180)) + slideOutVertically(targetOffsetY = { it }),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            Surface(
                shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
                color = Color(0xFF061322).copy(alpha = 0.97f),
                shadowElevation = 12.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 600.dp)
                    .fillMaxHeight(0.76f)
                    .border(
                        width = 1.dp,
                        color = cyanGlow.copy(alpha = 0.28f),
                        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
                    )
                    .testTag("world_map_countries_panel")
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    // Panel header
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 18.dp, end = 6.dp, top = 10.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.world_usage_title),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = stringResource(
                                    R.string.world_usage_countries_active,
                                    activeCountryCount,
                                    totalUsersCount
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = Color(0xFF93C5FD),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(
                            onClick = { viewModel.refreshOwnerActivity() },
                            enabled = !uiState.isLoadingOwnerActivity,
                            modifier = Modifier.testTag("world_map_refresh_button")
                        ) {
                            if (uiState.isLoadingOwnerActivity) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = cyanGlow
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = stringResource(R.string.action_retry),
                                    tint = Color.White
                                )
                            }
                        }
                        IconButton(
                            onClick = { showCountryPanel = false },
                            modifier = Modifier.testTag("world_map_close_panel_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.action_cancel),
                                tint = Color.White
                            )
                        }
                    }

                    // Search bar + filter chips
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = {
                                Text(
                                    text = stringResource(R.string.world_usage_search_hint),
                                    color = Color(0xFF94A3B8)
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.Search,
                                    contentDescription = null,
                                    tint = Color(0xFF93C5FD)
                                )
                            },
                            trailingIcon = {
                                if (searchQuery.isNotEmpty()) {
                                    IconButton(onClick = { searchQuery = "" }) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = stringResource(R.string.action_cancel),
                                            tint = Color(0xFFCBD5E1)
                                        )
                                    }
                                }
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(16.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedTextColor = Color.White,
                                unfocusedTextColor = Color.White,
                                focusedBorderColor = cyanGlow,
                                unfocusedBorderColor = Color.White.copy(alpha = 0.22f),
                                focusedContainerColor = Color(0xFF0A192B),
                                unfocusedContainerColor = Color(0xFF0A192B).copy(alpha = 0.85f),
                                cursorColor = cyanGlow
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("world_map_search_input")
                        )

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = !showActiveOnly,
                                onClick = { showActiveOnly = false },
                                label = {
                                    Text(
                                        stringResource(
                                            R.string.world_usage_filter_all,
                                            allCountryRows.size
                                        )
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = cyanGlow.copy(alpha = 0.22f),
                                    selectedLabelColor = Color.White,
                                    labelColor = Color(0xFFCBD5E1)
                                ),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("world_map_filter_all")
                            )
                            FilterChip(
                                selected = showActiveOnly,
                                onClick = { showActiveOnly = true },
                                label = {
                                    Text(
                                        stringResource(
                                            R.string.world_usage_filter_active,
                                            activeCountryCount
                                        )
                                    )
                                },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = tealAccent.copy(alpha = 0.22f),
                                    selectedLabelColor = Color.White,
                                    labelColor = Color(0xFFCBD5E1)
                                ),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("world_map_filter_active")
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(
                            items = filteredRows,
                            key = { it.country.iso2 }
                        ) { row ->
                            val isSelected = selectedRow?.country?.iso2 == row.country.iso2
                            CountryUsageListItem(
                                row = row,
                                isSelected = isSelected,
                                onClick = {
                                    selectedCountryIso = if (isSelected) null else row.country.iso2
                                    showCountryPanel = false
                                }
                            )
                        }
                        item(key = "panel_bottom_spacer") {
                            Spacer(modifier = Modifier.height(16.dp))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RealEarthHeroStage(
    selectedRow: CountryUsageRow?,
    earthOrientation: GlobeQuaternion,
    earthScale: Float,
    orbitPhase: Float,
    pinPulse: Float,
    onDragStart: () -> Unit,
    onRotate3D: (Float, Float, Float, Float) -> Unit,
    onDragEnd3D: (Float, Float, Float) -> Unit,
    onClearSelection: () -> Unit
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val isPreview = LocalInspectionMode.current
    val sphereRenderer = remember(context, isPreview) {
        if (isPreview) null
        else EarthSphereRenderer(context, R.drawable.img_real_earth_space, outputSize = 160)
    }
    DisposableEffect(sphereRenderer) {
        onDispose { sphereRenderer?.release() }
    }
    val sphereImageBitmap = remember(sphereRenderer) {
        sphereRenderer?.bitmap?.asImageBitmap()
    }
    var frameCounter by remember { mutableIntStateOf(0) }
    LaunchedEffect(earthOrientation, sphereRenderer) {
        sphereRenderer?.render(earthOrientation)
        frameCounter++
    }

    val currentSelectedRow by rememberUpdatedState(selectedRow)
    val currentOnDragStart by rememberUpdatedState(onDragStart)
    val currentOnRotate3D by rememberUpdatedState(onRotate3D)
    val currentOnDragEnd3D by rememberUpdatedState(onDragEnd3D)
    val currentOnClearSelection by rememberUpdatedState(onClearSelection)

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .height(340.dp),
        contentAlignment = Alignment.Center
    ) {
        val globeSize = minOf(maxWidth - 20.dp, 296.dp)
        val globeSizePx = with(density) { globeSize.toPx() }
        val cyanGlow = Color(0xFF38BDF8)
        val tealAccent = Color(0xFF2DD4BF)

        // Atmospheric aura & animated orbit ring
        Canvas(
            modifier = Modifier.size(globeSize + 44.dp)
        ) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val radius = size.minDimension * 0.44f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        cyanGlow.copy(alpha = if (selectedRow != null) 0.32f else 0.24f),
                        Color(0xFF0EA5E9).copy(alpha = 0.09f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = radius * 1.25f
                ),
                radius = radius * 1.25f,
                center = center
            )
            drawCircle(
                color = (if (selectedRow != null) tealAccent else cyanGlow).copy(alpha = 0.32f),
                radius = radius * 1.07f,
                center = center,
                style = Stroke(
                    width = 1.2.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 10f), orbitPhase * 24f)
                )
            )
        }

        // True 3D all-direction trackball Earth Sphere:
        // - Single finger drag UP / DOWN / LEFT / RIGHT / DIAGONALLY rolls the real globe in 3D
        // - Two-finger twist rotates around the front-to-back axis (Z)
        // - Quick tap clears any selected country pin
        Box(
            modifier = Modifier
                .size(globeSize)
                .clip(CircleShape)
                .testTag("owner_earth_spinner_globe")
                .pointerInput(Unit) {
                    val touchSlopPx = viewConfiguration.touchSlop
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val startPos = down.position
                        var prevPos = down.position
                        var prevTimeMs = down.uptimeMillis
                        var prevTwoFingerAngleRad: Float? = null
                        var totalMovedPx = 0f
                        var startedDrag = false
                        var smoothWx = 0f
                        var smoothWy = 0f
                        var smoothWz = 0f
                        var lastMoveTimeMs = down.uptimeMillis
                        val radiusPx = (size.width * 0.5f).coerceAtLeast(40f)

                        while (true) {
                            val event = awaitPointerEvent()
                            val activeChanges = event.changes.filter { it.pressed }
                            if (activeChanges.isEmpty()) {
                                event.changes.forEach { it.consume() }
                                break
                            }

                            val nowMs = activeChanges.maxOf { it.uptimeMillis }
                            val dtSec = ((nowMs - prevTimeMs).coerceAtLeast(1L)) / 1000f

                            if (activeChanges.size >= 2) {
                                // Two-finger twist + drag => full 3D roll + tilt simultaneously
                                val p0 = activeChanges[0].position
                                val p1 = activeChanges[1].position
                                val angle = atan2(p1.y - p0.y, p1.x - p0.x)
                                val mid = Offset((p0.x + p1.x) * 0.5f, (p0.y + p1.y) * 0.5f)
                                if (!startedDrag) {
                                    startedDrag = true
                                    currentOnDragStart()
                                    prevTwoFingerAngleRad = angle
                                    prevPos = mid
                                    prevTimeMs = nowMs
                                    continue
                                }
                                var twist = angle - (prevTwoFingerAngleRad ?: angle)
                                while (twist > PI) twist -= (2.0 * PI).toFloat()
                                while (twist < -PI) twist += (2.0 * PI).toFloat()
                                val dx = mid.x - prevPos.x
                                val dy = mid.y - prevPos.y
                                val dragAngle = hypot(dx, dy) / radiusPx

                                // In right-handed coords (+X right, +Y up, +Z out):
                                // drag (dx, dy) rotates around axis (dy, dx, 0)
                                val wx = (dy / radiusPx) / dtSec
                                val wy = (dx / radiusPx) / dtSec
                                val wz = -twist / dtSec
                                smoothWx = smoothWx * 0.4f + wx * 0.6f
                                smoothWy = smoothWy * 0.4f + wy * 0.6f
                                smoothWz = smoothWz * 0.4f + wz * 0.6f

                                if (dragAngle > 0.0005f) {
                                    currentOnRotate3D(dy, dx, 0f, dragAngle * 1.15f)
                                }
                                if (abs(twist) > 0.0005f) {
                                    currentOnRotate3D(0f, 0f, -1f, twist)
                                }
                                prevTwoFingerAngleRad = angle
                                prevPos = mid
                                prevTimeMs = nowMs
                                lastMoveTimeMs = nowMs
                                activeChanges.forEach { it.consume() }
                            } else {
                                prevTwoFingerAngleRad = null
                                val change = activeChanges[0]
                                val pos = change.position
                                val distFromStart = hypot(pos.x - startPos.x, pos.y - startPos.y)
                                totalMovedPx = maxOf(totalMovedPx, distFromStart)

                                if (!startedDrag && totalMovedPx > touchSlopPx * 0.5f) {
                                    startedDrag = true
                                    currentOnDragStart()
                                    prevPos = pos
                                    prevTimeMs = nowMs
                                    continue
                                }

                                if (startedDrag) {
                                    val dx = pos.x - prevPos.x
                                    val dy = pos.y - prevPos.y
                                    val stepDist = hypot(dx, dy)
                                    if (stepDist > 0.1f) {
                                        // Full 3D trackball mapping:
                                        // Drag UP/DOWN tilts X, LEFT/RIGHT spins Y, DIAGONAL combines both naturally!
                                        val angleRad = (stepDist / radiusPx) * 1.35f
                                        currentOnRotate3D(dy, dx, 0f, angleRad)

                                        val instWx = ((dy / radiusPx) * 1.35f) / dtSec
                                        val instWy = ((dx / radiusPx) * 1.35f) / dtSec
                                        smoothWx = smoothWx * 0.42f + instWx * 0.58f
                                        smoothWy = smoothWy * 0.42f + instWy * 0.58f
                                        smoothWz *= 0.85f
                                        lastMoveTimeMs = nowMs
                                    }
                                    prevPos = pos
                                    prevTimeMs = nowMs
                                    change.consume()
                                }
                            }
                        }

                        if (startedDrag) {
                            val idleMs = (android.os.SystemClock.uptimeMillis() - lastMoveTimeMs).coerceAtLeast(0L)
                            if (idleMs > 140L) {
                                currentOnDragEnd3D(0f, 0f, 0f)
                            } else {
                                currentOnDragEnd3D(smoothWx, smoothWy, smoothWz)
                            }
                        } else if (currentSelectedRow != null) {
                            currentOnClearSelection()
                        }
                    }
                }
        ) {
            if (sphereImageBitmap != null) {
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = earthScale
                            scaleY = earthScale
                        }
                        .clip(CircleShape)
                        .border(
                            width = if (selectedRow != null) 1.8.dp else 1.4.dp,
                            color = (if (selectedRow != null) tealAccent else cyanGlow).copy(alpha = 0.72f),
                            shape = CircleShape
                        )
                ) {
                    // Read frameCounter so Compose redraws smoothly each physics tick without reallocating Bitmap
                    if (frameCounter >= 0) {
                        val destSize = IntSize(size.width.roundToInt(), size.height.roundToInt())
                        drawImage(
                            image = sphereImageBitmap,
                            dstSize = destSize,
                            filterQuality = FilterQuality.Medium
                        )
                    }
                }
            } else {
                // Design-time preview fallback
                androidx.compose.foundation.Image(
                    painter = painterResource(R.drawable.img_real_earth_space),
                    contentDescription = stringResource(R.string.world_usage_title),
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(CircleShape)
                )
            }
        }

        // Animated Location Pin rises smoothly ONLY when a country is selected, with user count above
        AnimatedVisibility(
            visible = selectedRow != null,
            enter = fadeIn(tween(260)) +
                slideInVertically(
                    initialOffsetY = { it / 2 },
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = Spring.StiffnessMediumLow
                    )
                ) + scaleIn(
                    initialScale = 0.4f,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioMediumBouncy,
                        stiffness = Spring.StiffnessMediumLow
                    )
                ),
            exit = fadeOut(tween(180)) +
                slideOutVertically(targetOffsetY = { it / 3 }) +
                scaleOut(targetScale = 0.5f)
        ) {
            selectedRow?.let { row ->
                val pos = globeMarkerPositions[row.country.iso2.uppercase()] ?: (0.5f to 0.48f)
                val targetX = ((pos.first - 0.5f) * globeSizePx).roundToInt()
                val targetY = ((pos.second - 0.5f) * globeSizePx).roundToInt() - with(density) { 26.dp.roundToPx() }
                val floatY = (-3.5f * sin(orbitPhase * 2.2f)).dp

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .offset { IntOffset(targetX, targetY) }
                        .offset(y = floatY)
                        .testTag("world_map_pin_${row.country.iso2}")
                ) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = Color(0xFF0A2236).copy(alpha = 0.96f),
                        shadowElevation = 6.dp,
                        modifier = Modifier.border(
                            width = 1.4.dp,
                            color = tealAccent,
                            shape = RoundedCornerShape(14.dp)
                        )
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Text(text = row.country.flagEmoji, fontSize = 15.sp)
                                Text(
                                    text = row.localizedName,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text(
                                text = stringResource(R.string.world_usage_users_count, row.totalUsers),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.ExtraBold,
                                color = if (row.onlineUsers > 0) OnlineGreen else tealAccent
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(2.dp))

                    Box(contentAlignment = Alignment.Center) {
                        val ringSize = 20.dp + (24.dp * pinPulse)
                        Box(
                            modifier = Modifier
                                .size(ringSize)
                                .clip(CircleShape)
                                .border(
                                    width = 1.8.dp,
                                    color = Color(0xFFF59E0B).copy(alpha = 1f - pinPulse),
                                    shape = CircleShape
                                )
                        )
                        Icon(
                            imageVector = Icons.Rounded.LocationOn,
                            contentDescription = row.localizedName,
                            tint = Color(0xFFF59E0B),
                            modifier = Modifier.size(34.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CountryUsageListItem(
    row: CountryUsageRow,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    val hasUsers = row.totalUsers > 0
    val tealAccent = Color(0xFF2DD4BF)
    val bg = when {
        isSelected -> Color(0xFF102A44)
        hasUsers -> Color(0xFF0A1D30)
        else -> Color(0xFF071321).copy(alpha = 0.85f)
    }
    val borderColor = when {
        isSelected -> tealAccent.copy(alpha = 0.85f)
        hasUsers -> tealAccent.copy(alpha = 0.35f)
        else -> Color.White.copy(alpha = 0.08f)
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = bg,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .border(width = 1.dp, color = borderColor, shape = RoundedCornerShape(14.dp))
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .testTag("world_map_country_${row.country.iso2}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = row.country.flagEmoji,
                fontSize = 24.sp
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = row.localizedName,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = if (hasUsers) FontWeight.Bold else FontWeight.Medium,
                    color = if (hasUsers) Color.White else Color(0xFFCBD5E1),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (row.onlineUsers > 0) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(OnlineGreen)
                        )
                        Text(
                            text = stringResource(R.string.world_usage_online_count, row.onlineUsers),
                            style = MaterialTheme.typography.labelSmall,
                            color = OnlineGreen
                        )
                    }
                }
            }
            Surface(
                shape = RoundedCornerShape(50),
                color = if (hasUsers) {
                    tealAccent.copy(alpha = 0.20f)
                } else {
                    Color.White.copy(alpha = 0.06f)
                }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.LocationOn,
                        contentDescription = null,
                        tint = if (hasUsers) tealAccent else Color(0xFF64748B),
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = row.totalUsers.toString(),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = if (hasUsers) Color.White else Color(0xFF94A3B8)
                    )
                }
            }
        }
    }
}
