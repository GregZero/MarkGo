package com.gregzero.markgo.ui

import com.gregzero.markgo.R

/** Infos sous le nom d'une carte (0.6.11, demande de Greg : rien par défaut). */
enum class CardInfo(val label: Int) {
    NONE(R.string.card_info_none),
    STORE(R.string.card_info_store),
    NUMBER(R.string.card_info_number),
    BOTH(R.string.card_info_both),
}

/** Tri des cartes dans l'affichage « Tris » (remplace les groupes par magasin, 0.6.11). */
enum class CardSort(val label: Int) {
    USED(R.string.sort_used),
    RECENT(R.string.sort_recent),
    TYPE(R.string.sort_type),
}

/**
 * Affichage des magasins, articles ou listes sur cet appareil (0.6.19, demande de Greg) : infos sous le nom ou nom seul,
 * lignes compactes. Réglé dans ⋮ › Réglages de l'onglet, pour chaque onglet.
 */
data class TabDisplay(
    val info: Boolean = true,
    val compact: Boolean = false,
)

/** Affichage des cartes sur cet appareil : infos sous le nom, lignes compactes, tri. */
data class CardDisplay(
    val info: CardInfo = CardInfo.NONE,
    val compact: Boolean = false,
    val sort: CardSort = CardSort.USED,
)
