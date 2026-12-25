package org.stuvvion.stuverp.features.erp

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlinx.datetime.number
import org.stuvvion.stuverp.core.http.ApiResult
import org.stuvvion.stuverp.core.http.userMessage
import org.stuvvion.stuverp.ui.CopyableFile
import org.stuvvion.stuverp.ui.FormDialog
import org.stuvvion.stuverp.ui.GlassCard
import org.stuvvion.stuverp.ui.GlassRow
import org.stuvvion.stuverp.ui.InfoRow
import org.stuvvion.stuverp.ui.Picker
import org.stuvvion.stuverp.ui.Row2
import org.stuvvion.stuverp.ui.SectionTitle
import org.stuvvion.stuverp.ui.day
import org.stuvvion.stuverp.ui.errorOrNull
import org.stuvvion.stuverp.ui.money
import org.stuvvion.stuverp.ui.rememberLoader

/** Formulario 104 (casilleros para digitar) y ATS. Los códigos del anexo los elige el contador; el archivo se revisa antes de subirlo. */
@Composable
internal fun TaxSection(erp: ErpApi, access: ErpAccess, today: LocalDate) {
    val previous = remember { today.minus(DatePeriod(months = 1)) }
    var year by remember { mutableIntStateOf(previous.year) }
    var month by remember { mutableIntStateOf(previous.month.number) }
    val boxes = rememberLoader(year to month) { erp.vatBoxes(year, month) }
    val bills = rememberLoader(Unit) { if (access.can(ErpPermission.PUR_READ)) erp.bills() else null }
    var purchase by remember { mutableStateOf<SupplierBill?>(null) }
    var generating by remember { mutableStateOf(false) }
    var file by remember(year to month) { mutableStateOf<AtsFile?>(null) }
    val period = "$year-${month.toString().padStart(2, '0')}"

    Row2 {
        OutlinedButton(onClick = { if (month == 1) { month = 12; year-- } else month-- }) { Text("‹ Mes anterior") }
        OutlinedButton(enabled = year < today.year || month < today.month.number, onClick = { if (month == 12) { month = 1; year++ } else month++ }) { Text("Mes siguiente ›") }
    }
    SectionTitle("Formulario 104 · $period")
    Load(boxes) { v ->
        GlassCard(Modifier.fillMaxWidth()) {
            v.boxes.forEach { b -> GlassRow("${b.box} · ${b.concept}", b.description, trailing = { Text(b.value) }) }
        }
        v.warnings.forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
    }
    SectionTitle("ATS · $period")
    Button(onClick = { generating = true }) { Text("Generar XML") }
    file?.let { f ->
        Column(Modifier.padding(vertical = 8.dp)) { InfoRow("Compras", f.purchases.toString()); InfoRow("Líneas de ventas", f.saleLines.toString()) }
        f.warnings.forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
        CopyableFile(f.fileName, f.content)
    }
    if (access.can(ErpPermission.PUR_WRITE)) Load(bills) { rows ->
        val ofMonth = rows.filter { it.billDate.startsWith(period) }
        SectionTitle("Datos ATS de las compras del mes")
        if (ofMonth.isEmpty()) Text("No hay compras registradas en $period")
        else GlassCard(Modifier.fillMaxWidth()) { ofMonth.forEach { b -> GlassRow(b.number, "${day(b.billDate)} · ${money(b.total)}", trailing = { TextButton(onClick = { purchase = b }) { Text("Completar") } }) } }
    }
    if (generating) {
        var ruc by remember { mutableStateOf("") }; var branches by remember { mutableStateOf("001") }
        val list = branches.split(',').map { it.trim() }.filter { it.isNotEmpty() }
        FormDialog("Generar ATS $period", "Generar", ruc.length == 13 && ruc.all { it.isDigit() } && list.isNotEmpty(), { generating = false }, {
            when (val r = erp.generateAts(year, month, AtsBody(ruc, list))) {
                is ApiResult.Success -> { file = r.value; null }
                is ApiResult.Failure -> r.error.userMessage()
            }
        }) { Field("RUC del contribuyente", ruc, { ruc = it.take(13) }); Field("Establecimientos (001, 002)", branches, { branches = it }) }
    }
    purchase?.let { PurchaseAtsForm(erp, it) { purchase = null } }
}

@Composable
private fun PurchaseAtsForm(erp: ErpApi, bill: SupplierBill, onDismiss: () -> Unit) {
    val names = listOf("Código de sustento", "Tipo de comprobante", "Autorización", "Forma de pago (vacío si no aplica)",
        "Base no objeto de IVA", "Base 0 %", "Base gravada", "Base exenta", "ICE",
        "IVA retenido 10 %", "IVA retenido 20 %", "IVA retenido 30 %", "IVA retenido 50 %", "IVA retenido 70 %", "IVA retenido 100 %",
        "Código de retención de renta", "Base retención", "Porcentaje", "Valor retenido",
        "Retención: establecimiento", "Retención: punto de emisión", "Retención: secuencial", "Retención: autorización", "Retención: fecha (AAAA-MM-DD)")
    val values = remember(bill.id) {
        names.indices.map { i -> mutableStateOf(when (i) { 1 -> "01"; 6 -> bill.subtotal; in 4..14 -> "0"; else -> "" }) }
    }
    var related by remember(bill.id) { mutableStateOf(false) }
    fun v(i: Int) = values[i].value.trim()
    val amounts = (4..14).map { decimal(v(it), 2) }
    val hasAir = (15..18).any { v(it).isNotEmpty() }
    val hasDoc = (19..23).any { v(it).isNotEmpty() }
    val valid = (0..2).all { v(it).isNotEmpty() } && amounts.all { it != null } &&
        (!hasAir || (v(15).isNotEmpty() && (16..18).all { decimal(v(it), 2) != null })) &&
        (!hasDoc || ((19..22).all { v(it).isNotEmpty() } && isoDate(v(23)) != null))
    FormDialog("Compra ${bill.number}", "Guardar", valid, onDismiss, {
        val a = amounts.map { it!! }
        erp.savePurchaseAts(bill.id, day(bill.billDate), PurchaseAtsBody(v(0), v(1), v(2), related, a[0], a[1], a[2], a[3], a[4], a[5], a[6], a[7], a[8], a[9], a[10],
            listOfNotNull(v(3).ifEmpty { null }),
            if (hasAir) listOf(AtsAirBody(v(15), decimal(v(16), 2)!!, decimal(v(17), 2)!!, decimal(v(18), 2)!!)) else emptyList(),
            if (hasDoc) AtsRetentionBody(v(19), v(20), v(21), v(22), v(23)) else null)).errorOrNull()
    }) {
        Text("Usa los códigos del catálogo ATS del SRI.")
        names.forEachIndexed { i, n -> Field(n, values[i].value, { values[i].value = it }) }
        Row2 { Checkbox(related, { related = it }); Text("Parte relacionada") }
    }
}

private enum class Import(val title: String, val columns: String) {
    CUSTOMERS("Clientes", "tipo_id,identificacion,nombre (tipo_id: 04 RUC, 05 cédula, 06 pasaporte)"), SUPPLIERS("Proveedores", "ruc,nombre"),
    ITEMS("Productos", "sku,nombre,unidad"), OPENING_STOCK("Saldos iniciales de bodega", "sku,bodega,cantidad,costo_unitario"),
}

/** Carga masiva: se pega el CSV. Reintentar el mismo archivo no duplica registros. */
@Composable
internal fun ImportSection(erp: ErpApi, today: LocalDate) {
    var type by remember { mutableStateOf(Import.CUSTOMERS) }
    var csv by remember { mutableStateOf("") }
    var account by remember { mutableStateOf("") }
    var result by remember { mutableStateOf<BulkResult?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    Picker("Qué cargar", Import.entries, type, { it.title }, { type = it ?: type; result = null; error = null })
    Text("Primera fila: ${type.columns}", style = MaterialTheme.typography.bodySmall)
    Field("Pega aquí el CSV", csv, { csv = it.take(2_000_000) }, 6)
    if (type == Import.OPENING_STOCK) Field("Cuenta de contrapartida (la define tu contador)", account, { account = it.take(20) })
    Button(enabled = csv.isNotBlank() && !busy && (type != Import.OPENING_STOCK || account.isNotBlank()), onClick = {
        busy = true; error = null; result = null
        scope.launch {
            val stock = type == Import.OPENING_STOCK
            when (val r = erp.bulkImport(type.name, BulkCsvBody(csv, if (stock) today.toString() else null, account.trim().ifEmpty { null }.takeIf { stock }))) {
                is ApiResult.Success -> result = r.value
                is ApiResult.Failure -> error = r.error.userMessage()
            }
            busy = false
        }
    }) { Text(if (busy) "Cargando…" else "Cargar") }
    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    result?.let { r ->
        GlassCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) { InfoRow("Filas", r.rows.toString()); InfoRow("Cargadas", r.imported.toString()); InfoRow("Ya existían", r.alreadyExisting.toString()); InfoRow("Con error", r.failed.toString()) }
            r.issues.take(100).forEach { GlassRow("Fila ${it.row}", it.message) }
        }
    }
}
