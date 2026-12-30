package dev.docket.service.demo

import dev.docket.api.v1.DeclarationReply
import dev.docket.api.v1.DeclarationReply.StateCase
import dev.docket.api.v1.DeclarationServiceGrpcKt.DeclarationServiceCoroutineStub
import dev.docket.api.v1.ExplainedLine
import dev.docket.api.v1.copy
import dev.docket.domain.money.Pence
import dev.docket.service.explain.inPounds
import dev.docket.service.grpc.CREATE
import dev.docket.service.grpc.approveGarments
import dev.docket.service.grpc.approveTubes
import dev.docket.service.grpc.file
import dev.docket.service.grpc.get
import dev.docket.service.office.InventedOffice
import dev.docket.service.store.TestClock
import java.time.Duration

/** One declaration from its invoice to the release. It stops with an error when something goes another way. */
internal class Story(
    private val service: DeclarationServiceCoroutineStub,
    private val office: InventedOffice,
    private val officeClock: TestClock,
    private val log: ServiceLog,
    private val tell: (String) -> Unit,
) {
    suspend fun play(): DeclarationReply {
        val id = prepare()
        explain(id)
        return follow(id)
    }

    private suspend fun prepare(): Long {
        tell("1. An invoice comes in: aluminium tubes for £8,000 and coated garments for £2,000, both from the US.")
        val id = service.createDeclaration(CREATE.copy { requestId = "demo" }).declarationId

        tell("2. A person approves a code for each line, and names one document for the tubes.")
        service.approveLine(approveGarments(id))
        val unclear = service.approveLine(approveTubes(id)).expect(StateCase.NEEDS_BROKER)
        tell("   There is no amount yet. A person must decide first:")
        unclear.needsBroker.reasonsList.forEach { tell("   - line ${it.line}: ${it.text}") }

        tell("3. The person names the other two documents.")
        val named = approveTubes(id).copy { decision = decision.copy { documents += listOf("Y956", "Y976") } }
        val ready = service.approveLine(named).expect(StateCase.READY).ready.amounts
        tell("   Now there is a total: ${Pence(ready.totalPence).inPounds()} of duty and VAT.")
        if (ready.tariffWarning.isNotEmpty()) tell("   Warning: ${ready.tariffWarning}")
        return id
    }

    private suspend fun explain(id: Long) {
        tell("4. Where does it come from? The service explains every amount:")
        service.explainDeclaration(get(id)).explained.linesList.forEach(::tellLine)
    }

    private fun tellLine(line: ExplainedLine) {
        tell("   Line ${line.number}, code ${line.code}")
        line.stepsList.forEach { step ->
            val amount = Pence(step.amountPence).inPounds().padStart(12)
            tell("   ${step.label.padEnd(32)}$amount  ${step.because.substringBefore(", rounded")}")
        }
    }

    private suspend fun follow(id: Long): DeclarationReply {
        tell("5. The person confirms the total and files. The office stores the declaration, but its answer gets lost.")
        service.fileDeclaration(file(id)).expect(StateCase.FILING)
        log.waitFor("is tried again")

        tell("6. The service does not know whether it arrived. So it asks first, and the office has it.")
        log.waitFor("is now RECEIVED")

        tell("7. The clock of the office goes on by two minutes, and its notices come.")
        officeClock.time += Duration.ofMinutes(2)
        log.waitFor("is now RELEASED")
        val released = service.getDeclaration(get(id)).expect(StateCase.RELEASED)
        tell("8. The goods are released, with the MRN ${released.released.mrn}.")

        val entries = office.books().size
        check(entries == 1) { "the office has $entries entries and not one" }
        tell("   The books of the office have exactly one entry, although the first answer never came.")
        return released
    }

    private fun DeclarationReply.expect(state: StateCase): DeclarationReply =
        also { check(it.stateCase == state) { "the declaration is ${it.stateCase} and not $state" } }
}
