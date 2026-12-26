package org.stuvvion.stuverp.features.erp

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import kotlinx.coroutines.launch
import org.stuvvion.stuverp.core.http.ApiResult
import org.stuvvion.stuverp.core.http.userMessage
import org.stuvvion.stuverp.ui.ConfirmDialog
import org.stuvvion.stuverp.ui.FormDialog
import org.stuvvion.stuverp.ui.GlassCard
import org.stuvvion.stuverp.ui.GlassRow
import org.stuvvion.stuverp.ui.SectionTitle
import org.stuvvion.stuverp.ui.errorOrNull
import org.stuvvion.stuverp.ui.rememberLoader

/** Puesta en marcha: registrar la empresa (RUC) y crear el plan de cuentas. */
@Composable
internal fun CompanySection(erp: ErpApi, access: ErpAccess) {
    val companies = rememberLoader(Unit) { erp.companies() }
    var creating by remember { mutableStateOf(false) }
    var seeding by remember { mutableStateOf(false) }
    var seeded by remember { mutableStateOf<String?>(null) }

    if (access.can(ErpPermission.ORG_WRITE)) RucSetup(erp, canSeed = access.can(ErpPermission.GL_WRITE)) { companies.reload() }

    SectionTitle("Empresas")
    if (access.can(ErpPermission.ORG_WRITE)) Button(onClick = { creating = true }) { Text("Registrar empresa") }
    Load(companies, empty = { it.isEmpty() }) { rows -> GlassCard(Modifier.fillMaxWidth()) { rows.forEach { c -> GlassRow(c.legalName, "${c.code} · RUC ${c.taxId}") } } }
    SectionTitle("Plan de cuentas")
    Text("Sin plan de cuentas las operaciones no generan asientos.")
    if (access.can(ErpPermission.GL_WRITE)) OutlinedButton(onClick = { seeding = true }) { Text("Crear plan de cuentas base") }
    seeded?.let { Text(it) }
    if (seeding) ConfirmDialog("Crear plan de cuentas", "Las cuentas que ya existen no se tocan.", "Crear", { seeding = false }) {
        when (val r = erp.seedChart()) {
            is ApiResult.Success -> { seeded = "Cuentas creadas: ${r.value.created}"; null }
            is ApiResult.Failure -> r.error.userMessage()
        }
    }
    if (creating) {
        var code by remember { mutableStateOf("") }; var name by remember { mutableStateOf("") }; var ruc by remember { mutableStateOf("") }
        FormDialog("Registrar empresa", "Guardar", code.isNotBlank() && name.isNotBlank() && ruc.length == 13, { creating = false }, {
            erp.createCompany(CompanyBody(code.trim(), name.trim(), ruc)).errorOrNull().also { if (it == null) companies.reload() }
        }) {
            Field("Código", code, { code = it.take(20) }); Field("Razón social", name, { name = it.take(200) })
            Field("RUC", ruc, { ruc = it.filter(Char::isDigit).take(13) })
        }
    }
}

/** Alta por RUC: se consulta el SRI, se muestra la orientación y solo se crea al confirmar. */
@Composable
private fun RucSetup(erp: ErpApi, canSeed: Boolean, onDone: () -> Unit) {
    val scope = rememberCoroutineScope()
    var ruc by remember { mutableStateOf("") }
    var preview by remember { mutableStateOf<RucPreview?>(null) }
    var code by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }

    SectionTitle("Alta por RUC")
    Field("RUC o cédula", ruc, { ruc = it.filter(Char::isDigit).take(13); preview = null })
    Button(enabled = !busy && (ruc.length == 10 || ruc.length == 13), onClick = {
        busy = true; message = null; preview = null
        scope.launch {
            when (val r = erp.rucPreview(ruc)) {
                is ApiResult.Success -> {
                    preview = r.value
                    code = r.value.proposal?.suggestedCode ?: ("E" + r.value.ruc.substring(4, 10))
                    name = r.value.taxpayer?.legalName.orEmpty()
                }
                is ApiResult.Failure -> message = r.error.userMessage()
            }
            busy = false
        }
    }) { Text("Consultar SRI") }
    message?.let { Text(it) }

    val p = preview ?: return
    val establishments = p.taxpayer?.establishments?.filter { it.active }.orEmpty()
    p.message?.let { Text(it) }
    p.taxpayer?.let { t -> Text(listOfNotNull(t.legalName, t.status, t.taxpayerType, t.regime, t.category, t.activity).joinToString(" · ")) }
    p.proposal?.let { s ->
        GlassCard(Modifier.fillMaxWidth()) { s.obligations.forEach { GlassRow("${it.name} (${it.frequency})", it.detail) } }
        s.warnings.forEach { Text(it) }
        Text("Orientación según los datos del SRI. Confírmela con su contador.")
    }
    if (p.alreadyRegistered) {
        Text("Este RUC ya está registrado.")
        return
    }
    Field("Código interno", code, { code = it.take(20) })
    Field("Razón social", name, { name = it.take(200) })
    if (establishments.isNotEmpty()) Text("Se crearán ${establishments.size} sucursales según los establecimientos del SRI.")
    if (canSeed) Text("Se creará también el plan de cuentas base.")
    Button(enabled = !busy && code.isNotBlank() && name.isNotBlank(), onClick = {
        busy = true; message = null
        scope.launch {
            when (val created = erp.createCompany(CompanyBody(code.trim(), name.trim(), p.ruc))) {
                is ApiResult.Failure -> message = created.error.userMessage()
                is ApiResult.Success -> {
                    // La empresa ya existe: lo que falle después se informa para completarlo desde esta pantalla.
                    val failures = mutableListOf<String>()
                    establishments.forEach { e ->
                        val branch = BranchBody(e.code, (e.name ?: e.address ?: "Establecimiento ${e.code}").take(200))
                        erp.createBranch(created.value.id, branch).errorOrNull()?.let { failures += "sucursal ${e.code}: $it" }
                    }
                    if (canSeed) erp.seedChart().errorOrNull()?.let { failures += "plan de cuentas: $it" }
                    message = if (failures.isEmpty()) "Empresa registrada." else "Empresa registrada. Pendiente: " + failures.joinToString("; ")
                    preview = null
                    onDone()
                }
            }
            busy = false
        }
    }) { Text("Confirmar y crear") }
}
