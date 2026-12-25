package org.stuvvion.stuverp.features.erp

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.datetime.LocalDate
import org.stuvvion.stuverp.core.http.ApiResult
import org.stuvvion.stuverp.core.http.userMessage
import org.stuvvion.stuverp.ui.FormDialog
import org.stuvvion.stuverp.ui.Picker
import org.stuvvion.stuverp.ui.rememberLoader

/** Ingresa a bodega lo recibido de una orden aprobada. */
@Composable
internal fun ReceiveDialog(erp: ErpApi, order: PurchaseOrder, today: LocalDate, onDismiss: () -> Unit, onReceived: () -> Unit) {
    val warehouses = rememberLoader(Unit) { erp.warehouses() }
    val items = rememberLoader(Unit) { erp.items() }
    var warehouse by remember { mutableStateOf<Warehouse?>(null) }
    val pending = remember(order.id) { order.lines.filter { it.pending.toDouble() > 0 } }
    val quantities = remember(order.id) { mutableStateListOf(*pending.map { it.pending }.toTypedArray()) }
    val lots = remember(order.id) { mutableStateListOf(*Array(pending.size) { "" }) }
    val expiries = remember(order.id) { mutableStateListOf(*Array(pending.size) { "" }) }
    // La referencia sale de lo ya recibido: reintentar tras un corte de red no duplica el ingreso.
    val ref = remember(order.id) { "APP-${order.number}-" + order.lines.joinToString("-") { it.receivedQty }.hashCode().toUInt().toString(16) }
    val valid = warehouse != null && quantities.any { positive(it, 3) != null } && quantities.all { decimal(it, 3) != null } && expiries.all { it.isBlank() || isoDate(it) != null }
    FormDialog("Recibir orden N.º ${order.number}", "Recibir", valid, onDismiss, {
        val lines = pending.mapIndexedNotNull { i, l ->
            positive(quantities[i], 3)?.let { q -> ReceiveLineBody(l.lineNo, q, if (lots[i].isBlank()) emptyList() else listOf(LotBody(lots[i].trim(), q, isoDate(expiries[i])))) }
        }
        when (val r = erp.receivePurchaseOrder(order.id, ReceiveBody(ref, warehouse!!.id, today.toString(), lines))) {
            is ApiResult.Success -> { onReceived(); null }
            is ApiResult.Failure -> r.error.userMessage()
        }
    }) {
        Picker("Bodega", warehouses.data.orEmpty().filter { it.active }, warehouse, { it.name }, { warehouse = it })
        pending.forEachIndexed { i, l ->
            val name = items.data?.firstOrNull { it.id == l.itemId }?.name ?: "Línea ${l.lineNo}"
            Field("$name · cantidad recibida", quantities[i], { quantities[i] = it })
            Field("Lote (si lleva lote o serie)", lots[i], { lots[i] = it.take(60) })
            if (lots[i].isNotBlank()) Field("Caducidad (AAAA-MM-DD, opcional)", expiries[i], { expiries[i] = it })
        }
    }
}
