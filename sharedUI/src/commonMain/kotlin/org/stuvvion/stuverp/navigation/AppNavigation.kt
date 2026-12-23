package org.stuvvion.stuverp.navigation

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.stuvvion.stuverp.core.auth.SessionUser
import org.stuvvion.stuverp.di.AppContainer
import org.stuvvion.stuverp.features.erp.FinanceScreen
import org.stuvvion.stuverp.features.erp.canSeeFinance
import org.stuvvion.stuverp.features.hr.ApprovalsScreen
import org.stuvvion.stuverp.features.hr.EmployeesScreen
import org.stuvvion.stuverp.features.hr.HomeScreen
import org.stuvvion.stuverp.features.hr.MyLeaveScreen
import org.stuvvion.stuverp.features.hr.OrgScreen
import org.stuvvion.stuverp.features.hr.PayrollScreen
import org.stuvvion.stuverp.features.observability.ObservabilityScreen
import org.stuvvion.stuverp.features.settings.SettingsScreen
import org.stuvvion.stuverp.ui.GlassCard
import org.stuvvion.stuverp.ui.GlassRow
import org.stuvvion.stuverp.ui.GlassTabBar
import org.stuvvion.stuverp.ui.Perms
import org.stuvvion.stuverp.ui.StateBox
import org.stuvvion.stuverp.ui.TabItem
import org.stuvvion.stuverp.ui.rememberLoader

enum class Route(val title: String, val glyph: String) {
    Home("Inicio", "▦"), Leave("Ausencias", "◔"), Approvals("Aprobaciones", "✓"),
    Employees("Colaboradores", "☺"), Org("Estructura", "◍"), Payroll("Nómina", "▤"), Finance("Finanzas", "$"), Observability("Observabilidad", "∿"), Settings("Ajustes", "⚙"),
}

private val PRIMARY = listOf(Route.Home, Route.Leave, Route.Employees)
private const val MORE = "more"

/**
 * Navegación: barra flotante de cristal con 3 destinos + "Más". Los módulos se muestran según los permisos efectivos de
 * RR. HH. (`/api/v1/hr/me/access`); el autoservicio (inicio, ausencias, nómina propia) está disponible para todo colaborador.
 */
@Composable
fun AppNavigation(user: SessionUser, container: AppContainer, appearance: String, onAppearance: (String) -> Unit, onSignOut: () -> Unit) {
    val access = rememberLoader(user.userId) { container.hr.myAccess() }
    if (access.data == null) {
        Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            val error = access.error
            if (error == null) CircularProgressIndicator()
            else StateBox(loading = false, error = error, onRetry = { access.reload() }) {}
        }
        return
    }
    val perms = remember(access.data) { Perms(access.data) }
    // Acceso ERP (contabilidad, compras, ventas, inventario...). Si falla o no hay roles, el módulo "Finanzas" no se muestra.
    val erpAccess = rememberLoader(user.userId) { container.erp.myAccess() }.data
    fun allowed(r: Route) = when (r) {
        Route.Home, Route.Leave, Route.Settings -> true
        Route.Approvals -> perms.leaveApprove
        Route.Employees -> perms.employees
        Route.Org -> perms.org
        Route.Payroll -> perms.payroll
        Route.Finance -> erpAccess?.canSeeFinance() == true
        Route.Observability -> user.organizationRole == "OWNER"
    }
    val secondary = Route.entries.filter { it !in PRIMARY && allowed(it) }
    var route by remember { mutableStateOf<Route?>(Route.Home) } // null = pantalla "Más"
    val selected = when { route == null -> MORE; route in PRIMARY -> route!!.name; else -> MORE }
    val tabs = PRIMARY.filter { allowed(it) }.map { TabItem(it.name, it.title, it.glyph) } + TabItem(MORE, "Más", "⋯")

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            val r = route
            if (r != null && r !in PRIMARY) {
                Row(Modifier.fillMaxWidth().clickable { route = null }.padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("‹ Más", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                }
            }
            Column(Modifier.weight(1f).padding(horizontal = 16.dp)) {
                when (r) {
                    null -> MoreScreen(user, secondary, onPick = { route = it })
                    Route.Home -> HomeScreen(container, user)
                    Route.Leave -> MyLeaveScreen(container)
                    Route.Approvals -> ApprovalsScreen(container)
                    Route.Employees -> EmployeesScreen(container, perms)
                    Route.Org -> OrgScreen(container, perms)
                    Route.Payroll -> PayrollScreen(container, perms)
                    Route.Finance -> erpAccess?.let { FinanceScreen(container, it) }
                    Route.Observability -> ObservabilityScreen(container)
                    Route.Settings -> SettingsScreen(user, access.data!!, appearance, onAppearance, onSignOut)
                }
            }
            Box(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp)) {
                GlassTabBar(tabs, selected, onSelect = { k -> route = if (k == MORE) null else Route.valueOf(k) }, modifier = Modifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun MoreScreen(user: SessionUser, routes: List<Route>, onPick: (Route) -> Unit) {
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Más", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
        Text(user.username, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        GlassCard(Modifier.fillMaxWidth()) {
            routes.forEach { r ->
                GlassRow(r.title, trailing = { Text(r.glyph, fontSize = 18.sp, color = MaterialTheme.colorScheme.primary) }, onClick = { onPick(r) })
            }
        }
    }
}
