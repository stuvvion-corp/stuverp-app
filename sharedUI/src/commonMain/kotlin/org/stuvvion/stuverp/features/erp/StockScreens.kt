package org.stuvvion.stuverp.features.erp

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import org.stuvvion.stuverp.ui.FormDialog
import org.stuvvion.stuverp.ui.GlassCard
import org.stuvvion.stuverp.ui.GlassRow
import org.stuvvion.stuverp.ui.Picker
import org.stuvvion.stuverp.ui.SectionTitle
import org.stuvvion.stuverp.ui.day
import org.stuvvion.stuverp.ui.errorOrNull
import org.stuvvion.stuverp.ui.rememberLoader

/** Lotes que vencen en los próximos 60 días, con su trazabilidad. */
@Composable
internal fun ExpiringLots(erp: ErpApi) {
    val lots = rememberLoader(Unit) { erp.expiringLots(60) }
    val items = rememberLoader(Unit) { erp.items() }
    var open by remember { mutableStateOf<String?>(null) }
    SectionTitle("Lotes por vencer (60 días)")
    Load(lots, empty = { it.isEmpty() }) { rows ->
        GlassCard(Modifier.fillMaxWidth()) {
            rows.forEach { b ->
                val item = items.data?.firstOrNull { it.id == b.lot.itemId }?.name ?: "Ítem"
                GlassRow("$item · ${b.lot.code}", "Vence ${day(b.lot.expiry)} · cantidad ${b.quantity}" + if (b.lot.blocked) " · Bloqueado" else "",
                    onClick = { open = if (open == b.lot.id) null else b.lot.id })
            }
        }
        rows.firstOrNull { it.lot.id == open }?.let { b ->
            val trace = rememberLoader(b.lot.id) { erp.lotTrace(b.lot.id) }
            SectionTitle("Movimientos del lote ${b.lot.code}")
            Load(trace, empty = { it.isEmpty() }) { t -> GlassCard(Modifier.fillMaxWidth()) { t.forEach { m -> GlassRow("N.º ${m.number} · ${m.reference ?: m.type}", day(m.date), trailing = { Text(m.quantity) }) } } }
        }
    }
}

@Composable
internal fun NewBomButton(erp: ErpApi, onCreated: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Button(onClick = { open = true }) { Text("Nueva receta") }
    if (!open) return
    val items = rememberLoader(Unit) { erp.items() }
    var name by remember { mutableStateOf("") }; var product by remember { mutableStateOf<InvItem?>(null) }; var output by remember { mutableStateOf("1") }
    var item by remember { mutableStateOf<InvItem?>(null) }; var quantity by remember { mutableStateOf("") }; var scrap by remember { mutableStateOf("0") }
    val lines = remember { mutableStateListOf<Pair<InvItem, BomLine>>() }
    val out = positive(output, 3); val q = positive(quantity, 3); val s = decimal(scrap, 2)?.takeIf { it.toDouble() <= 100 }
    FormDialog("Nueva receta", "Crear", name.isNotBlank() && product != null && out != null && lines.isNotEmpty(), { open = false }, {
        erp.createBom(BomBody(name.trim(), product!!.id, out!!, lines.map { it.second })).errorOrNull().also { if (it == null) onCreated() }
    }) {
        Field("Nombre", name, { name = it.take(150) })
        Picker("Producto terminado", items.data.orEmpty(), product, { "${it.sku} · ${it.name}" }, { product = it })
        Field("Cantidad que produce", output, { output = it })
        lines.forEach { l -> GlassRow(l.first.name, "Cantidad ${l.second.quantity} · merma ${l.second.scrapPct} %", trailing = { TextButton(onClick = { lines.remove(l) }) { Text("Quitar") } }) }
        Picker("Componente", items.data.orEmpty(), item, { "${it.sku} · ${it.name}" }, { item = it })
        Field("Cantidad", quantity, { quantity = it }); Field("Merma %", scrap, { scrap = it })
        OutlinedButton(enabled = item != null && q != null && s != null, onClick = { lines += item!! to BomLine(item!!.id, q!!, s!!); item = null; quantity = ""; scrap = "0" }) { Text("Agregar componente") }
    }
}
