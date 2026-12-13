package org.stuvvion.stuverp

import org.stuvvion.stuverp.core.config.AppEnvironment
import org.stuvvion.stuverp.core.config.EnvironmentConfig
import org.stuvvion.stuverp.core.storage.KeychainSecureStorage
import org.stuvvion.stuverp.di.AppContainer
import org.stuvvion.stuverp.facade.SessionFacade

/** Entry point for SwiftUI: `IosSessionKt.createIosSession(...)`. Tokens are stored in the Keychain. */
fun createIosSession(authBaseUrl: String, apiBaseUrl: String, environment: String): SessionFacade = AppContainer(
    config = EnvironmentConfig(AppEnvironment.parse(environment), authBaseUrl, apiBaseUrl),
    secureStorage = KeychainSecureStorage(),
).facade
