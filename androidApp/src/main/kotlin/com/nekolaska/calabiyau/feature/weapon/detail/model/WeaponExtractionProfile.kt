package com.nekolaska.calabiyau.feature.weapon.detail.model

/** The published stats for this weapon in 弦溯战线, separate from regular-mode damage. */
data class WeaponExtractionProfile(
    val attributes: List<WeaponDataValue>,
    val grades: List<WeaponExtractionGrade>,
    val attachmentSlotCount: String?,
    val attachments: List<WeaponExtractionSlot>,
    val previewUrl: String?
)

data class WeaponExtractionGrade(
    val code: Int,
    val name: String,
    val damage: String?,
    val referencePrice: String?,
    val systemPrice: String?
)

data class WeaponExtractionSlot(val name: String, val options: List<String>)
