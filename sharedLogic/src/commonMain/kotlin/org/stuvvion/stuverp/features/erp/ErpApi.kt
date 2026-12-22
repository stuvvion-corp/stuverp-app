package org.stuvvion.stuverp.features.erp

import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.http.encodeURLPathPart
import org.stuvvion.stuverp.core.http.ApiResult
import org.stuvvion.stuverp.core.http.callApi

/**
 * ERP financiero y logístico (`/api/v1/...`). Rutas relativas a la base URL del ERP.
 * El backend aplica RBAC (roles ERP), aislamiento por tenant y segregación de funciones; el cliente solo oculta lo que no puede usarse.
 */
class ErpApi(private val http: HttpClient) {

    // ---- Accesos --------------------------------------------------------------------------------
    suspend fun myAccess(): ApiResult<ErpAccess> = http.callApi { get("api/v1/erp/access/me") }
    /** Rol → permisos. */
    suspend fun roles(): ApiResult<Map<String, List<String>>> = http.callApi { get("api/v1/erp/access/roles") }
    suspend fun grants(): ApiResult<List<ErpGrant>> = http.callApi { get("api/v1/erp/access/grants") }

    // ---- Contabilidad ---------------------------------------------------------------------------
    suspend fun accounts(includeInactive: Boolean = false): ApiResult<List<GlAccount>> = http.callApi { get("$GL/accounts") { parameter("includeInactive", includeInactive) } }
    /** [from] opcional (AAAA-MM-DD): sin él, saldos acumulados a [to]. */
    suspend fun trialBalance(to: String, from: String? = null): ApiResult<TrialBalance> =
        http.callApi { get("$GL/reports/trial-balance") { parameter("from", from); parameter("to", to) } }
    suspend fun balanceSheet(date: String): ApiResult<BalanceSheet> = http.callApi { get("$GL/reports/balance-sheet") { parameter("date", date) } }
    suspend fun incomeStatement(from: String, to: String): ApiResult<IncomeStatement> =
        http.callApi { get("$GL/reports/income-statement") { parameter("from", from); parameter("to", to) } }
    suspend fun financialKpis(from: String, to: String): ApiResult<FinancialKpis> =
        http.callApi { get("$BASE/analytics/financial") { parameter("from", from); parameter("to", to) } }

    // ---- Bancos ---------------------------------------------------------------------------------
    suspend fun bankAccounts(): ApiResult<List<BankAccount>> = http.callApi { get("$BASE/bank/accounts") }
    suspend fun reconciliation(accountId: String, asOf: String): ApiResult<Reconciliation> =
        http.callApi { get("$BASE/bank/accounts/${accountId.seg()}/reconciliation") { parameter("asOf", asOf) } }

    // ---- Inventario -----------------------------------------------------------------------------
    suspend fun warehouses(): ApiResult<List<Warehouse>> = http.callApi { get("$BASE/inventory/warehouses") }
    suspend fun items(includeInactive: Boolean = false): ApiResult<List<InvItem>> = http.callApi { get("$BASE/inventory/items") { parameter("includeInactive", includeInactive) } }
    suspend fun stock(itemId: String? = null, warehouseId: String? = null): ApiResult<List<StockRow>> =
        http.callApi { get("$BASE/inventory/stock") { parameter("itemId", itemId); parameter("warehouseId", warehouseId) } }
    suspend fun lowStock(): ApiResult<List<StockRow>> = http.callApi { get("$BASE/inventory/stock/low") }
    suspend fun valuation(): ApiResult<Valuation> = http.callApi { get("$BASE/inventory/valuation") }

    // ---- Compras --------------------------------------------------------------------------------
    suspend fun suppliers(): ApiResult<List<Supplier>> = http.callApi { get("$BASE/purchasing/suppliers") }
    suspend fun createSupplier(body: SupplierBody): ApiResult<Supplier> = http.callApi { postJson("$BASE/purchasing/suppliers", body) }
    suspend fun purchaseOrders(status: String? = null): ApiResult<List<PurchaseOrder>> = http.callApi { get("$BASE/purchasing/orders") { parameter("status", status) } }
    suspend fun createPurchaseOrder(body: PurchaseOrderBody): ApiResult<PurchaseOrder> = http.callApi { postJson("$BASE/purchasing/orders", body) }
    /** El backend rechaza que quien creó la orden la apruebe. */
    suspend fun approvePurchaseOrder(id: String): ApiResult<PurchaseOrder> = http.callApi { post("$BASE/purchasing/orders/${id.seg()}/approve") }
    suspend fun cancelPurchaseOrder(id: String): ApiResult<PurchaseOrder> = http.callApi { post("$BASE/purchasing/orders/${id.seg()}/cancel") }
    suspend fun bills(openOnly: Boolean = false): ApiResult<List<SupplierBill>> = http.callApi { get("$BASE/purchasing/bills") { parameter("openOnly", openOnly) } }
    suspend fun registerBill(body: BillBody): ApiResult<SupplierBill> = http.callApi { postJson("$BASE/purchasing/bills", body) }
    suspend fun payBill(id: String, body: PaymentBody): ApiResult<SupplierBill> = http.callApi { postJson("$BASE/purchasing/bills/${id.seg()}/payments", body) }
    suspend fun payablesAging(asOf: String): ApiResult<List<AgingRow>> = http.callApi { get("$BASE/purchasing/aging") { parameter("asOf", asOf) } }

    // ---- Ventas y cuentas por cobrar -------------------------------------------------------------
    suspend fun customers(): ApiResult<List<Customer>> = http.callApi { get("$BASE/receivables/customers") }
    suspend fun createCustomer(body: CustomerBody): ApiResult<Customer> = http.callApi { postJson("$BASE/receivables/customers", body) }
    suspend fun salesInvoices(customerId: String? = null, openOnly: Boolean = false): ApiResult<List<SalesInvoice>> =
        http.callApi { get("$BASE/receivables/invoices") { parameter("customerId", customerId); parameter("openOnly", openOnly) } }
    suspend fun registerSalesInvoice(body: SalesInvoiceBody): ApiResult<SalesInvoice> = http.callApi { postJson("$BASE/receivables/invoices", body) }
    suspend fun collect(invoiceId: String, body: PaymentBody): ApiResult<SalesInvoice> = http.callApi { postJson("$BASE/receivables/invoices/${invoiceId.seg()}/receipts", body) }
    suspend fun receivablesAging(asOf: String): ApiResult<List<AgingRow>> = http.callApi { get("$BASE/receivables/aging") { parameter("asOf", asOf) } }

    // ---- Activos fijos --------------------------------------------------------------------------
    suspend fun fixedAssets(activeOnly: Boolean = false): ApiResult<List<FixedAsset>> = http.callApi { get("$BASE/fixed-assets") { parameter("activeOnly", activeOnly) } }
    suspend fun depreciate(year: Int, month: Int): ApiResult<DepreciationRun> = http.callApi { post("$BASE/fixed-assets/depreciation/$year/$month") }

    // ---- Presupuestos y flujo de caja -------------------------------------------------------------
    suspend fun budgets(year: Int? = null): ApiResult<List<Budget>> = http.callApi { get("$BASE/budgets") { parameter("year", year) } }
    suspend fun createBudget(body: BudgetBody): ApiResult<Budget> = http.callApi { postJson("$BASE/budgets", body) }
    suspend fun budgetLines(id: String): ApiResult<List<BudgetLine>> = http.callApi { get("$BASE/budgets/${id.seg()}/lines") }
    /** Debe aprobar otra persona distinta de quien lo creó. */
    suspend fun approveBudget(id: String): ApiResult<Budget> = http.callApi { post("$BASE/budgets/${id.seg()}/approve") }
    suspend fun budgetExecution(id: String, month: Int): ApiResult<BudgetExecution> = http.callApi { get("$BASE/budgets/${id.seg()}/execution") { parameter("month", month) } }
    /** [from] = AAAA-MM. Proyección parcial: no incluye nómina ni impuestos. */
    suspend fun cashFlow(from: String, months: Int = 6): ApiResult<CashFlowProjection> = http.callApi { get("$BASE/budgets/cash-flow") { parameter("from", from); parameter("months", months) } }

    // ---- Impuestos ------------------------------------------------------------------------------
    suspend fun vatSummary(year: Int, month: Int): ApiResult<VatSummary> = http.callApi { get("$BASE/tax/vat/$year/$month") }

    private suspend inline fun <reified B> HttpClient.postJson(path: String, body: B) = post(path) {
        contentType(ContentType.Application.Json)
        setBody(body)
    }

    private fun String.seg() = encodeURLPathPart()

    private companion object { const val BASE = "api/v1"; const val GL = "api/v1/gl" }
}
