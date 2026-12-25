package org.stuvvion.stuverp.features.hr

import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import org.stuvvion.stuverp.core.http.ApiResult
import org.stuvvion.stuverp.core.http.userMessage
import org.stuvvion.stuverp.ui.FormDialog
import org.stuvvion.stuverp.ui.Picker
import org.stuvvion.stuverp.ui.rememberLoader

private val MOVEMENTS = mapOf(
    "ENT" to "Avisos de entrada", "SAL" to "Avisos de salida", "MSU" to "Cambios de sueldo", "INS" to "Valores extras", "PFM" to "Fondos de reserva",
)

@Composable
private fun Input(label: String, value: String, onChange: (String) -> Unit) = OutlinedTextField(value, onChange, label = { Text(label) }, singleLine = true)

/** Pide los códigos del anexo del IESS según la novedad y entrega el archivo generado. */
@Composable
internal fun IessBatchDialog(hr: HrApi, defaultPeriod: String, onDismiss: () -> Unit, onFile: (IessBatchFile) -> Unit) {
    var movement by remember { mutableStateOf("MSU") }
    var period by remember { mutableStateOf(defaultPeriod) }
    var ruc by remember { mutableStateOf("") }
    var branch by remember { mutableStateOf("0001") }
    var extraCause by remember { mutableStateOf("") }
    val entry = remember { listOf("Código de jornada", "Código de seguro", "Tipo de empleador", "Relación de trabajo (2 dígitos)", "Origen de pago").map { it to mutableStateOf("") } }
    val sectors = remember { mutableStateMapOf<String, String>() }
    val causes = remember { mutableStateMapOf<String, String>() }
    val periodOk = Regex("""\d{4}-(0[1-9]|1[0-2])""").matches(period)
    val hired = rememberLoader(movement to period) { if (movement == "ENT" && periodOk) hr.employees(EmployeeFilter(limit = 200)) else null }
    val types = rememberLoader(movement) { if (movement == "SAL") hr.offboardingTypes() else null }
    val ready = ruc.length == 13 && branch.length == 4 && periodOk &&
        (movement != "ENT" || entry.all { it.second.value.isNotBlank() }) && (movement != "INS" || extraCause.isNotBlank())

    FormDialog("Archivo IESS", "Generar", ready, onDismiss, {
        val body = IessBatchBody(
            ruc, branch,
            entry = if (movement == "ENT") entry.map { it.second.value.trim().uppercase() }.let { IessEntryCodes(it[0], it[1], it[2], it[3], it[4]) } else null,
            sectorCodes = if (movement == "ENT") sectors.filterValues { it.isNotBlank() } else emptyMap(),
            exitCauses = if (movement == "SAL") causes.filterValues { it.isNotBlank() }.mapValues { it.value.trim().uppercase() } else emptyMap(),
            extraCause = extraCause.trim().uppercase().ifEmpty { null }.takeIf { movement == "INS" },
        )
        when (val r = hr.iessBatch(movement, period, body)) {
            is ApiResult.Success -> { onFile(r.value); null }
            is ApiResult.Failure -> r.error.userMessage()
        }
    }) {
        Picker("Novedad", MOVEMENTS.keys.toList(), movement, { MOVEMENTS.getValue(it) }, { movement = it ?: movement })
        Input("Período (AAAA-MM)", period) { period = it.trim() }
        Input("RUC", ruc) { ruc = it.filter(Char::isDigit).take(13) }
        Input("Sucursal", branch) { branch = it.filter(Char::isDigit).take(4) }
        if (movement != "MSU" && movement != "PFM") Text("Usa los códigos de los anexos del IESS.", style = MaterialTheme.typography.bodySmall)
        if (movement == "ENT") {
            entry.forEach { (label, state) -> Input(label, state.value) { state.value = it.take(2) } }
            hired.data.orEmpty().filter { it.hireDate.startsWith(period) }.forEach { e ->
                Input("Código sectorial · ${e.fullName}", sectors[e.id].orEmpty()) { sectors[e.id] = it.filter(Char::isDigit).take(13) }
            }
        }
        if (movement == "SAL") types.data.orEmpty().forEach { t -> Input("Causa IESS · ${t.name}", causes[t.id].orEmpty()) { causes[t.id] = it.take(1) } }
        if (movement == "INS") Input("Causa de los valores extras", extraCause) { extraCause = it.take(1) }
    }
}
