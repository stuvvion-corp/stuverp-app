package org.stuvvion.stuverp.features.erp

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import org.stuvvion.stuverp.ui.ConfirmDialog
import org.stuvvion.stuverp.ui.FormDialog
import org.stuvvion.stuverp.ui.GlassCard
import org.stuvvion.stuverp.ui.GlassRow
import org.stuvvion.stuverp.ui.Picker
import org.stuvvion.stuverp.ui.Row2
import org.stuvvion.stuverp.ui.SectionTitle
import org.stuvvion.stuverp.ui.StatusChip
import org.stuvvion.stuverp.ui.errorOrNull
import org.stuvvion.stuverp.ui.money
import org.stuvvion.stuverp.ui.rememberLoader

/** Requisiciones: pedir, aprobar (otra persona), cargar cotizaciones y adjudicar (crea la orden de compra). */
@Composable
internal fun RequisitionsSection(erp: ErpApi, access: ErpAccess, today: LocalDate, onOrderCreated: () -> Unit) {
    val requisitions = rememberLoader(Unit) { erp.requisitions() }
    val items = rememberLoader(Unit) { if (access.can(ErpPermission.INV_READ)) erp.items() else null }
    var creating by remember { mutableStateOf(false) }
    var open by remember { mutableStateOf<String?>(null) }
    fun itemName(id: String) = items.data?.firstOrNull { it.id == id }?.let { "${it.sku} · ${it.name}" } ?: "Ítem ${id.take(8)}"

    SectionTitle("Requisiciones")
    if (access.can(ErpPermission.WF_SUBMIT) && access.can(ErpPermission.INV_READ)) Button(onClick = { creating = true }) { Text("Nueva requisición") }
    Load(requisitions, empty = { it.isEmpty() }) { rows ->
        GlassCard(Modifier.fillMaxWidth()) {
            rows.forEach { r -> GlassRow("N.º ${r.number} · ${r.reason}", "${r.lines.size} líneas", trailing = { StatusChip(r.status) }, onClick = { open = if (open == r.id) null else r.id }) }
        }
        rows.firstOrNull { it.id == open }?.let { r ->
            key(r.id) {
                SectionTitle("Requisición N.º ${r.number}")
                GlassCard(Modifier.fillMaxWidth()) { r.lines.forEach { l -> GlassRow(itemName(l.itemId), "Cantidad ${l.quantity}") } }
                if (r.status == "PENDING" && access.can(ErpPermission.PUR_APPROVE) && r.createdBy != access.userId) Decision(erp, r) { requisitions.reload() }
                if (r.status == "APPROVED") Quotes(erp, access, r, today, ::itemName) { requisitions.reload(); onOrderCreated() }
            }
        }
    }
    if (creating) RequisitionDialog(erp, items.data.orEmpty().filter { it.active }, { creating = false }) { requisitions.reload() }
}

@Composable
private fun Decision(erp: ErpApi, r: Requisition, onDone: () -> Unit) {
    var approve by remember { mutableStateOf<Boolean?>(null) }
    Row2 { Button(onClick = { approve = true }) { Text("Aprobar") }; OutlinedButton(onClick = { approve = false }) { Text("Rechazar") } }
    approve?.let { yes ->
        val verb = if (yes) "Aprobar" else "Rechazar"
        ConfirmDialog("$verb requisición", "N.º ${r.number}: ${r.reason}", verb, { approve = null }) { erp.decideRequisition(r.id, yes).errorOrNull().also { if (it == null) onDone() } }
    }
}

@Composable
private fun Quotes(erp: ErpApi, access: ErpAccess, r: Requisition, today: LocalDate, itemName: (String) -> String, onAwarded: () -> Unit) {
    val quotes = rememberLoader(r.id) { erp.supplierQuotes(r.id) }
    val suppliers = rememberLoader(Unit) { erp.suppliers() }
    var adding by remember { mutableStateOf(false) }
    var chosen by remember { mutableStateOf<ComparedQuote?>(null) }
    val buys = access.can(ErpPermission.PUR_WRITE)
    fun supplierName(id: String) = suppliers.data?.firstOrNull { it.id == id }?.name ?: "Proveedor"

    SectionTitle("Cotizaciones")
    if (buys) Button(onClick = { adding = true }) { Text("Agregar cotización") }
    Load(quotes, empty = { it.isEmpty() }) { rows ->
        GlassCard(Modifier.fillMaxWidth()) {
            rows.forEach { c ->
                val note = if (c.expired) " · Vencida" else if (c.cheapest) " · Más barata" else ""
                GlassRow("${supplierName(c.quote.supplierId)} · ${money(c.total)}", "${c.quote.reference} · entrega en ${c.quote.deliveryDays} días$note", trailing = {
                    if (buys && !c.expired) OutlinedButton(onClick = { chosen = c }) { Text("Elegir") }
                })
            }
        }
    }
    if (adding) QuoteForm(erp, r, suppliers.data.orEmpty().filter { it.active }, today, itemName, { adding = false }) { quotes.reload() }
    chosen?.let { c ->
        var why by remember(c.quote.id) { mutableStateOf("") }
        FormDialog("Adjudicar", "Crear orden", c.cheapest || why.isNotBlank(), { chosen = null }, {
            erp.awardRequisition(r.id, AwardBody(c.quote.id, why.trim().ifEmpty { null })).errorOrNull().also { if (it == null) onAwarded() }
        }) {
            Text("Se crea una orden de compra en borrador a ${supplierName(c.quote.supplierId)} por ${money(c.total)}.")
            if (!c.cheapest) Field("Por qué no la más barata", why, { why = it.take(500) }, 2)
        }
    }
}

@Composable
private fun QuoteForm(erp: ErpApi, r: Requisition, suppliers: List<Supplier>, today: LocalDate, itemName: (String) -> String, onDismiss: () -> Unit, onSaved: () -> Unit) {
    var supplier by remember { mutableStateOf<Supplier?>(null) }
    var reference by remember { mutableStateOf("") }; var days by remember { mutableStateOf("7") }; var validDays by remember { mutableStateOf("15") }
    val costs = remember { mutableStateListOf(*Array(r.lines.size) { "" }) }
    val delivery = days.trim().toIntOrNull()?.takeIf { it in 0..365 }; val validity = validDays.trim().toIntOrNull()?.takeIf { it in 0..365 }
    val prices = costs.map { decimal(it, 4) }
    FormDialog("Cotización", "Guardar", supplier != null && reference.isNotBlank() && delivery != null && validity != null && prices.all { it != null }, onDismiss, {
        val body = SupplierQuoteBody(supplier!!.id, reference.trim(), delivery!!, today.plus(DatePeriod(days = validity!!)).toString(), r.lines.mapIndexed { i, l -> QuoteLineBody(l.lineNo, prices[i]!!) })
        erp.addSupplierQuote(r.id, body).errorOrNull().also { if (it == null) onSaved() }
    }) {
        Column(Modifier.padding(bottom = 4.dp)) { Picker("Proveedor", suppliers, supplier, { it.name }, { supplier = it }) }
        Field("Referencia del proveedor", reference, { reference = it.take(60) })
        Field("Días de entrega", days, { days = it }); Field("Válida por (días)", validDays, { validDays = it })
        r.lines.forEachIndexed { i, l -> Field("Precio unitario · ${itemName(l.itemId)} (x ${l.quantity})", costs[i], { costs[i] = it }) }
    }
}

@Composable
private fun RequisitionDialog(erp: ErpApi, items: List<InvItem>, onDismiss: () -> Unit, onCreated: () -> Unit) {
    var reason by remember { mutableStateOf("") }
    var item by remember { mutableStateOf<InvItem?>(null) }
    var quantity by remember { mutableStateOf("") }
    val lines = remember { mutableStateListOf<Pair<InvItem, String>>() }
    val q = positive(quantity, 3)
    FormDialog("Nueva requisición", "Enviar", reason.isNotBlank() && lines.isNotEmpty(), onDismiss, {
        erp.createRequisition(RequisitionBody(reason.trim(), lines.map { RequisitionLineBody(it.first.id, it.second) })).errorOrNull().also { if (it == null) onCreated() }
    }) {
        Field("Motivo", reason, { reason = it.take(500) }, 2)
        lines.forEach { l -> GlassRow("${l.first.sku} · ${l.first.name}", "Cantidad ${l.second}", trailing = { OutlinedButton(onClick = { lines.remove(l) }) { Text("Quitar") } }) }
        Picker("Ítem", items, item, { "${it.sku} · ${it.name}" }, { item = it })
        Field("Cantidad", quantity, { quantity = it })
        OutlinedButton(enabled = item != null && q != null, onClick = { lines += item!! to q!!; item = null; quantity = "" }) { Text("Agregar línea") }
    }
}
