package com.aaronchancey.poker

import android.app.Application
import android.content.pm.ApplicationInfo
import com.aaronchancey.poker.config.AndroidAppEnv
import com.aaronchancey.poker.di.androidModule
import com.aaronchancey.poker.di.appModule
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin
import org.koin.dsl.module

class PokerApplication : Application() {
    override fun onCreate() {
        super.onCreate()

        val isDebuggable = (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0

        startKoin {
            androidContext(this@PokerApplication)
            modules(
                appModule,
                androidModule,
                module {
                    single {
                        AndroidAppEnv(
                            isProduction = !isDebuggable,
                            serverHost = DEFAULT_SERVER_HOST,
                        )
                    }
                },
            )
        }
    }

    private companion object {
        // Loopback address that an Android emulator uses to reach the host machine.
        const val DEFAULT_SERVER_HOST = "10.0.2.2"
    }
}
