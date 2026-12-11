package id.touring.ridermesh.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.HeadsetMic
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import id.touring.ridermesh.system.OemBatteryGuide
import id.touring.ridermesh.ui.i18n.AppLanguage
import id.touring.ridermesh.ui.i18n.AppStrings
import id.touring.ridermesh.ui.theme.LocalRiderPalette

@Composable
fun TouringGuideDialog(
    strings: AppStrings,
    language: AppLanguage,
    oemGuide: OemBatteryGuide,
    onOpenOemSettings: () -> Unit,
    onDismiss: () -> Unit
) {
    val p = LocalRiderPalette.current

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            shape = RoundedCornerShape(24.dp),
            color = p.bgCanvas,
            border = BorderStroke(1.dp, p.cardBorder)
        ) {
            Column(
                modifier = Modifier
                    .padding(20.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(p.heroCtaGradient)
                        .padding(16.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = strings.guideTitle,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 19.sp,
                                color = p.heroOnAccent
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = strings.guideSubtitle,
                                fontSize = 12.sp,
                                color = p.heroOnAccent.copy(alpha = 0.85f)
                            )
                        }
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(p.heroOnAccent.copy(alpha = 0.14f))
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = strings.closeBtn, tint = p.heroOnAccent)
                        }
                    }
                }

                GuideStepCard("1", Icons.Rounded.HeadsetMic, p.liveTactical, p.tacticalGreenBg, strings.guideStep1Title, strings.guideStep1Body)
                GuideStepCard("2", Icons.Rounded.AutoAwesome, p.accentPrimary, p.silverSoftBg, strings.guideStep2Title, strings.guideStep2Body)
                GuideStepCard("3", Icons.Rounded.Hub, p.accentSlate, p.slateSoftBg, strings.guideStep3Title, strings.guideStep3Body)
                GuideStepCard("4", Icons.Rounded.PhoneAndroid, p.amberTactical, p.bronzeSoftBg, strings.guideStep4Title, strings.guideStep4Body)

                Card(
                    colors = CardDefaults.cardColors(containerColor = p.cardSurface),
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.dp, p.cardBorder)
                ) {
                    Column(
                        modifier = Modifier.padding(15.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .background(p.bronzeSoftBg),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Rounded.BatteryChargingFull, contentDescription = null, tint = p.amberTactical, modifier = Modifier.size(17.dp))
                            }
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = "${oemGuide.title(language)} (${oemGuide.brandName})",
                                fontWeight = FontWeight.Bold,
                                color = p.amberTactical,
                                fontSize = 14.sp
                            )
                        }
                        Text(
                            text = oemGuide.steps(language),
                            color = p.textSecondary,
                            fontSize = 13.sp,
                            lineHeight = 19.sp
                        )
                        Button(
                            onClick = onOpenOemSettings,
                            colors = ButtonDefaults.buttonColors(containerColor = p.slateSoftBg, contentColor = p.textPrimary),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(strings.guideBatteryBtn, fontWeight = FontWeight.Bold, maxLines = 1)
                        }
                    }
                }

                Button(
                    onClick = onDismiss,
                    colors = ButtonDefaults.buttonColors(containerColor = p.accentPrimary, contentColor = p.heroOnAccent),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                ) {
                    Text(strings.guideGotItBtn, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                }
            }
        }
    }
}

@Composable
private fun GuideStepCard(
    stepNumber: String,
    icon: ImageVector,
    accent: Color,
    softBg: Color,
    title: String,
    body: String
) {
    val p = LocalRiderPalette.current
    Card(
        colors = CardDefaults.cardColors(containerColor = p.cardSurface),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, p.cardBorder)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.Top
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(softBg),
                contentAlignment = Alignment.Center
            ) {
                Text(text = stepNumber, color = accent, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(text = title, color = p.textPrimary, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                }
                Spacer(Modifier.height(4.dp))
                Text(text = body, color = p.textSecondary, fontSize = 12.5.sp, lineHeight = 18.sp)
            }
        }
    }
}
