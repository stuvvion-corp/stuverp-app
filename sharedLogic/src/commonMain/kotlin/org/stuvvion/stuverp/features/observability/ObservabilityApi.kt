package org.stuvvion.stuverp.features.observability

import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import org.stuvvion.stuverp.core.http.ApiResult
import org.stuvvion.stuverp.core.http.callApi

/** Uso y errores del ERP por organización (solo OWNER). `period`: `24h`, `7d` o `30d`. */
class ObservabilityApi(private val http: HttpClient) {
    suspend fun overview(period: String): ApiResult<ErpOverview> = http.callApi { get("$BASE/overview") { parameter("period", period) } }

    /** De más nueva a más antigua; [before] es el `nextBefore` de la página anterior. [minStatus]: 0 todas, 400 con error, 500 error del servidor. */
    suspend fun requests(period: String, minStatus: Int, before: Long? = null): ApiResult<RequestPage> = http.callApi {
        get("$BASE/requests") { parameter("period", period); parameter("minStatus", minStatus); parameter("before", before) }
    }

    private companion object { const val BASE = "api/v1/observability" }
}
