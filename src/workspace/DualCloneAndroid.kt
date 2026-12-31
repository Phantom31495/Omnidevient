package com.zachery.omnidevient.workspace

/**
 * Android adapter contract — NOT yet wired into build/manifest.
 * Grade: DESIGN-ONLY until implemented + proven on S24.
 *
 * Real mechanisms (Android platform, mechanism-only synthesis):
 * 1. Omni holds Device Owner (crown, verified 2026-12-13 record).
 * 2. Provision managed profile:
 *    - Intent ACTION_PROVISION_MANAGED_PROFILE with
 *      EXTRA_PROVISIONING_DEVICE_ADMIN_COMPONENT_NAME = Omni admin, or
 *    - DevicePolicyManager.createAndManageUser(admin, name, adminComponent,
 *      null, flags) as Device Owner (API 24+; managed profile flag
 *      CREATE_MANAGED_PROFILE). Zachary consent tap required by platform.
 * 3. Clone app into profile: PackageManager.installExistingPackage(pkg)
 *    from profile context / DevicePolicyManager.installExistingPackage
 *    (profile owner). Same APK, separate user data sandbox, separate
 *    account sign-in per profile — that is the dual-app clone.
 * 4. Launch cross-profile: CrossProfileApps.startMainActivity(component,
 *    targetUser) / getTargetUserProfiles(); launcher shows badged icon.
 * 5. Sync: agents never share app data/credentials across profiles.
 *    Omni ledger (DualCloneCore.Ledger) syncs via outbound relay /
 *    Muse Network / shared Space; deltaFor() payloads only.
 * 6. Limits: one managed profile per device (plus personal); further
 *    agents = additional users only if Device Owner + OEM allows, or
 *    separate accounts inside one clone. Samsung Dual Messenger /
 *    Secure Folder are OEM allowlist routes, not Omni-controlled.
 *    Secure Folder clone needs Zachary fingerprint/PIN (his tap).
 */
object DualCloneAndroid {
    const val GRADE = "DESIGN-ONLY"
    val provisioningSteps = listOf(
        "verify Device Owner live (dpm get-device-owner / dumpsys device_policy)",
        "Zachary consent tap: provision managed profile",
        "createAndManageUser(CREATE_MANAGED_PROFILE) or ACTION_PROVISION_MANAGED_PROFILE",
        "installExistingPackage(com.facebook.aura) into profile user",
        "sign in second Muse account inside clone (Zachary tap, credentials never via Omni)",
        "CrossProfileApps launch proof + badged icon screenshot",
        "ledger delta sync proof Merlin<->Arthur, convergence readback",
        "grade EXACT only after all above on S24"
    )
}
