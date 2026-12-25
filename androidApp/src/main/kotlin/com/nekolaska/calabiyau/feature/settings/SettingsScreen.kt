package com.nekolaska.calabiyau.feature.settings

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.rememberTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.nekolaska.calabiyau.core.ui.SeekablePredictiveBackHandler
import com.nekolaska.calabiyau.core.ui.rememberPredictiveBackTransition

private val settingsNavigationSaver = listSaver<SettingsNavigation, String>(
    save = { it.save() }, restore = { SettingsNavigation.restore(it) }
)

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun SettingsScreen(isActive: () -> Boolean = { true }, onBack: () -> Unit) {
    var stack by rememberSaveable(stateSaver = settingsNavigationSaver) { mutableStateOf(SettingsNavigation()) }
    val pages = rememberSaveableStateHolder()
    var editorVisit by rememberSaveable { mutableIntStateOf(0) }
    val current = stack.current
    val previous = stack.previous
    val transitionState = rememberPredictiveBackTransition(current)

    fun back(from: SettingsPage) {
        if (!isActive() || stack.current != from) return
        if (from == SettingsPage.HOME) onBack() else stack = stack.pop(from)
    }

    // The editor alone owns cancellation/discard (including the system back gesture).
    SeekablePredictiveBackHandler(
        enabled = isActive() && previous != null && current != SettingsPage.QUICK_ENTRIES,
        currentState = current,
        targetState = previous ?: current,
        transitionState = transitionState,
        resolveTarget = { stack.previous.takeIf { stack.current == current } },
        onCommit = { back(current) }
    )
    BackHandler(enabled = isActive() && current == SettingsPage.HOME) { back(SettingsPage.HOME) }

    val motion = MaterialTheme.motionScheme
    val transition = rememberTransition(transitionState.state, label = "SettingsNavigation")
    transition.AnimatedContent(
        modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
        transitionSpec = {
            val isPop = targetState == initialState.parent
            if (isPop) {
                // Seekable predictive back scrubs pop transitions; keep slide & fade monotonically aligned.
                (slideInHorizontally(motion.defaultEffectsSpec()) { -it / 8 } +
                        fadeIn(motion.defaultEffectsSpec()))
                    .togetherWith(
                        slideOutHorizontally(motion.defaultEffectsSpec()) { it / 8 } +
                                fadeOut(motion.defaultEffectsSpec())
                    )
            } else {
                (slideInHorizontally(motion.defaultSpatialSpec()) { it / 8 } +
                        fadeIn(motion.fastEffectsSpec()))
                    .togetherWith(
                        slideOutHorizontally(motion.fastSpatialSpec()) { -it / 8 } +
                                fadeOut(motion.fastEffectsSpec())
                    )
            }
        }
    ) { page ->
        val open: (SettingsPage) -> Unit = open@{ next ->
            if (!isActive()) return@open
            val updated = stack.open(page, next)
            if (updated !== stack && next == SettingsPage.QUICK_ENTRIES) editorVisit++
            stack = updated
        }
        val pop = { back(page) }
        pages.SaveableStateProvider(page.name) {
            DisposableEffect(page) {
                // Preserve ancestors during drill-down or a cancelled back preview, not popped drafts.
                onDispose { if (page !in stack) pages.removeState(page.name) }
            }
            val visit = editorVisit
            SettingsDestination(
                page = page,
                editorVisit = visit,
                isCurrent = { page == stack.current && visit == editorVisit && isActive() },
                open = open,
                back = pop
            )
        }
    }
}
