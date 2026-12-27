package snippets

import dev.docket.domain.declaration.Accepted
import dev.docket.domain.declaration.Declaration
import dev.docket.domain.declaration.Filing
import dev.docket.domain.declaration.Open
import dev.docket.domain.declaration.Released

fun canStillChange(declaration: Declaration): Boolean = when (declaration) {
    is Open -> true
    is Filing, is Accepted, is Released -> false
}
