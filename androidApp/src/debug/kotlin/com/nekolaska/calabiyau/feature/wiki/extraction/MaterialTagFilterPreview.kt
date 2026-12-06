package com.nekolaska.calabiyau.feature.wiki.extraction

import android.content.res.Configuration
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import com.nekolaska.calabiyau.feature.wiki.extraction.model.knownMaterialTags

@Preview(name = "材料标签 · 320dp 大字号", widthDp = 320, heightDp = 360, fontScale = 1.5f, locale = "zh-rCN")
@Preview(name = "材料标签 · 深色", widthDp = 480, heightDp = 360, uiMode = Configuration.UI_MODE_NIGHT_YES, locale = "zh-rCN")
@Composable
internal fun MaterialTagFilterPreview() {
    var tag by remember { mutableStateOf<String?>("能量") }
    ExtractionPreviewTheme {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surfaceContainerLow) {
            ExtractionFilterPanel(onReset = if (tag == null) null else ({ tag = null }), onDismiss = {}) {
                item("tags") { MaterialTagFilter(knownMaterialTags, tag) { tag = it } }
            }
        }
    }
}
