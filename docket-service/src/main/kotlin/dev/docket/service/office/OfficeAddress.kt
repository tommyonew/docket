package dev.docket.service.office

import java.net.URI

private const val THIS_COMPUTER = "127.0.0.1"
private val PORTS = 1..65_535

/** Where the office is: on this computer and nowhere else, so nothing can reach a real authority. */
@JvmInline
value class OfficeAddress(val uri: URI) {
    init {
        require(uri.scheme == "http" && uri.host == THIS_COMPUTER && uri.rawUserInfo == null) {
            "the office must be on $THIS_COMPUTER, not at '$uri'"
        }
        require(uri.port in PORTS) { "the address of the office needs a port: '$uri'" }
        require(uri.rawPath.isEmpty() && uri.rawQuery == null && uri.rawFragment == null) {
            "the address of the office ends with its port: '$uri'"
        }
    }
}
