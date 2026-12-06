package dev.yidy.mikva.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import dev.yidy.mikva.data.model.Place
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

/**
 * Full-flavor outgoing actions: Google Maps, Waze, Dialer, and external Website links.
 */
object ExternalActions {
    const val allowsWebsiteLinks: Boolean = true
    const val supportsShare: Boolean = true
    const val supportsGoogleMapsSearch: Boolean = true

    fun placeShareUrl(placeId: String): String =
        "https://mikva.yidy.dev/map?place=$placeId"

    fun googleMapsSearchUrl(place: Place, he: Boolean = false): String {
        val parts = listOfNotNull(
            place.displayName(he).trim().takeIf { it.isNotEmpty() },
            place.address?.trim()?.takeIf { it.isNotEmpty() },
        )
        val rawQuery = if (parts.isNotEmpty()) {
            parts.joinToString(" ")
        } else {
            "${place.latitude},${place.longitude}"
        }
        val encoded = URLEncoder.encode(rawQuery, StandardCharsets.UTF_8.name())
        return "https://www.google.com/maps/search/?api=1&query=$encoded"
    }

    fun openGoogleMapsPlace(context: Context, place: Place, he: Boolean) {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(googleMapsSearchUrl(place, he)))
        if (!tryStart(context, intent)) {
            Toast.makeText(
                context,
                if (he) "לא ניתן לפתוח את Google Maps" else "Could not open Google Maps",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    fun placeShareText(place: Place, he: Boolean): String {
        val name = place.displayName(he).ifBlank { place.address.orEmpty() }.trim()
        val url = placeShareUrl(place.id)
        return if (name.isNotEmpty()) "$name\n$url" else url
    }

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

        // Fall back to generic geo intent (lets user pick any installed nav app)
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

    fun openWebsite(context: Context, rawUrl: String, he: Boolean) {
        val trimmed = rawUrl.trim()
        val normalized = if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
            trimmed
        } else {
            "https://$trimmed"
        }
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(normalized))
        if (!tryStart(context, intent)) {
            Toast.makeText(
                context,
                if (he) "לא ניתן לפתוח קישור" else "Could not open link",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    fun sharePlace(context: Context, place: Place, he: Boolean) {
        val name = place.displayName(he).ifBlank { place.address.orEmpty() }.trim()
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            if (name.isNotEmpty()) {
                putExtra(Intent.EXTRA_SUBJECT, name)
            }
            putExtra(Intent.EXTRA_TEXT, placeShareText(place, he))
        }
        val chooserTitle = if (he) "שיתוף מקום" else "Share place"
        val chooser = Intent.createChooser(sendIntent, chooserTitle)
        if (!tryStart(context, chooser)) {
            Toast.makeText(
                context,
                if (he) "לא ניתן לשתף" else "Could not open share sheet",
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    private fun tryStart(context: Context, intent: Intent): Boolean {
        return runCatching {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }
}
