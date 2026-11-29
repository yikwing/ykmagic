package com.yikwing.extension.network

import android.net.NetworkCapabilities
import io.mockk.every
import io.mockk.mockk
import org.hamcrest.CoreMatchers.`is`
import org.hamcrest.MatcherAssert.assertThat
import org.junit.Test

/**
 * NetworkState 状态机 + networkStateOf 映射单元测试
 *
 * NetworkState 只有 Disconnected / Connected(type) 两种合法状态,
 * 不再能表示 "已连接但类型为 NONE" 这类自相矛盾的组合。
 */
class NetworkStateTest {
    // ==================== NetworkState 不变量 ====================

    @Test
    fun `Disconnected should report not connected and NONE`() {
        assertThat(NetworkState.Disconnected.isConnected, `is`(false))
        assertThat(NetworkState.Disconnected.type, `is`(NetworkType.NONE))
    }

    @Test
    fun `Connected should report connected and its type`() {
        val state = NetworkState.Connected(NetworkType.WIFI)
        assertThat(state.isConnected, `is`(true))
        assertThat(state.type, `is`(NetworkType.WIFI))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `Connected with NONE should be rejected`() {
        NetworkState.Connected(NetworkType.NONE)
    }

    // ==================== networkStateOf ====================

    @Test
    fun `unvalidated network should be Disconnected`() {
        val caps = capabilities(validated = false, NetworkCapabilities.TRANSPORT_WIFI)
        assertThat(networkStateOf(caps), `is`(NetworkState.Disconnected))
    }

    @Test
    fun `validated wifi should be Connected WIFI`() {
        val caps = capabilities(validated = true, NetworkCapabilities.TRANSPORT_WIFI)
        assertThat(networkStateOf(caps), `is`(NetworkState.Connected(NetworkType.WIFI)))
    }

    @Test
    fun `wifi should win over vpn`() {
        val caps =
            capabilities(validated = true, NetworkCapabilities.TRANSPORT_VPN, NetworkCapabilities.TRANSPORT_WIFI)
        assertThat(networkStateOf(caps), `is`(NetworkState.Connected(NetworkType.WIFI)))
    }

    @Test
    fun `pure vpn should be Connected VPN`() {
        val caps = capabilities(validated = true, NetworkCapabilities.TRANSPORT_VPN)
        assertThat(networkStateOf(caps), `is`(NetworkState.Connected(NetworkType.VPN)))
    }

    @Test
    fun `validated unknown transport should be Connected OTHER not NONE`() {
        // e.g. Bluetooth tethering: real internet access, previously reported as connected + NONE.
        val caps = capabilities(validated = true, NetworkCapabilities.TRANSPORT_BLUETOOTH)
        assertThat(networkStateOf(caps), `is`(NetworkState.Connected(NetworkType.OTHER)))
    }

    private fun capabilities(
        validated: Boolean,
        vararg transports: Int,
    ): NetworkCapabilities =
        mockk {
            every { hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) } returns validated
            every { hasTransport(any()) } answers { firstArg<Int>() in transports }
        }
}
