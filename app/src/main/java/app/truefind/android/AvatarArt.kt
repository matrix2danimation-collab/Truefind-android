package app.truefind.android

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.core.graphics.createBitmap

/** All illustrated profile fallbacks use the one approved bundled collection. */
object AvatarArt {
    fun forPerson(person: Person, size: Int): Bitmap {
        val key = person.callId.ifEmpty { person.id }.ifEmpty { person.name }
        val girl = person.gender != "male"
        if (MemberPortraits.bundled(person.photo)) {
            TrueFindArt.portrait(key, girl, size, true, MemberPortraits.artwork(person.photo).removePrefix("asset:"))?.let { return it }
        }
        return forKey(key, girl, size)
    }

    fun forKey(key: String, girl: Boolean, size: Int, round: Boolean = true): Bitmap {
        TrueFindArt.portrait(key, girl, size, round)?.let { return it }
        return createBitmap(size.coerceAtLeast(1), size.coerceAtLeast(1), Bitmap.Config.ARGB_8888).also {
            DefaultAvatar.draw(Canvas(it), it.width.toFloat())
        }
    }
}
