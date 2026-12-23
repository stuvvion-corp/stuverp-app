package org.stuvvion.stuverp.features.observability

import kotlinx.serialization.Serializable

/** Contratos de `/api/v1/observability`. `route` es siempre el patrón, nunca la ruta real. */
@Serializable
class ErpOverview(val totals: RequestTotals, val previous: RequestTotals, val routes: List<RouteStats> = emptyList())

/** [users]: personas distintas que usaron el ERP. */
@Serializable class RequestTotals(val requests: Long, val errors4xx: Long, val errors5xx: Long, val users: Long, val p50Ms: Long, val p95Ms: Long)
@Serializable class RouteStats(val method: String, val route: String, val requests: Long, val errors4xx: Long, val errors5xx: Long, val p95Ms: Long)

@Serializable
class RequestLog(
    val id: Long, val requestId: String, val method: String, val route: String, val status: Int, val durationMs: Long, val createdAt: String,
)

@Serializable class RequestPage(val items: List<RequestLog> = emptyList(), val nextBefore: Long? = null)
