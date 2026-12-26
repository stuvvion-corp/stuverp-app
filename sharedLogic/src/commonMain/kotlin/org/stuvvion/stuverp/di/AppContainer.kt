package org.stuvvion.stuverp.di

import org.stuvvion.stuverp.core.http.ApiResult
import org.stuvvion.stuverp.core.http.callApi
import io.ktor.client.request.get
import kotlinx.serialization.Serializable
import io.ktor.client.HttpClient
import org.stuvvion.stuverp.core.auth.AuthApi
import org.stuvvion.stuverp.core.auth.SessionManager
import org.stuvvion.stuverp.core.auth.TokenStore
import org.stuvvion.stuverp.core.config.EnvironmentConfig
import org.stuvvion.stuverp.core.http.LegalEntityScope
import org.stuvvion.stuverp.core.http.createApiHttpClient
import org.stuvvion.stuverp.core.http.createAuthHttpClient
import org.stuvvion.stuverp.core.storage.SecureStorage
import org.stuvvion.stuverp.core.time.nowMillis
import org.stuvvion.stuverp.facade.SessionFacade
import org.stuvvion.stuverp.features.hr.HrApi

/**
 * Manual composition (no DI framework): exportable to Swift/JS with no extra dependencies.
 * Each platform provides only a [SecureStorage].
 */
class AppContainer(
    val config: EnvironmentConfig,
    secureStorage: SecureStorage,
) {
    internal val now: () -> Long = ::nowMillis

    private val authHttp: HttpClient = createAuthHttpClient(config)

    val auth = AuthApi(config, authHttp)

    val session: SessionManager = SessionManager(auth = auth, tokenStore = TokenStore(secureStorage))

    val legalEntity = LegalEntityScope()

    /** Authenticated HTTP client for the ERP API. */
    val apiClient: HttpClient by lazy { createApiHttpClient(config, session, legalEntity) }

    /** RR. HH. */
    val hr: HrApi by lazy { HrApi(apiClient) }

    /** ERP financiero y logístico: contabilidad, bancos, inventario, compras, ventas, activos, presupuestos, impuestos. */
    val erp: org.stuvvion.stuverp.features.erp.ErpApi by lazy { org.stuvvion.stuverp.features.erp.ErpApi(apiClient) }

    /** Full sign-out: revokes the Management session and deletes local credentials. */
    suspend fun signOut() {
        session.signOut()
        legalEntity.id = null
    }

    /** Nombre de la organización para el selector de equipos; null si Management no responde. */
    suspend fun organizationName(): String? =
        (apiClient.callApi<TeamProfile> { get("${config.authBaseUrl}/api/v1/tenant/me") } as? ApiResult.Success)?.value?.organizationName

    /** Facade without advanced Kotlin types for SwiftUI and React. */
    val facade: SessionFacade by lazy { SessionFacade(this) }
}

@Serializable
private class TeamProfile(val organizationName: String? = null)
