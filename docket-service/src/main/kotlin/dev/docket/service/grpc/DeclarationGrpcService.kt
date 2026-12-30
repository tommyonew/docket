package dev.docket.service.grpc

import dev.docket.api.v1.ApproveLineRequest
import dev.docket.api.v1.CreateDeclarationRequest
import dev.docket.api.v1.DeclarationReply
import dev.docket.api.v1.DeclarationServiceGrpcKt.DeclarationServiceCoroutineImplBase
import dev.docket.api.v1.ExplainReply
import dev.docket.api.v1.FileDeclarationRequest
import dev.docket.api.v1.GetDeclarationRequest
import dev.docket.api.v1.ListForPersonReply
import dev.docket.api.v1.ListForPersonRequest
import dev.docket.domain.declaration.Declaration
import dev.docket.domain.declaration.DeclarationId
import dev.docket.service.store.ApproveResult
import dev.docket.service.store.CreateResult
import dev.docket.service.store.DeclarationStore
import dev.docket.service.store.FileResult
import dev.docket.service.store.PersonStore
import org.springframework.grpc.server.service.GrpcService

/** Each answer goes out after the commit, because the store gives its result only then. */
@GrpcService
class DeclarationGrpcService(private val store: DeclarationStore, private val forPerson: PersonStore) :
    DeclarationServiceCoroutineImplBase() {
    override suspend fun createDeclaration(request: CreateDeclarationRequest): DeclarationReply {
        val creation = fromRequest { request.toCreation() }
        val result = inDatabase { store.create(creation.requestId, creation.invoice, creation.by) }
        return when (result) {
            is CreateResult.Created -> result.draft.toReply()
            is CreateResult.CreatedBefore -> result.declaration.toReply()
            CreateResult.OtherInvoice -> throw otherInvoice()
        }
    }

    override suspend fun approveLine(request: ApproveLineRequest): DeclarationReply {
        val wish = fromRequest { request.toWish() }
        return when (val result = inDatabase { store.approve(wish.id, wish.line, wish.approval) }) {
            is ApproveResult.Approved -> result.declaration.toReply()
            is ApproveResult.AlreadyFiled -> throw alreadyFiled(result.declaration)
            ApproveResult.NoDeclaration -> throw noDeclaration(wish.id)
            ApproveResult.NoSuchLine -> throw noSuchLine(wish.id, wish.line)
            is ApproveResult.TariffTooNew -> throw tariffTooNew(result)
            ApproveResult.ChangedMeanwhile -> throw changedMeanwhile(wish.id)
        }
    }

    override suspend fun fileDeclaration(request: FileDeclarationRequest): DeclarationReply {
        val wish = fromRequest { request.toWish() }
        return when (val result = inDatabase { store.file(wish.id, wish.confirmedTotal, wish.by) }) {
            is FileResult.Filed -> result.filing.toReply()
            is FileResult.FiledBefore -> result.declaration.toReply()
            is FileResult.NotReady -> throw notReady(result.declaration)
            is FileResult.OtherTotal -> throw otherTotal(wish.id, wish.confirmedTotal, result.total)
            is FileResult.FiledWithOtherTotal -> throw filedWithOtherTotal(result.declaration, wish.confirmedTotal)
            is FileResult.OtherDay -> throw otherDay(wish.id, result)
            FileResult.NoDeclaration -> throw noDeclaration(wish.id)
            FileResult.ChangedMeanwhile -> throw changedMeanwhile(wish.id)
        }
    }

    override suspend fun getDeclaration(request: GetDeclarationRequest): DeclarationReply = find(request).toReply()

    override suspend fun explainDeclaration(request: GetDeclarationRequest): ExplainReply =
        find(request).toExplanation()

    override suspend fun listForPerson(request: ListForPersonRequest): ListForPersonReply =
        inDatabase { forPerson.list() }.toReply()

    private suspend fun find(request: GetDeclarationRequest): Declaration {
        val id: DeclarationId = fromRequest { request.toId() }
        return inDatabase { store.find(id) } ?: throw noDeclaration(id)
    }
}
