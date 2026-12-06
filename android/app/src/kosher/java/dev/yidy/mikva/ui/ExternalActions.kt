package dev.yidy.mikva.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import dev.yidy.mikva.data.model.Place

/**
 * Kosher-flavor outgoing actions: ONLY dialer (`tel:`) and navigation (`google.navigation:`,
 * `waze://`, `geo:`). No browser or HTTP/HTTPS intents exist in this flavor.
 */
object ExternalActions {
    const val allowsWebsiteLinks: Boolean = false
    const val supportsShare: Boolean = false
    const val supportsGoogleMapsSearch: Boolean = false

    fun openGoogleMaps(context: Context, place: Place, he: Boolean) {
        val navIntent = Intent(
            Intent.ACTION_VIEW,
            Uri.parse("google.navigation:q=${place.latitude},${place.longitude}")
        ).setPackage("com.google.android.apps.maps")

        if (tryStart(context, navIntent)) return

        val label = Uri.encode(place.displayName(he))
        val geoIntent = Intent(
            Intent.ACTION_VIEW,
            Uri.parse("geo:${place.latitude},${place.longitude}?q=${place.latitude},${place.longitude}($label)")
        )
        if (!tryStart(context, geoIntent)) {
            Toast.makeText(
                context,
                if (he) "לא נמצאה אפליקציית מפות" else "No maps app installed",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    fun openWaze(context: Context, place: Place, he: Boolean) {
        val wazeIntent = Intent(
            Intent.ACTION_VIEW,
            Uri.parse("waze://?ll=${place.latitude},${place.longitude}&navigate=yes")
        )
        if (tryStart(context, wazeIntent)) return

        val label = Uri.encode(place.displayName(he))
        val geoIntent = Intent(
            Intent.ACTION_VIEW,
            Uri.parse("geo:${place.latitude},${place.longitude}?q=${place.latitude},${place.longitude}($label)")
        )
        if (!tryStart(context, geoIntent)) {
            Toast.makeText(
                context,
                if (he) "Waze אינו מותקן" else "Waze is not installed",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    fun dialPhone(context: Context, phone: String, he: Boolean) {
        val sanitized = phone.filter { it.isDigit() || it == '+' }
        if (sanitized.isEmpty()) return
        val dialIntent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$sanitized"))
        if (!tryStart(context, dialIntent)) {
            Toast.makeText(
                context,
                if (he) "לא ניתן לפתוח חייגן" else "Could not open dialer",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    @Suppress("UNUSED_PARAMETER")
    fun openWebsite(context: Context, rawUrl: String, he: Boolean) {
        // Intentionally disabled in the kosher flavor (no browser links).
    }

    @Suppress("UNUSED_PARAMETER")
    fun sharePlace(context: Context, place: Place, he: Boolean) {
        // Intentionally disabled in the kosher flavor.
    }

    @Suppress("UNUSED_PARAMETER")
    fun openGoogleMapsPlace(context: Context, place: Place, he: Boolean) {
        // Intentionally disabled in the kosher flavor (no browser or web Maps links).
    }

    private fun tryStart(context: Context, intent: Intent): Boolean {
        return runCatching {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }
}
