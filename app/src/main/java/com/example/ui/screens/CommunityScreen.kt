package com.example.ui.screens

import android.app.Activity
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Flag
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.remote.AuthManager
import com.example.data.remote.AuthManager.authStateFlow
import com.example.data.remote.CommunityPost
import com.example.data.remote.CommunityRepository
import com.example.data.remote.CommunityTopic
import com.example.domain.EmergencyContactProvider
import com.example.ui.viewmodel.CommunityFeedUiState
import com.example.ui.viewmodel.CommunityViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.launch

@Composable
fun CommunityScreen(
    communityTosAccepted: Boolean,
    onAcceptTos: () -> Unit,
    emergencyCountryOverride: String = "",
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val activity = context as? Activity
    val scope = rememberCoroutineScope()
    val currentUser by remember { Firebase.auth.authStateFlow() }
        .collectAsStateWithLifecycle(initialValue = Firebase.auth.currentUser)
    var authError by remember { mutableStateOf<String?>(null) }
    var isSigningIn by remember { mutableStateOf(false) }

    if (currentUser == null) {
        Box(
            modifier = modifier.fillMaxSize().padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Card(
                modifier = Modifier.widthIn(max = 520.dp),
                shape = RoundedCornerShape(28.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
            ) {
                Column(modifier = Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Icon(
                        Icons.Rounded.Shield,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(36.dp)
                    )
                    Text("Anonymous Support Community", style = MaterialTheme.typography.headlineSmall)
                    Text(
                        "Your local health vault stays completely on-device. Sign in with Google only when you choose to join the moderated community forum.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        "Privacy promise: Public posts use a freshly generated botanical alias (like Calm Willow #A4F2). Your real account ID is never placed in public posts or linked across threads.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    authError?.let { err ->
                        Text(err, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    }
                    Button(
                        onClick = {
                            if (activity == null) return@Button
                            isSigningIn = true
                            authError = null
                            scope.launch {
                                val res = AuthManager.signInInteractive(activity)
                                isSigningIn = false
                                res.onFailure { authError = it.localizedMessage ?: "Sign-In cancelled or failed." }
                            }
                        },
                        enabled = !isSigningIn,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth().height(50.dp).testTag("community_google_signin_button")
                    ) {
                        Text(if (isSigningIn) "Connecting..." else "Continue with Google to Enter Community")
                    }
                }
            }
        }
        return
    }

    if (!communityTosAccepted) {
        Box(
            modifier = modifier.fillMaxSize().padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Card(
                modifier = Modifier.widthIn(max = 540.dp),
                shape = RoundedCornerShape(28.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
            ) {
                Column(modifier = Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Community Guidelines & Safety Rules", style = MaterialTheme.typography.headlineSmall)
                    Text(
                        "• Share peer experiences kindly—never offer medical diagnosis or unsafe remedies.\n" +
                            "• Never post personal phone numbers, emails, or identifying links.\n" +
                            "• You can block any anonymous poster or report harmful posts for immediate hiding and moderation review.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Button(
                        onClick = onAcceptTos,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth().height(50.dp).testTag("accept_community_tos_button")
                    ) {
                        Text("Accept Guidelines & Enter")
                    }
                }
            }
        }
        return
    }

    val user = currentUser ?: return
    key(user.uid) {
        val communityVm: CommunityViewModel = viewModel(
            key = user.uid,
            factory = viewModelFactory {
                initializer {
                    CommunityViewModel(CommunityRepository(context.applicationContext), user.uid)
                }
            }
        )
        AuthenticatedCommunityContent(
            viewModel = communityVm,
            emergencyCountryOverride = emergencyCountryOverride,
            modifier = modifier
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AuthenticatedCommunityContent(
    viewModel: CommunityViewModel,
    emergencyCountryOverride: String = "",
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val effectiveCountry = remember(emergencyCountryOverride) {
        EmergencyContactProvider.resolveEffectiveCountryCode(emergencyCountryOverride)
    }
    val feedState by viewModel.feedState.collectAsStateWithLifecycle()
    val selectedTopic by viewModel.selectedTopic.collectAsStateWithLifecycle()
    val hasMore by viewModel.hasMore.collectAsStateWithLifecycle()
    val authoredIds by viewModel.authoredIds.collectAsStateWithLifecycle()
    val activeReplies by viewModel.activeReplies.collectAsStateWithLifecycle()
    val banner by viewModel.statusBanner.collectAsStateWithLifecycle()
    val crisisAlert by viewModel.crisisAlert.collectAsStateWithLifecycle()

    var showComposer by remember { mutableStateOf(false) }
    var detailPost by remember { mutableStateOf<CommunityPost?>(null) }
    var reportingPost by remember { mutableStateOf<CommunityPost?>(null) }

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(banner) {
        banner?.let {
            snackbarHostState.showSnackbar(it)
            viewModel.clearBanner()
        }
    }

    if (detailPost != null) {
        BackHandler {
            detailPost = null
            viewModel.selectPostForDetail(null)
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 760.dp)
                .align(Alignment.TopCenter)
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Community Circles", style = MaterialTheme.typography.headlineMedium)

            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CommunityTopic.entries.forEach { topic ->
                    FilterChip(
                        selected = topic == selectedTopic,
                        onClick = { viewModel.selectTopic(topic) },
                        label = { Text(topic.label) }
                    )
                }
            }

            when (val state = feedState) {
                CommunityFeedUiState.Loading -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
                is CommunityFeedUiState.Error -> {
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                        Text(
                            state.message,
                            modifier = Modifier.padding(16.dp),
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                }
                is CommunityFeedUiState.Success -> {
                    if (state.posts.isEmpty()) {
                        Card(
                            shape = RoundedCornerShape(22.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                        ) {
                            Column(modifier = Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("No discussions in this circle yet", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "Start the conversation anonymously with a per-post botanical handle.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            items(state.posts, key = { it.id }) { post ->
                                val isMine = post.id in authoredIds
                                Card(
                                    shape = RoundedCornerShape(22.dp),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            detailPost = post
                                            viewModel.selectPostForDetail(post.id)
                                        }
                                ) {
                                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                post.postAlias,
                                                style = MaterialTheme.typography.labelLarge,
                                                color = MaterialTheme.colorScheme.primary
                                            )
                                            Text(post.topic, style = MaterialTheme.typography.labelSmall)
                                        }
                                        Text(post.title, style = MaterialTheme.typography.titleMedium)
                                        Text(post.body, style = MaterialTheme.typography.bodyMedium, maxLines = 4)
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                IconButton(onClick = { viewModel.supportPost(post.id) }) {
                                                    Icon(Icons.Rounded.FavoriteBorder, contentDescription = "Support post")
                                                }
                                                Text("${post.supportCount}", style = MaterialTheme.typography.labelMedium)
                                                Spacer(modifier = Modifier.size(12.dp))
                                                Icon(Icons.Rounded.ChatBubbleOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                                                Text("  ${post.replyCount}", style = MaterialTheme.typography.labelMedium)
                                            }
                                            Row {
                                                if (isMine) {
                                                    IconButton(onClick = { viewModel.deleteMyPost(post.id) }) {
                                                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete my post")
                                                    }
                                                } else {
                                                    IconButton(onClick = { viewModel.blockAuthorToken(post.postToken) }) {
                                                        Icon(Icons.Rounded.Block, contentDescription = "Hide poster")
                                                    }
                                                    IconButton(onClick = { reportingPost = post }) {
                                                        Icon(Icons.Rounded.Flag, contentDescription = "Report post")
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                            if (hasMore) {
                                item {
                                    OutlinedButton(
                                        onClick = { viewModel.loadMore() },
                                        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)
                                    ) {
                                        Text("Load More Discussions")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        FloatingActionButton(
            onClick = { showComposer = true },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(20.dp)
                .testTag("new_post_button")
        ) {
            Icon(Icons.Rounded.Add, contentDescription = "Create anonymous post")
        }

        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 84.dp)
        )
    }

    if (showComposer) {
        PostComposerDialog(
            onDismiss = { showComposer = false },
            onPublish = { topic, title, body ->
                viewModel.createPost(topic, title, body, effectiveCountry) { showComposer = false }
            }
        )
    }

    detailPost?.let { post ->
        var replyText by remember(post.id) { mutableStateOf("") }
        ModalBottomSheet(onDismissRequest = {
            detailPost = null
            viewModel.selectPostForDetail(null)
        }) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(post.postAlias, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                Text(post.title, style = MaterialTheme.typography.titleLarge)
                Text(post.body, style = MaterialTheme.typography.bodyMedium)
                HorizontalDivider()
                Text("Replies (${activeReplies.size})", style = MaterialTheme.typography.titleSmall)
                LazyColumn(
                    modifier = Modifier.fillMaxWidth().height(200.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(activeReplies, key = { it.id }) { rep ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow
                        ) {
                            Column(modifier = Modifier.fillMaxWidth().padding(12.dp)) {
                                Text(rep.replyAlias, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                                Text(rep.body, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = replyText,
                        onValueChange = { replyText = it },
                        label = { Text("Reply anonymously...") },
                        modifier = Modifier.weight(1f)
                    )
                    Button(onClick = {
                        viewModel.addReply(post.id, replyText, effectiveCountry) { replyText = "" }
                    }) {
                        Text("Send")
                    }
                }
            }
        }
    }

    reportingPost?.let { post ->
        val reasonOptions = remember {
            listOf(
                "MEDICAL_MISINFO" to "Harmful medical misinformation",
                "HARASSMENT" to "Harassment or abuse",
                "PII" to "Personal contact info",
                "SPAM" to "Spam or solicitation",
                "SELF_HARM" to "Self-harm concern"
            )
        }
        var reasonCode by remember { mutableStateOf("MEDICAL_MISINFO") }
        var details by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { reportingPost = null },
            title = { Text("Report Anonymous Post") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    reasonOptions.forEach { (code, label) ->
                        FilterChip(
                            selected = reasonCode == code,
                            onClick = { reasonCode = code },
                            label = { Text(label) }
                        )
                    }
                    OutlinedTextField(value = details, onValueChange = { details = it }, label = { Text("Optional context") })
                }
            },
            dismissButton = { OutlinedButton(onClick = { reportingPost = null }) { Text("Cancel") } },
            confirmButton = {
                Button(onClick = {
                    viewModel.reportPost(post, reasonCode, details)
                    reportingPost = null
                }) { Text("Submit Report") }
            }
        )
    }

    crisisAlert?.let { msg ->
        val helplines = remember(effectiveCountry) { EmergencyContactProvider.forLocale(effectiveCountry) }
        val dialTarget = helplines.crisisNumber ?: helplines.emergencyNumber
        val dialLabel = helplines.crisisLabel ?: helplines.emergencyLabel
        AlertDialog(
            onDismissRequest = { viewModel.dismissCrisisAlert() },
            title = { Text("Support Is Available 24/7") },
            text = { Text(msg) },
            dismissButton = {
                OutlinedButton(
                    onClick = {
                        val intent = if (!dialTarget.isNullOrBlank()) {
                            Intent(Intent.ACTION_DIAL, Uri.parse("tel:$dialTarget"))
                        } else {
                            Intent(Intent.ACTION_DIAL)
                        }
                        runCatching { context.startActivity(intent) }
                    },
                    modifier = Modifier.testTag("community_crisis_dial_button")
                ) {
                    Icon(Icons.Rounded.Call, contentDescription = null)
                    Text("  $dialLabel")
                }
            },
            confirmButton = {
                Button(onClick = { viewModel.dismissCrisisAlert() }) { Text("Close") }
            }
        )
    }
}

@Composable
private fun PostComposerDialog(
    onDismiss: () -> Unit,
    onPublish: (CommunityTopic, String, String) -> Unit
) {
    var topic by remember { mutableStateOf(CommunityTopic.CYCLE) }
    var title by remember { mutableStateOf("") }
    var body by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Share Anonymously") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Published with a single-use random botanical alias—never your name or UID.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    CommunityTopic.entries.filter { it != CommunityTopic.ALL }.forEach { t ->
                        FilterChip(selected = topic == t, onClick = { topic = t }, label = { Text(t.label) })
                    }
                }
                OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Topic Title") }, singleLine = true)
                OutlinedTextField(value = body, onValueChange = { body = it }, label = { Text("Your experience or question") }, minLines = 3)
            }
        },
        dismissButton = { OutlinedButton(onClick = onDismiss) { Text("Cancel") } },
        confirmButton = {
            Button(
                onClick = { onPublish(topic, title, body) },
                modifier = Modifier.testTag("publish_anonymous_post_button")
            ) { Text("Publish Anonymously") }
        }
    )
}
