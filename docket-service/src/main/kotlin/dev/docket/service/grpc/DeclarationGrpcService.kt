package dev.docket.service.grpc

import dev.docket.api.v1.DeclarationServiceGrpcKt.DeclarationServiceCoroutineImplBase
import dev.docket.service.store.DeclarationStore
import org.springframework.grpc.server.service.GrpcService

@GrpcService
class DeclarationGrpcService(private val store: DeclarationStore) : DeclarationServiceCoroutineImplBase()
