package org.stuvvion.stuverp.navigation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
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
import org.stuvvion.stuverp.ui.AppIcons
import org.stuvvion.stuverp.ui.Perms
import org.stuvvion.stuverp.ui.StateBox
import org.stuvvion.stuverp.ui.rememberLoader

enum class Route(val title: String, val icon: ImageVector) {
    Home("Inicio", AppIcons.Home), Leave("Ausencias", AppIcons.Leave), Approvals("Aprobaciones", AppIcons.Approvals),
    Employees("Colaboradores", AppIcons.Employees), Org("Estructura", AppIcons.Org), Payroll("Nómina", AppIcons.Payroll), Finance("Finanzas", AppIcons.Finance),
    Observability("Observabilidad", AppIcons.Observability), Settings("Ajustes", AppIcons.Settings),
}

private val PRIMARY = setOf(Route.Home.name, Route.Leave.name, Route.Employees.name)

/**
 * Los módulos se muestran según los permisos efectivos de RR. HH. (`/api/v1/hr/me/access`) y del ERP; el autoservicio
 * (inicio, ausencias, nómina propia) está disponible para todo colaborador.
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
    var route by remember { mutableStateOf<Route?>(Route.Home) } // null = pantalla "Más"

    AdaptiveShell(
        items = Route.entries.filter { allowed(it) }.map { NavItem(it.name, it.title, it.icon) },
        primary = PRIMARY, current = route?.name, onSelect = { route = it?.let(Route::valueOf) }, onBack = null,
        username = user.username, onSignOut = onSignOut,
    ) {
        when (route) {
            null -> Unit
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
}
