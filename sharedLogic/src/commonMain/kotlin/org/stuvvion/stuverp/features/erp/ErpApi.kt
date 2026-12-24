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
    suspend fun legalEntities(): ApiResult<List<EntityOption>> = http.callApi { get("api/v1/org/entities/selectable") }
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
    suspend fun requisitions(): ApiResult<List<Requisition>> = http.callApi { get("$BASE/purchasing/requisitions") }
    suspend fun createRequisition(body: RequisitionBody): ApiResult<Requisition> = http.callApi { postJson("$BASE/purchasing/requisitions", body) }
    suspend fun decideRequisition(id: String, approve: Boolean): ApiResult<Requisition> =
        http.callApi { post("$BASE/purchasing/requisitions/${id.seg()}/" + if (approve) "approve" else "reject") }
    suspend fun supplierQuotes(requisitionId: String): ApiResult<List<ComparedQuote>> = http.callApi { get("$BASE/purchasing/requisitions/${requisitionId.seg()}/quotes") }
    suspend fun addSupplierQuote(requisitionId: String, body: SupplierQuoteBody): ApiResult<SupplierQuote> = http.callApi { postJson("$BASE/purchasing/requisitions/${requisitionId.seg()}/quotes", body) }
    suspend fun awardRequisition(id: String, body: AwardBody): ApiResult<Requisition> = http.callApi { postJson("$BASE/purchasing/requisitions/${id.seg()}/award", body) }
    suspend fun closeYear(year: Int): ApiResult<ClosingEntry> = http.callApi { post("$GL/years/$year/close") }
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

    // ---- Centro de mando y aprobaciones -----------------------------------------------------------
    suspend fun commandCenter(): ApiResult<CommandCenter> = http.callApi { get("$BASE/command-center") }
    /** Solicitudes cuyo paso actual decide esta persona. */
    suspend fun approvalInbox(): ApiResult<List<ApprovalRequest>> = http.callApi { get("$BASE/approvals/inbox") }
    suspend fun approve(id: String, comment: String? = null): ApiResult<ApprovalRequest> = http.callApi { postJson("$BASE/approvals/${id.seg()}/approve", DecisionBody(comment)) }
    suspend fun reject(id: String, comment: String): ApiResult<ApprovalRequest> = http.callApi { postJson("$BASE/approvals/${id.seg()}/reject", DecisionBody(comment)) }

    // ---- Pedidos de venta -------------------------------------------------------------------------
    suspend fun salesOrders(status: String? = null): ApiResult<List<SalesOrder>> = http.callApi { get("$BASE/sales/orders") { parameter("status", status) } }
    suspend fun quote(body: QuoteBody): ApiResult<SalesOrder> = http.callApi { postJson("$BASE/sales/orders", body) }
    suspend fun confirmOrder(id: String): ApiResult<SalesOrder> = http.callApi { post("$BASE/sales/orders/${id.seg()}/confirm") }
    /** Reenviar la misma `ref` no descuenta existencias dos veces. */
    suspend fun deliverOrder(id: String, body: DeliveryBody): ApiResult<SalesOrder> = http.callApi { postJson("$BASE/sales/orders/${id.seg()}/deliveries", body) }
    suspend fun invoiceOrder(id: String, body: OrderInvoiceBody): ApiResult<SalesOrder> = http.callApi { postJson("$BASE/sales/orders/${id.seg()}/invoice", body) }
    suspend fun cancelOrder(id: String): ApiResult<SalesOrder> = http.callApi { post("$BASE/sales/orders/${id.seg()}/cancel") }

    // ---- Reposición -------------------------------------------------------------------------------
    suspend fun replenishment(): ApiResult<List<ReorderSuggestion>> = http.callApi { get("$BASE/purchasing/replenishment") }
    /** Crea órdenes de compra en borrador; otra persona debe aprobarlas. */
    suspend fun generateReplenishment(date: String): ApiResult<ReplenishmentResult> = http.callApi { post("$BASE/purchasing/replenishment") { parameter("date", date) } }

    // ---- Producción -------------------------------------------------------------------------------
    suspend fun boms(): ApiResult<List<Bom>> = http.callApi { get("$BASE/manufacturing/boms") }
    suspend fun productionOrders(status: String? = null): ApiResult<List<ProductionOrder>> = http.callApi { get("$BASE/manufacturing/orders") { parameter("status", status) } }
    suspend fun planProduction(body: ProductionPlanBody): ApiResult<ProductionOrder> = http.callApi { postJson("$BASE/manufacturing/orders", body) }
    suspend fun releaseProduction(id: String): ApiResult<ProductionOrder> = http.callApi { post("$BASE/manufacturing/orders/${id.seg()}/release") }
    suspend fun reportProduction(id: String, body: ProductionReportBody): ApiResult<ProductionReport> = http.callApi { postJson("$BASE/manufacturing/orders/${id.seg()}/reports", body) }

    // ---- Bandeja de documentos SRI ----------------------------------------------------------------
    suspend fun documentInbox(): ApiResult<List<InboxEntry>> = http.callApi { get("$BASE/intake/inbox") }
    suspend fun processDocuments(body: InboxBody): ApiResult<List<InboxOutcome>> = http.callApi { postJson("$BASE/intake/inbox", body) }

    private suspend inline fun <reified B> HttpClient.postJson(path: String, body: B) = post(path) {
        contentType(ContentType.Application.Json)
        setBody(body)
    }

    private fun String.seg() = encodeURLPathPart()

    private companion object { const val BASE = "api/v1"; const val GL = "api/v1/gl" }
}
