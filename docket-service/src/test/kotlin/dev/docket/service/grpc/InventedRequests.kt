package dev.docket.service.grpc

import dev.docket.api.v1.ApproveLineRequest
import dev.docket.api.v1.CreateDeclarationRequest
import dev.docket.api.v1.FileDeclarationRequest
import dev.docket.api.v1.GetDeclarationRequest
import dev.docket.api.v1.Invoice
import dev.docket.api.v1.approveLineRequest
import dev.docket.api.v1.createDeclarationRequest
import dev.docket.api.v1.fileDeclarationRequest
import dev.docket.api.v1.getDeclarationRequest
import dev.docket.api.v1.invoice
import dev.docket.api.v1.invoiceLine
import dev.docket.api.v1.lineDecision

/** The same invoice as `INVOICE` of the store tests, typed again as a caller sends it. */
internal val SENT_INVOICE: Invoice = invoice {
    reference = "INV-7"
    lines += invoiceLine {
        number = 1
        description = "aluminium tubes"
        valuePence = 800_000
        origin = "US"
    }
    lines += invoiceLine {
        number = 2
        description = "coated garments"
        valuePence = 200_000
        origin = "US"
    }
    transportToBorderPence = 50_000
    costsAfterBorderPence = 12_000
}

internal val CREATE: CreateDeclarationRequest = createDeclarationRequest {
    requestId = "r-1"
    invoice = SENT_INVOICE
    createdBy = "Alex Example"
}

internal fun approveTubes(id: Long): ApproveLineRequest = approveLineRequest {
    declarationId = id
    line = 1
    decision = lineDecision {
        code = "7612100000"
        documents += "Y053"
        approvedBy = "Alex Example"
    }
}

internal fun approveGarments(id: Long): ApproveLineRequest = approveLineRequest {
    declarationId = id
    line = 2
    decision = lineDecision {
        code = "6113009000"
        approvedBy = "Kim Sample"
    }
}

internal fun file(id: Long, total: Long = 303_120): FileDeclarationRequest = fileDeclarationRequest {
    declarationId = id
    confirmedTotalPence = total
    filedBy = "Kim Sample"
}

internal fun get(id: Long): GetDeclarationRequest = getDeclarationRequest { declarationId = id }
