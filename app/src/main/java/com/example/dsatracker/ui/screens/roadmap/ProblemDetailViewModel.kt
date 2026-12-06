package com.example.dsatracker.ui.screens.roadmap

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.dsatracker.domain.model.MasterProblem
import com.example.dsatracker.domain.model.ProblemStatus
import com.example.dsatracker.domain.model.RevisitStatus
import com.example.dsatracker.domain.model.UserProgress
import com.example.dsatracker.domain.repository.ProgressRepository
import com.example.dsatracker.domain.repository.RoadmapRepository
import com.example.dsatracker.domain.repository.UserRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

sealed interface ProblemDetailUiState {
    data object Loading : ProblemDetailUiState
    data object NotFound : ProblemDetailUiState
    data class Error(val message: String) : ProblemDetailUiState
    data class Content(
        val problem: MasterProblem,
        val activeUserId: Long?,
        val status: ProblemStatus,
        val revisit: RevisitStatus,
        val savedNotes: String,
        val notesDraft: String,
        val updatedAtMillis: Long?,
        val isSavingStatus: Boolean,
        val isSavingRevisit: Boolean,
        val isSavingNotes: Boolean,
    ) : ProblemDetailUiState {
        val hasUnsavedNotes: Boolean get() = notesDraft != savedNotes
        val canClearNotes: Boolean get() = notesDraft.isNotEmpty() || savedNotes.isNotEmpty()
    }
}

sealed interface ProblemDetailFeedback {
    data object NotesSaved : ProblemDetailFeedback
    data object NotesCleared : ProblemDetailFeedback
    data class SaveError(val message: String?) : ProblemDetailFeedback
    data object NoActiveUser : ProblemDetailFeedback
}

private sealed interface ProblemLoadResult {
    data class Loaded(val problem: MasterProblem?) : ProblemLoadResult
    data class Failed(val message: String) : ProblemLoadResult
}

private data class UserProgressSnapshot(
    val userId: Long?,
    val progress: UserProgress?,
)

private data class NotesEditorState(
    val syncedUserId: Long? = null,
    val isInitialized: Boolean = false,
    val draft: String = "",
    val isDirty: Boolean = false,
)

private data class SavingFlags(
    val isSavingStatus: Boolean = false,
    val isSavingRevisit: Boolean = false,
    val isSavingNotes: Boolean = false,
)

class ProblemDetailViewModel(
    private val problemId: Long,
    roadmapRepository: RoadmapRepository,
    userRepository: UserRepository,
    private val progressRepository: ProgressRepository,
) : ViewModel() {

    private val notesEditorFlow = MutableStateFlow(NotesEditorState())
    private val savingFlagsFlow = MutableStateFlow(SavingFlags())
    private val feedbackFlow = MutableSharedFlow<ProblemDetailFeedback>(extraBufferCapacity = 4)
    val feedback: SharedFlow<ProblemDetailFeedback> = feedbackFlow.asSharedFlow()

    private val problemFlow = roadmapRepository.observeProblemById(problemId)
        .map<MasterProblem?, ProblemLoadResult> { ProblemLoadResult.Loaded(it) }
        .catch { error ->
            emit(ProblemLoadResult.Failed(error.message ?: "Unable to load problem details."))
        }

    @OptIn(ExperimentalCoroutinesApi::class)
    private val progressSnapshotFlow = userRepository.observeActiveUser()
        .flatMapLatest { user ->
            if (user == null) {
                flowOf(UserProgressSnapshot(userId = null, progress = null))
            } else {
                progressRepository.observeProgressForProblem(
                    userId = user.userId,
                    problemId = problemId,
                ).map { progress ->
                    UserProgressSnapshot(userId = user.userId, progress = progress)
                }.catch {
                    emit(UserProgressSnapshot(userId = user.userId, progress = null))
                }
            }
        }

    val uiState: StateFlow<ProblemDetailUiState> = combine(
        problemFlow,
        progressSnapshotFlow,
        notesEditorFlow,
        savingFlagsFlow,
    ) { problemResult, progressSnapshot, editorState, saving ->
        when (problemResult) {
            is ProblemLoadResult.Failed -> ProblemDetailUiState.Error(problemResult.message)
            is ProblemLoadResult.Loaded -> {
                val problem = problemResult.problem ?: return@combine ProblemDetailUiState.NotFound
                val progress = progressSnapshot.progress
                val savedNotes = progress?.notes.orEmpty()
                val userSwitched = editorState.syncedUserId != progressSnapshot.userId
                val effectiveDraft = when {
                    !editorState.isInitialized || userSwitched -> savedNotes
                    editorState.isDirty -> editorState.draft
                    else -> savedNotes
                }

                ProblemDetailUiState.Content(
                    problem = problem,
                    activeUserId = progressSnapshot.userId,
                    status = progress?.status ?: ProblemStatus.NOT_ATTEMPTED,
                    revisit = progress?.revisit ?: RevisitStatus.NOT_ATTEMPTED,
                    savedNotes = savedNotes,
                    notesDraft = effectiveDraft,
                    updatedAtMillis = progress?.updatedAtMillis,
                    isSavingStatus = saving.isSavingStatus,
                    isSavingRevisit = saving.isSavingRevisit,
                    isSavingNotes = saving.isSavingNotes,
                )
            }
        }
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = ProblemDetailUiState.Loading,
    )

    fun selectStatus(status: ProblemStatus) {
        val current = uiState.value as? ProblemDetailUiState.Content ?: return
        val userId = current.activeUserId
        if (userId == null) {
            feedbackFlow.tryEmit(ProblemDetailFeedback.NoActiveUser)
            return
        }
        viewModelScope.launch {
            savingFlagsFlow.value = savingFlagsFlow.value.copy(isSavingStatus = true)
            val result = progressRepository.updateProblemStatus(
                userId = userId,
                problemId = problemId,
                status = status,
            )
            savingFlagsFlow.value = savingFlagsFlow.value.copy(isSavingStatus = false)
            result.onFailure { error ->
                feedbackFlow.emit(ProblemDetailFeedback.SaveError(error.message))
            }
        }
    }

    fun selectRevisit(revisit: RevisitStatus) {
        val current = uiState.value as? ProblemDetailUiState.Content ?: return
        val userId = current.activeUserId
        if (userId == null) {
            feedbackFlow.tryEmit(ProblemDetailFeedback.NoActiveUser)
            return
        }
        viewModelScope.launch {
            savingFlagsFlow.value = savingFlagsFlow.value.copy(isSavingRevisit = true)
            val result = progressRepository.updateProblemRevisit(
                userId = userId,
                problemId = problemId,
                revisit = revisit,
            )
            savingFlagsFlow.value = savingFlagsFlow.value.copy(isSavingRevisit = false)
            result.onFailure { error ->
                feedbackFlow.emit(ProblemDetailFeedback.SaveError(error.message))
            }
        }
    }

    fun onNotesDraftChanged(newDraft: String) {
        val current = uiState.value as? ProblemDetailUiState.Content ?: return
        notesEditorFlow.value = NotesEditorState(
            syncedUserId = current.activeUserId,
            isInitialized = true,
            draft = newDraft,
            isDirty = newDraft != current.savedNotes,
        )
    }

    fun saveNotes() {
        val current = uiState.value as? ProblemDetailUiState.Content ?: return
        val userId = current.activeUserId
        if (userId == null) {
            feedbackFlow.tryEmit(ProblemDetailFeedback.NoActiveUser)
            return
        }
        val editor = notesEditorFlow.value
        val notesToSave = if (editor.isInitialized && editor.syncedUserId == userId) {
            editor.draft
        } else {
            current.notesDraft
        }
        viewModelScope.launch {
            savingFlagsFlow.value = savingFlagsFlow.value.copy(isSavingNotes = true)
            val result = progressRepository.updateProblemNotes(
                userId = userId,
                problemId = problemId,
                notes = notesToSave,
            )
            savingFlagsFlow.value = savingFlagsFlow.value.copy(isSavingNotes = false)
            result.onSuccess {
                notesEditorFlow.value = NotesEditorState(
                    syncedUserId = userId,
                    isInitialized = true,
                    draft = notesToSave,
                    isDirty = false,
                )
                feedbackFlow.emit(ProblemDetailFeedback.NotesSaved)
            }.onFailure { error ->
                feedbackFlow.emit(ProblemDetailFeedback.SaveError(error.message))
            }
        }
    }

    fun clearNotes() {
        val current = uiState.value as? ProblemDetailUiState.Content ?: return
        val userId = current.activeUserId
        if (userId == null) {
            feedbackFlow.tryEmit(ProblemDetailFeedback.NoActiveUser)
            return
        }
        if (current.savedNotes.isEmpty()) {
            notesEditorFlow.value = NotesEditorState(
                syncedUserId = userId,
                isInitialized = true,
                draft = "",
                isDirty = false,
            )
            return
        }
        viewModelScope.launch {
            savingFlagsFlow.value = savingFlagsFlow.value.copy(isSavingNotes = true)
            val result = progressRepository.updateProblemNotes(
                userId = userId,
                problemId = problemId,
                notes = "",
            )
            savingFlagsFlow.value = savingFlagsFlow.value.copy(isSavingNotes = false)
            result.onSuccess {
                notesEditorFlow.value = NotesEditorState(
                    syncedUserId = userId,
                    isInitialized = true,
                    draft = "",
                    isDirty = false,
                )
                feedbackFlow.emit(ProblemDetailFeedback.NotesCleared)
            }.onFailure { error ->
                feedbackFlow.emit(ProblemDetailFeedback.SaveError(error.message))
            }
        }
    }

    companion object {
        fun factory(
            problemId: Long,
            roadmapRepository: RoadmapRepository,
            userRepository: UserRepository,
            progressRepository: ProgressRepository,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return ProblemDetailViewModel(
                    problemId = problemId,
                    roadmapRepository = roadmapRepository,
                    userRepository = userRepository,
                    progressRepository = progressRepository,
                ) as T
            }
        }
    }
}
