package com.nekolaska.calabiyau.feature.weapon.detail.model

internal const val WEAPON_ARTWORK_HEADING = "外观官宣图"

data class WeaponArtworkGallery(val wikiUrl: String, val artworks: List<WeaponArtwork>)

data class WeaponArtwork(
    val fileName: String,
    val caption: String?,
    val originalUrl: String?,
    val previewUrl: String?
) {
    val title: String get() = caption ?: fileName
}
