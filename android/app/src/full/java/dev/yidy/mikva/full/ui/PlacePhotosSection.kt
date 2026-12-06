package dev.yidy.mikva.full.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import dev.yidy.mikva.data.model.Place
import dev.yidy.mikva.full.data.FullSupabaseApi
import dev.yidy.mikva.full.data.PlacePhotoItem
import dev.yidy.mikva.full.data.PlacePhotosHelper
import dev.yidy.mikva.ui.ExternalActions

/**
 * Lightweight in-memory photo URL cache for list rows.
 * Value "" means we already checked Supabase and the place has no photo.
 */
object PlacePhotoCache {
    private val cache = mutableStateMapOf<String, String>()

    fun getPrimaryUrl(place: Place): String? {
        PlacePhotosHelper.primaryPhotoUrl(place)?.let { return it }
        return cache[place.id]?.takeIf { it.isNotEmpty() }
    }

    fun isChecked(placeId: String): Boolean = placeId in cache

    fun record(placeIds: List<String>, found: Map<String, String>) {
        for (id in placeIds) {
            cache[id] = found[id] ?: ""
        }
    }
}

@Composable
fun PrefetchListPhotosEffect(places: List<Place>) {
    val missingIds = remember(places) {
        places.mapNotNull { place ->
            if (PlacePhotosHelper.primaryPhotoUrl(place) != null || PlacePhotoCache.isChecked(place.id)) {
                null
            } else {
                place.id
            }
        }.take(60)
    }

    LaunchedEffect(missingIds) {
        if (missingIds.isEmpty()) return@LaunchedEffect
        val rows = runCatching {
            FullSupabaseApi.shared().getPhotosForPlaces(missingIds)
        }.getOrNull() ?: return@LaunchedEffect
        val mapped = rows.mapNotNull { (id, row) ->
            PlacePhotosHelper.primaryPhotoUrl(row)?.let { id to it }
        }.toMap()
        PlacePhotoCache.record(missingIds, mapped)
    }
}

@Composable
fun PlaceListThumbnailView(place: Place) {
    val url = PlacePhotoCache.getPrimaryUrl(place) ?: return
    var failed by remember(url) { mutableStateOf(false) }
    if (failed) return

    val context = LocalContext.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        AsyncImage(
            model = ImageRequest.Builder(context)
                .data(url)
                .size(160)
                .crossfade(true)
                .build(),
            contentDescription = place.displayName(false),
            contentScale = ContentScale.Crop,
            onError = { failed = true },
            modifier = Modifier
                .size(56.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
        )
        Spacer(Modifier.width(12.dp))
    }
}

@Composable
fun PlaceDetailPhotosStrip(
    place: Place,
    isHebrew: Boolean,
) {
    val items = remember(place.id, place.photos, place.externalPhoto) {
        PlacePhotosHelper.photoItems(place)
    }
    if (items.isEmpty()) return

    val context = LocalContext.current
    val pagerState = rememberPagerState(pageCount = { items.size })

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(215.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
        ) {
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize(),
            ) { page ->
                PhotoSlide(
                    item = items[page],
                    contentDescription = place.displayName(isHebrew),
                    isHebrew = isHebrew,
                    onOpenCreditLink = { link ->
                        ExternalActions.openWebsite(context, link, isHebrew)
                    },
                )
            }

            if (items.size > 1) {
                Surface(
                    color = Color.Black.copy(alpha = 0.55f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(10.dp),
                ) {
                    Text(
                        text = "${pagerState.currentPage + 1} / ${items.size}",
                        color = Color.White,
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                }
            }
        }

        if (items.size > 1) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                repeat(items.size) { idx ->
                    val selected = idx == pagerState.currentPage
                    Box(
                        modifier = Modifier
                            .padding(horizontal = 3.dp)
                            .size(if (selected) 8.dp else 6.dp)
                            .clip(CircleShape)
                            .background(
                                if (selected) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.outlineVariant
                            )
                    )
                }
            }
        }
    }
}

@Composable
private fun PhotoSlide(
    item: PlacePhotoItem,
    contentDescription: String,
    isHebrew: Boolean,
    onOpenCreditLink: (String) -> Unit,
) {
    val context = LocalContext.current
    var failed by remember(item.url) { mutableStateOf(false) }

    Box(modifier = Modifier.fillMaxSize()) {
        if (!failed) {
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(item.url)
                    .crossfade(true)
                    .build(),
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                onError = { failed = true },
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = if (isHebrew) "לא ניתן לטעון תמונה" else "Photo unavailable",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        if (item.isExternal && !item.credit.isNullOrBlank()) {
            val creditText = if (isHebrew) "צילום: ${item.credit}" else "Photo: ${item.credit}"
            val link = item.creditLink
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.72f))
                        )
                    )
                    .then(
                        if (link != null) Modifier.clickable { onOpenCreditLink(link) }
                        else Modifier
                    )
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = creditText,
                        color = Color.White,
                        style = MaterialTheme.typography.labelSmall,
                        textDecoration = if (link != null) TextDecoration.Underline else TextDecoration.None,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (link != null) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(12.dp),
                        )
                    }
                }
            }
        }
    }
}
