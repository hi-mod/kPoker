package com.aaronchancey.poker.config

import org.koin.core.component.KoinComponent
import org.koin.core.component.inject

/**
 * Android runtime configuration supplied by the application module through Koin.
 *
 * The application module knows its own debug state and the host address for a
 * development build. It provides this type so that [AppConfig] does not depend
 * on a generated `BuildConfig` class.
 *
 * @property isProduction True for a release build.
 * @property serverHost The host address for a development build.
 */
data class AndroidAppEnv(
    val isProduction: Boolean,
    val serverHost: String,
)

actual object AppConfig : KoinComponent {
    private val env: AndroidAppEnv by inject()

    actual val isProduction: Boolean
        get() = env.isProduction

    private val serverHost: String
        get() = env.serverHost

    actual val baseUrl: String
        get() = if (isProduction) PRODUCTION_URL else "http://$serverHost:8080"

    actual val wsHost: String
        get() = if (isProduction) PRODUCTION_HOST else serverHost

    actual val wsPort: Int
        get() = if (isProduction) 443 else 8080
}

private const val PRODUCTION_HOST = "poker-server-824217504292.us-east1.run.app"
private const val PRODUCTION_URL = "https://$PRODUCTION_HOST"
