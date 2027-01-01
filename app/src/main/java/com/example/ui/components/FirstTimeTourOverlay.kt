package com.example.ui.components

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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.domain.AppLanguage
import com.example.ui.theme.*

private data class TourSlide(
    val icon: ImageVector,
    val accent: Color,
    val titleEn: String,
    val titleSw: String,
    val bodyEn: String,
    val bodySw: String,
    val tipEn: String,
    val tipSw: String
)

private val tourSlides = listOf(
    TourSlide(
        icon = Icons.Default.Dashboard,
        accent = ForestGreenPrimary,
        titleEn = "Dashboard & Bottom Tabs",
        titleSw = "Dashibodi na Vichupo vya Chini",
        bodyEn = "Move effortlessly between Dashboard, Records, Budgets, Milestones, and Settings. Open Planner and AI Advisory from the top bar — or expand to 6 or 7 bottom tabs anytime.",
        bodySw = "Sogea kwa urahisi kati ya Dashibodi, Kumbukumbu, Bajeti, Malengo na Mipangilio. Fungua Shajara na Ushauri wa AI kutoka juu — au badilisha kuwa vichupo 6 au 7 wakati wowote.",
        tipEn = "Everything starts at zero balance so your real numbers stay clean.",
        tipSw = "Kila akaunti inaanza na salio 0 ili namba zako halisi ziwe sahihi."
    ),
    TourSlide(
        icon = Icons.Default.AddCircle,
        accent = Color(0xFF0284C7),
        titleEn = "Add Expenses, Income & Transfers with +",
        titleSw = "Rekodi Matumizi, Mapato na Uhamisho kwa +",
        bodyEn = "Tap + to record daily spending, salaries, or internal transfers between Cash, M-Pesa, Mixx by Yas, Airtel Money, HaloPesa, NMB, CRDB, Savings, Kibubu, UTT, DSE, and Mgodi.",
        bodySw = "Bonyeza + kurekodi matumizi ya kila siku, mshahara, au uhamisho kati ya Fedha Mkononi, M-Pesa, Mixx by Yas, Airtel Money, HaloPesa, NMB, CRDB, Akiba, Kibubu, UTT, DSE na Mgodi.",
        tipEn = "Moving money to Savings or UTT is recorded as a transfer, never an expense.",
        tipSw = "Kuhamisha pesa kwenda Akiba au UTT ni uhamisho, si matumizi."
    ),
    TourSlide(
        icon = Icons.AutoMirrored.Filled.ReceiptLong,
        accent = Color(0xFF7C3AED),
        titleEn = "Records: Today, Daily, Monthly, Calendar",
        titleSw = "Kumbukumbu: Leo, Kila Siku, Kila Mwezi, Kalenda",
        bodyEn = "Records opens straight to Today so you see today's spending at a glance. Switch to Daily for the whole month with weekly totals, Monthly for the full year, or Calendar for a day-by-day grid.",
        bodySw = "Kumbukumbu hufunguka moja kwa moja kwenye Leo ili uone matumizi ya leo kwa haraka. Badilisha kwenda Kila Siku kwa mwezi mzima, Kila Mwezi kwa mwaka, au Kalenda.",
        tipEn = "Swipe right on a row to edit; swipe left to delete with instant Undo.",
        tipSw = "Telezesha kulia kuhariri muamala; telezesha kushoto kufuta na Tendua."
    ),
    TourSlide(
        icon = Icons.Default.AccountBalanceWallet,
        accent = Color(0xFFD97706),
        titleEn = "Accounts & Categories",
        titleSw = "Akaunti na Makundi",
        bodyEn = "We prepared ready-made Tanzanian accounts and categories for you. Rename, drag to reorder, hide, merge, or delete any item in Settings → Accounts & Categories without ever losing history.",
        bodySw = "Tumekuandalia akaunti na makundi tayari ya Kitanzania. Badilisha jina, panga upya kwa kuvuta, ficha, unganisha, au futa kwenye Mipangilio → Akaunti na Makundi bila kupoteza historia.",
        tipEn = "Protected Others and Transaction Fees keep your ledger balanced.",
        tipSw = "Akaunti ya Nyingine na Makato ya Miamala zinalindwa kwa usalama wa salio."
    ),
    TourSlide(
        icon = Icons.Default.Flag,
        accent = Color(0xFF059669),
        titleEn = "Budgets, Milestones & Reminders",
        titleSw = "Bajeti, Malengo na Vikumbusho",
        bodyEn = "Explore our Sample (Mfano) plan for inspiration — budgets, emergency fund goals, habits, and monthly bill reminders. Tap 'Use this' to turn any sample into a real item, or 'Remove all samples' anytime.",
        bodySw = "Chunguza mpango wa Mfano — bajeti, malengo ya akiba ya dharura, tabia na vikumbusho vya bili. Bonyeza 'Tumia hii' kugeuza mfano kuwa halisi, au 'Ondoa mifano yote' wakati wowote.",
        tipEn = "Samples never change your real balances, totals, or AI advice.",
        tipSw = "Mifano haibadilishi salio lako, jumla, wala ushauri wa AI."
    ),
    TourSlide(
        icon = Icons.Default.Shield,
        accent = Color(0xFF1E3A8A),
        titleEn = "Optional SMS, Group Recording, Backup & App Lock",
        titleSw = "SMS za Hiari, Kurekodi kwa Kundi, Nakala na Kufuli",
        bodyEn = "Turn on optional features whenever you're ready: automatic mobile-money SMS detection, multi-item Group Recording, AES-256 encrypted Google Drive backups, and PIN/Biometric App Lock.",
        bodySw = "Washa vipengele vya hiari ukiwa tayari: kugundua SMS za pesa za simu moja kwa moja, Kurekodi kwa Kundi, nakala zilizosimbwa za Google Drive, na kufuli ya PIN au alama ya kidole.",
        tipEn = "Permissions are only requested when you turn on the feature that needs them.",
        tipSw = "Ruhusa huombwa tu utakapowasha kipengele kinachozihitaji."
    )
)

/**
 * Skippable 6-step First-Time Onboarding Tour with:
 * - Immediate English / Kiswahili switch on screen 1 (so Swahili speakers can read the tour)
 * - Ending language choice that translates the app + all untouched default & sample names
 * - Replayable anytime from Help
 * - Zero permission requests during the tour
 */
@Composable
fun FirstTimeTourOverlay(
    currentLanguage: AppLanguage,
    onSelectLanguage: (AppLanguage) -> Unit,
    onFinish: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val isSwahili = currentLanguage == AppLanguage.SWAHILI
    // Steps 0..5 are the 6 tour slides; step 6 is the final English/Kiswahili confirmation card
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
            // Top bar: Language Switch on Screen 1+ AND Skip button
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
                        text = if (isSwahili) "Ruka" else "Skip",
                        fontWeight = FontWeight.SemiBold,
                        color = colorScheme.onSurfaceVariant
                    )
                }
            }

            // Center Slide or Final Language Choice Card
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
                                text = if (isSwahili) slide.titleSw else slide.titleEn,
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center,
                                color = colorScheme.onBackground
                            )

                            Text(
                                text = if (isSwahili) slide.bodySw else slide.bodyEn,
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
                                        text = if (isSwahili) slide.tipSw else slide.tipEn,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = colorScheme.onSurface
                                    )
                                }
                            }
                        }
                    } else {
                        // Final Language Choice Card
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
                                text = if (isSwahili) "Chagua Lugha Yako" else "Choose Your Language",
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Center,
                                color = colorScheme.onBackground
                            )

                            Text(
                                text = if (isSwahili) {
                                    "Chaguo lako linatafsiri programu pamoja na majina yote chaguo-msingi na mifano. Unaweza kubadilisha baadaye kwenye Mipangilio → Lugha."
                                } else {
                                    "Your choice translates the app and every default and sample name. You can change it anytime in Settings → Language Settings."
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                textAlign = TextAlign.Center,
                                color = colorScheme.onSurfaceVariant
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                listOf(
                                    Triple(AppLanguage.ENGLISH, "🇺🇸 English", "Default accounts & categories in English"),
                                    Triple(AppLanguage.SWAHILI, "🇹🇿 Kiswahili", "Akaunti na makundi kwa Kiswahili")
                                ).forEach { (lang, title, desc) ->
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
                                                text = desc,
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

            // Bottom Navigation: Dots + Back / Next / Finish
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
                            Text(if (isSwahili) "Nyuma" else "Back")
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
                                currentStep < totalSlides - 1 -> if (isSwahili) "Endelea" else "Next"
                                currentStep == totalSlides - 1 -> if (isSwahili) "Chagua Lugha" else "Choose Language"
                                else -> if (isSwahili) "Anza Kutumia GFinance" else "Start Using GFinance"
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
