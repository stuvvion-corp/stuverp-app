package org.stuvvion.stuverp.features

import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import org.stuvvion.stuverp.core.http.ApiError
import org.stuvvion.stuverp.core.http.ApiResult
import org.stuvvion.stuverp.core.mockClient
import org.stuvvion.stuverp.features.erp.BudgetBody
import org.stuvvion.stuverp.features.erp.BudgetLineBody
import org.stuvvion.stuverp.features.erp.ErpApi

class ErpApiTest {
    private val json = headersOf(HttpHeaders.ContentType, "application/json")

    @Test fun trialBalanceKeepsDecimalsAsTextAndSendsRange() = runTest {
        var path = ""; var query = ""
        val api = ErpApi(mockClient { req ->
            path = req.url.encodedPath; query = req.url.encodedQuery
            respond("""{"from":null,"to":"2026-12-31","rows":[{"code":"1.1.1.02","name":"Bancos","type":"ASSET","debit":1500.00,"credit":0,"balance":1500.00}],
                "totalDebit":1500.00,"totalCredit":1500.00,"balanced":true}""", HttpStatusCode.OK, json)
        })
        val tb = assertIs<ApiResult.Success<org.stuvvion.stuverp.features.erp.TrialBalance>>(api.trialBalance("2026-12-31")).value
        assertEquals("/api/v1/gl/reports/trial-balance", path)
        assertEquals("to=2026-12-31", query)
        assertEquals("1500.00", tb.rows.single().balance); assertTrue(tb.balanced)
    }

    @Test fun cashFlowDecodesProjectionAndKeepsDisclaimer() = runTest {
        var query = ""
        val api = ErpApi(mockClient { req ->
            query = req.url.encodedQuery
            respond("""{"openingCash":1000.00,"months":[{"month":"2026-12","opening":1000.00,"inflows":150.00,"outflows":0.00,"closing":1150.00}],
                "overdueReceivables":50.00,"overduePayables":0.00,"disclaimer":"Proyección parcial"}""", HttpStatusCode.OK, json)
        })
        val cf = assertIs<ApiResult.Success<org.stuvvion.stuverp.features.erp.CashFlowProjection>>(api.cashFlow("2026-12", 3)).value
        assertTrue(query.contains("from=2026-12") && query.contains("months=3"))
        assertEquals("1150.00", cf.months.single().closing); assertTrue(cf.disclaimer.contains("parcial"))
    }

    @Test fun agingMergesCustomerAndSupplierRows() = runTest {
        val api = ErpApi(mockClient { respond("""[{"customerId":"c1","customer":"ACME","current":10.00,"d1to30":5.00,"d31to60":0,"d61to90":0,"over90":0,"total":15.00}]""", HttpStatusCode.OK, json) })
        val r = assertIs<ApiResult.Success<List<org.stuvvion.stuverp.features.erp.AgingRow>>>(api.receivablesAging("2026-12-22")).value.single()
        assertEquals("ACME", r.party); assertEquals("15.00", r.total)
    }

    @Test fun createBudgetPostsJsonBody() = runTest {
        var method: HttpMethod? = null; var path = ""; var body = ""
        val api = ErpApi(mockClient { req ->
            method = req.method; path = req.url.encodedPath; body = req.body.toByteArray().decodeToString()
            respond("""{"id":"b1","name":"P26","year":2026,"status":"DRAFT","createdBy":"u1"}""", HttpStatusCode.Created, json)
        })
        val r = api.createBudget(BudgetBody("P26", 2026, listOf(BudgetLineBody("4.1", 1, "1000.00"))))
        assertEquals(HttpMethod.Post, method); assertEquals("/api/v1/budgets", path)
        assertTrue(body.contains("\"accountCode\":\"4.1\"") && body.contains("\"amount\":\"1000.00\""))
        assertEquals("DRAFT", assertIs<ApiResult.Success<org.stuvvion.stuverp.features.erp.Budget>>(r).value.status)
    }

    @Test fun separationOfDutiesAndPermissionErrorsSurface() = runTest {
        val api = ErpApi(mockClient { req ->
            if (req.url.encodedPath.endsWith("/approve")) respond("""{"detail":"quien creó el presupuesto no puede aprobarlo","status":403}""", HttpStatusCode.Forbidden, headersOf(HttpHeaders.ContentType, "application/problem+json"))
            else respond("""{"detail":"Presupuesto no existe","status":404}""", HttpStatusCode.NotFound, headersOf(HttpHeaders.ContentType, "application/problem+json"))
        })
        val f = assertIs<ApiResult.Failure>(api.approveBudget("b 1")); assertIs<ApiError.Forbidden>(f.error); assertTrue(f.error.message.contains("no puede aprobarlo"))
        assertIs<ApiError.NotFound>(assertIs<ApiResult.Failure>(api.budgetLines("zz")).error)
    }

    @Test fun pathSegmentsAreEncoded() = runTest {
        var path = ""
        val api = ErpApi(mockClient { req -> path = req.url.encodedPath; respond("""{"id":"x","name":"n","year":2026,"status":"DRAFT","createdBy":"u"}""", HttpStatusCode.OK, json) })
        api.approveBudget("a/b c"); assertFalse(path.contains("a/b c")); assertTrue(path.contains("a%2Fb%20c"))
    }

    @Test fun myAccessOwnerCanEverythingOthersByPermission() = runTest {
        val api = ErpApi(mockClient { respond("""{"userId":"u","tenantId":"t","owner":false,"roles":["ACCOUNTANT"],"permissions":["GL_READ","BUD_WRITE"]}""", HttpStatusCode.OK, json) })
        val a = assertIs<ApiResult.Success<org.stuvvion.stuverp.features.erp.ErpAccess>>(api.myAccess()).value
        assertTrue(a.can("GL_READ")); assertFalse(a.can("BUD_APPROVE"))
        assertTrue(org.stuvvion.stuverp.features.erp.ErpAccess("u", "t", owner = true).can("BUD_APPROVE"))
    }
}
