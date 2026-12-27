package snippets

import dev.docket.domain.declaration.Accepted
import dev.docket.domain.declaration.Filing
import dev.docket.domain.declaration.Refused
import dev.docket.domain.declaration.Released
import java.time.Instant

class FileTwice(val at: Instant) {
    fun file(filing: Filing) = filing.file(at)

    fun file(accepted: Accepted) = accepted.file(at)

    fun file(released: Released) = released.file(at)

    fun file(refused: Refused) = refused.file(at)
}
