package snippets

import dev.docket.domain.declaration.Draft
import java.time.Instant

fun fileADraft(draft: Draft, at: Instant) = draft.file(at)
