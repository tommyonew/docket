package dev.docket.service.proof

import dev.docket.domain.declaration.Declaration
import dev.docket.domain.declaration.DeclarationId
import dev.docket.domain.declaration.Draft
import dev.docket.domain.declaration.NeedsBroker
import dev.docket.domain.declaration.Ready
import dev.docket.domain.declaration.Refused
import dev.docket.domain.declaration.Released
import dev.docket.domain.declaration.Sent
import dev.docket.domain.declaration.toSnapshot
import dev.docket.domain.duty.Assessed
import dev.docket.domain.duty.Assessment
import dev.docket.domain.duty.LineAssessment
import dev.docket.domain.duty.assess
import dev.docket.domain.tariff.Tariff
import dev.docket.office.FilingLine
import dev.docket.office.Incident
import java.time.ZoneOffset
import dev.docket.office.Filing as Booked

private val OPEN_STATES = setOf("DRAFT", "NEEDS_BROKER", "READY")

/** The moves of SPEC.md 3.5, typed once more, so that the audit shares no error with the states of the domain. */
private val MOVES = mapOf(
    "DRAFT" to OPEN_STATES,
    "NEEDS_BROKER" to OPEN_STATES,
    "READY" to OPEN_STATES + "FILING",
    "FILING" to setOf("ACCEPTED", "REFUSED"),
    "ACCEPTED" to setOf("RELEASED"),
)

/** Compares what the tables say with what the books say. Every finding is one line for a person. */
internal class Audit(private val evidence: Evidence, private val tariff: Tariff) {
    private val filed: Map<String, Sent> =
        evidence.declarations.map { it.declaration }.filterIsInstance<Sent>().associateBy { lrnOf(it.id) }

    fun findings(): List<Finding> =
        orders() + books() + ends() + assessments() + histories() + notices() + heard() + copies()

    private fun orders(): List<Finding> {
        val orders = evidence.orders.groupBy { it.lrn }
        val wrong = filed.mapNotNull { (lrn, sent) ->
            val found = orders[lrn].orEmpty()
            when {
                found.size != 1 -> "$lrn has ${found.size} send orders"
                found.single().body != sent.expected() -> "the send order of $lrn does not say what was assessed"
                else -> null
            }
        }
        val ofNobody = (orders.keys - filed.keys).map { "the send order of $it belongs to nothing that was filed" }
        return (wrong + ofNobody).map { Finding(Check.A1, it) }
    }

    private fun books(): List<Finding> = evidence.books.groupBy { it.lrn }.mapNotNull { (lrn, entries) ->
        val sent = filed[lrn]
        when {
            sent == null -> "the books have $lrn, and nobody filed it"
            entries.size > 1 -> "the books have $lrn ${entries.size} times"
            entries.single() != sent.expected() -> "the books have other amounts for $lrn than the assessment"
            else -> null
        }
    }.map { Finding(Check.A2, it) }

    private fun ends(): List<Finding> {
        val withPerson = evidence.orders.filter { it.status == "WITH_PERSON" }.map { it.lrn }.toSet()
        val inBooks = evidence.books.map { it.lrn }.toSet()
        return filed.filterNot { (lrn, sent) ->
            if (lrn in inBooks) sent is Released || sent is Refused else lrn in withPerson
        }.map { (lrn, sent) ->
            val places = "in the books: ${lrn in inBooks}, with a person: ${lrn in withPerson}"
            Finding(Check.A3, "$lrn ended as ${sent.state()}, $places")
        }
    }

    private fun assessments(): List<Finding> = evidence.declarations.map { it.declaration }.flatMap { declaration ->
        val name = "declaration ${declaration.id.value}"
        listOfNotNull("the assessment of $name does not come out again".takeUnless { comesOutAgain(declaration) }) +
            declaration.assessment()?.lines.orEmpty().filterNot { it.stepsLeadToIt() }
                .map { "the steps of line ${it.line} of $name do not lead to its amounts" }
    }.map { Finding(Check.A4, it) }

    private fun comesOutAgain(declaration: Declaration): Boolean {
        // Only an assessment has its day. The others were assessed when they were last changed, and without any change
        // A5 has a finding.
        val lastChange = evidence.history[declaration.id]?.lastOrNull()?.at
        val day = declaration.assessment()?.on ?: lastChange?.atOffset(ZoneOffset.UTC)?.toLocalDate() ?: return true
        val again = assess(declaration.invoice, declaration.approvals, tariff, day)
        return when (declaration) {
            // Its type makes sure that a line has no code yet.
            is Draft -> true

            is NeedsBroker -> again == Assessed.Unclear(declaration.reasons)

            is Ready -> again == Assessed.Done(declaration.assessment)

            is Sent -> again == Assessed.Done(declaration.assessment)
        }
    }

    private fun histories(): List<Finding> = evidence.declarations.mapNotNull { stored ->
        val changes = evidence.history[stored.declaration.id].orEmpty()
        val states = changes.map { it.state }
        val isAllowed = states.zipWithNext().all { (from, to) -> to in MOVES[from].orEmpty() }
        val isWhole = changes.map { it.version } == (1..stored.version).toList()
        val isSound = isWhole && isAllowed && states.first() == "DRAFT" && states.last() == stored.declaration.state()
        "declaration ${stored.declaration.id.value} has the history $states".takeUnless { isSound }
    }.map { Finding(Check.A5, it) }

    private fun notices(): List<Finding> = evidence.notices
        .filter { it.status == "WAITING" || it.status == "CONFLICT" }
        .map { Finding(Check.A6, "notice ${it.id} is ${it.status}") }

    private fun heard(): List<Finding> {
        val stored = evidence.declarations.map { it.declaration }.associateBy { it.id }
        val told = evidence.told.groupBy { it.id }
        return (stored.keys + told.keys).mapNotNull { id ->
            val callers = told[id].orEmpty()
            val problem = if (callers.size > 1) "has two callers" else difference(callers.firstOrNull(), stored[id])
            problem?.let { Finding(Check.A7, "declaration ${id.value} $it") }
        }
    }

    /** The service itself cannot say what it has forgotten, so this begins with what the caller knows. */
    private fun difference(told: Told?, stored: Declaration?): String? {
        val sent = stored as? Sent
        return when {
            told == null -> "was made by nobody"
            stored == null -> "is not stored, and its caller has its id"
            stored.invoice != told.invoice -> "has another invoice than its caller sent"
            stored.approvals != told.approvals -> "has other approvals than its caller sent"
            told.filedTotal != null && sent == null -> "is ${stored.state()}, and its caller heard that it is filed"
            told.filedTotal == null && sent != null -> "is ${stored.state()}, and nobody filed it"
            sent?.assessment?.total != told.filedTotal -> "was filed with another total than the confirmed one"
            else -> null
        }
    }

    /** A copy after any other fault means that the service did not ask before it sent again. */
    private fun copies(): List<Finding> {
        val slow = evidence.seen.filter { it.incident == Incident.SLOW }.map { it.lrn }.toSet()
        return evidence.seen.filter { it.incident == Incident.COPY_REFUSED && it.lrn !in slow }
            .map { Finding(Check.A8, "${it.lrn} was sent again although none of its requests was slow") }
    }
}

/** Typed once more, like the moves. */
private fun lrnOf(id: DeclarationId) = "DK" + id.value.toString().padStart(12, '0')

private fun Declaration.state(): String = toSnapshot().state.name

private fun Declaration.assessment(): Assessment? = when (this) {
    is Ready -> assessment
    is Sent -> assessment
    is Draft, is NeedsBroker -> null
}

/** What the office must have, in its own words. */
private fun Sent.expected() = Booked(
    lrn = lrnOf(id),
    reference = invoice.reference,
    dutyPence = assessment.lines.sumOf { it.duty.value },
    vatPence = assessment.lines.sumOf { it.vat.value },
    lines = invoice.lines.map { line ->
        val approval = approvals.getValue(line.number)
        val amounts = assessment.lines.single { it.line == line.number }
        FilingLine(
            line = line.number,
            code = approval.code.digits,
            origin = line.origin.country,
            documents = approval.documents.map { it.text },
            customsValuePence = amounts.customsValue.value,
            dutyPence = amounts.duty.value,
            vatPence = amounts.vat.value,
        )
    },
)

private fun LineAssessment.stepsLeadToIt(): Boolean {
    val step = steps.associate { it.label to it.amount.value }
    val customs = step.getValue("Value") + step.getValue("Share of transport")
    val vatValue = customs + step.getValue("Duty") + step.getValue("Share of costs after the border")
    return customsValue.value == customs && duty.value == step["Duty"] && vat.value == step["VAT"] &&
        this.vatValue.value == vatValue && step["Customs value"] == customs && step["VAT value"] == vatValue
}
