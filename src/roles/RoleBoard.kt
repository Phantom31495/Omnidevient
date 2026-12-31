package com.zachery.omnidevient.roles

import android.app.role.RoleManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import android.view.inputmethod.InputMethodManager

/**
 * THE ROLE BOARD — live state of every role component Omni
 * declares (v2.10.0). Reads only: package manager (is the
 * component declared?), RoleManager.isRoleHeld, resolveActivity
 * (who answers HOME now), and Settings.Secure strings (default
 * IME, enabled lists, assistant). It never writes a default,
 * never requests a role, never enables anything — the enable
 * path is [openSettings], a deep-link to the exact Android
 * Settings screen where Zachary's own tap decides.
 */
object RoleBoard {

    data class RoleState(
        val def: RoleLogic.RoleDef,
        val declared: Boolean,
        val heldOrEnabled: Boolean,
        /** Who holds it now, when readable; null = not readable, said so. */
        val holder: String?,
        val verdict: String,
        val detail: String
    )

    private fun componentOf(def: RoleLogic.RoleDef): ComponentName =
        ComponentName.unflattenFromString(def.component)
            ?: ComponentName(RoleLogic.PKG, def.component)

    private fun isDeclared(context: Context, def: RoleLogic.RoleDef): Boolean {
        val pm = context.packageManager
        val cn = componentOf(def)
        // Activities and services live in different queries; try both.
        val asActivity = try {
            pm.getActivityInfo(cn, 0); true
        } catch (e: PackageManager.NameNotFoundException) { false }
        if (asActivity) return true
        return try {
            pm.getServiceInfo(cn, 0); true
        } catch (e: PackageManager.NameNotFoundException) { false }
    }

    private fun secure(context: Context, key: String): String =
        try {
            Settings.Secure.getString(context.contentResolver, key) ?: ""
        } catch (e: Exception) { "" }

    private fun roleHeld(context: Context, role: String): Boolean? = try {
        val rm = context.getSystemService(RoleManager::class.java)
        if (rm == null || !rm.isRoleAvailable(role)) null else rm.isRoleHeld(role)
    } catch (e: Exception) { null }

    fun evaluate(context: Context): List<RoleState> {
        val pm = context.packageManager
        return RoleLogic.ROLES.map { def ->
            val declared = isDeclared(context, def)
            var held = false
            var holder: String? = null
            var detail = ""
            when (def.id) {
                "home" -> {
                    val resolve = try {
                        pm.resolveActivity(
                            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME),
                            PackageManager.MATCH_DEFAULT_ONLY
                        )
                    } catch (e: Exception) { null }
                    val pkg = resolve?.activityInfo?.packageName
                    holder = pkg?.let { "$it/${resolve.activityInfo.name}" }
                    val role = roleHeld(context, RoleManager.ROLE_HOME)
                    held = role == true || pkg == RoleLogic.PKG
                    detail = "HOME resolves to ${holder ?: "unreadable"}; " +
                        "RoleManager.isRoleHeld(HOME)=${role ?: "unreadable"}"
                }
                "assistant" -> {
                    val vis = secure(context, "voice_interaction_service")
                    val assistant = secure(context, "assistant")
                    holder = vis.ifBlank { assistant }.ifBlank { null }
                    val role = roleHeld(context, RoleManager.ROLE_ASSISTANT)
                    held = role == true || RoleLogic.isOurs(holder)
                    detail = "voice_interaction_service='$vis'; assistant='$assistant'; " +
                        "RoleManager.isRoleHeld(ASSISTANT)=${role ?: "unreadable"}"
                }
                "ime" -> {
                    val defIme = secure(context, Settings.Secure.DEFAULT_INPUT_METHOD)
                    val enabled = secure(context, Settings.Secure.ENABLED_INPUT_METHODS)
                    holder = defIme.ifBlank { null }
                    val oursEnabled = RoleLogic.inSecureList(enabled, def.component)
                    held = RoleLogic.isOurs(defIme)
                    detail = "default_input_method='$defIme'; " +
                        "our keyboard enabled in list=$oursEnabled; " +
                        "enabled_input_methods has ${enabled.split(':').count { it.isNotBlank() }} entries"
                }
                "a11y" -> {
                    val enabled = secure(context, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
                    held = RoleLogic.inSecureList(enabled, def.component)
                    holder = if (held) def.component else null
                    detail = "in enabled_accessibility_services=$held"
                }
                "notif" -> {
                    val enabled = secure(context, "enabled_notification_listeners")
                    held = RoleLogic.inSecureList(enabled, def.component)
                    holder = if (held) def.component else null
                    detail = "in enabled_notification_listeners=$held"
                }
            }
            RoleState(
                def, declared, held, holder,
                RoleLogic.verdict(declared, held, holder), detail
            )
        }
    }

    /**
     * Open the exact Settings screen for this role (first action in
     * the fallback chain that resolves on this build). Returns the
     * action opened, or null if none resolved — the caller reports
     * that honestly instead of pretending. This is a deep-link for
     * Zachary's tap; it changes nothing by itself.
     */
    fun openSettings(context: Context, def: RoleLogic.RoleDef): String? {
        for (action in def.settingsActions) {
            val intent = Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val resolves = try {
                context.packageManager.resolveActivity(intent, 0) != null
            } catch (e: Exception) { false }
            if (!resolves) continue
            return try {
                context.startActivity(intent)
                action
            } catch (e: Exception) { null }
        }
        return null
    }

    /**
     * The system keyboard picker — Zachary picks the current
     * keyboard himself. (Enabling ours first happens in Settings;
     * the picker only switches among enabled keyboards.)
     */
    fun openImePicker(context: Context): Boolean = try {
        val imm = context.getSystemService(InputMethodManager::class.java)
        imm?.showInputMethodPicker()
        imm != null
    } catch (e: Exception) { false }
}
