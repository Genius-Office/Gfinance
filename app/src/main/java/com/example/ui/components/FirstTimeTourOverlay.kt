package com.example.ui.components

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.domain.AppLanguage
import com.example.ui.theme.*

private data class TourSlide(
    val icon: ImageVector,
    val accent: Color,
    @param:StringRes val titleRes: Int,
    @param:StringRes val bodyRes: Int,
    @param:StringRes val tipRes: Int
)

private val tourSlides = listOf(
    TourSlide(
        icon = Icons.Default.Dashboard,
        accent = ForestGreenPrimary,
        titleRes = R.string.tour_slide1_title,
        bodyRes = R.string.tour_slide1_body,
        tipRes = R.string.tour_slide1_tip
    ),
    TourSlide(
        icon = Icons.Default.AddCircle,
        accent = Color(0xFF0284C7),
        titleRes = R.string.tour_slide2_title,
        bodyRes = R.string.tour_slide2_body,
        tipRes = R.string.tour_slide2_tip
    ),
    TourSlide(
        icon = Icons.AutoMirrored.Filled.ReceiptLong,
        accent = Color(0xFF7C3AED),
        titleRes = R.string.tour_slide3_title,
        bodyRes = R.string.tour_slide3_body,
        tipRes = R.string.tour_slide3_tip
    ),
    TourSlide(
        icon = Icons.Default.AccountBalanceWallet,
        accent = Color(0xFFD97706),
        titleRes = R.string.tour_slide4_title,
        bodyRes = R.string.tour_slide4_body,
        tipRes = R.string.tour_slide4_tip
    ),
    TourSlide(
        icon = Icons.Default.Flag,
        accent = Color(0xFF059669),
        titleRes = R.string.tour_slide5_title,
        bodyRes = R.string.tour_slide5_body,
        tipRes = R.string.tour_slide5_tip
    ),
    TourSlide(
        icon = Icons.Default.Shield,
        accent = Color(0xFF1E3A8A),
        titleRes = R.string.tour_slide6_title,
        bodyRes = R.string.tour_slide6_body,
        tipRes = R.string.tour_slide6_tip
    )
)

/**
 * Skippable 6-step First-Time Onboarding Tour backed strictly by Android string resources.
 */
@Composable
fun FirstTimeTourOverlay(
    currentLanguage: AppLanguage,
    onSelectLanguage: (AppLanguage) -> Unit,
    onFinish: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    var currentStep by remember { mutableIntStateOf(0) }
    val totalSlides = tourSlides.size

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colorScheme.background)
            .statusBarsPadding()
            .navigationBarsPadding()
            .testTag("first_time_tour_overlay")
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = colorScheme.surfaceVariant.copy(alpha = 0.7f),
                    border = BorderStroke(1.dp, colorScheme.outlineVariant)
                ) {
                    Row(modifier = Modifier.padding(3.dp)) {
                        listOf(
                            AppLanguage.ENGLISH to "English",
                            AppLanguage.SWAHILI to "Kiswahili"
                        ).forEach { (lang, label) ->
                            val selected = currentLanguage == lang
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(if (selected) ForestGreenPrimary else Color.Transparent)
                                    .clickable { onSelectLanguage(lang) }
                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                                    .testTag("tour_lang_switch_${lang.code}")
                            ) {
                                Text(
                                    text = label,
                                    fontSize = 12.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selected) PureWhite else colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                TextButton(
                    onClick = onFinish,
                    modifier = Modifier.testTag("tour_skip_button")
                ) {
                    Text(
                        text = stringResource(R.string.action_skip),
                        fontWeight = FontWeight.SemiBold,
                        color = colorScheme.onSurfaceVariant
                    )
                }
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                contentAlignment = Alignment.Center
            ) {
                AnimatedContent(targetState = currentStep, label = "tour_step_anim") { step ->
                    if (step < totalSlides) {
                        val slide = tourSlides[step]
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = slide.accent.copy(alpha = 0.14f),
                                border = BorderStroke(2.dp, slide.accent),
                                modifier = Modifier.size(86.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = slide.icon,
                                        contentDescription = null,
                                        tint = slide.accent,
                                        modifier = Modifier.size(42.dp)
                                    )
                                }
                            }

                            Text(
                                text = "${step + 1} / $totalSlides",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = slide.accent
                            )

                            Text(
                                text = stringResource(slide.titleRes),
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center,
                                color = colorScheme.onBackground
                            )

                            Text(
                                text = stringResource(slide.bodyRes),
                                style = MaterialTheme.typography.bodyLarge,
                                textAlign = TextAlign.Center,
                                color = colorScheme.onSurfaceVariant,
                                lineHeight = 23.sp
                            )

                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = slide.accent.copy(alpha = 0.10f),
                                border = BorderStroke(1.dp, slide.accent.copy(alpha = 0.35f)),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.TipsAndUpdates,
                                        contentDescription = null,
                                        tint = slide.accent,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Text(
                                        text = stringResource(slide.tipRes),
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = ForestGreenPrimary.copy(alpha = 0.14f),
                                border = BorderStroke(2.dp, ForestGreenPrimary),
                                modifier = Modifier.size(86.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Default.Language,
                                        contentDescription = null,
                                        tint = ForestGreenPrimary,
                                        modifier = Modifier.size(42.dp)
                                    )
                                }
                            }

                            Text(
                                text = stringResource(R.string.tour_choose_language_title),
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center,
                                color = colorScheme.onBackground
                            )

                            Text(
                                text = stringResource(R.string.tour_choose_language_body),
                                style = MaterialTheme.typography.bodyMedium,
                                textAlign = TextAlign.Center,
                                color = colorScheme.onSurfaceVariant
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                listOf(
                                    Triple(AppLanguage.ENGLISH, "🇺🇸 English", R.string.tour_lang_en_desc),
                                    Triple(AppLanguage.SWAHILI, "🇹🇿 Kiswahili", R.string.tour_lang_sw_desc)
                                ).forEach { (lang, title, descRes) ->
                                    val selected = currentLanguage == lang
                                    Surface(
                                        shape = RoundedCornerShape(16.dp),
                                        color = if (selected) ForestGreenPrimary.copy(alpha = 0.14f) else colorScheme.surface,
                                        border = BorderStroke(
                                            width = if (selected) 2.dp else 1.dp,
                                            color = if (selected) ForestGreenPrimary else colorScheme.outlineVariant
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(16.dp))
                                            .clickable { onSelectLanguage(lang) }
                                            .testTag("tour_final_lang_${lang.code}")
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(14.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(
                                                text = title,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 15.sp,
                                                color = colorScheme.onSurface
                                            )
                                            Text(
                                                text = stringResource(descRes),
                                                fontSize = 12.sp,
                                                color = colorScheme.onSurfaceVariant,
                                                maxLines = 2,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    repeat(totalSlides + 1) { idx ->
                        val active = idx == currentStep
                        Box(
                            modifier = Modifier
                                .padding(horizontal = 4.dp)
                                .height(8.dp)
                                .width(if (active) 22.dp else 8.dp)
                                .clip(CircleShape)
                                .background(
                                    if (active) ForestGreenPrimary
                                    else colorScheme.outlineVariant
                                )
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (currentStep > 0) {
                        OutlinedButton(
                            onClick = { currentStep-- },
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.action_back))
                        }
                    } else {
                        Spacer(modifier = Modifier.width(1.dp))
                    }

                    Button(
                        onClick = {
                            if (currentStep < totalSlides) {
                                currentStep++
                            } else {
                                onFinish()
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = ForestGreenPrimary, contentColor = PureWhite),
                        modifier = Modifier.testTag("tour_next_or_finish_button")
                    ) {
                        Text(
                            text = when {
                                currentStep < totalSlides - 1 -> stringResource(R.string.action_next)
                                currentStep == totalSlides - 1 -> stringResource(R.string.tour_btn_choose_language)
                                else -> stringResource(R.string.tour_btn_start_app)
                            },
                            fontWeight = FontWeight.Bold
                        )
                        if (currentStep < totalSlides) {
                            Spacer(modifier = Modifier.width(6.dp))
                            Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
        }
    }
}
