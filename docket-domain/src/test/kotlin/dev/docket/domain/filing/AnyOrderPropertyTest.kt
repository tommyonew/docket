package dev.docket.domain.filing

import dev.docket.domain.declaration.Declaration
import dev.docket.domain.declaration.ID
import dev.docket.domain.declaration.Lrn
import dev.docket.domain.declaration.MRN
import dev.docket.domain.declaration.PROBLEMS
import dev.docket.domain.declaration.accepted
import dev.docket.domain.declaration.filing
import dev.docket.domain.declaration.refused
import dev.docket.domain.declaration.released
import dev.docket.domain.filing.Notice.AcceptedNotice
import dev.docket.domain.filing.Notice.RefusedNotice
import dev.docket.domain.filing.Notice.ReleasedNotice
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.kotest.property.Arb
import io.kotest.property.RandomSource
import io.kotest.property.arbitrary.element
import io.kotest.property.arbitrary.flatMap
import io.kotest.property.arbitrary.list
import io.kotest.property.arbitrary.shuffle
import io.kotest.property.checkAll
import kotlinx.coroutines.runBlocking
import org.junit.jupiter.api.Test

/** Any order and any number of copies of the same notices ends in the same state. */
class AnyOrderPropertyTest {
    private val isAccepted = AcceptedNotice(Lrn(ID), accepted.acceptedAt, MRN)
    private val isReleased = ReleasedNotice(Lrn(ID), released.releasedAt, MRN)
    private val isRefused = RefusedNotice(Lrn(ID), accepted.acceptedAt, PROBLEMS)

    /** Every one of [notices] at least once, with copies, in any order. The seed of a failure gives the same order again. */
    private fun shuffled(vararg notices: Notice): Arb<List<Notice>> =
        Arb.list(Arb.element(notices.toList()), 0..6).flatMap { copies -> Arb.shuffle(copies + notices) }

    /** Like the reader: one that is too early waits, and is tried again after the next move. */
    private fun after(notices: List<Notice>): Declaration {
        val (last, waiting) = notices.fold(filing as Declaration to emptyList<Notice>()) { (current, waiting), notice ->
            tryAll(current, waiting + notice)
        }
        waiting shouldBe emptyList()
        return last
    }

    private fun tryAll(current: Declaration, waiting: List<Notice>): Pair<Declaration, List<Notice>> {
        val decided = waiting.map { it to decide(current, it) }
        decided.filter { it.second is Decision.Conflict } shouldBe emptyList()
        val (notice, move) = decided.firstOrNull { it.second is Decision.Move }
            ?: return current to decided.filter { it.second == Decision.TooEarly }.map { it.first }
        return tryAll(move.shouldBeInstanceOf<Decision.Move>().next, waiting - notice)
    }

    @Test
    fun `one seed gives one order, so a failure can be repeated`() {
        val orders = shuffled(isAccepted, isReleased)
        val (first, second) = List(2) { orders.samples(RandomSource.seeded(7)).take(50).map { it.value }.toList() }
        second shouldBe first
    }

    @Test
    fun `accepted and released end in released`() = runBlocking<Unit> {
        checkAll(shuffled(isAccepted, isReleased)) { notices -> after(notices) shouldBe released }
    }

    @Test
    fun `accepted alone and refused alone end there`() = runBlocking<Unit> {
        checkAll(shuffled(isAccepted)) { notices -> after(notices) shouldBe accepted }
        checkAll(shuffled(isRefused)) { notices -> after(notices) shouldBe refused }
    }
}
