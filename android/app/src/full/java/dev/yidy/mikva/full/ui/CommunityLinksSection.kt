package dev.yidy.mikva.full.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Public
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.yidy.mikva.full.data.CommunityLink
import dev.yidy.mikva.full.data.FullSupabaseApi
import dev.yidy.mikva.ui.ExternalActions
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

private data class CachedLinks(
    val links: List<CommunityLink>,
    val fetchedAtMs: Long,
)

private object CommunityLinksCache {
    private val ttlMs = TimeUnit.MINUTES.toMillis(30)
    private val map = ConcurrentHashMap<String, CachedLinks>()

    fun key(lat: Double, lng: Double): String =
        String.format(Locale.US, "%.3f,%.3f", lat, lng)

    fun get(lat: Double, lng: Double): List<CommunityLink>? {
        val entry = map[key(lat, lng)] ?: return null
        if (System.currentTimeMillis() - entry.fetchedAtMs > ttlMs) return null
        return entry.links
    }

    fun put(lat: Double, lng: Double, links: List<CommunityLink>) {
        map[key(lat, lng)] = CachedLinks(links, System.currentTimeMillis())
    }
}

/**
 * Mirrors `src/components/places/CommunityLinks.tsx`:
 * Queries `links_near(p_lat, p_lng)` and displays groups covering this point with an icon per kind.
 * Renders nothing when there are no groups.
 */
@Composable
fun CommunityLinksSection(
    lat: Double,
    lng: Double,
    isHebrew: Boolean,
    modifier: Modifier = Modifier,
) {
    if (lat == 0.0 && lng == 0.0) return

    val cacheKey = remember(lat, lng) { CommunityLinksCache.key(lat, lng) }
    var links by remember(cacheKey) { mutableStateOf(CommunityLinksCache.get(lat, lng).orEmpty()) }

    LaunchedEffect(cacheKey) {
        val cached = CommunityLinksCache.get(lat, lng)
        if (cached != null) {
            links = cached
            return@LaunchedEffect
        }
        val fetched = runCatching {
            FullSupabaseApi.shared().linksNear(lat, lng)
        }.getOrNull() ?: return@LaunchedEffect
        CommunityLinksCache.put(lat, lng, fetched)
        links = fetched
    }

    if (links.isEmpty()) return

    val context = LocalContext.current
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.Groups,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = if (isHebrew) "קבוצות באזור" else "Local groups",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                )
            }

            links.forEachIndexed { index, link ->
                if (index > 0) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                }
                val (icon, tint) = communityKindVisual(link.kind, MaterialTheme.colorScheme.primary)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { ExternalActions.openWebsite(context, link.url, isHebrew) }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = link.kind,
                        tint = tint,
                        modifier = Modifier.size(22.dp),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = link.name,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium,
                        )
                        val detail = link.note?.takeIf { it.isNotBlank() }
                            ?: link.areaName?.takeIf { it.isNotBlank() }
                        if (detail != null) {
                            Text(
                                text = detail,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
    }
}

private fun communityKindVisual(kind: String, defaultTint: Color): Pair<ImageVector, Color> =
    when (kind.lowercase()) {
        "whatsapp" -> Icons.AutoMirrored.Filled.Chat to Color(0xFF15803D)
        "telegram" -> Icons.AutoMirrored.Filled.Send to Color(0xFF0284C7)
        "facebook" -> Icons.Filled.Groups to Color(0xFF1D4ED8)
        "website" -> Icons.Filled.Language to defaultTint
        else -> Icons.Filled.Public to defaultTint
    }
