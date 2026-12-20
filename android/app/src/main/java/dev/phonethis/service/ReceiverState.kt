package dev.phonethis.service

sealed interface ReceiverState {
    data object Stopped : ReceiverState
    data object Starting : ReceiverState
    data class Ready(val code: String, val status: String, val retry: (() -> Unit)? = null) : ReceiverState
    data class Error(val message: String) : ReceiverState
}
