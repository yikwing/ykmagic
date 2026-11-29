package com.yikwing.extension.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import org.koin.core.annotation.Singleton

/**
 * 网络连接类型
 */
enum class NetworkType {
    /** WiFi 网络 */
    WIFI,

    /** 移动数据网络 */
    CELLULAR,

    /** 以太网 */
    ETHERNET,

    /** VPN 网络 */
    VPN,

    /** 已连接，但传输类型不在上述之列（如蓝牙共享、USB、卫星） */
    OTHER,

    /** 无网络连接 */
    NONE,
}

/**
 * 网络状态：只有 [Disconnected] 与 [Connected] 两种合法状态。
 *
 * 用 sealed 而非 `(isConnected, type)` 两个独立字段，避免出现"已连接但类型为 NONE"
 * 或"未连接但类型为 WIFI"之类自相矛盾的组合。[isConnected] / [type] 保留为便捷访问。
 */
sealed interface NetworkState {
    /** 是否已连接（且经系统验证可访问互联网） */
    val isConnected: Boolean

    /** 网络类型；[Disconnected] 时恒为 [NetworkType.NONE] */
    val type: NetworkType

    /** 无可用（已验证）网络 */
    data object Disconnected : NetworkState {
        override val isConnected: Boolean get() = false
        override val type: NetworkType get() = NetworkType.NONE
    }

    /**
     * 已连接。
     *
     * @throws IllegalArgumentException 当 [type] 为 [NetworkType.NONE]（无网络请用 [Disconnected]）
     */
    data class Connected(
        override val type: NetworkType,
    ) : NetworkState {
        init {
            require(type != NetworkType.NONE) { "Connected requires a real transport; use Disconnected instead" }
        }

        override val isConnected: Boolean get() = true
    }
}

/**
 * 网络连接管理器
 *
 * 使用 Flow 提供响应式的网络状态监听，支持 Compose 和协程。
 *
 * ## 特性
 * - 使用 StateFlow 暴露网络状态，支持 Compose collectAsState
 * - 提供一次性查询 API
 * - 支持 VPN 检测（独立于底层网络类型）
 * - 线程安全（Koin 单例）
 * - 生命周期与 Application 相同；如需显式销毁可调用 [release]
 *
 * ## 使用示例
 *
 * ### Koin 注入
 * ```kotlin
 * // 在 ViewModel 中
 * @KoinViewModel
 * class MyViewModel(
 *     private val netConnectManager: NetConnectManager
 * ) : ViewModel()
 *
 * // 在其他类中
 * class MyRepository(
 *     private val netConnectManager: NetConnectManager
 * )
 * ```
 *
 * ### Compose 中使用
 * ```kotlin
 * val networkState by netConnectManager.networkState.collectAsStateWithLifecycle()
 *
 * when (val state = networkState) {
 *     is NetworkState.Connected -> Text("已连接: ${state.type}")
 *     NetworkState.Disconnected -> Text("无网络连接")
 * }
 * ```
 *
 * ### 协程中使用
 * ```kotlin
 * // 监听网络状态变化
 * lifecycleScope.launch {
 *     repeatOnLifecycle(Lifecycle.State.STARTED) {
 *         netConnectManager.networkState.collect { state ->
 *             Log.d("Network", "Connected: ${state.isConnected}, Type: ${state.type}")
 *         }
 *     }
 * }
 *
 * // 仅监听连接状态
 * netConnectManager.isConnected.collect { connected ->
 *     if (connected) loadData()
 * }
 *
 * // 仅监听网络类型
 * netConnectManager.networkType.collect { type ->
 *     when (type) {
 *         NetworkType.WIFI -> enableHighQuality()
 *         NetworkType.CELLULAR -> enableDataSaver()
 *         NetworkType.VPN -> handleVpnConnection()
 *         NetworkType.ETHERNET, NetworkType.OTHER -> enableHighQuality()
 *         NetworkType.NONE -> showOffline()
 *     }
 * }
 * ```
 *
 * ### 一次性查询
 * ```kotlin
 * if (netConnectManager.isCurrentlyConnected) {
 *     // 执行网络操作
 * }
 *
 * when (netConnectManager.currentNetworkType) {
 *     NetworkType.WIFI -> // WiFi 网络
 *     NetworkType.CELLULAR -> // 移动网络
 *     NetworkType.VPN -> // 纯 VPN 网络
 *     else -> // 无网络
 * }
 *
 * // 检测 VPN 是否激活（即使底层是 WiFi 或移动网络）
 * if (netConnectManager.isVpnActive) {
 *     // VPN 已激活，可能同时有 WiFi/Cellular 底层连接
 * }
 * ```
 */
@Singleton
class NetConnectManager(
    context: Context,
) {
    private val connectivityManager: ConnectivityManager =
        context.applicationContext.getSystemService(ConnectivityManager::class.java)

    private val _networkState = MutableStateFlow<NetworkState>(NetworkState.Disconnected)

    /** 网络状态 StateFlow，包含连接状态和网络类型 */
    val networkState: StateFlow<NetworkState> = _networkState.asStateFlow()

    /** 是否已连接网络的 Flow */
    val isConnected: Flow<Boolean> = networkState.map { it.isConnected }.distinctUntilChanged()

    /** 网络类型的 Flow */
    val networkType: Flow<NetworkType> = networkState.map { it.type }.distinctUntilChanged()

    /** 一次性查询：当前是否已连接网络 */
    val isCurrentlyConnected: Boolean get() = networkState.value.isConnected

    /** 一次性查询：当前网络类型 */
    val currentNetworkType: NetworkType get() = networkState.value.type

    /** 一次性查询：VPN 是否激活（无论底层网络类型） */
    val isVpnActive: Boolean
        get() =
            connectivityManager.activeNetwork?.let {
                connectivityManager
                    .getNetworkCapabilities(it)
                    ?.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
            } ?: false

    private val networkCallback =
        object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                // 网络可用时，等待 onCapabilitiesChanged 获取详细信息
            }

            override fun onLost(network: Network) {
                _networkState.value = queryCurrentNetworkState()
            }

            override fun onCapabilitiesChanged(
                network: Network,
                capabilities: NetworkCapabilities,
            ) {
                _networkState.value = networkStateOf(capabilities)
            }
        }

    init {
        // 先同步读取一次当前网络状态，避免 registerDefaultNetworkCallback 首次异步回调前误判为 Disconnected
        _networkState.value = queryCurrentNetworkState()
        connectivityManager.registerDefaultNetworkCallback(networkCallback)
    }

    // ==================== Private ====================

    private fun queryCurrentNetworkState(): NetworkState {
        val network = connectivityManager.activeNetwork ?: return NetworkState.Disconnected
        val capabilities =
            connectivityManager.getNetworkCapabilities(network) ?: return NetworkState.Disconnected
        return networkStateOf(capabilities)
    }

    /**
     * 解注册 [NetworkCallback] 并释放监听资源。
     *
     * 作为 Koin `@Singleton` 通常由容器管理生命周期，无需手动调用；仅当你在运行时
     * 需要销毁此实例（例如在测试中或自行管理的场景）才需显式调用。
     */
    fun release() {
        connectivityManager.unregisterNetworkCallback(networkCallback)
    }
}

/** Maps system capabilities to [NetworkState]. Pure, so it is unit-testable with a mocked [NetworkCapabilities]. */
internal fun networkStateOf(capabilities: NetworkCapabilities): NetworkState {
    // NET_CAPABILITY_VALIDATED 确保网络有实际的互联网连接，而不仅仅是连接到路由器/门户
    if (!capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) {
        return NetworkState.Disconnected
    }

    // 优先级: WiFi > Cellular > Ethernet > VPN；其余已验证传输归为 OTHER（此前误报为 NONE）
    val type =
        when {
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> NetworkType.WIFI
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> NetworkType.CELLULAR
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> NetworkType.ETHERNET
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> NetworkType.VPN
            else -> NetworkType.OTHER
        }

    return NetworkState.Connected(type)
}
