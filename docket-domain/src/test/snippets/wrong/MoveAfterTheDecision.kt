package snippets

import dev.docket.domain.declaration.Accepted
import dev.docket.domain.declaration.Mrn
import dev.docket.domain.declaration.Refused
import dev.docket.domain.declaration.Released
import java.time.Instant

class MoveAfterTheDecision(val mrn: Mrn, val at: Instant, val problems: List<String>) {
    fun refuse(accepted: Accepted) = accepted.refuse(problems)

    fun refuse(released: Released) = released.refuse(problems)

    fun refuse(refused: Refused) = refused.refuse(problems)

    fun accept(released: Released) = released.accept(mrn, at)

    fun accept(refused: Refused) = refused.accept(mrn, at)

    fun release(released: Released) = released.release(at)

    fun release(refused: Refused) = refused.release(at)
}
