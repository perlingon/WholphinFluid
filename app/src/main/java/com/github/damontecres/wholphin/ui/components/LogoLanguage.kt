package com.github.damontecres.wholphin.ui.components

import com.github.damontecres.wholphin.data.model.BaseItem
import org.jellyfin.sdk.model.api.BaseItemDto

/**
 * Decides when a title's logo is hidden because it is drawn in a script most viewers can't read
 * (Chinese, Japanese, Korean, Cyrillic, Arabic, ...). The title is then shown as plain text.
 *
 * Jellyfin does not give an original language on an item, so the script of the item's original
 * title (which the metadata providers store in the original language) is used. Where there is no
 * original title, or it is written in Latin letters, the logo is shown.
 */
object LogoLanguage {
    /** Original language codes (ISO 639-1, plus TMDB's "cn") whose logos are not in Latin script */
    private val nonLatinLanguages =
        setOf(
            "zh",
            "cn",
            "ja",
            "ko",
            "ru",
            "uk",
            "be",
            "bg",
            "sr",
            "mk",
            "kk",
            "ky",
            "mn",
            "tg",
            "ar",
            "fa",
            "ur",
            "ps",
            "he",
            "yi",
            "th",
            "hi",
            "bn",
            "ta",
            "te",
            "ml",
            "kn",
            "mr",
            "gu",
            "pa",
            "ne",
            "si",
            "my",
            "km",
            "lo",
            "ka",
            "hy",
            "el",
            "am",
        )

    /** For a language code from TMDB/Seerr; a missing code shows the logo */
    fun isNonLatinLanguage(languageCode: String?): Boolean = languageCode?.lowercase()?.substringBefore('-') in nonLatinLanguages

    /** True when most of the letters in [text] are not Latin letters */
    fun isMostlyNonLatin(text: String?): Boolean {
        if (text.isNullOrBlank()) return false
        var latin = 0
        var other = 0
        text.forEach { ch ->
            if (ch.isLetter()) {
                if (Character.UnicodeScript.of(ch.code) in latinScripts) latin++ else other++
            }
        }
        return other > latin
    }

    private val latinScripts =
        setOf(Character.UnicodeScript.LATIN, Character.UnicodeScript.COMMON)

    fun shouldHideLogo(data: BaseItemDto?): Boolean = isMostlyNonLatin(data?.originalTitle)

    fun shouldHideLogo(item: BaseItem?): Boolean = shouldHideLogo(item?.data)
}
