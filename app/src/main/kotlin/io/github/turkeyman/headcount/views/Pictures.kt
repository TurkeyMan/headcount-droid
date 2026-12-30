// Pictures chosen to go with a message: picked with the phone's own photo picker, which needs no permission, and
// kept in a tray above the field until the message is sent. They wait with the unsent text, which keeps them on the
// device.
package io.github.turkeyman.headcount.views

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.turkeyman.headcount.core.Waiting
import io.github.turkeyman.headcount.core.model.Picture
import io.github.turkeyman.headcount.theme.Dim
import io.github.turkeyman.headcount.theme.Hc
import io.github.turkeyman.headcount.ui.Icon
import io.github.turkeyman.headcount.ui.Shape
import io.github.turkeyman.headcount.ui.tap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A picture waiting to be sent: what it waits as, what Serve is given, and a small copy to show in the tray. */
class Picked(val waiting: Waiting, val picture: Picture, val small: ImageBitmap?)

/** A small copy of the picture in [bytes], decoded at a fraction of the size, so a large photo costs little to show. */
private fun small(bytes: ByteArray): ImageBitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    var sample = 1
    while (bounds.outWidth / (sample * 2) >= 160 && bounds.outHeight / (sample * 2) >= 160) sample *= 2
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })?.asImageBitmap()
}

/** A picture that waited from before, read again as [picture]. It is decoded here: not for the main thread. */
fun picked(waiting: Waiting, picture: Picture) = Picked(waiting, picture, try { small(Base64.decode(picture.data, Base64.DEFAULT)) } catch (_: IllegalArgumentException) { null })

/** Reads one chosen picture and has [shelve] keep it. Gives the reason in words where it cannot be sent. */
private fun read(context: Context, uri: Uri, index: Int, shelve: (Picture) -> Waiting): Result<Picked> = runCatching {
    val kind = Picture.KINDS[context.contentResolver.getType(uri)] ?: error("Only PNG, JPEG, GIF and WebP pictures can be sent.")
    val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: error("That picture could not be read.")
    if (bytes.size > Picture.MOST_BYTES) error("A picture can be 5 MB at most.")
    val picture = Picture("picture-${index + 1}.$kind", Base64.encodeToString(bytes, Base64.NO_WRAP))
    Picked(shelve(picture), picture, small(bytes))
}

/**
 * Gives a function that opens the photo picker for up to [room] more pictures. Each chosen is kept by [shelve], and
 * they come to [onPicked] with the reason for any that could not be taken.
 */
@Composable
fun rememberPicturePicker(room: Int, shelve: (Picture) -> Waiting, onPicked: (List<Picked>, String?) -> Unit): () -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val take: (List<Uri>) -> Unit = { uris ->
        scope.launch {
            val read = withContext(Dispatchers.IO) { uris.take(room).mapIndexed { index, uri -> read(context, uri, index, shelve) } }
            val why = read.firstNotNullOfOrNull { it.exceptionOrNull()?.message } ?: "Only ${Picture.MOST} pictures go with one message.".takeIf { uris.size > room }
            onPicked(read.mapNotNull { it.getOrNull() }, why)
        }
    }
    // The picker for several refuses a limit of one, so one more picture is asked for with the picker for one.
    val many = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(Picture.MOST)) { take(it) }
    val one = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { take(listOfNotNull(it)) }
    val images = PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
    return { if (room > 1) many.launch(images) else if (room == 1) one.launch(images) }
}

/** The pictures waiting to be sent, each with a button that takes it out. */
@Composable
fun PictureTray(pictures: List<Picked>, onRemove: (Picked) -> Unit) {
    val c = Hc.colors
    if (pictures.isEmpty()) return
    Row(Modifier.fillMaxWidth().background(c.panel).horizontalScroll(rememberScrollState()).padding(8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (one in pictures) Box(Modifier.size(64.dp).border(Dim.line, c.lineStrong, Shape)) {
            one.small?.let { Image(it, contentDescription = one.picture.name, modifier = Modifier.size(64.dp), contentScale = ContentScale.Crop) }
            Box(Modifier.align(Alignment.TopEnd).size(28.dp).background(c.raised).border(Dim.line, c.lineStrong).tap { onRemove(one) }.semantics { contentDescription = "Take out ${one.picture.name}" },
                contentAlignment = Alignment.Center) { Icon("close", c.ink, size = 14.dp) }
        }
    }
}
