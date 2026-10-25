package com.ernestnguyen.cmcu.iu.portal

import android.net.Uri
import android.webkit.WebView
import com.ernestnguyen.cmcu.R
import com.ernestnguyen.cmcu.auth.SiteSignIn
import com.ernestnguyen.cmcu.ui.common.UiText
import kotlinx.coroutines.CoroutineScope
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull

private const val LOGIN_PATH = "/congthongtin/login.aspx"
private const val LOGIN_URL = "$PORTAL_ORIGIN$LOGIN_PATH"
private const val PROBE_INTERVAL_MS = 700L

/** How many probes to wait for the menu (and its "Lịch cá nhân" id) once a token exists. */
private const val MENU_WAIT_PROBES = 15

/** login.aspx offers the portal's own password form too; this takes its Microsoft link instead. */
private const val FOLLOW_MICROSOFT_JS = """
(function () {
  var link = document.querySelector('a[href*="login.microsoftonline.com"]');
  if (link) location.href = link.href;
})();
"""

/**
 * Reads the session the portal's own `AFG()` puts on `edu.system` after Microsoft sign-in,
 * plus the ids of the "Lịch cá nhân" and grades entries from the menu list `getlistByUser_ChucNang` loads.
 */
private const val PROBE_JS = """
(function () {
  try {
    var s = (typeof edu !== 'undefined' && edu) ? edu.system : null;
    if (!s || !s.tokenJWT || !s.userId) return null;
    var list = s.dtChucNang || [], match = null, grades = null;
    for (var i = 0; i < list.length; i++) {
      var file = String(list[i].DUONGDANFILE || '').toLowerCase();
      var name = String(list[i].TENCHUCNANG || '').toLowerCase();
      if (match === null && (file.indexOf('lichhoc') >= 0 || name.indexOf('lịch cá nhân') >= 0)) match = list[i].ID;
      if (grades === null && (file.indexOf('diemhoc') >= 0 || name.indexOf('kết quả học tập') >= 0 || name.indexOf('điểm học') >= 0)) grades = list[i].ID;
    }
    return JSON.stringify({
      token: s.tokenJWT, userId: s.userId, clientIP: s.clientIP || '',
      chucNangId: match, gradesChucNangId: grades, currentChucNangId: s.strChucNang_Id || '', menuLoaded: list.length > 0
    });
  } catch (e) { return null; }
})();
"""

private class Probe(
    val token: String,
    val userId: String,
    val clientIp: String,
    val chucNangId: String?,
    val gradesChucNangId: String?,
    val currentChucNangId: String,
    val menuLoaded: Boolean,
)

/** Signs in to the student portal through its Microsoft link and stores the session its pages end up with. */
class PortalSignIn(private val store: SessionStore) : SiteSignIn {
    override val siteName = "IU portal"
    override val displayName = R.string.site_portal

    override fun start(web: WebView, scope: CoroutineScope, finish: (failure: UiText?) -> Unit): SiteSignIn.Attempt {
        val attempt = object : SiteSignIn.Attempt {
            var done = false
            var followedMicrosoft = false

            override fun pageFinished(web: WebView, url: Uri) {
                // Microsoft posts back to login.aspx too, so the link is only taken the first time.
                if (done || followedMicrosoft || !url.path.orEmpty().equals(LOGIN_PATH, ignoreCase = true)) return
                followedMicrosoft = true
                web.evaluateJavascript(FOLLOW_MICROSOFT_JS, null)
            }

            override fun cancel() {
                done = true
            }
        }
        startSessionProbe(web, cancelled = { attempt.done }) { session ->
            attempt.done = true
            store.save(session)
            finish(null)
        }
        web.loadUrl(LOGIN_URL)
        return attempt
    }
}

/** Polls the page until the portal has a signed-in session, then reports it once. */
private fun startSessionProbe(webView: WebView, cancelled: () -> Boolean, onFound: (Session) -> Unit) {
    var probesWithToken = 0
    lateinit var tick: Runnable
    tick = Runnable {
        // Posted runnables only run once the view is attached; stop for good after it is released.
        if (cancelled() || !webView.isAttachedToWindow) return@Runnable
        webView.evaluateJavascript(PROBE_JS) { raw ->
            if (cancelled()) return@evaluateJavascript
            val probe = parseProbe(raw)
            when {
                probe == null -> webView.postDelayed(tick, PROBE_INTERVAL_MS)
                (probe.menuLoaded && probe.chucNangId != null) || probesWithToken >= MENU_WAIT_PROBES -> onFound(
                    Session(
                        token = probe.token,
                        userId = probe.userId,
                        chucNangId = probe.chucNangId ?: probe.currentChucNangId,
                        portalIp = probe.clientIp,
                        gradesChucNangId = probe.gradesChucNangId.orEmpty(),
                    )
                )
                else -> {
                    probesWithToken++
                    webView.postDelayed(tick, PROBE_INTERVAL_MS)
                }
            }
        }
    }
    webView.post(tick)
}

/** `evaluateJavascript` hands back the script's return value JSON-encoded, so the payload is a JSON string inside JSON. */
private fun parseProbe(raw: String?): Probe? {
    if (raw == null || raw == "null") return null
    return try {
        val payload = (Json.parseToJsonElement(raw) as? JsonPrimitive)?.contentOrNull ?: return null
        val obj = Json.parseToJsonElement(payload) as? JsonObject ?: return null
        fun field(key: String) = (obj[key] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() }
        Probe(
            token = field("token") ?: return null,
            userId = field("userId") ?: return null,
            clientIp = field("clientIP").orEmpty(),
            chucNangId = field("chucNangId"),
            gradesChucNangId = field("gradesChucNangId"),
            currentChucNangId = field("currentChucNangId").orEmpty(),
            menuLoaded = (obj["menuLoaded"] as? JsonPrimitive)?.booleanOrNull == true,
        )
    } catch (e: SerializationException) {
        null
    }
}
