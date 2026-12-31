package com.zachery.omnidevient.roles

import android.content.Context
import com.zachery.omnidevient.core.EventOutbox
import com.zachery.omnidevient.probe.ProbeSink
import org.json.JSONArray
import org.json.JSONObject

/**
 * ROLES PROBE — on-device proof of the declared-not-seized role
 * components (v2.10.0). Reports, per role: declared in the
 * manifest, held/enabled right now, who holds it when readable,
 * the honest verdict word, and the raw read detail. It changes
 * nothing — no defaults written, no roles requested. Writes
 * probe/roles.json via ProbeSink, like every other organ.
 *
 * allOk means: every role Omni claims to declare is actually
 * declared in the installed manifest. Held/not-held is reported,
 * never gated — holding is Zachary's tap, not a build property.
 */
object RolesProbe {

    fun runProbe(context: Context): String {
        val states = RoleBoard.evaluate(context)
        val arr = JSONArray()
        for (s in states) {
            arr.put(
                JSONObject()
                    .put("id", s.def.id)
                    .put("label", s.def.label)
                    .put("component", s.def.component)
                    .put("declared", s.declared)
                    .put("heldOrEnabled", s.heldOrEnabled)
                    .put("holder", s.holder ?: JSONObject.NULL)
                    .put("verdict", s.verdict)
                    .put("detail", s.detail)
                    .put("settingsActions", JSONArray(s.def.settingsActions))
            )
        }
        val allDeclared = states.all { it.declared }
        val json = JSONObject()
            .put("organ", "ROLES")
            .put("roles", arr)
            .put("allDeclared", allDeclared)
            .put("allOk", allDeclared)
            .put(
                "note",
                "declared-not-seized: holding any role is Zachary's Settings tap; " +
                    "this probe only reads"
            )
            .toString()
        ProbeSink.write(context, "roles", json)
        EventOutbox.record(context, "PROBE", JSONObject().put("organ", "ROLES"))
        return json
    }
}
