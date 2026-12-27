package com.revolgenx.anilib.common.data.repository

import android.os.SystemClock
import com.apollographql.apollo3.ApolloClient
import com.apollographql.apollo3.network.okHttpClient
import com.revolgenx.anilib.BuildConfig
import com.revolgenx.anilib.common.data.constant.Config
import com.revolgenx.anilib.common.data.store.AppPreferencesDataStore
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Response
import okhttp3.logging.HttpLoggingInterceptor

private object AniListRequestThrottle {
    private const val MIN_REQUEST_INTERVAL_MS = 2_200L
    private var lastRequestAt = 0L
    private var blockedUntil = 0L

    @Synchronized
    fun awaitTurn() {
        val now = SystemClock.elapsedRealtime()
        val intervalWait = MIN_REQUEST_INTERVAL_MS - (now - lastRequestAt)
        val cooldownWait = blockedUntil - now
        val waitMillis = maxOf(intervalWait, cooldownWait)
        if (waitMillis > 0) Thread.sleep(waitMillis)
        lastRequestAt = SystemClock.elapsedRealtime()
    }

    @Synchronized
    fun deferFor(waitMillis: Long) {
        blockedUntil = maxOf(
            blockedUntil,
            SystemClock.elapsedRealtime() + waitMillis
        )
    }
}

private class AniListRateLimitInterceptor : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request()
        AniListRequestThrottle.awaitTurn()
        val response = chain.proceed(request)
        if (response.code != 429) return response

        val retryAfter = response.header("Retry-After")
            ?.toLongOrNull()
            ?.times(1_000L)
        val resetDelay = response.header("X-RateLimit-Reset")
            ?.toLongOrNull()
            ?.let { it * 1_000L - System.currentTimeMillis() }
            ?.takeIf { it > 0L }
        val waitMillis = listOfNotNull(retryAfter, resetDelay)
            .maxOrNull()
            ?.coerceAtLeast(1_000L)
            ?: 60_000L

        AniListRequestThrottle.deferFor(waitMillis)
        response.close()
        AniListRequestThrottle.awaitTurn()
        return chain.proceed(request)
    }
}

object Apollo {
    fun provideApolloClient(appPreferencesDataStore: AppPreferencesDataStore): ApolloClient =
        ApolloClient.Builder()
            .okHttpClient(
                OkHttpClient.Builder().apply {
                    addInterceptor(AniListRateLimitInterceptor())
                    if (BuildConfig.DEBUG) {
                        addInterceptor(HttpLoggingInterceptor().apply {
                            level = HttpLoggingInterceptor.Level.BODY
                        })
                    }
                }
                    .addInterceptor {
                        it.proceed(it.request().let { req ->
                            val token = appPreferencesDataStore.token.get()
                            if (token != null) {
                                var tokenExpiresAt = appPreferencesDataStore.tokenExpiresAt.get()
                                if (tokenExpiresAt == null) {
                                    tokenExpiresAt = runBlocking {
                                        appPreferencesDataStore.setTokenExpiresAt(token)
                                        appPreferencesDataStore.tokenExpiresAt.get()!!
                                    }
                                }

                                if (tokenExpiresAt < System.currentTimeMillis()) {
                                    appPreferencesDataStore.tokenHasExpired.value = true
                                }

                                req.newBuilder()
                                    .addHeader(
                                        "Authorization",
                                        "Bearer $token"
                                    )
                                    .build()
                            } else req

                        })
                    }
                    .build())
            .serverUrl(Config.API_URL)
            .build()
}