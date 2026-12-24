package com.nekolaska.calabiyau.feature.community

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.*
import androidx.compose.ui.tooling.preview.Preview
import com.nekolaska.calabiyau.core.ui.LocalSnackbarHostState
import com.nekolaska.calabiyau.feature.wiki.extraction.ExtractionPreviewTheme
import data.*

@Preview(widthDp = 393, heightDp = 820, locale = "zh-rCN")
@Preview(widthDp = 320, heightDp = 720, locale = "en", fontScale = 1.3f, uiMode = 32)
@Composable internal fun CommunityFeedPreview() = BoardFixture(false)

@Preview(widthDp = 393, heightDp = 820, locale = "zh-rCN")
@Composable internal fun CommunityThreadPreview() = BoardFixture(true)

@Preview(widthDp = 320, heightDp = 720, locale = "en", fontScale = 1.5f, uiMode = 32)
@Composable internal fun CommunityLongGuestPreview() = BoardFixture(true, guestName = "访客昵称".repeat(5))

@Preview(widthDp = 393, heightDp = 820, locale = "zh-rCN")
@Composable internal fun CommunityBoardsPreview() = BoardFixture(false, CommunityTab.BOARDS)

@Preview(widthDp = 393, heightDp = 820, locale = "zh-rCN")
@Composable internal fun CommunityMinePreview() = BoardFixture(false, CommunityTab.PROFILE)

@Preview(widthDp = 393, heightDp = 820, locale = "zh-rCN")
@Composable internal fun CommunityInboxPreview() = BoardFixture(false, CommunityTab.INBOX)

@Composable private fun BoardFixture(thread: Boolean, tab: CommunityTab = CommunityTab.FEED, guestName: String? = null) {
    val scope = rememberCoroutineScope()
    val state = remember {
        val prefs = object : BoardPreferences {
            override var nickname: String? = guestName
            override var postAsGuest = true
            override var guestId: String? = null
            override var draftsJson: String? = null
            override fun flushDrafts() = true
        }
        val now = System.currentTimeMillis() / 1000 - 480
        val post = ProfileComment(1,"anon",authorName = "海盐薄荷",content = "试着把两只炮台分开放，一只看入口，另一只留给回防。大家有常用的点位吗？",
            title = "米雪儿守点，炮台放在哪更好？", topic = "guides", createdAt = now, likeCount = 42, replyCount = 1)
        val reply = ProfileComment(2,"anon",authorName = "白昼流星",content = "我会留一个在转角，等对面交技能。",rootId = 1,
            replyToId = 1,replyToName = post.authorName,replyPreview = post.content,createdAt = now+60,likeCount = 3)
        val other = post.copy(id = 3, authorName = "柚子汽水",title = "今晚八点，爆破休闲局缺两位",topic = "team",
            content = "刚回坑，想一起练练配合。不开麦也可以。",createdAt = now-720,likeCount = 8,replyCount = 0)
        val signedIn = tab != CommunityTab.BOARDS
        val cookie = { if (signedIn) "fixture" else null }
        val mine = post.copy(authorBid = "海盐薄荷",authorWikiUserId = 101)
        MessageBoardState(scope, preferences = prefs, cookies = cookie,deleteRemote = { _,_ -> error("Preview") },
            fetchSession = { ApiResult.Success(UserSession("海盐薄荷",101)) },
            fetchProfile = { ApiResult.Success(CustomUserProfile("海盐薄荷",101,bio = "在研究米雪儿的新点位。")) },
            socialFactory = { CommunityState(scope,cookie,{},read = { _,ids -> ApiResult.Success(ids.map { CommentInteraction(it,false,false,if(it == 1L) 42 else 8) }) },
                preferences = { _,_,_,_ -> ApiResult.Success(setOf(CommunityRule("block",102))) },
                activity = { _,_,_ -> ApiResult.Success(ProfileCommentsResponse(comments = listOf(mine))) }) },
            source = CommunitySource(
            page = { _,root,_,_ -> ApiResult.Success(if (root == null) ProfileCommentsResponse(comments = listOf(post,other.copy(authorWikiUserId = 102,authorBid = "Bob")))
                else ProfileCommentsResponse(root = post, comments = listOf(reply))) },
            publish = { _,_,_,_ -> ApiResult.Error("Preview") })).also { if (thread) it.openThread(post) }
    }
    CompositionLocalProvider(LocalSnackbarHostState provides remember { SnackbarHostState() }) {
        val notifications = remember { BoardNotificationsState(scope, { null },
            fetch = { _,_ -> error("Preview") }, read = { _,_,_ -> error("Preview") }) }
        ExtractionPreviewTheme { MessageBoardContent(state, notifications,{},tab) }
    }
}
