package org.stuvvion.stuverp.features.erp

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import org.stuvvion.stuverp.core.http.ApiResult
import org.stuvvion.stuverp.ui.ConfirmDialog
import org.stuvvion.stuverp.ui.FormDialog
import org.stuvvion.stuverp.ui.GlassCard
import org.stuvvion.stuverp.ui.GlassRow
import org.stuvvion.stuverp.ui.InfoRow
import org.stuvvion.stuverp.ui.Loader
import org.stuvvion.stuverp.ui.Picker
import org.stuvvion.stuverp.ui.Row2
import org.stuvvion.stuverp.ui.SectionTitle
import org.stuvvion.stuverp.ui.day
import org.stuvvion.stuverp.ui.errorOrNull
import org.stuvvion.stuverp.ui.money
import org.stuvvion.stuverp.ui.rememberLoader

/** Fecha AAAA-MM-DD válida, o null. */
internal fun isoDate(text: String): String? = text.trim().let { t -> if (runCatching { LocalDate.parse(t) }.isSuccess) t else null }

/** Devuelve el mensaje de error; si no lo hay, recarga. */
private fun ApiResult<*>.then(vararg reload: Loader<*>): String? = errorOrNull().also { e -> if (e == null) reload.forEach { it.reload() } }

private fun label(code: String) = when (code) {
    "NEW" -> "Nueva"; "QUALIFIED" -> "Calificada"; "PROPOSAL" -> "Propuesta"; "WON" -> "Ganada"; "LOST" -> "Perdida"
    "CALL" -> "Llamada"; "EMAIL" -> "Correo"; "MEETING" -> "Reunión"; "TASK" -> "Tarea"; "NOTE" -> "Nota"
    "PLANNED" -> "Planificado"; "ACTIVE" -> "Activo"; "ON_HOLD" -> "En pausa"; "CLOSED" -> "Cerrado"
    "TODO" -> "Por hacer"; "DOING" -> "En curso"; "DONE" -> "Terminado"
    "OPEN" -> "Abierta"; "CANCELLED" -> "Cancelado"; "PREVENTIVE" -> "Preventivo"; "CORRECTIVE" -> "Correctivo"
    "DISPATCHED" -> "En camino"; "DELIVERED" -> "Entregado"; "FAILED" -> "No entregado"
    "SIN_SEGUIMIENTO" -> "Sin seguimiento"; "VENCIDA" -> "Vencida"; "HOY" -> "Para hoy"
    else -> code
}

// ---------------- CRM ----------------
@Composable
internal fun CrmSection(erp: ErpApi, access: ErpAccess, today: LocalDate) {
    val list = rememberLoader(Unit) { erp.opportunities() }
    val pipeline = rememberLoader(Unit) { erp.pipeline() }
    val follow = rememberLoader(Unit) { erp.followUps() }
    val writes = access.can(ErpPermission.AR_WRITE)
    var creating by remember { mutableStateOf(false) }
    var open by remember { mutableStateOf<String?>(null) }

    SectionTitle("Embudo")
    Load(pipeline) { rows -> GlassCard(Modifier.fillMaxWidth()) { rows.filter { it.count > 0 }.forEach { s -> GlassRow(label(s.stage), "${s.count} · ponderado ${money(s.weighted)}", trailing = { Text(money(s.amount)) }) } } }
    follow.data?.takeIf { it.isNotEmpty() }?.let { rows ->
        SectionTitle("Seguimientos")
        GlassCard(Modifier.fillMaxWidth()) { rows.forEach { f -> GlassRow(f.opportunity.title, label(f.reason) + (f.nextDue?.let { " · ${day(it)}" } ?: ""), onClick = { open = f.opportunity.id }) } }
    }
    SectionTitle("Oportunidades")
    if (writes) Button(onClick = { creating = true }) { Text("Nueva oportunidad") }
    Load(list, empty = { it.isEmpty() }) { rows ->
        GlassCard(Modifier.fillMaxWidth()) {
            rows.forEach { o -> GlassRow(o.title, "${label(o.stage)} · ${money(o.amount)}" + (o.contactName?.let { " · $it" } ?: ""), onClick = { open = if (open == o.id) null else o.id }) }
        }
        rows.firstOrNull { it.id == open }?.let { o -> key(o.id) { OpportunityDetail(erp, access, o, today) { list.reload(); pipeline.reload(); follow.reload() } } }
    }
    if (creating) {
        var title by remember { mutableStateOf("") }; var contact by remember { mutableStateOf("") }; var amount by remember { mutableStateOf("") }
        val a = decimal(amount, 2)
        FormDialog("Nueva oportunidad", "Crear", title.isNotBlank() && a != null, { creating = false }, {
            erp.createOpportunity(OpportunityBody(title.trim(), contactName = contact.trim().ifEmpty { null }, amount = a!!)).then(list, pipeline, follow)
        }) { Field("Título", title, { title = it.take(200) }); Field("Contacto", contact, { contact = it.take(150) }); Field("Monto estimado", amount, { amount = it }) }
    }
}

@Composable
private fun OpportunityDetail(erp: ErpApi, access: ErpAccess, o: Opportunity, today: LocalDate, onChanged: () -> Unit) {
    val activities = rememberLoader(o.id) { erp.activities(o.id) }
    val writes = access.can(ErpPermission.AR_WRITE)
    val closed = o.stage == "WON" || o.stage == "LOST"
    var moving by remember { mutableStateOf(false) }
    var noting by remember { mutableStateOf(false) }
    var quoting by remember { mutableStateOf(false) }

    SectionTitle(o.title)
    if (writes) Row2 {
        OutlinedButton(onClick = { noting = true }) { Text("Actividad") }
        if (!closed) OutlinedButton(onClick = { moving = true }) { Text("Etapa") }
        if (!closed && o.orderId == null && access.can(ErpPermission.INV_READ)) Button(onClick = { quoting = true }) { Text("Cotizar") }
    }
    Load(activities, empty = { it.isEmpty() }) { rows ->
        GlassCard(Modifier.fillMaxWidth()) {
            rows.forEach { a -> GlassRow(a.note, label(a.type) + (a.dueDate?.let { " · ${day(it)}" } ?: "") + if (a.doneAt != null) " · Hecha" else "", trailing = {
                if (writes && a.doneAt == null && a.dueDate != null) {
                    var done by remember(a.id) { mutableStateOf(false) }
                    TextButton(onClick = { done = true }) { Text("Hecha") }
                    if (done) ConfirmDialog("Completar actividad", a.note, "Completar", { done = false }) { erp.completeActivity(a.id).then(activities).also { if (it == null) onChanged() } }
                }
            }) }
        }
    }
    if (noting) {
        var type by remember { mutableStateOf("CALL") }; var note by remember { mutableStateOf("") }; var due by remember { mutableStateOf("") }
        val d = isoDate(due)
        FormDialog("Actividad", "Guardar", note.isNotBlank() && (due.isBlank() || d != null), { noting = false }, {
            erp.addActivity(o.id, ActivityBody(type, note.trim(), d)).then(activities).also { if (it == null) onChanged() }
        }) {
            Picker("Tipo", listOf("CALL", "EMAIL", "MEETING", "TASK", "NOTE"), type, ::label, { type = it ?: type })
            Field("Detalle", note, { note = it.take(1000) }, 2); Field("Fecha de seguimiento (AAAA-MM-DD)", due, { due = it })
        }
    }
    if (moving) {
        var stage by remember { mutableStateOf<String?>(null) }; var why by remember { mutableStateOf("") }
        FormDialog("Cambiar etapa", "Guardar", stage != null && (stage != "LOST" || why.isNotBlank()), { moving = false }, {
            erp.moveOpportunity(o.id, StageBody(stage!!, why.trim().ifEmpty { null })).errorOrNull().also { if (it == null) onChanged() }
        }) {
            Picker("Etapa", listOf("NEW", "QUALIFIED", "PROPOSAL", "WON", "LOST") - o.stage, stage, ::label, { stage = it })
            if (stage == "LOST") Field("Motivo de la pérdida", why, { why = it.take(300) })
        }
    }
    if (quoting) {
        val customers = rememberLoader(Unit) { erp.customers() }
        val items = rememberLoader(Unit) { erp.items() }
        var customer by remember { mutableStateOf<Customer?>(null) }; var item by remember { mutableStateOf<InvItem?>(null) }
        var quantity by remember { mutableStateOf("") }; var price by remember { mutableStateOf("") }; var vat by remember { mutableStateOf("15") }
        val q = positive(quantity, 3); val p = decimal(price, 4); val v = decimal(vat, 2)?.takeIf { it.toDouble() <= 100 }
        FormDialog("Cotizar", "Crear cotización", (o.customerId != null || customer != null) && item != null && q != null && p != null && v != null, { quoting = false }, {
            erp.quoteOpportunity(o.id, CrmQuoteBody(customer?.id, today.plus(DatePeriod(days = 15)).toString(), listOf(SoLineBody(item!!.id, q!!, p!!, vatRate = v!!)))).errorOrNull().also { if (it == null) onChanged() }
        }) {
            if (o.customerId == null) Picker("Cliente", customers.data.orEmpty().filter { it.active }, customer, { it.name }, { customer = it })
            Picker("Ítem", items.data.orEmpty(), item, { "${it.sku} · ${it.name}" }, { item = it })
            Field("Cantidad", quantity, { quantity = it }); Field("Precio unitario", price, { price = it }); Field("IVA %", vat, { vat = it })
            Text("Queda como pedido en Pedidos, donde puedes agregarle el resto del proceso.")
        }
    }
}

// ---------------- Proyectos ----------------
@Composable
internal fun ProjectsSection(erp: ErpApi, access: ErpAccess, today: LocalDate) {
    val list = rememberLoader(Unit) { erp.projects() }
    val writes = access.can(ErpPermission.PRJ_WRITE)
    var creating by remember { mutableStateOf(false) }
    var open by remember { mutableStateOf<String?>(null) }

    if (writes) Button(onClick = { creating = true }) { Text("Nuevo proyecto") }
    Load(list, empty = { it.isEmpty() }) { rows ->
        GlassCard(Modifier.fillMaxWidth()) { rows.forEach { p -> GlassRow("${p.code} · ${p.name}", "${label(p.status)} · presupuesto ${money(p.budget)}", onClick = { open = if (open == p.id) null else p.id }) } }
        rows.firstOrNull { it.id == open }?.let { p -> key(p.id) { ProjectView(erp, access, p, today) { list.reload() } } }
    }
    if (creating) {
        var code by remember { mutableStateOf("") }; var name by remember { mutableStateOf("") }; var start by remember { mutableStateOf(today.toString()) }
        var budget by remember { mutableStateOf("") }; var hourly by remember { mutableStateOf("0") }
        val b = decimal(budget, 2); val h = decimal(hourly, 2)
        FormDialog("Nuevo proyecto", "Crear", code.isNotBlank() && name.isNotBlank() && isoDate(start) != null && b != null && h != null, { creating = false }, {
            erp.createProject(ProjectBody(code.trim(), name.trim(), startDate = isoDate(start)!!, budget = b!!, hourlyCost = h!!)).then(list)
        }) {
            Field("Código", code, { code = it.take(20) }); Field("Nombre", name, { name = it.take(200) }); Field("Inicio (AAAA-MM-DD)", start, { start = it })
            Field("Presupuesto", budget, { budget = it }); Field("Costo por hora", hourly, { hourly = it })
        }
    }
}

@Composable
private fun ProjectView(erp: ErpApi, access: ErpAccess, p: Project, today: LocalDate, onChanged: () -> Unit) {
    val detail = rememberLoader(p.id) { erp.project(p.id) }
    val writes = access.can(ErpPermission.PRJ_WRITE)
    var adding by remember { mutableStateOf(false) }
    var changing by remember { mutableStateOf(false) }
    var task by remember { mutableStateOf<ProjectTask?>(null) }

    SectionTitle(p.name)
    Load(detail) { d ->
        val s = d.summary
        GlassCard(Modifier.fillMaxWidth()) {
            InfoRow("Avance", "${s.progress} %"); InfoRow("Horas", s.hours); InfoRow("Costo de horas", money(s.laborCost)); InfoRow("Costo contable", money(s.accountingCost))
            InfoRow("Costo total", money(s.totalCost)); InfoRow("Disponible", money(s.remainingBudget)); InfoRow("Tareas vencidas", s.overdueTasks.toString())
        }
        Row2 {
            if (writes) { OutlinedButton(onClick = { adding = true }) { Text("Nueva tarea") }; OutlinedButton(onClick = { changing = true }) { Text("Estado") } }
        }
        GlassCard(Modifier.fillMaxWidth()) {
            d.tasks.forEach { t -> GlassRow(t.title, "${label(t.status)} · ${t.loggedHours} de ${t.estimatedHours} h" + (t.dueDate?.let { " · ${day(it)}" } ?: ""), onClick = { task = t }) }
        }
    }
    if (adding) {
        var title by remember { mutableStateOf("") }; var due by remember { mutableStateOf("") }; var hours by remember { mutableStateOf("0") }
        val h = decimal(hours, 2)
        FormDialog("Nueva tarea", "Crear", title.isNotBlank() && h != null && (due.isBlank() || isoDate(due) != null), { adding = false }, {
            erp.addTask(p.id, TaskBody(title.trim(), isoDate(due), h!!)).then(detail)
        }) { Field("Tarea", title, { title = it.take(200) }); Field("Vence (AAAA-MM-DD, opcional)", due, { due = it }); Field("Horas estimadas", hours, { hours = it }) }
    }
    if (changing) {
        var status by remember { mutableStateOf<String?>(null) }
        FormDialog("Estado del proyecto", "Guardar", status != null, { changing = false }, { erp.setProjectStatus(p.id, status!!).errorOrNull().also { if (it == null) { detail.reload(); onChanged() } } }) {
            Picker("Estado", listOf("PLANNED", "ACTIVE", "ON_HOLD", "CLOSED") - p.status, status, ::label, { status = it })
        }
    }
    task?.let { t ->
        var status by remember(t.id) { mutableStateOf(t.status) }; var hours by remember(t.id) { mutableStateOf("") }; var note by remember(t.id) { mutableStateOf("") }
        val h = positive(hours, 2)
        val logs = access.can(ErpPermission.WF_SUBMIT)
        FormDialog(t.title, "Guardar", (hours.isBlank() || h != null) && (h != null || status != t.status), { task = null }, {
            var error = if (status != t.status) erp.setTaskStatus(t.id, status).errorOrNull() else null
            if (error == null && h != null) error = erp.logTime(t.id, TimeBody(today.toString(), h, note.trim().ifEmpty { null })).errorOrNull()
            detail.reload()
            error
        }) {
            if (writes) Picker("Estado", listOf("TODO", "DOING", "DONE"), status, ::label, { status = it ?: status })
            if (logs) { Field("Horas trabajadas hoy", hours, { hours = it }); Field("Nota", note, { note = it.take(300) }) }
        }
    }
}

// ---------------- Mantenimiento ----------------
@Composable
internal fun MaintenanceSection(erp: ErpApi, access: ErpAccess, today: LocalDate) {
    val equipment = rememberLoader(Unit) { erp.equipment() }
    val orders = rememberLoader(Unit) { erp.workOrders() }
    val writes = access.can(ErpPermission.MNT_WRITE)
    var creating by remember { mutableStateOf(false) }
    var chosen by remember { mutableStateOf<Equipment?>(null) }
    var completing by remember { mutableStateOf<WorkOrder?>(null) }
    var cancelling by remember { mutableStateOf<WorkOrder?>(null) }
    var generating by remember { mutableStateOf(false) }
    fun name(id: String) = equipment.data?.firstOrNull { it.id == id }?.name ?: "Equipo"

    SectionTitle("Órdenes de trabajo")
    if (writes) OutlinedButton(onClick = { generating = true }) { Text("Generar preventivos de los próximos 30 días") }
    Load(orders, empty = { it.isEmpty() }) { rows ->
        GlassCard(Modifier.fillMaxWidth()) {
            rows.forEach { w -> GlassRow("N.º ${w.number} · ${name(w.equipmentId)}", "${label(w.type)} · ${label(w.status)} · ${day(w.dueDate)} · ${w.description}", trailing = {
                if (writes && w.status == "OPEN") Row2 { TextButton(onClick = { completing = w }) { Text("Cerrar") }; TextButton(onClick = { cancelling = w }) { Text("Anular") } }
            }) }
        }
    }
    SectionTitle("Equipos")
    if (writes) Button(onClick = { creating = true }) { Text("Nuevo equipo") }
    Load(equipment, empty = { it.isEmpty() }) { rows ->
        GlassCard(Modifier.fillMaxWidth()) { rows.forEach { e -> GlassRow("${e.code} · ${e.name}", e.location ?: "", onClick = if (writes) ({ chosen = e }) else null) } }
    }
    if (generating) ConfirmDialog("Generar preventivos", "Se crean las órdenes de los planes que vencen hasta ${today.plus(DatePeriod(days = 30))}.", "Generar", { generating = false }) {
        erp.generateWorkOrders(today.plus(DatePeriod(days = 30)).toString()).then(orders)
    }
    if (creating) {
        var code by remember { mutableStateOf("") }; var name by remember { mutableStateOf("") }; var place by remember { mutableStateOf("") }
        FormDialog("Nuevo equipo", "Crear", code.isNotBlank() && name.isNotBlank(), { creating = false }, {
            erp.createEquipment(EquipmentBody(code.trim(), name.trim(), place.trim().ifEmpty { null })).then(equipment)
        }) { Field("Código", code, { code = it.take(20) }); Field("Nombre", name, { name = it.take(200) }); Field("Ubicación", place, { place = it.take(150) }) }
    }
    chosen?.let { e ->
        var preventive by remember(e.id) { mutableStateOf(false) }; var title by remember(e.id) { mutableStateOf("") }
        var every by remember(e.id) { mutableStateOf("90") }; var date by remember(e.id) { mutableStateOf(today.toString()) }
        val n = every.trim().toIntOrNull()?.takeIf { it > 0 }
        FormDialog(e.name, "Guardar", title.isNotBlank() && isoDate(date) != null && (!preventive || n != null), { chosen = null }, {
            if (preventive) erp.addMaintenancePlan(e.id, MaintenancePlanBody(title.trim(), n!!, isoDate(date)!!)).errorOrNull()
            else erp.reportFault(FaultBody(e.id, title.trim(), isoDate(date)!!)).then(orders)
        }) {
            Picker("Registrar", listOf(false, true), preventive, { if (it) "Plan preventivo" else "Falla (orden correctiva)" }, { preventive = it == true })
            Field(if (preventive) "Tarea del plan" else "Descripción de la falla", title, { title = it.take(if (preventive) 200 else 500) })
            if (preventive) Field("Cada cuántos días", every, { every = it })
            Field(if (preventive) "Primera fecha (AAAA-MM-DD)" else "Fecha límite (AAAA-MM-DD)", date, { date = it })
        }
    }
    completing?.let { w ->
        val items = rememberLoader(Unit) { erp.items() }
        val warehouses = rememberLoader(Unit) { erp.warehouses() }
        var labor by remember(w.id) { mutableStateOf("0") }; var notes by remember(w.id) { mutableStateOf("") }
        var warehouse by remember(w.id) { mutableStateOf<Warehouse?>(null) }; var item by remember(w.id) { mutableStateOf<InvItem?>(null) }
        var quantity by remember(w.id) { mutableStateOf("") }
        val parts = remember(w.id) { mutableStateListOf<Pair<InvItem, String>>() }
        val l = decimal(labor, 2); val q = positive(quantity, 3)
        FormDialog("Cerrar orden N.º ${w.number}", "Cerrar orden", l != null && (parts.isEmpty() || warehouse != null), { completing = null }, {
            erp.completeWorkOrder(w.id, WorkDoneBody(today.toString(), warehouse?.id, parts.map { SparePartBody(it.first.id, it.second) }, l!!, notes.trim().ifEmpty { null })).then(orders)
        }) {
            Field("Costo de mano de obra", labor, { labor = it }); Field("Notas", notes, { notes = it.take(500) }, 2)
            Picker("Bodega de repuestos", warehouses.data.orEmpty().filter { it.active }, warehouse, { it.name }, { warehouse = it })
            parts.forEach { p -> GlassRow(p.first.name, "Cantidad ${p.second}", trailing = { TextButton(onClick = { parts.remove(p) }) { Text("Quitar") } }) }
            Picker("Repuesto", items.data.orEmpty(), item, { "${it.sku} · ${it.name}" }, { item = it })
            Field("Cantidad", quantity, { quantity = it })
            OutlinedButton(enabled = item != null && q != null, onClick = { parts += item!! to q!!; item = null; quantity = "" }) { Text("Agregar repuesto") }
        }
    }
    cancelling?.let { w -> ConfirmDialog("Anular orden", "N.º ${w.number}: ${w.description}", "Anular", { cancelling = null }) { erp.cancelWorkOrder(w.id).then(orders) } }
}

// ---------------- Calidad ----------------
@Composable
internal fun QualitySection(erp: ErpApi, access: ErpAccess) {
    val inspections = rememberLoader(Unit) { erp.inspections() }
    val findings = rememberLoader(Unit) { erp.nonConformities() }
    val items = rememberLoader(Unit) { if (access.can(ErpPermission.INV_READ)) erp.items() else null }
    val writes = access.can(ErpPermission.QA_WRITE)
    var creating by remember { mutableStateOf(false) }
    var closing by remember { mutableStateOf<NonConformity?>(null) }
    fun itemName(id: String) = items.data?.firstOrNull { it.id == id }?.name ?: "Ítem ${id.take(8)}"

    SectionTitle("No conformidades")
    Load(findings, empty = { it.isEmpty() }) { rows ->
        GlassCard(Modifier.fillMaxWidth()) {
            rows.forEach { n -> GlassRow("${itemName(n.itemId)} · ${label(n.status)}", n.description, trailing = {
                // Cierra una persona distinta de quien inspeccionó.
                if (writes && n.status == "OPEN" && n.createdBy != access.userId) TextButton(onClick = { closing = n }) { Text("Cerrar") }
            }) }
        }
    }
    SectionTitle("Inspecciones")
    if (writes && access.can(ErpPermission.INV_READ)) Button(onClick = { creating = true }) { Text("Nueva inspección") }
    Load(inspections, empty = { it.isEmpty() }) { rows ->
        GlassCard(Modifier.fillMaxWidth()) { rows.forEach { i -> GlassRow("${itemName(i.itemId)} · ${i.reference}", "${day(i.date)} · cantidad ${i.quantity}", trailing = { Text(if (i.passed) "Aprobada" else "Rechazada") }) } }
    }
    if (creating) {
        var item by remember { mutableStateOf<InvItem?>(null) }; var lot by remember { mutableStateOf("") }; var ref by remember { mutableStateOf("") }
        var quantity by remember { mutableStateOf("") }; var check by remember { mutableStateOf("") }; var passed by remember { mutableStateOf(true) }
        val checks = remember { mutableStateListOf<QualityCheck>() }
        val q = positive(quantity, 3)
        FormDialog("Nueva inspección", "Guardar", item != null && ref.isNotBlank() && q != null && checks.isNotEmpty(), { creating = false }, {
            erp.inspect(InspectionBody(item!!.id, lot.trim().ifEmpty { null }, ref.trim(), q!!, checks.toList())).then(inspections, findings)
        }) {
            Picker("Ítem", items.data.orEmpty(), item, { "${it.sku} · ${it.name}" }, { item = it })
            Field("Lote (opcional; si falla se bloquea)", lot, { lot = it.take(60) }); Field("Referencia", ref, { ref = it.take(100) }); Field("Cantidad", quantity, { quantity = it })
            checks.forEach { c -> GlassRow(c.name, if (c.passed) "Cumple" else "No cumple", trailing = { TextButton(onClick = { checks.remove(c) }) { Text("Quitar") } }) }
            Field("Control revisado", check, { check = it.take(150) })
            Row2 { Checkbox(passed, { passed = it }); Text("Cumple") }
            OutlinedButton(enabled = check.isNotBlank(), onClick = { checks += QualityCheck(check.trim(), passed); check = ""; passed = true }) { Text("Agregar control") }
        }
    }
    closing?.let { n ->
        var action by remember(n.id) { mutableStateOf("") }; var release by remember(n.id) { mutableStateOf(false) }
        FormDialog("Cerrar no conformidad", "Cerrar", action.isNotBlank(), { closing = null }, { erp.closeNonConformity(n.id, CloseNonConformityBody(action.trim(), release)).then(findings) }) {
            Field("Acción correctiva", action, { action = it.take(1000) }, 3)
            if (n.lotId != null) Row2 { Checkbox(release, { release = it }); Text("Liberar el lote bloqueado") }
        }
    }
}

// ---------------- Logística ----------------
@Composable
internal fun LogisticsSection(erp: ErpApi, access: ErpAccess, today: LocalDate) {
    val carriers = rememberLoader(Unit) { erp.carriers() }
    val pending = rememberLoader(Unit) { erp.pendingDeliveries() }
    val shipments = rememberLoader(Unit) { erp.shipments() }
    val writes = access.can(ErpPermission.LOG_WRITE)
    var planning by remember { mutableStateOf(false) }
    var newCarrier by remember { mutableStateOf(false) }
    var open by remember { mutableStateOf<Shipment?>(null) }

    SectionTitle("Envíos")
    if (writes) Row2 { Button(onClick = { planning = true }) { Text("Planificar envío") }; OutlinedButton(onClick = { newCarrier = true }) { Text("Nuevo transportista") } }
    pending.data?.takeIf { it.isNotEmpty() }?.let { Text("${it.size} entregas sin envío") }
    Load(shipments, empty = { it.isEmpty() }) { rows ->
        GlassCard(Modifier.fillMaxWidth()) {
            rows.forEach { s -> GlassRow("N.º ${s.number} · ${s.destination}", "${label(s.status)} · ${day(s.plannedDate)} · flete ${money(s.freightCost)}" + (s.receivedBy?.let { " · recibió $it" } ?: ""),
                onClick = if (writes && s.status in setOf("PLANNED", "DISPATCHED")) ({ open = s }) else null) }
        }
    }
    if (newCarrier) {
        var id by remember { mutableStateOf("") }; var name by remember { mutableStateOf("") }
        FormDialog("Nuevo transportista", "Crear", id.isNotBlank() && name.isNotBlank(), { newCarrier = false }, { erp.createCarrier(CarrierBody(id.trim(), name.trim())).then(carriers) }) {
            Field("RUC o cédula", id, { id = it.take(20) }); Field("Nombre", name, { name = it.take(200) })
        }
    }
    if (planning) {
        var carrier by remember { mutableStateOf<Carrier?>(null) }; var destination by remember { mutableStateOf("") }; var date by remember { mutableStateOf(today.toString()) }
        var plate by remember { mutableStateOf("") }; var driver by remember { mutableStateOf("") }; var freight by remember { mutableStateOf("0") }
        val chosen = remember { mutableStateListOf<String>() }
        val f = decimal(freight, 2)
        FormDialog("Planificar envío", "Crear", carrier != null && chosen.isNotEmpty() && destination.isNotBlank() && isoDate(date) != null && f != null, { planning = false }, {
            erp.planShipment(ShipmentBody(carrier!!.id, chosen.toList(), destination.trim(), isoDate(date)!!, plate.trim().ifEmpty { null }, driver.trim().ifEmpty { null }, f!!)).then(shipments, pending)
        }) {
            Picker("Transportista", carriers.data.orEmpty(), carrier, { it.name }, { carrier = it })
            if (pending.data?.isEmpty() == true) Text("No hay entregas pendientes. Primero entrega un pedido en Pedidos.")
            pending.data.orEmpty().forEach { d -> Row2 { Checkbox(d.id in chosen, { if (it) chosen += d.id else chosen -= d.id }); Text("Pedido ${d.orderNumber} · ${d.customer} · ${d.reference}") } }
            Field("Destino", destination, { destination = it.take(300) }); Field("Fecha (AAAA-MM-DD)", date, { date = it })
            Field("Placa", plate, { plate = it.take(10) }); Field("Conductor", driver, { driver = it.take(120) }); Field("Flete", freight, { freight = it })
        }
    }
    open?.let { s ->
        val options = if (s.status == "PLANNED") listOf("Despachar", "Anular") else listOf("Entregado", "No entregado")
        var action by remember(s.id) { mutableStateOf(options.first()) }; var text by remember(s.id) { mutableStateOf("") }
        val needsText = action == "Entregado" || action == "No entregado"
        FormDialog("Envío N.º ${s.number}", "Confirmar", !needsText || text.isNotBlank(), { open = null }, {
            when (action) {
                "Despachar" -> erp.dispatchShipment(s.id, today.toString())
                "Anular" -> erp.cancelShipment(s.id)
                "Entregado" -> erp.deliverShipment(s.id, ShipmentDeliveredBody(today.toString(), text.trim()))
                else -> erp.failShipment(s.id, text.trim())
            }.then(shipments, pending)
        }) {
            Picker("Acción", options, action, { it }, { action = it ?: action })
            if (needsText) Field(if (action == "Entregado") "Quién recibió" else "Motivo", text, { text = it.take(if (action == "Entregado") 120 else 300) })
        }
    }
}
