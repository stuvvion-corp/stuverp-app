package org.stuvvion.stuverp.features.observability

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import org.stuvvion.stuverp.di.AppContainer
import org.stuvvion.stuverp.ui.CardColumns
import org.stuvvion.stuverp.ui.GlassCard
import org.stuvvion.stuverp.ui.GlassPill
import org.stuvvion.stuverp.ui.GlassRow
import org.stuvvion.stuverp.ui.InfoRow
import org.stuvvion.stuverp.ui.Screen
import org.stuvvion.stuverp.ui.SectionTitle
import org.stuvvion.stuverp.ui.StateBox
import org.stuvvion.stuverp.ui.dateTime
import org.stuvvion.stuverp.ui.rememberLoader

private enum class Period(val key: String, val label: String) { Day("24h", "24 horas"), Week("7d", "7 días"), Month("30d", "30 días") }
private enum class Section(val label: String) { Overview("Resumen"), Requests("Peticiones") }
private enum class Filter(val label: String, val minStatus: Int) { All("Todas", 0), Errors("Con error", 400), Server("Error del servidor", 500) }

@Composable
fun ObservabilityScreen(container: AppContainer) {
    val api = container.observability
    var period by remember { mutableStateOf(Period.Week) }
    var section by remember { mutableStateOf(Section.Overview) }
    Screen("Observabilidad", "Cómo usa tu organización el ERP") {
        Choice(Section.entries, section, { it.label }) { section = it }
        Choice(Period.entries, period, { it.label }) { period = it }
        when (section) {
            Section.Overview -> Overview(api, period.key)
            Section.Requests -> Requests(api, period.key)
        }
    }
}

@Composable
private fun Overview(api: ObservabilityApi, period: String) {
    val overview = rememberLoader(period) { api.overview(period) }
    StateBox(overview.loading, overview.error, onRetry = { overview.reload() }) {
        val d = overview.data ?: return@StateBox
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            CardColumns {
                Facts(
                    "Personas activas" to "${d.totals.users}", "Personas en el periodo anterior" to "${d.previous.users}",
                    "Peticiones" to "${d.totals.requests}", "Peticiones en el periodo anterior" to "${d.previous.requests}",
                )
                Facts(
                    "Rechazadas" to "${d.totals.errors4xx}", "Error del servidor" to "${d.totals.errors5xx}",
                    "La mitad responde en" to "${d.totals.p50Ms} ms", "El 95 % responde en" to "${d.totals.p95Ms} ms",
                )
            }
            if (d.routes.isNotEmpty()) {
                SectionTitle("Rutas más usadas")
                GlassCard(Modifier.fillMaxWidth()) {
                    d.routes.forEach { r -> GlassRow("${r.method} ${r.route}", "95 % en ${r.p95Ms} ms. ${errors(r.errors4xx + r.errors5xx)}", trailing = { Text("${r.requests}") }) }
                }
            }
        }
    }
}

/** Paginada hacia atrás por id. Cambiar de periodo o de filtro empieza de nuevo. */
@Composable
private fun Requests(api: ObservabilityApi, period: String) {
    var filter by remember { mutableStateOf(Filter.All) }
    var before by remember(period, filter) { mutableStateOf<Long?>(null) }
    var items by remember(period, filter) { mutableStateOf(emptyList<RequestLog>()) }
    val page = rememberLoader(Triple(period, filter, before)) { api.requests(period, filter.minStatus, before) }
    LaunchedEffect(page.data) { page.data?.let { items = items + it.items } }

    Choice(Filter.entries, filter, { it.label }) { filter = it }
    if (items.isNotEmpty()) GlassCard(Modifier.fillMaxWidth()) {
        items.forEach { r ->
            GlassRow(
                "${r.method} ${r.route}", "${dateTime(r.createdAt)} · ${r.durationMs} ms\nID ${r.requestId}",
                trailing = { Text("${r.status}", color = if (r.status >= 400) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant) },
            )
        }
    }
    val next = page.data?.nextBefore
    val error = page.error
    when {
        page.loading -> CircularProgressIndicator()
        error != null -> StateBox(loading = false, error = error, onRetry = { page.reload() }) {}
        page.data?.items?.isEmpty() == true && items.isEmpty() -> Text("Sin peticiones con este filtro.", style = MaterialTheme.typography.bodyMedium)
        next != null -> OutlinedButton(onClick = { before = next }) { Text("Ver más") }
    }
}

@Composable
private fun <T> Choice(options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { o ->
            GlassPill(selected = o == selected, onClick = { onSelect(o) }) { Text(label(o), Modifier.padding(horizontal = 12.dp, vertical = 8.dp), style = MaterialTheme.typography.labelLarge) }
        }
    }
}

@Composable
private fun Facts(vararg rows: Pair<String, String>) {
    GlassCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) { rows.forEach { (label, value) -> InfoRow(label, value) } }
    }
}

private fun errors(count: Long): String = if (count == 0L) "Sin errores" else "Con error: $count"
