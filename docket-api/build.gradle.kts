import org.springframework.boot.gradle.plugin.SpringBootPlugin

// The .proto file and the code made from it.
plugins {
    alias(libs.plugins.protobuf)
}

dependencies {
    api(platform(SpringBootPlugin.BOM_COORDINATES))
    api(libs.grpc.kotlin.stub)
    api(libs.grpc.protobuf)
    api(libs.protobuf.kotlin)
}

protobuf {
    protoc { artifact = libs.protoc.asProvider().get().toString() }
    plugins {
        create("grpc") { artifact = libs.protoc.gen.grpc.java.get().toString() }
        create("grpckt") { artifact = libs.protoc.gen.grpc.kotlin.get().toString() + ":jdk8@jar" }
    }
    generateProtoTasks {
        all().configureEach {
            plugins {
                create("grpc")
                create("grpckt")
            }
            builtins { create("kotlin") }
        }
    }
}
