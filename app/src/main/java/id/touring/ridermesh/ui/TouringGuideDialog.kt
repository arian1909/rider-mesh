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
import androidx.compose.ui.graphics.Brush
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
            shape = RoundedCornerShape(28.dp),
            color = p.bgCanvas,
            border = BorderStroke(1.dp, p.cardBorder)
        ) {
            Column(
                modifier = Modifier
                    .padding(20.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Colorful Gradient Header Banner
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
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
                                fontSize = 20.sp,
                                color = Color.White
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = strings.guideSubtitle,
                                fontSize = 12.sp,
                                color = Color.White.copy(alpha = 0.9f)
                            )
                        }
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.22f))
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = strings.closeBtn, tint = Color.White)
                        }
                    }
                }

                GuideStepCard(
                    stepNumber = "1",
                    icon = Icons.Rounded.HeadsetMic,
                    accent = p.liveEmerald,
                    softBg = p.emeraldSoftBg,
                    title = strings.guideStep1Title,
                    body = strings.guideStep1Body
                )

                GuideStepCard(
                    stepNumber = "2",
                    icon = Icons.Rounded.AutoAwesome,
                    accent = p.electricBlue,
                    softBg = p.blueSoftBg,
                    title = strings.guideStep2Title,
                    body = strings.guideStep2Body
                )

                GuideStepCard(
                    stepNumber = "3",
                    icon = Icons.Rounded.Hub,
                    accent = p.vividViolet,
                    softBg = p.violetSoftBg,
                    title = strings.guideStep3Title,
                    body = strings.guideStep3Body
                )

                GuideStepCard(
                    stepNumber = "4",
                    icon = Icons.Rounded.PhoneAndroid,
                    accent = p.brandOrange,
                    softBg = p.orangeSoftBg,
                    title = strings.guideStep4Title,
                    body = strings.guideStep4Body
                )

                Card(
                    colors = CardDefaults.cardColors(containerColor = p.cardSurface),
                    shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(1.dp, p.amberAlert.copy(alpha = 0.45f))
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .background(p.orangeSoftBg),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Rounded.BatteryChargingFull,
                                    contentDescription = null,
                                    tint = p.amberAlert,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = "${oemGuide.title(language)} (${oemGuide.brandName})",
                                fontWeight = FontWeight.Bold,
                                color = p.amberAlert,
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
                            colors = ButtonDefaults.buttonColors(
                                containerColor = p.orangeSoftBg,
                                contentColor = p.brandOrange
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(strings.guideBatteryBtn, fontWeight = FontWeight.Bold, maxLines = 1)
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(
                            Brush.horizontalGradient(listOf(p.electricBlue, p.vividViolet))
                        )
                ) {
                    Button(
                        onClick = onDismiss,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color.Transparent,
                            contentColor = Color.White
                        ),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.matchParentSize()
                    ) {
                        Text(strings.guideGotItBtn, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                    }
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
        shape = RoundedCornerShape(18.dp),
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
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(softBg),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = stepNumber,
                    color = accent,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 15.sp
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = title,
                        color = p.textPrimary,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = body,
                    color = p.textSecondary,
                    fontSize = 13.sp,
                    lineHeight = 18.sp
                )
            }
        }
    }
}
