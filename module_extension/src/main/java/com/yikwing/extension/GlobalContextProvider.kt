package com.yikwing.extension

import android.content.Context
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import androidx.annotation.ColorRes
import androidx.annotation.DrawableRes
import androidx.annotation.FontRes
import androidx.annotation.StringRes
import androidx.core.content.ContextCompat
import androidx.core.content.res.ResourcesCompat

/**
 * 全局上下文提供者 (Global Context Provider)
 *
 * 一般由 [ExtensionInitProvider] 在主线程自动初始化；若手动接入，请在
 * [android.app.Application.onCreate] 中调用 `GlobalContextProvider.initialize(this)`。
 *
 * 使用 `@Volatile` + DCL 保证跨线程访问时不会读到半初始化状态。
 */
object GlobalContextProvider {
    @Volatile
    private var _appContext: Context? = null

    /**
     * 获取 Application Context。
     * @throws IllegalStateException 如果尚未调用 [initialize]。
     */
    val appContext: Context
        get() = _appContext ?: error(
            "GlobalContextProvider 尚未初始化。请在 Application 的 onCreate() 中调用 initialize(this)。",
        )

    @JvmStatic
    fun initialize(context: Context) {
        if (_appContext != null) return
        synchronized(this) {
            if (_appContext == null) {
                _appContext = context.applicationContext
            }
        }
    }
}

/**
 * 通过资源 ID 获取 Drawable (可空)。如果找不到，返回 null。
 *
 * 注意：底层使用 `applicationContext`，不会感知 Activity 主题、深色模式与动态配色；
 * UI 层请优先使用 Compose `painterResource` 或通过 Activity `Context` 获取。
 */
@Deprecated("使用 applicationContext 会绕过 Activity 主题与深色模式，UI 层请优先使用 Context/Compose 资源 API")
fun @receiver:DrawableRes Int.asDrawableOrNull(): Drawable? = ContextCompat.getDrawable(GlobalContextProvider.appContext, this)

/**
 * 通过资源 ID 获取颜色值。
 *
 * 注意：底层使用 `applicationContext`，不会感知 Activity 主题、深色模式与动态配色。
 */
@Deprecated("使用 applicationContext 会绕过 Activity 主题与深色模式，UI 层请优先使用 Context/Compose colorResource")
fun @receiver:ColorRes Int.asColor(): Int = ContextCompat.getColor(GlobalContextProvider.appContext, this)

/**
 * 通过资源 ID 获取 Typeface/字体 (可空)。如果找不到，返回 null。
 */
@Deprecated("建议通过 DI 注入 Context 或在 Compose 中使用 FontFamily，避免依赖全局静态 Context")
fun @receiver:FontRes Int.asTypefaceOrNull(): Typeface? = ResourcesCompat.getFont(GlobalContextProvider.appContext, this)

/**
 * 通过资源 ID 获取字符串。
 *
 * 注意：底层使用 `applicationContext`，在 Per-App Language 或局部 Configuration 覆盖场景下可能与界面语言不一致。
 */
@Deprecated("使用 applicationContext 可能绕过应用内多语言/主题配置，UI 层请优先使用 stringResource 或注入 Context")
fun @receiver:StringRes Int.asString(): String = GlobalContextProvider.appContext.getString(this)

/**
 * 通过资源 ID 获取格式化的字符串。
 */
@Deprecated("使用 applicationContext 可能绕过应用内多语言/主题配置，UI 层请优先使用 stringResource 或注入 Context")
fun @receiver:StringRes Int.asString(vararg formatArgs: Any): String = GlobalContextProvider.appContext.getString(this, *formatArgs)
