package com.nekolaska.calabiyau.feature.weapon.detail

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.FlashOn
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.i18n.gameName
import com.nekolaska.calabiyau.core.ui.AppShapes
import com.nekolaska.calabiyau.core.ui.SectionTitle
import com.nekolaska.calabiyau.core.ui.tacticalTabular
import com.nekolaska.calabiyau.feature.weapon.detail.WeaponDetailApi.WeaponDetail

internal fun LazyListScope.weaponUpgradeItems(detail: WeaponDetail) {
    detail.augmentations.forEach { network ->
        item("mode:${network.mode}") {
            SectionTitle(Icons.Outlined.FlashOn, gameName(network.mode))
        }
        network.groups.forEachIndexed { index, group ->
            item("group:${network.mode}:$index") {
                Card(
                    shape = weaponCardShape(),
                    colors = weaponCardColors(),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(
                            gameName(group.title),
                            style = MaterialTheme.typography.titleMedium.tacticalTabular(),
                            fontWeight = FontWeight.Bold
                        )
                        group.options.forEach { option ->
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = weaponMediaShape(),
                                color = MaterialTheme.colorScheme.surfaceContainer
                            ) {
                                Column(
                                    Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            gameName(option.title),
                                            style = MaterialTheme.typography.titleSmall.tacticalTabular(),
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.align(Alignment.CenterVertically)
                                        )
                                        option.energyCost?.let { cost ->
                                            Surface(
                                                shape = AppShapes.capsule,
                                                color = MaterialTheme.colorScheme.primaryContainer,
                                                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                                modifier = Modifier.align(Alignment.CenterVertically)
                                            ) {
                                                Text(
                                                    stringResource(R.string.combat_energy, cost),
                                                    style = MaterialTheme.typography.labelMedium.tacticalTabular(),
                                                    fontWeight = FontWeight.SemiBold,
                                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                                                )
                                            }
                                        }
                                    }
                                    Text(
                                        option.changes,
                                        style = MaterialTheme.typography.bodyMedium.tacticalTabular(),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
