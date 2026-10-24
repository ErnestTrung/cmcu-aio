package com.ernestnguyen.cmcu.elearning.data.net

import android.content.Context
import android.net.http.SslCertificate
import android.net.http.SslError
import android.net.http.X509TrustManagerExtensions
import android.os.Build
import com.ernestnguyen.cmcu.R
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.io.ByteArrayInputStream
import java.security.KeyStore
import java.security.cert.CertificateException
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import javax.net.ssl.TrustManagerFactory
import javax.net.ssl.X509TrustManager

/** Where SslCertificate.saveState keeps the certificate itself, before API 29 made it public. */
private const val SAVED_CERTIFICATE_KEY = "x509-certificate"

/**
 * The website's own host (not the API's or the static host's) sends its certificate without the
 * intermediate it was issued by, Sectigo's DV R36, which desktop browsers fetch for themselves.
 * When the WebView turns the site down for that, this checks the certificate again with the
 * intermediate the app carries, against the phone's own trusted roots, so the website still opens
 * without anything else wrong being let through.
 */
class MissingIntermediate(private val context: Context) {
    private val certificates = CertificateFactory.getInstance("X.509")

    private val intermediate: X509Certificate by lazy {
        context.resources.openRawResource(R.raw.sectigo_dv_r36).use { certificates.generateCertificate(it) as X509Certificate }
    }

    private val trustManager: X509TrustManager by lazy {
        TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
            .apply { init(null as KeyStore?) }
            .trustManagers
            .filterIsInstance<X509TrustManager>()
            .first()
    }

    /** Whether the only thing wrong with [error] is the website leaving its intermediate out. */
    fun explains(error: SslError): Boolean {
        val host = error.url?.toHttpUrlOrNull()?.host ?: return false
        if (host != ELEARNING_HOST || error.primaryError != SslError.SSL_UNTRUSTED) return false
        val otherProblems = listOf(SslError.SSL_NOTYETVALID, SslError.SSL_EXPIRED, SslError.SSL_IDMISMATCH)
        if (otherProblems.any(error::hasError)) return false
        val leaf = x509(error.certificate) ?: return false
        return try {
            X509TrustManagerExtensions(trustManager).checkServerTrusted(arrayOf(leaf, intermediate), "GENERIC", host)
            true
        } catch (e: CertificateException) {
            false
        }
    }

    private fun x509(certificate: SslCertificate): X509Certificate? {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) return certificate.x509Certificate
        val bytes = SslCertificate.saveState(certificate).getByteArray(SAVED_CERTIFICATE_KEY) ?: return null
        return runCatching { certificates.generateCertificate(ByteArrayInputStream(bytes)) as X509Certificate }.getOrNull()
    }
}
