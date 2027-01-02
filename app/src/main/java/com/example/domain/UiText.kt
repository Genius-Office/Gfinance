package com.example.domain

import android.content.Context
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource

/**
 * Locale-aware UI text wrapper so ViewModels and domain services pass Android string/plural
 * resource IDs rather than hardcoded finished sentences.
 */
sealed interface UiText {
    data class Dynamic(val value: String) : UiText

    data class StringResource(
        @param:StringRes val resId: Int,
        val args: List<Any> = emptyList()
    ) : UiText {
        constructor(@StringRes resId: Int, vararg args: Any) : this(resId, args.toList())
    }

    data class PluralResource(
        @param:PluralsRes val resId: Int,
        val quantity: Int,
        val args: List<Any> = emptyList()
    ) : UiText {
        constructor(@PluralsRes resId: Int, quantity: Int, vararg args: Any) : this(
            resId = resId,
            quantity = quantity,
            args = args.toList()
        )
    }

    fun asString(context: Context, language: AppLanguage = LanguageService.currentLanguage.value): String {
        val locCtx = LanguageService.localizedContext(context, language)
        return when (this) {
            is Dynamic -> value
            is StringResource -> if (args.isEmpty()) {
                locCtx.getString(resId)
            } else {
                locCtx.getString(resId, *args.toTypedArray())
            }
            is PluralResource -> if (args.isEmpty()) {
                locCtx.resources.getQuantityString(resId, quantity, quantity)
            } else {
                locCtx.resources.getQuantityString(resId, quantity, *args.toTypedArray())
            }
        }
    }

    @Composable
    fun asString(): String = when (this) {
        is Dynamic -> value
        is StringResource -> if (args.isEmpty()) {
            stringResource(resId)
        } else {
            stringResource(resId, *args.toTypedArray())
        }
        is PluralResource -> if (args.isEmpty()) {
            pluralStringResource(resId, quantity, quantity)
        } else {
            pluralStringResource(resId, quantity, *args.toTypedArray())
        }
    }
}
