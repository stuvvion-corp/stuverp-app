package org.stuvvion.stuverp.features

import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import org.stuvvion.stuverp.core.http.ApiResult
import org.stuvvion.stuverp.core.mockClient
import org.stuvvion.stuverp.features.observability.ErpOverview
import org.stuvvion.stuverp.features.observability.ObservabilityApi
import org.stuvvion.stuverp.features.observability.RequestPage

class ObservabilityApiTest {
    private val json = headersOf(HttpHeaders.ContentType, "application/json")

    @Test
    fun readsTheOverviewOfThePeriod() = runTest {
        var url = ""
        val api = ObservabilityApi(mockClient { request ->
            url = request.url.toString()
            respond("""{"period":"7d","totals":{"requests":100,"errors4xx":4,"errors5xx":1,"users":7,"p50Ms":12,"p95Ms":90},"previous":{"requests":80,"errors4xx":0,"errors5xx":0,"users":6,"p50Ms":12,"p95Ms":90},"series":[],"routes":[{"method":"GET","route":"/api/v1/hr/employees/{id}","requests":9,"errors4xx":1,"errors5xx":0,"p95Ms":20}]}""", HttpStatusCode.OK, json)
        })
        val overview = assertIs<ApiResult.Success<ErpOverview>>(api.overview("7d")).value
        assertTrue(url.endsWith("api/v1/observability/overview?period=7d"), url)
        assertEquals(7, overview.totals.users)
        assertEquals(80, overview.previous.requests)
        assertEquals(1, overview.routes.single().errors4xx)
    }

    @Test
    fun pagesBackwardsAndOnlySendsTheFiltersInUse() = runTest {
        val urls = mutableListOf<String>()
        val api = ObservabilityApi(mockClient { request ->
            urls += request.url.toString()
            respond("""{"items":[{"id":9,"requestId":"r9","method":"GET","route":"/x/{id}","status":500,"durationMs":12,"createdAt":"2026-12-22T15:00:00Z"}],"nextBefore":9}""", HttpStatusCode.OK, json)
        })
        val first = assertIs<ApiResult.Success<RequestPage>>(api.requests("24h", 500)).value
        assertEquals(9, first.nextBefore)
        assertEquals(500, first.items.single().status)
        api.requests("24h", 500, first.nextBefore)
        assertTrue("minStatus=500" in urls[0], urls[0])
        assertFalse("before" in urls[0], urls[0])
        assertTrue("before=9" in urls[1], urls[1])
    }
}
