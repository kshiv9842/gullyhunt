package com.gullyhunt.app.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.gullyhunt.app.core.asString
import com.gullyhunt.app.ui.viewmodel.PostDraftState
import java.io.File
import com.gullyhunt.app.R
import com.gullyhunt.app.data.model.FeedPost
import com.gullyhunt.app.data.model.ReportReason
import com.gullyhunt.app.data.model.SpotCategory
import com.gullyhunt.app.data.model.UiState
import com.gullyhunt.play.Rewards

/**
 * Public photo feed: check-in photos players chose to share (faces blurred on the phone).
 * Shows district/state only, never where exactly a photo was taken.
 */
@Composable
fun FeedScreen(
    myUid: String,
    postsState: UiState<List<FeedPost>>,
    localOnly: Boolean,
    district: String,
    isAdmin: Boolean,
    onLocalOnly: (Boolean) -> Unit,
    loadImage: suspend (String) -> ImageBitmap?,
    likedByMe: suspend (String) -> Boolean,
    onLike: (FeedPost, Boolean) -> Unit,
    onReport: (FeedPost, ReportReason) -> Unit,
    onDelete: (FeedPost) -> Unit,
    onAdminStatus: (FeedPost, String) -> Unit,
    /** Today's photo challenge (same for everyone), shown as a card on top. */
    challengeText: String = "",
    onPlay: () -> Unit = {},
    /** Admins: take a photo and post it as "GullyHunt Team ✓" (never earns points). */
    teamDraft: PostDraftState = PostDraftState.Idle,
    onTeamPhoto: (Bitmap) -> Unit = {},
    onTeamPublish: (String) -> Unit = {},
    onTeamClose: () -> Unit = {},
    /** Older posts loaded page by page from the server. */
    olderPosts: List<FeedPost> = emptyList(),
    loadingMore: Boolean = false,
    end: Boolean = true,
    onLoadMore: () -> Unit = {},
) {
    val context = LocalContext.current
    var teamDialog by remember { mutableStateOf(false) }
    var cameraFile by remember { mutableStateOf<File?>(null) }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        val file = cameraFile
        cameraFile = null
        // Decode, then delete the file at once (same rule as check-in photos).
        val bmp = if (ok && file != null) runCatching { BitmapFactory.decodeFile(file.absolutePath) }.getOrNull() else null
        file?.delete()
        if (bmp != null) {
            teamDialog = true
            onTeamPhoto(bmp)
        }
    }
    val launchCamera = {
        val dir = File(context.cacheDir, "checkins").apply { mkdirs() }
        val file = File(dir, "team_${System.currentTimeMillis()}.jpg")
        cameraFile = file
        camera.launch(FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file))
    }
    val cameraPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) launchCamera()
    }

    if (teamDialog) {
        TeamPostDialog(
            draft = teamDraft,
            onPublish = onTeamPublish,
            onClose = { teamDialog = false; onTeamClose() },
        )
    }

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(
            modifier = Modifier.widthIn(max = 640.dp).fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.PhotoLibrary, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.feed_title), style = MaterialTheme.typography.headlineMedium)
                    }
                    Text(
                        stringResource(R.string.feed_how, Rewards.postPoints, Rewards.maxScoredPostsPerDay),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = !localOnly, onClick = { onLocalOnly(false) }, label = { Text(stringResource(R.string.scope_india)) })
                    FilterChip(
                        selected = localOnly,
                        enabled = district.isNotBlank(),
                        onClick = { onLocalOnly(true) },
                        label = { Text(if (district.isNotBlank()) district else stringResource(R.string.scope_district)) },
                    )
                }
            }
            item {
                val localCount = (postsState as? UiState.Success)?.data?.count { it.district == district && district.isNotBlank() } ?: 0
                FeedChallengeCard(district, localCount, challengeText, onPlay)
            }
            if (isAdmin) item {
                OutlinedButton(onClick = {
                    val hasCam = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
                    if (hasCam) launchCamera() else cameraPermission.launch(Manifest.permission.CAMERA)
                }) {
                    Icon(Icons.Filled.CameraAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.team_post_button))
                }
            }
            when (postsState) {
                UiState.Loading -> item { Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() } }
                is UiState.Error -> item { Text(stringResource(R.string.feed_error), color = MaterialTheme.colorScheme.error) }
                is UiState.Success -> {
                    if (postsState.data.isEmpty()) item {
                        Surface(shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.surfaceVariant, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(R.string.feed_empty), modifier = Modifier.padding(20.dp))
                        }
                    }
                    items((postsState.data + olderPosts).distinctBy { it.id }, key = { it.id }) { post ->
                        PostCard(post, myUid, isAdmin, loadImage, likedByMe, onLike, onReport, onDelete, onAdminStatus)
                    }
                    if (postsState.data.isNotEmpty() && !end) item {
                        androidx.compose.material3.OutlinedButton(
                            onClick = onLoadMore,
                            enabled = !loadingMore,
                            modifier = Modifier.fillMaxWidth().testTag("feed_load_more"),
                        ) {
                            if (loadingMore) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                            else Text(stringResource(R.string.load_more))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PostCard(
    post: FeedPost,
    myUid: String,
    isAdmin: Boolean,
    loadImage: suspend (String) -> ImageBitmap?,
    likedByMe: suspend (String) -> Boolean,
    onLike: (FeedPost, Boolean) -> Unit,
    onReport: (FeedPost, ReportReason) -> Unit,
    onDelete: (FeedPost) -> Unit,
    onAdminStatus: (FeedPost, String) -> Unit,
) {
    val image by produceState<ImageBitmap?>(null, post.id) { value = loadImage(post.id) }
    var liked by remember(post.id) { mutableStateOf(false) }
    var likeCount by remember(post.id, post.likeCount) { mutableStateOf(post.likeCount) }
    LaunchedEffect(post.id) { if (post.authorUid != myUid) liked = likedByMe(post.id) }
    var menu by remember { mutableStateOf(false) }
    var reportOpen by remember { mutableStateOf(false) }
    var deleteOpen by remember { mutableStateOf(false) }
    val mine = post.authorUid == myUid

    Surface(shape = MaterialTheme.shapes.large, tonalElevation = 1.dp, shadowElevation = 1.dp, modifier = Modifier.fillMaxWidth()) {
        Column {
            Row(Modifier.padding(start = 14.dp, top = 8.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            if (post.official) stringResource(R.string.team_author) else post.authorName,
                            style = MaterialTheme.typography.titleSmall,
                            color = if (post.official) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        )
                        if (post.official) {
                            Spacer(Modifier.width(6.dp))
                            Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.secondaryContainer) {
                                Text(
                                    stringResource(R.string.team_badge),
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                )
                            }
                        }
                    }
                    val where = listOf(post.district, post.state).filter { it.isNotBlank() }.joinToString(", ")
                    val cat = stringResource(SpotCategory.safeFrom(post.category).labelRes)
                    Text(listOf(cat, where).filter { it.isNotBlank() }.joinToString(" • "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Box {
                    IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.more)) }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        if (mine) DropdownMenuItem(text = { Text(stringResource(R.string.post_delete)) }, onClick = { menu = false; deleteOpen = true })
                        else DropdownMenuItem(text = { Text(stringResource(R.string.post_report)) }, onClick = { menu = false; reportOpen = true })
                        if (isAdmin) {
                            DropdownMenuItem(text = { Text(stringResource(R.string.admin_remove)) }, onClick = { menu = false; onAdminStatus(post, "REMOVED") })
                            DropdownMenuItem(text = { Text(stringResource(R.string.admin_restore)) }, onClick = { menu = false; onAdminStatus(post, "ACTIVE") })
                        }
                    }
                }
            }
            Box(
                Modifier.fillMaxWidth().aspectRatio(4f / 3f).background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                val img = image
                if (img != null) Image(img, contentDescription = post.caption, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                else CircularProgressIndicator(Modifier.size(24.dp))
            }
            Row(Modifier.padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(enabled = !mine, onClick = {
                    liked = !liked
                    likeCount += if (liked) 1 else -1
                    onLike(post, liked)
                }) {
                    Icon(
                        if (liked) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
                        contentDescription = stringResource(R.string.like),
                        tint = if (liked) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text("$likeCount", style = MaterialTheme.typography.labelLarge)
            }
            if (post.caption.isNotBlank()) {
                Text(post.caption, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(start = 14.dp, end = 14.dp, bottom = 12.dp))
            }
        }
    }

    if (reportOpen) {
        AlertDialog(
            onDismissRequest = { reportOpen = false },
            title = { Text(stringResource(R.string.post_report)) },
            text = {
                Column {
                    ReportReason.entries.forEach { r ->
                        TextButton(onClick = { onReport(post, r); reportOpen = false }, modifier = Modifier.fillMaxWidth()) {
                            Text(stringResource(reasonLabel(r)), modifier = Modifier.fillMaxWidth())
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { reportOpen = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    if (deleteOpen) {
        AlertDialog(
            onDismissRequest = { deleteOpen = false },
            title = { Text(stringResource(R.string.post_delete)) },
            text = { Text(stringResource(R.string.post_delete_confirm)) },
            confirmButton = { TextButton(onClick = { onDelete(post); deleteOpen = false }) { Text(stringResource(R.string.ok)) } },
            dismissButton = { TextButton(onClick = { deleteOpen = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

private fun reasonLabel(r: ReportReason): Int = when (r) {
    ReportReason.FACE_OR_PERSON -> R.string.report_face
    ReportReason.PRIVATE_PLACE -> R.string.report_private
    ReportReason.RUDE_OR_WRONG -> R.string.report_rude
    ReportReason.SPAM -> R.string.report_spam
}

/** Top card: today's challenge, and "be the first in <district>" while the area has no photos. */
@Composable
private fun FeedChallengeCard(district: String, localCount: Int, challengeText: String, onPlay: () -> Unit) {
    Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (district.isNotBlank() && localCount == 0) {
                Text(stringResource(R.string.feed_first_in, district), style = MaterialTheme.typography.titleMedium)
            }
            if (challengeText.isNotBlank()) {
                Text(stringResource(R.string.feed_today_challenge, challengeText), style = MaterialTheme.typography.bodyLarge)
            }
            Text(stringResource(R.string.feed_challenge_how), style = MaterialTheme.typography.bodySmall)
            Button(onClick = onPlay) { Text(stringResource(R.string.feed_play_now)) }
        }
    }
}

@Composable
private fun TeamPostDialog(draft: PostDraftState, onPublish: (String) -> Unit, onClose: () -> Unit) {
    var caption by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.team_post_button)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                when (draft) {
                    PostDraftState.Idle, PostDraftState.Preparing, PostDraftState.Posting -> Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(20.dp))
                        Spacer(Modifier.width(10.dp))
                        Text(stringResource(if (draft == PostDraftState.Posting) R.string.posting else R.string.blurring_faces))
                    }
                    is PostDraftState.Ready -> {
                        Image(draft.preview, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxWidth().heightIn(max = 260.dp))
                        Text(
                            if (draft.facesBlurred > 0) stringResource(R.string.faces_blurred_n, draft.facesBlurred) else stringResource(R.string.faces_none),
                            style = MaterialTheme.typography.bodySmall,
                        )
                        OutlinedTextField(
                            value = caption,
                            onValueChange = { caption = it.take(Rewards.captionMaxChars) },
                            label = { Text(stringResource(R.string.caption_label)) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Button(onClick = { onPublish(caption) }, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.publish)) }
                    }
                    is PostDraftState.Posted -> Text(stringResource(R.string.team_posted))
                    is PostDraftState.Error -> Text(draft.message.asString(), color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.close)) } },
    )
}
