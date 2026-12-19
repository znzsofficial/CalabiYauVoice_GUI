package com.nekolaska.calabiyau.feature.wiki.achievement.api

import com.nekolaska.calabiyau.feature.wiki.WikiArticleApi
import com.nekolaska.calabiyau.feature.wiki.achievement.model.AchievementPage
import com.nekolaska.calabiyau.feature.wiki.achievement.source.AchievementRemoteSource

internal object AchievementApi : WikiArticleApi<AchievementPage>("AchievementApi", AchievementRemoteSource.article)
