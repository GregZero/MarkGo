package com.gregzero.markgo.core

import java.text.BreakIterator

/** Nombre maximal de caractères visibles du texte d'icône. */
const val ICON_TEXT_MAX = 6

/**
 * Texte affiché dans l'icône (même règle que web/js/core.js `iconLabel`) : [iconText] s'il est renseigné,
 * coupé à [ICON_TEXT_MAX] caractères visibles ; sinon le premier caractère visible du nom, en majuscule.
 * Un emoji compte pour un caractère, même s'il occupe plusieurs unités UTF-16.
 */
fun iconLabel(name: String, iconText: String?): String {
    val custom = iconText?.trim().orEmpty()
    if (custom.isNotEmpty()) return graphemes(custom).take(ICON_TEXT_MAX).joinToString("")
    return graphemes(name.trim()).firstOrNull()?.uppercase() ?: "?"
}

/** Caractères visibles (graphèmes) d'un texte. */
fun graphemes(text: String): List<String> {
    val it = BreakIterator.getCharacterInstance()
    it.setText(text)
    val out = ArrayList<String>()
    var start = it.first()
    var end = it.next()
    while (end != BreakIterator.DONE) {
        out += text.substring(start, end)
        start = end
        end = it.next()
    }
    return out
}
