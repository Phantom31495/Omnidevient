package com.zachery.omnidevient.broker

/**
 * The lane rung-B authority operations execute through — now backed
 * by Omnidevient's OWN broker (E2) once its server is deposited and
 * attach is granted. Fails closed and honest when the broker is down:
 * the lane never silently falls back to another app's privilege.
 */
object BrokerLane {

    data class ExecResult(val ok: Boolean, val exitCode: Int, val stdout: String, val stderr: String)

    fun isFitted(): Boolean = BrokerClient.isGranted()

    fun exec(command: String): ExecResult {
        val r = BrokerClient.exec(command)
        return ExecResult(r.ok, r.exitCode, r.stdout, r.stderr)
    }
}
