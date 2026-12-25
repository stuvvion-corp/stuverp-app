package org.stuvvion.stuverp.features.erp

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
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
