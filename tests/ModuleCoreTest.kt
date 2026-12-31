package com.zachery.omnidevient.modules

import java.io.File
import java.security.KeyPair
import java.security.KeyStore
import java.security.PrivateKey
import java.security.Signature
import java.security.cert.X509Certificate
import java.util.Base64

/**
 * Headless tests for the module core, including a real sign/verify
 * cycle with a generated house-style key. Pure JVM, no Android.
 * Run via tests/run-tests.sh.
 */
private var passed = 0
private var failed = 0

private fun check(name: String, cond: Boolean) {
    if (cond) { passed++; println("PASS $name") }
    else { failed++; println("FAIL $name") }
}

/**
 * A real self-signed house-style key + cert, minted with the JDK's
 * own keytool into a temp keystore (standard APIs only — the
 * sun.security.x509 internals are not exported on this JDK).
 */
private fun houseKey(): Pair<KeyPair, X509Certificate> {
    val dir = java.nio.file.Files.createTempDirectory("omni-module-test").toFile()
    val store = File(dir, "house.p12")
    val keytool = File(System.getProperty("java.home"), "bin/keytool").absolutePath
    val proc = ProcessBuilder(
        keytool, "-genkeypair", "-alias", "house", "-keyalg", "RSA", "-keysize", "2048",
        "-sigalg", "SHA256withRSA", "-dname", "CN=Omni Test House Key", "-validity", "365",
        "-keystore", store.absolutePath, "-storetype", "PKCS12",
        "-storepass", "changeit", "-keypass", "changeit"
    ).redirectErrorStream(true).start()
    val out = proc.inputStream.readBytes().toString(Charsets.UTF_8)
    check("keytool mints test house key", proc.waitFor() == 0 && store.isFile)
    if (!store.isFile) println(out)
    val ks = KeyStore.getInstance("PKCS12")
    store.inputStream().use { ks.load(it, "changeit".toCharArray()) }
    val cert = ks.getCertificate("house") as X509Certificate
    val private = ks.getKey("house", "changeit".toCharArray()) as PrivateKey
    return KeyPair(cert.publicKey, private) to cert
}

private fun signedPackage(
    keyPair: java.security.KeyPair,
    cert: X509Certificate,
    manifest: String,
    script: String
): Map<String, ByteArray> {
    val entries = linkedMapOf(
        ModuleCore.MANIFEST_NAME to manifest.toByteArray(Charsets.UTF_8),
        "action.sh" to script.toByteArray(Charsets.UTF_8),
        ModuleCore.SIGNER_CERT_NAME to cert.encoded
    )
    val sig = Signature.getInstance("SHA256withRSA")
    sig.initSign(keyPair.private)
    sig.update(ModuleCore.canonicalDigest(entries))
    entries[ModuleCore.SIGNATURE_NAME] =
        Base64.getEncoder().encode(sig.sign())
    return entries
}

fun main() {
    // Manifest parsing.
    val good = ModuleCore.parseManifest(
        "id=hello-module\nname=Hello\nversion=1.0\nversionCode=3\nentry=action.sh\nscopes=read,act\n"
    )
    check("manifest parses", good is ModuleCore.ParseResult.Ok &&
        (good as ModuleCore.ParseResult.Ok).manifest.id == "hello-module")
    check("bad id refused",
        ModuleCore.parseManifest("id=Bad Id!\nversionCode=1\n") is ModuleCore.ParseResult.Bad)
    check("traversal entry refused",
        ModuleCore.parseManifest("id=ok-module\nversionCode=1\nentry=../evil.sh\n") is ModuleCore.ParseResult.Bad)
    check("unknown scope refused",
        ModuleCore.parseManifest("id=ok-module\nversionCode=1\nscopes=root\n") is ModuleCore.ParseResult.Bad)
    check("missing versionCode refused",
        ModuleCore.parseManifest("id=ok-module\n") is ModuleCore.ParseResult.Bad)

    // Real signature cycle.
    val (keyPair, cert) = houseKey()
    val fingerprint = ModuleCore.certFingerprint(cert.encoded)
    val manifestText = "id=hello-module\nname=Hello\nversion=1.0\nversionCode=3\nentry=action.sh\nscopes=read\n"
    val pkg = signedPackage(keyPair, cert, manifestText, "echo hello\n")

    check("signed+allowlisted verifies",
        ModuleCore.verifyPackage(pkg, setOf(fingerprint)) is ModuleCore.VerifyResult.Ok)
    check("empty allowlist refuses everything",
        ModuleCore.verifyPackage(pkg, emptySet()) is ModuleCore.VerifyResult.Refused)
    check("unlisted signer refused",
        ModuleCore.verifyPackage(pkg, setOf("a".repeat(64))) is ModuleCore.VerifyResult.Refused)

    val tampered = pkg.toMutableMap()
    tampered["action.sh"] = "rm -rf /\n".toByteArray(Charsets.UTF_8)
    val tamperVerdict = ModuleCore.verifyPackage(tampered, setOf(fingerprint))
    check("tampered script refused", tamperVerdict is ModuleCore.VerifyResult.Refused &&
        (tamperVerdict as ModuleCore.VerifyResult.Refused).reason.contains("changed after signing"))

    val unsigned = pkg - ModuleCore.SIGNATURE_NAME
    check("unsigned refused",
        ModuleCore.verifyPackage(unsigned, setOf(fingerprint)) is ModuleCore.VerifyResult.Refused)
    val noEntry = signedPackage(keyPair, cert,
        "id=hello-module\nversionCode=3\nentry=missing.sh\nscopes=read\n", "echo hi\n")
    check("missing entry refused",
        ModuleCore.verifyPackage(noEntry, setOf(fingerprint)) is ModuleCore.VerifyResult.Refused)

    // Registry lifecycle + replacement law.
    val registry = ModuleCore.Registry()
    fun record(versionCode: Long, signer: String = fingerprint) = ModuleCore.ModuleRecord(
        manifest = ModuleCore.Manifest("hello-module", "Hello", "1.$versionCode", versionCode, "", "", "action.sh", setOf("read")),
        signerFingerprint = signer,
        sourcePath = "/tmp/hello.zip"
    )
    check("register", registry.register(record(3)) is ModuleCore.RegisterResult.Registered)
    check("enable loads", registry.enable("hello-module").contains("ON") &&
        registry.get("hello-module")?.state == ModuleCore.State.ENABLED)
    check("disable unloads", registry.disable("hello-module").contains("OFF") &&
        registry.get("hello-module")?.state == ModuleCore.State.DISABLED)
    check("downgrade refused", registry.register(record(2)) is ModuleCore.RegisterResult.Refused)
    check("same version refused", registry.register(record(3)) is ModuleCore.RegisterResult.Refused)
    check("different signer takeover refused",
        registry.register(record(9, "b".repeat(64))) is ModuleCore.RegisterResult.Refused)
    check("same signer upgrade replaces",
        registry.register(record(4)) is ModuleCore.RegisterResult.Registered &&
            registry.get("hello-module")?.manifest?.versionCode == 4L)
    check("unknown module enable says so", registry.enable("nope").contains("no module"))

    val failedRegistry = ModuleCore.Registry()
    failedRegistry.register(record(1))
    failedRegistry.markFailed("hello-module", "signature broke")
    check("failed module cannot load", failedRegistry.enable("hello-module").startsWith("REFUSED"))

    // Built-ins: listed, always on, unshadowable.
    val withBuiltIns = ModuleCore.Registry()
    ModuleCore.builtIns().forEach { withBuiltIns.register(it) }
    check("built-ins listed", withBuiltIns.list().size == ModuleCore.builtIns().size)
    check("built-in disable refused politely",
        withBuiltIns.disable("forge").contains("built-in"))
    val shadow = ModuleCore.ModuleRecord(
        manifest = ModuleCore.Manifest("forge", "Fake Forge", "9", 99, "", "", "action.sh", setOf("read")),
        signerFingerprint = fingerprint, sourcePath = "/tmp/fake.zip"
    )
    check("package cannot shadow built-in",
        withBuiltIns.register(shadow) is ModuleCore.RegisterResult.Refused)

    // Top scope ordering.
    val gated = ModuleCore.ModuleRecord(
        manifest = ModuleCore.Manifest("gated-mod", "G", "1", 1, "", "", "action.sh", setOf("read", "gated")),
        signerFingerprint = fingerprint, sourcePath = "/tmp/g.zip"
    )
    check("top scope gated wins", gated.topScope == "gated")

    println("ModuleCoreTest: $passed passed, $failed failed")
    if (failed > 0) kotlin.system.exitProcess(1)
}
