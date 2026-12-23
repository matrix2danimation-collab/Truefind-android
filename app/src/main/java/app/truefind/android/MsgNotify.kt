package app.truefind.android

import androidx.core.content.edit
import androidx.core.graphics.scale

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.os.Bundle
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.Person
import androidx.core.app.RemoteInput
import androidx.core.content.LocusIdCompat
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * A chat message while True Find is not on screen — like Instagram (owner, 1 Dec):
 *  - their photo, their name in bold, and what they wrote, at the top of the phone (heads-up) and in the shade;
 *  - more messages of the same chat stack in the same notification, one under the other;
 *  - **Reply** right in the notification: what is typed there is sent from here, without opening the app — and
 *    shows under their messages ("You: …"). A reply that could not go says why in the notification's top line and
 *    waits in the chat's message box for the next time the chat is opened (it is never lost);
 *  - a tap opens that chat; opening the chat in the app takes the notification away.
 * On Android 11 and newer it is a "conversation" (their photo big on the left, like Instagram / WhatsApp). Android
 * makes that a rule: the chat must also be one of the app's shortcuts — so, as on Instagram and WhatsApp, a long press
 * on the True Find icon shows the latest chats too (signing out takes them all away).
 * The server sends: name · text · mid (the chat) · from · msg_id · icon (their photo) · pid + gender (their drawn
 * face when they have no photo) — base44/shared/push.ts notifyNewMessage.
 */
object MsgNotify {
    const val KEY_REPLY = "tf_reply_text"
    const val EXTRA_MID = "tf_mid"
    private const val ID = 2
    private const val ME = "tf-me"
    private const val PREFS = "tf_msg_notify"
    private const val EXTRA_IDS = "tf_msg_ids"
    /** messages kept in one chat's notification (the newest) */
    private const val KEEP = 8
    /** a reply has this long to go before the phone takes the background work back (a broadcast's ~10 s) */
    private const val REPLY_BUDGET_MS = 8500L
    private val io = Executors.newSingleThreadExecutor()

    fun tagOf(mid: String) = "chat-$mid"
    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** who wrote in this chat (kept for the Reply: the notification is drawn again after it, with their face) */
    private class Who(val name: String, val from: String, val pid: String, val gender: String) {
        fun json() = JSONObject().put("name", name).put("from", from).put("pid", pid).put("gender", gender)
    }
    private fun who(ctx: Context, mid: String): Who? = try {
        val j = JSONObject(prefs(ctx).getString("who_$mid", "") ?: "")
        Who(j.optString("name"), j.optString("from"), j.optString("pid"), j.optString("gender"))
    } catch (e: Exception) { null }

    /** a message from the server (Push.show, a Firebase data message) — true when it was shown here */
    fun show(ctx: Context, d: Map<String, String>): Boolean {
        val mid = d["mid"].orEmpty()
        if (mid.isEmpty()) return false
        val name = d["name"].orEmpty().ifEmpty { d["title"].orEmpty() }.ifEmpty { "Someone" }
        val text = d["text"].orEmpty().ifEmpty { d["body"].orEmpty() }.ifEmpty { "Sent you a message" }
        val w = Who(name, d["from"].orEmpty(), d["pid"].orEmpty(), d["gender"].orEmpty())
        prefs(ctx).edit { putString("who_$mid", w.json().toString()) }
        val face = face(ctx, w, d["icon"].orEmpty())
        val at = d["ts"]?.toLongOrNull()?.takeIf { it > 0 } ?: System.currentTimeMillis()
        return post(ctx, mid, w, face, incoming = text, at = at, msgId = d["msg_id"].orEmpty(), url = d["url"].orEmpty())
    }

    /**
     * Draws the chat's notification again: the messages it already shows (taken from it), then [incoming] from them
     * or [mine] (a Reply). [lastMine]: new words for my last line — a reply that could not go says so right there
     * ("✕ Not sent · …"), where it is seen (the conversation look shows no extra top line). Nothing new = the same
     * notification, quietly (it ends the Reply button's spinner).
     */
    private fun post(ctx: Context, mid: String, w: Who, face: Bitmap?, incoming: String? = null, at: Long = System.currentTimeMillis(),
                     msgId: String = "", mine: String? = null, lastMine: String? = null, url: String = ""): Boolean {
        val nm = NotificationManagerCompat.from(ctx)
        if (!nm.areNotificationsEnabled()) { android.util.Log.i("TFDBG", "push blocked t=msg (notifications off)"); return true }
        Push.channels(ctx)
        val old = active(ctx, mid)
        val ids = old?.extras?.getStringArray(EXTRA_IDS)?.toMutableList() ?: mutableListOf()
        // the same message again (Google may hand one over twice): shown already
        if (incoming != null && msgId.isNotEmpty() && msgId in ids) return true
        val sender = person(w, face)
        val me = Person.Builder().setName("You").setKey(ME).build()
        val style = NotificationCompat.MessagingStyle(me)
        style.isGroupConversation = false
        val before = old?.let { try { NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(it) } catch (e: Throwable) { null } }?.messages.orEmpty()
        val adding = if (incoming != null || mine != null) 1 else 0
        val kept = before.takeLast(KEEP - adding)
        val lastMineAt = if (lastMine != null) kept.indexOfLast { it.person == null || it.person?.key == ME } else -1
        for ((i, m) in kept.withIndex()) {
            val p = m.person
            val fromMe = p == null || p.key == ME
            style.addMessage(NotificationCompat.MessagingStyle.Message(if (i == lastMineAt) lastMine else m.text, m.timestamp, if (fromMe) null else sender))
        }
        if (incoming != null) style.addMessage(NotificationCompat.MessagingStyle.Message(incoming, at, sender))
        if (mine != null) style.addMessage(NotificationCompat.MessagingStyle.Message(mine, System.currentTimeMillis(), null as Person?))
        if (incoming != null && msgId.isNotEmpty()) { ids.add(msgId); while (ids.size > 20) ids.removeAt(0) }
        val last = style.messages.lastOrNull()
        val link = url.takeIf { it.startsWith("/chat/") } ?: "/chat/$mid"
        val req = tagOf(mid).hashCode()
        val reply = NotificationCompat.Action.Builder(IconCompat.createWithResource(ctx, R.drawable.ic_stat_tf), "Reply", replyIntent(ctx, mid))
            .addRemoteInput(RemoteInput.Builder(KEY_REPLY).setLabel("Reply to ${w.name}").build())
            .setSemanticAction(NotificationCompat.Action.SEMANTIC_ACTION_REPLY)
            .setShowsUserInterface(false)
            .setAllowGeneratedReplies(false)
            .build()
        val shortcut = shortcut(ctx, mid, sender, face)
        val b = NotificationCompat.Builder(ctx, Push.CH_MSG)
            .setSmallIcon(R.drawable.ic_stat_tf)
            .setStyle(style)
            // (phones and watches that don't draw the conversation itself)
            .setContentTitle(w.name)
            .setContentText(last?.text ?: incoming ?: "")
            .setLargeIcon(face)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setShowWhen(true).setWhen(last?.timestamp ?: at)
            .addPerson(sender)
            .addAction(reply)
            .setContentIntent(Push.open(ctx, req, link))
            .setGroup(Push.GROUP)
            .setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_CHILDREN)
            .setDeleteIntent(goneIntent(ctx, mid))
            // a new message sounds; my own reply and its status only change the notification, quietly
            .setOnlyAlertOnce(incoming == null)
            // on the lock screen the phone's own setting decides; when it hides private details: only "New message"
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setPublicVersion(NotificationCompat.Builder(ctx, Push.CH_MSG).setSmallIcon(R.drawable.ic_stat_tf)
                .setContentTitle("True Find").setContentText("New message").setCategory(NotificationCompat.CATEGORY_MESSAGE).build())
            .addExtras(Bundle().apply { putStringArray(EXTRA_IDS, ids.toTypedArray()); putString(EXTRA_MID, mid) })
        if (shortcut) b.setShortcutId(tagOf(mid)).setLocusId(LocusIdCompat(tagOf(mid)))
        return try {
            Push.summary(ctx, nm)
            nm.notify(tagOf(mid), ID, b.build())
            android.util.Log.i("TFDBG", "push shown t=msg style=messaging n=${style.messages.size} shortcut=$shortcut face=${face != null}${if (lastMine != null) " not-sent" else ""}")
            true
        } catch (e: SecurityException) { android.util.Log.i("TFDBG", "push refused t=msg ${e.message}"); true }
    }

    private fun active(ctx: Context, mid: String): android.app.Notification? = try {
        ctx.getSystemService(NotificationManager::class.java)?.activeNotifications?.firstOrNull { it.tag == tagOf(mid) && it.id == ID }?.notification
    } catch (e: Throwable) { null }

    private fun person(w: Who, face: Bitmap?): Person = Person.Builder()
        .setName(w.name.ifEmpty { "Someone" })
        .setKey(w.from.ifEmpty { "them" })
        .setImportant(true)
        .apply { if (face != null) setIcon(IconCompat.createWithBitmap(face)) }
        .build()

    /** Reply: what is typed in the notification comes to [ReplyReceiver] (a text field needs a changeable intent) */
    private fun replyIntent(ctx: Context, mid: String): PendingIntent {
        val i = Intent(ctx, ReplyReceiver::class.java).setAction("app.truefind.android.REPLY.$mid").putExtra(EXTRA_MID, mid)
        val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
        return PendingIntent.getBroadcast(ctx, ("reply-$mid").hashCode(), i, flags)
    }

    private fun goneIntent(ctx: Context, mid: String): PendingIntent =
        PendingIntent.getBroadcast(ctx, ("gone-$mid").hashCode(), Intent(ctx, PushGoneReceiver::class.java).setAction("app.truefind.android.PUSH_GONE"),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    /**
     * Android 11+: the chat as a "conversation" (their photo big on the left, like Instagram). Android needs a
     * long-lived shortcut for the chat for that. (A shortcut kept out of the launcher does NOT work: Android keeps it
     * apart, the notification can't find it and shows the plain look — seen on the Android 14 test phone, 1 Dec.)
     * Older phones have no conversations: no shortcut there.
     */
    private fun shortcut(ctx: Context, mid: String, sender: Person, face: Bitmap?): Boolean {
        if (Build.VERSION.SDK_INT < 30) return false
        return try {
            val sc = ShortcutInfoCompat.Builder(ctx, tagOf(mid))
                .setShortLabel(sender.name?.toString().orEmpty().ifEmpty { "Chat" })
                .setLongLived(true)
                .setPerson(sender)
                .setIcon(if (face != null) IconCompat.createWithBitmap(face) else IconCompat.createWithResource(ctx, R.mipmap.ic_launcher))
                .setIntent(Intent(ctx, MainActivity::class.java).setAction(Intent.ACTION_VIEW).putExtra(Push.EXTRA_URL, "/chat/$mid"))
                .setLocusId(LocusIdCompat(tagOf(mid)))
                .build()
            ShortcutManagerCompat.pushDynamicShortcut(ctx, sc)
            val p = prefs(ctx)
            val ids = p.getStringSet("shortcuts", emptySet())!!.toMutableSet()
            if (ids.add(tagOf(mid))) p.edit { putStringSet("shortcuts", ids) }
            true
        } catch (e: Throwable) { android.util.Log.i("TFDBG", "push shortcut refused: ${e.message}"); false }
    }

    // ═════════════ their face ═════════════
    /** their photo (a moment at most), else the one kept from before, else their drawn face — round, 192 px */
    private fun face(ctx: Context, w: Who, url: String): Bitmap? {
        val f = File(File(ctx.cacheDir, "msg-faces").apply { mkdirs() }, "${(w.from.ifEmpty { w.name }).hashCode().toUInt()}.png")
        Push.quickPhoto(ctx, url)?.let { raw ->
            val round = roundOf(raw)
            try { f.outputStream().use { round.compress(Bitmap.CompressFormat.PNG, 100, it) } } catch (e: Exception) { /* only a copy */ }
            return round
        }
        if (f.exists()) try { BitmapFactory.decodeFile(f.path)?.let { return it } } catch (e: Throwable) { /* drawn instead */ }
        return drawn(ctx, w)
    }
    private fun faceKept(ctx: Context, w: Who): Bitmap? {
        val f = File(File(ctx.cacheDir, "msg-faces"), "${(w.from.ifEmpty { w.name }).hashCode().toUInt()}.png")
        if (f.exists()) try { BitmapFactory.decodeFile(f.path)?.let { return it } } catch (e: Throwable) { /* drawn instead */ }
        return drawn(ctx, w)
    }
    /** no avatar chosen: the same illustrated face the app's cards show for this member (23 Dec 2026; before, another drawing) */
    private fun drawn(ctx: Context, w: Who): Bitmap? = try {
        val girl = w.gender != "male"
        (if (w.from.isEmpty()) null else Tf.pic(ctx, TrueFindArt.face(girl, w.from))?.let { roundOf(it) }) ?: AvatarArt.forKey(w.pid.ifEmpty { w.name }, girl, 192)
    } catch (e: Throwable) { null }
    private fun roundOf(src: Bitmap): Bitmap {
        val n = minOf(src.width, src.height)
        val sq = Bitmap.createBitmap(src, (src.width - n) / 2, (src.height - n) / 2, n, n)
        val small = if (n > 192) sq.scale(192, 192, true) else sq
        return Photos.circle(small)
    }

    // ═════════════ Reply, from the notification ═════════════
    /** [ReplyReceiver]: send [text] to chat [mid] from here (the app may be closed), then show how it went */
    fun reply(ctx: Context, mid: String, text: String, done: () -> Unit) {
        val start = android.os.SystemClock.elapsedRealtime()
        io.execute {
            try {
                val w = who(ctx, mid) ?: Who("", "", "", "")
                val face = faceKept(ctx, w)
                if (text.isEmpty()) { post(ctx, mid, w, face); return@execute }
                val notSent = { why: String -> "✕ Not sent ($why) · $text" }
                // the phone's own check first (the server checks again): a number, an ID, a link … never leaves the phone
                val problem = ChatSafety.problem(text)
                if (problem.isNotEmpty()) { post(ctx, mid, w, face, mine = notSent(problem.trimEnd('.'))); android.util.Log.i("TFDBG", "push reply not sent (safety)"); return@execute }
                // my words show under theirs at once (the Reply button's spinner stops), then they go
                post(ctx, mid, w, face, mine = text)
                val r = send(ctx, mid, text, start + REPLY_BUDGET_MS)
                val why = when {
                    r.first in 200..299 -> null
                    r.first == -1 -> "open True Find to reply"
                    r.second.optString("error") == "reconnect_required" -> "Reconnect to chat"
                    r.second.optString("error") in listOf("user_blocked", "blocked_user", "banned") -> "you can't message ${w.name.ifEmpty { "this person" }}"
                    r.second.optString("error") in listOf("privacy_blocked", "blocked", "content_blocked") -> r.second.optString("reason").ifEmpty { "numbers, links and IDs aren't allowed" }.trimEnd('.')
                    r.second.optString("error") == "profile_incomplete" -> "complete your profile to chat"
                    else -> "tap to open the chat"
                }
                // not sent for a passing reason (no internet, server busy): the words wait in the chat's message box
                if (why != null && r.first !in listOf(402, 403, 422)) keepDraft(ctx, mid, text)
                if (why != null) post(ctx, mid, w, face, lastMine = notSent(why))
                android.util.Log.i("TFDBG", "push reply ${if (why == null) "sent" else "not sent (${r.first})"}")
                if (why == null) markRead(ctx, mid, start + REPLY_BUDGET_MS + 1000)
            } catch (e: Throwable) {
                android.util.Log.i("TFDBG", "push reply failed: ${e.message}")
            } finally { done() }
        }
    }

    /** the words of a reply that could not go wait in the chat's box (ChatRoom.open takes them) */
    private fun keepDraft(ctx: Context, mid: String, text: String) {
        val p = ctx.getSharedPreferences("sd", Context.MODE_PRIVATE)
        val had = p.getString("chat_draft_$mid", "").orEmpty()
        p.edit { putString("chat_draft_$mid", (if (had.isEmpty()) text else "$had $text").take(500)) }
    }

    /** the reply itself: the same function and one-time key as the app's own Send (asked again, never sent twice) */
    private fun send(ctx: Context, mid: String, text: String, deadline: Long): Pair<Int, JSONObject> {
        var tok = Auth.freshFor(ctx)
        if (tok.isEmpty()) return -1 to JSONObject()
        val key = ChatOutbox.newKey()
        var attempt = 0
        var renewed = false
        var last: Pair<Int, JSONObject> = 0 to JSONObject()
        while (true) {
            val left = deadline - android.os.SystemClock.elapsedRealtime()
            if (left < 1200) return last
            val body = JSONObject().put("match_id", mid).put("kind", "text").put("text", text).put("client_key", key)
            if (attempt > 0) body.put("retry", true)
            last = post("/functions/sendMessage", body, tok, minOf(6000L, left - 300).toInt())
            val (code, j) = last
            if (code in 200..299) return last
            if (code == 401 && !renewed) { renewed = true; if (Auth.renew(true)) { tok = Api.token; attempt++; continue } else return -1 to j }
            val passing = code == 0 || code == 408 || code >= 500 || (code == 429 && (j.optBoolean("server_busy") || j.optString("error") in listOf("busy", "rate_limited", "")))
            if (!passing || ++attempt >= 3) return last
            try { Thread.sleep(if (code == 429) 900L else 700L) } catch (e: InterruptedException) { return last }
        }
    }

    private fun post(path: String, body: JSONObject, tok: String, timeoutMs: Int): Pair<Int, JSONObject> {
        var c: HttpURLConnection? = null
        return try {
            c = (URL("${Supa.API}/api/apps/${Supa.APP_ID}$path").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"; connectTimeout = minOf(5000, timeoutMs); readTimeout = timeoutMs; doOutput = true
                setRequestProperty("Content-Type", "application/json"); setRequestProperty("Accept", "application/json")
                setRequestProperty("X-App-Id", Supa.APP_ID); setRequestProperty("Authorization", "Bearer $tok")
            }
            c.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val code = c.responseCode
            val text = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
            code to (try { JSONObject(text) } catch (e: Exception) { JSONObject() })
        } catch (e: Throwable) { 0 to JSONObject() } finally { c?.disconnect() }
    }

    /** I answered: their messages in this chat are read now (the two ticks turn blue on their phone) */
    private fun markRead(ctx: Context, mid: String, deadline: Long) {
        val me = Auth.userId
        val left = deadline - android.os.SystemClock.elapsedRealtime()
        if (me.isEmpty() || left < 800) return
        try {
            val q = JSONObject().put("query", JSONObject().put("match_id", mid).put("to_user_id", me).put("read", false))
                .put("data", JSONObject().put("\$set", JSONObject().put("read", true)))
            val req = okhttp3.Request.Builder().url("${Supa.API}/api/apps/${Supa.APP_ID}/entities/Message/update-many")
                .header("Authorization", "Bearer ${Api.token}").header("X-App-Id", Supa.APP_ID)
                .patch(q.toString().toRequestBody("application/json".toMediaType())).build()
            Api.http.newBuilder().callTimeout(left, TimeUnit.MILLISECONDS).build().newCall(req).execute().close()
        } catch (e: Throwable) { /* the chat marks them read when it opens */ }
    }

    // ═════════════ taking it away ═════════════
    /** the chat is open in the app: its notification goes (and what it kept) */
    fun clear(ctx: Context, mid: String) {
        if (mid.isEmpty()) return
        try {
            NotificationManagerCompat.from(ctx).cancel(tagOf(mid), ID)
            Push.tidy(ctx)
        } catch (e: Throwable) { }
    }

    /** signed out on this phone: every chat notification and conversation shortcut goes */
    fun clearAll(ctx: Context) {
        try {
            val nm = ctx.getSystemService(NotificationManager::class.java)
            nm?.activeNotifications?.filter { it.tag?.startsWith("chat-") == true }?.forEach { nm.cancel(it.tag, it.id) }
            val p = prefs(ctx)
            val ids = p.getStringSet("shortcuts", emptySet())!!.toList()
            if (ids.isNotEmpty()) {
                ShortcutManagerCompat.removeDynamicShortcuts(ctx, ids)
                if (Build.VERSION.SDK_INT >= 30) ShortcutManagerCompat.removeLongLivedShortcuts(ctx, ids)
            }
            p.edit { clear() }
            File(ctx.cacheDir, "msg-faces").listFiles()?.forEach { it.delete() }
            Push.tidy(ctx)
        } catch (e: Throwable) { }
    }
}

/** "Reply" in a message notification: the typed words go from here, the app stays closed */
class ReplyReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val mid = intent.getStringExtra(MsgNotify.EXTRA_MID).orEmpty()
        if (mid.isEmpty()) return
        val text = RemoteInput.getResultsFromIntent(intent)?.getCharSequence(MsgNotify.KEY_REPLY)?.toString()?.trim().orEmpty()
        android.util.Log.i("TFDBG", "push reply typed=${text.isNotEmpty()}")
        val pending = goAsync()
        MsgNotify.reply(ctx.applicationContext, mid, text) { pending.finish() }
    }
}
