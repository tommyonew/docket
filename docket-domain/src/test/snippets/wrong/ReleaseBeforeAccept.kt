package snippets

import dev.docket.domain.declaration.Filing
import java.time.Instant

fun releaseBeforeAccept(filing: Filing, at: Instant) = filing.release(at)
