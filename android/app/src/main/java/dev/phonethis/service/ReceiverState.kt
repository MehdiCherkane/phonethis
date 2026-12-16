package dev.phonethis.service

sealed interface ReceiverState {
    data object Stopped : ReceiverState
    data object Starting : ReceiverState
    data class Ready(val ip: String, val port: Int) : ReceiverState
    data class Error(val message: String) : ReceiverState
}
