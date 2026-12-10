package com.example.dsatracker.ui.screens.badges

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.dsatracker.domain.model.BadgeCollectionSummary
import com.example.dsatracker.domain.repository.ProgressRepository
import com.example.dsatracker.domain.repository.UserRepository
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn

@OptIn(ExperimentalCoroutinesApi::class)
class BadgesViewModel(
    private val userRepository: UserRepository,
    private val progressRepository: ProgressRepository,
) : ViewModel() {

    val badgeSummary: StateFlow<BadgeCollectionSummary> = userRepository.observeActiveUser()
        .flatMapLatest { user ->
            if (user == null) {
                flowOf(BadgeCollectionSummary.EMPTY)
            } else {
                progressRepository.observeBadgeSummary(user.userId)
            }
        }
        .catch { emit(BadgeCollectionSummary.EMPTY) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = BadgeCollectionSummary.EMPTY,
        )

    companion object {
        fun factory(
            userRepository: UserRepository,
            progressRepository: ProgressRepository,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return BadgesViewModel(
                    userRepository = userRepository,
                    progressRepository = progressRepository,
                ) as T
            }
        }
    }
}
