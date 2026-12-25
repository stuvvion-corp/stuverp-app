package org.stuvvion.stuverp.features.erp

import org.stuvvion.stuverp.core.http.ApiResult
import org.stuvvion.stuverp.ui.errorOrNull
import org.stuvvion.stuverp.ui.ConfirmDialog
import androidx.compose.material3.OutlinedButton
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlin.time.Clock
import kotlinx.datetime.TimeZone
import kotlinx.datetime.number
import kotlinx.datetime.todayIn
import org.stuvvion.stuverp.di.AppContainer
import org.stuvvion.stuverp.ui.CardColumns
import org.stuvvion.stuverp.ui.GlassCard
import org.stuvvion.stuverp.ui.GlassPill
import org.stuvvion.stuverp.ui.GlassRow
import org.stuvvion.stuverp.ui.InfoRow
import org.stuvvion.stuverp.ui.Loader
import org.stuvvion.stuverp.ui.Picker
import org.stuvvion.stuverp.ui.Screen
import org.stuvvion.stuverp.ui.SectionTitle
import org.stuvvion.stuverp.ui.StateBox
import org.stuvvion.stuverp.ui.StatusChip
import org.stuvvion.stuverp.ui.day
import org.stuvvion.stuverp.ui.money
import org.stuvvion.stuverp.ui.rememberLoader

private enum class Section(val title: String, vararg val anyOf: String) {
    Today("Hoy", ErpPermission.GL_READ, ErpPermission.AR_READ, ErpPermission.PUR_READ, ErpPermission.INV_READ, ErpPermission.MFG_READ, ErpPermission.WF_READ),
    Decisions("Aprobar", ErpPermission.WF_READ), Orders("Pedidos", ErpPermission.AR_READ, ErpPermission.INV_READ), Purchases("Compras", ErpPermission.PUR_READ),
    Production("Producción", ErpPermission.MFG_READ), Documents("Documentos", ErpPermission.AR_READ, ErpPermission.PUR_READ),
    Summary("Resumen", ErpPermission.GL_READ), Receivables("Cobrar", ErpPermission.AR_READ), Payables("Pagar", ErpPermission.PUR_READ),
    Inventory("Inventario", ErpPermission.INV_READ), Assets("Activos", ErpPermission.FA_READ), Budgets("Presupuestos", ErpPermission.BUD_READ),
    Bank("Bancos", ErpPermission.BANK_READ),
    Company("Empresa", ErpPermission.ORG_READ),
    Crm("CRM", ErpPermission.AR_READ), Projects("Proyectos", ErpPermission.PRJ_READ), Maintenance("Mantenimiento", ErpPermission.MNT_READ),
    Quality("Calidad", ErpPermission.QA_READ), Logistics("Logística", ErpPermission.LOG_READ), Taxes("SRI", ErpPermission.GL_READ),
    Imports("Carga masiva", ErpPermission.AR_WRITE, ErpPermission.PUR_WRITE, ErpPermission.INV_WRITE),
}

/** ¿La persona tiene algún permiso de lectura del ERP financiero? Decide si se muestra el módulo "Finanzas". */
fun ErpAccess.canSeeFinance(): Boolean = Section.entries.any { s -> s.anyOf.any(::can) }

/** Módulos del ERP según permisos efectivos. El backend vuelve a validar cada operación. */
@Composable
fun FinanceScreen(container: AppContainer, access: ErpAccess) {
    val erp = container.erp
    val sections = Section.entries.filter { s -> s.anyOf.any(access::can) }
    var current by remember { mutableStateOf(sections.firstOrNull()) }
    val today = remember { Clock.System.todayIn(TimeZone.currentSystemDefault()) }
    Screen("Gestión", "Datos del ERP según tus permisos") {
        // Con una sola entidad el backend la asigna; el selector solo aparece cuando hay que elegir.
        val entities = rememberLoader(Unit) { erp.legalEntities() }
        var entity by remember { mutableStateOf<EntityOption?>(null) }
        val options = entities.data.orEmpty()
        if (options.size > 1) {
            val selected = entity ?: options.firstOrNull { it.id == container.legalEntity.id }
            Picker("Todas las entidades (solo consulta)", options, selected, { "${it.code} · ${it.legalName}" }, { container.legalEntity.id = it?.id; entity = it }, allowClear = "Todas las entidades (solo consulta)")
        }
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            sections.forEach { s -> GlassPill(selected = s == current, onClick = { current = s }) { Text(s.title, Modifier.padding(horizontal = 12.dp, vertical = 8.dp), style = MaterialTheme.typography.labelLarge) } }
        }
        // key: al cambiar de entidad las secciones vuelven a cargar.
        key(entity?.id) { when (current) {
            Section.Today -> TodaySection(erp)
            Section.Decisions -> DecisionsSection(erp)
            Section.Orders -> OrdersSection(erp, access, today)
            Section.Purchases -> PurchasesSection(erp, access, today)
            Section.Production -> ProductionSection(erp, access, today)
            Section.Documents -> DocumentsSection(erp, access)
            Section.Summary -> SummarySection(erp, today.toString(), access)
            Section.Receivables -> AgingSection(rememberLoader(today) { erp.receivablesAging(today.toString()) }, "Cartera por cobrar (antigüedad)")
            Section.Payables -> AgingSection(rememberLoader(today) { erp.payablesAging(today.toString()) }, "Cuentas por pagar (antigüedad)")
            Section.Inventory -> InventorySection(erp)
            Section.Assets -> AssetsSection(erp)
            Section.Budgets -> BudgetsSection(erp, today.month.number)
            Section.Bank -> BankSection(erp, today.toString())
            Section.Company -> CompanySection(erp, access)
            Section.Crm -> CrmSection(erp, access, today)
            Section.Projects -> ProjectsSection(erp, access, today)
            Section.Maintenance -> MaintenanceSection(erp, access, today)
            Section.Quality -> QualitySection(erp, access)
            Section.Logistics -> LogisticsSection(erp, access, today)
            Section.Taxes -> TaxSection(erp, access, today)
            Section.Imports -> ImportSection(erp, today)
            null -> Text("Sin permisos para módulos financieros")
        } }
    }
}

@Composable
internal fun <T> Load(loader: Loader<T>, empty: (T) -> Boolean = { false }, content: @Composable (T) -> Unit) {
    val d = loader.data
    StateBox(loader.loading, loader.error, empty = d != null && empty(d), onRetry = { loader.reload() }) { if (d != null) content(d) }
}

@Composable
private fun SummarySection(erp: ErpApi, today: String, access: ErpAccess) {
    val showCash = access.can(ErpPermission.BUD_READ)
    var closing by remember { mutableStateOf(false) }
    var closed by remember { mutableStateOf<String?>(null) }
    val from = today.take(4) + "-01-01"
    val kpis = rememberLoader(today) { erp.financialKpis(from, today) }
    Load(kpis) { k ->
        CardColumns {
            GlassCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    SectionTitle("Resultados del año")
                    InfoRow("Ingresos", money(k.revenue)); InfoRow("Costo de ventas", money(k.costOfSales)); InfoRow("Gastos operativos", money(k.operatingExpenses))
                    InfoRow("Utilidad bruta", money(k.grossProfit)); InfoRow("Utilidad neta", money(k.netIncome))
                    k.grossMargin?.let { InfoRow("Margen bruto", pct(it)) }; k.netMargin?.let { InfoRow("Margen neto", pct(it)) }
                }
            }
            GlassCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    SectionTitle("Posición")
                    InfoRow("Caja y bancos", money(k.cash)); InfoRow("Por cobrar", money(k.receivables)); InfoRow("Inventario", money(k.inventory))
                    InfoRow("Capital de trabajo", money(k.workingCapital)); k.currentRatio?.let { InfoRow("Liquidez corriente", it) }
                    if (!k.balanced) Text("El mayor no cuadra: revisa asientos", color = MaterialTheme.colorScheme.error)
                }
            }
        }
    }
    if (access.can(ErpPermission.GL_CLOSE)) {
        val year = today.take(4).toInt() - 1
        OutlinedButton(onClick = { closing = true }) { Text("Cerrar ejercicio $year") }
        closed?.let { Text(it) }
        if (closing) ConfirmDialog("Cerrar ejercicio $year", "Se traslada el resultado de $year a patrimonio con un asiento al 31 de diciembre. Puede revertirse.", "Cerrar", { closing = false }) {
            val result = erp.closeYear(year)
            if (result is ApiResult.Success) { closed = "Cierre registrado: asiento N.º ${result.value.number}"; kpis.reload() }
            result.errorOrNull()
        }
    }
    if (showCash) {
        val cash = rememberLoader(today) { erp.cashFlow(today.take(7), 6) }
        SectionTitle("Flujo de caja proyectado")
        Load(cash) { c ->
            GlassCard(Modifier.fillMaxWidth()) {
                c.months.forEach { m -> GlassRow(m.month, "Entradas ${money(m.inflows)} · Salidas ${money(m.outflows)}", trailing = { Text(money(m.closing)) }) }
            }
            Text(c.disclaimer, style = MaterialTheme.typography.bodySmall)
        }
    }
}

private fun pct(ratio: String): String = ratio.toDoubleOrNull()?.let { "${kotlin.math.round(it * 10000) / 100}%" } ?: ratio

@Composable
private fun AgingSection(loader: Loader<List<AgingRow>>, title: String) {
    SectionTitle(title)
    Load(loader, empty = { it.isEmpty() }) { rows ->
        GlassCard(Modifier.fillMaxWidth()) {
            rows.forEach { r ->
                GlassRow(r.party, "Vigente ${money(r.current)} · 1-30 ${money(r.d1to30)} · 31-60 ${money(r.d31to60)} · 61-90 ${money(r.d61to90)} · +90 ${money(r.over90)}", trailing = { Text(money(r.total)) })
            }
        }
    }
}

@Composable
private fun InventorySection(erp: ErpApi) {
    val valuation = rememberLoader(Unit) { erp.valuation() }
    val low = rememberLoader(Unit) { erp.lowStock() }
    Load(valuation) { v -> GlassCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp)) { InfoRow("Valor del inventario", money(v.totalValue)); InfoRow("Líneas de stock", v.lines.size.toString()) } } }
    ExpiringLots(erp)
    SectionTitle("Bajo mínimo")
    Load(low, empty = { it.isEmpty() }) { rows ->
        GlassCard(Modifier.fillMaxWidth()) { rows.forEach { r -> GlassRow("${r.item.sku} · ${r.item.name}", "${r.warehouse.name} · Existencia ${r.quantity} de mínimo ${r.item.minStock}", trailing = { StatusChip("LOW", "Reponer") }) } }
    }
}

@Composable
private fun AssetsSection(erp: ErpApi) {
    val assets = rememberLoader(Unit) { erp.fixedAssets() }
    Load(assets, empty = { it.isEmpty() }) { rows ->
        GlassCard(Modifier.fillMaxWidth()) {
            rows.forEach { a -> GlassRow("${a.code} · ${a.name}", "Costo ${money(a.cost)} · Depreciado ${money(a.accumulated)} · En servicio ${day(a.inServiceDate)}", trailing = { Text(money(a.bookValue)) }) }
        }
    }
}

@Composable
private fun BudgetsSection(erp: ErpApi, month: Int) {
    val budgets = rememberLoader(Unit) { erp.budgets() }
    var selected by remember { mutableStateOf<Budget?>(null) }
    Load(budgets, empty = { it.isEmpty() }) { rows ->
        GlassCard(Modifier.fillMaxWidth()) {
            rows.forEach { b -> GlassRow("${b.name} (${b.year})", null, trailing = { StatusChip(b.status) }, onClick = { selected = b }) }
        }
    }
    selected?.let { b ->
        val exec = rememberLoader(b.id) { erp.budgetExecution(b.id, month) }
        SectionTitle("Ejecución a mes $month")
        Load(exec) { e ->
            GlassCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    InfoRow("Ingresos (real / presupuesto)", "${money(e.actualRevenue)} / ${money(e.budgetRevenue)}")
                    InfoRow("Gastos (real / presupuesto)", "${money(e.actualExpense)} / ${money(e.budgetExpense)}")
                }
                e.rows.forEach { r -> GlassRow("${r.code} ${r.name}", "Presupuesto ${money(r.budget)} · Real ${money(r.actual)}", trailing = { StatusChip(if (r.favorable) "OK" else "OVER", if (r.favorable) "Favorable" else "Desvío") }) }
            }
        }
    }
}

@Composable
private fun BankSection(erp: ErpApi, today: String) {
    val accounts = rememberLoader(Unit) { erp.bankAccounts() }
    var selected by remember { mutableStateOf<BankAccount?>(null) }
    Load(accounts, empty = { it.isEmpty() }) { rows ->
        GlassCard(Modifier.fillMaxWidth()) { rows.forEach { a -> GlassRow(a.name, "${a.bankName} ••${a.numberLast4}", onClick = { selected = a }) } }
    }
    selected?.let { a ->
        val rec = rememberLoader(a.id) { erp.reconciliation(a.id, today) }
        SectionTitle("Conciliación al $today")
        Load(rec) { r ->
            GlassCard(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    InfoRow("Saldo banco", money(r.bankBalance)); InfoRow("Saldo libros", money(r.bookBalance))
                    InfoRow("Partidas banco sin conciliar", r.unmatchedBank.size.toString()); InfoRow("Partidas libro sin conciliar", r.unmatchedBook.size.toString())
                    StatusChip(if (r.reconciled) "OK" else "OVER", if (r.reconciled) "Conciliado" else "Con diferencias")
                }
            }
        }
    }
}
