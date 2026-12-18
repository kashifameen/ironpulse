package com.ironpulse.app.service

import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

/** Buttons on the rest-timer notification, passed to whoever owns the countdown (the ViewModel). */
enum class RestTimerCommand { ADD_15, SKIP }

object RestTimerBus {
    private val _commands = MutableSharedFlow<RestTimerCommand>(
        extraBufferCapacity = 8,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val commands: SharedFlow<RestTimerCommand> = _commands.asSharedFlow()

    /** False when nobody is listening (the app's process was restarted and no workout screen exists). */
    fun send(command: RestTimerCommand): Boolean {
        if (_commands.subscriptionCount.value == 0) return false
        return _commands.tryEmit(command)
    }
}
