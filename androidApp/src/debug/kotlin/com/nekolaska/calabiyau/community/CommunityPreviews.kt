@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.nekolaska.calabiyau.community

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.materialkolor.Contrast
import com.materialkolor.DynamicMaterialExpressiveTheme
import com.materialkolor.PaletteStyle
import com.materialkolor.dynamiccolor.ColorSpec
import com.nekolaska.calabiyau.R
import com.nekolaska.calabiyau.core.ui.AppShapes

// In-memory fixtures only. Artwork: Wiki wallpapers 甜梦游乐园、名侦探的试炼、同沐春风共此时、苹安平安同话童话.
private val covers = listOf(R.drawable.community_cover_0, R.drawable.community_cover_1,
    R.drawable.community_cover_2, R.drawable.community_cover_3)
private val faces = listOf(R.drawable.community_face_0, R.drawable.community_face_1, R.drawable.community_face_2,
    R.drawable.community_face_3, R.drawable.community_face_4, R.drawable.community_face_5)
private val names = listOf("柚子汽水", "海盐薄荷", "小熊放映室", "白昼流星", "月下巡游", "风过渡口")
private data class Post(val id: Int, val author: Int, val board: Int, val title: String, val body: String,
    val time: String, val likes: Int = 0, val cover: Int? = null)
private data class Reply(val author: Int, val text: String, val quote: String? = null)
private val samples = listOf(
    Post(1, 0, 0, "甜梦游乐园，藏了多少小细节？", "放大才发现，摩天轮旁边还飘着一串气球。你们最喜欢哪张壁纸？", "8 分钟前", 86, 0),
    Post(2, 1, 1, "米雪儿守点，炮台放在哪更好？", "最近试着把两只炮台分开放，一只看入口，另一只留给回防。大家有常用的点位吗？", "26 分钟前", 42),
    Post(3, 3, 2, "今晚八点，爆破休闲局缺两位", "刚回坑，想一起练练配合。不开麦也可以。", "1 小时前", 9, 2),
    Post(4, 2, 3, "希望收藏的语音可以分组", "想把角色语音和活动台词分开整理，这样找起来更方便。", "2 小时前", 16),
    Post(5, 4, 0, "这张光影好适合做桌面", "名侦探的试炼，暖光下的细节太好看了。", "昨天", 124, 1))

@Preview(widthDp = 393, heightDp = 852, locale = "zh-rCN")
@Preview(widthDp = 900, heightDp = 700, locale = "zh-rCN")
@Composable internal fun PlazaPreview() = Community()
@Preview(widthDp = 393, heightDp = 852, locale = "zh-rCN")
@Composable internal fun BoardsPreview() = Community(tab = 1)
@Preview(widthDp = 393, heightDp = 852, locale = "zh-rCN")
@Composable internal fun InboxPreview() = Community(tab = 2)
@Preview(widthDp = 393, heightDp = 852, locale = "zh-rCN")
@Composable internal fun ProfilePreview() = Community(tab = 3)
@Preview(widthDp = 393, heightDp = 852, locale = "zh-rCN")
@Composable internal fun ThreadPreview() = Community(open = true)
@Preview(widthDp = 393, heightDp = 852, locale = "zh-rCN")
@Composable internal fun EditorPreview() = Community(edit = true)

private val colors @Composable get() = MaterialTheme.colorScheme
private val type @Composable get() = MaterialTheme.typography
private val english @Composable get() = LocalConfiguration.current.locales[0].language == "en"
@Composable private fun label(zh: String, en: String) = if (english) en else zh
@Composable private fun boards() = if (english) listOf("Chat", "Guides", "Team up", "Feedback")
    else listOf("综合交流", "攻略研究", "组队招募", "反馈建议")

@Composable private fun Header(title: String, back: (() -> Unit)?, actions: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = if (back == null) 20.dp else 4.dp, end = 8.dp).heightIn(min = 60.dp),
        verticalAlignment = Alignment.CenterVertically) {
        if (back != null) IconButton(back) { Icon(Icons.AutoMirrored.Outlined.ArrowBack,label("返回","Back")) }
        Text(title,Modifier.weight(1f),style = if (back == null) type.headlineMedium else type.titleLarge,fontWeight = FontWeight.Bold)
        actions()
    }
}

@Composable private fun Choices(options: List<String>, selected: Int, choose: (Int) -> Unit) {
    FlowRow(Modifier.padding(top = 10.dp),horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        options.forEachIndexed { i, option ->
            TextButton({ choose(i) },shape = AppShapes.capsule, colors = ButtonDefaults.textButtonColors(
                containerColor = if (i == selected) colors.primaryContainer else Color.Transparent,
                contentColor = if (i == selected) colors.onPrimaryContainer else colors.onSurfaceVariant)) { Text(option) }
        }
    }
}

@Composable private fun Face(id: Int, modifier: Modifier) {
    Image(painterResource(faces[id]),null,modifier.clip(AppShapes.capsule).background(colors.tertiaryContainer),contentScale = ContentScale.Crop)
}

@Composable private fun Author(id: Int, hint: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth(),verticalAlignment = Alignment.CenterVertically,horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.weight(1f).clickable(onClick = onClick),verticalAlignment = Alignment.CenterVertically,horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Face(id,Modifier.size(36.dp))
            Text(names[id],style = type.titleSmall,fontWeight = FontWeight.SemiBold)
        }
        Text(hint,style = type.bodySmall,color = colors.onSurfaceVariant)
    }
}

@Composable private fun PostCard(post: Post, detail: Boolean, liked: Boolean, saved: Boolean, count: Int,
    compact: Boolean, active: Boolean, open: () -> Unit, profile: () -> Unit, like: () -> Unit, save: () -> Unit) {
    Surface(shape = AppShapes.card, color = if (active) colors.secondaryContainer else colors.surface) {
        Column(Modifier.fillMaxWidth().then(if (detail) Modifier else Modifier.clickable(onClick = open))
            .padding(start = 16.dp,end = 16.dp,top = 15.dp,bottom = 4.dp)) {
            Author(post.author,post.time,profile)
            Text(post.title,Modifier.padding(top = 12.dp),style = type.titleMedium,fontWeight = FontWeight.Bold)
            Text(post.body,Modifier.padding(top = 5.dp),style = type.bodyMedium,color = colors.onSurfaceVariant,
                maxLines = if (detail) Int.MAX_VALUE else 3, overflow = TextOverflow.Ellipsis)
            if (!compact) post.cover?.let {
                Image(painterResource(covers[it]),post.title,Modifier.padding(top = 12.dp).fillMaxWidth()
                    .aspectRatio(if (detail) 16f/9 else 2.04f).clip(AppShapes.compactCard),contentScale = ContentScale.Crop)
            }
            FlowRow(Modifier.fillMaxWidth(),verticalArrangement = Arrangement.Center) {
                Text(boards()[post.board],Modifier.weight(1f).align(Alignment.CenterVertically),style = type.labelMedium,color = colors.primary)
                TextButton(like,shape = AppShapes.capsule,contentPadding = PaddingValues(8.dp)) {
                    Icon(if (liked) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,label("点赞","Like"),Modifier.size(18.dp),
                        tint = if (liked) colors.error else colors.onSurfaceVariant)
                    Text(" ${post.likes + if (liked) 1 else 0}",color = colors.onSurfaceVariant)
                }
                TextButton(open,shape = AppShapes.capsule,contentPadding = PaddingValues(8.dp)) {
                    Icon(Icons.Outlined.ChatBubbleOutline,label("回复","Replies"),Modifier.size(18.dp),tint = colors.onSurfaceVariant)
                    Text(" $count",color = colors.onSurfaceVariant)
                }
                IconButton(save) { Icon(if (saved) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder,
                    label("收藏","Save"),Modifier.size(20.dp),tint = if (saved) colors.primary else colors.onSurfaceVariant) }
            }
        }
    }
}

@Composable private fun BoardGrid(choose: (Int) -> Unit) {
    val titles = boards()
    val subtitles = if (english) listOf("Art & stories","Maps & tactics","Find a squad","App suggestions")
        else listOf("日常与同人分享","地图与实战技巧","开黑找队友","应用体验与建议")
    BoxWithConstraints {
        val columns = if (maxWidth / LocalDensity.current.fontScale >= 320.dp) 2 else 1
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            titles.indices.chunked(columns).forEach { ids ->
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    ids.forEach { i ->
                        Surface({ choose(i) },Modifier.weight(1f),shape = AppShapes.card) {
                            Column {
                                Image(painterResource(covers[i]),null,Modifier.fillMaxWidth().aspectRatio(1.4f),contentScale = ContentScale.Crop)
                                Column(Modifier.padding(14.dp),verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text(titles[i],style = type.titleMedium,fontWeight = FontWeight.Bold)
                                    Text(subtitles[i],style = type.bodySmall,color = colors.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable private fun Profile(id: Int) {
    Surface(shape = AppShapes.card) {
        Column {
            Image(painterResource(covers[2]),null,Modifier.fillMaxWidth().aspectRatio(2.4f),contentScale = ContentScale.Crop)
            Row(Modifier.padding(horizontal = 16.dp).offset(y = (-14).dp),verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Face(id,Modifier.size(72.dp).background(colors.surface,AppShapes.capsule).padding(4.dp))
                Text(names[id],Modifier.padding(bottom = 7.dp),style = type.titleLarge,fontWeight = FontWeight.Bold)
            }
            Text(listOf("收集每一张喜欢的壁纸。","在研究米雪儿的新点位。","收藏台词，也收藏每一次奇妙的相遇。","晚上八点，爆破见。","捕捉光影的瞬间。","随风而行。")[id],
                Modifier.padding(start = 20.dp,end = 20.dp,bottom = 20.dp),style = type.bodyMedium,color = colors.onSurfaceVariant)
        }
    }
}

@Composable private fun Inbox(unread: List<Int>, open: (Int) -> Unit) {
    var filter by remember { mutableIntStateOf(0) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Choices(listOf(label("全部","All"),label("回复","Replies"),label("收到的赞","Likes")),filter) { filter = it }
        val messages = listOf("我也想把活动台词单独放一组。",samples[3].title,"那张我也存了！",samples[3].title)
        messages.forEachIndexed { i, text ->
            val reply = i % 2 == 0
            if (filter == 0 || (filter == 1) == reply) Surface({ open(i) },shape = AppShapes.card) {
                Column(Modifier.padding(16.dp),verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically,horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        val user = listOf(3,1,0,5)[i]
                        Face(user,Modifier.size(40.dp))
                        Column(Modifier.weight(1f)) {
                            Text(names[user],style = type.titleSmall,fontWeight = FontWeight.Bold)
                            Text(if (reply) label("回复了你","Replied to you") else label("赞了你的帖子","Liked your post"),
                                style = type.bodySmall,color = colors.onSurfaceVariant)
                        }
                        Text(samples[i].time,style = type.labelSmall,color = colors.onSurfaceVariant)
                        if (i in unread) Badge()
                    }
                    Text(text,style = type.bodyMedium)
                }
            }
        }
    }
}

@Composable private fun Editor(category: Int, title: String, body: String, select: (Int) -> Unit,
    titleChanged: (String) -> Unit, bodyChanged: (String) -> Unit, close: () -> Unit, publish: () -> Unit) {
    Column(Modifier.verticalScroll(rememberScrollState())) {
        Header(label("发布帖子","New post"),close) {
            Button(publish,enabled = title.isNotBlank() && body.isNotBlank(),shape = AppShapes.capsule) { Text(label("发布","Post")) }
        }
        Column(Modifier.padding(16.dp)) {
            Text(label("发布到","Board"),style = type.titleMedium,fontWeight = FontWeight.Bold)
            Choices(boards(),category,select)
            Spacer(Modifier.height(16.dp))
            Surface(shape = AppShapes.card) {
                Column(Modifier.padding(vertical = 18.dp)) {
                    Row(Modifier.padding(horizontal = 16.dp),verticalAlignment = Alignment.CenterVertically,horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Face(2,Modifier.size(32.dp)); Text(names[2],style = type.titleSmall)
                    }
                    val field = TextFieldDefaults.colors(focusedContainerColor = Color.Transparent, unfocusedContainerColor = Color.Transparent,
                        focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent)
                    TextField(title,titleChanged,Modifier.fillMaxWidth(),colors = field, textStyle = type.titleLarge.copy(fontWeight = FontWeight.Bold),
                        placeholder = { Text(label("标题","Title")) })
                    HorizontalDivider(Modifier.padding(horizontal = 16.dp),color = colors.surfaceContainerHigh)
                    TextField(body,{ if (it.length <= 200) bodyChanged(it) },Modifier.fillMaxWidth(),colors = field,
                        minLines = 8,placeholder = { Text(label("正文","Post")) })
                    Text("${body.length} / 200",Modifier.align(Alignment.End).padding(end = 16.dp),style = type.labelMedium,color = colors.onSurfaceVariant)
                }
            }
        }
    }
}

@Composable private fun Community(tab: Int = 0, open: Boolean = false, edit: Boolean = false) {
    DynamicMaterialExpressiveTheme(seedColor = Color(0xFF4377D6), motionScheme = MotionScheme.expressive(),
        isDark = isSystemInDarkTheme(), style = PaletteStyle.TonalSpot, contrastLevel = Contrast.Default.value,
        specVersion = ColorSpec.SpecVersion.SPEC_2025, animate = false) {
        Surface(Modifier.fillMaxSize(), color = colors.surfaceContainerLow) {
            BoxWithConstraints {
                val split = maxWidth / LocalDensity.current.fontScale >= 760.dp
                var page by remember { mutableIntStateOf(tab) }
                var board by remember { mutableStateOf<Int?>(null) }
                var author by remember { mutableStateOf<Int?>(null) }
                var selected by remember { mutableStateOf(if (open || split) samples.first() else null) }
                var editing by remember { mutableStateOf(edit) }
                var search by remember { mutableStateOf<String?>(null) }
                var sort by remember { mutableIntStateOf(0) }
                var draft by remember { mutableStateOf(if (edit) "今晚一起打几局爆破？" else "") }
                var text by remember { mutableStateOf(if (edit) "八点上线，想找两位一起练配合的队友。" else "") }
                var category by remember { mutableIntStateOf(if (edit) 2 else 0) }
                val posts = remember { samples.toMutableStateList() }
                val liked = remember { mutableStateListOf(2) }
                val saved = remember { mutableStateListOf(1) }
                val unread = remember { mutableStateListOf(0, 1) }
                val replies = remember { mutableStateMapOf(1 to listOf(Reply(1,"右边那辆小车也很可爱！"),
                    Reply(2,"我选同沐春风共此时，特别喜欢那张的灯光。"), Reply(0,"那张我也存了！", "我选同沐春风共此时，特别喜欢那张的灯光。")),
                    2 to listOf(Reply(3,"我会留一个在转角，等对方交技能。")), 3 to listOf(Reply(0,"我八点半到，可以吗？")),
                    4 to listOf(Reply(3,"我也想把活动台词单独放一组。"))) }
                val drafts = remember { mutableStateMapOf<Int,String>() }
                val list = rememberLazyListState()
                val viewing = author ?: 2.takeIf { page == 3 }
                fun showUser(id: Int) { author = id; selected = null; sort = 0; board = null; search = null }
                fun showBoard(id: Int) { board = id; selected = null; sort = 0 }
                @Composable fun Card(post: Post, detail: Boolean = false) {
                    PostCard(post, detail, post.id in liked, post.id in saved, replies[post.id]?.size ?: 0,
                        split && !detail, split && !detail && selected == post,
                        { selected = post }, { showUser(post.author) },
                        { if (!liked.remove(post.id)) liked.add(post.id) },
                        { if (!saved.remove(post.id)) saved.add(post.id) })
                }
                if (editing) {
                    Editor(category, draft, text, { category = it }, { draft = it }, { text = it }, { editing = false }) {
                        val post = Post(posts.size + 1, 2, category, draft.trim(), text.trim(), "刚刚")
                        posts.add(0, post); draft = ""; text = ""; editing = false
                        page = 0; board = null; sort = 0; selected = post
                    }
                } else Row {
                    if (selected == null || split) Box(Modifier.weight(1f)) {
                        Column {
                            val tabs = if (english) listOf("Feed","Boards","Inbox","Me") else listOf("广场","板块","消息","我的")
                            val home = board == null && author == null && search == null
                            Header(when {
                                search != null -> label("搜索社区", "Search")
                                board != null -> boards()[board!!]
                                author != null -> label("个人主页", "Profile")
                                else -> label("社区", "Community")
                            }, if (home) null else ({ board = null; author = null; search = null; sort = 0 })) {
                                if (home) IconButton({ search = ""; selected = null }) { Icon(Icons.Outlined.Search, label("搜索", "Search")) }
                                if (page == 2 && home) IconButton({ unread.clear() }) { Icon(Icons.Outlined.DoneAll,label("全部已读","Mark all read")) }
                            }
                            if (home) Row(Modifier.fillMaxWidth()) {
                                tabs.forEachIndexed { i, name ->
                                    Column(Modifier.weight(1f).clip(AppShapes.capsule).clickable { page = i; sort = 0; selected = null }.heightIn(min = 48.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                                        Box {
                                            Text(name, style = type.titleMedium, fontWeight = if (page == i) FontWeight.Bold else FontWeight.Normal,
                                                color = if (page == i) colors.primary else colors.onSurfaceVariant)
                                            if (i == 2 && unread.isNotEmpty()) Badge(Modifier.align(Alignment.TopEnd).offset(9.dp,(-2).dp))
                                        }
                                        Spacer(Modifier.height(5.dp))
                                        Box(Modifier.size(24.dp,3.dp).background(if (page == i) colors.primary else Color.Transparent, AppShapes.capsule))
                                    }
                                }
                            }
                            if (search != null) OutlinedTextField(search!!, { search = it }, Modifier.fillMaxWidth().padding(16.dp),
                                placeholder = { Text(label("帖子标题或正文", "Title or text")) }, singleLine = true, shape = AppShapes.compactCard)
                            val profile = viewing != null && search == null
                            val feed = page == 0 && home
                            val visible = posts.filter { p -> when {
                                search != null -> (p.title+p.body).contains(search!!.trim(), true)
                                board != null -> p.board == board
                                profile -> if (viewing == 2 && sort == 1) p.id in saved else p.author == viewing
                                else -> true
                            } }.let { if (feed && sort == 1) it.sortedByDescending { p -> p.likes } else it }
                            key(page, board, author, search != null) {
                                LazyColumn(state = if (feed) list else rememberLazyListState(), contentPadding = PaddingValues(14.dp,8.dp,14.dp,96.dp),
                                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    when {
                                        page == 1 && home -> {
                                            item { BoardGrid(::showBoard) }
                                            item { Text(label("最近讨论","Recent discussions"),Modifier.padding(top = 8.dp),style = type.titleMedium,fontWeight = FontWeight.Bold) }
                                            items(posts.take(3), key = { it.id }) { post ->
                                                Surface({ selected = post },shape = AppShapes.compactCard) {
                                                    Row(Modifier.fillMaxWidth().padding(14.dp),verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                                        Face(post.author,Modifier.size(34.dp))
                                                        Column(Modifier.weight(1f)) {
                                                            Text(post.title,style = type.titleSmall,maxLines = 1,overflow = TextOverflow.Ellipsis)
                                                            Text(boards()[post.board],style = type.labelMedium,color = colors.primary)
                                                        }
                                                        Icon(Icons.Outlined.ChevronRight,null,Modifier.size(18.dp))
                                                    }
                                                }
                                            }
                                        }
                                        page == 2 && home -> item { Inbox(unread) { i -> unread.remove(i); selected = samples[if (i == 2) 0 else 3] } }
                                        else -> {
                                            if (feed) item {
                                                Surface(onClick = { selected = samples[3] }, shape = AppShapes.compactCard, color = colors.secondaryContainer) {
                                                    Row(Modifier.fillMaxWidth().padding(14.dp,12.dp), verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                                        Icon(Icons.Outlined.PushPin,null,Modifier.size(18.dp))
                                                        Text(label("置顶", "Pinned"),style = type.labelLarge,fontWeight = FontWeight.Bold)
                                                        Text(samples[3].title,Modifier.weight(1f),style = type.bodyMedium,maxLines = 1,overflow = TextOverflow.Ellipsis)
                                                        Icon(Icons.Outlined.ChevronRight,null,Modifier.size(18.dp))
                                                    }
                                                }
                                                Choices(listOf(label("最新发布","Latest"),label("热门讨论","Popular")),sort) { sort = it }
                                            }
                                            if (profile) item {
                                                Profile(viewing)
                                                Choices(if (viewing == 2) listOf(label("我的帖子","Posts"),label("收藏","Saved")) else listOf(label("公开帖子","Posts")),sort) { sort = it }
                                            }
                                            if (visible.isEmpty()) item { Text(label("暂无帖子","No posts"), Modifier.padding(16.dp)) }
                                            items(visible, key = { it.id }) { Card(it) }
                                        }
                                    }
                                }
                            }
                        }
                        if (search == null && author == null && (page == 0 || board != null)) FloatingActionButton(
                            onClick = { if (draft.isEmpty() && text.isEmpty()) category = board ?: 0; editing = true },
                            modifier = Modifier.align(Alignment.BottomEnd).padding(18.dp), shape = AppShapes.compactCard,
                            containerColor = colors.primary) { Icon(Icons.Outlined.Edit, label("发帖","New post")) }
                    }
                    val post = selected
                    if (post != null) key(post.id) {
                        Column(Modifier.weight(1.16f).background(colors.surfaceContainerLow)) {
                            Header(boards()[post.board], { selected = null }) {}
                            val comments = replies[post.id].orEmpty()
                            var quote by remember { mutableStateOf<String?>(null) }
                            LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(14.dp,6.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                item { Card(post, true) }
                                item { Text(label("全部回复","Replies")+"  ${comments.size}", style = type.titleMedium, fontWeight = FontWeight.Bold) }
                                items(comments) { reply ->
                                    Surface(shape = AppShapes.compactCard, onClick = { quote = reply.text }) {
                                        Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Author(reply.author, label("回复","Reply")) { showUser(reply.author) }
                                            reply.quote?.let { Text(it, Modifier.background(colors.surfaceContainer,AppShapes.chip).padding(10.dp),style = type.bodySmall) }
                                            Text(reply.text,style = type.bodyMedium)
                                        }
                                    }
                                }
                            }
                            val value = drafts[post.id].orEmpty()
                            quote?.let { Text("“$it”  ×",Modifier.clickable { quote = null }.padding(horizontal = 18.dp),maxLines = 1,overflow = TextOverflow.Ellipsis) }
                            OutlinedTextField(value, { drafts[post.id] = it }, Modifier.fillMaxWidth().padding(12.dp), shape = AppShapes.card,
                                placeholder = { Text(label("写回复…","Reply…")) }, maxLines = 3, trailingIcon = {
                                    IconButton({ replies[post.id] = listOf(Reply(2,value.trim(),quote)) + comments; drafts.remove(post.id); quote = null },enabled = value.isNotBlank()) {
                                        Icon(Icons.AutoMirrored.Outlined.Send,label("发送","Send"))
                                    }
                                })
                        }
                    }
                }
            }
        }
    }
}
