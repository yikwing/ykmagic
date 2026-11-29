package com.yikwing.ykquickdev.viewmodel

import com.yikwing.network.ApiException
import com.yikwing.network.RequestState
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.hamcrest.CoreMatchers.`is`
import org.hamcrest.CoreMatchers.instanceOf
import org.hamcrest.CoreMatchers.sameInstance
import org.hamcrest.MatcherAssert.assertThat
import org.junit.Test
import java.io.IOException

/**
 * HttpBinViewModel 纯逻辑单元测试
 *
 * viewModelScope 依赖 Dispatchers.Main,按项目约定不用 setMain,
 * 这里只覆盖抽出的状态机 retryableRequest(Loading → Success | Error,Error --retry--> Loading)。
 */
class HttpBinViewModelTest {
    @Test
    fun `retryableRequest should emit Loading then Success and complete`() =
        runBlocking {
            val states = collectInto(retryableRequest(MutableSharedFlow()) { Result.success("ok") })

            assertThat(states.receive(), `is`(RequestState.Loading))
            assertThat(states.receive(), `is`(RequestState.Success("ok")))
            // Success is terminal: the flow completes instead of waiting for retries.
            assertThat(states.receiveCatching().isClosed, `is`(true))
        }

    @Test
    fun `retryableRequest should forward ApiException unchanged`() =
        runBlocking {
            val error = ApiException.createDefault("boom")
            val states = collectInto(retryableRequest(MutableSharedFlow()) { Result.failure<String>(error) })

            states.receive()
            val state = states.receive()
            assertThat((state as RequestState.Error).throwable, sameInstance(error))
            coroutineContext.cancelChildren()
        }

    @Test
    fun `retryableRequest should wrap non-ApiException failure`() =
        runBlocking {
            val states = collectInto(retryableRequest(MutableSharedFlow()) { Result.failure<String>(IOException("io")) })

            states.receive()
            val state = states.receive()
            assertThat(state, instanceOf(RequestState.Error::class.java))
            assertThat((state as RequestState.Error).throwable.message, `is`("io"))
            coroutineContext.cancelChildren()
        }

    @Test
    fun `retryableRequest should reload after retry from Error`() =
        runBlocking {
            val retries = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
            val results = ArrayDeque(listOf(Result.failure<String>(IOException("io")), Result.success("ok")))
            val states = collectInto(retryableRequest(retries) { results.removeFirst() })

            assertThat(states.receive(), `is`(RequestState.Loading))
            assertThat(states.receive(), instanceOf(RequestState.Error::class.java))

            retries.subscriptionCount.first { it > 0 }
            retries.emit(Unit)

            assertThat(states.receive(), `is`(RequestState.Loading))
            assertThat(states.receive(), `is`(RequestState.Success("ok")))
            assertThat(states.receiveCatching().isClosed, `is`(true))
        }

    @Test
    fun `retryableRequest should ignore retry while Loading`() =
        runBlocking {
            val retries = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
            val gate = CompletableDeferred<Result<String>>()
            var fetchCount = 0
            val states =
                collectInto(
                    retryableRequest(retries) {
                        fetchCount++
                        gate.await()
                    },
                )

            assertThat(states.receive(), `is`(RequestState.Loading))
            // Not in Error yet: nobody listens for retries, so this one is dropped.
            retries.tryEmit(Unit)
            gate.complete(Result.failure(IOException("io")))

            assertThat(states.receive(), instanceOf(RequestState.Error::class.java))
            retries.subscriptionCount.first { it > 0 }
            assertThat(fetchCount, `is`(1))
            coroutineContext.cancelChildren()
        }

    private fun <T> CoroutineScope.collectInto(flow: Flow<T>): Channel<T> {
        val channel = Channel<T>(Channel.UNLIMITED)
        launch {
            flow.collect { channel.send(it) }
            channel.close()
        }
        return channel
    }
}
