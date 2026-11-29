package com.yikwing.ykquickdev

import android.app.Application
import android.net.Uri
import android.util.Log
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.network.ktor3.KtorNetworkFetcherFactory
import coil3.request.crossfade
import coil3.util.Logger
import com.yikwing.extension.asColor
import com.yikwing.extension.image.compressImageFromUri
import com.yikwing.extension.io.copyAssetToCache
import com.yikwing.network.checkProxy
import com.yikwing.proxy.startup.AppInitializer
import com.yikwing.ykquickdev.di.AppModule
import com.yikwing.ykquickdev.di.AppNetworkModule
import com.yikwing.ykquickdev.task.ConfigInjectInitTask
import com.yikwing.ykquickdev.task.NetworkInitTask
import com.yikwing.ykquickdev.work.CleanCacheWork
import io.ktor.client.engine.HttpClientEngine
import org.koin.android.ext.android.get
import org.koin.android.ext.koin.androidContext
import org.koin.core.annotation.KoinApplication
import org.koin.plugin.module.dsl.startKoin
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.system.measureTimeMillis

@KoinApplication(modules = [AppModule::class])
class MainApplication :
    Application(),
    SingletonImageLoader.Factory {
    override fun onCreate() {
        super.onCreate()

        // 必须先于 startKoin：AppNetworkModule.provideBaseUrl() 读取 YkConfigManager.config，
        // 而后者未初始化时会抛异常。目前 single 是懒加载所以顺序颠倒也不会立即崩，
        // 但那是隐式契约——一旦模块改为 createdAtStart 或早期解析网络组件就会失败。
        initSetup()

        startKoin<MainApplication> {
            androidContext(this@MainApplication)
        }

        R.color.black.asColor()

        Log.i("checkProxy", checkProxy().toString())

        featureTest()

        scheduleCacheCleanup()
    }

    private fun scheduleCacheCleanup() {
        val constraints =
            Constraints
                .Builder()
                .setRequiresBatteryNotLow(true) // 仅在电量充足时执行
                .setRequiresCharging(true) // 仅在充电时执行，避免 setRequiresDeviceIdle 限制任务运行
                .build()

        val workRequest =
            PeriodicWorkRequestBuilder<CleanCacheWork>(
                1,
                TimeUnit.DAYS, // 每天执行一次
            ).setConstraints(constraints).build()

        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            "clear_cache_worker",
            ExistingPeriodicWorkPolicy.UPDATE, // 确保 Work 任务更新
            workRequest,
        )

        // 一次执行
        val workRequestOnce = OneTimeWorkRequestBuilder<CleanCacheWork>().build()
        WorkManager.getInstance(this).enqueue(workRequestOnce)
    }

    private fun featureTest() {
        testCompress()
    }

    private fun testCompress() {
        val fileName = "beautiful-girl-8080757.jpg"
        copyAssetToCache(this, fileName)
            .onSuccess { file ->
                Log.i("CopyAsset", "文件已成功复制到 cache 目录: ${file.absolutePath}")
                compressImageFromUri(
                    this,
                    Uri.fromFile(file),
                    File(this.cacheDir, "cache_uri_$fileName").path,
                    100,
                )
            }.onFailure { e ->
                Log.e("CopyAsset", "文件复制失败: ${e.message}")
            }
    }

    private fun initSetup() {
        val spendTime =
            measureTimeMillis {
                // 初始化SDK或者执行一些操作
                AppInitializer
                    .getInstance(this)
                    .addTask(ConfigInjectInitTask())
                    .addTask(NetworkInitTask())
                    .build(debug = true)
            }
        Log.i("initSetup", "spendTime: $spendTime")
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader
            .Builder(context)
            .crossfade(true)
            .components {
                add(
                    KtorNetworkFetcherFactory(
                        httpClient = {
                            AppNetworkModule.createImageHttpClient(get<HttpClientEngine>())
                        },
                    ),
                )
            }.apply {
                if (BuildConfig.DEBUG) {
                    logger(
                        object : Logger {
                            override var minLevel: Logger.Level = Logger.Level.Debug

                            override fun log(
                                tag: String,
                                level: Logger.Level,
                                message: String?,
                                throwable: Throwable?,
                            ) {
                                Log.i(tag, message.toString())
                            }
                        },
                    )
                }
            }.build()
}
