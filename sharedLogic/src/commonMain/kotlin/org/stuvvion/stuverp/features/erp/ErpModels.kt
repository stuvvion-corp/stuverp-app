package org.stuvvion.stuverp.features.erp

import kotlinx.serialization.Serializable

/*
 * Contratos del ERP financiero y logístico del backend stuverp:
 * /api/v1/{gl,bank,inventory,purchasing,receivables,sales,manufacturing,approvals,intake,command-center,fixed-assets,budgets,tax,analytics,erp/access}.
 * Montos y cantidades como String (BigDecimal en el backend; el parser lenient acepta número o texto). Fechas ISO-8601 (AAAA-MM-DD).
 * Los enums llegan como String para que un valor nuevo del backend no rompa el cliente.
 */

object ErpPermission {
    const val GL_READ = "GL_READ"; const val GL_WRITE = "GL_WRITE"; const val GL_CLOSE = "GL_CLOSE"
    const val BANK_READ = "BANK_READ"; const val BANK_WRITE = "BANK_WRITE"
    const val INV_READ = "INV_READ"; const val INV_WRITE = "INV_WRITE"
    const val PUR_READ = "PUR_READ"; const val PUR_WRITE = "PUR_WRITE"; const val PUR_APPROVE = "PUR_APPROVE"; const val PUR_RECEIVE = "PUR_RECEIVE"; const val PUR_PAY = "PUR_PAY"
    const val AR_READ = "AR_READ"; const val AR_WRITE = "AR_WRITE"; const val AR_COLLECT = "AR_COLLECT"
    const val FA_READ = "FA_READ"; const val FA_WRITE = "FA_WRITE"; const val FA_DEPRECIATE = "FA_DEPRECIATE"
    const val BUD_READ = "BUD_READ"; const val BUD_WRITE = "BUD_WRITE"; const val BUD_APPROVE = "BUD_APPROVE"
    const val WF_READ = "WF_READ"; const val WF_SUBMIT = "WF_SUBMIT"; const val MFG_READ = "MFG_READ"; const val MFG_WRITE = "MFG_WRITE"
    const val PRJ_READ = "PRJ_READ"; const val PRJ_WRITE = "PRJ_WRITE"; const val MNT_READ = "MNT_READ"; const val MNT_WRITE = "MNT_WRITE"
    const val QA_READ = "QA_READ"; const val QA_WRITE = "QA_WRITE"; const val LOG_READ = "LOG_READ"; const val LOG_WRITE = "LOG_WRITE"
    const val ORG_READ = "ORG_READ"; const val ORG_WRITE = "ORG_WRITE"
    const val ACCESS_ADMIN = "ACCESS_ADMIN"
}

/** `GET /api/v1/erp/access/me`: permisos ERP efectivos. Pista de UI; el backend vuelve a validar cada operación. */
@Serializable data class ErpAccess(val userId: String, val tenantId: String, val owner: Boolean = false, val roles: List<String> = emptyList(), val permissions: List<String> = emptyList()) {
    fun can(permission: String): Boolean = owner || permission in permissions
}

@Serializable data class ErpGrant(val userId: String, val role: String, val grantedBy: String? = null)

// ---- Contabilidad ------------------------------------------------------------------------------
@Serializable data class GlAccount(val id: String, val code: String, val name: String, val type: String, val level: Int = 0, val postable: Boolean = true, val active: Boolean = true)
@Serializable data class TrialBalanceRow(val code: String, val name: String, val type: String, val debit: String, val credit: String, val balance: String)
@Serializable data class TrialBalance(val from: String? = null, val to: String, val rows: List<TrialBalanceRow> = emptyList(), val totalDebit: String, val totalCredit: String, val balanced: Boolean = false)
@Serializable data class BalanceSheet(val date: String, val assets: String, val liabilities: String, val equity: String, val currentResult: String, val balanced: Boolean = false)
@Serializable data class IncomeStatement(val from: String, val to: String, val revenue: String, val expenses: String, val netIncome: String)

@Serializable data class FinancialKpis(
    val from: String, val to: String, val revenue: String, val costOfSales: String, val operatingExpenses: String, val grossProfit: String, val netIncome: String,
    val grossMargin: String? = null, val netMargin: String? = null, val cash: String, val receivables: String, val inventory: String,
    val currentAssets: String, val currentLiabilities: String, val workingCapital: String,
    val currentRatio: String? = null, val quickRatio: String? = null, val debtRatio: String? = null, val inventoryTurnover: String? = null, val balanced: Boolean = false,
)

// ---- Bancos ------------------------------------------------------------------------------------
@Serializable data class BankAccount(val id: String, val name: String, val bankName: String, val numberLast4: String, val currency: String = "USD", val openingBalance: String, val openingDate: String, val active: Boolean = true)
@Serializable data class StatementLine(val id: String, val date: String, val description: String, val reference: String? = null, val amount: String, val status: String)
@Serializable data class BookLine(val glLineId: String, val entryId: String, val number: Long, val date: String, val description: String, val amount: String)
@Serializable data class Reconciliation(val asOf: String, val bankBalance: String, val bookBalance: String, val unmatchedBank: List<StatementLine> = emptyList(), val unmatchedBook: List<BookLine> = emptyList(), val difference: String, val reconciled: Boolean = false)

// ---- Inventario --------------------------------------------------------------------------------
@Serializable data class Warehouse(val id: String, val code: String, val name: String, val active: Boolean = true)
@Serializable data class InvItem(val id: String, val sku: String, val name: String, val unit: String, val minStock: String, val active: Boolean = true)
@Serializable data class StockRow(val item: InvItem, val warehouse: Warehouse, val quantity: String, val avgCost: String, val value: String, val belowMinimum: Boolean = false)
@Serializable data class Valuation(val lines: List<StockRow> = emptyList(), val totalValue: String)
@Serializable data class ReorderSuggestion(val itemId: String, val sku: String, val name: String, val onHand: String, val onOrder: String, val minStock: String, val quantity: String, val supplierId: String? = null, val unitCost: String? = null)
@Serializable data class ReplenishmentResult(val orders: List<PurchaseOrder> = emptyList(), val withoutSupplier: List<ReorderSuggestion> = emptyList())

// ---- Compras -----------------------------------------------------------------------------------
@Serializable data class Supplier(val id: String, val ruc: String, val name: String, val email: String? = null, val paymentDays: Int = 30, val active: Boolean = true)
@Serializable data class PoLine(val lineNo: Int, val itemId: String, val quantity: String, val unitCost: String, val receivedQty: String, val pending: String = "0")
@Serializable data class PurchaseOrder(val id: String, val number: Long, val supplierId: String, val date: String, val status: String, val createdBy: String, val approvedBy: String? = null, val lines: List<PoLine> = emptyList(), val total: String = "0")
@Serializable data class SupplierBill(val id: String, val supplierId: String, val orderId: String? = null, val number: String, val billDate: String, val dueDate: String, val subtotal: String, val tax: String, val paid: String, val total: String, val outstanding: String, val status: String)
@Serializable data class AgingRow(val current: String, val d1to30: String, val d31to60: String, val d61to90: String, val over90: String, val total: String, val supplierId: String? = null, val supplier: String? = null, val customerId: String? = null, val customer: String? = null) {
    val party: String get() = supplier ?: customer ?: ""
}

// ---- Ventas y cuentas por cobrar ---------------------------------------------------------------
@Serializable data class Customer(val id: String, val idType: String, val identification: String, val name: String, val email: String? = null, val creditDays: Int = 0, val creditLimit: String = "0", val active: Boolean = true)
@Serializable data class SalesInvoice(val id: String, val customerId: String, val number: String, val issueDate: String, val dueDate: String, val subtotal: String, val tax: String, val paid: String, val total: String, val outstanding: String, val status: String, val source: String = "MANUAL", val sourceRef: String? = null)

// ---- Activos fijos -----------------------------------------------------------------------------
@Serializable data class FixedAsset(val id: String, val code: String, val name: String, val assetAccount: String, val inServiceDate: String, val cost: String, val residualValue: String, val lifeMonths: Int, val accumulated: String, val bookValue: String, val status: String)
@Serializable data class DepreciationRun(val period: String, val assetsDepreciated: Int, val alreadyDone: Int = 0, val total: String)

// ---- Presupuestos y flujo de caja --------------------------------------------------------------
@Serializable data class Budget(val id: String, val name: String, val year: Int, val status: String, val createdBy: String, val approvedBy: String? = null)
@Serializable data class BudgetLine(val accountCode: String, val month: Int, val amount: String)
@Serializable data class ExecutionRow(val code: String, val name: String, val type: String, val budget: String, val actual: String, val variance: String, val executionPct: String? = null, val favorable: Boolean = true)
@Serializable data class BudgetExecution(val budgetId: String, val year: Int, val throughMonth: Int, val rows: List<ExecutionRow> = emptyList(), val budgetRevenue: String, val actualRevenue: String, val budgetExpense: String, val actualExpense: String)
@Serializable data class CashFlowMonth(val month: String, val opening: String, val inflows: String, val outflows: String, val closing: String)
@Serializable data class CashFlowProjection(val openingCash: String, val months: List<CashFlowMonth> = emptyList(), val overdueReceivables: String, val overduePayables: String, val disclaimer: String = "")

// ---- Impuestos ---------------------------------------------------------------------------------
@Serializable data class VatSummary(
    val year: Int, val month: Int, val salesBase: String, val vatCollected: String, val vatOnPurchases: String, val previousTaxCredit: String,
    val vatWithheldByCustomers: String, val vatPayable: String, val taxCreditForNextMonth: String, val balanced: Boolean = false, val disclaimer: String = "",
)

// ---- Centro de mando ---------------------------------------------------------------------------
@Serializable data class Balance(val total: String, val overdue: String)
@Serializable data class MonthResult(val revenue: String, val expenses: String, val netIncome: String)
/** [capped]: hay al menos [count]. */
@Serializable data class PendingTask(val code: String, val title: String, val count: Int, val capped: Boolean = false)
/** Un bloque nulo significa "sin permiso", no cero. */
@Serializable data class CommandCenter(val date: String, val month: MonthResult? = null, val receivables: Balance? = null, val payables: Balance? = null, val inventoryValue: String? = null, val tasks: List<PendingTask> = emptyList())

// ---- Pedidos de venta --------------------------------------------------------------------------
@Serializable data class SoLine(val lineNo: Int, val itemId: String, val quantity: String, val unitPrice: String, val discountPct: String = "0", val vatRate: String, val deliveredQty: String = "0", val pending: String = "0", val net: String = "0")
@Serializable data class SalesOrder(val id: String, val number: Long, val customerId: String, val date: String, val validUntil: String, val status: String, val invoiceId: String? = null, val lines: List<SoLine> = emptyList(), val subtotal: String, val tax: String, val total: String)

// ---- Producción --------------------------------------------------------------------------------
@Serializable data class BomLine(val itemId: String, val quantity: String, val scrapPct: String = "0")
@Serializable data class Bom(val id: String, val name: String, val itemId: String, val outputQty: String, val active: Boolean = true, val lines: List<BomLine> = emptyList())
@Serializable data class ProductionOrder(val id: String, val number: Long, val bomId: String, val itemId: String, val quantity: String, val produced: String, val dueDate: String, val status: String)
@Serializable data class ProductionReport(val id: String, val ref: String, val quantity: String, val materialCost: String, val conversionCost: String, val unitCost: String)

// ---- Aprobaciones y documentos -----------------------------------------------------------------
@Serializable data class ApprovalRequest(val id: String, val documentType: String, val amount: String, val description: String, val status: String, val createdAt: String)
@Serializable data class InboxEntry(val id: String, val fileName: String, val kind: String, val status: String, val detail: String? = null, val createdAt: String)
@Serializable data class InboxOutcome(val fileName: String, val kind: String, val status: String, val detail: String? = null, val documentNumber: String? = null)

// ---- Solicitudes -------------------------------------------------------------------------------
@Serializable data class BudgetLineBody(val accountCode: String, val month: Int, val amount: String)
@Serializable data class BudgetBody(val name: String, val year: Int, val lines: List<BudgetLineBody>)
@Serializable data class SupplierBody(val ruc: String, val name: String, val email: String? = null, val paymentDays: Int = 30)
@Serializable data class PoLineBody(val itemId: String, val quantity: String, val unitCost: String)
@Serializable data class PurchaseOrderBody(val supplierId: String, val date: String, val lines: List<PoLineBody>)
@Serializable data class BillBody(val supplierId: String, val orderId: String? = null, val number: String, val billDate: String, val subtotal: String, val tax: String, val expenseAccountCode: String? = null)
@Serializable data class PaymentBody(val amount: String, val date: String, val bankAccountCode: String? = null, val reference: String? = null)
@Serializable data class CustomerBody(val idType: String, val identification: String, val name: String, val email: String? = null, val creditDays: Int = 0, val creditLimit: String = "0")
@Serializable data class SalesInvoiceBody(val customerId: String, val number: String, val issueDate: String, val subtotal: String, val tax: String, val source: String = "MANUAL", val sourceRef: String? = null, val revenueAccountCode: String? = null)
@Serializable data class SoLineBody(val itemId: String, val quantity: String, val unitPrice: String, val discountPct: String = "0", val vatRate: String)
@Serializable data class QuoteBody(val customerId: String, val date: String, val validUntil: String, val lines: List<SoLineBody>)
@Serializable data class DeliveryLineBody(val lineNo: Int, val quantity: String)
@Serializable data class DeliveryBody(val ref: String, val warehouseId: String, val date: String, val lines: List<DeliveryLineBody>)
@Serializable data class OrderInvoiceBody(val number: String, val date: String)
@Serializable data class ProductionPlanBody(val bomId: String, val quantity: String, val dueDate: String)
@Serializable data class ProductionReportBody(val ref: String, val warehouseId: String, val quantity: String, val date: String, val conversionCost: String = "0", val absorptionAccount: String? = null)
@Serializable data class DecisionBody(val comment: String? = null)
@Serializable data class InboxItemBody(val fileName: String, val xml: String)
@Serializable data class InboxBody(val items: List<InboxItemBody>)

@Serializable
data class EntityOption(val id: String, val code: String, val legalName: String)

@Serializable
data class RequisitionLine(val lineNo: Int, val itemId: String, val quantity: String)
@Serializable
data class Requisition(val id: String, val number: Long, val reason: String, val status: String, val createdBy: String, val lines: List<RequisitionLine> = emptyList())
@Serializable
data class SupplierQuote(val id: String, val supplierId: String, val reference: String, val deliveryDays: Int, val validUntil: String)
@Serializable
data class ComparedQuote(val quote: SupplierQuote, val total: String, val expired: Boolean, val cheapest: Boolean)
@Serializable
data class RequisitionLineBody(val itemId: String, val quantity: String)
@Serializable
data class RequisitionBody(val reason: String, val lines: List<RequisitionLineBody>)
@Serializable
data class QuoteLineBody(val lineNo: Int, val unitCost: String)
@Serializable
data class SupplierQuoteBody(val supplierId: String, val reference: String, val deliveryDays: Int, val validUntil: String, val lines: List<QuoteLineBody>)
@Serializable
data class AwardBody(val quoteId: String, val justification: String? = null)
@Serializable
data class ClosingEntry(val number: Long)
