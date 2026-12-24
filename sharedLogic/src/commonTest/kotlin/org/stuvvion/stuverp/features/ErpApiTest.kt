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

    @Test fun legalEntityHeaderIsOptIn() = runTest {
        val seen = mutableListOf<String?>()
        val scope = org.stuvvion.stuverp.core.http.LegalEntityScope()
        val api = ErpApi(mockClient { req -> seen += req.headers["X-Legal-Entity"]; respond("[]", HttpStatusCode.OK, json) }
            .config { install(org.stuvvion.stuverp.core.http.legalEntityPlugin(scope)) })
        api.legalEntities(); scope.id = "e1"; api.legalEntities()
        assertEquals(listOf(null, "e1"), seen)
    }

    @Test fun comparedQuotesDecodeBackendShape() = runTest {
        var path = ""
        val api = ErpApi(mockClient { req -> path = req.url.encodedPath
            respond("""[{"quote":{"id":"q","requisitionId":"r","supplierId":"s","reference":"C1","deliveryDays":2,"validUntil":"2026-12-31","lines":[{"lineNo":1,"unitCost":4.0000}]},"total":12.00,"expired":false,"cheapest":true}]""", HttpStatusCode.OK, json) })
        val rows = assertIs<ApiResult.Success<List<org.stuvvion.stuverp.features.erp.ComparedQuote>>>(api.supplierQuotes("r")).value
        assertEquals("/api/v1/purchasing/requisitions/r/quotes", path); assertEquals("12.00", rows.single().total); assertTrue(rows.single().cheapest)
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

    // Respuestas reales del backend (prueba de extremo a extremo de stuverp): si el contrato cambia, estas pruebas deben actualizarse.
    @Test fun decodesBackendResponses() = runTest {
        val bodies = mapOf(
            "/api/v1/inventory/valuation" to """{"lines":[{"item":{"id":"75d13774-73e5-431b-9dba-fbcc8882f2c6","tenantId":"fe2c4768-ad94-4ce5-bc54-b9821729bbb8","sku":"A1","name":"Articulo","unit":"UN","minStock":5.000,"active":true},"warehouse":{"id":"2e7349be-a858-4736-ad18-6334d2e8ce69","tenantId":"fe2c4768-ad94-4ce5-bc54-b9821729bbb8","code":"B1","name":"Bodega","active":true},"quantity":0.000,"avgCost":0.0000,"value":0.00,"belowMinimum":true},{"item":{"id":"4724e1eb-a90a-40dc-8a1d-3565f4f6d215","tenantId":"fe2c4768-ad94-4ce5-bc54-b9821729bbb8","sku":"F1","name":"Terminado","unit":"UN","minStock":0.000,"active":true},"warehouse":{"id":"2e7349be-a858-4736-ad18-6334d2e8ce69","tenantId":"fe2c4768-ad94-4ce5-bc54-b9821729bbb8","code":"B1","name":"Bodega","active":true},"quantity":1.000,"avgCost":10.0000,"value":10.00,"belowMinimum":false}],"totalValue":10.00}""",
            "/api/v1/command-center" to """{"date":"2026-12-23","month":{"revenue":80.00,"expenses":30.00,"netIncome":50.00},"receivables":{"total":89.00,"overdue":0.00},"payables":{"total":0,"overdue":0},"inventoryValue":10.00,"tasks":[{"code":"PO_DRAFT","title":"Órdenes de compra por aprobar","count":1,"capped":false,"path":"/api/v1/purchasing/orders?status=DRAFT"},{"code":"LOW_STOCK","title":"Existencias bajo el mínimo","count":1,"capped":false,"path":"/api/v1/inventory/stock/low"}]}""",
            "/api/v1/sales/orders" to """[{"id":"30d78f4a-25ce-4a1c-921b-9e0f0dde1619","tenantId":"fe2c4768-ad94-4ce5-bc54-b9821729bbb8","number":1,"customerId":"53e97bf2-4d44-40cd-a957-372547374187","date":"2026-12-23","validUntil":"2027-01-02","status":"DELIVERED","createdBy":"1e44a679-9e2b-40c5-8d5e-7864b45032b1","invoiceId":"13592ea2-eaf8-487f-9401-1bc2d4f25d72","lines":[{"lineNo":1,"itemId":"75d13774-73e5-431b-9dba-fbcc8882f2c6","quantity":8.000,"unitPrice":12.5000,"discountPct":0.00,"vatRate":15.00,"deliveredQty":8.000,"net":100.00,"pending":0.000}],"subtotal":100.00,"tax":15.00,"total":115.00}]""",
            "/api/v1/manufacturing/orders" to """[{"id":"253625c9-57ba-4da3-ae37-09f65e04fd48","tenantId":"fe2c4768-ad94-4ce5-bc54-b9821729bbb8","number":1,"bomId":"58a8bff0-a568-47fe-8d0e-7e1cfa4107da","itemId":"4724e1eb-a90a-40dc-8a1d-3565f4f6d215","quantity":1.000,"produced":1.000,"dueDate":"2026-12-23","status":"DONE","createdBy":"1e44a679-9e2b-40c5-8d5e-7864b45032b1","lines":[{"itemId":"75d13774-73e5-431b-9dba-fbcc8882f2c6","required":2.000,"consumed":2.000,"pending":0.000}]}]""",
        )
        val api = ErpApi(mockClient { respond(bodies.getValue(it.url.encodedPath), HttpStatusCode.OK, json) })
        val v = assertIs<ApiResult.Success<org.stuvvion.stuverp.features.erp.Valuation>>(api.valuation()).value
        assertEquals("10.00", v.totalValue); assertEquals("A1", v.lines.first().item.sku)
        val c = assertIs<ApiResult.Success<org.stuvvion.stuverp.features.erp.CommandCenter>>(api.commandCenter()).value
        assertEquals("89.00", c.receivables?.total); assertTrue(c.tasks.any { it.code == "LOW_STOCK" })
        val o = assertIs<ApiResult.Success<List<org.stuvvion.stuverp.features.erp.SalesOrder>>>(api.salesOrders()).value.single()
        assertEquals("115.00", o.total); assertEquals("DELIVERED", o.status)
        assertEquals("DONE", assertIs<ApiResult.Success<List<org.stuvvion.stuverp.features.erp.ProductionOrder>>>(api.productionOrders()).value.single().status)
    }
}
