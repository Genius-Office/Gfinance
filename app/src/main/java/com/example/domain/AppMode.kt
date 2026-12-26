package com.example.domain

import androidx.compose.runtime.compositionLocalOf

/**
 * App Mode: Learner Mode vs Pro Mode
 *
 * - Learner Mode:
 *   Full explanations on what different features mean, formula breakdowns, guides,
 *   and tutorials about app functionality are visible throughout all screens and tabs.
 *
 * - Pro Mode:
 *   All explanations of app functionality or tabs are removed. Empty vacant spaces are
 *   eliminated with a compact, classic, and professional arrangement focused strictly on
 *   features, metrics, and icons.
 */
enum class AppMode(
    val id: String,
    val title: String,
    val subtitle: String,
    val badgeLabel: String,
    val description: String
) {
    LEARNER(
        id = "learner",
        title = "Learner Mode",
        subtitle = "Detailed explanations, feature guides & contextual tips",
        badgeLabel = "LEARNER",
        description = "Explanations on what different features mean, formula breakdowns, guides, and tutorials about app functionality are visible throughout all screens and tabs."
    ),
    PRO(
        id = "pro",
        title = "Pro Mode",
        subtitle = "Clean, classic, icon-driven view without verbose explanations",
        badgeLabel = "PRO",
        description = "All explanations of app functionality or tabs are removed. Empty vacant spaces are eliminated with a compact, classic, and professional arrangement focused strictly on features, metrics, and icons."
    )
}

/**
 * CompositionLocal to access the current AppMode anywhere in the Compose tree.
 */
val LocalAppMode = compositionLocalOf { AppMode.LEARNER }
