package org.stuvvion.stuverp.features.erp

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import org.stuvvion.stuverp.core.http.ApiResult
import org.stuvvion.stuverp.ui.CardColumns
import org.stuvvion.stuverp.ui.ConfirmDialog
import org.stuvvion.stuverp.ui.FormDialog
import org.stuvvion.stuverp.ui.GlassCard
import org.stuvvion.stuverp.ui.GlassRow
import org.stuvvion.stuverp.ui.InfoRow
import org.stuvvion.stuverp.ui.Picker
import org.stuvvion.stuverp.ui.Row2
import org.stuvvion.stuverp.ui.SectionTitle
import org.stuvvion.stuverp.ui.StatusChip
import org.stuvvion.stuverp.ui.day
import org.stuvvion.stuverp.ui.errorOrNull
import org.stuvvion.stuverp.ui.money
import org.stuvvion.stuverp.ui.rememberLoader

/** Acepta coma decimal; null si no es un número con hasta [scale] decimales. */
internal fun decimal(text: String, scale: Int): String? = text.trim().replace(',', '.').takeIf { Regex("^\\d{1,9}(\\.\\d{1,$scale})?$").matches(it) }
internal fun positive(text: String, scale: Int): String? = decimal(text, scale)?.takeIf { it.toDouble() > 0 }

@Composable
internal fun Field(label: String, value: String, onChange: (String) -> Unit, lines: Int = 1) =
    OutlinedTextField(value, onChange, label = { Text(label) }, singleLine = lines == 1, minLines = lines, maxLines = if (lines == 1) 1 else 10, modifier = Modifier.fillMaxWidth())

// ---------------- Hoy ----------------
@Composable
internal fun TodaySection(erp: ErpApi) {
    Load(rememberLoader(Unit) { erp.commandCenter() }) { c ->
        SectionTitle("Pendientes")
        if (c.tasks.isEmpty()) Text("No hay tareas pendientes en tus módulos")
        else GlassCard(Modifier.fillMaxWidth()) { c.tasks.forEach { t -> GlassRow(t.title, trailing = { Text(if (t.capped) "${t.count}+" else t.count.toString()) }) } }
        CardColumns {
            c.month?.let { m -> Figures("Mes en curso", "Ingresos" to m.revenue, "Gastos" to m.expenses, "Resultado" to m.netIncome) }
            c.receivables?.let { b -> Figures("Por cobrar", "Total" to b.total, "Vencido" to b.overdue) }
            c.payables?.let { b -> Figures("Por pagar", "Total" to b.total, "Vencido" to b.overdue) }
            c.inventoryValue?.let { Figures("Inventario", "Valor" to it) }
        }
    }
}

@Composable
private fun Figures(title: String, vararg rows: Pair<String, String>) = GlassCard(Modifier.fillMaxWidth()) {
    Column(Modifier.padding(16.dp)) { SectionTitle(title); rows.forEach { (label, value) -> InfoRow(label, money(value)) } }
}

// ---------------- Aprobaciones ----------------
@Composable
internal fun DecisionsSection(erp: ErpApi) {
    val inbox = rememberLoader(Unit) { erp.approvalInbox() }
    var approving by remember { mutableStateOf<ApprovalRequest?>(null) }
    var rejecting by remember { mutableStateOf<ApprovalRequest?>(null) }
    SectionTitle("Esperan tu decisión")
    Load(inbox, empty = { it.isEmpty() }) { rows ->
        GlassCard(Modifier.fillMaxWidth()) {
            rows.forEach { r ->
                GlassRow(r.description, "${documentName(r.documentType)} · ${money(r.amount)} · ${day(r.createdAt)}")
                Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
                    Row2 { Button(onClick = { approving = r }) { Text("Aprobar") }; OutlinedButton(onClick = { rejecting = r }) { Text("Rechazar") } }
                }
            }
        }
    }
    approving?.let { r -> ConfirmDialog("Aprobar", "${r.description} por ${money(r.amount)}", "Aprobar", { approving = null }) { erp.approve(r.id).errorOrNull().also { if (it == null) inbox.reload() } } }
    rejecting?.let { r ->
        var why by remember(r.id) { mutableStateOf("") }
        FormDialog("Rechazar", "Rechazar", why.isNotBlank(), { rejecting = null }, { erp.reject(r.id, why.trim()).errorOrNull().also { if (it == null) inbox.reload() } }) { Field("Motivo", why, { why = it.take(500) }, 2) }
    }
}

private fun documentName(type: String) = when (type) { "PURCHASE_ORDER" -> "Orden de compra"; "SALES_ORDER" -> "Pedido de venta"; else -> type }

// ---------------- Pedidos ----------------
private enum class OrderAction { Confirm, Deliver, Invoice, Cancel }

@Composable
internal fun OrdersSection(erp: ErpApi, access: ErpAccess, today: LocalDate) {
    val orders = rememberLoader(Unit) { erp.salesOrders() }
    val customers = rememberLoader(Unit) { if (access.can(ErpPermission.AR_READ)) erp.customers() else null }
    val items = rememberLoader(Unit) { if (access.can(ErpPermission.INV_READ)) erp.items() else null }
    val warehouses = rememberLoader(Unit) { if (access.can(ErpPermission.INV_WRITE)) erp.warehouses() else null }
    val sells = access.can(ErpPermission.AR_WRITE); val ships = access.can(ErpPermission.INV_WRITE)
    var creating by remember { mutableStateOf(false) }
    var open by remember { mutableStateOf<String?>(null) }
    var action by remember { mutableStateOf<OrderAction?>(null) }
    fun itemName(id: String) = items.data?.firstOrNull { it.id == id }?.let { "${it.sku} · ${it.name}" } ?: "Ítem ${id.take(8)}"
    fun customerName(id: String) = customers.data?.firstOrNull { it.id == id }?.name ?: "Cliente ${id.take(8)}"

    // Cotizar exige elegir ítems del catálogo.
    if (sells && access.can(ErpPermission.INV_READ)) Button(onClick = { creating = true }) { Text("Nueva cotización") }
    Load(orders, empty = { it.isEmpty() }) { rows ->
        GlassCard(Modifier.fillMaxWidth()) {
            rows.forEach { o -> GlassRow("N.º ${o.number} · ${customerName(o.customerId)}", "${day(o.date)} · ${money(o.total)}" + if (o.invoiceId != null) " · Facturado" else "", trailing = { StatusChip(o.status) }, onClick = { open = if (open == o.id) null else o.id }) }
        }
        rows.firstOrNull { it.id == open }?.let { o ->
            SectionTitle("Pedido N.º ${o.number}")
            GlassCard(Modifier.fillMaxWidth()) {
                o.lines.forEach { l -> GlassRow(itemName(l.itemId), "${l.quantity} × ${money(l.unitPrice)} · Pendiente ${l.pending}", trailing = { Text(money(l.net)) }) }
                Column(Modifier.padding(16.dp)) { InfoRow("Subtotal", money(o.subtotal)); InfoRow("IVA", money(o.tax)); InfoRow("Total", money(o.total)) }
            }
            Row2 {
                if (sells && o.status == "QUOTE") Button(onClick = { action = OrderAction.Confirm }) { Text("Confirmar") }
                if (ships && o.status in setOf("CONFIRMED", "PARTIAL")) Button(onClick = { action = OrderAction.Deliver }) { Text("Entregar") }
                if (sells && o.invoiceId == null && o.status in setOf("CONFIRMED", "PARTIAL", "DELIVERED")) OutlinedButton(onClick = { action = OrderAction.Invoice }) { Text("Facturar") }
                if (sells && o.invoiceId == null && o.status in setOf("QUOTE", "CONFIRMED")) OutlinedButton(onClick = { action = OrderAction.Cancel }) { Text("Anular") }
            }
            val done = { action = null }
            suspend fun finish(r: ApiResult<*>) = r.errorOrNull().also { if (it == null) orders.reload() }
            when (action) {
                OrderAction.Confirm -> ConfirmDialog("Confirmar pedido", "Se compromete la venta por ${money(o.total)}.", "Confirmar", done) { finish(erp.confirmOrder(o.id)) }
                OrderAction.Cancel -> ConfirmDialog("Anular pedido", "El pedido N.º ${o.number} quedará anulado.", "Anular", done) { finish(erp.cancelOrder(o.id)) }
                OrderAction.Invoice -> {
                    var number by remember(o.id) { mutableStateOf("") }
                    FormDialog("Registrar factura", "Registrar", Regex("^\\d{3}-\\d{3}-\\d{9}$").matches(number.trim()), done, { finish(erp.invoiceOrder(o.id, OrderInvoiceBody(number.trim(), today.toString()))) }) {
                        Text("Escribe el número de la factura electrónica ya emitida. Aquí se registra en cartera, no se emite.")
                        Field("Número (001-001-000000001)", number, { number = it })
                    }
                }
                OrderAction.Deliver -> {
                    val pending = remember(o.id) { o.lines.filter { it.pending.toDouble() > 0 } }
                    val qty = remember(o.id) { mutableStateListOf(*pending.map { it.pending }.toTypedArray()) }
                    var warehouse by remember(o.id) { mutableStateOf<Warehouse?>(null) }
                    // La referencia sale de lo ya entregado: reintentar tras un corte de red no duplica la entrega.
                    val ref = remember(o.id) { "APP-" + o.lines.joinToString("-") { it.deliveredQty }.hashCode().toUInt().toString(16) }
                    val lines = pending.mapIndexedNotNull { i, l -> positive(qty[i], 3)?.let { DeliveryLineBody(l.lineNo, it) } }
                    val valid = lines.isNotEmpty() && qty.all { decimal(it, 3) != null } && warehouse != null
                    FormDialog("Entregar", "Entregar", valid, done, { finish(erp.deliverOrder(o.id, DeliveryBody(ref, warehouse!!.id, today.toString(), lines))) }) {
                        Picker("Bodega", warehouses.data.orEmpty().filter { it.active }, warehouse, { it.name }, { warehouse = it })
                        pending.forEachIndexed { i, l -> Field(itemName(l.itemId), qty[i], { qty[i] = it }) }
                    }
                }
                null -> Unit
            }
        }
    }
    if (creating) QuoteDialog(erp, customers.data.orEmpty().filter { it.active }, items.data.orEmpty(), today, { creating = false }) { orders.reload() }
}

private class QuoteLine(val item: InvItem, val quantity: String, val price: String, val vat: String)

@Composable
private fun QuoteDialog(erp: ErpApi, customers: List<Customer>, items: List<InvItem>, today: LocalDate, onDismiss: () -> Unit, onCreated: () -> Unit) {
    var customer by remember { mutableStateOf<Customer?>(null) }
    val lines = remember { mutableStateListOf<QuoteLine>() }
    var item by remember { mutableStateOf<InvItem?>(null) }
    var quantity by remember { mutableStateOf("") }; var price by remember { mutableStateOf("") }; var vat by remember { mutableStateOf("15") }
    val q = positive(quantity, 3); val p = decimal(price, 4); val v = decimal(vat, 2)?.takeIf { it.toDouble() <= 100 }
    FormDialog("Nueva cotización", "Crear", customer != null && lines.isNotEmpty(), onDismiss, {
        erp.quote(QuoteBody(customer!!.id, today.toString(), today.plus(DatePeriod(days = 15)).toString(), lines.map { SoLineBody(it.item.id, it.quantity, it.price, vatRate = it.vat) })).errorOrNull().also { if (it == null) onCreated() }
    }) {
        Picker("Cliente", customers, customer, { it.name }, { customer = it })
        lines.forEach { l -> GlassRow("${l.item.sku} · ${l.item.name}", "${l.quantity} × ${money(l.price)} · IVA ${l.vat} %", trailing = { OutlinedButton(onClick = { lines.remove(l) }) { Text("Quitar") } }) }
        Picker("Ítem", items, item, { "${it.sku} · ${it.name}" }, { item = it })
        Field("Cantidad", quantity, { quantity = it }); Field("Precio unitario", price, { price = it }); Field("IVA %", vat, { vat = it })
        OutlinedButton(enabled = item != null && q != null && p != null && v != null, onClick = { lines += QuoteLine(item!!, q!!, p!!, v!!); item = null; quantity = ""; price = "" }) { Text("Agregar línea") }
        Text("Válida por 15 días", style = MaterialTheme.typography.bodySmall)
    }
}

// ---------------- Compras ----------------
@Composable
internal fun PurchasesSection(erp: ErpApi, access: ErpAccess, today: LocalDate) {
    val orders = rememberLoader(Unit) { erp.purchaseOrders() }
    val suppliers = rememberLoader(Unit) { erp.suppliers() }
    val suggestions = rememberLoader(Unit) { erp.replenishment() }
    RequisitionsSection(erp, access, today) { orders.reload() }
    var approving by remember { mutableStateOf<PurchaseOrder?>(null) }
    var receiving by remember { mutableStateOf<PurchaseOrder?>(null) }
    var generating by remember { mutableStateOf(false) }
    SectionTitle("Reposición sugerida")
    Load(suggestions, empty = { it.isEmpty() }) { rows ->
        GlassCard(Modifier.fillMaxWidth()) {
            rows.forEach { r -> GlassRow("${r.sku} · ${r.name}", "Hay ${r.onHand}, pedido ${r.onOrder}, mínimo ${r.minStock}" + if (r.supplierId == null) " · Sin proveedor anterior" else "", trailing = { Text("Pedir ${r.quantity}") }) }
        }
        if (access.can(ErpPermission.PUR_WRITE) && rows.any { it.supplierId != null }) Button(onClick = { generating = true }) { Text("Crear órdenes en borrador") }
    }
    SectionTitle("Órdenes de compra")
    Load(orders, empty = { it.isEmpty() }) { rows ->
        GlassCard(Modifier.fillMaxWidth()) {
            rows.forEach { o ->
                val approvable = o.status == "DRAFT" && access.can(ErpPermission.PUR_APPROVE) && o.createdBy != access.userId
                GlassRow("N.º ${o.number} · ${suppliers.data?.firstOrNull { it.id == o.supplierId }?.name ?: ""}", "${day(o.date)} · ${money(o.total)}", trailing = {
                    val receivable = o.status in setOf("APPROVED", "PARTIAL") && access.can(ErpPermission.PUR_RECEIVE) && o.lines.any { it.pending.toDouble() > 0 }
                    if (approvable) Button(onClick = { approving = o }) { Text("Aprobar") }
                    else Row2 { StatusChip(o.status); if (receivable) Button(onClick = { receiving = o }) { Text("Recibir") } }
                })
            }
        }
    }
    approving?.let { o -> ConfirmDialog("Aprobar compra", "Orden N.º ${o.number} por ${money(o.total)}", "Aprobar", { approving = null }) { erp.approvePurchaseOrder(o.id).errorOrNull().also { if (it == null) orders.reload() } } }
    receiving?.let { o -> ReceiveDialog(erp, o, today, { receiving = null }) { orders.reload(); suggestions.reload() } }
    if (generating) ConfirmDialog("Crear órdenes", "Se crea una orden en borrador por proveedor. Otra persona debe aprobarlas.", "Crear", { generating = false }) {
        erp.generateReplenishment(today.toString()).errorOrNull().also { if (it == null) { orders.reload(); suggestions.reload() } }
    }
}

// ---------------- Producción ----------------
@Composable
internal fun ProductionSection(erp: ErpApi, access: ErpAccess, today: LocalDate) {
    val orders = rememberLoader(Unit) { erp.productionOrders() }
    val boms = rememberLoader(Unit) { erp.boms() }
    val warehouses = rememberLoader(Unit) { if (access.can(ErpPermission.INV_READ)) erp.warehouses() else null }
    val writes = access.can(ErpPermission.MFG_WRITE); val reports = writes && access.can(ErpPermission.INV_WRITE)
    var planning by remember { mutableStateOf(false) }
    var releasing by remember { mutableStateOf<ProductionOrder?>(null) }
    var reporting by remember { mutableStateOf<ProductionOrder?>(null) }
    fun name(o: ProductionOrder) = "N.º ${o.number} · ${boms.data?.firstOrNull { it.id == o.bomId }?.name ?: ""}"
    val active = boms.data.orEmpty().filter { it.active }
    if (writes && access.can(ErpPermission.INV_READ)) NewBomButton(erp) { boms.reload() }
    if (writes && active.isNotEmpty()) Button(onClick = { planning = true }) { Text("Planificar orden") }
    if (boms.data?.isEmpty() == true) Text("Aún no hay recetas registradas")
    Load(orders, empty = { it.isEmpty() }) { rows ->
        GlassCard(Modifier.fillMaxWidth()) {
            rows.forEach { o ->
                GlassRow(name(o), "Producido ${o.produced} de ${o.quantity} · Entrega ${day(o.dueDate)}", trailing = {
                    Row2 {
                        if (writes && o.status == "PLANNED") Button(onClick = { releasing = o }) { Text("Liberar") }
                        if (reports && o.status in setOf("RELEASED", "IN_PROGRESS")) Button(onClick = { reporting = o }) { Text("Reportar") }
                        StatusChip(o.status)
                    }
                })
            }
        }
    }
    releasing?.let { o -> ConfirmDialog("Liberar orden", name(o), "Liberar", { releasing = null }) { erp.releaseProduction(o.id).errorOrNull().also { if (it == null) orders.reload() } } }
    if (planning) {
        var bom by remember { mutableStateOf<Bom?>(null) }; var quantity by remember { mutableStateOf("") }; var days by remember { mutableStateOf("7") }
        val q = positive(quantity, 3); val d = days.toIntOrNull()?.takeIf { it in 0..700 }
        FormDialog("Planificar orden", "Crear", bom != null && q != null && d != null, { planning = false }, {
            erp.planProduction(ProductionPlanBody(bom!!.id, q!!, today.plus(DatePeriod(days = d!!)).toString())).errorOrNull().also { if (it == null) orders.reload() }
        }) { Picker("Receta", active, bom, { it.name }, { bom = it }); Field("Cantidad", quantity, { quantity = it }); Field("Días hasta la entrega", days, { days = it }) }
    }
    reporting?.let { o ->
        var warehouse by remember(o.id) { mutableStateOf<Warehouse?>(null) }; var quantity by remember(o.id) { mutableStateOf("") }
        var cost by remember(o.id) { mutableStateOf("0") }; var account by remember(o.id) { mutableStateOf("") }
        val q = positive(quantity, 3); val c = decimal(cost, 2); val a = account.trim().ifEmpty { null }
        val valid = warehouse != null && q != null && c != null && (c.toDouble() == 0.0 || (a != null && Regex("^[0-9.]{1,20}$").matches(a)))
        FormDialog("Reportar producción", "Registrar", valid, { reporting = null }, {
            // La referencia sale de lo ya producido: reintentar tras un corte de red no consume dos veces.
            erp.reportProduction(o.id, ProductionReportBody("APP-${o.produced}", warehouse!!.id, q!!, today.toString(), c!!, a)).errorOrNull().also { if (it == null) orders.reload() }
        }) {
            Text(name(o)); Picker("Bodega", warehouses.data.orEmpty().filter { it.active }, warehouse, { it.name }, { warehouse = it })
            Field("Cantidad buena", quantity, { quantity = it }); Field("Mano de obra y costos indirectos", cost, { cost = it }); Field("Cuenta que absorbe ese costo", account, { account = it })
        }
    }
}

// ---------------- Documentos ----------------
@Composable
internal fun DocumentsSection(erp: ErpApi, access: ErpAccess) {
    val inbox = rememberLoader(Unit) { erp.documentInbox() }
    var adding by remember { mutableStateOf(false) }
    var last by remember { mutableStateOf<InboxOutcome?>(null) }
    if (access.can(ErpPermission.AR_WRITE) || access.can(ErpPermission.PUR_WRITE)) Button(onClick = { adding = true }) { Text("Cargar XML del SRI") }
    last?.let { GlassCard(Modifier.fillMaxWidth()) { GlassRow(it.documentNumber ?: it.fileName, it.detail, trailing = { StatusChip(it.status) }) } }
    SectionTitle("Últimos documentos")
    Load(inbox, empty = { it.isEmpty() }) { rows ->
        GlassCard(Modifier.fillMaxWidth()) { rows.forEach { e -> GlassRow(e.fileName, listOfNotNull(kindName(e.kind), day(e.createdAt), e.detail).joinToString(" · "), trailing = { StatusChip(e.status) }) } }
    }
    if (adding) {
        var xml by remember { mutableStateOf("") }
        FormDialog("Cargar XML del SRI", "Procesar", xml.trimStart().startsWith("<") && xml.length <= 2_000_000, { adding = false }, {
            when (val r = erp.processDocuments(InboxBody(listOf(InboxItemBody("documento.xml", xml))))) {
                is ApiResult.Success -> { last = r.value.firstOrNull(); inbox.reload(); null }
                is ApiResult.Failure -> r.errorOrNull()
            }
        }) { Text("Pega el XML autorizado: factura, nota de crédito o retención."); Field("XML", xml, { xml = it }, 6) }
    }
}

private fun kindName(kind: String) = when (kind) {
    "SALES_INVOICE" -> "Factura de venta"; "PURCHASE_INVOICE" -> "Factura de compra"; "CREDIT_NOTE" -> "Nota de crédito"; "WITHHOLDING" -> "Retención"; else -> "Sin identificar"
}
