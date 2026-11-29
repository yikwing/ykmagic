package com.yikwing.extension.util

import kotlin.time.Duration
import kotlin.time.TimeMark
import kotlin.time.TimeSource

/**
 * App 级会话管理器，记录会话的开始时间并计算已用时长。
 *
 * 使用单调时钟 [TimeSource.Monotonic] 计算耗时，避免系统时间校时或手动修改导致时长跳变或为负；
 * 使用 `@Volatile` 保证跨线程可见性。
 *
 * 作为 App 全局单例使用：整个进程生命周期内只有一个会话时钟。如需多会话（例如
 * 按业务流程计时），请自行构建独立的计时器，不要复用此对象。
 */
object SessionManager {
    @Volatile
    private var sessionStart: TimeMark? = null

    /** 会话是否已启动（即 [startSession] 已被调用且尚未 [resetSession]）。 */
    val isActive: Boolean get() = sessionStart != null

    /**
     * 记录当前时刻为会话起点；若会话已在运行，则以新时刻覆盖。
     *
     * @param timeSource 计时源，默认 [TimeSource.Monotonic]；测试时可注入 `TestTimeSource`。
     */
    fun startSession(timeSource: TimeSource = TimeSource.Monotonic) {
        sessionStart = timeSource.markNow()
    }

    /** 返回自会话启动至今的时长；会话未启动时返回 [Duration.ZERO]。 */
    fun getSessionDuration(): Duration = sessionStart?.elapsedNow() ?: Duration.ZERO

    /** 重置会话，使 [isActive] 变为 false。 */
    fun resetSession() {
        sessionStart = null
    }
}
