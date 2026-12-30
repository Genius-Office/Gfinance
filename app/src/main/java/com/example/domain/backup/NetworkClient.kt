package com.example.domain.backup

import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/**
 * Shared singleton OkHttpClient factory so every network caller in GFinance reuses
 * a single Dispatcher thread pool and ConnectionPool instead of leaking per-instance pools.
 */
object NetworkClient {

    val shared: OkHttpClient by lazy {
        OkHttpClient.Builder().build()
    }

    fun newClient(
        connectTimeoutSec: Long = 20,
        readTimeoutSec: Long = 30,
        writeTimeoutSec: Long = 30
    ): OkHttpClient = shared.newBuilder()
        .connectTimeout(connectTimeoutSec, TimeUnit.SECONDS)
        .readTimeout(readTimeoutSec, TimeUnit.SECONDS)
        .writeTimeout(writeTimeoutSec, TimeUnit.SECONDS)
        .build()
}
