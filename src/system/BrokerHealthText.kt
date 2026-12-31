package com.zachery.omnidevient.system

/**
 * Plain broker-health wording from live readings only.
 *
 * Regression guard for 2026-12-13: LaneHealth used to print a
 * hardcoded "NO_ENDPOINT — first pairing needs a code" string
 * regardless of the broker's actual state. That constant caused
 * a misdiagnosis (the broker server process had died at install;
 * no pairing code was ever needed). The wording below is derived
 * from the two live inputs and mentions a pairing code only when
 * the self-start leg has actually reported NOT_PAIRED.
 */
object BrokerHealthText {

    fun describe(brokerAttached: Boolean, selfStartState: String): String {
        val state = selfStartState.ifBlank { "never probed" }
        return when {
            brokerAttached ->
                "attached — broker server live; self-start leg: $state " +
                    "(no pairing code needed while attached)"
            state == "NOT_PAIRED" ->
                "not attached — self-start leg: NOT_PAIRED; first pairing " +
                    "needs a code typed on the phone (his tap), or restart " +
                    "the broker server through the shell route"
            else ->
                "not attached — self-start leg: $state; restart the broker " +
                    "server (it dies on install) or Shizuku+ Start revives it"
        }
    }
}
