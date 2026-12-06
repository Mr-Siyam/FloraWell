package com.example.ui.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.remote.CommunityPost
import com.example.data.remote.CommunityReply
import com.example.data.remote.CommunityRepository
import com.example.data.remote.CommunitySafetyException
import com.example.data.remote.CommunityTopic
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface CommunityFeedUiState {
    data object Loading : CommunityFeedUiState
    data class Success(val posts: List<CommunityPost>) : CommunityFeedUiState
    data class Error(val message: String) : CommunityFeedUiState
}

@OptIn(ExperimentalCoroutinesApi::class)
class CommunityViewModel(
    private val repository: CommunityRepository,
    @Suppress("unused") private val currentUserId: String
) : ViewModel() {

    private val _selectedTopic = MutableStateFlow(CommunityTopic.ALL)
    val selectedTopic: StateFlow<CommunityTopic> = _selectedTopic.asStateFlow()

    private val _extraPagedPosts = MutableStateFlow<List<CommunityPost>>(emptyList())
    private val _lastCursor = MutableStateFlow<DocumentSnapshot?>(null)
    private val _hasMore = MutableStateFlow(true)
    val hasMore: StateFlow<Boolean> = _hasMore.asStateFlow()

    private val _selectedPostId = MutableStateFlow<String?>(null)
    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    private val _crisisAlert = MutableStateFlow<String?>(null)
    val crisisAlert: StateFlow<String?> = _crisisAlert.asStateFlow()

    private val blockedTokensFlow = repository.observeBlockedTokens()
        .catch { error ->
            val fsErr = generateSequence(error) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
            if (fsErr == null && error is CancellationException) throw error
            Log.w(TAG, "Failed observing blocked tokens: ${(fsErr ?: error)::class.simpleName}")
            emit(emptySet())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptySet())

    val authoredIds: StateFlow<Set<String>> = repository.observeMyAuthoredIds()
        .catch { error ->
            val fsErr = generateSequence(error) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
            if (fsErr == null && error is CancellationException) throw error
            Log.w(TAG, "Failed observing authored IDs: ${(fsErr ?: error)::class.simpleName}")
            emit(emptySet())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptySet())

    // Two-tier Flow unwrapping before stateIn per Firebase Operational Invariant #10
    val feedState: StateFlow<CommunityFeedUiState> = combine(
        repository.observeFirstPagePosts(),
        _extraPagedPosts,
        _selectedTopic,
        blockedTokensFlow
    ) { firstPage, extra, topic, blocked ->
        val merged = (firstPage + extra)
            .distinctBy { it.id }
            .filter { it.postToken !in blocked && !it.hiddenByModeration }
            .filter { topic == CommunityTopic.ALL || it.topic == topic.name }
            .sortedByDescending { it.createdAt?.seconds ?: 0L }
        CommunityFeedUiState.Success(merged) as CommunityFeedUiState
    }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            Log.w(TAG, "Error observing community feed: ${rootError::class.simpleName}")
            emit(CommunityFeedUiState.Error(rootError.message ?: "Unable to load community posts."))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = CommunityFeedUiState.Loading
        )

    val activeReplies: StateFlow<List<CommunityReply>> = _selectedPostId
        .flatMapLatest { postId ->
            if (postId == null) flowOf(emptyList())
            else repository.observeReplies(postId).map { replies ->
                val blocked = blockedTokensFlow.value
                replies.filter { it.replyToken !in blocked }
            }
        }
        .catch { error ->
            val fsErr = generateSequence(error) { it.cause }.filterIsInstance<FirebaseFirestoreException>().firstOrNull()
            if (fsErr == null && error is CancellationException) throw error
            Log.w(TAG, "Error observing replies: ${(fsErr ?: error)::class.simpleName}")
            emit(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    fun selectTopic(topic: CommunityTopic) {
        _selectedTopic.value = topic
    }

    fun selectPostForDetail(postId: String?) {
        _selectedPostId.value = postId
    }

    fun loadMore() {
        if (!_hasMore.value) return
        viewModelScope.launch {
            val res = repository.loadNextPage(_lastCursor.value)
            res.onSuccess { page ->
                _extraPagedPosts.value = (_extraPagedPosts.value + page.posts).distinctBy { it.id }
                _lastCursor.value = page.lastSnapshot
                _hasMore.value = page.hasMore
            }.onFailure { err ->
                _statusBanner.value = err.localizedMessage ?: "Could not load more posts."
            }
        }
    }

    fun createPost(
        topic: CommunityTopic,
        title: String,
        body: String,
        countryCode: String = java.util.Locale.getDefault().country,
        onSuccess: () -> Unit
    ) {
        viewModelScope.launch {
            val res = repository.createAnonymousPost(topic, title, body, countryCode)
            res.onSuccess { alias ->
                _statusBanner.value = "Published anonymously as $alias"
                onSuccess()
            }.onFailure { err ->
                if (err is CommunitySafetyException && err.isCrisis) {
                    _crisisAlert.value = err.message
                } else {
                    _statusBanner.value = err.localizedMessage ?: "Unable to publish post."
                }
            }
        }
    }

    fun addReply(
        postId: String,
        body: String,
        countryCode: String = java.util.Locale.getDefault().country,
        onSuccess: () -> Unit
    ) {
        viewModelScope.launch {
            val res = repository.addAnonymousReply(postId, body, countryCode)
            res.onSuccess {
                _statusBanner.value = "Anonymous reply posted."
                onSuccess()
            }.onFailure { err ->
                if (err is CommunitySafetyException && err.isCrisis) {
                    _crisisAlert.value = err.message
                } else {
                    _statusBanner.value = err.localizedMessage ?: "Unable to post reply."
                }
            }
        }
    }

    fun supportPost(postId: String) {
        viewModelScope.launch {
            repository.supportPost(postId).onFailure { err ->
                _statusBanner.value = err.localizedMessage ?: "Unable to send support."
            }
        }
    }

    fun deleteMyPost(postId: String) {
        viewModelScope.launch {
            repository.deleteMyPost(postId).onSuccess {
                _statusBanner.value = "Post deleted."
                if (_selectedPostId.value == postId) _selectedPostId.value = null
            }.onFailure { err ->
                _statusBanner.value = err.localizedMessage ?: "Unable to delete post."
            }
        }
    }

    fun blockAuthorToken(token: String) {
        viewModelScope.launch {
            repository.blockPostToken(token).onSuccess {
                _statusBanner.value = "Anonymous poster hidden from your feed."
            }
        }
    }

    fun reportPost(post: CommunityPost, reason: String, details: String) {
        viewModelScope.launch {
            repository.reportPost(post, reason, details).onSuccess {
                _statusBanner.value = "Report submitted and post hidden."
            }.onFailure { err ->
                _statusBanner.value = err.localizedMessage ?: "Unable to submit report."
            }
        }
    }

    fun clearBanner() {
        _statusBanner.value = null
    }

    fun dismissCrisisAlert() {
        _crisisAlert.value = null
    }

    private companion object {
        const val TAG = "CommunityVM"
    }
}
