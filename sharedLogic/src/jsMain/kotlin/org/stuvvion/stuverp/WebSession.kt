package org.stuvvion.stuverp

import kotlin.js.JsExport
import org.stuvvion.stuverp.core.config.AppEnvironment
import org.stuvvion.stuverp.core.config.EnvironmentConfig
import org.stuvvion.stuverp.core.storage.WebSessionStorage
import org.stuvvion.stuverp.di.AppContainer
import org.stuvvion.stuverp.facade.SessionFacade

/** Entry point for React. Tokens live in the tab's sessionStorage: a reload keeps the session, 30 min without activity ends it. */
@JsExport
fun createWebSession(authBaseUrl: String, apiBaseUrl: String, environment: String): SessionFacade = AppContainer(
    config = EnvironmentConfig(AppEnvironment.parse(environment), authBaseUrl, apiBaseUrl),
    secureStorage = WebSessionStorage(),
).facade
