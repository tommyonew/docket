package snippets

import dev.docket.domain.duty.InvoiceLine
import dev.docket.domain.tariff.Origin

fun plainLongAsPence() = InvoiceLine(1, "tubes", 800_000L, Origin("US"))
