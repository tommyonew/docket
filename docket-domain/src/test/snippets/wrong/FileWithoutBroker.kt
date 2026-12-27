package snippets

import dev.docket.domain.declaration.NeedsBroker
import java.time.Instant

fun fileWithoutBroker(unclear: NeedsBroker, at: Instant) = unclear.file(at)
