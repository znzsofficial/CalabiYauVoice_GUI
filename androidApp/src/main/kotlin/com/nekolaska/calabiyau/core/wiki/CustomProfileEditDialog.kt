package com.nekolaska.calabiyau.core.wiki

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.nekolaska.calabiyau.core.ui.AppShapes
import com.nekolaska.calabiyau.core.ui.ErrorStateActions
import data.ApiResult
import data.CustomUserApi
import data.CustomUserProfile
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

private enum class ProfileEditFailure(val title: String, val reopenEditor: Boolean = false) {
    ACCOUNT_CHANGED("登录账号已变化，请重新打开资料编辑", reopenEditor = true),
    SIGN_IN("请重新登录 Wiki", reopenEditor = true),
    VERIFY_ACCOUNT("暂时无法确认登录身份"),
    READ_IMAGE("无法读取所选图片"),
    CROP_IMAGE("头像裁切失败，可重新选择图片"),
    ENCODE_IMAGE("头像处理失败，可重新选择图片"),
    IMAGE_TOO_LARGE("图片太大，请更换头像"),
    UPLOAD_AVATAR("未能确认头像已上传"),
    SAVE_PROFILE("未能确认资料已保存")
}

private data class ProfileEditIssue(val failure: ProfileEditFailure, val details: String = "")
private data class UploadedProfileAvatar(val crop: Bitmap, val url: String)

/**
 * 自定义资料编辑对话框（Android）。
 * 支持：选择本地图片上传头像 + 编辑昵称 / 徽章 / 签名。
 */
@Composable
internal fun CustomProfileEditDialog(
    currentProfile: CustomUserProfile?,
    bid: String,
    wikiUserId: Long,
    editorSession: CookieSessionGuard.Ticket,
    isOpen: () -> Boolean,
    onDismiss: () -> Unit,
    onSaved: (CustomUserProfile) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var customName by remember(currentProfile) { mutableStateOf(currentProfile?.customName.orEmpty()) }
    var badge by remember(currentProfile) { mutableStateOf(currentProfile?.badge.orEmpty()) }
    var bio by remember(currentProfile) { mutableStateOf(currentProfile?.bio.orEmpty()) }

    // 选图后进入裁切：cropSource 为待裁切原图，croppedAvatar 为确认后的方形结果
    var cropSource by remember { mutableStateOf<Bitmap?>(null) }
    var croppedAvatar by remember { mutableStateOf<Bitmap?>(null) }
    var uploadedAvatar by remember { mutableStateOf<UploadedProfileAvatar?>(null) }
    var isBusy by remember { mutableStateOf(false) }
    var issue by remember { mutableStateOf<ProfileEditIssue?>(null) }
    var imageJob by remember { mutableStateOf<Job?>(null) }
    var readingImage by remember { mutableStateOf(false) }

    fun canContinue(): Boolean {
        if (!isOpen() || issue?.failure?.reopenEditor == true) return false
        if (WikiAuthHelper.isCurrentRequest(editorSession)) return true
        uploadedAvatar = null
        issue = ProfileEditIssue(ProfileEditFailure.ACCOUNT_CHANGED)
        return false
    }

    fun reportIssue(error: ApiResult.Error, fallback: ProfileEditFailure) {
        val failure = when {
            error.apiCode == "IDENTITY_CHANGED" -> ProfileEditFailure.ACCOUNT_CHANGED
            error.httpStatus == 401 -> ProfileEditFailure.SIGN_IN
            else -> fallback
        }
        if (failure.reopenEditor) uploadedAvatar = null
        issue = ProfileEditIssue(failure, error.message)
    }

    val avatarPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null && !isBusy && canContinue()) {
            imageJob?.cancel()
            readingImage = true
            imageJob = scope.launch {
                val decoded = withContext(Dispatchers.IO) { decodeSampledAvatar(context, uri) }
                readingImage = false
                if (canContinue()) {
                    if (decoded == null) issue = ProfileEditIssue(ProfileEditFailure.READ_IMAGE) else {
                        issue = null
                        cropSource = decoded
                    }
                }
            }
        }
    }

    fun submit() {
        if (isBusy || readingImage || cropSource != null || !canContinue()) return
        val cookies = editorSession.cookies
        val finalName = customName.trim().ifBlank { null }
        val finalBio = bio.trim().ifBlank { null }
        val finalBadge = badge.trim().ifBlank { null }
        val cropped = croppedAvatar
        isBusy = true
        issue = null
        scope.launch {
            try {
                // The editor label is not authority. Verify its immutable owner before writing.
                if (!canContinue()) return@launch
                val session = CustomUserApi.fetchSession(cookies, forceRefresh = true)
                if (!canContinue()) return@launch
                when (session) {
                    is ApiResult.Success -> if (session.value.wikiUserId != wikiUserId) {
                        uploadedAvatar = null
                        issue = ProfileEditIssue(ProfileEditFailure.ACCOUNT_CHANGED)
                        return@launch
                    }
                    is ApiResult.Error -> {
                        reportIssue(session, ProfileEditFailure.VERIFY_ACCOUNT)
                        return@launch
                    }
                }
                val savedUpload = uploadedAvatar?.takeIf { it.crop === cropped }
                var avatarUrl = savedUpload?.url ?: currentProfile?.avatarUrl
                if (cropped != null && savedUpload == null) {
                    val encoded = withContext(Dispatchers.Default) {
                        try { encodeSquareAvatar(cropped) }
                        catch (e: CancellationException) { throw e }
                        catch (_: Exception) { null }
                    }
                    if (!canContinue()) return@launch
                    if (encoded == null) {
                        issue = ProfileEditIssue(ProfileEditFailure.ENCODE_IMAGE)
                        return@launch
                    }
                    if (encoded.size > 2 * 1024 * 1024) {
                        issue = ProfileEditIssue(ProfileEditFailure.IMAGE_TOO_LARGE)
                        return@launch
                    }
                    val upload = CustomUserApi.uploadAvatar(encoded, "image/webp", cookies)
                    if (!canContinue()) return@launch
                    when (upload) {
                        is ApiResult.Success -> {
                            avatarUrl = upload.value
                            uploadedAvatar = UploadedProfileAvatar(cropped, upload.value)
                        }
                        is ApiResult.Error -> {
                            reportIssue(upload, ProfileEditFailure.UPLOAD_AVATAR)
                            return@launch
                        }
                    }
                }
                if (!canContinue()) return@launch
                val save = CustomUserApi.updateProfile(
                    customName = finalName,
                    avatarUrl = avatarUrl,
                    bio = finalBio,
                    badge = finalBadge,
                    wikiCookie = cookies,
                    expectedWikiUserId = wikiUserId
                )
                if (!canContinue()) return@launch
                when (save) {
                    is ApiResult.Success -> onSaved(save.value)
                    is ApiResult.Error -> reportIssue(save, ProfileEditFailure.SAVE_PROFILE)
                }
            } finally {
                isBusy = false
            }
        }
    }

    val editorUsable = issue?.failure?.reopenEditor != true
    AlertDialog(
        onDismissRequest = { if (!isBusy) onDismiss() },
        title = { Text("编辑自定义资料") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "绑定账号：$bid（WikiID $wikiUserId）",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                // 头像选择区
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(64.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                        contentAlignment = Alignment.Center
                    ) {
                        val croppedPreview = croppedAvatar
                        val currentAvatar = currentProfile?.avatarUrl
                        when {
                            croppedPreview != null -> Image(
                                bitmap = croppedPreview.asImageBitmap(),
                                contentDescription = "头像预览",
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Crop
                            )
                            !currentAvatar.isNullOrBlank() -> AsyncImage(
                                model = currentAvatar,
                                contentDescription = "当前头像",
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Crop
                            )
                            else -> Text(
                                text = bid.take(1).uppercase(),
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                    Column {
                        FilledTonalButton(
                            onClick = { if (!isBusy && canContinue()) avatarPicker.launch("image/*") },
                            enabled = !isBusy && editorUsable
                        ) {
                            Icon(Icons.Outlined.Image, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (croppedAvatar != null) "重新选择" else "选择头像")
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "方形头像，可调整裁切范围",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                OutlinedTextField(
                    value = customName,
                    onValueChange = { if (it.length <= 30) customName = it },
                    label = { Text("自定义昵称（留空显示 BID）") },
                    supportingText = { Text("${customName.length}/30") },
                    singleLine = true,
                    enabled = !isBusy,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = badge,
                    onValueChange = { if (it.length <= 20) badge = it },
                    label = { Text("徽章 / 头衔") },
                    supportingText = { Text("${badge.length}/20") },
                    singleLine = true,
                    enabled = !isBusy,
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = bio,
                    onValueChange = { if (it.length <= 200) bio = it },
                    label = { Text("个人签名") },
                    supportingText = { Text("${bio.length}/200") },
                    enabled = !isBusy,
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )

                issue?.let { error ->
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = AppShapes.chip,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.onSurface
                    ) {
                        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
                            Text(
                                error.failure.title,
                                modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                                style = MaterialTheme.typography.bodyMedium
                            )
                            ErrorStateActions(title = error.failure.title, message = error.details, onRetry = null)
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (isBusy) {
                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
            } else {
                TextButton(onClick = { submit() }, enabled = !readingImage && editorUsable) { Text("保存") }
            }
        },
        dismissButton = {
            TextButton(onClick = { if (!isBusy) onDismiss() }, enabled = !isBusy) { Text("取消") }
        }
    )

    // 裁切弹窗（选图后触发）
    val pendingCrop = cropSource
    if (pendingCrop != null) {
        AvatarCropDialog(
            source = pendingCrop,
            onConfirm = { cropped ->
                if (cropSource === pendingCrop) {
                    cropSource = null
                    if (canContinue()) {
                        croppedAvatar = cropped
                        uploadedAvatar = null
                        issue = null
                    }
                }
            },
            onFailure = {
                if (cropSource === pendingCrop) {
                    cropSource = null
                    if (canContinue()) issue = ProfileEditIssue(ProfileEditFailure.CROP_IMAGE)
                }
            },
            onDismiss = { if (cropSource === pendingCrop) cropSource = null }
        )
    }
}

/** 简化的自定义档案头像组件：有头像用头像，否则显示首字母。 */
@Composable
fun CustomProfileAvatar(
    profile: CustomUserProfile?,
    fallbackText: String,
    modifier: Modifier = Modifier,
    textStyle: androidx.compose.ui.text.TextStyle = MaterialTheme.typography.titleSmall
) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier
    ) {
        val avatarUrl = profile?.avatarUrl
        if (!avatarUrl.isNullOrBlank()) {
            AsyncImage(
                model = avatarUrl,
                contentDescription = "头像",
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )
        } else {
            Box(contentAlignment = Alignment.Center) {
                Text(
                    text = (profile?.customName?.takeIf { it.isNotBlank() } ?: fallbackText)
                        .firstOrNull()?.uppercase() ?: "?",
                    style = textStyle,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
            }
        }
    }
}

// ───── 头像压缩管线 ─────

/** 头像目标边长：展示最大 64dp，按 3x 密度留足余量 */
internal const val AVATAR_TARGET_SIZE_PX = 512

/** 裁切源图的最大边长（保证裁切精度，同时避免超大位图） */
private const val AVATAR_CROP_SOURCE_SIZE_PX = 2048

/** 采样解码：按目标尺寸计算 inSampleSize，避免整图加载进内存 */
internal fun avatarSampleSize(width: Int, height: Int, budgetBytes: Long): Int? {
    if (width !in 1..20000 || height !in 1..20000 || budgetBytes < 4L) return null
    var sample = 1
    while (true) {
        val w = (width + sample - 1) / sample
        val h = (height + sample - 1) / sample
        if (maxOf(w, h) <= AVATAR_CROP_SOURCE_SIZE_PX && w.toLong() * h * 4 <= budgetBytes) return sample
        sample *= 2
    }
}

private fun decodeSampledAvatar(context: android.content.Context, uri: Uri): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    // bounds 模式下 decodeStream 返回值恒为 null，只填充 bounds；流打开失败才算读不到
    val streamOpened = runCatching {
        context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, bounds)
            true
        } ?: false
    }.getOrDefault(false)
    if (!streamOpened) return null
    val sample = avatarSampleSize(bounds.outWidth, bounds.outHeight,
        minOf(16L * 1024 * 1024, Runtime.getRuntime().maxMemory() / 12)) ?: return null
    val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample; inPreferredConfig = Bitmap.Config.ARGB_8888 }
    return runCatching {
        context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOpts)
        }
    }.getOrNull()
}

/** AvatarCropDialog already draws exactly the chosen region at the final pixel size. */
private fun encodeSquareAvatar(source: Bitmap, quality: Int = 85): ByteArray? {
    if (source.width != source.height || source.width !in 1..AVATAR_TARGET_SIZE_PX) return null
    val format = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        Bitmap.CompressFormat.WEBP_LOSSY
    } else {
        @Suppress("DEPRECATION")
        Bitmap.CompressFormat.WEBP
    }
    return ByteArrayOutputStream().use { out ->
        if (!source.compress(format, quality, out)) null else out.toByteArray()
    }
}
