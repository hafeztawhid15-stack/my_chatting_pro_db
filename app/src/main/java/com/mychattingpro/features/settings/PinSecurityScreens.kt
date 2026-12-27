package com.mychattingpro.features.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ArrowDropDown
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockReset
import androidx.compose.material.icons.rounded.MarkEmailRead
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.mychattingpro.core.common.CountryCatalog
import com.mychattingpro.features.auth.AuthErrorBanner
import com.mychattingpro.features.auth.AuthPhoneEntryBlock
import com.mychattingpro.features.auth.AuthStepProgressHeader
import com.mychattingpro.features.auth.AuthSummaryPill
import com.mychattingpro.features.auth.CountryPickerSheet
import com.mychattingpro.features.common.FiveDigitPinField
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChangeLoginPinScreen(
    viewModel: SettingsViewModel,
    onBack: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    var currentPin by remember { mutableStateOf("") }
    var newPin by remember { mutableStateOf("") }
    var confirmPin by remember { mutableStateOf("") }

    BackHandler(onBack = onBack)

    LaunchedEffect(Unit) {
        viewModel.clearPinSecurityFeedback()
    }

    LaunchedEffect(uiState.pinSecurityNoticeResId) {
        val noticeId = uiState.pinSecurityNoticeResId ?: return@LaunchedEffect
        Toast.makeText(context, context.getString(noticeId), Toast.LENGTH_LONG).show()
        viewModel.clearPinSecurityFeedback()
        onBack()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.change_login_pin_title), fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("change_login_pin_back")) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(
                modifier = Modifier.widthIn(max = 520.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    text = stringResource(R.string.change_login_pin_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Text(stringResource(R.string.change_login_pin_current), fontWeight = FontWeight.SemiBold)
                FiveDigitPinField(
                    pin = currentPin,
                    onPinChange = {
                        currentPin = it
                        viewModel.clearPinSecurityFeedback()
                    },
                    testTag = "change_login_pin_current"
                )

                Text(stringResource(R.string.change_login_pin_new), fontWeight = FontWeight.SemiBold)
                FiveDigitPinField(
                    pin = newPin,
                    onPinChange = {
                        newPin = it
                        viewModel.clearPinSecurityFeedback()
                    },
                    testTag = "change_login_pin_new"
                )

                Text(stringResource(R.string.change_login_pin_confirm), fontWeight = FontWeight.SemiBold)
                FiveDigitPinField(
                    pin = confirmPin,
                    onPinChange = {
                        confirmPin = it
                        viewModel.clearPinSecurityFeedback()
                    },
                    testTag = "change_login_pin_confirm"
                )

                uiState.pinSecurityError?.let { err ->
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = err.toLocalizedMessage(context),
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }

                Button(
                    onClick = { viewModel.changeLoginPin(currentPin, newPin, confirmPin) },
                    enabled = !uiState.isPinSecurityBusy,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("change_login_pin_submit"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    if (uiState.isPinSecurityBusy) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                    } else {
                        Text(stringResource(R.string.action_save))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecoveryCodeScreen(
    viewModel: SettingsViewModel,
    onBack: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val prefs by viewModel.preferences.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var currentPin by remember { mutableStateOf("") }

    BackHandler(onBack = onBack)

    LaunchedEffect(Unit) {
        viewModel.clearPinSecurityFeedback()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.recovery_code_title), fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("recovery_code_back")) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(
                modifier = Modifier.widthIn(max = 520.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                ElevatedCard(shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Rounded.Shield, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.recovery_code_title),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.weight(1f)
                            )
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = if (prefs.recoveryCodeConfigured) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant
                                }
                            ) {
                                Text(
                                    text = if (prefs.recoveryCodeConfigured) {
                                        stringResource(R.string.recovery_code_badge_active)
                                    } else {
                                        stringResource(R.string.recovery_code_badge_not_active)
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (prefs.recoveryCodeConfigured) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                }

                uiState.generatedRecoveryCode?.let { code ->
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = stringResource(R.string.recovery_code_your_code),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Text(
                                text = code,
                                style = MaterialTheme.typography.headlineSmall,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.ExtraBold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.testTag("generated_recovery_code_text")
                            )
                            OutlinedButton(
                                onClick = {
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    cm.setPrimaryClip(ClipData.newPlainText("Recovery Code", code))
                                    Toast.makeText(context, context.getString(R.string.recovery_code_copied), Toast.LENGTH_SHORT).show()
                                },
                                modifier = Modifier.testTag("copy_recovery_code_button")
                            ) {
                                Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(stringResource(R.string.recovery_code_copy_btn))
                            }
                        }
                    }
                }

                Text(
                    text = stringResource(R.string.recovery_code_enter_pin_label),
                    fontWeight = FontWeight.SemiBold
                )
                FiveDigitPinField(
                    pin = currentPin,
                    onPinChange = {
                        currentPin = it
                        viewModel.clearPinSecurityFeedback()
                    },
                    testTag = "recovery_code_pin_input"
                )

                uiState.pinSecurityError?.let { err ->
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = err.toLocalizedMessage(context),
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }

                Button(
                    onClick = { viewModel.generateRecoveryCode(currentPin) },
                    enabled = !uiState.isPinSecurityBusy && currentPin.length == 5,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("generate_recovery_code_button"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    if (uiState.isPinSecurityBusy) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                    } else {
                        Icon(Icons.Rounded.Key, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            if (prefs.recoveryCodeConfigured) stringResource(R.string.recovery_code_regenerate_btn)
                            else stringResource(R.string.recovery_code_generate_btn)
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ForgotLoginPinScreen(
    viewModel: SettingsViewModel,
    onBack: () -> Unit,
    onResetSuccess: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val recentIsos by viewModel.recentCountryIsos.collectAsStateWithLifecycle()
    val context = LocalContext.current

    var selectedCountry by remember { mutableStateOf(CountryCatalog.findByIso("BD")) }
    var showCountryPicker by remember { mutableStateOf(false) }
    var phoneInput by remember { mutableStateOf("") }
    var otpInput by remember { mutableStateOf("") }
    var recoveryCode by remember { mutableStateOf("") }
    var newPin by remember { mutableStateOf("") }
    var confirmPin by remember { mutableStateOf("") }
    var remainingSeconds by remember { mutableIntStateOf(0) }

    val handleBack: () -> Unit = {
        if (!viewModel.stepBackOtpPinReset()) {
            onBack()
        }
    }

    BackHandler(onBack = handleBack)

    LaunchedEffect(Unit) {
        viewModel.initOtpPinResetFlow()
    }

    // Live exact countdown anchored to monotonic elapsedRealtime (survives switching to Email app)
    LaunchedEffect(uiState.otpResetDeadlineElapsedMs, uiState.otpResetStep) {
        val deadline = uiState.otpResetDeadlineElapsedMs
        if (uiState.otpResetStep != 2 || deadline <= 0L) {
            remainingSeconds = 0
            return@LaunchedEffect
        }
        while (true) {
            val leftMs = deadline - android.os.SystemClock.elapsedRealtime()
            val leftSec = if (leftMs <= 0L) 0 else ((leftMs + 999L) / 1000L).toInt()
            remainingSeconds = leftSec
            if (leftSec <= 0) break
            delay(250L)
        }
    }

    LaunchedEffect(uiState.pinSecurityNoticeResId) {
        val noticeId = uiState.pinSecurityNoticeResId ?: return@LaunchedEffect
        if (!uiState.resetPinSuccess) {
            Toast.makeText(context, context.getString(noticeId), Toast.LENGTH_SHORT).show()
        }
    }

    LaunchedEffect(uiState.resetPinSuccess) {
        if (uiState.resetPinSuccess) {
            Toast.makeText(
                context,
                context.getString(R.string.login_pin_reset_success),
                Toast.LENGTH_LONG
            ).show()
            viewModel.clearPinSecurityFeedback()
            onResetSuccess()
        }
    }

    if (showCountryPicker) {
        CountryPickerSheet(
            recentIsoCodes = recentIsos,
            onSelect = {
                selectedCountry = it
                viewModel.recordRecentCountry(it.iso2)
            },
            onDismiss = { showCountryPicker = false }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.forgot_login_pin_title), fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = handleBack, modifier = Modifier.testTag("forgot_login_pin_back")) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = stringResource(R.string.action_back))
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(
                modifier = Modifier.widthIn(max = 520.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                if (uiState.otpResetUseRecoveryMode) {
                    Text(
                        text = stringResource(R.string.forgot_login_pin_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    AuthPhoneEntryBlock(
                        selectedCountry = selectedCountry,
                        phoneInput = phoneInput,
                        onOpenCountryPicker = { showCountryPicker = true },
                        onPhoneChange = {
                            phoneInput = it
                            viewModel.clearPinSecurityFeedback()
                        },
                        onSubmitIme = {},
                        countryTestTag = "forgot_pin_country_selector",
                        phoneTestTag = "forgot_pin_phone_input"
                    )

                    OutlinedTextField(
                        value = recoveryCode,
                        onValueChange = {
                            recoveryCode = it.uppercase()
                            viewModel.clearPinSecurityFeedback()
                        },
                        label = { Text(stringResource(R.string.recovery_code_input_label)) },
                        placeholder = { Text("XXXX-XXXX-XXXX") },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("forgot_pin_recovery_code_input")
                    )

                    Text(stringResource(R.string.change_login_pin_new), fontWeight = FontWeight.SemiBold)
                    FiveDigitPinField(
                        pin = newPin,
                        onPinChange = {
                            newPin = it
                            viewModel.clearPinSecurityFeedback()
                        },
                        testTag = "forgot_pin_new_pin_input"
                    )

                    Text(stringResource(R.string.change_login_pin_confirm), fontWeight = FontWeight.SemiBold)
                    FiveDigitPinField(
                        pin = confirmPin,
                        onPinChange = {
                            confirmPin = it
                            viewModel.clearPinSecurityFeedback()
                        },
                        testTag = "forgot_pin_confirm_pin_input"
                    )

                    AuthErrorBanner(uiState.pinSecurityError?.toLocalizedMessage(context))

                    Button(
                        onClick = {
                            viewModel.resetLoginPinWithRecoveryCode(
                                country = selectedCountry,
                                phoneInput = phoneInput,
                                recoveryCode = recoveryCode,
                                newPin = newPin,
                                confirmNewPin = confirmPin
                            )
                        },
                        enabled = !uiState.isPinSecurityBusy,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .testTag("forgot_pin_reset_submit"),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        if (uiState.isPinSecurityBusy) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                        } else {
                            Icon(Icons.Rounded.LockReset, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(stringResource(R.string.forgot_login_pin_submit))
                        }
                    }

                    TextButton(
                        onClick = { viewModel.toggleOtpResetRecoveryMode(false) },
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .testTag("forgot_pin_switch_to_email_otp")
                    ) {
                        Text(stringResource(R.string.pin_reset_use_email_otp_btn))
                    }
                } else {
                    AnimatedContent(
                        targetState = uiState.otpResetStep,
                        transitionSpec = {
                            if (targetState > initialState) {
                                (slideInHorizontally { it / 3 } + fadeIn()) togetherWith
                                    (slideOutHorizontally { -it / 3 } + fadeOut())
                            } else {
                                (slideInHorizontally { -it / 3 } + fadeIn()) togetherWith
                                    (slideOutHorizontally { it / 3 } + fadeOut())
                            }
                        },
                        label = "pin_reset_otp_step_transition"
                    ) { step ->
                        Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
                            when (step) {
                                1 -> {
                                    AuthStepProgressHeader(
                                        currentStep = 1,
                                        totalSteps = 4,
                                        title = stringResource(R.string.pin_reset_step1_title),
                                        subtitle = stringResource(R.string.pin_reset_step1_subtitle),
                                        icon = Icons.Rounded.PhoneAndroid
                                    )

                                    AuthPhoneEntryBlock(
                                        selectedCountry = selectedCountry,
                                        phoneInput = phoneInput,
                                        onOpenCountryPicker = { showCountryPicker = true },
                                        onPhoneChange = {
                                            phoneInput = it
                                            viewModel.clearPinSecurityFeedback()
                                        },
                                        onSubmitIme = {
                                            if (!uiState.isPinSecurityBusy) {
                                                otpInput = ""
                                                viewModel.requestPinResetOtp(selectedCountry, phoneInput)
                                            }
                                        },
                                        countryTestTag = "forgot_pin_country_selector",
                                        phoneTestTag = "forgot_pin_phone_input"
                                    )

                                    AuthErrorBanner(uiState.pinSecurityError?.toLocalizedMessage(context))

                                    Button(
                                        onClick = {
                                            otpInput = ""
                                            viewModel.requestPinResetOtp(selectedCountry, phoneInput)
                                        },
                                        enabled = !uiState.isPinSecurityBusy,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(54.dp)
                                            .testTag("forgot_pin_step1_send_otp"),
                                        shape = RoundedCornerShape(16.dp)
                                    ) {
                                        if (uiState.isPinSecurityBusy) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(22.dp),
                                                strokeWidth = 2.dp,
                                                color = MaterialTheme.colorScheme.onPrimary
                                            )
                                        } else {
                                            Text(
                                                text = stringResource(R.string.pin_reset_send_otp_btn),
                                                style = MaterialTheme.typography.titleMedium
                                            )
                                        }
                                    }

                                    TextButton(
                                        onClick = { viewModel.toggleOtpResetRecoveryMode(true) },
                                        modifier = Modifier
                                            .align(Alignment.CenterHorizontally)
                                            .testTag("forgot_pin_use_recovery_code")
                                    ) {
                                        Text(stringResource(R.string.pin_reset_use_recovery_code_btn))
                                    }
                                }

                                2 -> {
                                    AuthStepProgressHeader(
                                        currentStep = 2,
                                        totalSteps = 4,
                                        title = stringResource(R.string.pin_reset_step2_title),
                                        subtitle = stringResource(
                                            R.string.pin_reset_step2_subtitle,
                                            uiState.otpResetMaskedEmail
                                        ),
                                        icon = Icons.Rounded.MarkEmailRead
                                    )

                                    AuthSummaryPill(
                                        flagEmoji = selectedCountry.flagEmoji,
                                        formattedPhone = uiState.otpResetPhoneE164,
                                        displayName = uiState.otpResetMaskedEmail.takeIf { it.isNotBlank() },
                                        onChangePhone = {
                                            otpInput = ""
                                            viewModel.stepBackOtpPinReset()
                                        },
                                        changeTestTag = "forgot_pin_change_phone"
                                    )

                                    // Strict 60-second countdown indicator
                                    val isExpired = remainingSeconds <= 0
                                    Surface(
                                        color = if (isExpired) {
                                            MaterialTheme.colorScheme.errorContainer
                                        } else {
                                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
                                        },
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("forgot_pin_otp_timer_card")
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 16.dp, vertical = 12.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Schedule,
                                                contentDescription = null,
                                                tint = if (isExpired) {
                                                    MaterialTheme.colorScheme.onErrorContainer
                                                } else {
                                                    MaterialTheme.colorScheme.onPrimaryContainer
                                                }
                                            )
                                            Text(
                                                text = if (isExpired) {
                                                    stringResource(R.string.pin_reset_otp_expired_banner)
                                                } else {
                                                    stringResource(
                                                        R.string.pin_reset_otp_timer_label,
                                                        remainingSeconds
                                                    )
                                                },
                                                style = MaterialTheme.typography.titleSmall,
                                                fontWeight = FontWeight.Bold,
                                                color = if (isExpired) {
                                                    MaterialTheme.colorScheme.onErrorContainer
                                                } else {
                                                    MaterialTheme.colorScheme.onPrimaryContainer
                                                },
                                                modifier = Modifier.weight(1f)
                                            )
                                            if (!isExpired) {
                                                Text(
                                                    text = "00:${remainingSeconds.toString().padStart(2, '0')}",
                                                    style = MaterialTheme.typography.titleMedium,
                                                    fontFamily = FontFamily.Monospace,
                                                    fontWeight = FontWeight.ExtraBold,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                        }
                                    }

                                    OutlinedTextField(
                                        value = otpInput,
                                        onValueChange = { raw ->
                                            val digits = raw.filter { it.isDigit() }.take(6)
                                            otpInput = digits
                                            viewModel.clearPinSecurityFeedback()
                                        },
                                        enabled = !isExpired && !uiState.isPinSecurityBusy,
                                        label = { Text(stringResource(R.string.pin_reset_otp_input_label)) },
                                        placeholder = { Text("123456") },
                                        textStyle = MaterialTheme.typography.headlineSmall.copy(
                                            fontFamily = FontFamily.Monospace,
                                            fontWeight = FontWeight.Bold,
                                            letterSpacing = 8.sp,
                                            textAlign = TextAlign.Center
                                        ),
                                        keyboardOptions = KeyboardOptions(
                                            keyboardType = KeyboardType.NumberPassword,
                                            imeAction = ImeAction.Done
                                        ),
                                        keyboardActions = KeyboardActions(
                                            onDone = {
                                                if (!isExpired && otpInput.length == 6 && !uiState.isPinSecurityBusy) {
                                                    viewModel.verifyPinResetOtp(otpInput)
                                                }
                                            }
                                        ),
                                        singleLine = true,
                                        shape = RoundedCornerShape(16.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("forgot_pin_otp_input")
                                    )

                                    AuthErrorBanner(uiState.pinSecurityError?.toLocalizedMessage(context))

                                    Button(
                                        onClick = { viewModel.verifyPinResetOtp(otpInput) },
                                        enabled = !isExpired && !uiState.isPinSecurityBusy && otpInput.length == 6,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(54.dp)
                                            .testTag("forgot_pin_step2_verify_otp"),
                                        shape = RoundedCornerShape(16.dp)
                                    ) {
                                        if (uiState.isPinSecurityBusy) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(22.dp),
                                                strokeWidth = 2.dp,
                                                color = MaterialTheme.colorScheme.onPrimary
                                            )
                                        } else {
                                            Text(
                                                text = stringResource(R.string.pin_reset_verify_otp_btn),
                                                style = MaterialTheme.typography.titleMedium
                                            )
                                        }
                                    }

                                    OutlinedButton(
                                        onClick = {
                                            otpInput = ""
                                            viewModel.requestPinResetOtp(selectedCountry, phoneInput, isResend = true)
                                        },
                                        enabled = isExpired && !uiState.isPinSecurityBusy,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(48.dp)
                                            .testTag("forgot_pin_resend_otp"),
                                        shape = RoundedCornerShape(14.dp)
                                    ) {
                                        Text(
                                            if (isExpired) {
                                                stringResource(R.string.pin_reset_resend_otp_btn)
                                            } else {
                                                stringResource(R.string.pin_reset_resend_wait_btn, remainingSeconds)
                                            }
                                        )
                                    }
                                }

                                3 -> {
                                    AuthStepProgressHeader(
                                        currentStep = 3,
                                        totalSteps = 4,
                                        title = stringResource(R.string.pin_reset_step3_title),
                                        subtitle = stringResource(R.string.pin_reset_step3_subtitle),
                                        icon = Icons.Rounded.Lock
                                    )

                                    AuthSummaryPill(
                                        flagEmoji = selectedCountry.flagEmoji,
                                        formattedPhone = uiState.otpResetPhoneE164,
                                        displayName = uiState.otpResetMaskedEmail.takeIf { it.isNotBlank() }
                                    )

                                    FiveDigitPinField(
                                        pin = newPin,
                                        onPinChange = {
                                            newPin = it
                                            viewModel.clearPinSecurityFeedback()
                                        },
                                        testTag = "forgot_pin_new_pin_input",
                                        imeAction = ImeAction.Next,
                                        keyboardActions = KeyboardActions(
                                            onNext = {
                                                viewModel.advanceOtpResetToConfirmPin(newPin)
                                            }
                                        )
                                    )

                                    AuthErrorBanner(uiState.pinSecurityError?.toLocalizedMessage(context))

                                    Button(
                                        onClick = { viewModel.advanceOtpResetToConfirmPin(newPin) },
                                        enabled = newPin.length == 5,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(54.dp)
                                            .testTag("forgot_pin_step3_next"),
                                        shape = RoundedCornerShape(16.dp)
                                    ) {
                                        Text(
                                            text = stringResource(R.string.action_continue),
                                            style = MaterialTheme.typography.titleMedium
                                        )
                                    }
                                }

                                else -> {
                                    AuthStepProgressHeader(
                                        currentStep = 4,
                                        totalSteps = 4,
                                        title = stringResource(R.string.pin_reset_step4_title),
                                        subtitle = stringResource(R.string.pin_reset_step4_subtitle),
                                        icon = Icons.Rounded.VerifiedUser
                                    )

                                    AuthSummaryPill(
                                        flagEmoji = selectedCountry.flagEmoji,
                                        formattedPhone = uiState.otpResetPhoneE164,
                                        displayName = uiState.otpResetMaskedEmail.takeIf { it.isNotBlank() }
                                    )

                                    FiveDigitPinField(
                                        pin = confirmPin,
                                        onPinChange = {
                                            confirmPin = it
                                            viewModel.clearPinSecurityFeedback()
                                        },
                                        testTag = "forgot_pin_confirm_pin_input",
                                        imeAction = ImeAction.Done,
                                        keyboardActions = KeyboardActions(
                                            onDone = {
                                                if (!uiState.isPinSecurityBusy) {
                                                    viewModel.confirmPinResetWithOtp(newPin, confirmPin)
                                                }
                                            }
                                        )
                                    )

                                    AuthErrorBanner(uiState.pinSecurityError?.toLocalizedMessage(context))

                                    Button(
                                        onClick = { viewModel.confirmPinResetWithOtp(newPin, confirmPin) },
                                        enabled = !uiState.isPinSecurityBusy && confirmPin.length == 5,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(54.dp)
                                            .testTag("forgot_pin_reset_submit"),
                                        shape = RoundedCornerShape(16.dp)
                                    ) {
                                        if (uiState.isPinSecurityBusy) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(22.dp),
                                                strokeWidth = 2.dp,
                                                color = MaterialTheme.colorScheme.onPrimary
                                            )
                                        } else {
                                            Icon(Icons.Rounded.LockReset, contentDescription = null)
                                            Spacer(modifier = Modifier.width(8.dp))
                                            Text(
                                                text = stringResource(R.string.forgot_login_pin_submit),
                                                style = MaterialTheme.typography.titleMedium
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
