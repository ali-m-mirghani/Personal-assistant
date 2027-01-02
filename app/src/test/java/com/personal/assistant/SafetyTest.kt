package com.personal.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** The checks of SPEC.md section 9 that can be read from the sources. */
class SafetyTest {
    private val main = listOf(File("src/main"), File("app/src/main")).first { it.isDirectory }
    // The shared module is held to the same rules: code moved there must not escape them.
    private val shared = listOf(File("../core/src/main"), File("core/src/main")).first { it.isDirectory }
    private val computer = listOf(File("../desktop/src/main"), File("desktop/src/main")).first { it.isDirectory }
    private val sources = listOf(main, shared, computer).flatMap { root ->
        root.walkTopDown().filter { it.extension in setOf("kt", "cpp", "xml", "json") }.toList()
    }

    private fun matching(pattern: String) = sources.filter { Regex(pattern).containsMatchIn(it.readText()) }.map { it.name }

    @Test fun onlyTheDownloaderAndHttpUseTheNetwork() = assertEquals(
        // Actions.kt, LocalModel.kt, HomeLink.kt and McpAuth.kt are the computer's.
        listOf("Actions.kt", "HomeLink.kt", "Http.kt", "LocalModel.kt", "McpAuth.kt", "McpSignIn.kt", "ModelDownloader.kt"),
        matching("""java\.net\.|okhttp|retrofit|io\.ktor|<sys/socket\.h>""").sorted()
    )

    @Test fun theComputersModelNeverLeavesTheComputer() {
        val code = sources.single { it.name == "LocalModel.kt" }.readText()
        val addresses = Regex("""https?://[^/:"$]+""").findAll(code).map { it.value }.toList()
        assertEquals(listOf("http://127.0.0.1"), addresses)
        assertTrue(code.contains(""""--host", "127.0.0.1""""))
        assertTrue(code.contains("Proxy.NO_PROXY"))
    }

    @Test fun theHomeLinkNeedsTheKeyAndLeadsOnlyToTheEngine() {
        val code = sources.single { it.name == "HomeLink.kt" }.readText()
        assertEquals(listOf("http://127.0.0.1"), Regex("""https?://[^/:"$]+""").findAll(code).map { it.value }.toList())
        assertTrue(code.contains("!right -> reply(exchange, 401"))
        assertTrue(code.contains("MessageDigest.isEqual"))
        assertTrue(!code.contains("0.0.0.0"))
    }

    /** Actions.kt only hands an address to the browser; nothing from the network or the model can act. */
    @Test fun computerActionsComeOnlyFromTheWindow() {
        val code = sources.single { it.name == "Actions.kt" }.readText()
        assertEquals(listOf("java.net.URI"), Regex("""java\.net\.\w+""").findAll(code).map { it.value }.toList())
        assertEquals(listOf("Actions.kt", "Approvals.kt", "Main.kt", "RemoteApi.kt"), matching("""\bAction\.(parse|Open|Site|Find|Read|NewFolder|Transfer|Delete|Running|Close|Command|Screenshot|Click|Type|Keys|Phone|Connector)\b|sealed class Action\b""").sorted())
        // Run in one place only, behind the answer to its card.
        assertEquals(listOf("Approvals.kt"), sources.filter { "desktop" in it.path && "action.run()" in it.readText() }.map { it.name })
    }

    @Test fun onlyApprovedActionsMoveTheMouseOrTouchTheScreen() =
        assertEquals(listOf("Actions.kt"), matching("""java\.awt\.Robot"""))

    /** The phone's requests need their own key and can only offer and answer; they run nothing. */
    @Test fun commandsFromThePhoneNeedTheirOwnKeyAndACard() {
        val api = sources.single { it.name == "RemoteApi.kt" }.readText()
        assertTrue(api.contains("MessageDigest.isEqual"))
        assertTrue(api.contains("Device.PHONE"))
        assertTrue(!api.contains("Device.COMPUTER"))
    }

    /** A connector's tool is run from one place: the card's action. The phone has no way to it. */
    @Test fun connectorToolsRunOnlyBehindACard() {
        val desktop = sources.filter { "desktop" in it.path }
        assertEquals(listOf("Main.kt"), desktop.filter { "mcp.call(" in it.readText() }.map { it.name })
        assertEquals(listOf("ConnectorsPage.kt", "McpClient.kt"), desktop.filter { Regex("""\bMcp\b""").containsMatchIn(it.readText()) }.map { it.name }.sorted())
        assertTrue(!sources.single { it.name == "McpClient.kt" }.readText().contains("instanceFollowRedirects = true"))
    }

    /** The phone's sign-in listens to this phone only and sends through the https-only transport. */
    @Test fun signingInListensOnTheDeviceOnly() {
        val code = sources.single { it.name == "McpSignIn.kt" }.readText()
        assertTrue(code.contains("""ServerSocket(0, 5, InetAddress.getByName("127.0.0.1"))"""))
        assertTrue(!code.contains("openConnection"))
    }

    @Test fun webViewOnlyShowsPagesAndIsSealed() {
        assertEquals(listOf("HtmlPreview.kt"), matching("""android\.webkit"""))
        val view = sources.single { it.name == "HtmlPreview.kt" }.readText()
        listOf("blockNetworkLoads = true", "allowFileAccess = false", "allowContentAccess = false", "javaScriptEnabled = script")
            .forEach { assertTrue(it, view.contains(it)) }
        assertTrue(sources.single { it.name == "PreviewScreen.kt" }.readText().contains("var script by remember { mutableStateOf(false) }"))
        assertEquals(emptyList<String>(), matching("""addJavascriptInterface"""))
    }

    @Test fun noEmbeddedKeys() = assertEquals(
        emptyList<String>(), matching("""\b(hf_|sk-|ghp_)[A-Za-z0-9]{16,}|AIza[0-9A-Za-z_-]{30,}""")
    )

    @Test fun noEmbeddedPhoneNumbers() = assertEquals(emptyList<String>(), matching(""""\+?\d{9,15}""""))

    @Test fun noAccessibilityServiceOrSilentSending() =
        assertEquals(emptyList<String>(), matching("""AccessibilityService|SmsManager|dispatchGesture"""))

    @Test fun manifestKeepsDataOnThePhone() {
        val manifest = File(main, "AndroidManifest.xml").readText()
        assertTrue(manifest.contains("""android:allowBackup="false""""))
        assertTrue(manifest.contains("""android:usesCleartextTraffic="false""""))
    }
}
