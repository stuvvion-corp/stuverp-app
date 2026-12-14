package org.stuvvion.stuverp

import android.app.Application
import org.stuvvion.stuverp.core.config.AppEnvironment
import org.stuvvion.stuverp.core.config.EnvironmentConfig
import org.stuvvion.stuverp.core.storage.AndroidSecureStorage
import org.stuvvion.stuverp.di.AppContainer

class ErpApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(
            config = EnvironmentConfig(
                environment = AppEnvironment.parse(BuildConfig.APP_ENV),
                authBaseUrl = BuildConfig.AUTH_BASE_URL,
                apiBaseUrl = BuildConfig.API_BASE_URL,
            ),
            secureStorage = AndroidSecureStorage(this),
        )
    }
}
