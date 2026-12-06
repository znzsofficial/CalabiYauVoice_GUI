package com.nekolaska.calabiyau.feature.download

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import data.PortraitRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import portrait.CharacterPortraitCatalog
import portrait.PortraitCostume
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * 立绘浏览相关状态。
 * 管理角色立绘目录、服装选择等。
 */
class PortraitViewModel : ViewModel() {

    private var portraitLoadJob: Job? = null
    private var portraitLoadVersion = 0L
    private var isPageActive: () -> Boolean = { true }
    private var resumePortraitLoad = false

    private val _selectedPortraitCharacter = MutableStateFlow<String?>(null)
    val selectedPortraitCharacter: StateFlow<String?> = _selectedPortraitCharacter.asStateFlow()

    private val _portraitCatalog = MutableStateFlow<CharacterPortraitCatalog?>(null)
    val portraitCatalog: StateFlow<CharacterPortraitCatalog?> = _portraitCatalog.asStateFlow()

    private val _isLoadingPortrait = MutableStateFlow(false)
    val isLoadingPortrait: StateFlow<Boolean> = _isLoadingPortrait.asStateFlow()

    private val _selectedPortraitCostume = MutableStateFlow<PortraitCostume?>(null)
    val selectedPortraitCostume: StateFlow<PortraitCostume?> = _selectedPortraitCostume.asStateFlow()

    fun onSelectPortraitCharacter(characterName: String) {
        if (!isPageActive()) return
        resumePortraitLoad = false
        portraitLoadJob?.cancel()
        val loadVersion = ++portraitLoadVersion
        _selectedPortraitCharacter.value = characterName
        _portraitCatalog.value = null
        _selectedPortraitCostume.value = null
        _isLoadingPortrait.value = true
        portraitLoadJob = viewModelScope.launch {
            try {
                val catalog = PortraitRepository.loadCharacterPortraitCatalog(characterName)
                currentCoroutineContext().ensureActive()
                if (!ownsLoad(loadVersion)) return@launch
                _portraitCatalog.value = catalog
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                currentCoroutineContext().ensureActive()
                if (ownsLoad(loadVersion)) {
                    _portraitCatalog.value = CharacterPortraitCatalog(characterName, emptyList())
                }
            } finally {
                if (ownsLoad(loadVersion)) {
                    _isLoadingPortrait.value = false
                    portraitLoadJob = null
                }
            }
        }
    }

    private fun ownsLoad(loadVersion: Long) = loadVersion == portraitLoadVersion && isPageActive()

    internal fun onDownloaderShown(isActive: () -> Boolean) {
        isPageActive = isActive
        if (resumePortraitLoad && isActive()) _selectedPortraitCharacter.value?.let(::onSelectPortraitCharacter)
    }

    internal fun onDownloaderHidden() {
        isPageActive = { false }
        resumePortraitLoad = resumePortraitLoad || _isLoadingPortrait.value
        cancelPortraitLoad()
    }

    private fun cancelPortraitLoad() {
        portraitLoadVersion++
        portraitLoadJob?.cancel()
        portraitLoadJob = null
        _isLoadingPortrait.value = false
    }

    fun clearSelectedPortraitCharacter() {
        resumePortraitLoad = false
        cancelPortraitLoad()
        _selectedPortraitCharacter.value = null
        _portraitCatalog.value = null
        _selectedPortraitCostume.value = null
    }

    fun selectPortraitCostume(costume: PortraitCostume) {
        if (isPageActive()) _selectedPortraitCostume.value = costume
    }
}
