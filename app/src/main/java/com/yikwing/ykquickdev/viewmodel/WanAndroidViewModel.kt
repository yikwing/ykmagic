package com.yikwing.ykquickdev.viewmodel

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yikwing.network.ApiException
import com.yikwing.network.RequestState
import com.yikwing.ykquickdev.db.ChapterEntity
import com.yikwing.ykquickdev.repository.NetRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import org.koin.core.annotation.InjectedParam
import org.koin.core.annotation.KoinViewModel

/**
 * WanAndroid 数据视图模型
 *
 * 负责管理 WanAndroid 章节列表（chapters）：Room 缓存为 SSOT，网络拉取只负责写入缓存
 */
@Immutable
data class WanAndroidUiState(
    val chapters: RequestState<List<ChapterEntity>> = RequestState.Loading,
)

@KoinViewModel
class WanAndroidViewModel(
    private val netRepository: NetRepository,
    // Unused at runtime: kept as the project's reference example of an @InjectedParam (see dependency-injection.md).
    @Suppress("unused") @InjectedParam private val name: String,
) : ViewModel() {
    // Only collected after a fetch completes, so taps while in-flight are dropped (no replay).
    private val retryRequests = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    // Lazy loading like HttpBinViewModel: the fetch starts when the UI subscribes, not at construction.
    // null = fetch still in progress; emitted first so combine can show cached chapters meanwhile.
    private val chaptersFetchResult: Flow<Result<Unit>?> =
        retryableFetch(retryRequests) { netRepository.fetchAndCacheChapters() }

    val uiState: StateFlow<WanAndroidUiState> =
        combine(
            netRepository.observeChapters(),
            chaptersFetchResult,
        ) { cachedChapters, fetchResult ->
            WanAndroidUiState(
                chapters = chaptersState(cachedChapters, fetchResult),
            )
        }.stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = WanAndroidUiState(),
        )

    /** 触发重新拉取；正在请求时调用会被忽略（见 [retryableFetch]）。 */
    fun retry() {
        retryRequests.tryEmit(Unit)
    }
}

/**
 * 可重试的拉取流：每次拉取先发射 `null`（加载中），再发射 [Result]；
 * 结束后挂起等待 [retryRequests] 触发下一轮拉取（请求进行中不会响应重试，自然防抖）。
 */
internal fun retryableFetch(
    retryRequests: Flow<Unit>,
    fetch: suspend () -> Result<Unit>,
): Flow<Result<Unit>?> =
    flow {
        while (true) {
            emit(null)
            emit(fetch())
            retryRequests.first()
        }
    }

/**
 * Derives the chapters UI state from the Room cache (SSOT) and the latest fetch result.
 *
 * Cached data always wins (offline-first: a failed refresh keeps showing the cache).
 * An empty cache is only reported as "数据为空" after the fetch has succeeded, so the
 * UI shows Loading instead of flashing an error while the first fetch is in flight.
 *
 * @param fetchResult null while the fetch is in progress
 */
internal fun chaptersState(
    cachedChapters: List<ChapterEntity>,
    fetchResult: Result<Unit>?,
): RequestState<List<ChapterEntity>> {
    val fetchError = fetchResult?.exceptionOrNull()
    return when {
        cachedChapters.isNotEmpty() -> {
            RequestState.Success(cachedChapters)
        }

        fetchResult == null -> {
            RequestState.Loading
        }

        fetchError != null -> {
            RequestState.Error(
                fetchError as? ApiException ?: ApiException.createDefault(
                    fetchError.message,
                    fetchError,
                ),
            )
        }

        else -> {
            RequestState.Error(ApiException.createDefault("数据为空"))
        }
    }
}
