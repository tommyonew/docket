package snippets

import dev.docket.domain.declaration.Ready
import dev.docket.domain.duty.Assessment

fun changeAnAmount(ready: Ready, cheaper: Assessment) = ready.copy(assessment = cheaper)
