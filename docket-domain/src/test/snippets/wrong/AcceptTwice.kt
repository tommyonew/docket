package snippets

import dev.docket.domain.declaration.Accepted
import dev.docket.domain.declaration.Mrn
import java.time.Instant

fun acceptTwice(accepted: Accepted, mrn: Mrn, at: Instant) = accepted.accept(mrn, at)
