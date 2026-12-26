package org.stuvvion.stuverp.features.erp

import kotlinx.serialization.Serializable

/* Contratos de CRM, proyectos, mantenimiento, calidad, logística, lotes, carga masiva y anexos del SRI. */

// ---- CRM ---------------------------------------------------------------------------------------
@Serializable data class Opportunity(val id: String, val title: String, val customerId: String? = null, val contactName: String? = null, val contactEmail: String? = null,
    val contactPhone: String? = null, val stage: String, val amount: String, val expectedClose: String? = null, val lostReason: String? = null, val orderId: String? = null)
@Serializable data class CrmActivity(val id: String, val type: String, val note: String, val dueDate: String? = null, val doneAt: String? = null)
@Serializable data class StageTotal(val stage: String, val count: Int, val amount: String, val weighted: String)
@Serializable data class FollowUp(val opportunity: Opportunity, val nextDue: String? = null, val reason: String)
@Serializable data class OpportunityBody(val title: String, val customerId: String? = null, val contactName: String? = null, val contactEmail: String? = null,
    val contactPhone: String? = null, val amount: String, val expectedClose: String? = null)
@Serializable data class StageBody(val stage: String, val lostReason: String? = null)
@Serializable data class ActivityBody(val type: String, val note: String, val dueDate: String? = null)
@Serializable data class CrmQuoteBody(val customerId: String? = null, val validUntil: String, val lines: List<SoLineBody>)

// ---- Proyectos ---------------------------------------------------------------------------------
@Serializable data class Project(val id: String, val code: String, val name: String, val startDate: String, val endDate: String? = null, val budget: String, val hourlyCost: String, val status: String)
@Serializable data class ProjectTask(val id: String, val title: String, val dueDate: String? = null, val estimatedHours: String, val status: String, val loggedHours: String)
@Serializable data class ProjectSummary(val hours: String, val laborCost: String, val accountingCost: String, val totalCost: String, val remainingBudget: String, val progress: Int, val overdueTasks: Int)
@Serializable data class ProjectDetail(val project: Project, val tasks: List<ProjectTask> = emptyList(), val summary: ProjectSummary)
@Serializable data class TimeEntry(val id: String, val date: String, val hours: String)
@Serializable data class ProjectBody(val code: String, val name: String, val customerId: String? = null, val startDate: String, val budget: String, val hourlyCost: String)
@Serializable data class StatusBody(val status: String)
@Serializable data class TaskBody(val title: String, val dueDate: String? = null, val estimatedHours: String)
@Serializable data class TimeBody(val date: String, val hours: String, val note: String? = null)

// ---- Mantenimiento -----------------------------------------------------------------------------
@Serializable data class Equipment(val id: String, val code: String, val name: String, val location: String? = null)
@Serializable data class MaintenancePlan(val id: String, val title: String, val everyDays: Int, val nextDue: String)
@Serializable data class WorkOrder(val id: String, val number: Long, val equipmentId: String, val type: String, val description: String, val dueDate: String, val status: String,
    val doneDate: String? = null, val partsCost: String, val laborCost: String)
@Serializable data class EquipmentBody(val code: String, val name: String, val location: String? = null)
@Serializable data class MaintenancePlanBody(val title: String, val everyDays: Int, val firstDue: String)
@Serializable data class FaultBody(val equipmentId: String, val description: String, val dueDate: String)
@Serializable data class SparePartBody(val itemId: String, val quantity: String)
@Serializable data class WorkDoneBody(val date: String, val warehouseId: String? = null, val parts: List<SparePartBody> = emptyList(), val laborCost: String, val notes: String? = null)

// ---- Calidad -----------------------------------------------------------------------------------
@Serializable data class QualityCheck(val name: String, val passed: Boolean, val note: String? = null)
@Serializable data class Inspection(val id: String, val itemId: String, val reference: String, val quantity: String, val date: String, val passed: Boolean, val checks: List<QualityCheck> = emptyList())
@Serializable data class NonConformity(val id: String, val itemId: String, val description: String, val status: String, val lotId: String? = null, val correctiveAction: String? = null, val createdBy: String)
@Serializable data class InspectionBody(val itemId: String, val lotCode: String? = null, val reference: String, val quantity: String, val checks: List<QualityCheck>)
@Serializable data class CloseNonConformityBody(val correctiveAction: String, val releaseLot: Boolean)

// ---- Logística ---------------------------------------------------------------------------------
@Serializable data class Carrier(val id: String, val identification: String, val name: String)
@Serializable data class PendingDelivery(val id: String, val orderNumber: Long, val customer: String, val reference: String)
@Serializable data class Shipment(val id: String, val number: Long, val carrierId: String, val plate: String? = null, val driver: String? = null, val destination: String,
    val plannedDate: String, val freightCost: String, val status: String, val receivedBy: String? = null, val note: String? = null)
@Serializable data class CarrierBody(val identification: String, val name: String)
@Serializable data class ShipmentBody(val carrierId: String, val deliveryIds: List<String>, val destination: String, val plannedDate: String, val plate: String? = null, val driver: String? = null, val freightCost: String)
@Serializable data class ShipmentDateBody(val date: String)
@Serializable data class ShipmentDeliveredBody(val date: String, val receivedBy: String)
@Serializable data class ShipmentFailedBody(val reason: String)

// ---- Lotes, recetas y carga masiva -------------------------------------------------------------
@Serializable data class Lot(val id: String, val itemId: String, val code: String, val expiry: String? = null, val blocked: Boolean = false)
@Serializable data class LotBalance(val lot: Lot, val warehouseId: String, val quantity: String)
@Serializable data class LotTrace(val movementId: String, val number: Long, val type: String, val date: String, val reference: String? = null, val quantity: String)
@Serializable data class BomBody(val name: String, val itemId: String, val outputQty: String, val lines: List<BomLine>)
@Serializable data class BulkCsvBody(val csv: String, val date: String? = null, val offsetAccount: String? = null)
@Serializable data class BulkRowIssue(val row: Int, val status: String, val message: String)
@Serializable data class BulkResult(val rows: Int, val imported: Int, val alreadyExisting: Int, val failed: Int, val issues: List<BulkRowIssue> = emptyList())

// ---- SRI ---------------------------------------------------------------------------------------
@Serializable data class VatBox(val box: String, val concept: String, val description: String, val value: String)
@Serializable data class VatBoxes(val boxes: List<VatBox> = emptyList(), val warnings: List<String> = emptyList())
@Serializable data class AtsAirBody(val code: String, val base: String, val percentage: String, val amount: String)
@Serializable data class AtsRetentionBody(val establishment: String, val emissionPoint: String, val sequential: String, val authorization: String, val date: String)
@Serializable data class PurchaseAtsBody(val supportCode: String, val documentType: String, val authorization: String, val relatedParty: Boolean, val baseNotSubject: String, val baseZero: String,
    val baseTaxed: String, val baseExempt: String, val ice: String, val vatWithheld10: String, val vatWithheld20: String, val vatWithheld30: String, val vatWithheld50: String,
    val vatWithheld70: String, val vatWithheld100: String, val paymentMethods: List<String>, val air: List<AtsAirBody>, val retention: AtsRetentionBody? = null)
@Serializable data class AtsBody(val ruc: String, val establishments: List<String>)
@Serializable data class AtsFile(val fileName: String, val content: String, val purchases: Int, val saleLines: Int, val warnings: List<String> = emptyList())

// ---- Recepción de compras ----------------------------------------------------------------------
@Serializable data class LotBody(val code: String, val quantity: String, val expiry: String? = null)
@Serializable data class ReceiveLineBody(val lineNo: Int, val quantity: String, val lots: List<LotBody> = emptyList())
@Serializable data class ReceiveBody(val ref: String, val warehouseId: String, val date: String, val lines: List<ReceiveLineBody>)

// ---- Empresa -----------------------------------------------------------------------------------
@Serializable data class Company(val id: String, val code: String, val legalName: String, val taxId: String, val active: Boolean = true)
@Serializable data class CompanyBody(val code: String, val legalName: String, val taxId: String, val countryCode: String = "EC", val currency: String = "USD")
@Serializable data class SeedResult(val created: Int)
@Serializable data class TaxpayerEstablishment(val code: String, val name: String? = null, val address: String? = null, val active: Boolean = true)
@Serializable data class Taxpayer(val ruc: String, val legalName: String, val status: String? = null, val taxpayerType: String? = null, val regime: String? = null,
    val category: String? = null, val activity: String? = null, val establishments: List<TaxpayerEstablishment> = emptyList())
@Serializable data class Obligation(val name: String, val frequency: String, val detail: String)
@Serializable data class SetupProposal(val suggestedCode: String, val obligations: List<Obligation> = emptyList(), val warnings: List<String> = emptyList())
@Serializable data class RucPreview(val ruc: String, val taxpayer: Taxpayer? = null, val proposal: SetupProposal? = null, val alreadyRegistered: Boolean = false, val message: String? = null)
@Serializable data class BranchBody(val code: String, val name: String)
@Serializable data class Branch(val id: String, val code: String, val name: String)
