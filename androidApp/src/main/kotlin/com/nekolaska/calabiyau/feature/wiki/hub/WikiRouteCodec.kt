package com.nekolaska.calabiyau.feature.wiki.hub

import android.net.Uri
import androidx.compose.runtime.saveable.listSaver
import com.nekolaska.calabiyau.feature.wiki.extraction.model.DropDifficulty
import com.nekolaska.calabiyau.feature.wiki.extraction.model.ExtractionCatalogKind
import com.nekolaska.calabiyau.feature.wiki.mechanics.model.MechanicsKind

private const val ROUTE_SEPARATOR = "|"

private fun encodeRoutePart(value: String?): String = Uri.encode(value.orEmpty())

private fun decodeRoutePart(value: String?): String? {
    if (value.isNullOrEmpty()) return null
    return Uri.decode(value)
}

internal fun WikiRoute.encode(): String = when (this) {
    WikiRoute.Home -> "home"
    WikiRoute.QuickEntryEditor -> "quickEntryEditor"
    WikiRoute.Characters -> "characters"
    is WikiRoute.CharDetail -> "charDetail$ROUTE_SEPARATOR${encodeRoutePart(name)}$ROUTE_SEPARATOR${
        encodeRoutePart(
            portrait
        )
    }$ROUTE_SEPARATOR${encodeRoutePart(source)}"

    WikiRoute.Weapons -> "weapons"
    is WikiRoute.WeaponDetail -> "weaponDetail$ROUTE_SEPARATOR${encodeRoutePart(name)}$ROUTE_SEPARATOR${encodeRoutePart(imageUrl)}"
    WikiRoute.Maps -> "maps"
    is WikiRoute.ModeMaps -> "modeMaps$ROUTE_SEPARATOR${encodeRoutePart(templateName)}"
    is WikiRoute.MapDetail -> "mapDetail$ROUTE_SEPARATOR${encodeRoutePart(name)}$ROUTE_SEPARATOR${
        encodeRoutePart(
            imageUrl
        )
    }$ROUTE_SEPARATOR${encodeRoutePart(source)}"

    WikiRoute.Items -> "items"
    WikiRoute.MobileItems -> "mobileItems"
    is WikiRoute.Costumes -> "costumes$ROUTE_SEPARATOR${encodeRoutePart(character)}"
    is WikiRoute.WeaponSkins -> "weaponSkins$ROUTE_SEPARATOR${encodeRoutePart(weapon)}"
    WikiRoute.Activities -> "activities"
    WikiRoute.Announcements -> "announcements"
    WikiRoute.GameModes -> "gameModes"
    WikiRoute.MobileGameModes -> "mobileGameModes"
    WikiRoute.QiuqiuBattle -> "qiuqiuBattle"
    WikiRoute.SoloBattle -> "soloBattle"
    WikiRoute.ExtractionHub -> "extractionHub"
    WikiRoute.ExtractionMode -> "extractionMode"
    WikiRoute.ExtractionSources -> "extractionSources"
    WikiRoute.ExtractionGuns -> "extractionGuns"
    WikiRoute.ExtractionArmor -> "extractionArmor"
    WikiRoute.ExtractionWorkshop -> "extractionWorkshop"
    is WikiRoute.ExtractionCatalog -> "extractionCatalog|${kind.name}" +
        if (kind == ExtractionCatalogKind.DROPS && difficulty != DropDifficulty.BASE) "|${difficulty.key}" else ""
    WikiRoute.BalanceData -> "balanceData"
    is WikiRoute.BalanceTrend -> character?.let { "balanceTrend$ROUTE_SEPARATOR${encodeRoutePart(it)}" } ?: "balanceTrend"
    WikiRoute.Voting -> "voting"
    WikiRoute.BioCards -> "bioCards"
    WikiRoute.BioMobileCards -> "bioMobileCards"
    WikiRoute.Story -> "story"
    WikiRoute.GameHistory -> "gameHistory"
    WikiRoute.Submissions -> "submissions"
    WikiRoute.Memes -> "memes"
    WikiRoute.Collaborations -> "collaborations"
    WikiRoute.Bgm -> "bgm"
    WikiRoute.Navigation -> "navigation"
    WikiRoute.Wallpapers -> "wallpapers"
    WikiRoute.Stickers -> "stickers"
    WikiRoute.Comics -> "comics"
    WikiRoute.MeowLanguage -> "meowLanguage"
    WikiRoute.GameTips -> "gameTips"
    WikiRoute.PcGameSettings -> "pcGameSettings"
    WikiRoute.BeginnerGuide -> "beginnerGuide"
    is WikiRoute.Mechanics -> "mechanics|${kind.name}"
    WikiRoute.Baseplates -> "baseplates"
    WikiRoute.PersonalCards -> "personalCards"
    WikiRoute.Encasings -> "encasings"
    WikiRoute.Medals -> "medals"
    WikiRoute.MobileMedals -> "mobileMedals"
    WikiRoute.Sprays -> "sprays"
    WikiRoute.ChatBubbles -> "chatBubbles"
    WikiRoute.MobileChatBubbles -> "mobileChatBubbles"
    WikiRoute.Headgear -> "headgear"
    WikiRoute.StringerActions -> "stringerActions"
    WikiRoute.StringerTalents -> "stringerTalents"
    WikiRoute.StringerPushCards -> "stringerPushCards"
    WikiRoute.AvatarFrames -> "avatarFrames"
    WikiRoute.RoomAppearances -> "roomAppearances"
    WikiRoute.LoungeFigures -> "loungeFigures"
    WikiRoute.VehicleSkins -> "vehicleSkins"
    WikiRoute.Oath -> "oath"
    WikiRoute.Imprints -> "imprints"
    WikiRoute.Achievements -> "achievements"
    WikiRoute.PlayerLevels -> "playerLevels"
    WikiRoute.InteractionItems -> "interactionItems"
    WikiRoute.GameplayHub -> "gameplayHub"
    WikiRoute.DecorationHub -> "decorationHub"
    WikiRoute.CatalogHub -> "catalogHub"
    WikiRoute.ExtensionHub -> "extensionHub"
}

internal fun decodeRoute(encoded: String): WikiRoute? {
    val parts = encoded.split(ROUTE_SEPARATOR)
    return when (parts.firstOrNull()) {
        "home" -> WikiRoute.Home
        "quickEntryEditor" -> WikiRoute.QuickEntryEditor
        "characters" -> WikiRoute.Characters
        "charDetail" -> WikiRoute.CharDetail(
            name = decodeRoutePart(parts.getOrNull(1)) ?: return null,
            portrait = decodeRoutePart(parts.getOrNull(2)),
            source = decodeRoutePart(parts.getOrNull(3)) ?: "list"
        )

        "weapons" -> WikiRoute.Weapons
        "weaponDetail" -> WikiRoute.WeaponDetail(
            name = decodeRoutePart(parts.getOrNull(1)) ?: return null,
            imageUrl = decodeRoutePart(parts.getOrNull(2))
        )

        "maps" -> WikiRoute.Maps
        "modeMaps" -> WikiRoute.ModeMaps(decodeRoutePart(parts.getOrNull(1)) ?: return null)
        "mapDetail" -> WikiRoute.MapDetail(
            name = decodeRoutePart(parts.getOrNull(1)) ?: return null,
            imageUrl = decodeRoutePart(parts.getOrNull(2)),
            source = decodeRoutePart(parts.getOrNull(3)) ?: "list"
        )

        "items" -> WikiRoute.Items
        "mobileItems" -> WikiRoute.MobileItems
        "costumes" -> WikiRoute.Costumes(decodeRoutePart(parts.getOrNull(1)))
        "weaponSkins" -> WikiRoute.WeaponSkins(decodeRoutePart(parts.getOrNull(1)))
        "activities" -> WikiRoute.Activities
        "announcements" -> WikiRoute.Announcements
        "gameModes" -> WikiRoute.GameModes
        "mobileGameModes" -> WikiRoute.MobileGameModes
        "qiuqiuBattle" -> WikiRoute.QiuqiuBattle
        "soloBattle" -> WikiRoute.SoloBattle
        "extractionHub" -> WikiRoute.ExtractionHub
        "extractionMode" -> WikiRoute.ExtractionMode
        "extractionSources" -> WikiRoute.ExtractionSources
        "extractionGuns" -> WikiRoute.ExtractionGuns
        "extractionArmor" -> WikiRoute.ExtractionArmor
        "extractionWorkshop" -> WikiRoute.ExtractionWorkshop
        "extractionCatalog" -> {
            val kind = ExtractionCatalogKind.entries.find { it.name == parts.getOrNull(1) } ?: return null
            if (parts.size == 2) WikiRoute.ExtractionCatalog(kind)
            else if (parts.size == 3 && kind == ExtractionCatalogKind.DROPS) {
                DropDifficulty.current.firstOrNull { it.key == parts[2] }?.let { WikiRoute.ExtractionCatalog(kind, it) }
            } else null
        }
        "balanceData" -> WikiRoute.BalanceData
        "balanceTrend" -> WikiRoute.BalanceTrend(decodeRoutePart(parts.getOrNull(1)))
        "voting" -> WikiRoute.Voting
        "bioCards" -> WikiRoute.BioCards
        "bioMobileCards" -> WikiRoute.BioMobileCards
        "story" -> WikiRoute.Story
        "gameHistory" -> WikiRoute.GameHistory
        "submissions" -> WikiRoute.Submissions
        "memes" -> WikiRoute.Memes
        "collaborations" -> WikiRoute.Collaborations
        "bgm" -> WikiRoute.Bgm
        "navigation" -> WikiRoute.Navigation
        "wallpapers" -> WikiRoute.Wallpapers
        "stickers" -> WikiRoute.Stickers
        "comics" -> WikiRoute.Comics
        "meowLanguage" -> WikiRoute.MeowLanguage
        "gameTips" -> WikiRoute.GameTips
        "pcGameSettings" -> WikiRoute.PcGameSettings
        "beginnerGuide" -> WikiRoute.BeginnerGuide
        "mechanics" -> MechanicsKind.entries.find { it.name == parts.getOrNull(1) }?.let { WikiRoute.Mechanics(it) }
        "baseplates" -> WikiRoute.Baseplates
        "personalCards" -> WikiRoute.PersonalCards
        "encasings" -> WikiRoute.Encasings
        "medals" -> WikiRoute.Medals
        "mobileMedals" -> WikiRoute.MobileMedals
        "sprays" -> WikiRoute.Sprays
        "chatBubbles" -> WikiRoute.ChatBubbles
        "mobileChatBubbles" -> WikiRoute.MobileChatBubbles
        "headgear" -> WikiRoute.Headgear
        "stringerActions" -> WikiRoute.StringerActions
        "stringerTalents" -> WikiRoute.StringerTalents
        "stringerPushCards" -> WikiRoute.StringerPushCards
        "avatarFrames" -> WikiRoute.AvatarFrames
        "roomAppearances" -> WikiRoute.RoomAppearances
        "loungeFigures" -> WikiRoute.LoungeFigures
        "vehicleSkins" -> WikiRoute.VehicleSkins
        "oath" -> WikiRoute.Oath
        "imprints" -> WikiRoute.Imprints
        "achievements" -> WikiRoute.Achievements
        "playerLevels" -> WikiRoute.PlayerLevels
        "interactionItems" -> WikiRoute.InteractionItems
        "gameplayHub" -> WikiRoute.GameplayHub
        "decorationHub" -> WikiRoute.DecorationHub
        "catalogHub" -> WikiRoute.CatalogHub
        "extensionHub" -> WikiRoute.ExtensionHub
        else -> null
    }
}

internal val wikiRouteStackSaver = listSaver<List<WikiRoute>, String>(
    save = { stack -> stack.map(WikiRoute::encode) },
    restore = { encodedStack ->
        encodedStack.mapNotNull(::decodeRoute).ifEmpty { listOf(WikiRoute.Home) }
    }
)
