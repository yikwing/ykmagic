package com.yikwing.extension.util

import org.hamcrest.CoreMatchers.`is`
import org.hamcrest.MatcherAssert.assertThat
import org.junit.After
import org.junit.Before
import org.junit.Test
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TestTimeSource

class SessionManagerTest {
    @Before
    fun setup() {
        SessionManager.resetSession()
    }

    @After
    fun teardown() {
        SessionManager.resetSession()
    }

    @Test
    fun `inactive session should report false and zero duration`() {
        assertThat(SessionManager.isActive, `is`(false))
        assertThat(SessionManager.getSessionDuration(), `is`(Duration.ZERO))
    }

    @Test
    fun `active session should measure elapsed duration monotonically`() {
        val timeSource = TestTimeSource()
        SessionManager.startSession(timeSource)

        assertThat(SessionManager.isActive, `is`(true))
        timeSource += 15.seconds
        assertThat(SessionManager.getSessionDuration(), `is`(15.seconds))
    }

    @Test
    fun `restarting session should reset start mark`() {
        val timeSource = TestTimeSource()
        SessionManager.startSession(timeSource)
        timeSource += 10.seconds
        SessionManager.startSession(timeSource)
        timeSource += 3.seconds

        assertThat(SessionManager.getSessionDuration(), `is`(3.seconds))
    }

    @Test
    fun `resetSession should clear active state and duration`() {
        val timeSource = TestTimeSource()
        SessionManager.startSession(timeSource)
        timeSource += 5.seconds

        SessionManager.resetSession()

        assertThat(SessionManager.isActive, `is`(false))
        assertThat(SessionManager.getSessionDuration(), `is`(Duration.ZERO))
    }
}
