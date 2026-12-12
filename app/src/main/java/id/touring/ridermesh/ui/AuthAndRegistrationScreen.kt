package id.touring.ridermesh.ui

import android.app.Activity
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BrightnessAuto
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.touring.ridermesh.ui.i18n.AppLanguage
import id.touring.ridermesh.ui.i18n.AppStrings
import id.touring.ridermesh.ui.i18n.AppThemeMode
import id.touring.ridermesh.ui.icons.KonvoxBrandMark
import id.touring.ridermesh.ui.icons.KonvoxIconKind
import id.touring.ridermesh.ui.icons.KonvoxVectorIcon
import id.touring.ridermesh.ui.icons.KonvoxWordmark
import id.touring.ridermesh.ui.theme.LocalRiderPalette

@Composable
fun AuthAndRegistrationScreen(
    contentPadding: PaddingValues,
    strings: AppStrings,
    language: AppLanguage,
    themeMode: AppThemeMode,
    isSignedIn: Boolean,
    isBusy: Boolean,
    awaitingOtpForEmail: String?,
    verifiedEmail: String,
    googleProviderEnabled: Boolean?,
    authErrorMessage: String?,
    authInfoMessage: String?,
    initialName: String,
    initialBike: String,
    initialBloodType: String,
    initialEmergencyContact: String,
    onToggleLanguage: () -> Unit,
    onCycleThemeMode: () -> Unit,
    onStartGoogleSso: () -> Unit,
    onEmailSignIn: (String, String) -> Unit,
    onEmailSignUp: (String, String) -> Unit,
    onVerifyOtp: (String, String) -> Unit,
    onRetryConfirmedSignIn: (String) -> Unit,
    onResendVerification: (String) -> Unit,
    onClearAuthFeedback: () -> Unit,
    onCancelOtp: () -> Unit,
    onContinueGuestOffline: () -> Unit,
    onSaveRegistration: (name: String, bike: String, bloodType: String, emergencyContact: String) -> Unit,
    canReturnToLobby: Boolean = false,
    onReturnToLobby: () -> Unit = {}
) {
    val p = LocalRiderPalette.current
    val context = LocalContext.current
    var isSignUpMode by remember { mutableStateOf(false) }
    var lastBackPressMs by remember { mutableLongStateOf(0L) }

    BackHandler {
        when {
            awaitingOtpForEmail != null -> onCancelOtp()
            isSignedIn && canReturnToLobby -> onReturnToLobby()
            !isSignedIn && isSignUpMode -> isSignUpMode = false
            else -> {
                val now = System.currentTimeMillis()
                if (now - lastBackPressMs <= 2_200L) {
                    (context as? Activity)?.finish()
                } else {
                    lastBackPressMs = now
                    Toast.makeText(context, strings.backPressExitHint, Toast.LENGTH_SHORT).show()
                }
            }
        }
    }
    var emailInput by remember { mutableStateOf(verifiedEmail) }
    var passwordInput by remember { mutableStateOf("") }
    var otpInput by remember { mutableStateOf("") }

    LaunchedEffect(verifiedEmail) {
        if (verifiedEmail.isNotBlank() && emailInput != verifiedEmail) {
            emailInput = verifiedEmail
        }
    }

    var regName by remember(initialName) { mutableStateOf(initialName) }
    var regBike by remember(initialBike) { mutableStateOf(initialBike) }
    var regBlood by remember(initialBloodType) { mutableStateOf(initialBloodType.ifBlank { "-" }) }
    var regEmergency by remember(initialEmergencyContact) { mutableStateOf(initialEmergencyContact) }

    val fieldColors = OutlinedTextFieldDefaults.colors(
        focusedTextColor = p.textPrimary,
        unfocusedTextColor = p.textPrimary,
        focusedBorderColor = p.accentSilver,
        unfocusedBorderColor = p.cardBorder,
        focusedLabelColor = p.accentSilver,
        unfocusedLabelColor = p.textSecondary,
        cursorColor = p.accentPrimary
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.verticalGradient(listOf(p.bgTopGlow, p.bgCanvas, p.bgCanvas)))
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(contentPadding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Top Brand Bar with Custom KONVOX X/Y Mark + Switchers
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                KonvoxBrandMark(size = 44.dp)
                Column(modifier = Modifier.weight(1f)) {
                    KonvoxWordmark(fontSize = 20.sp, color = p.textPrimary, spurColor = p.accentSilver)
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = strings.appTagline,
                        color = p.textSecondary,
                        fontSize = 11.sp,
                        maxLines = 2
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        modifier = Modifier
                            .height(36.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onToggleLanguage() },
                        color = p.cardSurface,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, p.cardBorder)
                    ) {
                        Box(
                            modifier = Modifier.padding(horizontal = 10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = language.shortLabel,
                                color = p.textPrimary,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 12.sp,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                    Surface(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onCycleThemeMode() },
                        color = p.cardSurface,
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, p.cardBorder)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            val icon = when (themeMode) {
                                AppThemeMode.SYSTEM -> Icons.Rounded.BrightnessAuto
                                AppThemeMode.LIGHT -> Icons.Rounded.LightMode
                                AppThemeMode.DARK -> Icons.Rounded.DarkMode
                            }
                            Icon(icon, contentDescription = null, tint = p.accentSilver, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }

            if (!isSignedIn) {
                // STAGE A: Login / Gmail SSO / Sign Up
                Card(
                    colors = CardDefaults.cardColors(containerColor = p.cardSurface),
                    shape = RoundedCornerShape(22.dp),
                    border = BorderStroke(1.dp, p.cardBorder)
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = strings.authHeadline,
                            color = p.textPrimary,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 19.sp
                        )
                        Text(
                            text = strings.authSubheadline,
                            color = p.textSecondary,
                            fontSize = 12.5.sp,
                            lineHeight = 18.sp
                        )

                        if (awaitingOtpForEmail != null) {
                            Text(
                                text = strings.authOtpTitle,
                                color = p.amberTactical,
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp
                            )
                            Text(
                                text = "${strings.authOtpDesc}\n($awaitingOtpForEmail)",
                                color = p.textSecondary,
                                fontSize = 12.sp
                            )
                            OutlinedTextField(
                                value = otpInput,
                                onValueChange = { otpInput = it },
                                label = { Text(strings.authOtpCodeLabel) },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                colors = fieldColors,
                                modifier = Modifier.fillMaxWidth()
                            )
                            if (!authInfoMessage.isNullOrBlank()) {
                                Surface(
                                    color = p.tacticalGreenBg,
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, p.liveTactical.copy(alpha = 0.5f))
                                ) {
                                    Text(
                                        text = authInfoMessage,
                                        color = p.liveTactical,
                                        fontSize = 12.sp,
                                        modifier = Modifier.padding(10.dp)
                                    )
                                }
                            }
                            if (!authErrorMessage.isNullOrBlank()) {
                                Surface(
                                    color = p.dangerSoftBg,
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, p.dangerTactical.copy(alpha = 0.6f))
                                ) {
                                    Text(
                                        text = authErrorMessage,
                                        color = p.dangerTactical,
                                        fontSize = 12.sp,
                                        modifier = Modifier.padding(10.dp)
                                    )
                                }
                            }
                            Button(
                                onClick = { onVerifyOtp(awaitingOtpForEmail, otpInput) },
                                enabled = !isBusy && otpInput.trim().length >= 6,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = p.accentPrimary,
                                    contentColor = p.heroOnAccent
                                ),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                            ) {
                                Text(strings.authOtpVerifyBtn, fontWeight = FontWeight.ExtraBold)
                            }
                            OutlinedButton(
                                onClick = { onRetryConfirmedSignIn(awaitingOtpForEmail) },
                                enabled = !isBusy,
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.dp, p.cardBorder),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(46.dp)
                            ) {
                                Text(strings.authOtpAlreadyConfirmedBtn, color = p.textPrimary, fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                TextButton(onClick = { onResendVerification(awaitingOtpForEmail) }, enabled = !isBusy) {
                                    Text(strings.authOtpResendBtn, color = p.accentSilver, fontSize = 12.sp)
                                }
                                TextButton(onClick = onCancelOtp) {
                                    Text(strings.cancelBtn, color = p.textSecondary, fontSize = 12.sp)
                                }
                            }
                        } else {
                            OutlinedButton(
                                onClick = onStartGoogleSso,
                                enabled = !isBusy,
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(1.2.dp, p.accentSilver),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp)
                            ) {
                                KonvoxVectorIcon(
                                    kind = KonvoxIconKind.GOOGLE_G,
                                    tint = p.textPrimary,
                                    size = 18.dp
                                )
                                Spacer(Modifier.width(10.dp))
                                Text(
                                    text = strings.authGoogleSsoBtn,
                                    color = p.textPrimary,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                HorizontalDivider(modifier = Modifier.weight(1f), color = p.cardBorder)
                                Text(
                                    text = strings.authOrEmailDivider,
                                    color = p.textSecondary,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 8.dp)
                                )
                                HorizontalDivider(modifier = Modifier.weight(1f), color = p.cardBorder)
                            }

                            if (!authInfoMessage.isNullOrBlank()) {
                                Surface(
                                    color = p.tacticalGreenBg,
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, p.liveTactical.copy(alpha = 0.55f))
                                ) {
                                    Text(
                                        text = authInfoMessage,
                                        color = p.liveTactical,
                                        fontSize = 12.sp,
                                        modifier = Modifier.padding(10.dp)
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(p.cardElevated)
                                    .padding(4.dp),
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                listOf(false to strings.authSignInTab, true to strings.authSignUpTab).forEach { (tabIsSignUp, title) ->
                                    val selected = isSignUpMode == tabIsSignUp
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(9.dp))
                                            .background(if (selected) p.accentPrimary else androidx.compose.ui.graphics.Color.Transparent)
                                            .clickable {
                                                isSignUpMode = tabIsSignUp
                                                onClearAuthFeedback()
                                            }
                                            .padding(vertical = 8.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = title,
                                            color = if (selected) p.heroOnAccent else p.textSecondary,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 12.5.sp
                                        )
                                    }
                                }
                            }

                            OutlinedTextField(
                                value = emailInput,
                                onValueChange = {
                                    emailInput = it
                                    if (!authErrorMessage.isNullOrBlank()) onClearAuthFeedback()
                                },
                                label = { Text(strings.authEmailLabel) },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                                colors = fieldColors,
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = passwordInput,
                                onValueChange = {
                                    passwordInput = it
                                    if (!authErrorMessage.isNullOrBlank()) onClearAuthFeedback()
                                },
                                label = { Text(strings.authPasswordLabel) },
                                singleLine = true,
                                visualTransformation = PasswordVisualTransformation(),
                                colors = fieldColors,
                                modifier = Modifier.fillMaxWidth()
                            )

                            if (!authErrorMessage.isNullOrBlank()) {
                                Surface(
                                    color = p.dangerSoftBg,
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, p.dangerTactical.copy(alpha = 0.6f))
                                ) {
                                    Text(
                                        text = authErrorMessage,
                                        color = p.dangerTactical,
                                        fontSize = 12.sp,
                                        modifier = Modifier.padding(10.dp)
                                    )
                                }
                            }

                            Button(
                                onClick = {
                                    if (isSignUpMode) onEmailSignUp(emailInput, passwordInput)
                                    else onEmailSignIn(emailInput, passwordInput)
                                },
                                enabled = !isBusy && emailInput.contains("@") && passwordInput.length >= 6,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = p.accentPrimary,
                                    contentColor = p.heroOnAccent
                                ),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(50.dp)
                            ) {
                                if (isBusy) {
                                    CircularProgressIndicator(modifier = Modifier.size(20.dp), color = p.heroOnAccent, strokeWidth = 2.dp)
                                } else {
                                    Text(
                                        text = if (isSignUpMode) strings.authSignUpBtn else strings.authSignInBtn,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                }
                            }
                        }
                    }
                }

                // Emergency Blankspot Offline Guest Bypass
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { onContinueGuestOffline() },
                    color = p.cardSurface,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, p.cardBorder)
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Text(
                            text = strings.authGuestModeBtn,
                            color = p.accentSilver,
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp
                        )
                        Text(
                            text = strings.authGuestModeHint,
                            color = p.textSecondary,
                            fontSize = 11.sp
                        )
                    }
                }
            } else {
                // STAGE B: Cloud-Synced Rider Registration Form
                Card(
                    colors = CardDefaults.cardColors(containerColor = p.cardSurface),
                    shape = RoundedCornerShape(22.dp),
                    border = BorderStroke(1.dp, p.cardBorder)
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            KonvoxVectorIcon(
                                kind = KonvoxIconKind.CLOUD_SYNC,
                                tint = p.liveTactical,
                                size = 20.dp
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = strings.regTitle,
                                color = p.textPrimary,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 18.sp
                            )
                        }
                        Text(
                            text = strings.regSubtitle,
                            color = p.textSecondary,
                            fontSize = 12.sp,
                            lineHeight = 17.sp
                        )

                        if (verifiedEmail.isNotBlank()) {
                            Surface(
                                color = p.tacticalGreenBg,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, p.liveTactical.copy(alpha = 0.45f))
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    KonvoxVectorIcon(KonvoxIconKind.SHIELD_CHECK, p.liveTactical, 16.dp)
                                    Spacer(Modifier.width(8.dp))
                                    Column {
                                        Text(strings.regEmailLabel, color = p.liveTactical, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                        Text(verifiedEmail, color = p.textPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                        }

                        OutlinedTextField(
                            value = regName,
                            onValueChange = { regName = it },
                            label = { Text(strings.regNameLabel) },
                            singleLine = true,
                            colors = fieldColors,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = regBike,
                            onValueChange = { regBike = it },
                            label = { Text(strings.regBikeLabel) },
                            singleLine = true,
                            colors = fieldColors,
                            modifier = Modifier.fillMaxWidth()
                        )

                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = strings.regBloodTypeLabel,
                                color = p.textSecondary,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                listOf("-", "O", "A", "B", "AB").forEach { blood ->
                                    val selected = regBlood == blood
                                    Surface(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(10.dp))
                                            .clickable { regBlood = blood },
                                        color = if (selected) p.accentPrimary else p.cardElevated,
                                        shape = RoundedCornerShape(10.dp),
                                        border = BorderStroke(1.dp, if (selected) p.accentPrimary else p.cardBorder)
                                    ) {
                                        Box(
                                            modifier = Modifier.padding(vertical = 10.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = blood,
                                                color = if (selected) p.heroOnAccent else p.textPrimary,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 13.sp
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        OutlinedTextField(
                            value = regEmergency,
                            onValueChange = { regEmergency = it },
                            label = { Text(strings.regEmergencyContactLabel) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                            colors = fieldColors,
                            modifier = Modifier.fillMaxWidth()
                        )

                        Button(
                            onClick = { onSaveRegistration(regName, regBike, regBlood, regEmergency) },
                            enabled = !isBusy && regName.trim().isNotBlank(),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = p.accentPrimary,
                                contentColor = p.heroOnAccent
                            ),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp)
                        ) {
                            if (isBusy) {
                                CircularProgressIndicator(modifier = Modifier.size(20.dp), color = p.heroOnAccent, strokeWidth = 2.dp)
                            } else {
                                Text(strings.regSaveAndEnterBtn, fontWeight = FontWeight.ExtraBold)
                            }
                        }
                    }
                }
            }
        }
    }
}
