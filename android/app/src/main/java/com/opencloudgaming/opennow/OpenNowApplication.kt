package com.opencloudgaming.opennow

import android.app.Application
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.util.Log
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.memoryCacheMaxSizePercentWhileInBackground
import coil3.disk.DiskCache
import coil3.disk.directory
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.request.crossfade
import okhttp3.OkHttp
import okio.Path.Companion.toOkioPath
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class OpenNowApplication : Application(), SingletonImageLoader.Factory, androidx.work.Configuration.Provider {
    // WorkManager.getInstance(context) performs on-demand initialization with
    // the same defaults, including cold starts by Android's job scheduler.
    override val workManagerConfiguration: androidx.work.Configuration
        get() = androidx.work.Configuration.Builder().build()

    private val startupScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val startupDataReady = CompletableDeferred<Unit>()
    @Volatile private var artworkImageLoader: ImageLoader? = null
    internal val httpClient by lazy {
        // OkHttp's supported explicit initialization path. Set the application
        // context before the first client, including a background-only launch.
        OkHttp.initialize(this)
        defaultHttpClient()
    }
    internal val serverInfoRepository by lazy { GfnServerInfoRepository(httpClient) }
    internal val authStore by lazy { AuthStore(this) }
    internal val settingsStore by lazy { SettingsStore(this) }
    internal val authRepository by lazy { GfnAuthRepository(this, authStore, httpClient) }
    internal val localTvConnector by lazy { LocalTvConnector() }
    internal val streamWakeLease = StreamWakeLease()
    internal val performanceHistory by lazy { PerformanceHistoryStore(this) }
    private val historyWriter = Dispatchers.IO.limitedParallelism(1)

    internal fun savePerformance(record: SessionPerformance) {
        startupScope.launch(historyWriter) {
            try { performanceHistory.save(record) }
            catch (error: Exception) { Log.w(OPENNOW_DEBUG_LOG_TAG, "Could not save session performance", error) }
        }
    }

    internal val diagnosticHistoryStore by lazy { DiagnosticHistoryStore(filesDir) }
    internal val streamDiagnosticCheckpointStore by lazy {
        StreamDiagnosticCheckpointStore(filesDir.resolve("diagnostic-history"))
    }
    internal val javaCrashDiagnostics by lazy { JavaCrashDiagnostics(filesDir.resolve("diagnostic-history")) }

    override fun onCreate() {
        super.onCreate()
        val androidCrashHandler = Thread.getDefaultUncaughtExceptionHandler()
            ?: Thread.UncaughtExceptionHandler { _, _ ->
                android.os.Process.killProcess(android.os.Process.myPid())
                kotlin.system.exitProcess(10)
            }
        Thread.setDefaultUncaughtExceptionHandler(
            javaCrashDiagnostics.handler(androidCrashHandler, BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE),
        )
        startupScope.launch {
            // Rotate before the ViewModel can save this run's first snapshot.
            // This can read and decompress the entire previous diagnostic log.
            javaCrashDiagnostics.loadPrevious()
            runCatching { diagnosticHistoryStore.beginAppRun() }
                .onFailure { error ->
                    Log.w(OPENNOW_DEBUG_LOG_TAG, "Could not rotate diagnostic history", error)
                }
            runCatching { streamDiagnosticCheckpointStore.beginAppRun() }
                .onFailure { error ->
                    Log.w(OPENNOW_DEBUG_LOG_TAG, "Could not rotate stream checkpoint", error)
                }

            runCatching {
                settingsStore.settings.value.also {
                    // Warm secure auth and run its one-time migration on the same background path.
                    authStore.state.value
                }
            }
            startupDataReady.complete(Unit)
            if (isTelevisionDevice()) {
                delay(TV_BACKGROUND_SERVICE_START_DELAY_MS)
            }
            AndroidAuthRefreshScheduler.schedule(this@OpenNowApplication)
        }
    }

    /**
     * Coil's default loader builds its own OkHttp client, which means a second connection pool,
     * dispatcher and thread pool alongside the one the API already uses — and no shared TLS session
     * reuse with the CDN. Handing it [httpClient] collapses that back to one, and the caches below
     * are sized deliberately rather than left to a fraction of whatever the device reports.
     */
    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            .components {
                add(OkHttpNetworkFetcherFactory(callFactory = { httpClient }))
            }
            .memoryCache {
                // Poster art is re-shown constantly while scrolling a grid; this is the cache that
                // keeps a fling from re-decoding every bitmap it passes.
                MemoryCache.Builder()
                    .maxSizePercent(context, IMAGE_MEMORY_CACHE_FRACTION)
                    .build()
            }
            // TV processes can stay cached after the UI closes. Release decoded artwork as soon
            // as the UI is hidden so the system has more room to keep the process alive.
            .memoryCacheMaxSizePercentWhileInBackground(if (isTelevisionDevice()) 0.0 else 1.0)
            .diskCache {
                DiskCache.Builder()
                    .directory(cacheDir.resolve(IMAGE_DISK_CACHE_DIR).toOkioPath())
                    .maxSizeBytes(IMAGE_DISK_CACHE_BYTES)
                    .build()
            }
            // Keep visible artwork requestable during a fling, but bound the work behind it. The
            // old UI-side pause replaced every newly composed card with shimmer until scrolling
            // stopped. A small fetch pool and an even smaller decode pool protect low-end devices
            // without unmounting cached images as they move in and out of the Lazy grid window.
            // Mapping and cache-key creation precede fetching. Keep that work off the UI thread
            // too; fetcher/decoder dispatchers alone do not move Coil's interceptor chain.
            .interceptorCoroutineContext(Dispatchers.IO.limitedParallelism(IMAGE_FETCH_PARALLELISM))
            .fetcherCoroutineContext(Dispatchers.IO.limitedParallelism(IMAGE_FETCH_PARALLELISM))
            .decoderCoroutineContext(Dispatchers.IO.limitedParallelism(IMAGE_DECODE_PARALLELISM))
            // Artwork that is already in memory should appear instantly; a fade on every cell makes
            // a fast grid look slower than it is.
            .crossfade(false)
            .build()
            .also { artworkImageLoader = it }

    internal fun releaseCachedArtworkForStream() {
        artworkImageLoader?.memoryCache?.clear()
    }

    internal suspend fun awaitStartupData() = withContext(Dispatchers.IO) {
        // MainActivity can display its launch content while the shared HTTP
        // stack warms alongside settings. The ViewModel then gets a ready client.
        httpClient
        startupDataReady.await()
    }

    override fun onTerminate() {
        localTvConnector.close()
        super.onTerminate()
    }

    private fun isTelevisionDevice(): Boolean =
        packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK) ||
            resources.configuration.uiMode and Configuration.UI_MODE_TYPE_MASK == Configuration.UI_MODE_TYPE_TELEVISION

    private companion object {
        const val TV_BACKGROUND_SERVICE_START_DELAY_MS = 2_500L
        const val IMAGE_MEMORY_CACHE_FRACTION = 0.25
        const val IMAGE_DISK_CACHE_DIR = "image_cache"
        const val IMAGE_DISK_CACHE_BYTES = 256L * 1024 * 1024
        const val IMAGE_FETCH_PARALLELISM = 4
        const val IMAGE_DECODE_PARALLELISM = 2
    }
}
